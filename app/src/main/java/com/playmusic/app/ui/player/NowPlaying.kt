package com.playmusic.app.ui.player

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
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import com.playmusic.app.truyen.Truyen
import com.playmusic.app.ui.truyen.StoryMiniPlayer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay

// ===================== Thanh phát nhỏ =====================
@Composable
fun MiniPlayer(vm: PlayerVM, onOpen: () -> Unit) {
    if (Truyen.active && !TvMode.on) { StoryMiniPlayer(vm); return }
    val item = vm.current ?: return
    val md = item.mediaMetadata
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(8.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surfaceContainerHighest)
    ) {
        Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).tvRemember().clickable(onClick = onOpen).padding(start = 8.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            VinylDisc(item.localConfiguration?.uri, md.artworkUri, vm.isPlaying, Modifier.size(50.dp), secondsPerTurn = 8, showGrooves = false)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(md.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                Text(md.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            }
            if (vm.loadingStream != null) CircularProgressIndicator(Modifier.size(22.dp).padding(end = 6.dp), strokeWidth = 2.dp)
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(AccentBrush).clickable { vm.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng",
                    Modifier.size(28.dp), tint = PmOnAccent)
            }
            IconButton(onClick = { vm.next() }, modifier = Modifier.size(46.dp)) {
                Icon(Icons.Rounded.SkipNext, "Bài kế", Modifier.size(30.dp), tint = cs.onSurface)
            }
        }
        LinearProgressIndicator(
            progress = { if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp).height(2.dp).clip(RoundedCornerShape(1.dp)),
            color = cs.primary, trackColor = cs.outline.copy(alpha = 0.35f), drawStopIndicator = {}
        )
    }
}

// ===================== Màn hình đang phát =====================
@Composable
private fun RoundIcon(icon: ImageVector, desc: String, size: Int = 44, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = MaterialTheme.colorScheme.onBackground) }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(if (active) cs.primary.copy(alpha = 0.22f) else cs.onBackground.copy(alpha = 0.07f))
            .clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = if (active) cs.primary else cs.onBackground, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) cs.primary else cs.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Nền mờ từ ảnh bìa, phủ màu nền giao diện */
@Composable
fun ArtBackdrop(vm: PlayerVM) {
    val item = vm.current
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxSize().background(bg)) {
        if (item != null) SongArt(item.localConfiguration?.uri, item.mediaMetadata.artworkUri,
            Modifier.fillMaxSize().blur(70.dp).alpha(if (LocalIsDark.current) 0.5f else 0.35f), 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
            PmSecondary.copy(alpha = 0.18f), bg.copy(alpha = 0.65f), bg
        ))))
    }
}

