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
    val player = remember {
        ExoPlayer.Builder(ctx)
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    // phát sau 2 giây đệm, rồi tải trước tới 60 giây để đỡ giật khi mạng chập chờn
                    .setBufferDurationsMs(20_000, 60_000, 2_000, 4_000)
                    .build()
            )
            .build()
    }
    var quality by remember { mutableStateOf(vm.videoQuality) }

    BackHandler {
        vm.videoPosition = player.currentPosition
        onClose()
    }

    LaunchedEffect(item.id, quality) {
        error = null
        label = ""
        val resumeAt = if (player.mediaItemCount > 0) player.currentPosition else vm.videoPosition
        try {
            val pick = NewPipeSource.video(item, quality)
            label = pick.label
            val factory = ProgressiveMediaSource.Factory(YtRequest.factory(ctx))
            val v = factory.createMediaSource(MediaItem.fromUri(pick.videoUrl))
            val source = if (pick.audioUrl != null)
                MergingMediaSource(v, factory.createMediaSource(MediaItem.fromUri(pick.audioUrl)))
            else v
            player.setMediaSource(source)
            player.prepare()
            if (resumeAt > 0) player.seekTo(resumeAt)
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
            Spacer(Modifier.size(12.dp))
            Text("Chất lượng (mạng yếu nên chọn thấp)", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)) {
                listOf(360, 480, 720, 1080).forEach { h ->
                    androidx.compose.material3.FilterChip(
                        selected = quality == h,
                        onClick = { if (quality != h) { quality = h; vm.changeVideoQuality(h) } },
                        label = { Text("${h}p") }
                    )
                }
            }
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
            val vp = vm.videoDownloads[item.id]
            OutlinedButton(
                onClick = { vm.downloadVideo(item) },
                enabled = vp == null,
                modifier = Modifier.padding(top = 10.dp)
            ) {
                Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        vp == null -> "Tải video ${quality}p"
                        vp < 0f -> "Đã tải video"
                        else -> "Đang tải video ${vp.toInt()}%"
                    }
                )
            }
            if (vp != null && vp >= 0f) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { vp / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            }
            Text(
                "Xoay ngang điện thoại để xem toàn màn hình. Video tải về lưu ở Movies/PlayMusic, xem bằng thư viện ảnh.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}
