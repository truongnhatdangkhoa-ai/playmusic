package com.playmusic.app.data.repository

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.karaoke.*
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

const val WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

/** Chỉnh mạng cho từng nền tảng, và nơi nhận nhật ký từng lần hỏi */
object NpNet {
    @Volatile var connectMs = 15_000
    @Volatile var trace: ((String) -> Unit)? = null
    /** máy chủ vừa nối không được: lần sau chờ ngắn hơn, vì một lần lấy link phải hỏi nhiều nơi nối tiếp nhau */
    internal val bad = ConcurrentHashMap<String, Long>()
}

/** Kết nối mạng cho NewPipeExtractor. */
private class NpDownloader : Downloader() {
    override fun execute(request: Request): Response {
        val url = URL(request.url())
        val t0 = System.currentTimeMillis()
        var size = 0; var code = 0
        try { return ask(url, request).also { code = it.responseCode(); size = it.responseBody().length } }
        catch (e: Exception) {
            if (e is java.net.SocketTimeoutException || e is java.net.ConnectException) NpNet.bad[url.host] = System.currentTimeMillis()
            NpNet.trace?.invoke("hỏi ${url.host}${url.path.take(60)}: ${e.javaClass.simpleName} ${e.message?.take(60)} sau ${System.currentTimeMillis() - t0} ms"); throw e
        } finally { if (code != 0) { NpNet.bad.remove(url.host); NpNet.trace?.invoke("hỏi ${url.host}${url.path.take(60)}: $code, ${size / 1024} KB, ${System.currentTimeMillis() - t0} ms") } }
    }

    private fun ask(url: URL, request: Request): Response {
        val conn = url.openConnection() as HttpURLConnection
        var done = false
        try {
            conn.requestMethod = request.httpMethod()
            val recent = NpNet.bad[url.host]?.let { System.currentTimeMillis() - it < 600_000 } == true
            conn.connectTimeout = if (recent) minOf(2_500, NpNet.connectMs) else NpNet.connectMs
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", WEB_UA)
            request.headers().forEach { (k, vs) ->
                if (!k.equals("Accept-Encoding", true)) vs.forEach { conn.addRequestProperty(k, it) }
            }
            // trang YouTube nén còn khoảng 1/5
            conn.setRequestProperty("Accept-Encoding", "gzip")
            request.dataToSend()?.let { data ->
                conn.doOutput = true
                conn.outputStream.use { it.write(data) }
            }
            val code = conn.responseCode
            if (code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val zipped = conn.contentEncoding.equals("gzip", true)
            val raw = stream?.use { it.readBytes() } ?: ByteArray(0)
            // câu hỏi HEAD không có nội dung dù vẫn báo là nén
            val body = (if (zipped && raw.isNotEmpty()) java.util.zip.GZIPInputStream(raw.inputStream()).readBytes() else raw).toString(Charsets.UTF_8)
            done = true
            val headers = conn.headerFields.filterKeys { it != null }
            return Response(code, conn.responseMessage, headers, body, conn.url.toString())
        } finally {
            // đọc trọn vẹn thì giữ kết nối cho lần hỏi sau
            if (!done) conn.disconnect()
        }
    }
}

data class AudioPick(val url: String, val ext: String)
data class VideoPick(val videoUrl: String, val audioUrl: String?, val label: String)

/** Tìm kiếm và lấy luồng YouTube bằng NewPipeExtractor (chạy trong app, không cần Python). */
object NewPipeSource {
    @Volatile private var inited = false

    private fun ensureInit() {
        if (inited) return
        synchronized(this) {
            if (!inited) {
                NewPipe.init(NpDownloader(), Localization("vi", "VN"), ContentCountry("VN"))
                inited = true
            }
        }
    }

    private val yt get() = ServiceList.YouTube

    fun idOf(url: String): String? = try { yt.streamLHFactory.getId(url) } catch (_: Exception) { null }

    private fun toItem(id: String, title: String, channel: String?, durationSec: Long): YtItem = YtItem(
        id = id,
        title = title.ifBlank { "Không tên" },
        channel = channel?.ifBlank { null } ?: "YouTube",
        durationSec = durationSec.coerceAtLeast(0),
        thumbnail = "https://i.ytimg.com/vi/$id/mqdefault.jpg",
        url = "https://www.youtube.com/watch?v=$id",
    )

    suspend fun search(input: String): List<YtItem> = withContext(Dispatchers.IO) {
        ensureInit()
        val q = input.trim()
        if (q.startsWith("http://") || q.startsWith("https://")) {
            val info = info(q)
            return@withContext listOf(toItem(info.id, info.name, info.uploaderName, info.duration))
        }
        val handler = yt.searchQHFactory.fromQuery(q, listOf("videos"), "")
        val result = SearchInfo.getInfo(yt, handler)
        result.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { s ->
            val id = idOf(s.url) ?: return@mapNotNull null
            toItem(id, s.name, s.uploaderName, s.duration)
        }.distinctBy { it.id } // YouTube đôi khi trả trùng bài, danh sách trùng mã làm app tự đóng
    }

    /** Bài/video liên quan mà YouTube đề xuất cho một bài (như cột "Tiếp theo" của YouTube). */
    suspend fun related(item: YtItem): List<YtItem> = withContext(Dispatchers.IO) {
        val info = info(item.url)
        info.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { s ->
            val id = idOf(s.url) ?: return@mapNotNull null
            if (s.duration <= 0) return@mapNotNull null // bỏ phát trực tiếp
            toItem(id, s.name, s.uploaderName, s.duration)
        }.distinctBy { it.id } // YouTube đôi khi trả trùng bài, danh sách trùng mã làm app tự đóng
    }

