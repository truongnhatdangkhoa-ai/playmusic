package com.playmusic.app

import com.playmusic.app.data.repository.WEB_UA
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Máy chủ nhỏ trong app (chỉ máy này gọi được) đứng giữa ffmpeg và YouTube:
 * tải theo từng khúc để không bị bóp tốc độ, và giữ nhạc đã nghe trong bộ nhớ tạm để tua và nghe lại ngay.
 */
class YtProxy(private val cacheDir: File, private val resolve: (id: String, kind: String, attempt: Int) -> String) {
    private val token = java.util.UUID.randomUUID().toString().replace("-", "")
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val pool = Executors.newCachedThreadPool { Thread(it, "yt-proxy").apply { isDaemon = true } }
    private val audio = ConcurrentHashMap<String, Growing>()

    init {
        cacheDir.mkdirs()
        cacheDir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
        server.executor = pool
        server.createContext("/$token/") { ex -> try { handle(ex) } catch (_: IOException) {} finally { ex.close() } }
        server.start()
    }

    /** link nghe: kind = "audio" hoặc "v720" */
    fun url(id: String, kind: String) = "http://127.0.0.1:${server.address.port}/$token/$kind/$id"
    fun cached(id: String) = File(cacheDir, "yt_$id.audio").length() > 0
    fun cacheSize() = cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    fun clearCache() { cacheDir.listFiles()?.filter { it.name.endsWith(".audio") }?.forEach { it.delete() }; audio.values.removeIf { it.done } }

    private fun handle(ex: HttpExchange) {
        val (kind, id) = ex.requestURI.path.removePrefix("/$token/").split("/").let { it[0] to it.getOrElse(1) { "" } }
        if (!Regex("[A-Za-z0-9_-]{5,20}").matches(id)) { ex.sendResponseHeaders(404, -1); return }
        val range = ex.requestHeaders.getFirst("Range")?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
        val from = range?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val src: Source = try {
            if (kind == "audio") audio.compute(id) { _, g -> if (g == null || g.failed) Growing(id) else g }!!.also { it.awaitLength() }
            else Direct(Remote(id, kind))
        } catch (e: Exception) { ex.sendResponseHeaders(502, -1); return }
        val total = src.length
        if (from >= total) { ex.responseHeaders.set("Content-Range", "bytes */$total"); ex.sendResponseHeaders(416, -1); return }
        val to = range?.groupValues?.get(2)?.toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
        ex.responseHeaders.set("Accept-Ranges", "bytes")
        ex.responseHeaders.set("Content-Type", "application/octet-stream")
        if (range != null) ex.responseHeaders.set("Content-Range", "bytes $from-$to/$total")
        ex.sendResponseHeaders(if (range != null) 206 else 200, to - from + 1)
        var pos = from
        ex.responseBody.use { o -> while (pos <= to) { val b = src.read(pos, minOf(65536L * 8, to - pos + 1).toInt()); if (b.isEmpty()) break; o.write(b); pos += b.size } }
    }

    private interface Source { val length: Long; fun read(pos: Long, max: Int): ByteArray }

    /** Lý do lần lỗi gần nhất, để báo cho người dùng */
    @Volatile var lastError: String? = null; private set

