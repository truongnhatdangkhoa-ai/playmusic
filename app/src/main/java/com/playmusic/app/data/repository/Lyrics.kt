package com.playmusic.app.data.repository

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.content.Context
import com.playmusic.app.data.local.Taste
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Một dòng lời đồng bộ: thời điểm (ms) và nội dung */
/** Một chữ có thời gian riêng (LRC mở rộng <mm:ss.xx>): vị trí ký tự [start, end) trong text */
data class LrcWord(val timeMs: Long, val start: Int, val end: Int)

/** Một dòng lời; words rỗng nếu lời chỉ có thời gian theo dòng; endMs = thời điểm kết thúc nếu có */
data class LrcLine(val timeMs: Long, val text: String, val words: List<LrcWord> = emptyList(), val endMs: Long = -1)

sealed class LyricsResult {
    data class Synced(val lines: List<LrcLine>) : LyricsResult()
    data class Plain(val text: String) : LyricsResult()
    object NotFound : LyricsResult()
}

/**
 * Lời bài hát từ LRCLIB (lrclib.net: dịch vụ công khai, miễn phí, không cần tài khoản).
 * Ưu tiên lời đồng bộ (LRC). Kết quả lưu đệm trên máy; không tìm thấy thì 7 ngày sau mới thử lại.
 */
object Lyrics {
    private const val UA = "PlayMusic/1.0 (ứng dụng cá nhân; https://github.com/truongnhatdangkhoa-ai/playmusic)"

    /** Bỏ phần thừa trong tên bài YouTube: (Official MV), [Lyrics], ft. ... (giữ dấu | để tách đoạn) */
    fun cleanTitle(t: String): String = t.trim()
        // tên file tải về không chứa được "|" nên còn lại 2-3 dấu cách liền nhau: coi là chỗ ngăn đoạn
        .replace(Regex("\\s{2,}"), " | ")
        .replace(Regex("[\\(\\[【].*?[\\)\\]】]"), " ")
        .replace(Regex("(?i)\\b(official|music video|mv|lyrics?|lyric video|audio|visualizer|video|4k|hd|karaoke|beat)\\b"), " ")
        .replace(Regex("(?i)\\s(ft\\.?|feat\\.?)\\s[^|]*"), " ")
        .replace(Regex("\\s+"), " ").replace(Regex("(\\s*\\|\\s*)+"), " | ").trim(' ', '-', '–', '•', '|')

    /** Bỏ tên ca sĩ không có thật ("Không rõ nghệ sĩ", "<unknown>") */
    private fun realArtist(a: String): String =
        if (a.isBlank() || a.equals("Không rõ nghệ sĩ", true) || a.contains("unknown", true) || a == "YouTube") "" else Taste.cleanArtist(a)

