package com.playmusic.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.playmusic.app.data.repository.Lyrics
import com.playmusic.app.data.repository.LyricsResult
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.net.URLDecoder

@RunWith(AndroidJUnit4::class)
class LyricsTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val online = "JACK - J97 | NGƯỜI DƯNG | Album TAM THÁI TỬ"
    private val file = "JACK - J97   NGƯỜI DƯNG   Album TAM THÁI TỬ"
    private fun log(s: String) = Log.i("InstTest", s)

    /** Tên file tải về (mất dấu "|") phải được hiểu giống tên trên YouTube */
    @Test fun downloadedNameReadsLikeOnlineName() {
        assertEquals(Lyrics.candidates(online, ""), Lyrics.candidates(file, "Không rõ nghệ sĩ"))
        assertTrue(Lyrics.candidates(file, "Không rõ nghệ sĩ").contains("JACK - J97" to "NGƯỜI DƯNG"))
        assertTrue(Lyrics.candidates(file, "Không rõ nghệ sĩ").none { it.first.contains("nghệ sĩ") })
        assertEquals(Lyrics.signature(online), Lyrics.signature(file))
        assertEquals(listOf("Jack" to "Người Dưng", "Người Dưng" to "Jack"), Lyrics.candidates("Jack - Người Dưng (Official MV)", "").take(2))
    }

    /** Tìm thật trên mạng bằng tên file; mạng máy thử lỗi thì chỉ ghi lại */
    @Test fun findsLyricsForDownloadedFile() = runBlocking {
        val r = try { Lyrics.find(ctx, "local:999001", file, "Không rõ nghệ sĩ", 227_000, null, force = true) } catch (e: Exception) {
            log("lời: máy thử không vào được mạng (${e.message})"); return@runBlocking }
        log("lời cho bản đã tải về: " + when (r) { is LyricsResult.Synced -> "có, ${r.lines.size} dòng, chạy theo từng chữ: ${r.lines.any { it.words.isNotEmpty() }}"
            is LyricsResult.Plain -> "có, không đồng bộ"; else -> "không thấy" })
        assertTrue("không tìm được lời", r is LyricsResult.Synced)
        // bản YouTube của cùng bài dùng lại lời đã tìm
        val twin = Lyrics.find(ctx, "yt:khac", online, "J97", 228_000, null)
        assertEquals((r as LyricsResult.Synced).lines.size, (twin as LyricsResult.Synced).lines.size)
    }

    // ---- Ưu tiên lời từng chữ (LRCLIB giả, không cần mạng) ----
    private val dir = File(ctx.filesDir, "lyrics")
    private val prefs = ctx.getSharedPreferences("playmusic", 0)
    private val realFetch = Lyrics.fetch
    private val mp3 = "local:999002"
    private val song = "CA SĨ THỬ   BÀI HÁT THỬ   Album CI"
    private val songYt = "CA SĨ THỬ | BÀI HÁT THỬ | Album CI"
    private val texts = listOf("Chiều nay gió nhẹ", "Qua hiên nhà vắng", "Em về ngang phố", "Còn ai đứng chờ", "Mưa rơi rất khẽ")
    private var requests = 0

    @Before fun clean() { dir.deleteRecursively(); prefs.edit().remove("lyoff_$mp3").apply(); requests = 0 }
    @After fun restore() { Lyrics.fetch = realFetch; clean() }

    private fun tag(ms: Int) = "%02d:%02d.%02d".format(java.util.Locale.US, ms / 60000, ms / 1000 % 60, ms % 1000 / 10)
    private fun record(artist: String, lines: List<String>, byWord: Boolean, shift: Int = 0) = JSONObject()
        .put("trackName", "BÀI HÁT THỬ").put("artistName", artist).put("duration", 200.0)
        .put("syncedLyrics", lines.mapIndexed { i, l ->
            val t = 10_000 + i * 5000 + shift
            "[${tag(t)}]" + if (byWord) l.split(" ").mapIndexed { k, w -> "<${tag(t + k * 400)}>$w" }.joinToString(" ") else l
        }.joinToString("\n"))
    private val byLine = record("CA SĨ THỬ", texts, false)
    private val byWord = record("THỬ", texts, true)

    /** LRCLIB giả: tìm chung chỉ ra lời theo dòng; tìm theo đúng tên bài và ca sĩ mới ra [hidden] */
    private fun serve(hidden: JSONObject?) { Lyrics.fetch = { u ->
        requests++
        val url = URLDecoder.decode(u, "UTF-8")
        when {
            "/api/get" in url -> null
            "track_name=" in url -> JSONArray(listOfNotNull(byLine, hidden)).toString()
            else -> JSONArray(listOf(byLine)).toString()
        }
    } }
    private fun open(id: String = mp3, title: String = song, onInterim: (LyricsResult) -> Unit = {}) =
        runBlocking { Lyrics.find(ctx, id, title, "Không rõ nghệ sĩ", 200_000, null, onInterim = onInterim) }
    private fun words(r: LyricsResult) = (r as LyricsResult.Synced).lines.any { it.words.isNotEmpty() }

    @Test fun freshMp3GetsWordTimedLyrics() {
        serve(byWord)
        val interim = ArrayList<LyricsResult>()
        assertTrue(words(open { interim += it }))
        assertFalse("phải hiện lời theo dòng trong lúc chờ", words(interim.single()))
    }

    /** Có thật với bài Người Dưng: bản từng chữ bị ghi sai thời lượng (120 thay vì 220 giây) và ngắt dòng khác */
    @Test fun wrongListedDurationAndLineBreaksStillMatch() {
        val joined = JSONObject(byLine.toString()).put("syncedLyrics", listOf(0, 2, 4).joinToString("\n") { i ->
            "[${tag(10_000 + i * 5000)}]" + texts.drop(i).take(2).joinToString(" ") })
        val hidden = JSONObject(byWord.toString()).put("duration", 120.0)
        Lyrics.fetch = { u -> if ("/api/get" in u) null else JSONArray(listOf(joined, hidden)).toString() }
        assertTrue(words(open()))
    }

    @Test fun mp3WithOldLineLyricsIsUpgraded() {
        serve(null); assertFalse(words(open()))
        // như máy đã dùng bản cũ: lời đã nhớ chưa có dấu "đã dò"
        dir.listFiles()!!.forEach { f -> f.writeText(f.readText().replace("wordAt", "cu")) }
        serve(byWord); assertTrue(words(open()))
        requests = 0; assertTrue(words(open())); assertEquals("lần sau không cần mạng", 0, requests)
    }

    @Test fun mp3WithLineLyricsTakesWordLyricsFoundByYoutubeVersion() {
        serve(null); assertFalse(words(open()))
        File(dir, "m_yt_khac.json").writeText(byWord.toString())
        assertTrue(words(open("yt:khac", songYt)))
        assertTrue(words(open()))
    }

    @Test fun lineLyricsStayWhenNoWordVersion() {
        serve(null); assertFalse(words(open()))
        requests = 0; assertFalse(words(open())); assertEquals("không dò lại mỗi lần mở", 0, requests)
    }

    @Test fun otherSongOrOtherTimingIsRejected() {
        serve(record("THỬ", List(5) { "Bài khác hoàn toàn số $it" }, true)); assertFalse(words(open()))
        clean()
        serve(record("THỬ", texts, true, shift = 6000)); assertFalse(words(open()))
    }

    @Test fun lyricsPickedByUserAreKept() {
        Lyrics.saveManual(ctx, mp3, byLine)
        serve(byWord); assertFalse(words(open()))
        clean()
        // chọn ở bản YouTube, bản MP3 dùng chung
        Lyrics.saveManual(ctx, "yt:khac", byLine)
        assertFalse(words(open("yt:khac", songYt)))
        assertFalse(words(open())); assertFalse(words(open()))
    }

    @Test fun lyricsPickedDuringSearchWin() {
        val pick = record("Tự chọn", listOf("Một hai ba", "Bốn năm sáu", "Bảy tám chín"), false)
        serve(byWord)
        val r = open { Lyrics.saveManual(ctx, mp3, pick) }
        assertEquals("Một hai ba", (r as LyricsResult.Synced).lines.first().text)
    }

    @Test fun lyricsWithUserTimingAreKept() {
        prefs.edit().putInt("lyoff_$mp3", 500).commit()
        serve(byWord); assertFalse(words(open()))
    }

    @Test fun networkErrorKeepsLineLyricsAndTriesAgain() {
        val ok = { serve(byWord); Lyrics.fetch }()
        Lyrics.fetch = { if ("track_name=" in it && "/search" in it) throw IOException("mất mạng") else ok(it) }
        assertFalse(words(open()))
        Lyrics.fetch = ok; assertTrue(words(open()))
    }
}
