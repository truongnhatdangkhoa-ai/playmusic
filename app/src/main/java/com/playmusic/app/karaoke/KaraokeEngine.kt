package com.playmusic.app.karaoke

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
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
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Tạo bản beat (không lời) cho một bài trên máy bằng mô hình Spleeter chạy ngay trên điện thoại:
 * giải mã bài -> 44,1 kHz stereo -> tách giọng -> nén AAC (.m4a) và lưu lại để lần sau phát ngay.
 */
object KaraokeEngine {
    /** Gói mô hình chính thức của sherpa-onnx (k2-fsa), chứa vocals.fp16.onnx và accompaniment.fp16.onnx */
    private const val MODEL_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/source-separation-models/sherpa-onnx-spleeter-2stems-fp16.tar.bz2"
    private val MODEL_FILES = mapOf(
        "vocals.fp16.onnx" to "24cef84aedcd1fe87c0b743ef3370ad34dc1fabf6c9014d6128a75a538c7b668",
        "accompaniment.fp16.onnx" to "d14cea55793cc531a5875f5f4da08207d1c5ab9292e8e0099a104eecb014fcc0",
    )
    const val MODEL_SIZE_MB = 39

    private fun modelDir(ctx: Context) = File(ctx.filesDir, "karaoke-model").apply { mkdirs() }
    private fun beatDir(ctx: Context) = File(ctx.filesDir, "karaoke").apply { mkdirs() }

    fun modelReady(ctx: Context) = MODEL_FILES.keys.all { File(modelDir(ctx), it).length() > 1_000_000 }

    fun deleteModel(ctx: Context) { modelDir(ctx).deleteRecursively() }

    fun key(mediaId: String) = mediaId.replace(Regex("[^A-Za-z0-9_-]"), "_")

    /** Thông tin một beat đã tạo */
    data class BeatInfo(val mediaId: String?, val title: String, val artist: String, val ytId: String?, val file: File)

    private fun metaFile(ctx: Context, mediaId: String) = File(beatDir(ctx), key(mediaId) + ".json")

    fun saveMeta(ctx: Context, mediaId: String, title: String, artist: String, ytId: String?) {
        try {
            metaFile(ctx, mediaId).writeText(org.json.JSONObject().put("id", mediaId).put("title", title)
                .put("artist", artist).put("yt", ytId ?: "").toString())
        } catch (_: Exception) {}
    }

    /** Danh sách beat (đọc thông tin kèm theo; beat cũ chưa có thông tin thì chỉ có tên file) */
    fun list(ctx: Context): List<BeatInfo> = beats(ctx).map { f ->
        val m = File(f.parentFile, f.nameWithoutExtension + ".json")
        try {
            val o = org.json.JSONObject(m.readText())
            BeatInfo(o.optString("id").ifBlank { null }, o.optString("title"), o.optString("artist"),
                o.optString("yt").ifBlank { null }, f)
        } catch (_: Exception) {
            BeatInfo(null, f.nameWithoutExtension, "", null, f)
        }
    }.sortedByDescending { it.file.lastModified() }

    /** File beat đã tạo cho bài này (nếu có) */
    fun beatFile(ctx: Context, mediaId: String): File? =
        File(beatDir(ctx), key(mediaId) + ".m4a").takeIf { it.exists() && it.length() > 0 }
            ?: File(beatDir(ctx), key(mediaId) + ".wav").takeIf { it.exists() && it.length() > 44 }

    /** Beat đã có: bản .m4a; bản .wav tạm (vừa tách xong, đang lưu ngầm) chỉ tính khi chưa có .m4a */
    fun beats(ctx: Context): List<File> {
        val all = beatDir(ctx).listFiles()?.filter { !it.name.contains(".tmp.") } ?: return emptyList()
        val m4a = all.filter { it.extension == "m4a" }
        val names = m4a.map { it.nameWithoutExtension }.toSet()
        return m4a + all.filter { it.extension == "wav" && it.nameWithoutExtension !in names && it.length() > 44 }
    }
    /** Xóa các bản .wav tạm đã có .m4a (gọi lúc mở app, khi không còn phát) */
    fun cleanupTemp(ctx: Context) {
        val all = beatDir(ctx).listFiles() ?: return
        all.filter { it.name.contains(".tmp.") }.forEach { it.delete() }
        all.filter { it.extension == "wav" && File(it.parentFile, it.nameWithoutExtension + ".m4a").exists() }.forEach { it.delete() }
    }
    /** Xóa beat; trả về true nếu file không còn */
    fun deleteBeat(ctx: Context, mediaId: String): Boolean {
        val f = File(beatDir(ctx), key(mediaId) + ".m4a")
        val w = File(beatDir(ctx), key(mediaId) + ".wav")
        metaFile(ctx, mediaId).delete()
        val okW = !w.exists() || w.delete()
        return (!f.exists() || f.delete()) && okW
    }
    fun deleteBeatFile(f: File): Boolean {
        File(f.parentFile, f.nameWithoutExtension + ".json").delete()
        listOf("m4a", "wav").map { File(f.parentFile, f.nameWithoutExtension + "." + it) }.filter { it != f }.forEach { it.delete() }
        return !f.exists() || f.delete()
    }
    fun deleteAllBeats(ctx: Context) { beatDir(ctx).listFiles()?.forEach { it.delete() } }