/** Thanh thời gian, tách riêng để mỗi nhịp cập nhật chỉ vẽ lại phần này chứ không phải cả màn hình */
@Composable
private fun SeekBar(vm: PlayerVM) {
    val cs = MaterialTheme.colorScheme
    var drag by remember { mutableStateOf<Float?>(null) }
    val dur = vm.durationMs.coerceAtLeast(1L)
    PmSlider(
        value = drag ?: (vm.positionMs.toFloat() / dur).coerceIn(0f, 1f),
        onValueChange = { drag = it },
        onValueChangeFinished = { drag?.let { vm.seekTo((it * dur).toLong()) }; drag = null },
        tvStep = 10_000f / dur,
        colors = SliderDefaults.colors(thumbColor = cs.primary, activeTrackColor = cs.primary,
            inactiveTrackColor = cs.onBackground.copy(alpha = 0.18f))
    )
    Row(Modifier.fillMaxWidth()) {
        Text(formatTime(drag?.let { (it * dur).toLong() } ?: vm.positionMs), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.weight(1f))
        Text(formatTime(vm.durationMs), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(vm: PlayerVM, onClose: () -> Unit) {
    val item = vm.current
    val md = item?.mediaMetadata
    val cs = MaterialTheme.colorScheme
    // TV: mở ra là nút Phát/Tạm dừng được chọn sẵn
    val playFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    if (TvMode.on) LaunchedEffect(Unit) { delay(400); try { playFocus.requestFocus() } catch (_: Exception) {} }
    val remaining by SleepTimer.remaining.collectAsState()
    val endOfTrack by SleepTimer.endOfTrack.collectAsState()
    val tracksLeft by SleepTimer.tracksLeft.collectAsState()
    val eq by AudioFx.state.collectAsState()
    var sheet by remember { mutableStateOf<String?>(null) }    // queue | timer | eq
    var showLyrics by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf<Song?>(null) }
    val timerActive = remaining != null || endOfTrack || tracksLeft != null
    val song = vm.currentLocalSong()
    val ytItem = vm.currentYtItem()
    val isYt = item?.mediaId?.startsWith("yt:") == true

    if (showLyrics) { LyricsScreen(vm) { showLyrics = false }; return }

    // phần dưới đĩa than: tên bài, thanh thời gian, nút (điện thoại xếp dọc, TV đặt bên phải)
    val details: @Composable ColumnScope.() -> Unit = {
            // ---- tên bài ----
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(md?.title?.toString() ?: "Chưa phát bài nào", style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(md?.artist?.toString() ?: "", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    if (item != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isYt) "YOUTUBE" else "TRÊN MÁY", style = MaterialTheme.typography.labelSmall, color = cs.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(cs.primary.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp))
                        if (isYt) vm.loadInfo?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                if (song != null) {
                    val fav = vm.isFavorite(song.mediaId)
                    IconButton(onClick = { vm.toggleFavorite(song.mediaId) }, modifier = Modifier.size(52.dp)) {
                        Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Yêu thích",
                            Modifier.size(30.dp), tint = if (fav) PmHeart else cs.onBackground)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SeekBar(vm)
            // ---- nút điều khiển ----
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.toggleShuffle() }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.Shuffle, "Ngẫu nhiên", Modifier.size(28.dp), tint = if (vm.shuffle) cs.primary else cs.onBackground)
                }
                RoundIcon(Icons.Rounded.SkipPrevious, "Bài trước", 60) { vm.previous() }
                Box(
                    Modifier.size(78.dp).shadow(14.dp, CircleShape, spotColor = PmPrimary).clip(CircleShape).background(AccentBrush)
                        .focusRequester(playFocus).clickable { vm.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng",
                        Modifier.size(46.dp), tint = PmOnAccent)
                }
                RoundIcon(Icons.Rounded.SkipNext, "Bài kế", 60) { vm.next() }
                IconButton(onClick = { vm.cycleRepeat() }, modifier = Modifier.size(52.dp)) {
                    Icon(if (vm.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        "Lặp lại", Modifier.size(28.dp), tint = if (vm.repeat != Player.REPEAT_MODE_OFF) cs.primary else cs.onBackground)
                }
            }
            Text(
                when {
                    remaining != null -> "Tắt nhạc sau ${formatTime(remaining!!)}"
                    tracksLeft != null -> "Dừng sau $tracksLeft bài nữa"
                    endOfTrack -> "Dừng sau bài này"
                    else -> (if (vm.shuffle) "Phát ngẫu nhiên" else "Phát theo thứ tự") + when (vm.repeat) {
                        Player.REPEAT_MODE_ALL -> " • lặp danh sách"; Player.REPEAT_MODE_ONE -> " • lặp một bài"; else -> ""
                    }
                },
                color = if (timerActive) cs.primary else cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp)
            )
            Spacer(Modifier.weight(0.2f))
            // ---- hàng chức năng ----
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(Icons.Rounded.QueueMusic, "Hàng đợi", false, Modifier.weight(1f)) { sheet = "queue" }
                ActionTile(Icons.Rounded.Lyrics, "Lời bài hát", false, Modifier.weight(1f)) { showLyrics = true }
                ActionTile(Icons.Rounded.Timer, if (remaining != null) formatTime(remaining!!) else "Hẹn giờ", timerActive, Modifier.weight(1f)) { sheet = "timer" }
                ActionTile(Icons.Rounded.Equalizer, "Equalizer", eq.enabled, Modifier.weight(1f)) { sheet = "eq" }
            }
    }

    Box(Modifier.fillMaxSize()) {
        ArtBackdrop(vm)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- thanh trên ----
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.KeyboardArrowDown, "Thu nhỏ", onClick = onClose)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ĐANG PHÁT TỪ", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    Text(vm.playSource, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    RoundIcon(Icons.Rounded.MoreVert, "Thêm") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (song != null) DropdownMenuItem(text = { Text("Thêm vào playlist") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                            onClick = { menu = false; addTo = song })
                        if (ytItem != null) {
                            DropdownMenuItem(text = { Text("Tải bài này về máy") }, leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                enabled = vm.downloads[ytItem.id] == null, onClick = { menu = false; vm.download(ytItem) })
                            DropdownMenuItem(text = { Text("Xem video") }, leadingIcon = { Icon(Icons.Rounded.SmartDisplay, null) },
                                onClick = { menu = false; onClose(); vm.openVideo(ytItem) })
                        }
                        DropdownMenuItem(text = { Text("Tốc độ phát" + if (vm.speed != 1f) " (${speedLabel(vm.speed)})" else "") },
                            leadingIcon = { Icon(Icons.Rounded.Speed, null) }, onClick = { menu = false; sheet = "speed" })
                        if (!TvMode.on) DropdownMenuItem(text = { Text("Chế độ lái xe") }, leadingIcon = { Icon(Icons.Rounded.DirectionsCar, null) },
                            onClick = { menu = false; onClose(); vm.carMode = true })
                    }
                }
            }
            if (TvMode.on) Row(Modifier.fillMaxSize().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Turntable(item?.localConfiguration?.uri, md?.artworkUri, vm.isPlaying, Modifier.fillMaxHeight(0.9f))
                Spacer(Modifier.width(28.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally, content = details)
            } else {
                Spacer(Modifier.weight(0.35f))
                Turntable(item?.localConfiguration?.uri, md?.artworkUri, vm.isPlaying, Modifier.fillMaxWidth(0.9f))
                Spacer(Modifier.weight(0.35f))
                details()
            }
        }
    }

    when (sheet) {
        "queue" -> QueueSheet(vm) { sheet = null }
        "timer" -> TimerSheet(vm) { sheet = null }
        "eq" -> EqualizerSheet { sheet = null }
        "speed" -> SpeedSheet(vm) { sheet = null }
    }
    addTo?.let { AddToPlaylistDialog(vm, it) { addTo = null } }
}

