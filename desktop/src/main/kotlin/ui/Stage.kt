package com.playmusic.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.playmusic.app.data.repository.Lyrics
import com.playmusic.app.data.repository.LyricsResult
import com.playmusic.app.models.formatTime
import com.playmusic.app.ui.player.KaraokeStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ===================== Đang phát: đĩa, lời, hàng đợi =====================
@Composable
fun NowPlayingScreen(app: App) {
    val t = app.current ?: return
    val cs = MaterialTheme.colorScheme
    var queue by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    if (picking) LyricsPicker(app) { picking = false }
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Cover(t, Modifier.fillMaxSize().blur(90.dp).alpha(0.35f), 0.dp)
        Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 28.dp, top = 24.dp, bottom = 24.dp)) {
            Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(t, Modifier.widthIn(max = 420.dp).fillMaxWidth(0.85f).aspectRatio(if (t.ytId != null) 16f / 9f else 1f), 20.dp)
                Text(t.title, Modifier.padding(top = 22.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, color = cs.onBackground)
                Text(t.artist, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ico(if (app.isFavorite(t)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Yêu thích", tint = if (app.isFavorite(t)) cs.tertiary else cs.onSurfaceVariant) { app.toggleFavorite(t) }
                    Ico(Icons.Rounded.Mic, "Hát karaoke") { app.openKaraoke(t) }
                    if (t.ytId != null) { Ico(Icons.Rounded.SmartDisplay, "Xem video") { app.openVideo(t) }; if (!app.isDownloaded(t)) Ico(Icons.Rounded.Download, "Tải về máy") { app.download(t) } }
                    Speed(app); Sleep(app)
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(0.58f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!queue, { queue = false }, { Text("Lời bài hát") }); FilterChip(queue, { queue = true }, { Text("Hàng đợi (${app.queue.size})") })
                    Spacer(Modifier.weight(1f))
                    if (!queue) {
                        if (app.lyrics is LyricsResult.Synced) { Ico(Icons.Rounded.Remove, "Lời chậm lại 0,5 giây", 18.dp) { app.shiftLyrics(-500) }; Text("%+.1fs".format(app.lyricShift / 1000f), color = cs.onSurfaceVariant); Ico(Icons.Rounded.Add, "Lời nhanh lên 0,5 giây", 18.dp) { app.shiftLyrics(500) } }
                        Ico(Icons.Rounded.Search, "Chọn lời khác", 20.dp) { picking = true }
                    }
                    Ico(Icons.Rounded.Close, "Đóng (Esc)") { app.closeOverlay() }
                }
                Spacer(Modifier.height(10.dp))
                if (queue) {
                    val st = rememberLazyListState((app.index - 2).coerceAtLeast(0))
                    ScrollList(Modifier.weight(1f), st) {
                        itemsIndexed(app.queue) { i, x -> TrackRow(app, x, { app.jump(i) }, { if (i != app.index) Ico(Icons.Rounded.Close, "Bỏ khỏi hàng đợi", 18.dp) { app.removeFromQueue(i) } }) }
                    }
                } else LyricsView(app, Modifier.weight(1f)) { picking = true }
            }
        }
    }
}

@Composable
private fun Speed(app: App) {
    var open by remember { mutableStateOf(false) }
    Box {
        Ico(Icons.Rounded.Speed, "Tốc độ và tông", tint = if (app.speed != 1f || app.semitone != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) { open = true }
        DropdownMenu(open, { open = false }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Tốc độ")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0.75f, 1f, 1.25f, 1.5f).forEach { s -> FilterChip(app.speed == s, { app.setTone(app.semitone, s) }, { Text("${s}x".replace('.', ',')) }) } }
                Tone(app)
            }
        }
    }
}

@Composable
private fun Tone(app: App, color: Color = MaterialTheme.colorScheme.onSurface) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Tông", color = color)
    Ico(Icons.Rounded.Remove, "Hạ tông", 20.dp, color) { app.setTone(app.semitone - 1) }
    Text(if (app.semitone > 0) "+${app.semitone}" else "${app.semitone}", Modifier.width(26.dp), textAlign = TextAlign.Center, color = color, fontWeight = FontWeight.Bold)
    Ico(Icons.Rounded.Add, "Tăng tông", 20.dp, color) { app.setTone(app.semitone + 1) }
}

