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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Máy chủ nhỏ trong app (chỉ máy này gọi được) đứng giữa ffmpeg và YouTube:
 * tải theo từng khúc để không bị bóp tốc độ, nhận tới đâu đưa ngay tới đó, video thì tải trước vài khúc cùng lúc,
 * và giữ nhạc đã nghe trong bộ nhớ tạm để tua và nghe lại ngay.
 */
class YtProxy(private val cacheDir: File, private val resolve: (id: String, kind: String, attempt: Int) -> String) {
    private companion object { const val AHEAD = 12; const val LAST = 3; const val KEEP = 48 }
    private val token = java.util.UUID.randomUUID().toString().replace("-", "")
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val pool = Executors.newCachedThreadPool { Thread(it, "yt-proxy").apply { isDaemon = true } }
    private val audio = ConcurrentHashMap<String, Growing>()
    /** vài video mở gần nhất: ffmpeg hỏi nhiều lần cho một video nên link và dữ liệu đã tải phải dùng lại được */
    private val videos = LinkedHashMap<String, Video>()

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
        // ffmpeg dùng lại kết nối vừa bị máy chủ này đóng thì sẽ báo lỗi, nên nói trước là mỗi lần hỏi một kết nối
        ex.responseHeaders.set("Connection", "close")
        val src: Source = try {
            if (kind == "audio") audio.compute(id) { _, g -> if (g == null || g.failed) Growing(id) else g }!!.also { it.awaitLength() }
            else video(id, kind).also { it.awaitLength() }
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

    /** dừng hẳn, không thử lại */
    private class Gone(m: String) : IOException(m)
    /** máy chủ từ chối link này */
    private class Refused(m: String) : IOException(m)
    /** link dùng cho lần mở kế tiếp, xem [Remote.renew] */
    private val replaced = ConcurrentHashMap<String, String>()

    private interface Source { val length: Long; fun read(pos: Long, max: Int): ByteArray }

    /** Lý do lần lỗi gần nhất, để báo cho người dùng */
    @Volatile var lastError: String? = null; private set

    /** Một luồng trên YouTube, đọc theo khúc (nhiều khúc cùng lúc được); link hỏng thì lấy link mới, rồi đến cách dự phòng */
    private inner class Remote(val id: String, val kind: String) {
        @Volatile private var link = replaced.remove("$kind/$id") ?: try { resolve(id, kind, 0) } catch (e: Exception) { lastError = e.message; throw e }
        private var renewed = 0
        @Volatile private var started = false
        @Volatile var length = if (YtRequest.isYt(link)) YtRequest.param(link, "clen")?.toLongOrNull() ?: -1L else -1L; private set

        /** Tải [size] byte từ [from], đưa từng phần cho [sink] ngay khi nhận được. Trả về số byte nhận được, ít hơn [size] là đã hết. */
        fun chunk(from: Long, size: Int, sink: (ByteArray, Int) -> Unit): Int {
            var got = 0
            var last: Exception? = null
            var again = false
            for (attempt in 0..LAST + 1) {
                val used = link
                try { return got + fetch(used, from + got, size - got) { b, n -> started = true; sink(b, n); got += n } }
                catch (e: Gone) { throw e }
                catch (e: Exception) {
                    last = e; lastError = e.message
                    Log.add("$kind $id: khúc ${from / 1024} KB hỏng sau ${got / 1024} KB: ${e.message ?: e.javaClass.simpleName}")
                    // mạng chập chờn thì thử lại link cũ một lần, còn bị từ chối thì đổi link ngay
                    if (e !is Refused && !again) { again = true; Thread.sleep(400) } else if (attempt <= LAST) renew(used)
                }
            }
            throw last!!
        }

        /** Các khúc tải cùng lúc hay hỏng cùng lúc: chỉ lấy link mới một lần cho cả nhóm */
        @Synchronized private fun renew(bad: String) {
            if (link != bad) return
            var new: String? = null
            while (new == null) new = try { resolve(id, kind, minOf(++renewed, LAST)) } catch (e: Exception) { lastError = e.message; if (renewed >= LAST) throw e else null }
            // link mới là file khác (chất lượng khác): không nối tiếp vào phần đã tải được, phải mở lại từ đầu bằng link đó
            if (started && YtRequest.param(new, "clen") != YtRequest.param(bad, "clen")) { replaced["$kind/$id"] = new; throw Gone("đổi luồng") }
            length = YtRequest.param(new, "clen")?.toLongOrNull() ?: if (YtRequest.isYt(bad)) -1L else length
            link = new
        }

        /** Trả về số byte nhận thêm; phần đã nhận trước khi đứt vẫn được giữ qua [sink] */
        private fun fetch(link: String, from: Long, size: Int, sink: (ByteArray, Int) -> Unit): Int {
            if (size <= 0 || length in 1..from) return 0
            // cách hỏi riêng của YouTube không cho biết độ dài, nên link thiếu độ dài thì hỏi kiểu thường
            val yt = YtRequest.isYt(link) && length > 0
            val end = from + size - 1
            val c = URL(if (yt) YtRequest.chunkUrl(link, from, end) else link).openConnection() as HttpURLConnection
            var ok = false
            try {
                c.connectTimeout = 12_000; c.readTimeout = 20_000
                if (yt) {
                    YtRequest.headers(link).forEach { (k, v) -> c.setRequestProperty(k, v) }
                    c.requestMethod = "POST"; c.doOutput = true
                    c.outputStream.use { it.write(YtRequest.BODY) }
                } else { (if (YtRequest.isYt(link)) YtRequest.headers(link) else mapOf("User-Agent" to WEB_UA)).forEach { (k, v) -> c.setRequestProperty(k, v) }; c.setRequestProperty("Range", "bytes=$from-$end") }
                val code = c.responseCode
                if (code == 416) return 0
                if (code != 206 && code != 200) throw Refused("YouTube trả lời HTTP $code")
                if (code == 200 && from > 0 && !yt) throw IOException("máy chủ không cho tua")
                if (length < 0) c.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()?.let { length = it }
                val want = if (length > 0) minOf(size.toLong(), length - from).toInt() else size
                val b = ByteArray(32768); var n = 0
                val input = c.inputStream
                while (n < want) { val r = input.read(b, 0, minOf(b.size, want - n)); if (r < 0) break; sink(b, r); n += r }
                if (n == 0) throw IOException("YouTube không gửi dữ liệu")
                // không rõ độ dài: khúc ngắn hơn yêu cầu nghĩa là đã hết bài
                if (length < 0) { if (n < size) length = from + n else throw IOException("không biết độ dài bài") }
                else if (n < want) throw IOException("đứt giữa chừng")
                // đọc hết thì giữ kết nối cho khúc sau, khỏi bắt tay lại từ đầu
                ok = code == 206 || yt
                if (ok) input.close()
                return n
            } finally { if (!ok) c.disconnect() }
        }
    }

    /** đã có link của video này chưa (chưa có nghĩa là còn đang hỏi YouTube) */
    fun linked(id: String, kind: String) = synchronized(videos) { videos["$kind/$id"]?.linked == true }

    private fun video(id: String, kind: String): Video {
        val gone = ArrayList<Video>()
        val v = synchronized(videos) {
            val k = "$kind/$id"
            val v = videos.remove(k)?.takeIf { !it.failed } ?: Video(id, kind)
            videos[k] = v
            while (videos.size > 2) videos.remove(videos.keys.first())?.let { gone += it }
            v
        }
        gone.forEach { it.close() }
        return v
    }

    /** Video: chia khúc 0,5 MB, tải khúc đang cần ngay và tải trước vài khúc sau đó, chỉ giữ phần gần chỗ đang xem trong bộ nhớ */
    private inner class Video(val id: String, val kind: String) : Source {
        private val size = 1 shl 19
        private inner class Block { val data = ByteArray(size); @Volatile var have = 0; @Volatile var done = false; @Volatile var error: Exception? = null; val born = System.nanoTime(); fun ms() = (System.nanoTime() - born) / 1_000_000 }
        private val blocks = LinkedHashMap<Long, Block>(32, 0.75f, true)
        private val mon = Object()
        private val remote = lazy { Remote(id, kind) }
        private val ahead = AtomicInteger()
        /** số khúc tải trước cùng lúc: YouTube bóp tốc độ từng kết nối thì mở thêm kết nối */
        @Volatile private var lanes = 2
        val linked get() = remote.isInitialized()
        @Volatile private var closed = false
        @Volatile var failed = false; private set
        @Volatile private var want = 0L
        override val length: Long get() = remote.value.length

        fun close() { closed = true; synchronized(mon) { blocks.clear(); mon.notifyAll() } }

        fun awaitLength() {
            try { remote.value } catch (e: Exception) { failed = true; throw e }
            if (length < 0) { val b = need(0); await(b) { length > 0 } }
        }

        /** Khúc đang cần: chưa có thì tải ngay, không xếp hàng sau các khúc tải trước */
        private fun need(i: Long): Block = synchronized(mon) {
            blocks[i]?.takeIf { it.error == null } ?: Block().also { b -> blocks[i] = b; trim(); pool.execute { load(i, b) } }
        }

        private fun load(i: Long, b: Block) {
            try {
                remote.value.chunk(i * size, size) { d, n ->
                    if (closed) throw Gone("đã đóng")
                    System.arraycopy(d, 0, b.data, b.have, n)
                    synchronized(mon) { b.have += n; mon.notifyAll() }
                }
                synchronized(mon) { b.done = true; mon.notifyAll() }
                val speed = b.have / maxOf(b.ms(), 1) // KB/giây
                lanes = if (b.have < size) lanes else (700 / maxOf(speed, 1)).toInt().coerceIn(2, 6)
                if (i < 3 || speed < 150) Log.add("$kind $id: khúc $i ${b.have / 1024} KB trong ${b.ms()} ms, $lanes luồng")
                if (i == want) readAhead()
            } catch (e: Exception) { synchronized(mon) { b.error = e; mon.notifyAll() } }
        }

        /** Tải trước [AHEAD] khúc, mỗi lúc [lanes] khúc */
        private fun readAhead() {
            while (!closed && ahead.get() < lanes) {
                val i = synchronized(mon) { (want + 1..want + AHEAD).firstOrNull { it * size < length && blocks[it] == null }?.also { blocks[it] = Block(); trim() } } ?: return
                val b = synchronized(mon) { blocks[i] } ?: return
                ahead.incrementAndGet()
                pool.execute { try { load(i, b) } finally { ahead.decrementAndGet() }; if (b.error == null) readAhead() }
            }
        }

        private fun trim() { val it = blocks.entries.iterator(); while (blocks.size > KEEP && it.hasNext()) { val e = it.next(); if (e.key !in want..want + AHEAD && (e.value.done || e.value.error != null)) it.remove() } }

        private fun await(b: Block, ok: () -> Boolean) = synchronized(mon) {
            val end = System.currentTimeMillis() + 45_000
            while (!ok() && b.error == null && !closed) { val left = end - System.currentTimeMillis(); if (left <= 0) break; mon.wait(left) }
            if (!ok()) { failed = true; throw IOException(b.error?.message ?: "mạng chậm, hãy thử lại") }
        }

        override fun read(pos: Long, max: Int): ByteArray {
            val i = pos / size; val o = (pos % size).toInt()
            want = i
            val b = need(i)
            await(b) { b.have > o || b.done }
            // khúc đang cần được dùng trọn đường truyền, xong hoặc chậm quá mới tải trước
            if (b.done || b.ms() > 700) readAhead()
            return b.data.copyOfRange(o, maxOf(o, minOf(b.have, o + max)))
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
                        val n = r.chunk(have, 1 shl 20) { b, n ->
                            f.write(b, 0, n)
                            synchronized(mon) { have += n; length = r.length; mon.notifyAll() }
                        }
                        if (n == 0) break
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
