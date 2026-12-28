package com.playmusic.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.playmusic.app.ui.theme.PlayMusicTheme
import kotlinx.coroutines.delay
import java.io.File

private fun env(k: String) = System.getenv(k)?.ifBlank { null }

fun main() {
    // YouTube cần các tiêu đề mà Java mặc định không cho gửi; phải đặt trước kết nối đầu tiên
    System.setProperty("sun.net.http.allowRestrictedHeaders", "true")
    try { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) } catch (_: Exception) {}
    // máy build đặt biến này để app tự chạy thử (tham số dòng lệnh của Java làm hỏng chữ tiếng Việt)
    val test = env("PLAYMUSIC_SELFTEST")?.let { File(it) }
    val user = File(System.getProperty("user.home"))
    val home = test?.let { File(it, "home") } ?: env("APPDATA")?.let { File(it, "PlayMusic") } ?: File(user, ".playmusic")
    val cache = test?.let { File(it, "cache") } ?: env("LOCALAPPDATA")?.let { File(it, "PlayMusicCache") } ?: File(user, ".cache/playmusic")
    System.setProperty("onnxruntime.native.path", Ffmpeg.dir.absolutePath)
    // chỉ chạy một cửa sổ: bản mở sau thoát ngay
    val lock = try { home.mkdirs(); java.io.RandomAccessFile(File(home, "lock"), "rw").channel.tryLock() } catch (_: Exception) { null }
    if (lock == null && test == null) { javax.swing.JOptionPane.showMessageDialog(null, "PlayMusic đang chạy rồi."); return }
    Art.dir = File(cache, "art")
    val music = test?.let { File(it, "music") } ?: File(user, "Music")
    if (test != null) try { SelfTest(test).prepare(music) } catch (e: Throwable) { File(test, "report.txt").writeText("FAIL  chuẩn bị: " + e.stackTraceToString()); Runtime.getRuntime().halt(1) }
    val app = App(home, cache, music)

    application(exitProcessOnExit = false) {
        val size = remember { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds.let { DpSize(minOf(1240, it.width).dp, minOf(800, it.height).dp) } }
        val normal = rememberWindowState(size = size, position = WindowPosition(Alignment.Center))
        val exit = { app.close(); exitApplication() }
        LaunchedEffect(Unit) { app.rescan(); delay(4000); app.checkUpdate(false) }
        var shown by remember { mutableStateOf<ComposeWindow?>(null) }
        if (test != null) LaunchedEffect(Unit) { while (shown == null) delay(50); SelfTest(test).run(app) { shown!! }; exit() }
        // Windows giữ thanh tiêu đề nếu chỉ phóng to cửa sổ thường, nên toàn màn hình là một cửa sổ không viền riêng
        key(app.fullscreen) {
            val state = if (app.fullscreen) rememberWindowState(placement = WindowPlacement.Fullscreen) else normal
            Window(exit, state, title = app.current?.let { "${it.title} · PlayMusic" } ?: "PlayMusic", icon = painterResource("logo.png"), undecorated = app.fullscreen, onKeyEvent = { shortcut(app, it) }) {
                LaunchedEffect(Unit) { if (!app.fullscreen) window.minimumSize = java.awt.Dimension(minOf(960, size.width.value.toInt()), minOf(620, size.height.value.toInt())); shown = window; window.toFront() }
                Root(app, exit)
            }
        }
    }
    kotlin.system.exitProcess(if (test != null && File(test, "FAILED").exists()) 1 else 0)
}

private fun shortcut(app: App, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    when (e.key) {
        Key.F11 -> { app.fullscreen = !app.fullscreen; return true }
        Key.Escape -> { if (app.fullscreen) app.fullscreen = false else if (app.overlay != Overlay.NONE) app.closeOverlay() else return false; return true }
        Key.MediaPlayPause -> { app.toggle(); return true }
        Key.MediaNext -> { app.next(); return true }
        Key.MediaPrevious -> { app.previous(); return true }
    }
    if (e.isCtrlPressed && e.key == Key.F) { app.closeOverlay(); app.tab = Tab.YOUTUBE; return true }
    if (typing) return false
    when (e.key) {
        Key.Spacebar -> app.toggle()
        Key.DirectionLeft -> if (e.isCtrlPressed) app.previous() else app.seek(app.pos - 10_000)
        Key.DirectionRight -> if (e.isCtrlPressed) app.next() else app.seek(app.pos + 10_000)
        Key.DirectionUp -> app.updateVolume(app.volume + 0.05f)
        Key.DirectionDown -> app.updateVolume(app.volume - 0.05f)
        else -> return false
    }
    return true
}

