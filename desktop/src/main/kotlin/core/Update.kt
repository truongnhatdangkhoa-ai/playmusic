package com.playmusic.app

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Cập nhật từ GitHub Releases, cùng nơi phát hành với bản điện thoại */
object Update {
    const val ASSET = "PlayMusic-Setup.msi"
    private const val LATEST = "https://api.github.com/repos/truongnhatdangkhoa-ai/playmusic/releases/latest"
    val version: String = Update::class.java.getResource("/version.txt")?.readText()?.trim() ?: "0"

    data class Info(val version: String, val url: String, val sha256: String?)

    private fun num(v: String) = v.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
    fun newer(a: String, b: String): Boolean {
        val x = num(a); val y = num(b)
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    /** Bản mới hơn đang dùng, null nếu chưa có */
    fun check(): Info? {
        val c = URL(LATEST).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "PlayMusic")
        if (c.responseCode != 200) error("Không kiểm tra được bản mới (HTTP ${c.responseCode})")
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        val v = o.getString("tag_name").removePrefix("v")
        if (!newer(v, version)) return null
        val a = o.getJSONArray("assets")
        val x = (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.getString("name") == ASSET } ?: return null
        return Info(v, x.getString("browser_download_url"), x.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 })
    }

    fun download(i: Info, dir: File, onProgress: (Float) -> Unit): File {
        dir.mkdirs()
        val f = File(dir, ASSET)
        val c = URL(i.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        if (c.responseCode != 200) error("Không tải được bản mới (HTTP ${c.responseCode})")
        val total = c.contentLengthLong; var got = 0L
        val md = MessageDigest.getInstance("SHA-256")
        c.inputStream.use { s -> f.outputStream().use { o ->
            val b = ByteArray(1 shl 16)
            while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); md.update(b, 0, n); got += n; onProgress(got.toFloat() / total.coerceAtLeast(1)) }
        } }
        if (total > 0 && got != total) error("Tải chưa đủ, hãy thử lại")
        if (i.sha256 != null && md.digest().joinToString("") { "%02x".format(it) } != i.sha256.lowercase()) { f.delete(); error("File tải về bị lỗi, hãy thử lại") }
        return f
    }

    /** Mở bộ cài; app cần thoát ngay sau đó để file được thay */
    fun install(f: File) { ProcessBuilder("msiexec", "/i", f.path, "/passive").start() }
}
