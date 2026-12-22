package com.playmusic.app.ui.player

import com.playmusic.app.PlayerVM
import com.playmusic.app.data.repository.LyricsResult
import com.playmusic.app.ui.components.SongArt
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/** Tải và chạy video nền khi khung hát đang hiện; ra khỏi app hoặc tắt công tắc thì ngừng tải. */
@Composable
fun KaraokeBackdropEffect(vm: PlayerVM, land: Boolean) {
    val ytId = vm.currentYtId()
    // màn hình dọc chỉ có khung hát khi bài có lời chạy
    val active = vm.karaVideoOn && (land || vm.lyrics is LyricsResult.Synced)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(ytId, active, owner) {
        if (ytId == null || !active) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.karaBackdrop.run(ytId, vm.audioLowData) { vm.audioClock() }
        }
    }
}

/** Nền khung hát: ảnh bìa nằm trên video, có hình thì ảnh bìa mờ dần đi; lớp tối phía dưới giữ cho lời dễ đọc. */
@Composable
fun KaraokeBackdropView(vm: PlayerVM, modifier: Modifier = Modifier) {
    val item = vm.current
    val b = vm.karaBackdrop
    val shown by animateFloatAsState(if (b.visible) 1f else 0f, tween(500), label = "video nền")
    Box(modifier) {
        b.player?.let { p ->
            // phủ kín khung, phần thừa bị cắt
            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
                val wide = b.ratio > maxWidth / maxHeight
                val w = if (wide) maxHeight * b.ratio else maxWidth
                val h = if (wide) maxHeight else maxWidth / b.ratio
                key(p) {
                    // TextureView (không phải SurfaceView) để bo góc và mờ dần được
                    AndroidView(
                        factory = { TextureView(it).also { v -> p.setVideoTextureView(v) } },
                        onRelease = { p.clearVideoTextureView(it) },
                        modifier = Modifier.requiredSize(w, h)
                    )
                }
            }
        }
        if (item != null) SongArt(item.localConfiguration?.uri, item.mediaMetadata.artworkUri, Modifier.fillMaxSize().alpha(1f - shown), 0.dp)
        // video thường sáng và nhiều chi tiết hơn ảnh bìa nên tối thêm
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.15f + 0.10f * shown),
            0.5f to Color.Black.copy(alpha = 0.25f + 0.20f * shown),
            1f to Color.Black.copy(alpha = 0.65f + 0.10f * shown))))
    }
}

/** Công tắc nền video; chỉ hiện với bài có nguồn YouTube */
@Composable
fun KaraokeBackdropToggle(vm: PlayerVM, tint: Color = Color.White) {
    if (vm.currentYtId() == null) return
    val on = vm.karaVideoOn
    IconButton(onClick = { vm.updateKaraVideo(!on) }) {
        Icon(if (on) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff, if (on) "Tắt nền video" else "Bật nền video", tint = tint)
    }
}
