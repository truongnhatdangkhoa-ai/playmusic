package com.playmusic.app

import com.playmusic.app.data.repository.WEB_UA
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Cách hỏi máy chủ nhạc của YouTube, giống YtRequest của bản Android: hỏi khác đi sẽ bị từ chối hoặc bóp tốc độ */
object YtRequest {
    val BODY = byteArrayOf(0x78, 0)
    private val rn = AtomicLong(0)

    fun isYt(url: String) = URL(url).let { it.host.endsWith("googlevideo.com") && it.path.startsWith("/videoplayback") }
    fun param(url: String, k: String): String? = Regex("[?&]" + k + "=([^&]*)").find(url)?.groupValues?.get(1)
    fun chunkUrl(url: String, from: Long, to: Long) = "$url&range=$from-$to&rn=${rn.incrementAndGet()}"

    private fun ua(name: String): String? = try {
        YoutubeParsingHelper::class.java.methods.firstOrNull { it.name == name && it.parameterTypes.size == 1 }?.invoke(null, null) as? String
    } catch (_: Throwable) { null }

    fun headers(url: String): Map<String, String> {
        val c = param(url, "c")?.uppercase() ?: ""
        val agent = when { c.startsWith("VISIONOS") -> ua("getVisionOsUserAgent"); c.startsWith("IOS") -> ua("getIosUserAgent"); c.startsWith("ANDROID") -> ua("getAndroidUserAgent"); else -> null } ?: WEB_UA
        val h = hashMapOf("User-Agent" to agent)
        if (c.startsWith("WEB")) h += mapOf("Origin" to "https://www.youtube.com", "Referer" to "https://www.youtube.com/", "Sec-Fetch-Dest" to "empty", "Sec-Fetch-Mode" to "cors", "Sec-Fetch-Site" to "cross-site")
        return h
    }
}

/** Dự phòng khi YouTube đổi cách làm: yt-dlp (cùng công cụ với bản điện thoại), tải từ trang chính thức khi cần tới */
class YtDlp(private val dir: File) {
    private val exe = File(dir, if (System.getProperty("os.name").startsWith("Windows")) "yt-dlp.exe" else "yt-dlp_linux")
    private val base = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/"

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        try { if (c.responseCode != 200) error("Không tải được yt-dlp (HTTP ${c.responseCode})"); return c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }

    /** Tải bản mới nhất, kiểm tra mã băm trước khi dùng */
    @Synchronized private fun ensure() {
        if (exe.length() > 0 && System.currentTimeMillis() - exe.lastModified() < 3L * 86_400_000) return
        try {
            val sum = String(get(base + "SHA2-256SUMS")).lines().firstOrNull { it.trim().endsWith(" " + exe.name) }?.trim()?.substringBefore(' ') ?: error("Thiếu mã băm của yt-dlp")
            val b = get(base + exe.name)
            if (MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) } != sum.lowercase()) error("yt-dlp tải về bị lỗi")
            dir.mkdirs(); val tmp = File(dir, exe.name + ".part"); tmp.writeBytes(b)
            java.nio.file.Files.move(tmp.toPath(), exe.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); exe.setExecutable(true)
        } catch (e: Exception) { if (exe.length() == 0L) throw e } // chưa cập nhật được thì dùng bản cũ
    }

    private val known = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
    private val sound = "bestaudio[ext=m4a][protocol=https]/bestaudio[protocol=https]/best[protocol=https]"

    /** Link của luồng; maxHeight = null là chỉ lấy tiếng. Lấy hình thì lấy luôn tiếng trong một lần chạy vì mỗi lần mất vài giây. */
    fun link(id: String, maxHeight: Int?, fresh: Boolean = true): String {
        val key = "$id/${maxHeight ?: "audio"}"
        if (!fresh) known[key]?.takeIf { System.currentTimeMillis() - it.second < 3 * 3600_000L }?.let { return it.first }
        val out = run(id, if (maxHeight == null) sound else video(maxHeight) + "," + sound)
        val now = System.currentTimeMillis()
        if (maxHeight != null) out.getOrNull(1)?.let { known["$id/audio"] = it to now }
        known[key] = out[0] to now
        return out[0]
    }
    private fun video(maxHeight: Int) = "bestvideo[ext=mp4][vcodec^=avc][height<=$maxHeight][protocol=https]/best[height<=$maxHeight][protocol=https]"

    private fun run(id: String, f: String): List<String> {
        ensure()
        val p = ProcessBuilder(exe.path, "--no-playlist", "--no-warnings", "--cache-dir", File(dir, "cache").path, "-f", f, "-g", "https://www.youtube.com/watch?v=$id").start()
        val err = StringBuilder(); val t = Thread { try { err.append(p.errorStream.bufferedReader().readText()) } catch (_: Exception) {} }.apply { isDaemon = true; start() }
        val stop = Thread { try { if (!p.waitFor(70, TimeUnit.SECONDS)) p.destroyForcibly() } catch (_: Exception) {} }.apply { isDaemon = true; start() }
        val out = p.inputStream.bufferedReader().readText(); p.waitFor(); t.join(500); stop.interrupt()
        return out.lines().filter { it.startsWith("http") }.ifEmpty { null } ?: error(err.lines().lastOrNull { it.contains("ERROR") }?.substringAfter("ERROR:")?.trim()?.take(200) ?: "Không lấy được bài từ YouTube")
    }
}
