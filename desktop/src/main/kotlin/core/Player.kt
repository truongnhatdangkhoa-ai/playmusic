package com.playmusic.app

import com.playmusic.app.player.AudioCore
import java.util.concurrent.locks.ReentrantLock
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.withLock
import kotlin.math.exp

/** Nơi phát âm thanh ra loa; máy không có loa thì đếm giờ để lời và video vẫn chạy */
private interface Out {
    fun write(b: ByteArray, n: Int)
    fun played(): Long            // số khung đã ra loa
    fun pause(); fun resume(); fun close()
}

private class SpeakerOut(private val line: SourceDataLine) : Out {
    override fun write(b: ByteArray, n: Int) { var o = 0; while (o < n && line.isOpen) { val w = line.write(b, o, n - o); if (w <= 0) Thread.sleep(5); o += w } }
    override fun played() = line.longFramePosition
    override fun pause() = line.stop()
    override fun resume() = line.start()
    override fun close() { line.stop(); line.flush(); line.close() }
}

private class SilentOut : Out {
    private var written = 0L; private var base = 0L; private var since = 0L; @Volatile private var closed = false
    @Synchronized override fun played() = minOf(written, base + if (since > 0) (System.nanoTime() - since) * 44100 / 1_000_000_000 else 0)
    override fun write(b: ByteArray, n: Int) { while (!closed && written - played() > 8820) Thread.sleep(10); synchronized(this) { written += n / 4 } }
    @Synchronized override fun pause() { base = played(); since = 0 }
    @Synchronized override fun resume() { if (since == 0L) since = System.nanoTime() }
    override fun close() { closed = true }
}

/** Trình phát: ffmpeg giải mã, app xử lý (giảm giọng, cân bằng, âm lượng) rồi đưa ra loa. */
class Player(private val onEnd: () -> Unit, private val onError: (String) -> Unit) {
    @Volatile var volume = 1f
    /** triệt giọng nằm giữa hai kênh */
    @Volatile var cutVocal = false
    @Volatile var level = false
    @Volatile var playing = false; private set
    @Volatile var semitone = 0; private set
    @Volatile var speed = 1f; private set
    @Volatile var source: String? = null; private set
    /** đang phát nhưng tạm im để đợi hình của video */
    @Volatile private var held = false
    fun hold() = lock.withLock { if (playing && !held) { held = true; s?.out?.pause() } }
    fun release() = lock.withLock { if (held) { held = false; if (playing) s?.out?.resume() } }
    private val lock = ReentrantLock()
    private var s: Session? = null
    @Volatile private var idlePos = 0L

    val positionMs: Long get() = s?.position() ?: idlePos

    fun load(src: String, startMs: Long = 0, play: Boolean = true) = lock.withLock { source = src; begin(startMs, play) }

    private fun begin(at: Long, play: Boolean) {
        s?.kill()
        idlePos = at.coerceAtLeast(0)
        playing = play
        s = Session(source ?: return, idlePos, speed).also { if (play && !held) it.out.resume(); it.start() }
    }

    fun pause() = lock.withLock { playing = false; s?.out?.pause(); Unit }
    fun resume() = lock.withLock { val x = s; if (x == null || x.finished) begin(0, true) else { playing = true; if (!held) x.out.resume() } }
    fun toggle() = if (playing) pause() else resume()
    fun seek(ms: Long) = lock.withLock { if (source != null) begin(ms, playing) }
    fun setTone(semi: Int, sp: Float) = lock.withLock {
        if (semi == semitone && sp == speed) return@withLock
        val at = positionMs; semitone = semi; speed = sp
        if (source != null) begin(at, playing)
    }
    fun stop() = lock.withLock { s?.kill(); s = null; source = null; playing = false; idlePos = 0 }

    private fun openOut(): Out = try {
        val f = AudioFormat(44100f, 16, 2, true, false)
        val line = AudioSystem.getLine(DataLine.Info(SourceDataLine::class.java, f)) as SourceDataLine
        line.open(f, 44100 * 4 / 5) // đệm 0,2 giây
        SpeakerOut(line)
    } catch (_: Exception) { SilentOut() }

