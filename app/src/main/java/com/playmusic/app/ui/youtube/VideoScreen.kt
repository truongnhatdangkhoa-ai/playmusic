package com.playmusic.app.ui.youtube

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay
import com.playmusic.app.*
import com.playmusic.app.data.local.*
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
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView

/** Khung hiển thị video, gắn với trình phát dùng chung trong PlayerVM. */
@Composable
private fun VideoSurface(vm: PlayerVM, modifier: Modifier, controls: Boolean, pip: Boolean = false, onView: (PlayerView) -> Unit = {}) {
    // đang thu nhỏ ngoài app: chỉ khung PipVideo được gắn trình phát
    if (vm.inPip && !pip) { Box(modifier.background(Color.Black)); return }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    if (TvMode.on) { // phím remote do VideoTv xử lý
                        isFocusable = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    }
                    onView(this)
                }
            },
            update = { v ->
                v.player = vm.videoPlayer
                v.useController = controls
                v.keepScreenOn = vm.videoPlaying // đang xem thì màn hình không tự tắt
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize()
        )
        if (vm.videoError == null && vm.videoLabel.isEmpty()) CircularProgressIndicator()
        vm.videoError?.let { Text(it, color = Color.White, modifier = Modifier.padding(16.dp)) }
    }
}

/** Video phủ kín khung thu nhỏ ngoài app */
@Composable
fun PipVideo(vm: PlayerVM) = VideoSurface(vm, Modifier.fillMaxSize(), controls = false, pip = true)

/** Màn hình xem video lớn. Back hoặc nút mũi tên xuống: thu nhỏ, video vẫn chạy. */
internal fun android.content.Context.findActivity(): android.app.Activity? {
    var c = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

/** Ép xoay ngang (chạy được cả khi máy đang khóa xoay) hoặc trả về như cũ. */
internal fun setLandscape(act: android.app.Activity?, on: Boolean) {
    if (act == null || TvMode.on) return // TV luôn nằm ngang
    act.requestedOrientation = if (on) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    val ctl = androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView)
    if (on) {
        ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    } else {
        ctl.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
fun VideoScreen(vm: PlayerVM, item: YtItem) {
    if (TvMode.on) { VideoTv(vm, item); return }
    val act = androidx.compose.ui.platform.LocalContext.current.findActivity()
    // khung thu nhỏ luôn "nằm ngang": không được coi là người dùng xoay máy
    val small = vm.inPip || (android.os.Build.VERSION.SDK_INT >= 24 && act?.isInPictureInPictureMode == true)
    val landscape = !small && LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // rời màn hình video (thu nhỏ/tắt) thì trả lại hướng màn hình bình thường
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { setLandscape(act, false) } }
    androidx.compose.runtime.LaunchedEffect(landscape) {
        if (!landscape && !small) setLandscape(act, false)
    }
    BackHandler {
        if (landscape) setLandscape(act, false) else vm.minimizeVideo()
    }

    if (landscape) {
        androidx.compose.runtime.LaunchedEffect(Unit) { setLandscape(act, true) }
        Box(Modifier.fillMaxSize()) {
            VideoSurface(vm, Modifier.fillMaxSize(), controls = true)
            IconButton(
                onClick = { setLandscape(act, false); act?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT },
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(48.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.45f))
            ) { Icon(Icons.Rounded.FullscreenExit, "Thoát toàn màn hình", tint = Color.White) }
        }
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.minimizeVideo() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Thu nhỏ", Modifier.size(34.dp))
            }
            Text("Video", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { (act as? MainActivity)?.enterPip() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.PictureInPictureAlt, "Thu nhỏ ra ngoài app")
            }
            IconButton(onClick = { vm.closeVideo() }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.Close, "Tắt video")
            }
        }
        Box {
            VideoSurface(vm, Modifier.fillMaxWidth().aspectRatio(16f / 9f), controls = true)
            IconButton(
                onClick = { setLandscape(act, true) },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(44.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.45f))
            ) { Icon(Icons.Rounded.Fullscreen, "Xem ngang toàn màn hình", tint = Color.White) }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            VideoDetails(vm, item)
            Text(
                "Bấm mũi tên xuống hoặc nút Back để thu nhỏ video và tìm video khác. Bấm nút ⛶ trên video để xem ngang toàn màn hình (kể cả khi máy đang khóa xoay). Video tải về lưu ở Movies/PlayMusic.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 16.dp)
            )
        }
    }
}

