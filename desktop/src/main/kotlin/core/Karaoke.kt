package com.playmusic.app

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.playmusic.app.karaoke.SpleeterCore
import com.playmusic.app.player.AudioCore
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.security.MessageDigest
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlin.math.abs

/** Tách giọng bằng cùng mô hình với bản điện thoại, chạy ngay trên máy tính */
class BeatMaker(dir: File) {
    // gói mô hình và mã băm giống KaraokeEngine của bản Android
    private val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/source-separation-models/sherpa-onnx-spleeter-2stems-fp16.tar.bz2"
    private val files = mapOf(
        "vocals.fp16.onnx" to "24cef84aedcd1fe87c0b743ef3370ad34dc1fabf6c9014d6128a75a538c7b668",
        "accompaniment.fp16.onnx" to "d14cea55793cc531a5875f5f4da08207d1c5ab9292e8e0099a104eecb014fcc0",
    )
    private val model = File(dir, "model")
    private val beats = File(dir, "beats").apply { mkdirs() }

    private fun key(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")
    fun beatFile(t: Track): File? = File(beats, key(t.id) + ".m4a").takeIf { it.length() > 0 }
    fun list(): List<Track> = (beats.listFiles() ?: emptyArray()).filter { it.extension == "json" }.sortedByDescending { it.lastModified() }
        .mapNotNull { f -> try { Track.of(JSONObject(f.readText())).takeIf { beatFile(it) != null } } catch (_: Exception) { null } }
    fun delete(t: Track) { File(beats, key(t.id) + ".json").delete(); File(beats, key(t.id) + ".m4a").delete() }

    private fun ready() = files.keys.all { File(model, it).length() > 1_000_000 }

    private fun download(cancel: () -> Boolean, onProgress: (Float) -> Unit) {
        model.mkdirs()
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        try {
            if (c.responseCode != 200) error("Không tải được mô hình (HTTP ${c.responseCode})")
            val total = c.contentLengthLong.coerceAtLeast(1); var got = 0L
            val counting = object : java.io.FilterInputStream(c.inputStream) {
                override fun read() = super.read().also { if (it >= 0) got++ }
                override fun read(b: ByteArray, o: Int, l: Int): Int = super.read(b, o, l).also { if (it > 0) { got += it; onProgress((got.toFloat() / total).coerceAtMost(0.99f)) } }
            }
            TarArchiveInputStream(BZip2CompressorInputStream(counting.buffered(1 shl 18))).use { tar ->
                while (true) {
                    val e = tar.nextEntry ?: break
                    val name = e.name.substringAfterLast('/')
                    val sha = files[name] ?: continue
                    val tmp = File(model, "$name.part"); val md = MessageDigest.getInstance("SHA-256")
                    tmp.outputStream().use { o ->
                        val b = ByteArray(1 shl 16)
                        while (true) { if (cancel()) throw InterruptedException(); val n = tar.read(b); if (n < 0) break; o.write(b, 0, n); md.update(b, 0, n) }
                    }
                    if (md.digest().joinToString("") { "%02x".format(it) } != sha) { tmp.delete(); error("File mô hình bị lỗi khi tải, hãy thử lại") }
                    File(model, name).delete(); tmp.renameTo(File(model, name))
                }
            }
        } finally { c.disconnect() }
        if (!ready()) error("Gói mô hình thiếu file")
    }

    /** Tạo beat từ file nhạc; chạy lâu nên gọi ở luồng nền */
    fun make(t: Track, src: () -> String, cancel: () -> Boolean, onStage: (String, Float) -> Unit): File {
        val dl = "Đang tải mô hình AI (khoảng 35 MB, chỉ lần đầu)"
        if (!ready()) { onStage(dl, 0f); download(cancel) { onStage(dl, it) } }
        onStage("Đang đọc bài nhạc", 0f)
        val pcm = Ffmpeg.decode(src()) { ms -> if (cancel()) throw InterruptedException(); if (t.durationMs > 0) onStage("Đang đọc bài nhạc", (ms.toFloat() / t.durationMs).coerceAtMost(1f)) }
        val n = pcm.size / 2
        if (n < 44100) error("Bài quá ngắn")
        val l = ShortArray(n) { pcm[it * 2] }; val r = ShortArray(n) { pcm[it * 2 + 1] }
        onStage("Đang tách giọng hát", 0f)
        // nạp trước thư viện C++ đi kèm, để máy chưa cài Visual C++ vẫn chạy được
        for (n in listOf("vcruntime140", "vcruntime140_1", "msvcp140", "msvcp140_1")) File(Ffmpeg.dir, "$n.dll").takeIf { it.exists() }?.let { try { System.load(it.absolutePath) } catch (_: Throwable) {} }
        val env = OrtEnvironment.getEnvironment()
        val beat = OrtSession.SessionOptions().use { opts ->
            opts.setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 8))
            env.createSession(File(model, "vocals.fp16.onnx").path, opts).use { vs ->
                env.createSession(File(model, "accompaniment.fp16.onnx").path, opts).use { ac ->
                    val m = SpleeterCore.Model { voc, x ->
                        val s = if (voc) vs else ac
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(2, 1, 512, 1024)).use { tn ->
                            s.run(mapOf(s.inputNames.first() to tn)).use { res -> val fb = (res.get(0) as OnnxTensor).floatBuffer; FloatArray(fb.remaining()).also { fb.get(it) } }
                        }
                    }
                    SpleeterCore().accompaniment(l, r, m, { d, tot -> onStage("Đang tách giọng hát", d.toFloat() / tot) }, { if (cancel()) throw InterruptedException(); false })
                }
            }
        }
        onStage("Đang lưu beat", 0f)
        val tmp = File(beats, key(t.id) + ".tmp"); val dst = File(beats, key(t.id) + ".m4a")
        try {
            Ffmpeg.encode(beat, tmp, t.title + " (beat)", t.artist) { onStage("Đang lưu beat", it) }
            dst.delete(); if (!tmp.renameTo(dst)) error("Không lưu được file beat")
        } finally { tmp.delete() }
        File(beats, key(t.id) + ".json").writeText(t.json().toString())
        return dst
    }
}

