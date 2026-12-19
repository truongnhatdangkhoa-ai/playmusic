package com.playmusic.app.ui.player

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.models.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player

@Composable
fun MiniPlayer(vm: PlayerVM, onOpen: () -> Unit) {
    val item = vm.current ?: return
    val md = item.mediaMetadata
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .shadow(10.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(cs.surfaceVariant)
            .border(1.dp, Brush.linearGradient(listOf(Orange.copy(alpha = 0.7f), Purple.copy(alpha = 0.5f), Cyan.copy(alpha = 0.7f))), RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen)
    ) {
        Row(Modifier.padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            VinylDisc(item.localConfiguration?.uri, md.artworkUri, vm.isPlaying, Modifier.size(56.dp), secondsPerTurn = 8, showGrooves = false)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(md.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = cs.onSurface, style = MaterialTheme.typography.titleSmall)
                Text(md.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (item.mediaId.startsWith("yt:")) vm.loadInfo?.let {
                    Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = cs.secondary, style = MaterialTheme.typography.labelSmall)
                }
            }
            vm.currentLocalSong()?.let { song ->
                val fav = vm.isFavorite(song.mediaId)
                IconButton(onClick = { vm.toggleFavorite(song.mediaId) }, modifier = Modifier.size(48.dp)) {
                    Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Yêu thích",
                        Modifier.size(28.dp), tint = if (fav) Pink else cs.onSurface)
                }
            }
            IconButton(
                onClick = { vm.togglePlay() },
                modifier = Modifier.size(50.dp).clip(CircleShape).background(WarmBrush)
            ) {
                Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng", Modifier.size(32.dp), tint = Color.Black)
            }
            IconButton(onClick = { vm.next() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.SkipNext, "Bài kế", Modifier.size(32.dp), tint = cs.onSurface)
            }
        }
        LinearProgressIndicator(
            progress = { if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(3.dp),
            color = cs.primary,
            trackColor = cs.outline.copy(alpha = 0.3f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(vm: PlayerVM, onClose: () -> Unit) {
    val item = vm.current
    val md = item?.mediaMetadata
    val remaining by SleepTimer.remaining.collectAsState()
    val endOfTrack by SleepTimer.endOfTrack.collectAsState()
    var showTimer by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val dur = vm.durationMs.coerceAtLeast(1L)
    val timerActive = remaining != null || endOfTrack

    var addTo by remember { mutableStateOf<Song?>(null) }
    val song = vm.currentLocalSong()
    val ytItem = vm.currentYtItem()
    val isYt = item?.mediaId?.startsWith("yt:") == true
    val white = Color.White
    val dim = Color.White.copy(alpha = 0.65f)

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0E1E))) {
        // nền: ảnh bìa phóng to, làm mờ và tối lại
        if (item != null) {
            SongArt(
                item.localConfiguration?.uri, md?.artworkUri,
                Modifier.fillMaxSize().blur(60.dp).alpha(0.55f), 0.dp
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.45f), Color(0xFF0B0E1E))
        )))
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Đóng", Modifier.size(36.dp), tint = white)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PHÁT TỪ", color = dim, style = MaterialTheme.typography.labelMedium,
                        letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp))
                    Text(vm.playSource, color = white, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (ytItem != null) {
                    IconButton(onClick = { onClose(); vm.openVideo(ytItem) }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Rounded.OndemandVideo, "Xem video", tint = white)
                    }
                } else Spacer(Modifier.size(52.dp))
            }
            Spacer(Modifier.weight(0.5f))
            VinylDisc(item?.localConfiguration?.uri, md?.artworkUri, vm.isPlaying, Modifier.fillMaxWidth(0.84f))
            Spacer(Modifier.weight(0.5f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(48.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(md?.title?.toString() ?: "Chưa phát bài nào", maxLines = 2, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center, color = white,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(md?.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = dim, modifier = Modifier.padding(top = 4.dp))
                }
                if (song != null) {
                    val fav = vm.isFavorite(song.mediaId)
                    IconButton(onClick = { vm.toggleFavorite(song.mediaId) }, modifier = Modifier.size(48.dp)) {
                        Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Yêu thích",
                            Modifier.size(30.dp), tint = if (fav) Pink else white)
                    }
                } else Spacer(Modifier.size(48.dp))
            }
            Spacer(Modifier.height(18.dp))
            Slider(
                value = drag ?: (vm.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let { vm.seekTo((it * dur).toLong()) }; drag = null },
                colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = white.copy(alpha = 0.25f))
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(drag?.let { (it * dur).toLong() } ?: vm.positionMs), color = dim, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Text(formatTime(vm.durationMs), color = dim, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.toggleShuffle() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Shuffle, "Ngẫu nhiên", Modifier.size(30.dp), tint = if (vm.shuffle) Cyan else white)
                }
                IconButton(onClick = { vm.previous() }, modifier = Modifier.size(64.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Bài trước", Modifier.size(48.dp), tint = white)
                }
                Box(
                    Modifier.size(82.dp).clip(CircleShape).border(2.5.dp, white, CircleShape).clickable { vm.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng", Modifier.size(50.dp), tint = white)
                }
                IconButton(onClick = { vm.next() }, modifier = Modifier.size(64.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Bài kế", Modifier.size(48.dp), tint = white)
                }
                IconButton(onClick = { vm.cycleRepeat() }, modifier = Modifier.size(56.dp)) {
                    Icon(if (vm.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        "Lặp lại", Modifier.size(30.dp), tint = if (vm.repeat != Player.REPEAT_MODE_OFF) Cyan else white)
                }
            }
            Text(
                when {
                    remaining != null -> "Tắt nhạc sau ${formatTime(remaining!!)}"
                    endOfTrack -> "Dừng sau bài này"
                    else -> (if (vm.shuffle) "Ngẫu nhiên" else "Theo thứ tự") + when (vm.repeat) {
                        Player.REPEAT_MODE_ALL -> " · lặp danh sách"
                        Player.REPEAT_MODE_ONE -> " · lặp một bài"
                        else -> ""
                    }
                },
                color = if (timerActive) Cyan else dim, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.weight(0.25f))
            // hàng công cụ dưới cùng như ZingMP3
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showTimer = true }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.Timer, "Hẹn giờ", Modifier.size(28.dp), tint = if (timerActive) Cyan else white)
                }
                IconButton(onClick = { song?.let { addTo = it } }, enabled = song != null, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.PlaylistAdd, "Thêm vào playlist", Modifier.size(28.dp),
                        tint = if (song != null) white else white.copy(alpha = 0.3f))
                }
                Text(
                    if (isYt) "YOUTUBE" else "TRÊN MÁY",
                    color = dim, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(white.copy(alpha = 0.10f))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
                val dl = ytItem?.let { vm.downloads[it.id] }
                IconButton(onClick = { ytItem?.let { vm.download(it) } }, enabled = ytItem != null && dl == null,
                    modifier = Modifier.size(52.dp)) {
                    Icon(if (dl != null && dl < 0f) Icons.Rounded.DownloadDone else Icons.Rounded.Download, "Tải về",
                        Modifier.size(28.dp), tint = if (ytItem != null) white else white.copy(alpha = 0.3f))
                }
                IconButton(onClick = { showQueue = true }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.QueueMusic, "Hàng đợi", Modifier.size(28.dp), tint = white)
                }
            }
        }
    }
    addTo?.let { AddToPlaylistDialog(vm, it) { addTo = null } }

    if (showTimer) {
        AlertDialog(
            onDismissRequest = { showTimer = false },
            title = { Text("Hẹn giờ tắt nhạc") },
            text = {
                Column {
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        Text(
                            "$m phút",
                            Modifier.fillMaxWidth().clickable { SleepTimer.startMinutes(m); showTimer = false }.padding(vertical = 12.dp)
                        )
                    }
                    Text(
                        "Tự chọn số phút…",
                        Modifier.fillMaxWidth().clickable { showTimer = false; showCustom = true }.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Dừng sau khi hết bài hiện tại",
                        Modifier.fillMaxWidth().clickable { SleepTimer.startEndOfTrack(); showTimer = false }.padding(vertical = 12.dp)
                    )
                }
            },
            confirmButton = {
                if (timerActive) TextButton(onClick = { SleepTimer.cancel(); showTimer = false }) { Text("Tắt hẹn giờ") }
            },
            dismissButton = { TextButton(onClick = { showTimer = false }) { Text("Đóng") } }
        )
    }

    if (showCustom) {
        var minutes by remember { mutableStateOf("") }
        val value = minutes.toIntOrNull()
        val valid = value != null && value in 1..720
        AlertDialog(
            onDismissRequest = { showCustom = false },
            title = { Text("Hẹn giờ tự chọn") },
            text = {
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { text -> minutes = text.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    label = { Text("Số phút (1 đến 720)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { SleepTimer.startMinutes(value!!); showCustom = false },
                    enabled = valid
                ) { Text("Bắt đầu") }
            },
            dismissButton = { TextButton(onClick = { showCustom = false }) { Text("Hủy") } }
        )
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Text("Hàng đợi (${vm.queue.size})", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.fillMaxWidth()) {
                itemsIndexed(vm.queue) { i, mi ->
                    val isCur = i == vm.currentIndex
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.skipTo(i); showQueue = false }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SongArt(mi.localConfiguration?.uri, mi.mediaMetadata.artworkUri, Modifier.size(40.dp), 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(mi.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(mi.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.aspectRatio1(): Modifier = this.then(Modifier.aspectRatio(1f))
