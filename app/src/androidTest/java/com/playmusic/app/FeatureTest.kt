package com.playmusic.app

import android.content.ComponentName
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.playmusic.app.data.repository.MediaCache
import com.playmusic.app.models.YtItem
import com.playmusic.app.player.VolumeCtl
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Thử trên máy ảo các phần không thử được bằng cách bấm giao diện. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class FeatureTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun log(s: String) = Log.i("InstTest", s)
    private fun <T> main(f: () -> T): T { var r: T? = null; inst.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun waitFor(ms: Long, what: String, f: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (f()) return; Thread.sleep(100) }
        fail("hết thời gian chờ: $what")
    }

    /** Luồng YouTube giả: đếm số lần phải lấy từ mạng */
    @Test fun ytCacheReplaysWithoutNetwork() {
        MediaCache.setLimit(ctx, 256)
        val data = ByteArray(3_000_000) { (it * 31).toByte() }
        val opens = AtomicInteger()
        val net = DataSource.Factory {
            object : DataSource {
                private val d = ByteArrayDataSource(data)
                override fun addTransferListener(l: TransferListener) = d.addTransferListener(l)
                override fun open(s: DataSpec): Long { opens.incrementAndGet(); return d.open(s) }
                override fun read(b: ByteArray, o: Int, l: Int) = d.read(b, o, l)
                override fun getUri() = d.uri
                override fun close() = d.close()
            }
        }
        val url = "https://r1.googlevideo.com/videoplayback?itag=140&clen=${data.size}&expire=1"
        MediaCache.forget(ctx, "testid")
        val key = MediaCache.keyFor("testid", url)
        assertEquals("yt_testid_140", key)
        assertNull(MediaCache.keyFor("x", "file:///a.m4a"))
        MediaCache.remember(ctx, "testid", url)
        assertNull("chưa nghe thì chưa được coi là đã nhớ", MediaCache.completeUrl(ctx, "testid"))
        fun readAll(): ByteArray {
            val s = MediaCache.factory(ctx, net).createDataSource()
            s.open(DataSpec.Builder().setUri(Uri.parse(url)).setKey(key).build())
            val out = java.io.ByteArrayOutputStream(); val b = ByteArray(65536)
            while (true) { val n = s.read(b, 0, b.size); if (n == C.RESULT_END_OF_INPUT) break; out.write(b, 0, n) }
            s.close(); return out.toByteArray()
        }
        assertArrayEquals(data, readAll())
        val first = opens.get(); assertTrue(first >= 1)
        assertEquals(url, MediaCache.completeUrl(ctx, "testid"))
        assertArrayEquals(data, readAll())
        assertEquals("nghe lại không được đụng tới mạng", first, opens.get())
        assertTrue(MediaCache.usedBytes(ctx) >= data.size)
        // hạ giới hạn về 0: tắt và dọn sạch
        MediaCache.setLimit(ctx, 0)
        assertNull(MediaCache.completeUrl(ctx, "testid"))
        assertTrue(MediaCache.usedBytes(ctx) < data.size)
        MediaCache.setLimit(ctx, MediaCache.DEFAULT_MB)
        log("nhớ tạm: lần 1 lấy mạng $first lần, nghe lại 0 lần")
    }

    /** Giả làm Android Auto: duyệt cây nhạc rồi chọn một bài; sau đó kiểm tra chuyển bài mượt */
    @Test fun autoBrowseAndFade() {
        val b = main { MediaBrowser.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlayerService::class.java))).buildAsync() }.get(20, TimeUnit.SECONDS)
        fun kids(id: String): List<MediaItem> = main { b.getChildren(id, 0, 100, null) }.get(20, TimeUnit.SECONDS).value!!
        val root = main { b.getLibraryRoot(null) }.get(20, TimeUnit.SECONDS).value!!
        val top = kids(root.mediaId)
        log("Android Auto, gốc: " + top.joinToString { it.mediaMetadata.title.toString() })
        assertTrue(top.any { it.mediaId == "all" })
        val songs = kids("all")
        assertTrue("có ${songs.size} bài", songs.size >= 3)
        val pick = songs.first { it.mediaMetadata.title == "Bai Thu Hai" }
        // Android Auto chỉ gửi mã bài, không kèm địa chỉ phát
        main { b.setMediaItem(MediaItem.Builder().setMediaId(pick.mediaId).build()); b.prepare(); b.play() }
        waitFor(15_000, "phát bài chọn từ Android Auto") { main { b.isPlaying } }
        main {
            assertEquals("Bai Thu Hai", b.currentMediaItem?.mediaMetadata?.title.toString())
            assertEquals("phải xếp cả danh sách vào hàng đợi", songs.size, b.mediaItemCount)
        }
        log("Android Auto: phát được, hàng đợi ${main { b.mediaItemCount }} bài")
        // chuyển bài mượt
        main { VolumeCtl.paused = false; VolumeCtl.fadeSec = 6; b.seekTo(15_000) }
        Thread.sleep(700)
        val mid = main { PlayerService.current!!.volume }
        val dur = main { b.duration }
        main { b.seekTo(dur - 2500) }
        Thread.sleep(700)
        val end = main { PlayerService.current!!.volume }
        waitFor(20_000, "sang bài sau") { main { b.currentMediaItem?.mediaMetadata?.title.toString() != "Bai Thu Hai" } }
        Thread.sleep(300)
        val begin = main { PlayerService.current!!.volume }
        waitFor(20_000, "âm lượng trở lại bình thường") { main { PlayerService.current!!.volume > 0.99f } }
        log("chuyển mượt: giữa bài %.2f, cuối bài %.2f, đầu bài sau %.2f".format(mid, end, begin))
        assertEquals(1f, mid, 0.01f); assertTrue(end < 0.8f); assertTrue(begin < 0.8f)
        main { VolumeCtl.fadeSec = 0; b.pause() }
        assertEquals(1f, main { PlayerService.current!!.volume }, 0.01f)
        main { b.release() }
    }

    @Test fun videoGoesPictureInPicture() {
        val f = java.io.File(ctx.cacheDir, "clip.mp4")
        inst.uiAutomation.executeShellCommand("cat /data/local/tmp/clip.mp4").use { p ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(p).use { i -> f.outputStream().use { i.copyTo(it) } }
        }
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var act: MainActivity; lateinit var vm: PlayerVM
            sc.onActivity { act = it; vm = ViewModelProvider(it)[PlayerVM::class.java]
                vm.openVideoFile(YtItem("t", "Video thử", "CI", 60, "", ""), Uri.fromFile(f)) }
            waitFor(20_000, "video chạy") { main { vm.videoPlaying } }
            Thread.sleep(1500)
            inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            waitFor(10_000, "vào chế độ thu nhỏ") { main { act.isInPictureInPictureMode && vm.inPip } }
            val p0 = main { vm.videoPlayer!!.currentPosition }; Thread.sleep(2500); val p1 = main { vm.videoPlayer!!.currentPosition }
            log("video thu nhỏ: chạy tiếp từ $p0 tới $p1 ms")
            assertTrue("video phải chạy tiếp ($p0 -> $p1)", p1 > p0 + 1000)
            Thread.sleep(500)
            ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor(10_000, "phóng to lại") { main { !act.isInPictureInPictureMode && !vm.inPip } }
            Thread.sleep(1500)
            main {
                assertEquals("không được ép xoay ngang sau khi thu nhỏ", android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, act.requestedOrientation)
                assertTrue(vm.videoPlaying); vm.closeVideo()
            }
        }
    }
}