@Composable
private fun Sleep(app: App) {
    var open by remember { mutableStateOf(false) }
    Box {
        Ico(Icons.Rounded.Bedtime, "Hẹn giờ tắt", tint = if (app.sleepAt != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) { open = true }
        DropdownMenu(open, { open = false }) {
            listOf(15, 30, 45, 60, 90).forEach { m -> DropdownMenuItem({ Text("Sau $m phút") }, { app.sleep(m); open = false }) }
            if (app.sleepAt != null) DropdownMenuItem({ Text("Bỏ hẹn giờ") }, { app.sleep(null); open = false })
        }
    }
}

@Composable
private fun LyricsView(app: App, modifier: Modifier, pick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    when (val r = app.lyrics) {
        is LyricsResult.Synced -> {
            val lines = r.lines
            val cur by remember(lines) { derivedStateOf { lines.indexOfLast { it.timeMs <= app.pos + app.lyricShift + 150 } } }
            val st = rememberLazyListState()
            LaunchedEffect(cur, lines) {
                if (cur < 0) return@LaunchedEffect
                val info = st.layoutInfo; val v = info.visibleItemsInfo.firstOrNull { it.index == cur }
                if (v != null) st.animateScrollBy((v.offset + v.size / 2 - (info.viewportStartOffset + info.viewportEndOffset) / 2).toFloat()) else st.scrollToItem((cur - 4).coerceAtLeast(0))
            }
            ScrollList(modifier, st) {
                itemsIndexed(lines) { i, l ->
                    Text(l.text.ifBlank { "♪" }, Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { app.seek((l.timeMs - app.lyricShift).coerceAtLeast(0)) }.padding(horizontal = 12.dp, vertical = 9.dp),
                        fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold, color = if (i == cur) cs.primary else cs.onBackground.copy(alpha = if (i < cur) 0.35f else 0.6f))
                }
            }
        }
        is LyricsResult.Plain -> Box(modifier) { val s = rememberScrollState(); Text(r.text, Modifier.verticalScroll(s).padding(12.dp), fontSize = 19.sp, lineHeight = 30.sp, color = cs.onBackground) }
        else -> Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (app.lyricsLoading) CircularProgressIndicator() else Empty(Icons.Rounded.Lyrics, "Chưa có lời cho bài này", "Thử tìm bằng tên bài và ca sĩ khác.") { Button(pick) { Text("Tìm lời") } }
        }
    }
}

