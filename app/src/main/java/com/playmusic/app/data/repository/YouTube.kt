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
import android.content.Context
import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Bọc yt-dlp (youtubedl-android): tìm kiếm, lấy luồng nghe thử, tải âm thanh. */
object YouTube {
    val ready = MutableStateFlow(false)
    val initError = MutableStateFlow<String?>(null)

    private fun parse(j: JSONObject): YtItem? {
        val id = j.optString("id")
        if (id.isBlank()) return null
        val channel = j.optString("channel").ifBlank { j.optString("uploader") }
        return YtItem(
            id = id,
            title = j.optString("title").ifBlank { "Không tên" },
            channel = channel.ifBlank { "YouTube" },
            durationSec = j.optDouble("duration", 0.0).toLong(),
            thumbnail = "https://i.ytimg.com/vi/$id/mqdefault.jpg",
            url = "https://www.youtube.com/watch?v=$id",
        )
    }

    /** Thư mục cache của yt-dlp: giữ mã trình phát YouTube đã giải, lần sau khỏi tải và giải lại. */
    private fun YoutubeDLRequest.common(ctx: Context): YoutubeDLRequest {
        addOption("--cache-dir", File(ctx.cacheDir, "ytdlp").absolutePath)
        addOption("--no-warnings")
        return this
    }

    suspend fun search(ctx: Context, input: String): List<YtItem> =
        try {
            NewPipeSource.search(input).ifEmpty { if (ready.value) searchYtdlp(ctx, input) else emptyList() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // yt-dlp chỉ là đường dự phòng: chưa khởi tạo xong thì báo lỗi gốc
            if (!ready.value) throw e
            searchYtdlp(ctx, input)
        }

    private suspend fun searchYtdlp(ctx: Context, input: String): List<YtItem> = withContext(Dispatchers.IO) {
        val q = input.trim()
        val isUrl = q.startsWith("http://") || q.startsWith("https://")
        val req = YoutubeDLRequest(if (isUrl) q else "ytsearch15:$q").common(ctx)
        req.addOption("--dump-single-json")
        if (isUrl) req.addOption("--no-playlist") else req.addOption("--flat-playlist")
        val out = YoutubeDL.getInstance().execute(req).out
        val json = JSONObject(out)
        val entries = json.optJSONArray("entries")
        if (entries != null) {
            (0 until entries.length()).mapNotNull { parse(entries.getJSONObject(it)) }.distinctBy { it.id }
        } else listOfNotNull(parse(json))
    }

    // ---- Bộ nhớ đệm thông tin bài: phân tích một lần, dùng cho cả nghe thử lẫn tải ----
    private class Resolved(val url: String, val infoFile: File, val at: Long)
    private val resolved = java.util.concurrent.ConcurrentHashMap<String, Resolved>()
    private const val VALID_MS = 3 * 3600 * 1000L // link YouTube hết hạn sau ~6 giờ
    private val locks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    private fun fresh(id: String): Resolved? =
        resolved[id]?.takeIf { System.currentTimeMillis() - it.at < VALID_MS && it.infoFile.exists() }

    fun isReady(id: String) = fresh(id) != null

    private suspend fun resolve(ctx: Context, item: YtItem): Resolved {
        fresh(item.id)?.let { return it }
        val lock = locks.getOrPut(item.id) { kotlinx.coroutines.sync.Mutex() }
        return lock.withLock {
            fresh(item.id) ?: withContext(Dispatchers.IO) {
                val req = YoutubeDLRequest(item.url).common(ctx)
                req.addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                req.addOption("-j")
                req.addOption("--no-playlist")
                val out = YoutubeDL.getInstance().execute(req).out.trim()
                val line = out.lineSequence().lastOrNull { it.startsWith("{") } ?: error("Không đọc được thông tin bài")
                val url = JSONObject(line).optString("url")
                if (!url.startsWith("http")) error("Không lấy được luồng âm thanh")
                val dir = File(ctx.cacheDir, "info").apply { mkdirs() }
                val f = File(dir, "${item.id}.json")
                f.writeText(line)
                Resolved(url, f, System.currentTimeMillis()).also { resolved[item.id] = it }
            }
        }
    }

    /** Chuẩn bị sẵn (gọi ngầm sau khi tìm kiếm), lỗi thì bỏ qua. */
    suspend fun prefetch(ctx: Context, item: YtItem) = NewPipeSource.prefetch(item)

    /** Lấy địa chỉ luồng âm thanh để nghe thử (không lưu). */
    suspend fun streamUrl(ctx: Context, item: YtItem): String =
        try {
            NewPipeSource.audio(item).url
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            streamUrlYtdlp(ctx, item)
        }

    /** Dự phòng bằng yt-dlp (chậm hơn) khi NewPipe lỗi hoặc link bị từ chối khi phát. */
    suspend fun streamUrlYtdlp(ctx: Context, item: YtItem): String = retryAfterUpdate(ctx) {
        try {
            resolve(ctx, item).url
        } catch (e: Exception) {
            resolved.remove(item.id)
            throw e
        }
    }

    /** Tải âm thanh về M4A, lưu vào Music/PlayMusic. onProgress nhận 0..100. */
    suspend fun download(ctx: Context, item: YtItem, onProgress: (Float) -> Unit): Uri =
        try {
            downloadDirect(ctx, item, onProgress)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            NewPipeSource.forget(item.id)
            onProgress(0f)
            downloadYtdlp(ctx, item, onProgress)
        }

    /** Tải thẳng luồng âm thanh theo từng khúc (nhanh, không cần Python). */
    private suspend fun downloadDirect(ctx: Context, item: YtItem, onProgress: (Float) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            val pick = NewPipeSource.audio(item, forDownload = true)
            val dir = File(ctx.cacheDir, "dl/${item.id}").apply { deleteRecursively(); mkdirs() }
            val safe = item.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(100).ifBlank { item.id }
            val file = File(dir, "$safe.${pick.ext}")
            try {
                val chunk = 4L * 1024 * 1024
                val src = Uri.parse(pick.url)
                val total = src.getQueryParameter("clen")?.toLongOrNull() ?: -1L
                val headers = YtRequest.headersFor(src)
                var start = 0L
                file.outputStream().use { out ->
                    while (total < 0 || start < total) {
                        val end = if (total > 0) minOf(start + chunk, total) - 1 else start + chunk - 1
                        val conn = URL(YtRequest.chunkUrl(pick.url, start, end)).openConnection() as HttpURLConnection
                        var got = 0L
                        try {
                            conn.requestMethod = "POST"
                            conn.doOutput = true
                            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                            conn.connectTimeout = 15_000
                            conn.readTimeout = 30_000
                            conn.setFixedLengthStreamingMode(YtRequest.POST_BODY.size)
                            conn.outputStream.use { it.write(YtRequest.POST_BODY) }
                            val code = conn.responseCode
                            if (code !in 200..299) error("HTTP $code")
                            conn.inputStream.use { input ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    ensureActive() // cho phép hủy tải giữa chừng
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    got += n
                                    if (total > 0) onProgress(((start + got) * 100f / total).coerceAtMost(99f))
                                }
                            }
                        } finally {
                            conn.disconnect()
                        }
                        if (got == 0L) { if (total < 0) break else error("Không nhận được dữ liệu") }
                        start += got
                        if (total < 0 && got < chunk) break // đã hết file
                    }
                }
                val uri = MusicSaver.save(ctx, file)
                MusicSaver.saveExtras(ctx, uri, item)
                onProgress(100f)
                uri
            } finally {
                dir.deleteRecursively()
            }
        }

