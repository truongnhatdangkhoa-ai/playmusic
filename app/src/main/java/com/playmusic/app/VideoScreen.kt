package com.playmusic.app

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView

/** Xem video YouTube trong app (tối đa 720p). Trình phát riêng, nhạc nền tạm dừng khi mở. */
@OptIn(UnstableApi::class)
@Composable
fun VideoScreen(vm: PlayerVM, item: YtItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var error by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("") }
    val player = remember { ExoPlayer.Builder(ctx).build() }

    BackHandler {
        vm.videoPosition = player.currentPosition
        onClose()
    }

    LaunchedEffect(item.id) {
        try {
            val pick = NewPipeSource.video(item)
            label = pick.label
            val http = DefaultHttpDataSource.Factory().setUserAgent(WEB_UA).setAllowCrossProtocolRedirects(true)
            val factory = ProgressiveMediaSource.Factory(http)
            val v = factory.createMediaSource(MediaItem.fromUri(pick.videoUrl))
            val source = if (pick.audioUrl != null)
                MergingMediaSource(v, factory.createMediaSource(MediaItem.fromUri(pick.audioUrl)))
            else v
            player.setMediaSource(source)
            player.prepare()
            if (vm.videoPosition > 0) player.seekTo(vm.videoPosition)
            player.playWhenReady = true
        } catch (e: Exception) {
            error = "Không mở được video: ${e.message?.take(150)}"
        }
    }

    DisposableEffect(Unit) {
        val l = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = "Lỗi phát video: ${e.errorCodeName}"
            }
        }
        player.addListener(l)
        onDispose {
            vm.videoPosition = player.currentPosition
            player.removeListener(l)
            player.release()
        }
    }

    val playerView: @Composable (Modifier) -> Unit = { m ->
        Box(m.background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        this.player = player
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (error == null && label.isEmpty()) CircularProgressIndicator()
            error?.let { Text(it, color = Color.White, modifier = Modifier.padding(24.dp)) }
        }
    }

    if (landscape) {
        // Xoay ngang: video toàn màn hình
        playerView(Modifier.fillMaxSize())
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.videoPosition = player.currentPosition; onClose() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.ArrowBack, "Quay lại")
            }
            Text("Video", style = MaterialTheme.typography.titleMedium)
        }
        playerView(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Column(Modifier.padding(16.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleLarge)
            Text(
                item.channel + (if (label.isNotEmpty()) " · $label" else ""),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.size(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    player.pause()
                    vm.playYoutube(item)
                    onClose()
                }) {
                    Icon(Icons.Rounded.Headphones, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Chỉ nghe")
                }
                OutlinedButton(onClick = { vm.download(item) }) {
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Tải nhạc")
                }
            }
            Text(
                "Xoay ngang điện thoại để xem toàn màn hình.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}