@Composable
fun LyricsPicker(app: App, onDismiss: () -> Unit) {
    val t = app.current ?: return
    var q by remember { mutableStateOf(Lyrics.guess(t.title, t.artist).let { "${it.second} ${it.first}".trim() }) }
    var list by remember { mutableStateOf<List<Lyrics.Candidate>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun go() { if (!busy && q.isNotBlank()) { busy = true; scope.launch { list = try { Lyrics.searchLrclib(q) } catch (_: Exception) { emptyList() }; busy = false } } }
    LaunchedEffect(Unit) { go() }
    AlertDialog(onDismiss, confirmButton = { TextButton(onDismiss) { Text("Đóng") } }, title = { Text("Chọn lời") }, text = {
        Column(Modifier.width(520.dp).height(420.dp)) {
            Field(q, { q = it }, "Tên bài và ca sĩ", Modifier.fillMaxWidth()) { go() }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (list?.isEmpty() == true) Text("Không tìm thấy lời nào", Modifier.padding(16.dp))
            ScrollList(Modifier.weight(1f)) {
                itemsIndexed(list ?: emptyList()) { _, c ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { app.chooseLyrics(c); onDismiss() }.padding(12.dp)) {
                        Text(c.name, fontWeight = FontWeight.Bold)
                        Text("${c.artist} • ${formatTime(c.durationSec * 1000L)} • ${if (c.synced) "chạy theo nhạc" else "chỉ có chữ"}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    })
}

/** Hiện thanh điều khiển khi rê chuột, tự ẩn sau 3 giây */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AutoHide(keep: Boolean, content: @Composable BoxScope.(Boolean) -> Unit) {
    var moved by remember { mutableIntStateOf(0) }
    var show by remember { mutableStateOf(true) }
    LaunchedEffect(moved, keep) { show = true; if (!keep) { delay(3000); show = false } }
    Box(Modifier.fillMaxSize().background(Color.Black).onPointerEvent(PointerEventType.Move) { moved++ }) { content(show) }
}

private val Shade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))

// ===================== Xem video =====================
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoScreen(app: App) {
    val t = app.current
    LaunchedEffect(t?.ytId) { if (t?.ytId == null && app.testVideo == null) app.closeOverlay() }
    if (t == null || t.ytId == null && app.testVideo == null) return
    AutoHide(!app.playing || app.pickingQuality) { show ->
        VideoView(app, { app.videoUrl(t) }, app.showHeight, Modifier.fillMaxSize().combinedClickable(interactionSource = null, indication = null, onDoubleClick = { app.fullscreen = !app.fullscreen }) { app.toggle() })
        if (show) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = Color.White.copy(alpha = 0.7f))
                }
                Ico(Icons.Rounded.Close, "Đóng video, nhạc vẫn phát (Esc)", tint = Color.White) { app.closeOverlay() }
            }
            Controls(app, Modifier.align(Alignment.BottomCenter)) { QualityPicker(app) }
        }
    }
}

@Composable
private fun Controls(app: App, modifier: Modifier, extra: @Composable RowScope.() -> Unit = {}) = Column(modifier.fillMaxWidth().background(Shade).padding(horizontal = 24.dp, vertical = 14.dp)) {
    SeekBar(app, Modifier.fillMaxWidth(), Color.White)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Ico(Icons.Rounded.SkipPrevious, "Bài trước", 28.dp, Color.White) { app.previous() }
        PlayButton(app.playing) { app.toggle() }
        Ico(Icons.Rounded.SkipNext, "Bài kế", 28.dp, Color.White) { app.next() }
        VolumeBar(app, tint = Color.White)
        Spacer(Modifier.weight(1f))
        extra()
        Ico(if (app.fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "Toàn màn hình (F11)", 26.dp, Color.White) { app.fullscreen = !app.fullscreen }
    }
}

/** Nút chọn độ nét ngay trên màn hình video */
@Composable
private fun QualityPicker(app: App) = Box {
    DisposableEffect(Unit) { onDispose { app.pickingQuality = false } }
    TextButton({ app.pickingQuality = true }) {
        Icon(Icons.Rounded.Tune, "Độ nét video", tint = Color.White); Spacer(Modifier.width(6.dp)); Text("${app.showHeight}p", color = Color.White)
    }
    DropdownMenu(app.pickingQuality, { app.pickingQuality = false }) {
        app.videoHeights.reversed().forEach { h ->
            DropdownMenuItem({ Text("${h}p" + if (h == app.lowered) " (tự hạ vì tải chậm)" else "") }, { app.pickingQuality = false; app.updateVideoHeight(h) },
                trailingIcon = { if (h == app.showHeight) Icon(Icons.Rounded.Check, null) })
        }
    }
}

/** Khung hình video chạy theo đồng hồ của âm thanh */
@Composable
fun VideoView(app: App, src: () -> String, height: Int, modifier: Modifier) {
    val w = height * 16 / 9 / 2 * 2
    var frame by remember { mutableStateOf<org.jetbrains.skia.Image?>(null) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    DisposableEffect(app.generation, app.current?.id, height) {
        val info = org.jetbrains.skia.ImageInfo(w, height, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.OPAQUE)
        var alive = true
        // tiếng đợi hình: chưa có khung đầu thì chưa chạy giờ
        app.player.hold(); loading = true
        val v = VideoFrames(src(), app.player.positionMs, w, height, { app.player.positionMs }, { scope.launch { if (alive) { loading = false; app.player.release(); app.videoFailed() } } }) { b ->
            val img = org.jetbrains.skia.Image.makeRaster(info, b, w * 4)
            scope.launch { if (alive) { val old = frame; frame = img; old?.close(); loading = false; app.player.release() } else img.close() }
        }
        app.videoFrames = v
        val t = app.current
        val watch = scope.launch {
            var waited = 0; var linked = 0
            while (true) {
                delay(250)
                // đứt giữa chừng: mở lại từ chỗ đang nghe
                if (v.ended) { if (app.testVideo == null && app.duration - app.pos > 5000) { delay(1000); app.reopenVideo() }; break }
                if (v.shown > 0) { if (app.playing && v.lag > 2500) { app.videoSlow(); break } else continue }
                waited += 250; if (t != null && app.videoLinked(t)) linked += 250
                if (linked > 8000 && height > 360) { app.videoSlow(); break }
                // đợi quá lâu: cho tiếng chạy trước, hình vẫn tiếp tục tải
                if (waited == 25_000) { app.player.release(); app.say("Hình tải lâu quá, bạn nghe tiếng trước nhé") }
            }
        }
        onDispose { alive = false; watch.cancel(); v.kill(); app.player.release() }
    }
    LaunchedEffect(app.current?.id) { frame = null }
    Box(modifier, contentAlignment = Alignment.Center) {
        val f = frame
        if (f != null) Canvas(Modifier.fillMaxSize()) {
            // đang đổi độ nét thì vẫn giữ khung cũ, cỡ của nó khác cỡ mới
            val s = minOf(size.width / f.width, size.height / f.height); val dw = f.width * s; val dh = f.height * s
            drawIntoCanvas {
                it.nativeCanvas.drawImageRect(f, org.jetbrains.skia.Rect.makeWH(f.width.toFloat(), f.height.toFloat()), org.jetbrains.skia.Rect.makeXYWH((size.width - dw) / 2, (size.height - dh) / 2, dw, dh), org.jetbrains.skia.SamplingMode.LINEAR, null, true)
            }
        }
        if (loading) CircularProgressIndicator(color = Color.White)
    }
}

// ===================== Sân khấu karaoke =====================
@Composable
fun KaraokeScreen(app: App) {
    val t = app.current ?: return
    var picking by remember { mutableStateOf(false) }
    if (picking) LyricsPicker(app) { picking = false }
    app.take?.let { TakeDialog(app, it) }
    AutoHide(!app.playing || app.take != null) { show ->
        Cover(t, Modifier.fillMaxSize().blur(60.dp).alpha(0.4f), 0.dp)
        Box(Modifier.fillMaxSize().padding(horizontal = 48.dp)) {
            when (val r = app.lyrics) {
                is LyricsResult.Synced -> KaraokeStage(r.lines, app.pos + app.lyricShift, Modifier.align(Alignment.Center).padding(bottom = 40.dp), maxFont = if (app.fullscreen) 62.sp else 48.sp, gap = 40.dp)
                is LyricsResult.Plain -> { val s = rememberScrollState(); Text(r.text, Modifier.align(Alignment.Center).fillMaxHeight().verticalScroll(s).padding(vertical = 110.dp), color = Color.White, fontSize = 26.sp, lineHeight = 40.sp, textAlign = TextAlign.Center) }
                else -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (app.lyricsLoading) CircularProgressIndicator(color = Color.White) else { Text("Chưa tìm thấy lời của bài này", color = Color.White, style = MaterialTheme.typography.titleLarge); Button({ picking = true }, Modifier.padding(top = 12.dp)) { Text("Tìm lời") } }
                }
            }
        }
        if (app.recording) Row(Modifier.align(Alignment.TopCenter).padding(top = 18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).clickable { app.stopRecording(true) }.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFFF4458)))
            Text("Đang thu ${formatTime(app.recMs)}  •  bấm để dừng", color = Color.White)
            Box(Modifier.width(90.dp).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) { Box(Modifier.fillMaxWidth(app.recLevel.coerceIn(0f, 1f)).fillMaxHeight().background(Color(0xFF4CD07D))) }
        }
        if (show && !app.recording) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val w = app.working
                    Text(if (w != null && w.track.id == t.id) "${w.stage} ${(w.progress * 100).toInt()}%. Trong lúc chờ, bạn vẫn hát được." else t.artist, color = Color.White.copy(alpha = 0.75f))
                }
                Ico(Icons.Rounded.Close, "Đóng (Esc)", tint = Color.White) { app.closeOverlay() }
            }
            Controls(app, Modifier.align(Alignment.BottomCenter)) {
                var open by remember { mutableStateOf(false) }
                Tone(app, Color.White)
                Box {
                    TextButton({ open = true }) { Icon(Icons.Rounded.GraphicEq, null, tint = Color.White); Spacer(Modifier.width(6.dp)); Text(app.karaMode.label, color = Color.White) }
                    DropdownMenu(open, { open = false }) {
                        KaraMode.entries.forEach { m -> DropdownMenuItem({ Text(if (m == KaraMode.BEAT && !app.hasBeat(t)) "Tạo beat AI" else m.label) }, { app.updateKaraMode(m); open = false }, trailingIcon = { if (m == app.karaMode) Icon(Icons.Rounded.Check, null) }) }
                    }
                }
                Ico(Icons.Rounded.Remove, "Lời chậm lại 0,5 giây", 18.dp, Color.White) { app.shiftLyrics(-500) }
                Text("Lời %+.1fs".format(app.lyricShift / 1000f), color = Color.White)
                Ico(Icons.Rounded.Add, "Lời nhanh lên 0,5 giây", 18.dp, Color.White) { app.shiftLyrics(500) }
                Ico(Icons.Rounded.Search, "Chọn lời khác", 20.dp, Color.White) { picking = true }
                Button({ app.startRecording() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE5384F), contentColor = Color.White)) { Icon(Icons.Rounded.Mic, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Thu âm") }
            }
        }
    }
}

