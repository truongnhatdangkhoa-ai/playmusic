package com.playmusic.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.playmusic.app.models.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/** Ảnh bìa: từ YouTube hoặc nằm trong file nhạc; giữ trong bộ nhớ và trên đĩa */
object Art {
    lateinit var dir: File
    private val mem = object : LinkedHashMap<String, ImageBitmap?>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ImageBitmap?>) = size > 200
    }
    private val gate = Semaphore(4)
    private fun key(t: Track) = t.ytId ?: t.id.removePrefix("local:")
    fun peek(t: Track): ImageBitmap? = synchronized(mem) { mem[key(t)] }

    suspend fun load(t: Track): ImageBitmap? {
        val k = key(t)
        synchronized(mem) { if (k in mem) return mem[k] }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                val f = File(dir, "$k.jpg")
                if (!f.exists()) try {
                    dir.mkdirs()
                    val b = if (t.ytId != null) URL("https://i.ytimg.com/vi/${t.ytId}/mqdefault.jpg").openConnection().run { connectTimeout = 8000; readTimeout = 8000; getInputStream().use { it.readBytes() } }
                    else Ffmpeg.cover(t.path!!)
                    f.writeBytes(b) // file rỗng: đã tìm, bài không có ảnh
                } catch (_: Exception) { if (t.ytId != null) return@withPermit null }
                val img = try { f.readBytes().takeIf { it.isNotEmpty() }?.let { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() } } catch (_: Exception) { null }
                synchronized(mem) { mem[k] = img }
                img
            }
        }
    }
}

@Composable
fun Cover(t: Track?, modifier: Modifier, corner: Dp = 10.dp) {
    var img by remember(t?.id) { mutableStateOf(t?.let { Art.peek(it) }) }
    LaunchedEffect(t?.id) { if (img == null && t != null) img = Art.load(t) }
    val cs = MaterialTheme.colorScheme
    Box(modifier.clip(RoundedCornerShape(corner)).background(cs.surfaceVariant), contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, Modifier.fillMaxSize(0.42f), tint = cs.onSurfaceVariant.copy(alpha = 0.6f))
    }
}

/** Nút biểu tượng có chú thích khi rê chuột */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Ico(icon: ImageVector, tip: String, size: Dp = 22.dp, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, enabled: Boolean = true, onClick: () -> Unit) {
    TooltipArea(tooltip = {
        Surface(color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shape = RoundedCornerShape(6.dp)) {
            Text(tip, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
    }, delayMillis = 500) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(size + 18.dp).pointerHoverIcon(PointerIcon.Hand)) {
            Icon(icon, tip, Modifier.size(size), tint = if (enabled) tint else tint.copy(alpha = 0.35f))
        }
    }
}

@Composable
fun PlayButton(playing: Boolean, size: Dp = 46.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(com.playmusic.app.ui.theme.AccentBrush).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand), contentAlignment = Alignment.Center) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Tạm dừng" else "Phát", Modifier.size(size * 0.62f), tint = com.playmusic.app.ui.theme.PmOnAccent)
    }
}

/** Thanh kéo mảnh: bấm vào đâu nhảy tới đó */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bar(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f, onDone: () -> Unit = {}) {
    val src = remember { MutableInteractionSource() }
    val cs = MaterialTheme.colorScheme
    Slider(value, onChange, modifier.height(24.dp), valueRange = range, onValueChangeFinished = onDone, interactionSource = src,
        thumb = { Box(Modifier.size(14.dp).clip(CircleShape).background(cs.primary)) },
        track = { s ->
            val f = ((s.value - s.valueRange.start) / (s.valueRange.endInclusive - s.valueRange.start)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.16f))) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(cs.primary))
            }
        })
}

