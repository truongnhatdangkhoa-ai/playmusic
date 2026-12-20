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
data class LrcLine(val timeMs: Long, val text: String)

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

    /** Bỏ phần thừa trong tên bài YouTube: (Official MV), [Lyrics], | Album..., ft. ... */
    fun cleanTitle(t: String): String = t
        .replace(Regex("[\\(\\[【].*?[\\)\\]】]"), " ")
        .replace(Regex("(?i)\\b(official|music video|mv|lyrics?|audio|visualizer|video|4k|hd)\\b"), " ")
        .substringBefore("|").substringBefore("｜")
        .replace(Regex("(?i)\\s(ft\\.?|feat\\.?)\\s.*$"), "")
        .replace(Regex("\\s+"), " ").trim(' ', '-', '–', '•')

    /** Đoán (ca sĩ, tên bài) từ tên + nghệ sĩ/kênh. Dạng "Ca sĩ - Tên bài" được tách ra. */
    fun guess(title: String, artist: String): Pair<String, String> {
        val t = cleanTitle(title)
        val parts = t.split(Regex("\\s[-–]\\s"), limit = 2)
        if (parts.size == 2 && parts[0].length in 2..40) return parts[0].trim() to parts[1].trim()
        return Taste.cleanArtist(artist) to t
    }

    fun parseLrc(lrc: String): List<LrcLine> {
        val out = ArrayList<LrcLine>()
        val tag = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        lrc.lineSequence().forEach { line ->
            val tags = tag.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val text = line.substring(tags.last().range.last + 1).trim()
            tags.forEach { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
                out += LrcLine(min * 60_000 + sec * 1000 + ms, text)
            }
        }
        return out.sortedBy { it.timeMs }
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

    suspend fun find(ctx: Context, title: String, artist: String, durationMs: Long, force: Boolean = false): LyricsResult =
        withContext(Dispatchers.IO) {
            val (a, t) = guess(title, artist)
            val key = (a + "|" + t).lowercase().hashCode().toString(16)
            val dir = File(ctx.filesDir, "lyrics").apply { mkdirs() }
            val cache = File(dir, "$key.json")
            if (!force && cache.exists()) {
                try {
                    val o = JSONObject(cache.readText())
                    if (o.optBoolean("none")) {
                        if (System.currentTimeMillis() - o.optLong("at") < 7L * 86_400_000) return@withContext LyricsResult.NotFound
                    } else fromJson(o)?.let { return@withContext it }
                } catch (_: Exception) {}
            }
            var result: LyricsResult? = null
            var raw: JSONObject? = null
            try {
                // 1) khớp chính xác (có thời lượng)
                val dur = if (durationMs > 0) "&duration=${durationMs / 1000}" else ""
                get("https://lrclib.net/api/get?artist_name=${enc(a)}&track_name=${enc(t)}$dur")?.let {
                    raw = JSONObject(it); result = fromJson(raw!!)
                }
                // 2) tìm theo tên bài + ca sĩ, rồi chỉ theo tên bài; ưu tiên bản có lời đồng bộ và thời lượng gần nhất
                if (result == null) {
                    for (q in listOf("track_name=${enc(t)}&artist_name=${enc(a)}", "q=${enc(t)}")) {
                        val arr = get("https://lrclib.net/api/search?$q")?.let { JSONArray(it) } ?: continue
                        val items = (0 until arr.length()).map { arr.getJSONObject(it) }
                        val best = items.sortedWith(compareBy(
                            { if (it.optString("syncedLyrics").isNullOrBlank() || it.optString("syncedLyrics") == "null") 1 else 0 },
                            { if (durationMs > 0) kotlin.math.abs(it.optDouble("duration", 0.0) * 1000 - durationMs) else 0.0 }
                        )).firstOrNull { durationMs <= 0 || kotlin.math.abs(it.optDouble("duration", 0.0) * 1000 - durationMs) < 15_000 }
                        if (best != null) {
                            fromJson(best)?.let { raw = best; result = it }
                        }
                        if (result != null) break
                    }
                }
            } catch (e: Exception) {
                // lỗi mạng: không lưu "không tìm thấy" để lần sau thử lại
                return@withContext result ?: throw e
            }
            try {
                if (result != null && raw != null) cache.writeText(raw.toString())
                else cache.writeText(JSONObject().put("none", true).put("at", System.currentTimeMillis()).toString())
            } catch (_: Exception) {}
            result ?: LyricsResult.NotFound
        }
}