/** Nghe thử, chỉnh âm lượng giọng/nhạc, độ vang, độ lệch rồi lưu */
@Composable
private fun TakeDialog(app: App, take: Take) {
    val mixer = remember(take) { Mixer(take) }
    val scope = rememberCoroutineScope()
    val player = remember(take) { Player({}, { app.scope.launch { app.say(it) } }) }
    var s by remember(take) { mutableStateOf(Mixer.Settings()) }
    var busy by remember { mutableStateOf<String?>(null) }
    fun drop() { player.stop(); app.take = null }
    DisposableEffect(take) { onDispose { player.stop() } }
    fun preview() {
        if (busy != null) return
        busy = "Đang ghép thử"
        scope.launch {
            try {
                val f = withContext(Dispatchers.IO) { player.stop(); File(app.ctx.cacheDir, "preview.m4a").also { Ffmpeg.encode(mixer.render(s, 40), it, "", "") } }
                player.volume = app.volume; player.load(f.path)
            } catch (e: Exception) { app.say("Không ghép được: ${e.message}") }
            busy = null
        }
    }
    AlertDialog({}, title = { Text("Bản thu ${formatTime(take.durationMs)}") }, text = {
        Column(Modifier.width(440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(take.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            @Composable fun row(label: String, v: Float, r: ClosedFloatingPointRange<Float>, text: String, f: (Float) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(110.dp)); Bar(v, f, Modifier.weight(1f), r); Text(text, Modifier.width(72.dp), textAlign = TextAlign.End)
            }
            row("Giọng hát", s.voice, 0f..2f, "${(s.voice * 100).toInt()}%") { s = s.copy(voice = it) }
            row("Nhạc nền", s.beat, 0f..1.5f, "${(s.beat * 100).toInt()}%") { s = s.copy(beat = it) }
            row("Độ vang", s.echo, 0f..0.8f, "${(s.echo * 100).toInt()}%") { s = s.copy(echo = it) }
            row("Dời giọng", s.shiftMs.toFloat(), -400f..400f, "${s.shiftMs} ms") { s = s.copy(shiftMs = (it / 10).toInt() * 10) }
            Text("Giọng bị trễ so với nhạc thì kéo Dời giọng sang trái.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton({ preview() }, enabled = busy == null) { Icon(Icons.Rounded.PlayArrow, null); Text("Nghe thử 40 giây") }
            busy?.let { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
    }, confirmButton = {
        Button({
            busy = "Đang lưu"; player.stop()
            scope.launch {
                try { val f = app.newTakeFile(take.track); withContext(Dispatchers.IO) { mixer.save(s, f) }; app.refreshTakes(); app.rescan(); app.say("Đã lưu: ${f.name}"); drop() }
                catch (e: Exception) { app.say("Không lưu được: ${e.message}") }
                busy = null
            }
        }, enabled = busy == null) { Text("Lưu") }
    }, dismissButton = { TextButton({ drop() }, enabled = busy == null) { Text("Bỏ bản thu") } })
}