    private inner class Session(val src: String, val startMs: Long, val sp: Float) : Thread("player") {
        val out = openOut()
        @Volatile var dead = false
        @Volatile var finished = false
        private var proc: Process? = null
        init { isDaemon = true; priority = MAX_PRIORITY }

        fun position() = startMs + (out.played() * 1000.0 / 44100 * sp).toLong()
        fun kill() { dead = true; proc?.destroyForcibly(); try { out.close() } catch (_: Exception) {} }

        override fun run() {
            val filter = Ffmpeg.toneFilter(semitone, sp)
            val err = StringBuilder()
            var total = 0L
            try {
                val p = Ffmpeg.start("-ss", "%.3f".format(java.util.Locale.US, startMs / 1000.0), "-i", src, "-vn",
                    *(if (filter != null) arrayOf("-af", filter) else emptyArray()), "-f", "s16le", "-ar", "44100", "-ac", "2", "pipe:1")
                proc = p
                if (dead) { p.destroyForcibly(); return }
                Thread { try { err.append(p.errorStream.bufferedReader().readText()) } catch (_: Exception) {} }.apply { isDaemon = true; start() }
                val b = ByteArray(4096)
                val lev = AudioCore.Leveler(44100, 2); val fr = FloatArray(2)
                val alpha = (1.0 - exp(-2.0 * Math.PI * 150.0 / 44100)).toFloat(); var low = 0f
                val input = p.inputStream
                while (!dead) {
                    val n = input.readNBytes(b, 0, b.size) and 3.inv()
                    if (n <= 0) break
                    val vol = volume; val cut = cutVocal; val lv = level
                    if (vol != 1f || cut || lv) for (i in 0 until n step 4) {
                        var l = ((b[i].toInt() and 0xFF) or (b[i + 1].toInt() shl 8)).toFloat()
                        var r = ((b[i + 2].toInt() and 0xFF) or (b[i + 3].toInt() shl 8)).toFloat()
                        if (cut) { // giống bản điện thoại: bỏ phần giữa, giữ âm trầm
                            val mid = (l + r) * 0.5f; val side = (l - r) * 0.5f * 1.3f
                            low += alpha * (mid - low); l = low + side; r = low - side
                        }
                        if (lv) { fr[0] = l; fr[1] = r; lev.frame(fr); l = fr[0]; r = fr[1] }
                        val a = AudioCore.clip(l * vol).toInt(); val c = AudioCore.clip(r * vol).toInt()
                        b[i] = a.toByte(); b[i + 1] = (a shr 8).toByte(); b[i + 2] = c.toByte(); b[i + 3] = (c shr 8).toByte()
                    }
                    out.write(b, n); total += n / 4
                }
                // chờ loa phát hết phần còn trong bộ đệm
                val limit = System.nanoTime() + 3_000_000_000
                while (!dead && total > 0 && out.played() < total - 500 && (System.nanoTime() < limit || !playing)) sleep(20)
                if (dead) return
                finished = true
                if (total == 0L && startMs == 0L) { playing = false; Thread.sleep(100); onError(err.lines().firstOrNull { it.isNotBlank() }?.take(200) ?: "Không phát được bài này") }
                else onEnd()
            } catch (e: Exception) { if (!dead) { finished = true; playing = false; onError(e.message ?: e.javaClass.simpleName) } }
            finally { proc?.destroyForcibly() }
        }
    }
}

