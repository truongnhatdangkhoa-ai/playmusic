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
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

object LocalLibrary {
    private val VOLUME = Regex("^/storage/[^/]+/(?:0/)?")

    /** "/storage/emulated/0/Music/Abc/x.mp3" -> "Music/Abc" */
    fun folderOf(path: String): String {
        val dir = path.substringBeforeLast('/', "")
        val m = VOLUME.find(dir)
        return (if (m != null) dir.substring(m.range.last + 1) else dir).trim('/').ifBlank { "(gốc)" }
    }

    fun load(ctx: Context): List<Song> {
        val collection = if (Build.VERSION.SDK_INT >= 29)
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        @Suppress("DEPRECATION")
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 5000"
        val prefs = ctx.getSharedPreferences("playmusic", Context.MODE_PRIVATE)
        val songs = ArrayList<Song>()
        try {
            ctx.contentResolver.query(
                collection, projection, selection, null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                @Suppress("DEPRECATION")
                val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val artist = c.getString(iArtist)?.takeIf { it != "<unknown>" }
                        ?: prefs.getString("artist_$id", null) ?: "Không rõ nghệ sĩ"
                    val path = c.getString(iData) ?: ""
                    songs += Song(
                        mediaId = "local:$id",
                        uri = ContentUris.withAppendedId(collection, id),
                        title = prefs.getString("title_$id", null) ?: c.getString(iTitle) ?: "Không tên",
                        artist = artist,
                        album = c.getString(iAlbum) ?: "",
                        durationMs = c.getLong(iDur),
                        downloaded = path.contains("/Music/PlayMusic/"),
                        dateAdded = c.getLong(iAdded),
                        sizeBytes = c.getLong(iSize),
                        folder = folderOf(path),
                    )
                }
            }
        } catch (_: SecurityException) {
            // chưa được cấp quyền đọc nhạc
        }
        return songs
    }
}