/** Thanh thời gian của bài đang phát; chỉ tua khi thả chuột */
@Composable
fun SeekBar(app: App, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val d = app.duration
    val at = drag?.let { (it * d).toLong() } ?: app.pos
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(formatTime(at), Modifier.widthIn(min = 40.dp), style = MaterialTheme.typography.labelMedium, color = color)
        Bar(if (d > 0) (at.toFloat() / d).coerceIn(0f, 1f) else 0f, { drag = it }, Modifier.weight(1f).padding(horizontal = 8.dp), onDone = { drag?.let { app.seek((it * d).toLong()) }; drag = null })
        Text(formatTime(d), Modifier.widthIn(min = 40.dp), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
fun VolumeBar(app: App, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    var before by remember { mutableFloatStateOf(0.8f) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Ico(if (app.volume == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, if (app.volume == 0f) "Bật tiếng" else "Tắt tiếng", 20.dp, tint) {
            if (app.volume > 0f) { before = app.volume; app.updateVolume(0f) } else app.updateVolume(before)
        }
        Bar(app.volume, { app.updateVolume(it) }, Modifier.width(110.dp))
    }
}

/** đang gõ chữ: phím cách và mũi tên thuộc về ô nhập, không điều khiển nhạc */
var typing by mutableStateOf(false)

/** Ô nhập một dòng */
@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = Icons.Rounded.Search, focus: FocusRequester? = null, onEnter: () -> Unit = {}) {
    DisposableEffect(Unit) { onDispose { typing = false } }
    OutlinedTextField(value, onChange, singleLine = true, placeholder = { Text(hint) },
        leadingIcon = icon?.let { { Icon(it, null) } },
        trailingIcon = if (value.isEmpty()) null else { { IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Xóa chữ") } } },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedBorderColor = Color.Transparent),
        modifier = modifier.then(if (focus != null) Modifier.focusRequester(focus) else Modifier).onFocusChanged { typing = it.isFocused }.onPreviewKeyEvent {
            if (it.key == Key.Enter || it.key == Key.NumPadEnter) { if (it.type == KeyEventType.KeyDown) onEnter(); true } else false
        })
}

@Composable
fun AskName(title: String, initial: String = "", ok: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var t by remember { mutableStateOf(initial) }
    val f = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { f.requestFocus() } catch (_: Exception) {} }
    fun go() { if (t.isNotBlank()) { onOk(t); onDismiss() } }
    AlertDialog(onDismiss, confirmButton = { Button({ go() }, enabled = t.isNotBlank()) { Text(ok) } }, dismissButton = { TextButton(onDismiss) { Text("Hủy") } },
        title = { Text(title) }, text = { Field(t, { t = it }, "Tên", Modifier.fillMaxWidth(), icon = null, focus = f) { go() } })
}

@Composable
fun Confirm(title: String, text: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit) =
    AlertDialog(onDismiss, confirmButton = { Button({ onOk(); onDismiss() }) { Text(ok) } }, dismissButton = { TextButton(onDismiss) { Text("Hủy") } }, title = { Text(title) }, text = { Text(text) })

/** Các thao tác với một bài */
@Composable
fun TrackMenu(app: App, t: Track, open: Boolean, onClose: () -> Unit, extra: @Composable ColumnScope.() -> Unit = {}) {
    var naming by remember { mutableStateOf(false) }
    var lists by remember { mutableStateOf(false) }
    if (naming) AskName("Tạo playlist mới", ok = "Tạo", onDismiss = { naming = false }) { app.createPlaylist(it, t) }
    DropdownMenu(open, { lists = false; onClose() }) {
        @Composable fun item(text: String, icon: ImageVector, close: Boolean = true, onClick: () -> Unit) =
            DropdownMenuItem({ Text(text) }, { onClick(); if (close) { lists = false; onClose() } }, leadingIcon = { Icon(icon, null, Modifier.size(20.dp)) })
        if (lists) {
            app.playlists.forEach { p -> item(p.name, Icons.AutoMirrored.Rounded.QueueMusic) { app.addToPlaylist(p, t) } }
            item("Playlist mới", Icons.Rounded.Add) { naming = true }
        } else {
            item("Phát tiếp theo", Icons.Rounded.SkipNext) { app.playNext(t) }
            item("Thêm vào hàng đợi", Icons.AutoMirrored.Rounded.QueueMusic) { app.enqueue(t) }
            item(if (app.isFavorite(t)) "Bỏ yêu thích" else "Thêm vào yêu thích", if (app.isFavorite(t)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { app.toggleFavorite(t) }
            item("Thêm vào playlist", Icons.AutoMirrored.Rounded.PlaylistAdd, close = false) { lists = true }
            item("Hát karaoke", Icons.Rounded.Mic) { app.openKaraoke(t) }
            if (t.ytId != null) {
                item("Xem video", Icons.Rounded.SmartDisplay) { app.openVideo(t) }
                if (!app.isDownloaded(t)) item("Tải về máy", Icons.Rounded.Download) { app.download(t) }
            }
            if (t.path != null) item("Mở thư mục chứa file", Icons.Rounded.FolderOpen) { openFolder(File(t.path)) }
            extra()
        }
    }
}

fun openFolder(f: File) = try {
    if (System.getProperty("os.name").startsWith("Windows")) ProcessBuilder("explorer.exe", "/select,", f.path).start()
    else java.awt.Desktop.getDesktop().open(if (f.isDirectory) f else f.parentFile)
    Unit
} catch (_: Exception) {}

/** Một dòng bài hát: bấm để phát, bấm chuột phải hoặc nút ⋮ để mở thao tác */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(app: App, t: Track, onPlay: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}, menu: @Composable ColumnScope.() -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    var open by remember { mutableStateOf(false) }
    val cur = app.current?.id == t.id
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (cur) cs.primary.copy(alpha = 0.12f) else if (hover) cs.onSurface.copy(alpha = 0.06f) else Color.Transparent)
        .onClick(matcher = PointerMatcher.mouse(androidx.compose.ui.input.pointer.PointerButton.Secondary)) { open = true }
        .clickable(src, LocalIndication.current, onClick = onPlay).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            Cover(t, if (t.ytId != null) Modifier.size(82.dp, 46.dp) else Modifier.size(46.dp), 8.dp)
            if (hover || cur) Box(Modifier.matchParentSize().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(if (cur && app.playing) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow, null, tint = Color.White)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (cur) cs.primary else cs.onSurface, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
        app.downloads[t.ytId]?.let { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
        if (app.isFavorite(t)) Icon(Icons.Rounded.Favorite, "Yêu thích", Modifier.size(16.dp), tint = cs.tertiary)
        Text(formatTime(t.durationMs), Modifier.padding(horizontal = 12.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Box { Ico(Icons.Rounded.MoreVert, "Tùy chọn", 20.dp) { open = true }; TrackMenu(app, t, open, { open = false }, menu) }
    }
}

/** Thẻ video YouTube trên trang chủ */
@Composable
fun VideoCard(app: App, t: Track, onPlay: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val dim by animateFloatAsState(if (hover) 0.45f else 0f)
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(216.dp).clip(RoundedCornerShape(14.dp)).hoverable(src).clickable(onClick = onPlay).padding(6.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Cover(t, Modifier.fillMaxWidth().aspectRatio(16f / 9f), 10.dp)
            Box(Modifier.matchParentSize().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = dim)))
            if (hover) Icon(Icons.Rounded.PlayArrow, null, Modifier.size(44.dp), tint = Color.White)
            Text(formatTime(t.durationMs), Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.padding(top = 6.dp)) {
            Column(Modifier.weight(1f).padding(start = 2.dp)) {
                Text(t.title, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = cs.onSurface)
                Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Box { Ico(Icons.Rounded.MoreVert, "Tùy chọn", 18.dp) { open = true }; TrackMenu(app, t, open, { open = false }) }
        }
    }
}

@Composable
fun Heading(text: String, sub: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, text: String, action: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(54.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

/** Danh sách có thanh cuộn bên phải */
@Composable
fun ScrollList(modifier: Modifier = Modifier, state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Box(modifier) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().padding(end = 12.dp), state, content = content)
        val c = MaterialTheme.colorScheme.onSurface
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            style = LocalScrollbarStyle.current.copy(unhoverColor = c.copy(alpha = 0.18f), hoverColor = c.copy(alpha = 0.45f)))
    }
}
