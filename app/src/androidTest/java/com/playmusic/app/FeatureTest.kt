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

    /** Video nền karaoke (dùng video giả có sẵn): bám theo nhạc, không có tiếng, lỗi thì về ảnh bìa */
    @Test fun karaokeVideoFollowsMusic() {
        val f = java.io.File(ctx.cacheDir, "clip.mp4")
        assertTrue("thiếu video thử", f.exists())
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var act: MainActivity; lateinit var vm: PlayerVM
            sc.onActivity { act = it; vm = ViewModelProvider(it)[PlayerVM::class.java] }
            waitFor(20_000, "thư viện") { main { vm.library.any { it.title == "Bai Thu Mot" } } }
            val song = main { vm.library.first { it.title == "Bai Thu Mot" } }
            val prefs = ctx.getSharedPreferences("playmusic", android.content.Context.MODE_PRIVATE)
            val key = "ytid_${song.uri.lastPathSegment}"
            prefs.edit().putString(key, "giaLap").commit()
            val lrc = (0 until 40).joinToString("\n") { "[%02d:%02d.00]Chiều nay gió nhẹ qua hiên nhà".format(it * 5 / 60, it * 5 % 60) }
            com.playmusic.app.data.repository.Lyrics.saveManual(ctx, song.mediaId, org.json.JSONObject().put("syncedLyrics", lrc))
            val b = vm.karaBackdrop
            var bad = false
            fun drift() = main { vm.livePosition() - b.player!!.currentPosition }
            fun synced(what: String) {
                waitFor(15_000, "$what: hình khớp nhạc") { main { b.visible && b.player != null } && kotlin.math.abs(drift()) < 150 }
                Thread.sleep(1500)
                val d = drift(); log("video nền, $what: lệch $d ms"); assertTrue("$what lệch $d ms", kotlin.math.abs(d) < 250)
            }
            try {
                main {
                    b.source = { id, _ -> assertEquals("giaLap", id); if (bad) throw java.io.IOException("mất mạng giả") else Uri.fromFile(f).toString() }
                    vm.updateKaraVideo(true); vm.playList(listOf(song), 0); vm.showKaraoke = true
                }
                waitFor(20_000, "nhạc chạy") { main { vm.isPlaying } }
                synced("lúc đầu")
                main { assertNull("video nền không được có tiếng", b.player!!.audioFormat); assertEquals(0f, b.player!!.volume) }
                log("KARA_READY"); Thread.sleep(5000)
                main { act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
                Thread.sleep(3000); synced("xoay ngang"); log("KARA_LAND"); Thread.sleep(5000)
                main { act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                Thread.sleep(2000)
                main { vm.seekTo(40_000) }; synced("tua tới")
                main { vm.seekTo(5_000) }; synced("tua lui")
                main { vm.togglePlay() }
                waitFor(5_000, "video dừng theo nhạc") { main { !vm.isPlaying && !b.player!!.isPlaying } }
                val p0 = main { b.player!!.currentPosition }; Thread.sleep(1500)
                assertEquals("đang dừng thì hình đứng yên", p0, main { b.player!!.currentPosition })
                main { vm.togglePlay() }; synced("phát tiếp")
                main { PlayerService.current!!.setPlaybackSpeed(1.5f) }; Thread.sleep(3000); synced("tốc độ 1.5x")
                main { PlayerService.current!!.setPlaybackSpeed(1f) }
                main { vm.updateKaraVideo(false) }
                waitFor(5_000, "tắt nền video") { main { b.player == null && !b.visible } }
                assertTrue("tắt nền video thì nhạc vẫn chạy", main { vm.isPlaying })
                bad = true
                main { vm.updateKaraVideo(true) }; Thread.sleep(3000)
                main { assertFalse("lỗi mạng thì hiện ảnh bìa", b.visible); assertTrue(vm.isPlaying) }
                log("video nền: tắt công tắc và lỗi mạng đều về ảnh bìa, nhạc không dừng")
            } finally {
                main { vm.exitKaraoke(); vm.updateKaraVideo(true); if (vm.isPlaying) vm.togglePlay() }
                prefs.edit().remove(key).commit()
            }
        }
    }

    @Test fun videoGoesPictureInPicture() {
        val f = java.io.File(ctx.cacheDir, "clip.mp4")
        assertTrue("thiếu video thử", f.exists()) // kịch bản smoke.py chép sẵn
        ActivityScenario.launch(MainActivity::class.java).use { sc ->
            lateinit var act: MainActivity; lateinit var vm: PlayerVM
            sc.onActivity { act = it; vm = ViewModelProvider(it)[PlayerVM::class.java]
                vm.openVideoFile(YtItem("t", "Video thử", "CI", 60, "", ""), Uri.fromFile(f)) }
            waitFor(20_000, "video chạy") { main { vm.videoPlaying } }
            Thread.sleep(1500)
            log("PIP_READY") // smoke.py thấy dòng này thì bấm nút Home
            waitFor(20_000, "vào chế độ thu nhỏ") { main { act.isInPictureInPictureMode && vm.inPip } }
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