/** Tên video, chất lượng, nút nghe/tải và video liên quan */
@Composable
private fun ColumnScope.VideoDetails(vm: PlayerVM, item: YtItem) {
    Text(item.title, style = MaterialTheme.typography.titleLarge)
    Text(
        item.channel + (if (vm.videoLabel.isNotEmpty()) " · ${vm.videoLabel}" else ""),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
    Spacer(Modifier.size(12.dp))
    Text("Chất lượng (mạng yếu nên chọn thấp)", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)) {
        listOf(360, 480, 720, 1080).forEach { h ->
            FilterChip(
                selected = vm.videoQuality == h,
                onClick = { vm.changeVideoQuality(h) },
                label = { Text("${h}p") }
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = { vm.closeVideo(); vm.playYoutube(item) }) {
            Icon(Icons.Rounded.Headphones, null)
            Spacer(Modifier.width(6.dp))
            Text("Chỉ nghe")
        }
        val ap = vm.downloads[item.id]
        OutlinedButton(onClick = { vm.download(item) }, enabled = ap == null) {
            Icon(Icons.Rounded.Download, null)
            Spacer(Modifier.width(6.dp))
            Text(when { ap == null -> "Tải nhạc"; ap < 0f -> "Đã tải nhạc"; else -> "Đang tải ${ap.toInt()}%" })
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
                vp == null -> "Tải video ${vm.videoQuality}p"
                vp < 0f -> "Đã tải video"
                else -> "Đang tải video ${vp.toInt()}%"
            }
        )
    }
    if (vp != null && vp >= 0f) {
        LinearProgressIndicator(progress = { vp / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    }
    if (vm.videoRelated.isNotEmpty()) {
        Text("Video liên quan", style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
        vm.videoRelated.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clickable { vm.openVideo(r) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                coil.compose.AsyncImage(
                    model = r.thumbnail, contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.width(144.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text("${r.channel} · ${formatTime(r.durationSec * 1000)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Video trên TV: mở ra là xem toàn màn hình, điều khiển bằng remote; bấm xuống để chọn chất lượng, tải về */
@Composable
private fun VideoTv(vm: PlayerVM, item: YtItem) {
    var full by remember(item.id) { mutableStateOf(true) }
    var hint by remember(item.id) { mutableStateOf(true) }
    var pv by remember { mutableStateOf<PlayerView?>(null) }
    val focus = remember { FocusRequester() }
    BackHandler { if (full) vm.closeVideo() else full = true }
    LaunchedEffect(item.id) { delay(7000); hint = false }
    if (!full) {
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp)) {
            VideoSurface(vm, Modifier.weight(1.1f).aspectRatio(16f / 9f), controls = false)
            Column(Modifier.weight(1f).padding(start = 24.dp).verticalScroll(rememberScrollState())) { VideoDetails(vm, item) }
        }
        return
    }
    fun seek(ms: Long) { vm.videoPlayer?.let { it.seekTo((it.currentPosition + ms).coerceAtLeast(0)) }; pv?.showController() }
    LaunchedEffect(Unit) { delay(80); try { focus.requestFocus() } catch (_: Exception) {} }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        val down = e.type == KeyEventType.KeyDown
        when {
            TvMode.isOk(e.key) -> { if (!down) { vm.toggleVideoPlay(); pv?.showController() }; true }
            e.key == Key.DirectionLeft -> { if (down) seek(-10_000); true }
            e.key == Key.DirectionRight -> { if (down) seek(10_000); true }
            e.key == Key.DirectionUp -> { if (down) pv?.showController(); true }
            e.key == Key.DirectionDown -> { if (!down) full = false; true }
            else -> false
        }
    }) {
        VideoSurface(vm, Modifier.fillMaxSize(), controls = true) { pv = it }
        Box(Modifier.fillMaxSize().focusRequester(focus).focusable())
        if (hint) Text("OK: dừng/phát  •  ◀ ▶: tua 10 giây  •  ▼: chất lượng, tải về  •  Back: thoát", color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp).clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 8.dp))
    }
}

/** Khung video thu nhỏ ở góc dưới, video vẫn chạy trong lúc dùng app. */
@Composable
fun MiniVideo(vm: PlayerVM, item: YtItem, modifier: Modifier) {
    Column(
        modifier
            .width(230.dp)
            .shadow(12.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box {
            VideoSurface(vm, Modifier.fillMaxWidth().aspectRatio(16f / 9f), controls = false)
            // lớp trong suốt để bấm phóng to
            Box(Modifier.matchParentSizeCompat().clickable { vm.expandVideo() })
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
            Text(
                item.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { vm.toggleVideoPlay() }, modifier = Modifier.size(40.dp)) {
                Icon(if (vm.videoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng")
            }
            IconButton(onClick = { vm.closeVideo() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Close, "Tắt video")
            }
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
