package com.playmusic.app

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.playmusic.app.models.Song
import com.playmusic.app.models.YtItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Các lỗi "bấm mà không đúng ý" đã sửa: mỗi bài thử tái hiện một lỗi. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PressFixTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun <T> main(f: () -> T): T { var r: T? = null; inst.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun waitFor(ms: Long, what: String, f: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (main(f)) return; Thread.sleep(100) }
        fail("hết thời gian chờ: $what")
    }

    private fun withApp(block: (PlayerVM, List<Song>) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var vm: PlayerVM
            sc.onActivity { vm = ViewModelProvider(it)[PlayerVM::class.java] }
            waitFor(20_000, "nạp thư viện") { vm.library.size >= 3 && PlayerService.current != null }
            val songs = main { vm.library.filter { it.durationMs > 20_000 } }
            assertTrue("cần ít nhất 3 bài thử", songs.size >= 3)
            try { block(vm, songs) } finally { main { vm.closeVideo(); vm.applyShuffle(false); PlayerService.current?.pause() } }
        }
        Log.i("InstTest", "bấm đúng ý: xong một bài thử")
    }

    /** Bài hỏng hoặc đã bị xóa: phải tự sang bài kế, không đứng im */
    @Test fun brokenSongIsSkipped() = withApp { vm, songs ->
        val bad = songs[0].copy(mediaId = "local:999999999", uri = Uri.parse("content://media/external/audio/media/999999999"), title = "Bài hỏng")
        main { vm.playList(listOf(bad, songs[1]), 0, false, "thử") }
        waitFor(15_000, "tự sang bài kế khi bài đầu hỏng") { vm.isPlaying && vm.current?.mediaId == songs[1].mediaId }
    }

    /** Thêm vào hàng đợi khi đang nghe YouTube không được cắt ngang bài đang nghe */
    @Test fun queueingKeepsYoutubePlaying() = withApp { vm, songs ->
        main { PlayerService.current!!.apply { setMediaItem(MediaItem.Builder().setMediaId("yt:thu").setUri(songs[0].uri).build()); prepare(); play() } }
        waitFor(15_000, "phát bài YouTube giả") { vm.isPlaying && vm.current?.mediaId == "yt:thu" }
        main { vm.addToQueue(songs[1]) }
        Thread.sleep(1200)
        main {
            assertEquals("yt:thu", vm.current?.mediaId)
            assertEquals(2, vm.queue.size)
        }
    }

    /** "Phát tiếp theo" phải đúng là bài kế, kể cả khi đang bật ngẫu nhiên */
    @Test fun playNextIsNextEvenWhenShuffled() = withApp { vm, songs ->
        repeat(6) { k ->
            main { vm.playList(songs, 0, true, "thử") }
            waitFor(15_000, "phát ngẫu nhiên") { vm.isPlaying && vm.queue.size == songs.size && PlayerService.current!!.shuffleModeEnabled }
            main { vm.playNextSong(songs[1]) }
            waitFor(5_000, "thêm bài") { PlayerService.current!!.mediaItemCount == songs.size + 1 }
            main { PlayerService.current!!.let { assertEquals("lần $k", it.currentMediaItemIndex + 1, it.nextMediaItemIndex) } }
        }
    }

    /** Kéo thanh thời gian: vị trí hiện ra phải đổi ngay, không giật về chỗ cũ */
    @Test fun seekShowsNewPositionAtOnce() = withApp { vm, songs ->
        main { vm.playList(songs, 0, false, "thử") }
        waitFor(15_000, "phát nhạc") { vm.isPlaying }
        main { vm.seekTo(9_000); assertEquals(9_000L, vm.positionMs) }
    }

    /** Nhạc và video không được kêu cùng lúc */
    @Test fun musicAndVideoNeverPlayTogether() = withApp { vm, songs ->
        val f = java.io.File(ctx.cacheDir, "clip.mp4")
        assertTrue("thiếu video thử", f.exists())
        main { vm.playList(songs, 0, false, "thử") }
        waitFor(15_000, "phát nhạc") { vm.isPlaying }
        main { vm.openVideoFile(YtItem("t", "Video thử", "CI", 60, "", ""), Uri.fromFile(f)) }
        waitFor(15_000, "video chạy thì nhạc dừng") { vm.videoPlaying && !vm.isPlaying }
        main { vm.togglePlay() }
        waitFor(15_000, "bật lại nhạc thì video dừng") { vm.isPlaying && !vm.videoPlaying }
        Thread.sleep(500)
        main { assertFalse(vm.isPlaying && vm.videoPlaying) }
    }
}

class ArtSizeTest {
    /** Ảnh bìa lớn phải được thu nhỏ khi giải mã (3000x3000 giữ nguyên tốn 36 MB mỗi ảnh) */
    @Test fun bigCoversAreShrunk() {
        assertEquals(8, com.playmusic.app.ui.components.ArtCache.sampleSize(3000, 3000, 200))
        assertEquals(4, com.playmusic.app.ui.components.ArtCache.sampleSize(3000, 3000, 720))
        assertEquals(1, com.playmusic.app.ui.components.ArtCache.sampleSize(480, 360, 200))
        assertEquals(0, com.playmusic.app.ui.components.ArtCache.level(156))
        assertEquals(2, com.playmusic.app.ui.components.ArtCache.level(1080))
    }
}
