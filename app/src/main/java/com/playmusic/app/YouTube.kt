package com.playmusic.app

import android.content.Context
import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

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

    suspend fun search(input: String): List<YtItem> = withContext(Dispatchers.IO) {
        val q = input.trim()
        val isUrl = q.startsWith("http://") || q.startsWith("https://")
        val req = YoutubeDLRequest(if (isUrl) q else "ytsearch20:$q")
        req.addOption("--dump-single-json")
        req.addOption("--no-warnings")
        if (isUrl) req.addOption("--no-playlist") else req.addOption("--flat-playlist")
        val out = YoutubeDL.getInstance().execute(req).out
        val json = JSONObject(out)
        val entries = json.optJSONArray("entries")
        if (entries != null) {
            (0 until entries.length()).mapNotNull { parse(entries.getJSONObject(it)) }
        } else listOfNotNull(parse(json))
    }

    /** Lấy địa chỉ luồng âm thanh để nghe thử (không lưu). */
    suspend fun streamUrl(ctx: Context, item: YtItem): String = retryAfterUpdate(ctx) { streamUrlOnce(item) }

    private suspend fun streamUrlOnce(item: YtItem): String = withContext(Dispatchers.IO) {
        val req = YoutubeDLRequest(item.url)
        req.addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
        req.addOption("-g")
        req.addOption("--no-playlist")
        val out = YoutubeDL.getInstance().execute(req).out.trim()
        out.lineSequence().firstOrNull { it.startsWith("http") } ?: error("Không lấy được luồng âm thanh")
    }

    /** Tải âm thanh về M4A, lưu vào Music/PlayMusic. onProgress nhận 0..100. */
    suspend fun download(ctx: Context, item: YtItem, onProgress: (Float) -> Unit): Uri =
        retryAfterUpdate(ctx) { downloadOnce(ctx, item, onProgress) }

    private suspend fun downloadOnce(ctx: Context, item: YtItem, onProgress: (Float) -> Unit): Uri = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "dl/${item.id}")
        dir.deleteRecursively()
        dir.mkdirs()
        try {
            val req = YoutubeDLRequest(item.url)
            req.addOption("-f", "bestaudio[ext=m4a]/bestaudio")
            req.addOption("-x")
            req.addOption("--audio-format", "m4a")
            req.addOption("--audio-quality", "0")
            req.addOption("--embed-metadata")
            req.addOption("--embed-thumbnail")
            req.addOption("--convert-thumbnails", "jpg")
            req.addOption("--no-playlist")
            req.addOption("-o", "${dir.absolutePath}/%(title).100s.%(ext)s")
            YoutubeDL.getInstance().execute(req, item.id) { progress, _, _ -> onProgress(progress) }
            val file = dir.listFiles()?.firstOrNull { it.extension.lowercase() in setOf("m4a", "mp3", "opus", "webm") }
                ?: error("Không thấy file sau khi tải")
            MusicSaver.save(ctx, file)
        } finally {
            dir.deleteRecursively()
        }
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
