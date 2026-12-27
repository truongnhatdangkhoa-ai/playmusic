package com.playmusic.app.data.local

import com.playmusic.app.*
import com.playmusic.app.data.repository.*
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
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Lưu file đã tải vào Music/PlayMusic để tự xuất hiện trong thư viện nhạc. */
object MusicSaver {
    /** Tên file an toàn từ tên bài */
    fun safeName(s: String, fallback: String = "PlayMusic") =
        s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(90).ifBlank { fallback }

    fun save(ctx: Context, file: File): Uri {
        val mime = when (file.extension.lowercase()) {
            "m4a", "mp4" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/x-wav"
            "opus", "ogg" -> "audio/ogg"
            "webm" -> "audio/webm"
            else -> "audio/*"
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/PlayMusic")
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values
            ) ?: error("Không tạo được file trong Music/PlayMusic")
            try {
                resolver.openOutputStream(uri)!!.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
            } catch (e: Exception) { resolver.delete(uri, null, null); throw e } // hết bộ nhớ: không để lại file dở
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "PlayMusic")
        dir.mkdirs()
        val dest = File(dir, file.name)
        file.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), null, null)
        return Uri.fromFile(dest)
    }

    /** File tải thẳng không có thẻ tên nghệ sĩ và ảnh bìa: lưu riêng theo mã bài trong MediaStore. */
    fun saveExtras(ctx: Context, uri: Uri, item: YtItem) {
        val key = uri.lastPathSegment ?: return
        ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE).edit()
            .putString("artist_$key", item.channel)
            .putString("title_$key", item.title)
            .putString("ytid_$key", item.id).apply()
        try {
            val dir = File(ctx.filesDir, "art").apply { mkdirs() }
            val conn = java.net.URL("https://i.ytimg.com/vi/${item.id}/hqdefault.jpg").openConnection()
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.getInputStream().use { input -> File(dir, "$key.jpg").outputStream().use { input.copyTo(it) } }
        } catch (_: Exception) {}
    }

    fun artFile(ctx: Context, uri: Uri): File? =
        uri.lastPathSegment?.let { File(ctx.filesDir, "art/$it.jpg") }?.takeIf { it.exists() }
}
