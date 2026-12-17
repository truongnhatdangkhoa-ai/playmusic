package com.playmusic.app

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
)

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