    /** Dấu nhận dạng tên bài: chỉ giữ chữ và số, nên bản YouTube và bản đã tải về máy cho cùng kết quả */
    fun signature(title: String): String =
        java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFC).lowercase().filter { it.isLetterOrDigit() }.take(60)

    /**
     * Các cách hiểu (ca sĩ, tên bài) có thể có. Ví dụ "JACK - J97 | NGƯỜI DƯNG | Album TAM THÁI TỬ"
     * -> (JACK - J97, NGƯỜI DƯNG), (JACK, J97)...; "Người Dưng - Jack" -> (Jack, Người Dưng), (Người Dưng, Jack).
     */
    fun candidates(title: String, artist: String): List<Pair<String, String>> {
        val out = LinkedHashSet<Pair<String, String>>()
        val ch = realArtist(artist)
        val segs = cleanTitle(title).split(Regex("\\s*[|｜]\\s*")).map { it.trim() }.filter { it.length >= 2 }
        val dash = Regex("\\s[-–]\\s")
        if (segs.size >= 2) {
            out += segs[0] to segs[1]                // "Ca sĩ | Tên bài"
            out += segs[1] to segs[0]
            out += ch to segs[1]
        }
        segs.forEach { seg ->
            val p = seg.split(dash, limit = 2)
            if (p.size == 2) { out += p[0].trim() to p[1].trim(); out += p[1].trim() to p[0].trim() }
            out += ch to seg
        }
        return out.filter { it.second.length >= 2 }.take(8)
    }

    /** Giữ cho tương thích: cách hiểu đầu tiên */
    fun guess(title: String, artist: String): Pair<String, String> =
        candidates(title, artist).firstOrNull() ?: (realArtist(artist) to cleanTitle(title))

    private fun tagMs(min: String, sec: String, frac: String): Long =
        min.toLong() * 60_000 + sec.toLong() * 1000 +
            when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }

    private val wordTag = Regex("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>")

    /** Tách phần lời có thẻ thời gian từng chữ: "<00:52.03>Ngày <00:52.22>mà<00:53.43>" */
    fun parseWords(raw: String): Triple<String, List<LrcWord>, Long> {
        val tags = wordTag.findAll(raw).toList()
        if (tags.isEmpty()) return Triple(raw.trim(), emptyList(), -1)
        val sb = StringBuilder(raw.substring(0, tags.first().range.first).trim())
        val words = ArrayList<LrcWord>()
        var end = -1L
        tags.forEachIndexed { i, m ->
            val t = tagMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            val segEnd = if (i + 1 < tags.size) tags[i + 1].range.first else raw.length
            val seg = raw.substring(m.range.last + 1, segEnd)
            val word = seg.trim()
            if (word.isEmpty()) { end = t; return@forEachIndexed }
            if (sb.isNotEmpty() && seg.first().isWhitespace() && !sb.last().isWhitespace()) sb.append(' ')
            val start = sb.length
            sb.append(word)
            words += LrcWord(t, start, sb.length)
            if (seg.last().isWhitespace()) sb.append(' ')
        }
        return Triple(sb.toString().trimEnd(), words, end)
    }

    fun parseLrc(lrc: String): List<LrcLine> {
        val out = ArrayList<LrcLine>()
        val tag = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        lrc.lineSequence().forEach { line ->
            val tags = tag.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val (text, words, end) = parseWords(line.substring(tags.last().range.last + 1))
            tags.forEach { m ->
                val t = tagMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                out += LrcLine(t, text, words, end)
            }
        }
        return out.sortedBy { it.timeMs }
    }

    /** Đọc phụ đề WebVTT thành các dòng có thời gian (bỏ thẻ, bỏ dòng lặp của phụ đề tự động) */
    fun parseVtt(vtt: String): List<LrcLine> {
        val out = ArrayList<LrcLine>()
        val time = Regex("(?:(\\d+):)?(\\d{2}):(\\d{2})[.,](\\d{3})\\s*-->")
        val lines = vtt.lines()
        var i = 0
        while (i < lines.size) {
            val m = time.find(lines[i])
            if (m == null) { i++; continue }
            val h = m.groupValues[1].ifEmpty { "0" }.toLong()
            val ms = h * 3_600_000 + m.groupValues[2].toLong() * 60_000 + m.groupValues[3].toLong() * 1000 + m.groupValues[4].toLong()
            i++
            val texts = ArrayList<String>()
            while (i < lines.size && lines[i].isNotBlank()) {
                texts += lines[i].replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&nbsp;", " ").trim()
                i++
            }
            val text = texts.lastOrNull { it.isNotBlank() } ?: continue
            if (out.lastOrNull()?.text == text) continue
            out += LrcLine(ms, text)
        }
        return out
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.setRequestProperty("User-Agent", UA)
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fromJson(o: JSONObject): LyricsResult? {
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced != null) parseLrc(synced).takeIf { it.size >= 3 }?.let { return LyricsResult.Synced(it) }
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        return plain?.let { LyricsResult.Plain(it) }
    }

    /** Một kết quả tìm lời trên LRCLIB (cho tìm thủ công) */
    data class Candidate(val name: String, val artist: String, val durationSec: Int, val synced: Boolean, val raw: JSONObject)

    suspend fun searchLrclib(query: String): List<Candidate> = withContext(Dispatchers.IO) {
        val arr = get("https://lrclib.net/api/search?q=${enc(query)}")?.let { JSONArray(it) } ?: return@withContext emptyList()
        (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { o ->
            if (fromJson(o) == null) return@mapNotNull null
            Candidate(o.optString("trackName"), o.optString("artistName"), o.optDouble("duration", 0.0).toInt(),
                o.optString("syncedLyrics").let { it.isNotBlank() && it != "null" }, o)
        }.sortedBy { if (it.synced) 0 else 1 }
    }

    private fun overrideFile(ctx: Context, mediaId: String) =
        File(File(ctx.filesDir, "lyrics").apply { mkdirs() }, "m_" + mediaId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    /** Lưu lời người dùng tự chọn cho bài này (ưu tiên hơn tìm tự động) */
    fun saveManual(ctx: Context, mediaId: String, raw: JSONObject) {
        try { overrideFile(ctx, mediaId).writeText(raw.toString()) } catch (_: Exception) {}
    }

    /** Lấy phụ đề YouTube làm lời */
    suspend fun fromYoutube(ytId: String): LyricsResult? {
        val vtt = try { NewPipeSource.captionsVtt(ytId) } catch (_: Exception) { null } ?: return null
        val lines = parseVtt(vtt)
        return if (lines.size >= 5) LyricsResult.Synced(lines) else null
    }

    /** Dùng phụ đề YouTube cho bài này và lưu lại */
    suspend fun useYoutubeCaptions(ctx: Context, mediaId: String, ytId: String): LyricsResult? {
        val vtt = try { NewPipeSource.captionsVtt(ytId) } catch (_: Exception) { null } ?: return null
        val lines = parseVtt(vtt)
        if (lines.size < 5) return null
        val lrc = lines.joinToString("\n") { l -> "[%02d:%02d.%02d]%s".format(l.timeMs / 60000, (l.timeMs / 1000) % 60, (l.timeMs % 1000) / 10, l.text) }
        saveManual(ctx, mediaId, JSONObject().put("syncedLyrics", lrc).put("source", "youtube"))
        return LyricsResult.Synced(lines)
    }

    suspend fun find(
        ctx: Context, mediaId: String, title: String, artist: String, durationMs: Long,
        ytId: String?, force: Boolean = false
    ): LyricsResult = withContext(Dispatchers.IO) {
        // 0) lời người dùng đã chọn cho bài này
        val ov = overrideFile(ctx, mediaId)
        if (ov.exists()) try {
            val o = JSONObject(ov.readText())
            fromJson(o)?.let { saveTwin(ov.parentFile!!, title, durationMs, o); return@withContext it }
        } catch (_: Exception) {}

        val dir = File(ctx.filesDir, "lyrics").apply { mkdirs() }
        val key = (cleanTitle(title) + "|" + realArtist(artist)).lowercase().hashCode().toString(16)
        val cache = File(dir, "$key.json")
        if (!force && cache.exists()) {
            try {
                val o = JSONObject(cache.readText())
                if (o.optBoolean("none")) {
                    // "v" cũ: lần tìm đó dùng cách đọc tên bài còn sai, bỏ qua để tìm lại
                    if (o.optInt("v") >= NONE_VERSION && System.currentTimeMillis() - o.optLong("at") < 3L * 86_400_000) {
                        fromTwin(dir, title, durationMs)?.let { return@withContext it.first }
                        return@withContext LyricsResult.NotFound
                    }
                } else fromJson(o)?.let { saveTwin(dir, title, durationMs, o); return@withContext it }
            } catch (_: Exception) {}
        }
        // cùng bài nhưng bản khác (YouTube / đã tải về) từng có lời: dùng chung
        fromTwin(dir, title, durationMs)?.let { (r, o) ->
            try { cache.writeText(o.toString()) } catch (_: Exception) {}
            return@withContext r
        }

        var found: Pair<LyricsResult, JSONObject>? = null
        var error: Exception? = null
        try { found = lookup(candidates(title, artist), durationMs) } catch (e: Exception) { error = e }

        // bài trên máy chưa rõ nguồn: tìm lại đúng bài đó trên YouTube để lấy tên, ca sĩ đầy đủ và phụ đề
        var yt = ytId
        if (found == null && yt == null && durationMs > 0) {
            val m = try { matchYoutube(title, artist, durationMs) } catch (_: Exception) { null }
            if (m != null) {
                yt = m.id
                val k = mediaId.removePrefix("local:")
                val p = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
                p.edit().putString("ytid_$k", m.id).apply {
                    if (realArtist(artist).isEmpty() && !p.contains("artist_$k")) putString("artist_$k", m.channel)
                }.apply()
                try { found = lookup(candidates(m.title, m.channel), durationMs) } catch (e: Exception) { error = e }
            }
        }
        // phụ đề YouTube
        if (found == null && yt != null) (fromYoutube(yt) as? LyricsResult.Synced)?.let { r ->
            found = r to JSONObject().put("syncedLyrics", toLrc(r.lines)).put("source", "youtube")
        }
        val ok = found
        if (ok == null) {
            // lỗi mạng thì không ghi nhớ là "không có lời"
            error?.let { throw it }
            try { cache.writeText(JSONObject().put("none", true).put("v", NONE_VERSION).put("at", System.currentTimeMillis()).toString()) } catch (_: Exception) {}
            return@withContext LyricsResult.NotFound
        }
        try { cache.writeText(ok.second.toString()) } catch (_: Exception) {}
        saveTwin(dir, title, durationMs, ok.second)
        ok.first
    }

    private const val NONE_VERSION = 2

    private fun toLrc(lines: List<LrcLine>) = lines.joinToString("\n") { l ->
        "[%02d:%02d.%02d]%s".format(java.util.Locale.US, l.timeMs / 60000, (l.timeMs / 1000) % 60, (l.timeMs % 1000) / 10, l.text) }

    // ---- dùng chung lời giữa các bản của cùng một bài ----
    private fun twinFile(dir: File, title: String) = signature(title).takeIf { it.length >= 8 }?.let { File(dir, "s_" + it.hashCode().toString(16) + ".json") }

    private fun saveTwin(dir: File, title: String, durationMs: Long, raw: JSONObject) {
        try { twinFile(dir, title)?.writeText(JSONObject().put("dur", durationMs).put("raw", raw).toString()) } catch (_: Exception) {}
    }

    private fun fromTwin(dir: File, title: String, durationMs: Long): Pair<LyricsResult, JSONObject>? = try {
        twinFile(dir, title)?.takeIf { it.exists() }?.let { f ->
            val o = JSONObject(f.readText())
            val d = o.optLong("dur")
            if (d > 0 && durationMs > 0 && kotlin.math.abs(d - durationMs) > 5_000) null
            else o.getJSONObject("raw").let { raw -> fromJson(raw)?.let { it to raw } }
        }
    } catch (_: Exception) { null }

    /** Tìm trên YouTube đúng bài này: cùng tên và lệch thời lượng không quá 3 giây */
    private suspend fun matchYoutube(title: String, artist: String, durationMs: Long): YtItem? {
        val sig = signature(title)
        if (sig.length < 6) return null
        val near = NewPipeSource.search((title + " " + realArtist(artist)).replace(Regex("\\s+"), " ").trim().take(120))
            .filter { kotlin.math.abs(it.durationSec * 1000 - durationMs) <= 3_000 }
        return near.firstOrNull { signature(it.title) == sig }
            ?: near.firstOrNull { val o = signature(it.title); o.contains(sig) || o.length >= 6 && sig.contains(o) }
    }

    /** Tìm trên LRCLIB theo các cách hiểu tên bài */
    private fun lookup(cands: List<Pair<String, String>>, durationMs: Long): Pair<LyricsResult, JSONObject>? {
        fun durOk(o: JSONObject) = durationMs <= 0 || kotlin.math.abs(o.optDouble("duration", 0.0) * 1000 - durationMs) < 12_000
        // có thời gian từng chữ (chữ chạy karaoke mượt nhất)
        fun byWord(o: JSONObject) = wordTag.containsMatchIn(o.optString("syncedLyrics"))
        var best: Pair<LyricsResult, JSONObject>? = null
        // 1) khớp chính xác (cần có tên ca sĩ)
        for ((a, t) in cands.filter { it.first.isNotBlank() }.take(4)) {
            val dur = if (durationMs > 0) "&duration=${durationMs / 1000}" else ""
            get("https://lrclib.net/api/get?artist_name=${enc(a)}&track_name=${enc(t)}$dur")?.let { txt ->
                val o = JSONObject(txt); fromJson(o)?.let { if (byWord(o)) return it to o; best = it to o }
            }
            if (best != null) break
        }
        // 2) tìm rộng: tên bài + ca sĩ, rồi chỉ tên bài; ưu tiên lời đồng bộ và thời lượng gần nhất
        val queries = LinkedHashSet<String>()
        cands.forEach { (a, t) -> queries += "$t $a".trim(); queries += t }
        // đã có lời theo dòng thì chỉ tìm thêm 2 lượt xem có bản theo từng chữ không
        for (q in queries.take(if (best?.first is LyricsResult.Synced) 2 else 6)) {
            val arr = get("https://lrclib.net/api/search?q=${enc(q)}")?.let { JSONArray(it) } ?: continue
            val hits = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { durOk(it) && fromJson(it) != null }
            hits.filter { byWord(it) && (durationMs <= 0 || kotlin.math.abs(it.optDouble("duration", 0.0) * 1000 - durationMs) <= 4_000) }
                .minByOrNull { kotlin.math.abs(it.optDouble("duration", 0.0) * 1000 - durationMs) }?.let { return fromJson(it)!! to it }
            if (best?.first is LyricsResult.Synced) continue
            hits.sortedWith(compareBy(
                    { if (it.optString("syncedLyrics").isNullOrBlank() || it.optString("syncedLyrics") == "null") 1 else 0 },
                    { if (durationMs > 0) kotlin.math.abs(it.optDouble("duration", 0.0) * 1000 - durationMs) else 0.0 }
                )).firstOrNull()?.let { return fromJson(it)!! to it }
        }
        return best
    }
}
