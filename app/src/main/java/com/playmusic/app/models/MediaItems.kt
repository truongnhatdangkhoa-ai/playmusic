package com.playmusic.app.models

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.playmusic.app.data.repository.MediaCache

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
