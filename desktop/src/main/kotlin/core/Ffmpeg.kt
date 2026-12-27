package com.playmusic.app

import org.json.JSONObject
import java.io.File

/** Gọi ffmpeg/ffprobe đóng gói sẵn trong app */
object Ffmpeg {
    /** thư mục chứa ffmpeg và thư viện AI trong bản cài */
    val dir: File by lazy { File(System.getProperty("compose.application.resources.dir") ?: "build/native/common") }
    private fun tool(n: String) = File(dir, if (System.getProperty("os.name").startsWith("Windows")) "$n.exe" else n).absolutePath
    private val ffmpeg by lazy { tool("ffmpeg") }
    private val ffprobe by lazy { tool("ffprobe") }

    /** Không đi qua máy chủ proxy của hệ thống khi đọc từ chính app */
    private fun builder(cmd: List<String>) = ProcessBuilder(cmd).apply { environment()["no_proxy"] = "127.0.0.1" }

    /** Dấu nháy kép trong tên bài dễ làm hỏng dòng lệnh trên Windows */
    fun meta(k: String, v: String) = "$k=" + v.replace('"', '”').trimEnd('\\')

    fun start(vararg args: String): Process = builder(listOf(ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "error") + args).start()

    /** Chạy tới khi xong; lỗi thì ném ra dòng cuối của ffmpeg */
    fun run(vararg args: String) {
        val p = builder(listOf(ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "error", "-y") + args).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (p.waitFor() != 0) error(out.lines().lastOrNull { it.isNotBlank() } ?: "ffmpeg lỗi")
    }

    data class Tags(val title: String?, val artist: String?, val album: String?, val durationMs: Long, val hasArt: Boolean)

    fun probe(f: String): Tags? = try {
        val p = builder(listOf(ffprobe, "-v", "error", "-print_format", "json", "-show_format", "-show_streams", f))
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val o = JSONObject(p.inputStream.readBytes().toString(Charsets.UTF_8))
        p.waitFor()
        val fmt = o.getJSONObject("format")
        val streams = o.optJSONArray("streams")
        val list = (0 until (streams?.length() ?: 0)).map { streams!!.getJSONObject(it) }
        // thẻ nằm ở file (mp3, m4a) hoặc ở luồng âm thanh (ogg, opus)
        val tags = HashMap<String, String>()
        (list.mapNotNull { it.optJSONObject("tags") } + listOfNotNull(fmt.optJSONObject("tags"))).forEach { t -> t.keys().forEach { tags[it.lowercase()] = t.optString(it).trim() } }
        if (list.none { it.optString("codec_type") == "audio" }) null
        else Tags(tags["title"]?.ifBlank { null }, tags["artist"]?.ifBlank { null }, tags["album"]?.ifBlank { null },
            (fmt.optDouble("duration", 0.0) * 1000).toLong(), list.any { it.optString("codec_type") == "video" })
    } catch (_: Exception) { null }

    /** Ảnh bìa nằm trong file nhạc, rỗng nếu không có */
    fun cover(f: String): ByteArray {
        val p = start("-i", f, "-an", "-frames:v", "1", "-vf", "scale=480:-2", "-f", "image2pipe", "-c:v", "mjpeg", "pipe:1")
        Thread { try { p.errorStream.readAllBytes() } catch (_: Exception) {} }.apply { isDaemon = true; start() }
        return p.inputStream.use { it.readBytes() }
    }

    fun isAac(f: String): Boolean {
        val p = builder(listOf(ffprobe, "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=codec_name", "-of", "csv=p=0", f)).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        return p.inputStream.bufferedReader().readText().trim() == "aac"
    }

    /** Giải mã cả bài thành PCM 16-bit stereo xen kẽ 44,1 kHz */
    fun decode(src: String, filter: String? = null, onProgress: (Long) -> Unit = {}): ShortArray {
        val p = start("-i", src, "-vn", *(if (filter != null) arrayOf("-af", filter) else emptyArray()), "-f", "s16le", "-ar", "44100", "-ac", "2", "pipe:1")
        val err = StringBuilder()
        val t = Thread { err.append(p.errorStream.bufferedReader().readText()) }.apply { isDaemon = true; start() }
        try {
            var out = ShortArray(44100 * 2 * 60)
            var n = 0
            val b = ByteArray(1 shl 16); var keep = 0
            p.inputStream.use { s ->
                while (true) {
                    val r = s.read(b, keep, b.size - keep)
                    if (r < 0) break
                    val have = keep + r; val c = have / 2
                    if (n + c > out.size) out = out.copyOf(maxOf(out.size * 3 / 2, n + c))
                    for (i in 0 until c) out[n + i] = ((b[i * 2].toInt() and 0xFF) or (b[i * 2 + 1].toInt() shl 8)).toShort()
                    n += c
                    keep = have - c * 2
                    if (keep == 1) b[0] = b[have - 1]
                    onProgress(n / 2 * 1000L / 44100)
                }
            }
            p.waitFor(); t.join(500)
            if (n == 0) error(err.lines().firstOrNull { it.isNotBlank() } ?: "Không đọc được file nhạc")
            return out.copyOf(n and 1.inv())
        } finally { p.destroyForcibly() }
    }

    /** Nén PCM stereo 44,1 kHz thành .m4a */
    fun encode(pcm: ShortArray, out: File, title: String, artist: String, onProgress: (Float) -> Unit = {}) {
        val p = ProcessBuilder(ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-f", "s16le", "-ar", "44100", "-ac", "2", "-i", "pipe:0",
            "-c:a", "aac", "-b:a", "192k", "-metadata", meta("title", title), "-metadata", meta("artist", artist), "-f", "ipod", out.path)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            p.outputStream.use { o ->
                val b = ByteArray(1 shl 16); var i = 0
                while (i < pcm.size) {
                    val c = minOf(b.size / 2, pcm.size - i)
                    for (k in 0 until c) { val v = pcm[i + k].toInt(); b[k * 2] = v.toByte(); b[k * 2 + 1] = (v shr 8).toByte() }
                    o.write(b, 0, c * 2); i += c
                    onProgress(i.toFloat() / pcm.size)
                }
            }
            if (p.waitFor() != 0) error("Không lưu được file ${out.name}")
        } finally { p.destroyForcibly() }
    }

    /** Bộ lọc đổi tông (nửa cung) và tốc độ, giữ nguyên phần còn lại */
    fun toneFilter(semitone: Int, speed: Float): String? {
        val r = Math.pow(2.0, semitone / 12.0)
        val tempo = speed / r
        val f = ArrayList<String>()
        if (semitone != 0) f += "aresample=44100,asetrate=${(44100 * r).toInt()},aresample=44100"
        if (Math.abs(tempo - 1) > 0.001) f += "atempo=%.5f".format(java.util.Locale.US, tempo)
        return f.joinToString(",").ifEmpty { null }
    }
}
