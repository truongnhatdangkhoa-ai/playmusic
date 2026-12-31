package com.playmusic.app

import androidx.compose.ui.awt.ComposeWindow
import com.playmusic.app.data.repository.NewPipeSource
import com.playmusic.app.data.repository.LyricsResult
import com.playmusic.app.models.YtItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress

/** Tự chạy thử toàn bộ app rồi chụp màn hình: đặt biến môi trường PLAYMUSIC_SELFTEST là thư mục chứa kết quả */
class SelfTest(private val dir: File) {
    private val out = File(dir, "report.txt")
    private var shots = 0

    private fun log(s: String) { println(s); out.appendText(s + "\n") }

    /** Tạo nhạc thử trước khi app quét thư mục */
    fun prepare(music: File) {
        dir.mkdirs(); music.mkdirs(); out.delete(); File(dir, "FAILED").delete()
        // giọng ở giữa hai kênh, nhạc lệch hai bên: đủ để thử giảm giọng và tách beat
        val gen = "aevalsrc=0.25*sin(2*PI*440*t)+0.2*sin(2*PI*220*t)|0.25*sin(2*PI*440*t)+0.2*sin(2*PI*330*t):s=44100:d=24"
        for ((i, n) in listOf("Người Dưng", "Chiều nay gió nhẹ", "Bài thử số ba").withIndex())
            Ffmpeg.run("-f", "lavfi", "-i", gen, "-c:a", "aac", "-metadata", "title=$n", "-metadata", "artist=Ca sĩ $i", File(music, "$n.m4a").path)
        Ffmpeg.run("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=12", "-c:v", "mpeg4", "-q:v", "4", File(dir, "clip.mp4").path)
    }

    private var info: () -> String = { "" }
    private suspend fun until(what: String, sec: Int = 15, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + sec * 1000L
        while (!ok()) { if (System.currentTimeMillis() > end) error("hết thời gian chờ: $what; ${info()}"); delay(50) }
    }