// ===================== Hàng đợi =====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(vm: PlayerVM, onDismiss: () -> Unit) {
    PmSheet(onDismiss) {
        Text("Hàng đợi (${vm.queue.size})", Modifier.padding(horizontal = 24.dp, vertical = 6.dp), style = MaterialTheme.typography.titleMedium)
        if (vm.ytQueue.isNotEmpty() && vm.current?.mediaId?.startsWith("yt:") == true) {
            Text("Tiếp theo từ YouTube: ${vm.ytQueue.size} bài (${vm.playSource})", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp))
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            itemsIndexed(vm.queue) { i, mi ->
                val isCur = i == vm.currentIndex
                Row(
                    Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(Modifier.weight(1f).clickable { vm.skipTo(i); onDismiss() }.padding(start = 24.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                    SongArt(mi.localConfiguration?.uri, mi.mediaMetadata.artworkUri, Modifier.size(44.dp), 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(mi.mediaMetadata.title?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(mi.mediaMetadata.artist?.toString() ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    }
                    if (isCur) Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
                    else IconButton(onClick = { vm.removeFromQueue(i) }) { Icon(Icons.Rounded.Close, "Bỏ khỏi hàng đợi", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

// ===================== Hẹn giờ =====================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimerSheet(vm: PlayerVM, onDismiss: () -> Unit) {
    val remaining by SleepTimer.remaining.collectAsState()
    val endOfTrack by SleepTimer.endOfTrack.collectAsState()
    val tracksLeft by SleepTimer.tracksLeft.collectAsState()
    var custom by remember { mutableStateOf("") }
    val endOfChapter by SleepTimer.endOfChapter.collectAsState()
    val active = remaining != null || endOfTrack || tracksLeft != null || endOfChapter
    PmSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).verticalScroll(rememberScrollState())) {
            Text(if (TvMode.on) "Hẹn giờ tắt nhạc" else "Hẹn giờ tắt nhạc và truyện", style = MaterialTheme.typography.titleLarge)
            if (active) Text(
                when { remaining != null -> "Còn ${formatTime(remaining!!)}"; tracksLeft != null -> "Dừng sau $tracksLeft bài nữa"; endOfChapter -> "Dừng khi hết chương"; else -> "Dừng sau bài này" },
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            // đang nghe truyện thì lựa chọn của truyện nằm trên cùng
            val chapter = @Composable {
                Text("Theo truyện", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
                FilterChip(selected = endOfChapter, onClick = { SleepTimer.startEndOfChapter(); onDismiss() }, label = { Text("Hết chương này") })
            }
            if (!TvMode.on && Truyen.active) chapter()
            Text("Theo thời gian", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 15, 30, 45, 60, 90, 120).forEach { m ->
                    FilterChip(selected = false, onClick = { SleepTimer.startMinutes(m, vm.sleepFade); onDismiss() },
                        label = { Text(if (m < 60) "$m phút" else if (m % 60 == 0) "${m / 60} giờ" else "${m / 60} giờ ${m % 60}") })
                }
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(custom, { t -> custom = t.filter { it.isDigit() }.take(3) }, singleLine = true,
                    label = { Text("Tự chọn (phút)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Button(onClick = { custom.toIntOrNull()?.takeIf { it in 1..720 }?.let { SleepTimer.startMinutes(it, vm.sleepFade); onDismiss() } },
                    enabled = custom.toIntOrNull()?.let { it in 1..720 } == true) { Text("Bắt đầu") }
            }
            Text("Theo bài", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = endOfTrack, onClick = { SleepTimer.startEndOfTrack(); onDismiss() }, label = { Text("Hết bài này") })
                listOf(2, 3, 5, 10).forEach { n ->
                    FilterChip(selected = false, onClick = { SleepTimer.startAfterTracks(n); onDismiss() }, label = { Text("Sau $n bài") })
                }
            }
            if (!TvMode.on && !Truyen.active) chapter()
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Giảm dần âm lượng", style = MaterialTheme.typography.bodyLarge)
                    Text("Nhỏ dần trong 30 giây cuối rồi mới dừng", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vm.sleepFade, onCheckedChange = { vm.updateSleepFade(it) })
            }
            if (active) OutlinedButton(onClick = { SleepTimer.cancel(); onDismiss() }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Text("Tắt hẹn giờ")
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

// ===================== Equalizer =====================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EqualizerSheet(onDismiss: () -> Unit) {
    val st by AudioFx.state.collectAsState()
    PmSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Equalizer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (st.available) Switch(checked = st.enabled, onCheckedChange = { AudioFx.setEnabled(it) })
            }
            if (!st.available) {
                Text("Máy này không hỗ trợ Equalizer, hoặc trình phát chưa khởi động. Hãy phát một bài rồi mở lại.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
                Spacer(Modifier.height(24.dp))
                return@Column
            }
            Text("Chỉnh âm theo sở thích. Áp dụng cho mọi bài, cả nhạc trên máy và YouTube.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Column(Modifier.alpha(if (st.enabled) 1f else 0.45f)) {
                Text("Kiểu âm có sẵn", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    st.presets.forEachIndexed { i, name ->
                        FilterChip(selected = st.preset == i, enabled = st.enabled, onClick = { AudioFx.usePreset(i) }, label = { Text(name) })
                    }
                    FilterChip(selected = st.preset == -1, enabled = st.enabled, onClick = { AudioFx.reset() }, label = { Text("Tự chỉnh (đặt lại)") })
                }
                Text("Dải tần", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp))
                st.bandFreqs.forEachIndexed { i, hz ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
                        PmSlider(
                            value = st.levels.getOrElse(i) { 0 }.toFloat(),
                            onValueChange = { AudioFx.setBand(i, it.toInt()) },
                            valueRange = st.minLevel.toFloat()..st.maxLevel.toFloat(),
                            enabled = st.enabled, modifier = Modifier.weight(1f)
                        )
                        Text("%+d dB".format(st.levels.getOrElse(i) { 0 } / 100), style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.width(52.dp), textAlign = TextAlign.End)
                    }
                }
                if (st.bassAvailable) {
                    Text("Tăng âm trầm", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                    PmSlider(value = st.bass.toFloat(), onValueChange = { AudioFx.setBass(it.toInt()) }, valueRange = 0f..1000f, enabled = st.enabled)
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

// ===================== Lời bài hát =====================
@Composable
fun LyricsScreen(vm: PlayerVM, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val cs = MaterialTheme.colorScheme
    val key = vm.current?.mediaId
    LaunchedEffect(key) { vm.loadLyrics() }
    var pos by remember { mutableLongStateOf(vm.livePosition()) }
    var manual by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { pos = vm.livePosition(); delay(200) } }
    if (manual) LyricsSearchSheet(vm) { manual = false }
    Box(Modifier.fillMaxSize()) {
        ArtBackdrop(vm)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Rounded.KeyboardArrowDown, "Đóng", onClick = onClose)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(vm.current?.mediaMetadata?.title?.toString() ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(vm.current?.mediaMetadata?.artist?.toString() ?: "", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                RoundIcon(Icons.Rounded.ManageSearch, "Tìm lời thủ công") { manual = true }
                Spacer(Modifier.width(8.dp))
                RoundIcon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng") { vm.togglePlay() }
            }
            val r = vm.lyrics
            when {
                vm.lyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                vm.lyricsError != null -> LyricsMessage(vm.lyricsError!!, "Thử lại") { vm.loadLyrics(force = true) }
                r is LyricsResult.Synced -> Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Lời lệch nhạc?", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.changeLyricOffset(-250) }) { Text("Trễ hơn") }
                        Text(if (vm.lyricOffset == 0) "0s" else "%+.2fs".format(vm.lyricOffset / 1000f), style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.clickable { vm.changeLyricOffset(0) }.padding(6.dp))
                        TextButton(onClick = { vm.changeLyricOffset(250) }) { Text("Sớm hơn") }
                    }
                    SyncedLyrics(r.lines, { pos + vm.lyricOffset }) { vm.seekTo((it - vm.lyricOffset).coerceAtLeast(0)) }
                }
                r is LyricsResult.Plain -> { val sc = rememberScrollState(); Text(r.text, style = MaterialTheme.typography.titleMedium, lineHeight = MaterialTheme.typography.titleMedium.lineHeight * 1.3f,
                    modifier = Modifier.fillMaxSize().tvScroll(sc).verticalScroll(sc).padding(24.dp)) }
                r is LyricsResult.NotFound -> LyricsMessage("Chưa tìm thấy lời cho bài này.", "Tìm thủ công") { manual = true }
                else -> {}
            }
        }
    }
}

@Composable
private fun LyricsMessage(text: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Lyrics, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Text(text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        Text("Lời bài hát lấy từ LRCLIB (cộng đồng đóng góp), không phải bài nào cũng có.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        TextButton(onClick = onAction, modifier = Modifier.padding(top = 8.dp)) { Text(action) }
    }
}

@Composable
private fun SyncedLyrics(lines: List<LrcLine>, pos: () -> Long, onSeek: (Long) -> Unit) {
    val state = rememberLazyListState()
    val live by rememberUpdatedState(pos)
    // chỉ vẽ lại khi sang dòng khác
    val current by remember(lines) { derivedStateOf { val t = live() + 250; lines.indexOfLast { it.timeMs <= t }.coerceAtLeast(0) } }
    LaunchedEffect(current) { state.animateScrollToItem((current - 3).coerceAtLeast(0)) }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 120.dp)) {
        itemsIndexed(lines) { i, l ->
            val active = i == current
            val color by animateColorAsState(
                if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onBackground.copy(alpha = if (i < current) 0.45f else 0.7f), label = "lrc"
            )
            Text(
                l.text.ifBlank { "♪" },
                color = color,
                style = if (active) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.fillMaxWidth().then(if (TvMode.on) Modifier else Modifier.clickable { onSeek(l.timeMs) }).padding(vertical = 9.dp)
            )
        }
    }
}

fun speedLabel(v: Float) = (if (v % 1f == 0f) "%.0f" else if (v * 10 % 1f == 0f) "%.1f" else "%.2f").format(v) + "x"

// ===================== Tốc độ phát =====================
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedSheet(vm: PlayerVM, onDismiss: () -> Unit) {
    PmSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("Tốc độ phát: ${speedLabel(vm.speed)}", style = MaterialTheme.typography.titleLarge)
            Text("Giọng hát giữ nguyên cao độ. Khi hát karaoke app luôn phát đúng tốc độ gốc.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            PmSlider(value = vm.speed, onValueChange = { vm.updateSpeed(Math.round(it * 20) / 20f) }, valueRange = 0.5f..2f,
                modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                    FilterChip(selected = vm.speed == v, onClick = { vm.updateSpeed(v) }, label = { Text(speedLabel(v)) })
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
