package com.playmusic.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.playmusic.app.data.repository.Lyrics
import com.playmusic.app.data.repository.LyricsResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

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
}
