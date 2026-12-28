package com.playmusic.app.ui.player

import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Màn hình Karaoke: chọn chế độ âm thanh, tạo beat AI, lời chạy theo nhạc chữ lớn. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KaraokeScreen(vm: PlayerVM, onClose: () -> Unit) {
    val view = LocalView.current
    val act = remember(view) { view.context.findActivity() }
    val land = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    fun portrait() {
        setLandscape(act, false)
        act?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            setLandscape(act, false) // trả lại chế độ xoay bình thường, không khóa dọc cả app
        }
    }
    val cs = MaterialTheme.colorScheme
    val item = vm.current
    val song = vm.currentLocalSong()
    val isYt = item?.mediaId?.startsWith("yt:") == true
    val hasBeat = vm.hasBeat(item?.mediaId)
    val ytItem = vm.currentYtItem()
    var manual by remember { mutableStateOf(false) }
    if (manual) LyricsSearchSheet(vm) { manual = false }
    LaunchedEffect(item?.mediaId) { vm.loadLyrics() }
    var pos by remember { mutableLongStateOf(vm.livePosition()) }
    LaunchedEffect(Unit) { while (true) { pos = vm.livePosition(); delay(40) } }
    val lpos = { pos + vm.lyricOffset } // vị trí dùng cho lời; đọc muộn để không vẽ lại cả màn hình 25 lần mỗi giây
    var askRecord by remember { mutableStateOf(false) }
    if (askRecord) RecordDialog(vm) { askRecord = false }
    vm.take?.let { TakeSheet(vm, it) }
    if (TvMode.on) {
        KaraokeTv(vm, { pos }, lpos, hasBeat, song != null || ytItem != null, onClose, { manual = true }, { askRecord = true })
        return
    }
    BackHandler { if (land) portrait() else onClose() }

    // ---- màn hình ngang: chỉ còn khung chữ chạy như video karaoke ----
    if (land) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val r = vm.lyrics
            LiveKaraokeVideo(vm, (r as? LyricsResult.Synced)?.lines, lpos, Modifier.fillMaxSize(), corner = 0.dp, maxFont = 46.sp)
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { portrait() }) { Icon(Icons.Rounded.ScreenRotation, "Màn hình dọc", tint = Color.White.copy(alpha = 0.8f)) }
                Text(item?.mediaMetadata?.title?.toString() ?: "", color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (vm.recording) TextButton(onClick = { vm.stopRecording() }) { Text("■ Dừng thu ${formatTime(vm.recordMs)}", color = Color(0xFFFF6B7A)) }
                else IconButton(onClick = { vm.togglePlay() }) {
                    Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng", tint = Color.White.copy(alpha = 0.8f))
                }
            }
        }
        return
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0C0A14))) {
        ArtBackdrop(vm)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
            // ---- đầu trang ----
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Đóng", Modifier.size(32.dp), tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text("KARAOKE", color = PmPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(item?.mediaMetadata?.title?.toString() ?: "Chưa phát bài nào", color = Color.White,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item?.mediaMetadata?.artist?.toString() ?: "", color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                IconButton(onClick = { manual = true }) { Icon(Icons.Rounded.ManageSearch, "Tìm lời thủ công", tint = Color.White) }
                IconButton(onClick = { setLandscape(act, true) }) { Icon(Icons.Rounded.ScreenRotation, "Xem ngang", tint = Color.White) }
            }
            // ---- chọn chế độ âm thanh ----
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                val opts = listOf("Bài gốc", "Giảm giọng", "Beat AI")
                opts.forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = vm.karaokeMode == i,
                        onClick = { vm.setKaraoke(i) },
                        enabled = !vm.recording && (i != 2 || hasBeat),
                        shape = SegmentedButtonDefaults.itemShape(i, opts.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = PmPrimary, activeContentColor = PmOnAccent,
                            inactiveContainerColor = Color.White.copy(alpha = 0.06f), inactiveContentColor = Color.White,
                            disabledInactiveContainerColor = Color.White.copy(alpha = 0.03f),
                            disabledInactiveContentColor = Color.White.copy(alpha = 0.35f)
                        )
                    ) { Text(label, maxLines = 1) }
                }
            }
            if (vm.karaokeMode == 2) Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Lọc thêm giọng còn sót", color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = vm.beatExtra, enabled = !vm.recording, onCheckedChange = { vm.setBeatExtraPref(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = PmPrimary))
            }
            // ---- tạo beat AI ----
            val stage = vm.karaokeStage
            when {
                vm.beatSaving -> Text("✓ Đã tách xong, cứ hát. Đang lưu beat ngầm… ${(vm.karaokeProgress * 100).toInt()}%",
                    color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                stage != null && vm.karaokeTargetId == item?.mediaId -> Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f)).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$stage… ${(vm.karaokeProgress * 100).toInt()}%", color = Color.White, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.cancelBeat() }) { Text("Hủy", color = PmPrimary) }
                    }
                    LinearProgressIndicator(progress = { vm.karaokeProgress }, modifier = Modifier.fillMaxWidth(),
                        color = PmPrimary, trackColor = Color.White.copy(alpha = 0.15f), drawStopIndicator = {})
                    Text("Bạn có thể tắt màn hình hoặc dùng app khác. Máy có thể ấm lên.", color = Color.White.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
                (song != null || ytItem != null) && !hasBeat && stage == null -> Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f))
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = PmPrimary)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("Tách giọng bằng AI", color = Color.White, style = MaterialTheme.typography.titleSmall)
                        Text(if (song == null) "Tải tạm âm thanh từ YouTube rồi tách (1–3 phút), beat được lưu lại"
                            else if (KaraokeEngine.modelReady(LocalView.current.context)) "Mất khoảng 1–3 phút, beat được lưu để lần sau hát ngay"
                            else "Lần đầu cần tải mô hình ~${KaraokeEngine.MODEL_DOWNLOAD_MB} MB, sau đó tách khoảng 1–3 phút",
                            color = Color.White.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { vm.createBeat() }, colors = ButtonDefaults.buttonColors(containerColor = PmPrimary)) { Text("Tạo beat") }
                }
                stage != null -> Text("Đang tạo beat cho bài khác (${vm.karaokeTitle ?: ""}), xem ở tab Karaoke.",
                    color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
            }
            // ---- lời bài hát ----
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                val r = vm.lyrics
                when {
                    vm.lyricsLoading -> CircularProgressIndicator(color = PmPrimary)
                    r is LyricsResult.Synced -> LiveKaraokeVideo(vm, r.lines, lpos, Modifier.fillMaxSize())
                    r is LyricsResult.Plain -> Text("Bài này chỉ có lời không đồng bộ, lời sẽ không chạy theo nhạc.\n\n" + r.text.take(600),
                        color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.MicExternalOn, null, tint = PmPrimary, modifier = Modifier.size(56.dp))
                        Text(vm.lyricsError ?: "Chưa tìm thấy lời cho bài này", color = Color.White, modifier = Modifier.padding(top = 10.dp))
                        Row {
                            TextButton(onClick = { manual = true }) { Text("Tìm thủ công", color = PmPrimary) }
                            if (vm.currentYtId() != null) TextButton(onClick = { vm.useYoutubeCaptions() }) { Text("Phụ đề YouTube", color = PmPrimary) }
                        }
                    }
                }
            }
            // ---- tông, lời sớm/trễ, thu âm ----
            if (vm.recording) RecordingBar(vm)
            else Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Stepper("Tông", if (vm.semitone == 0) "Gốc" else "%+d".format(vm.semitone), "Hạ tông", "Tăng tông", Modifier.weight(1f),
                    { vm.changeSemitone(0) }, { vm.changeSemitone(-1) }, { vm.changeSemitone(1) })
                Stepper("Lời", if (vm.lyricOffset == 0) "Chuẩn" else "%+.2fs".format(vm.lyricOffset / 1000f), "Lời trễ hơn", "Lời sớm hơn", Modifier.weight(1f),
                    { vm.changeLyricOffset(0) }, { vm.changeLyricOffset(-250) }, { vm.changeLyricOffset(250) })
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFFE53950).copy(alpha = if (vm.karaokeMode == 2) 1f else 0.35f))
                    .clickable { if (vm.karaokeMode == 2) askRecord = true else vm.status = "Thu âm cần Beat AI: hãy tạo beat rồi chọn Beat AI" },
                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.FiberManualRecord, "Thu âm", tint = Color.White) }
            }
            // ---- điều khiển ----
            KaraokeSeekBar(vm) { pos }
            if (!vm.recording) Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.seekTo((pos - 10_000).coerceAtLeast(0)) }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Replay10, "Lùi 10 giây", Modifier.size(32.dp), tint = Color.White)
                }
                IconButton(onClick = { vm.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Bài trước", Modifier.size(38.dp), tint = Color.White)
                }
                Box(Modifier.size(76.dp).clip(CircleShape).background(AccentBrush).clickable { vm.togglePlay() }, contentAlignment = Alignment.Center) {
                    Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng", Modifier.size(44.dp), tint = PmOnAccent)
                }
                IconButton(onClick = { vm.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Bài kế", Modifier.size(38.dp), tint = Color.White)
                }
                IconButton(onClick = { vm.seekTo(pos + 10_000) }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.Forward10, "Tới 10 giây", Modifier.size(32.dp), tint = Color.White)
                }
            }
        }
    }
}

