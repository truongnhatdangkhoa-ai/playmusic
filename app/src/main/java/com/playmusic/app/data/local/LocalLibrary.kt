package com.playmusic.app.data.local

import com.playmusic.app.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.models.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

object LocalLibrary {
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
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 10000"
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
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val artist = c.getString(iArtist)?.takeIf { it != "<unknown>" }
                        ?: prefs.getString("artist_$id", null) ?: "Không rõ nghệ sĩ"
                    val path = c.getString(iData) ?: ""
                    songs += Song(
                        mediaId = "local:$id",
                        uri = ContentUris.withAppendedId(collection, id),
                        title = c.getString(iTitle) ?: "Không tên",
                        artist = artist,
                        album = c.getString(iAlbum) ?: "",
                        durationMs = c.getLong(iDur),
                        downloaded = path.contains("/Music/PlayMusic/"),
                    )
                }
            }
        } catch (_: SecurityException) {
            // chưa được cấp quyền đọc nhạc
        }
        return songs
    }
}