    /** Một luồng trên YouTube, đọc theo khúc; link hỏng thì lấy link mới, rồi đến cách dự phòng */
    private inner class Remote(val id: String, val kind: String) {
        private var link = try { resolve(id, kind, 0) } catch (e: Exception) { lastError = e.message; throw e }
        var length = -1L; private set
        @Synchronized fun chunk(from: Long, size: Int): ByteArray {
            var last: Exception? = null
            for (attempt in 0..3) {
                try { return fetch(from, size) }
                catch (e: Exception) { last = e; lastError = e.message; if (attempt == 1) Thread.sleep(600) else if (attempt < 3) link = resolve(id, kind, attempt / 2 + 1) }
            }
            throw last!!
        }

        private fun fetch(from: Long, size: Int): ByteArray {
            val yt = YtRequest.isYt(link)
            val end = from + size - 1
            val c = URL(if (yt) YtRequest.chunkUrl(link, from, end) else link).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 12_000; c.readTimeout = 20_000
                if (yt) {
                    length = YtRequest.param(link, "clen")?.toLongOrNull() ?: length
                    if (length in 1..from) return ByteArray(0)
                    YtRequest.headers(link).forEach { (k, v) -> c.setRequestProperty(k, v) }
                    c.requestMethod = "POST"; c.doOutput = true
                    c.outputStream.use { it.write(YtRequest.BODY) }
                } else { c.setRequestProperty("User-Agent", WEB_UA); c.setRequestProperty("Range", "bytes=$from-$end") }
                val code = c.responseCode
                if (code == 416) return ByteArray(0)
                if (code != 206 && code != 200) throw IOException("YouTube trả lời HTTP $code")
                if (!yt || length < 0) {
                    if (code == 200 && from > 0 && !yt) throw IOException("máy chủ không cho tua")
                    c.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()?.let { length = it }
                }
                val b = c.inputStream.use { it.readNBytes(size) }
                // không rõ độ dài: khúc ngắn hơn yêu cầu nghĩa là đã hết bài
                if (length < 0) { if (b.size < size) length = from + b.size else throw IOException("không biết độ dài bài") }
                if (b.isEmpty()) throw IOException("YouTube không gửi dữ liệu")
                return b
            } finally { c.disconnect() }
        }
    }

    private inner class Direct(val r: Remote) : Source {
        private var at = 0L
        private var buf = r.chunk(0, 1 shl 20)
        override val length = r.length
        override fun read(pos: Long, max: Int): ByteArray {
            if (pos < at || pos >= at + buf.size) { buf = r.chunk(pos, 1 shl 21); at = pos }
            val o = (pos - at).toInt()
            return buf.copyOfRange(o, minOf(buf.size, o + max))
        }
    }

    /** Nhạc: tải cả bài về bộ nhớ tạm, vừa tải vừa cho đọc */
    private inner class Growing(val id: String) : Source, Runnable {
        private val dst = File(cacheDir, "yt_$id.audio")
        private val part = File(cacheDir, "yt_$id.part")
        @Volatile override var length = -1L
        @Volatile private var have = 0L
        @Volatile var failed = false
        @Volatile var done = false
        private val mon = Object()
        init {
            if (dst.length() > 0) { length = dst.length(); have = length; done = true; dst.setLastModified(System.currentTimeMillis()) } else pool.execute(this)
        }
        override fun run() {
            try {
                val r = Remote(id, "audio")
                RandomAccessFile(part, "rw").use { f ->
                    f.setLength(0)
                    while (length < 0 || have < length) {
                        val b = r.chunk(have, 1 shl 20)
                        if (b.isEmpty()) break
                        f.write(b)
                        synchronized(mon) { have += b.size; length = r.length; mon.notifyAll() }
                    }
                }
                if (have < length) throw IOException("thiếu dữ liệu")
                synchronized(mon) { done = part.renameTo(dst); mon.notifyAll() }
                trim()
            } catch (e: Exception) { lastError = e.message; synchronized(mon) { failed = true; mon.notifyAll() } }
        }
        private fun await(ok: () -> Boolean) = synchronized(mon) {
            val end = System.currentTimeMillis() + 45_000
            while (!ok() && !failed) { val left = end - System.currentTimeMillis(); if (left <= 0) break; mon.wait(left) }
            if (!ok()) throw IOException(lastError ?: "mạng chậm, hãy thử lại")
        }
        fun awaitLength() = await { length > 0 }
        fun file(): File { await { done }; return dst }
        override fun read(pos: Long, max: Int): ByteArray {
            await { have > pos || done }
            val n = minOf(max.toLong(), have - pos).toInt()
            // Windows không cho đổi tên file đang mở, nên mở rồi đóng ngay từng lần đọc trong khóa
            synchronized(mon) { RandomAccessFile(if (done) dst else part, "r").use { f -> f.seek(pos); val b = ByteArray(n); f.readFully(b); return b } }
        }
    }

    /** Tải trọn bài (dùng khi tải về máy hoặc tách beat) */
    fun audioFile(id: String): File = audio.compute(id) { _, g -> if (g == null || g.failed) Growing(id) else g }!!.file()

    private fun trim(limit: Long = 1L shl 30) {
        var sum = cacheSize()
        cacheDir.listFiles()?.filter { it.name.endsWith(".audio") }?.sortedBy { it.lastModified() }?.forEach { if (sum > limit) { sum -= it.length(); it.delete(); audio.remove(it.name.removePrefix("yt_").removeSuffix(".audio")) } }
    }
}