/**
 * Màn hình hát trên TV: lời chiếm toàn màn hình, bảng điều khiển nằm phía trên và tự ẩn khi đang hát.
 * Bảng đang ẩn: OK hoặc lên/xuống để hiện, trái/phải để tua 10 giây.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KaraokeTv(vm: PlayerVM, pos: () -> Long, lpos: () -> Long, hasBeat: Boolean, canBeat: Boolean,
                      onClose: () -> Unit, onSearch: () -> Unit, onRecord: () -> Unit) {
    val item = vm.current
    var open by remember { mutableStateOf(true) }
    var touched by remember { mutableIntStateOf(0) }
    val panel = open || vm.recording || !vm.isPlaying
    val play = remember { FocusRequester() }
    val stage = remember { FocusRequester() }
    LaunchedEffect(panel, vm.recording) { delay(100); try { (if (panel) play else stage).requestFocus() } catch (_: Exception) {} }
    LaunchedEffect(open, touched, vm.isPlaying) { if (open && vm.isPlaying) { delay(8000); open = false } }
    BackHandler { if (vm.recording) vm.stopRecording() else if (panel && vm.isPlaying) open = false else onClose() }
    val white = Color.White
    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
        val down = e.type == KeyEventType.KeyDown
        if (down) touched++
        if (panel) return@onPreviewKeyEvent false
        when {
            // mở bảng lúc nhả phím, để cú bấm này không rơi vào nút Phát/Tạm dừng
            TvMode.isOk(e.key) || e.key == Key.DirectionUp || e.key == Key.DirectionDown -> { if (!down) open = true; true }
            e.key == Key.DirectionLeft -> { if (down) vm.seekTo((pos() - 10_000).coerceAtLeast(0)); true }
            e.key == Key.DirectionRight -> { if (down) vm.seekTo(pos() + 10_000); true }
            else -> false
        }
    }) {
        val r = vm.lyrics
        LiveKaraokeVideo(vm, (r as? LyricsResult.Synced)?.lines, lpos, Modifier.fillMaxSize(), corner = 0.dp, maxFont = 54.sp)
        Box(Modifier.fillMaxSize().focusRequester(stage).focusable(enabled = !panel))
        if (panel) Column(
            Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.9f), Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                .padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item?.mediaMetadata?.title?.toString() ?: "Chưa phát bài nào", color = white,
                        style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item?.mediaMetadata?.artist?.toString() ?: "", color = white.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
                Text("${formatTime(pos())} / ${formatTime(vm.durationMs)}", color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            }
            if (vm.recording) { Box(Modifier.focusRequester(play).focusGroup()) { RecordingBar(vm) }; return@Column }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TvKey(Icons.Rounded.SkipPrevious, "Bài trước") { vm.previous() }
                TvKey(Icons.Rounded.Replay10, "Lùi 10 giây") { vm.seekTo((pos() - 10_000).coerceAtLeast(0)) }
                Box(Modifier.size(56.dp).clip(CircleShape).background(AccentBrush).focusRequester(play).clickable { vm.togglePlay() },
                    contentAlignment = Alignment.Center) {
                    Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng", Modifier.size(34.dp), tint = PmOnAccent)
                }
                TvKey(Icons.Rounded.Forward10, "Tới 10 giây") { vm.seekTo(pos() + 10_000) }
                TvKey(Icons.Rounded.SkipNext, "Bài kế") { vm.next() }
                Spacer(Modifier.weight(1f))
                listOf("Bài gốc", "Giảm giọng", "Beat AI").forEachIndexed { i, label ->
                    if (i != 2 || hasBeat) TvPill(label, vm.karaokeMode == i) { vm.setKaraoke(i) }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper("Tông", if (vm.semitone == 0) "Gốc" else "%+d".format(vm.semitone), "Hạ tông", "Tăng tông", Modifier.width(180.dp),
                    { vm.changeSemitone(0) }, { vm.changeSemitone(-1) }, { vm.changeSemitone(1) })
                Stepper("Lời", if (vm.lyricOffset == 0) "Chuẩn" else "%+.2fs".format(vm.lyricOffset / 1000f), "Lời trễ hơn", "Lời sớm hơn", Modifier.width(180.dp),
                    { vm.changeLyricOffset(0) }, { vm.changeLyricOffset(-250) }, { vm.changeLyricOffset(250) })
                Spacer(Modifier.weight(1f))
                if (vm.karaokeMode == 2) TvPill("Lọc thêm giọng", vm.beatExtra) { vm.setBeatExtraPref(!vm.beatExtra) }
                val busy = vm.karaokeStage
                when {
                    vm.beatSaving -> Text("Đang lưu beat ${(vm.karaokeProgress * 100).toInt()}%", color = white, style = MaterialTheme.typography.bodyMedium)
                    busy != null -> TvPill("$busy ${(vm.karaokeProgress * 100).toInt()}% • Hủy", false) { vm.cancelBeat() }
                    canBeat && !hasBeat -> TvPill("Tạo beat AI", false) { vm.createBeat() }
                }
                TvPill("Tìm lời", false, onSearch)
                TvPill("Thu âm", false) { if (vm.karaokeMode == 2) onRecord() else vm.status = "Thu âm cần Beat AI: hãy tạo beat rồi chọn Beat AI" }
            }
        }
    }
}

@Composable
private fun TvKey(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(28.dp), tint = Color.White)
    }

@Composable
private fun TvPill(label: String, on: Boolean, onClick: () -> Unit) =
    Text(label, color = if (on) PmOnAccent else Color.White, maxLines = 1, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) PmPrimary else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp))

/** Thanh thời gian của màn hình hát, vẽ lại riêng */
@Composable
private fun KaraokeSeekBar(vm: PlayerVM, pos: () -> Long) {
    val dur = vm.durationMs.coerceAtLeast(1L)
    var drag by remember { mutableStateOf<Float?>(null) }
    PmSlider(
        value = drag ?: (pos().toFloat() / dur).coerceIn(0f, 1f),
        onValueChange = { drag = it },
        onValueChangeFinished = { drag?.let { vm.seekTo((it * dur).toLong()) }; drag = null },
        tvStep = 10_000f / dur,
        enabled = !vm.recording,
        colors = SliderDefaults.colors(thumbColor = PmPrimary, activeTrackColor = PmPrimary, inactiveTrackColor = Color.White.copy(alpha = 0.2f))
    )
    Row(Modifier.fillMaxWidth()) {
        Text(formatTime(drag?.let { (it * dur).toLong() } ?: pos()), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.weight(1f))
        Text(formatTime(vm.durationMs), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
    }
}

/** Khung chữ chạy, tự đọc vị trí phát để chỉ khung này vẽ lại theo nhạc */
@Composable
private fun LiveKaraokeVideo(vm: PlayerVM, lines: List<LrcLine>?, pos: () -> Long, modifier: Modifier,
                             corner: androidx.compose.ui.unit.Dp = 18.dp, maxFont: androidx.compose.ui.unit.TextUnit = 32.sp) =
    KaraokeVideo(vm, lines, pos(), modifier, corner, maxFont)

/** Lời kiểu karaoke: dòng trước mờ, dòng đang hát lớn và tô màu dần, hai dòng sau chờ sẵn. */
@Composable
private fun KaraokeLines(lines: List<LrcLine>, pos: Long) {
    val idx = lines.indexOfLast { it.timeMs <= pos + 150 }
    val cur = lines.getOrNull(idx)
    val next = lines.getOrNull(idx + 1)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // dòng trước
        Text(lines.getOrNull(idx - 1)?.text ?: "", color = Color.White.copy(alpha = 0.35f), fontSize = 18.sp,
            textAlign = TextAlign.Center, maxLines = 2)
        Spacer(Modifier.height(18.dp))
        if (idx < 0) {
            // chưa tới lời đầu: đếm ngược
            val wait = ((lines.firstOrNull()?.timeMs ?: 0L) - pos).coerceAtLeast(0) / 1000
            Text(if (wait > 0) "Chuẩn bị… $wait" else "♪", color = PmPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        } else {
            val end = next?.timeMs ?: (cur!!.timeMs + 5000)
            val span = (end - cur!!.timeMs).coerceAtLeast(500)
            // tô màu dần trong khoảng 90% thời gian của dòng
            val p = ((pos - cur.timeMs).toFloat() / (span * 0.9f)).coerceIn(0f, 1f)
            val gap = next != null && next.timeMs - pos > 6000 && cur.text.isBlank()
            Text(
                if (cur.text.isBlank()) (if (gap) "♪  nhạc dạo  ♪" else "♪") else cur.text,
                style = TextStyle(
                    brush = Brush.horizontalGradient(
                        0f to PmPrimary, p to PmPrimary, (p + 0.001f).coerceAtMost(1f) to Color.White, 1f to Color.White
                    ),
                    fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(next?.text ?: "", color = Color.White.copy(alpha = 0.75f), fontSize = 22.sp, textAlign = TextAlign.Center, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        Text(lines.getOrNull(idx + 2)?.text ?: "", color = Color.White.copy(alpha = 0.45f), fontSize = 18.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Khung "video karaoke": ảnh bài hát làm nền, hai dòng chữ so le chạy màu ở phía dưới. */
@Composable
private fun KaraokeVideo(vm: PlayerVM, lines: List<LrcLine>?, pos: Long, modifier: Modifier,
                         corner: androidx.compose.ui.unit.Dp = 18.dp, maxFont: androidx.compose.ui.unit.TextUnit = 32.sp) {
    val item = vm.current
    Box(modifier.clip(RoundedCornerShape(corner)).background(Color(0xFF15121F))) {
        if (item != null) SongArt(item.localConfiguration?.uri, item.mediaMetadata.artworkUri, Modifier.fillMaxSize(), 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.15f), 0.5f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0.65f))))
        if (lines.isNullOrEmpty()) {
            Text(if (vm.lyricsLoading) "Đang tìm lời…" else "Chưa có lời chạy cho bài này", color = Color.White,
                modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        val first = lines.firstOrNull { it.text.isNotBlank() }?.timeMs ?: 0L
        val wait = (first - pos) / 1000
        if (wait in 1..9) Text("Chuẩn bị… $wait", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp))
        KaraokeStage(lines, pos, Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 22.dp), maxFont = maxFont)
    }
}