    private suspend fun downloadYtdlp(ctx: Context, item: YtItem, onProgress: (Float) -> Unit): Uri =
        retryAfterUpdate(ctx) {
            try {
                downloadOnce(ctx, item, resolve(ctx, item), onProgress)
            } catch (e: Exception) {
                // thông tin đã lưu có thể hết hạn: phân tích lại một lần
                resolved.remove(item.id)
                downloadOnce(ctx, item, resolve(ctx, item), onProgress)
            }
        }

    private suspend fun downloadOnce(ctx: Context, item: YtItem, info: Resolved, onProgress: (Float) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "dl/${item.id}")
            dir.deleteRecursively()
            dir.mkdirs()
            try {
                // --load-info-json: bỏ qua bước phân tích YouTube, tải thẳng
                val req = YoutubeDLRequest(emptyList<String>()).common(ctx)
                req.addOption("--load-info-json", info.infoFile.absolutePath)
                req.addOption("-f", "bestaudio[ext=m4a]/bestaudio")
                req.addOption("-x")
                req.addOption("--audio-format", "m4a")
                req.addOption("--audio-quality", "0")
                req.addOption("--embed-metadata")
                req.addOption("--embed-thumbnail")
                req.addOption("--convert-thumbnails", "jpg")
                // tải theo từng khúc 10 MB để YouTube không bóp tốc độ
                req.addOption("--http-chunk-size", "10M")
                req.addOption("-o", "${dir.absolutePath}/%(title).100s.%(ext)s")
                YoutubeDL.getInstance().execute(req, item.id) { progress, _, _ -> onProgress(progress) }
                val file = dir.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("m4a", "mp3", "opus", "webm") }
                    ?: error("Không thấy file sau khi tải")
                MusicSaver.save(ctx, file).also { MusicSaver.saveExtras(ctx, it, item) }
            } finally {
                dir.deleteRecursively()
            }
        }

    /** Dừng tiến trình yt-dlp đang tải bài này (nếu đang dùng đường dự phòng). */
    fun cancel(id: String) {
        try { YoutubeDL.getInstance().destroyProcessById(id) } catch (_: Throwable) {}
    }

    /** Dùng kênh nightly của yt-dlp vì YouTube đổi liên tục, bản stable thường chậm vài ngày. */
    suspend fun updateYtdlp(ctx: Context): String = withContext(Dispatchers.IO) {
        val status = YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.NIGHTLY)
        ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
            .edit().putLong("ytdlp_updated", System.currentTimeMillis()).apply()
        status?.name ?: "DONE"
    }

    private var autoUpdated = false

    /** Nếu lỗi do yt-dlp cũ (YouTube từ chối), tự cập nhật một lần rồi thử lại. */
    private suspend fun <T> retryAfterUpdate(ctx: Context, block: suspend () -> T): T =
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (autoUpdated) throw e
            autoUpdated = true
            try {
                updateYtdlp(ctx)
            } catch (_: Exception) {
                throw e
            }
            block()
        }
}