@Composable
fun Root(app: App, exit: () -> Unit) {
    val dark = when (app.darkPref) { 1 -> false; 2 -> true; else -> { val h = java.time.LocalTime.now().hour; h < 6 || h >= 18 } }
    PlayMusicTheme(dark) {
        val cs = MaterialTheme.colorScheme
        val fm = LocalFocusManager.current
        val root = remember { FocusRequester() }
        LaunchedEffect(app.overlay, app.tab) { fm.clearFocus(); try { root.requestFocus() } catch (_: Exception) {} }
        Surface(Modifier.fillMaxSize().focusRequester(root).focusable(), color = cs.background) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (app.overlay == Overlay.NONE) Row(Modifier.fillMaxSize()) {
                            Rail(app)
                            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 26.dp, end = 14.dp, top = 22.dp)) {
                                when (app.tab) {
                                    Tab.HOME -> HomeScreen(app); Tab.YOUTUBE -> YouTubeScreen(app); Tab.LIBRARY -> LibraryScreen(app)
                                    Tab.KARAOKE -> KaraokeTab(app); Tab.SETTINGS -> SettingsScreen(app, exit)
                                }
                            }
                        } else when (app.overlay) {
                            Overlay.NOW_PLAYING -> NowPlayingScreen(app); Overlay.VIDEO -> VideoScreen(app); Overlay.KARAOKE -> KaraokeScreen(app)
                            else -> {}
                        }
                    }
                    // video và karaoke có thanh điều khiển riêng nằm trên hình
                    if (app.current != null && (app.overlay == Overlay.NONE || app.overlay == Overlay.NOW_PLAYING)) PlayerBar(app)
                }
                AnimatedVisibility(app.status != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp), enter = fadeIn(), exit = fadeOut()) {
                    var last by remember { mutableStateOf("") }
                    app.status?.let { last = it }
                    Surface(color = cs.inverseSurface, contentColor = cs.inverseOnSurface, shape = RoundedCornerShape(12.dp), shadowElevation = 8.dp) { Text(last, Modifier.widthIn(max = 640.dp).padding(horizontal = 18.dp, vertical = 11.dp)) }
                }
            }
        }
    }
}

@Composable
private fun Rail(app: App) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(210.dp).fillMaxHeight().background(cs.surface).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.padding(start = 6.dp, top = 6.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource("logo.png"), null, Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
            Text("PlayMusic", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        }
        listOf(Tab.HOME to Icons.Rounded.Home, Tab.YOUTUBE to Icons.Rounded.SmartDisplay, Tab.LIBRARY to Icons.Rounded.LibraryMusic, Tab.KARAOKE to Icons.Rounded.Mic, Tab.SETTINGS to Icons.Rounded.Settings).forEach { (t, icon) ->
            if (t == Tab.SETTINGS) Spacer(Modifier.weight(1f))
            val on = app.tab == t
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) cs.primary.copy(alpha = 0.16f) else Color.Transparent).clickable { app.tab = t }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = if (on) cs.primary else cs.onSurfaceVariant)
                Text(t.label, Modifier.weight(1f).padding(start = 14.dp), color = if (on) cs.primary else cs.onSurface, style = MaterialTheme.typography.titleSmall)
                if (t == Tab.SETTINGS && app.update != null) Badge()
            }
        }
    }
}

@Composable
private fun PlayerBar(app: App) {
    val t = app.current ?: return
    val cs = MaterialTheme.colorScheme
    val big = app.overlay == Overlay.NOW_PLAYING
    fun open() { if (big) app.closeOverlay() else app.overlay = Overlay.NOW_PLAYING }
    Row(Modifier.fillMaxWidth().background(cs.surface).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { open() }.pointerHoverIcon(PointerIcon.Hand).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(t, Modifier.size(54.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurface, style = MaterialTheme.typography.titleSmall)
                Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.weight(1.5f).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ico(Icons.Rounded.Shuffle, if (app.shuffle) "Tắt ngẫu nhiên" else "Phát ngẫu nhiên", 20.dp, if (app.shuffle) cs.primary else cs.onSurfaceVariant) { app.toggleShuffle() }
                Ico(Icons.Rounded.SkipPrevious, "Bài trước", 28.dp, cs.onSurface) { app.previous() }
                PlayButton(app.playing) { app.toggle() }
                Ico(Icons.Rounded.SkipNext, "Bài kế", 28.dp, cs.onSurface) { app.next() }
                Ico(if (app.repeat == Repeat.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, when (app.repeat) { Repeat.OFF -> "Lặp lại danh sách"; Repeat.ALL -> "Lặp lại một bài"; else -> "Tắt lặp lại" }, 20.dp, if (app.repeat != Repeat.OFF) cs.primary else cs.onSurfaceVariant) { app.cycleRepeat() }
            }
            SeekBar(app, Modifier.fillMaxWidth())
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Ico(Icons.Rounded.Mic, "Hát karaoke") { app.openKaraoke(t, app.queue) }
            if (t.ytId != null) Ico(Icons.Rounded.SmartDisplay, "Xem video") { app.openVideo(t) }
            Ico(Icons.Rounded.Lyrics, "Lời bài hát và hàng đợi", tint = if (big) cs.primary else cs.onSurfaceVariant) { open() }
            VolumeBar(app)
        }
    }
}