/** Khung hình video: ffmpeg giải mã, hiện đúng lúc theo đồng hồ của [clock] (âm thanh) */
class VideoFrames(private val src: String, private val startMs: Long, val w: Int, val h: Int, private val clock: () -> Long, private val onFail: () -> Unit = {}, private val onFrame: (ByteArray) -> Unit) : Thread("video") {
    companion object { const val FPS = 30 }
    @Volatile private var dead = false
    @Volatile private var proc: Process? = null
    @Volatile private var sock: java.net.Socket? = null
    @Volatile var shown = 0; private set
    @Volatile private var lastAt = 0L
    /** luồng hình đã hết hoặc bị đứt sau khi chạy được */
    @Volatile var ended = false; private set
    /** hình đang chậm hơn tiếng bao nhiêu mili giây */
    val lag: Long get() = if (shown == 0 || ended) 0 else clock() - lastAt
    @Volatile private var door: java.net.ServerSocket? = null
    init { isDaemon = true; start() }
    private fun shut() { proc?.destroyForcibly(); try { door?.close(); sock?.close() } catch (_: Exception) {} }
    fun kill() { dead = true; shut() }

    /** Mở không được thì thử lại từ đúng chỗ tiếng đang phát */
    override fun run() {
        for (i in 0..2) {
            if (dead) return
            show(if (i == 0) startMs else clock())
            if (dead) return
            if (shown > 0) { ended = true; return }
            try { sleep(500L * (i + 1)) } catch (_: InterruptedException) { return }
        }
        if (!dead) onFail()
    }

    private val t0 = System.nanoTime()
    private fun show(startMs: Long) {
        try {
            // hình đi qua cổng nội bộ thay vì ống dẫn: ống dẫn của Java trên Windows chỉ 4 KB, không kịp 30 hình/giây
            val door = java.net.ServerSocket().apply { receiveBufferSize = 1 shl 22; bind(java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 1) }
            this.door = door
            // chỉ đọc đủ phần đầu để biết loại hình rồi chạy ngay, mặc định ffmpeg đọc tới 5 MB
            val p = Ffmpeg.start("-y", "-probesize", "300000", "-analyzeduration", "300000", "-fpsprobesize", "0", "-ss", "%.3f".format(java.util.Locale.US, startMs / 1000.0), "-i", src, "-an",
                "-vf", "fps=$FPS,scale=$w:$h:force_original_aspect_ratio=decrease,pad=$w:$h:(ow-iw)/2:(oh-ih)/2", "-f", "rawvideo", "-pix_fmt", "bgra", "tcp://127.0.0.1:${door.localPort}")
            proc = p
            if (dead) { p.destroyForcibly(); return }
            Thread { try { p.errorStream.bufferedReader().lineSequence().take(8).forEach { if (!dead) Log.add("ffmpeg hình: $it") }; p.errorStream.readAllBytes() } catch (_: Exception) {} }.apply { isDaemon = true; start() }
            // ffmpeg hỏng trước khi nối được thì thôi chờ
            Thread { try { p.waitFor() } catch (_: Exception) {}; Thread.sleep(300); try { door.close() } catch (_: Exception) {} }.apply { isDaemon = true; start() }
            val link = door.accept(); sock = link
            val size = w * h * 4; var last = 0L
            var i = 0L
            val input = link.getInputStream()
            // hai vùng nhớ luân phiên: vùng đang hiện không bị ghi đè
            val bufs = Array(2) { ByteArray(size) }
            while (!dead) {
                val b = bufs[(i % 2).toInt()]
                if (input.readNBytes(b, 0, size) < size) break
                val at = startMs + i * 1000 / FPS
                i++; lastAt = at
                while (!dead && clock() < at) sleep((at - clock()).coerceIn(1, 40))
                // trễ thì bỏ bớt khung cho kịp tiếng, nhưng luôn có hình mới ít nhất mỗi 0,2 giây
                val now = System.nanoTime() / 1_000_000
                if (clock() - at > 120 && now - last < 200) continue
                if (!dead) { onFrame(b); if (shown++ == 0) Log.add("hình đầu tiên ${w}x$h tại ${at / 1000} giây, sau ${(System.nanoTime() - t0) / 1_000_000} ms"); last = now }
            }
        } catch (_: Exception) {} finally { shut() }
    }
}