    /**
     * Phụ đề của video YouTube (dạng WebVTT) để làm lời bài hát khi LRCLIB không có.
     * Ưu tiên phụ đề người đăng tự làm, tiếng Việt trước; sau đó mới đến phụ đề tự động.
     */
    suspend fun captionsVtt(ytId: String): String? = withContext(Dispatchers.IO) {
        val info = info("https://www.youtube.com/watch?v=$ytId")
        val subs = info.subtitles.filter { it.isUrl && it.format == MediaFormat.VTT }
        if (subs.isEmpty()) return@withContext null
        val pick = subs.sortedWith(compareBy(
            { if (it.isAutoGenerated) 1 else 0 },
            { if (it.languageTag.startsWith("vi")) 0 else 1 }
        )).first()
        val c = URL(pick.content).openConnection() as HttpURLConnection
        try {
            c.setRequestProperty("User-Agent", WEB_UA)
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null
        } finally { c.disconnect() }
    }

    /** Gợi ý từ khóa khi đang gõ (giống ô tìm kiếm YouTube). */
    suspend fun suggestions(q: String): List<String> = withContext(Dispatchers.IO) {
        ensureInit()
        yt.suggestionExtractor.suggestionList(q).take(8)
    }

    // StreamInfo giữ 3 giờ (link YouTube hết hạn sau khoảng 6 giờ)
    private class Cached(val info: StreamInfo, val at: Long)
    private val cache = ConcurrentHashMap<String, Cached>()

    private fun info(url: String): StreamInfo {
        ensureInit()
        val id = idOf(url) ?: url
        // tiếng, hình và phụ đề hay hỏi cùng lúc: chỉ hỏi YouTube một lần, các bên còn lại chờ dùng chung
        synchronized(asking.computeIfAbsent(id) { Any() }) {
            cache[id]?.takeIf { System.currentTimeMillis() - it.at < 3 * 3600_000L }?.let { return it.info }
            val info = StreamInfo.getInfo(yt, url)
            cache[id] = Cached(info, System.currentTimeMillis())
            return info
        }
    }
    private val asking = ConcurrentHashMap<String, Any>()

    fun forget(id: String) { cache.remove(id) }

    /** Tuổi (giây) của thông tin đã lưu, null nếu chưa có */
    fun cacheAgeSec(id: String): Long? = cache[id]?.let { (System.currentTimeMillis() - it.at) / 1000 }

    /** true: chọn luồng âm thanh bitrate thấp để tiết kiệm dữ liệu khi nghe online */
    @Volatile var preferLowData = false

    private fun bestAudio(info: StreamInfo, forDownload: Boolean = false): AudioStream? {
        val prog = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val m4a = prog.filter { it.format == MediaFormat.M4A }
        if (preferLowData && !forDownload) {
            return m4a.minByOrNull { it.averageBitrate } ?: prog.minByOrNull { it.averageBitrate }
        }
        return m4a.maxByOrNull { it.averageBitrate } ?: prog.maxByOrNull { it.averageBitrate }
    }

    suspend fun audio(item: YtItem, forDownload: Boolean = false): AudioPick = withContext(Dispatchers.IO) {
        val a = bestAudio(info(item.url), forDownload) ?: error("Không có luồng âm thanh")
        AudioPick(a.content, if (a.format == MediaFormat.M4A) "m4a" else (a.format?.suffix ?: "webm"))
    }

    suspend fun prefetch(item: YtItem) {
        try { withContext(Dispatchers.IO) { info(item.url) } } catch (_: Exception) {}
    }

    private fun height(v: VideoStream): Int = v.resolution.takeWhile { it.isDigit() }.toIntOrNull() ?: 0

    /** Link luồng có sẵn cả hình và tiếng (thường 360p) */
    suspend fun muxed(item: YtItem, maxHeight: Int): String = withContext(Dispatchers.IO) {
        val all = info(item.url).videoStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        (all.filter { height(it) <= maxHeight }.ifEmpty { all }).maxByOrNull { height(it) }?.content ?: error("Không có luồng gộp")
    }

    /** Video tối đa maxHeight (MP4) ghép với âm thanh; không có thì dùng luồng có sẵn tiếng. */
    suspend fun video(item: YtItem, maxHeight: Int = 480): VideoPick = withContext(Dispatchers.IO) {
        val info = info(item.url)
        // video dùng âm thanh nhẹ hơn (~128 kbps) để dành băng thông cho hình
        val audio = bestAudio(info)
        val vOnly = info.videoOnlyStreams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                it.format == MediaFormat.MPEG_4 && height(it) in 1..maxHeight
        }.maxByOrNull { height(it) }
        if (vOnly != null && audio != null) return@withContext VideoPick(vOnly.content, audio.content, vOnly.resolution)
        val muxedAll = info.videoStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val muxed = (muxedAll.filter { height(it) <= maxHeight }.ifEmpty { muxedAll }).maxByOrNull { height(it) } ?: error("Không có luồng video")
        VideoPick(muxed.content, null, muxed.resolution)
    }

    /** Luồng chỉ có hình (nhẹ hơn vì không kèm tiếng) để làm nền karaoke; không có thì dùng luồng kèm tiếng. */
    suspend fun videoOnly(ytId: String, maxHeight: Int): String = withContext(Dispatchers.IO) {
        val info = info("https://www.youtube.com/watch?v=$ytId")
        val vOnly = info.videoOnlyStreams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.MPEG_4 && height(it) > 0
        }
        val muxed = info.videoStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val pick = vOnly.filter { height(it) <= maxHeight }.maxByOrNull { height(it) }
            ?: muxed.minByOrNull { height(it) } ?: vOnly.minByOrNull { height(it) }
            ?: error("Không có luồng video")
        pick.content
    }
}
