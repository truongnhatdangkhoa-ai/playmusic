package com.playmusic.app.models

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Song(
    val mediaId: String,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val downloaded: Boolean,
    /** thời điểm thêm vào máy (giây, theo MediaStore) */
    val dateAdded: Long = 0,
    val sizeBytes: Long = 0,
    /** thư mục chứa, dạng tương đối như "Music/PlayMusic" */
    val folder: String = "",
) {
    /** tên, ca sĩ, album đã bỏ dấu để tìm kiếm; tính một lần rồi giữ lại */
    val searchText: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        listOf(title, artist, album).joinToString("\n") { com.playmusic.app.data.local.Taste.plain(it) }
    }
}

data class YtItem(
    val id: String,
    val title: String,
    val channel: String,
    val durationSec: Long,
    val thumbnail: String,
    val url: String,
)

fun Song.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(mediaId)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setIsPlayable(true)
                .build()
        )
        .build()

fun YtItem.toMediaItem(streamUrl: String): MediaItem =
    MediaItem.Builder()
        .setMediaId("yt:$id")
        .setUri(streamUrl)
        .setCustomCacheKey(MediaCache.keyFor(id, streamUrl))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(channel)
                .setArtworkUri(Uri.parse(thumbnail))
                .setIsPlayable(true)
                .build()
        )
        .build()

fun formatTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0)) / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

data class Playlist(val id: String, val name: String, val songIds: List<String>)

data class RecoSection(val title: String, val items: List<YtItem>)

/** Một lần nghe trong lịch sử */
data class PlayEvent(val mediaId: String, val at: Long)

/** Thống kê một thư mục nhạc */
data class FolderInfo(val path: String, val count: Int, val sizeBytes: Long, val hidden: Boolean)

/** Cách sắp xếp danh sách bài */
enum class SongSort(val label: String) { TITLE("Tên bài"), ARTIST("Nghệ sĩ"), DURATION("Thời lượng"), DATE("Mới thêm") }

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}.replace('.', ',')
