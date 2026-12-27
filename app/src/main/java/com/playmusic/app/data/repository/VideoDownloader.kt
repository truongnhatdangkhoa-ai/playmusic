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
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/** Tải luồng YouTube theo từng khúc (POST, range) vào file. onBytes nhận (đã tải, tổng). */
fun fetchYtTo(url: String, file: File, onBytes: (Long, Long) -> Unit) {
    val chunk = 4L * 1024 * 1024
    val src = Uri.parse(url)
    val total = src.getQueryParameter("clen")?.toLongOrNull() ?: -1L
    val headers = YtRequest.headersFor(src)
    var start = 0L
    file.outputStream().use { out ->
        while (total < 0 || start < total) {
            val end = if (total > 0) minOf(start + chunk, total) - 1 else start + chunk - 1
            val conn = URL(YtRequest.chunkUrl(url, start, end)).openConnection() as HttpURLConnection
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
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        got += n
                        onBytes(start + got, total)
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (got == 0L) { if (total < 0) break else error("Không nhận được dữ liệu") }
            start += got
            if (total < 0 && got < chunk) break
        }
    }
}

/** Tải video (hình + tiếng ghép thành MP4) vào Movies/PlayMusic. */
object VideoDownloader {
    suspend fun download(ctx: Context, item: YtItem, maxHeight: Int, onProgress: (Float) -> Unit): String =
        withContext(Dispatchers.IO) {
            val pick = NewPipeSource.video(item, maxHeight)
            val dir = File(ctx.cacheDir, "vdl/${item.id}").apply { deleteRecursively(); mkdirs() }
            try {
                val vFile = File(dir, "v.mp4")
                val aFile = File(dir, "a.m4a")
                val vTotal = Uri.parse(pick.videoUrl).getQueryParameter("clen")?.toLongOrNull() ?: 0L
                val aTotal = pick.audioUrl?.let { Uri.parse(it).getQueryParameter("clen")?.toLongOrNull() } ?: 0L
                val all = (vTotal + aTotal).coerceAtLeast(1)
                fetchYtTo(pick.videoUrl, vFile) { done, _ -> ensureActive(); onProgress((done * 95f / all).coerceAtMost(95f)) }
                pick.audioUrl?.let { url ->
                    fetchYtTo(url, aFile) { done, _ -> ensureActive(); onProgress(((vTotal + done) * 95f / all).coerceAtMost(95f)) }
                }
                val safe = item.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(90).ifBlank { item.id }
                val out = File(dir, "$safe (${pick.label}).mp4")
                if (pick.audioUrl != null) mux(vFile, aFile, out) else vFile.renameTo(out)
                ensureActive()
                onProgress(98f)
                save(ctx, out)
                onProgress(100f)
                pick.label
            } finally {
                dir.deleteRecursively()
            }
        }

    /** Ghép hình và tiếng bằng MediaMuxer của Android (không cần ffmpeg, rất nhanh). */
    private fun mux(video: File, audio: File, out: File) {
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val extractors = listOf(MediaExtractor().apply { setDataSource(video.absolutePath) },
            MediaExtractor().apply { setDataSource(audio.absolutePath) })
        try {
            val tracks = extractors.map { ex ->
                val idx = (0 until ex.trackCount).first { i ->
                    val mime = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: ""
                    mime.startsWith("video/") || mime.startsWith("audio/")
                }
                ex.selectTrack(idx)
                muxer.addTrack(ex.getTrackFormat(idx))
            }
            muxer.start()
            val buf = ByteBuffer.allocate(2 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            extractors.forEachIndexed { k, ex ->
                while (true) {
                    info.offset = 0
                    info.size = ex.readSampleData(buf, 0)
                    if (info.size < 0) break
                    info.presentationTimeUs = ex.sampleTime
                    info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    muxer.writeSampleData(tracks[k], buf, info)
                    ex.advance()
                }
            }
            muxer.stop()
        } finally {
            extractors.forEach { it.release() }
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    private fun save(ctx: Context, file: File) {
        if (Build.VERSION.SDK_INT >= 29) {
            val r = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/PlayMusic")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("Không tạo được file video")
            try {
                r.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            } catch (e: Exception) { r.delete(uri, null, null); throw e } // hết bộ nhớ: không để lại file dở
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            r.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "PlayMusic").apply { mkdirs() }
            val dest = File(dir, file.name)
            file.copyTo(dest, overwrite = true)
            MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), null, null)
        }
    }
}