    suspend fun run(app: App, window: () -> ComposeWindow) {
        suspend fun shot(name: String) {
            delay(700)
            val f = File(dir, "%02d_%s.png".format(++shots, name))
            withContext(Dispatchers.IO) {
                try { val w = window(); w.toFront(); javax.imageio.ImageIO.write(java.awt.Robot(w.graphicsConfiguration.device).createScreenCapture(w.bounds), "png", f) } catch (e: Exception) { log("  (không chụp được $name: $e)") }
            }
        }
        suspend fun step(name: String, must: Boolean = true, f: suspend () -> String) {
            try { log("OK    $name: ${f()}") }
            catch (e: Throwable) { app.testVideo = null; log((if (must) "FAIL  " else "BỎ QUA ") + "$name: $e\n" + e.stackTrace.take(6).joinToString("\n") { "      at $it" }); if (must) File(dir, "FAILED").writeText(name); shot("fail") }
        }
        info = { "vị trí ${app.pos}, phát ${app.playing}, hình ${app.videoFrames?.shown}, báo: ${app.status}, YouTube: ${app.proxy.lastError}" }
        delay(2500)
        step("Mở app, quét thư viện") {
            until("3 bài") { !app.scanning && app.songs.size == 3 }
            check(app.songs.any { it.title == "Người Dưng" && it.artist == "Ca sĩ 0" }) { app.songs.toString() }
            shot("home"); app.tab = Tab.LIBRARY; shot("library"); "${app.songs.size} bài, đọc đúng tên tiếng Việt"
        }
        step("Phát, dừng, tua, đổi tông và tốc độ") {
            app.play(app.songs, app.songs.indexOfFirst { it.title == "Người Dưng" })
            until("nhạc chạy") { app.pos > 1200 }
            app.toggle(); delay(300); val a = app.pos; delay(600); check(app.pos - a < 60) { "dừng mà vẫn chạy: $a -> ${app.pos}" }
            app.toggle(); until("chạy tiếp") { app.pos > a + 300 }
            app.seek(10_000); until("tua") { app.pos in 10_300..12_500 }
            app.setTone(2, 1.5f); val b = app.pos; val t0 = System.nanoTime(); delay(3000)
            val r = (app.pos - b) / ((System.nanoTime() - t0) / 1e6); check(r in 1.1..1.6) { "tốc độ thực $r" }
            app.setTone(0, 1f); app.play(app.songs, 0); val id0 = app.current!!.id; app.next(); until("bài kế") { app.pos in 300..4000 && app.current!!.id != id0 }; shot("playing")
            "tốc độ đo được %.2f".format(r)
        }
        step("Hết bài tự sang bài kế") {
            app.play(app.songs, 0); val id = app.current!!.id; app.seek(22_000); until("sang bài kế", 12) { app.current!!.id != id && app.pos > 200 }; app.current!!.title
        }
        val song = app.songs.first { it.title == "Người Dưng" }
        step("Lời và sân khấu karaoke") {
            val lrc = (0 until 6).joinToString("\n") { i -> "[00:%02d.00]<00:%02d.00>Chiều <00:%02d.60>nay <00:%02d.20>gió <00:%02d.90>nhẹ, <00:%02d.40>qua <00:%02d.00>hiên <00:%02d.40>nhà<00:%02d.80>".format(i * 4, i * 4, i * 4, i * 4 + 1, i * 4 + 1, i * 4 + 2, i * 4 + 3, i * 4 + 3, i * 4 + 3) }
            com.playmusic.app.data.repository.Lyrics.saveManual(app.ctx, song.id, org.json.JSONObject().put("syncedLyrics", lrc))
            app.play(song); until("lời") { app.lyrics is LyricsResult.Synced }; app.overlay = Overlay.NOW_PLAYING; app.seek(5000); shot("lyrics")
            app.overlay = Overlay.NONE; app.openKaraoke(song); until("karaoke chạy") { app.pos > 300 }; app.seek(1500); shot("karaoke")
            check(app.working != null || app.hasBeat(song)) { "không tự tạo beat" }; "đang tạo beat: ${app.working?.stage}"
        }
        step("Tách beat bằng AI") {
            val t0 = System.currentTimeMillis()
            until("beat", 420) { app.hasBeat(song) || app.working == null }
            check(app.hasBeat(song)) { "không tạo được beat: ${app.status}" }
            val f = app.beats.beatFile(song)!!; val d = Ffmpeg.probe(f.path)!!.durationMs; check(kotlin.math.abs(d - 24_000) < 1500) { "beat dài $d ms" }
            delay(500); check(app.karaMode == KaraMode.BEAT) { "không tự chuyển sang beat" }; app.setTone(-2); shot("karaoke_beat"); "${(System.currentTimeMillis() - t0) / 1000} giây cho bài 24 giây"
        }
        step("Toàn màn hình") { app.fullscreen = true; delay(2000); val w = window(); val b = w.graphicsConfiguration.bounds; check(w.isUndecorated && w.bounds == b) { "cửa sổ ${w.bounds}, màn hình $b" }; shot("karaoke_full"); app.fullscreen = false; delay(2000); check(!window().isUndecorated && app.playing) { "không trở lại như cũ" }; app.closeOverlay(); "được" }
        step("Ghép bản thu") {
            val voice = ShortArray(44100 * 8) { (Math.sin(it * 0.06) * 6000).toInt().toShort() }
            val f = app.newTakeFile(song)
            withContext(Dispatchers.IO) { Mixer(Take(song, song.path!!, voice, 3000.0, -2, true)).save(Mixer.Settings(), f) }
            app.refreshTakes(); check(app.takes.size == 1); val d = Ffmpeg.probe(f.path)!!.durationMs; check(d in 7800..8300) { "dài $d ms" }; app.tab = Tab.KARAOKE; shot("karaoke_tab"); f.name
        }
        step("Thu âm từ micro", must = false) { val r = Recorder(); delay(1500); r.anchor(0); r.stop() ?: error("không có mẫu nào"); "được" }
        step("Máy chủ phát nội bộ: tải theo khúc, tua, lưu tạm") {
            val src = File(song.path!!).readBytes()
            var hits = 0
            val srv = com.sun.net.httpserver.HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
            srv.createContext("/") { ex ->
                hits++; val (a, b) = Regex("bytes=(\\d+)-(\\d+)").find(ex.requestHeaders.getFirst("Range"))!!.destructured
                if (hits == 1) { ex.sendResponseHeaders(403, -1); ex.close(); return@createContext } // link cũ hết hạn
                val e = minOf(b.toInt(), src.size - 1); ex.responseHeaders.set("Content-Range", "bytes $a-$e/${src.size}")
                ex.sendResponseHeaders(206, e - a.toLong() + 1); ex.responseBody.use { it.write(src, a.toInt(), e - a.toInt() + 1) }
            }
            srv.start()
            val p = YtProxy(File(dir, "proxytest")) { _, _, _ -> "http://127.0.0.1:${srv.address.port}/x" }
            val pcm = withContext(Dispatchers.IO) { Ffmpeg.decode(p.url("abcdefghijk", "audio")) }
            check(pcm.size / 2 > 44100 * 23) { "thiếu nhạc: ${pcm.size / 88200} giây" }
            val f = withContext(Dispatchers.IO) { p.audioFile("abcdefghijk") }; check(f.readBytes().contentEquals(src)) { "file tạm khác bản gốc" }
            srv.stop(0); withContext(Dispatchers.IO) { Ffmpeg.decode(p.url("abcdefghijk", "audio")) }
            p.clearCache(); "$hits lượt tải"
        }
        step("Video chạy khớp tiếng") {
            app.pause(); app.play(app.songs, 0); app.testVideo = File(dir, "clip.mp4").path; app.overlay = Overlay.VIDEO
            until("hình", 20) { (app.videoFrames?.shown ?: 0) > 20 }; val n = app.videoFrames!!.shown; val p = app.pos; delay(3000)
            val fps = (app.videoFrames!!.shown - n) * 1000.0 / (app.pos - p); shot("video")
            val old = app.videoFrames; app.updateVideoHeight(480); until("đổi độ nét", 15) { app.videoFrames !== old && (app.videoFrames?.shown ?: 0) > 10 }; check(app.videoFrames!!.h == 480); app.pause(); app.pickingQuality = true; shot("video_480p"); app.pickingQuality = false; app.updateVideoHeight(720)
            app.testVideo = null; app.closeOverlay(); check(fps > 8) { "chỉ $fps hình/giây" }; "%.0f hình/giây".format(fps)
        }
        step("Video qua mạng chậm: tiếng đợi hình") {
            val src = File(dir, "clip.mp4").readBytes()
            val srv = com.sun.net.httpserver.HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
            srv.executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
            srv.createContext("/") { ex ->
                Thread.sleep(1500)
                val (a, b) = Regex("bytes=(\\d+)-(\\d+)").find(ex.requestHeaders.getFirst("Range"))!!.destructured
                val e = minOf(b.toInt(), src.size - 1); ex.responseHeaders.set("Content-Range", "bytes $a-$e/${src.size}")
                ex.sendResponseHeaders(206, e - a.toLong() + 1); ex.responseBody.use { it.write(src, a.toInt(), e - a.toInt() + 1) }
            }
            srv.start()
            val p = YtProxy(File(dir, "proxyvideo")) { _, _, _ -> "http://127.0.0.1:${srv.address.port}/x" }
            app.pause(); val old = app.videoFrames; app.testVideo = p.url("abcdefghijk", "v720"); app.play(app.songs, 0); app.overlay = Overlay.VIDEO
            until("bắt đầu mở hình", 5) { app.videoFrames !== old }; delay(700); val at = app.pos
            check(app.videoFrames!!.shown == 0 && at < 600) { "giờ chạy trước khi có hình: $at ms" }
            until("hình", 20) { (app.videoFrames?.shown ?: 0) > 30 }; val lag = app.videoFrames!!.lag
            check(app.pos > at + 500 && lag < 500) { "tiếng ${app.pos}, hình chậm $lag ms" }
            app.testVideo = null; app.closeOverlay(); srv.stop(0); "chờ đúng, hình chậm hơn tiếng $lag ms"
        }
        step("Phong cách và cài đặt") { app.tab = Tab.SETTINGS; app.updateStyle("ocean"); shot("settings"); app.updateDark(1); shot("settings_light"); app.updateDark(2); app.updateStyle("tim"); "đổi được" }
        step("Tìm YouTube", must = false) { app.tab = Tab.YOUTUBE; app.search("Người Dưng Jack"); until("kết quả", 30) { app.results.isNotEmpty() || app.searchError != null }; check(app.results.isNotEmpty()) { app.searchError ?: "" }; shot("youtube"); "${app.results.size} bài, bài đầu: ${app.results[0].title}" }
        step("Nghe YouTube", must = false) { app.play(app.results.map(Track::of), 0); until("nhạc YouTube", 45) { app.pos > 1500 }; app.current!!.title }
        step("Xem YouTube", must = false) { val old = app.videoFrames; app.openVideo(app.current!!); until("hình YouTube", 45) { app.videoFrames !== old && (app.videoFrames?.shown ?: 0) > 20 }; shot("youtube_video"); app.closeOverlay(); "có hình" }
        step("Tải YouTube", must = false) { val y: YtItem = app.results[1]; app.download(Track.of(y)); until("tải xong", 90) { y.id !in app.downloads }; check(app.isDownloaded(Track.of(y))) { app.status ?: "" }; y.title }
        step("Kiểm tra bản mới", must = false) { val i = withContext(Dispatchers.IO) { Update.check() }; check(Update.newer("1.0.80", "1.0.9") && !Update.newer("1.0.9", "1.0.9")); "đang dùng ${Update.version}, bản mới: ${i?.version}" }
        log(Log.text().lines().takeLast(60).joinToString("\n") { "   | $it" })
        if (!File(dir, "FAILED").exists()) log("ĐẠT")
    }
}