/** Một lần thu: giọng mono 44,1 kHz; [startMs] là vị trí trong bài ứng với mẫu đầu tiên */
class Take(val track: Track, val source: String, val voice: ShortArray, val startMs: Double, val semitone: Int, val cutVocal: Boolean) {
    val durationMs get() = voice.size * 1000L / Recorder.RATE
}

/** Thu giọng từ micro, ghi mốc thời gian để ghép khớp với nhạc */
class Recorder {
    companion object { const val RATE = 44100 }
    @Volatile private var running = true
    @Volatile var level = 0f; private set
    @Volatile var frames = 0; private set
    @Volatile private var firstNs = Long.MAX_VALUE
    private val offsets = ArrayList<Double>()
    private var data = ShortArray(RATE * 60)
    private val line: TargetDataLine
    private val thread: Thread

    init {
        val f = AudioFormat(RATE.toFloat(), 16, 1, true, false)
        line = try { (AudioSystem.getLine(DataLine.Info(TargetDataLine::class.java, f)) as TargetDataLine).also { it.open(f, RATE / 5 * 2) } }
        catch (_: Exception) { error("Không mở được micro. Hãy kiểm tra micro đã cắm và Windows cho phép app dùng micro.") }
        line.start()
        thread = Thread({
            val b = ByteArray(2048)
            while (running) {
                val n = line.read(b, 0, b.size) / 2
                if (n <= 0) continue
                if (frames + n > data.size) data = data.copyOf(data.size * 2)
                var peak = 0
                for (i in 0 until n) { val v = ((b[i * 2].toInt() and 0xFF) or (b[i * 2 + 1].toInt() shl 8)); data[frames + i] = v.toShort(); peak = maxOf(peak, abs(v)) }
                frames += n
                level = maxOf(peak / 32768f, level * 0.85f)
                // lần đọc ít trễ nhất cho biết đúng lúc mẫu đầu tiên được thu
                firstNs = minOf(firstNs, System.nanoTime() - (frames + line.available() / 2) * 1_000_000_000L / RATE)
            }
        }, "vocal-rec").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
    }

    /** Gọi đều khi nhạc đang chạy */
    fun anchor(posMs: Long) { offsets += posMs - System.nanoTime() / 1e6 }

    /** Dừng thu; null nếu quá ngắn */
    fun stop(): Pair<ShortArray, Double>? {
        running = false; thread.join(1000)
        try { line.stop(); line.close() } catch (_: Exception) {}
        if (frames < RATE / 2 || offsets.isEmpty()) return null
        return data.copyOf(frames) to offsets.sorted()[offsets.size / 2] + firstNs / 1e6
    }
}

/** Ghép giọng với nhạc rồi lưu .m4a */
class Mixer(private val take: Take) {
    data class Settings(val voice: Float = 1f, val beat: Float = 0.8f, val echo: Float = 0.25f, val shiftMs: Int = 0)
    private var beat: ShortArray? = null
    private val gain = AudioCore.suggestVoiceGain(take.voice, Recorder.RATE)

    @Synchronized private fun load(): ShortArray = beat ?: run {
        val all = Ffmpeg.decode(take.source, Ffmpeg.toneFilter(take.semitone, 1f))
        val from = (take.startMs / 1000 * Recorder.RATE).toInt().coerceIn(0, all.size / 2)
        val to = (from.toLong() + take.voice.size + Recorder.RATE).coerceAtMost(all.size / 2L).toInt()
        val x = all.copyOfRange(from * 2, to * 2)
        if (take.cutVocal) { // cùng phép giảm giọng như lúc nghe
            val alpha = (1.0 - kotlin.math.exp(-2.0 * Math.PI * 150.0 / 44100)).toFloat(); var low = 0f
            for (i in 0 until x.size / 2) {
                val l = x[i * 2].toFloat(); val r = x[i * 2 + 1].toFloat()
                low += alpha * ((l + r) * 0.5f - low); val side = (l - r) * 0.65f
                x[i * 2] = AudioCore.clip(low + side); x[i * 2 + 1] = AudioCore.clip(low - side)
            }
        }
        beat = x; x
    }

    fun render(s: Settings, maxSec: Int? = null): ShortArray {
        val b = load()
        val v = if (maxSec != null) take.voice.copyOf(minOf(take.voice.size, maxSec * Recorder.RATE)) else take.voice
        val start = (take.startMs / 1000 * Recorder.RATE).toInt().coerceAtMost(0)
        return AudioCore.mix(b, v, start, s.shiftMs * Recorder.RATE / 1000, s.beat, s.voice * gain, s.echo, Recorder.RATE)
    }
    fun save(s: Settings, out: File) = Ffmpeg.encode(render(s), out, take.track.title + " (hát)", "Tôi hát")
}