    /** Tải gói mô hình (một lần), giải nén và kiểm tra mã băm từng file. */
    suspend fun ensureModel(ctx: Context, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        if (modelReady(ctx)) { onProgress(1f); return@withContext }
        val dir = modelDir(ctx)
        val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (conn.responseCode != 200) error("Không tải được mô hình (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong.coerceAtLeast(1)
            var got = 0L
            // đếm số byte đã tải để báo tiến độ
            val counting = object : java.io.FilterInputStream(conn.inputStream) {
                override fun read(): Int = super.read().also { if (it >= 0) got++ }
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { if (it > 0) { got += it; onProgress((got.toFloat() / total).coerceAtMost(0.99f)) } }
            }
            org.apache.commons.compress.archivers.tar.TarArchiveInputStream(
                org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(java.io.BufferedInputStream(counting, 256 * 1024))
            ).use { tar ->
                while (true) {
                    coroutineContext.ensureActive()
                    val e = tar.nextEntry ?: break
                    val name = e.name.substringAfterLast('/')
                    val sha = MODEL_FILES[name] ?: continue
                    val tmp = File(dir, "$name.part")
                    val md = MessageDigest.getInstance("SHA-256")
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = tar.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); md.update(buf, 0, n)
                        }
                    }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    if (hex != sha) { tmp.delete(); error("File mô hình bị lỗi khi tải, thử lại") }
                    tmp.renameTo(File(dir, name))
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!modelReady(ctx)) error("Gói mô hình thiếu file")
        onProgress(1f)
    }

    const val MODEL_DOWNLOAD_MB = 35

    /** Mảng short tự giãn */
    private class ShortList(cap: Int) {
        var a = ShortArray(cap); var size = 0
        fun add(v: Short) { if (size == a.size) a = a.copyOf(a.size * 3 / 2 + 1024); a[size++] = v }
        fun toArray(): ShortArray = a.copyOf(size)
    }

    /** Giải mã file nhạc thành hai kênh 16-bit ở 44,1 kHz. */
    internal suspend fun decode(ctx: Context, uri: Uri, onProgress: (Float) -> Unit): Pair<ShortArray, ShortArray> {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        val track = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("Không có luồng âm thanh")
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()
        var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val est = ((durUs / 1_000_000.0 + 1) * rate).toInt().coerceIn(44100, 60_000_000)
        val l = ShortList(est); val r = ShortList(est)
        val info = MediaCodec.BufferInfo()
        var inDone = false; var outDone = false
        try {
            while (!outDone) {
                coroutineContext.ensureActive()
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance()
                            if (durUs > 0) onProgress((ex.sampleTime.toFloat() / durUs).coerceIn(0f, 1f))
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    o >= 0 -> {
                        val sb = codec.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        sb.position(info.offset); sb.limit(info.offset + info.size)
                        val shorts = sb.asShortBuffer()
                        val frames = shorts.remaining() / ch
                        for (f in 0 until frames) {
                            val a = shorts.get(f * ch)
                            l.add(a); r.add(if (ch >= 2) shorts.get(f * ch + 1) else a)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                    }
                }
            }
        } finally {
            codec.stop(); codec.release(); ex.release()
        }
        var left = l.toArray(); var right = r.toArray()
        if (rate != 44100) { left = resample(left, rate); right = resample(right, rate) }
        return left to right
    }

    /** Đổi tần số lấy mẫu về 44,1 kHz (nội suy tuyến tính) */
    private fun resample(x: ShortArray, from: Int): ShortArray {
        val n = (x.size.toLong() * 44100 / from).toInt()
        val out = ShortArray(n)
        val step = from.toDouble() / 44100
        for (i in 0 until n) {
            val p = i * step; val j = p.toInt(); val f = p - j
            val a = x[j.coerceAtMost(x.size - 1)]; val b = x[(j + 1).coerceAtMost(x.size - 1)]
            out[i] = (a + (b - a) * f).toInt().toShort()
        }
        return out
    }

    /** Nén PCM stereo 44,1 kHz xen kẽ thành AAC trong file .m4a */
    internal suspend fun encode(pcm: ShortArray, out: File, onProgress: (Float) -> Unit) {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        val info = MediaCodec.BufferInfo()
        var pos = 0 // vị trí trong pcm (đơn vị short)
        var inDone = false; var outDone = false
        try {
            while (!outDone) {
                coroutineContext.ensureActive()
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                        buf.clear()
                        val count = minOf(buf.capacity() / 2, pcm.size - pos) and 1.inv()
                        val ptsUs = (pos / 2).toLong() * 1_000_000 / 44100
                        if (count <= 0) {
                            codec.queueInputBuffer(i, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            buf.asShortBuffer().put(pcm, pos, count)
                            pos += count
                            codec.queueInputBuffer(i, 0, count * 2, ptsUs, 0)
                            onProgress(pos.toFloat() / pcm.size)
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start() }
                    o >= 0 -> {
                        val ob = codec.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && track >= 0) {
                            ob.position(info.offset); ob.limit(info.offset + info.size)
                            muxer.writeSampleData(track, ob, info)
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                    }
                }
            }
            muxer.stop()
        } finally {
            codec.stop(); codec.release()
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    /**
     * Tạo beat cho bài. onStage(tên bước, tiến độ 0..1). Trả về file beat.
     */
    suspend fun createBeat(ctx: Context, mediaId: String, uri: Uri, title: String, artist: String, ytId: String?,
                           onReady: suspend (File) -> Unit, onStage: (String, Float) -> Unit): File =
        withContext(Dispatchers.Default) {
            if (!modelReady(ctx)) {
                onStage("Đang tải mô hình AI (~$MODEL_DOWNLOAD_MB MB, chỉ lần đầu)", 0f)
                ensureModel(ctx) { onStage("Đang tải mô hình AI (~$MODEL_DOWNLOAD_MB MB, chỉ lần đầu)", it) }
            }
            onStage("Đang đọc bài nhạc", 0f)
            val (left, right) = decode(ctx, uri) { onStage("Đang đọc bài nhạc", it) }
            if (left.size < 44100) error("Bài quá ngắn")
            onStage("Đang tách giọng hát", 0f)
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            }
            val dir = modelDir(ctx)
            val vs = env.createSession(File(dir, "vocals.fp16.onnx").absolutePath, opts)
            val asess = env.createSession(File(dir, "accompaniment.fp16.onnx").absolutePath, opts)
            val job = coroutineContext[kotlinx.coroutines.Job]
            val beat: ShortArray
            try {
                val model = SpleeterCore.Model { voc, x ->
                    val s = if (voc) vs else asess
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(2, 1, 512, 1024)).use { t ->
                        s.run(mapOf(s.inputNames.first() to t)).use { r ->
                            val fb = (r.get(0) as OnnxTensor).floatBuffer
                            FloatArray(fb.remaining()).also { fb.get(it) }
                        }
                    }
                }
                beat = SpleeterCore().accompaniment(left, right, model,
                    { d, t -> onStage("Đang tách giọng hát", d.toFloat() / t) },
                    { job?.ensureActive(); false }) // hủy thì dừng ngay, không báo nhầm là lỗi
            } finally {
                vs.close(); asess.close(); opts.close()
            }
            // Ghi WAV (rất nhanh) để hát được ngay; bản nén .m4a gọn hơn được lưu tiếp phía sau
            val wav = File(beatDir(ctx), key(mediaId) + ".wav")
            writeWav(beat, wav)
            saveMeta(ctx, mediaId, title, artist, ytId)
            onReady(wav)
            onStage("Đang lưu beat (chạy ngầm)", 0f)
            val tmp = File(beatDir(ctx), key(mediaId) + ".tmp.m4a")
            try {
                encode(beat, tmp) { onStage("Đang lưu beat (chạy ngầm)", it) }
                val dst = File(beatDir(ctx), key(mediaId) + ".m4a")
                dst.delete()
                if (!tmp.renameTo(dst)) error("Không lưu được file beat")
                dst
            } finally {
                tmp.delete()
            }
        }

    /** Ghi PCM 16-bit stereo 44,1 kHz ra file WAV */
    internal fun writeWav(pcm: ShortArray, f: File) {
        val dataLen = pcm.size * 2
        java.io.BufferedOutputStream(java.io.FileOutputStream(f), 1 shl 16).use { o ->
            val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(44100).putInt(44100 * 4).putShort(4).putShort(16)
            h.put("data".toByteArray()).putInt(dataLen)
            o.write(h.array())
            val buf = java.nio.ByteBuffer.allocate(1 shl 16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            var i = 0
            while (i < pcm.size) {
                buf.clear()
                while (i < pcm.size && buf.remaining() >= 2) buf.putShort(pcm[i++])
                o.write(buf.array(), 0, buf.position())
            }
        }
    }
}
