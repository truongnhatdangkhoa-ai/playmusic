package com.playmusic.app.ui.truyen

import com.playmusic.app.*
import com.playmusic.app.models.Song
import com.playmusic.app.truyen.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.theme.*
import android.app.Activity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage

/** Màu riêng của phần truyện, theo mẫu đã duyệt */
val StoryDeep = Color(0xFF0F3B46)
val StoryGold = Color(0xFFFFC76B)
val StoryInk = Color(0xFF2A1A00)

private fun hex(c: Color) = "#%06x".format(c.toArgb() and 0xFFFFFF)
/** màu có độ trong, kiểu CSS #rrggbbaa */
private fun hexA(c: Color) = "#%06x%02x".format(c.toArgb() and 0xFFFFFF, c.toArgb() ushr 24)

/** Tủ truyện và trang đọc: gắn trang web đang chạy sẵn vào màn hình. */
@Composable
fun TruyenScreen(vm: PlayerVM) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val dark = LocalIsDark.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { Truyen.onPicked(it.data) }
    BackHandler { Truyen.back { vm.goBack() } }
    val scene = AppTheme.style.scene
    val conf = LocalConfiguration.current
    val band = scene != null && conf.screenHeightDp > conf.screenWidthDp   // dải hình ở đầu trang đọc, vẽ cho màn hình dọc
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value
    LaunchedEffect(cs, dark, scene, band, top) {
        val more = scene?.let { s ->
            ""","scene":{"img":"${if (band) s.key else ""}","top":$top,"deep":"${hex(s.bar)}","ondeep":"${hex(s.onBar)}","acc":"${hex(s.accent)}","onacc":"${hex(s.onAccent)}","accd":"${hex(cs.primary)}","hl":"${hex(s.mark)}",""" +
                """"pill":"${hexA(s.pill ?: cs.background.copy(alpha = 0.75f))}","head":"${s.headFile}","body":"${s.bodyFile}"}"""
        } ?: ""
        Truyen.setLook("""{"dark":$dark,"bg":"${hex(cs.background)}","ink":"${hex(cs.onBackground)}","mut":"${hex(cs.onSurfaceVariant)}","card":"${hex(cs.surfaceVariant)}","line":"${hex(cs.outline)}"$more}""")
    }
    DisposableEffect(Unit) {
        Truyen.openPicker = { picker.launch(it) }
        onDispose { Truyen.openPicker = null; Truyen.detach() }
    }
    val page = Truyen.pageColor?.let { Color(it) } ?: cs.background
    Column(Modifier.fillMaxSize().background(page)) {
        if (scene != null && band && Truyen.readerOpen && Truyen.pageScene)
            Image(painterResource(scene.bg), null, Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).clipToBounds(), alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth)
        else Spacer(Modifier.statusBarsPadding())
        key(Truyen.generation) {
            AndroidView(
                factory = { c ->
                    val web = Truyen.view(ctx as? Activity)
                    (web.parent as? ViewGroup)?.removeView(web)
                    FrameLayout(c).apply { addView(web, FrameLayout.LayoutParams(-1, -1)); post { Truyen.shown() } }
                },
                modifier = Modifier.weight(1f).fillMaxWidth().imePadding(),
                onRelease = { it.removeAllViews() }
            )
        }
        // trang đọc không có thanh phát chung: tô nốt phần sau thanh điều hướng của máy theo màu thanh nghe
        if (Truyen.readerOpen) Box(Modifier.fillMaxWidth().background(scene?.bar?.takeIf { Truyen.pageScene } ?: if (dark) Color(0xFF0A2A32) else StoryDeep).navigationBarsPadding())
    }
}

/** Bìa truyện: ảnh của truyện mẫu, còn lại là nền màu kèm tên truyện. */
@Composable
fun BookCover(b: Book, modifier: Modifier, textSp: Int, corner: Int = 10) {
    val bg = remember(b.color) { try { Color(android.graphics.Color.parseColor(b.color)) } catch (_: Exception) { StoryDeep } }
    Box(modifier.aspectRatio(0.75f).clip(RoundedCornerShape(corner.dp)).background(bg)) {
        val art = b.art
        if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else {
            Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.7f).aspectRatio(1f).offset(x = (textSp * 1.5f).dp, y = (-textSp).dp).background(Color.White.copy(alpha = 0.16f), CircleShape))
            Text(b.title, Modifier.align(Alignment.BottomStart).padding((textSp * 0.7f).dp), color = Color.White, fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold, fontSize = textSp.sp, lineHeight = (textSp * 1.2f).sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Thanh phát nhỏ khi đang nghe truyện */
@Composable
fun StoryMiniPlayer(vm: PlayerVM) {
    val b = Truyen.current ?: return
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).shadow(8.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHighest)
    ) {
        Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { vm.openStory(b.id) }.padding(start = 10.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                BookCover(b, Modifier.width(38.dp), 6, 7)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                    Text(b.ct.ifEmpty { "Chương ${b.ch}" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            IconButton(onClick = { Truyen.prev() }) { Icon(Icons.Rounded.SkipPrevious, "Câu trước", Modifier.size(28.dp), tint = cs.onSurface) }
            StoryPlayButton(44)
            IconButton(onClick = { Truyen.next() }, modifier = Modifier.size(46.dp)) { Icon(Icons.Rounded.SkipNext, "Câu sau", Modifier.size(30.dp), tint = cs.onSurface) }
        }
        LinearProgressIndicator(
            progress = { if (b.n > 1) (b.si.toFloat() / (b.n - 1)).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp).height(2.dp).clip(RoundedCornerShape(1.dp)),
            color = AppTheme.style.scene?.let { cs.primary } ?: StoryGold, trackColor = cs.outline.copy(alpha = 0.35f), drawStopIndicator = {}
        )
    }
}

/** Nút đọc / tạm dừng màu vàng của phần truyện */
@Composable
fun StoryPlayButton(size: Int) {
    val scene = AppTheme.style.scene
    val ink = scene?.onAccent ?: StoryInk
    Box(Modifier.size(size.dp).clip(if (scene?.square == true) RoundedCornerShape(4.dp) else CircleShape).background(scene?.accent ?: StoryGold).clickable { Truyen.toggle() }, contentAlignment = Alignment.Center) {
        if (Truyen.starting) CircularProgressIndicator(Modifier.size((size * 0.5f).dp), color = ink, strokeWidth = 2.5.dp)
        else Icon(if (Truyen.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (Truyen.playing) "Tạm dừng truyện" else "Nghe truyện",
            Modifier.size((size * 0.62f).dp), tint = ink)
    }
}

/** Các bài của một nguồn nhạc nền */
fun ambientSongs(vm: PlayerVM, src: String): List<Song> = when {
    src == "fav" -> vm.favoriteSongs
    src == "new" -> vm.newlyAdded()
    src == "most" -> vm.mostPlayed()
    src.startsWith("pl:") -> vm.playlists.firstOrNull { "pl:" + it.id == src }?.let { vm.songsOf(it) } ?: emptyList()
    src.startsWith("song:") -> vm.library.filter { "song:" + it.mediaId == src }
    else -> emptyList()
}

/** Bảng chọn nhạc nền khi nghe truyện */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbientSheet(vm: PlayerVM, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var oneSong by remember { mutableStateOf(false) }
    PmSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("Nhạc nền khi nghe truyện", style = MaterialTheme.typography.titleLarge)
            Text("Phát nhỏ dưới giọng đọc, tự dừng khi dừng truyện.", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (AmbientMusic.on) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VolumeDown, null, tint = cs.onSurfaceVariant)
                Slider(AmbientMusic.volume, { AmbientMusic.changeVolume(it) }, Modifier.weight(1f).padding(horizontal = 10.dp), valueRange = 0.02f..0.6f)
                Icon(Icons.Rounded.VolumeUp, null, tint = cs.onSurfaceVariant)
            }
        }
        val lists = remember(vm.library, vm.playlists, vm.favorites) {
            (listOf("fav" to "Yêu thích", "new" to "Mới thêm", "most" to "Bạn nghe nhiều") + vm.playlists.map { "pl:" + it.id to it.name })
                .map { Triple(it.first, it.second, ambientSongs(vm, it.first)) }.filter { it.third.isNotEmpty() }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(top = 8.dp)) {
            if (!oneSong) {
                item { SourceRow("Không dùng nhạc nền", null, !AmbientMusic.on) { AmbientMusic.choose("", "", emptyList()) } }
                items(lists, key = { it.first }) { (id, name, songs) ->
                    SourceRow(name, "${songs.size} bài", AmbientMusic.source == id) { AmbientMusic.choose(id, name, songs) }
                }
                if (vm.library.isNotEmpty()) item {
                    SourceRow("Chọn một bài", if (AmbientMusic.source.startsWith("song:")) AmbientMusic.label else "Lặp lại một bài bạn thích", AmbientMusic.source.startsWith("song:")) { oneSong = true }
                } else item { Text("Chưa có bài nhạc nào trên máy để làm nhạc nền.", color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) }
            } else items(vm.library, key = { it.mediaId }) { s ->
                SourceRow(s.title, s.artist, AmbientMusic.source == "song:" + s.mediaId) { AmbientMusic.choose("song:" + s.mediaId, s.title, listOf(s)); oneSong = false }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SourceRow(title: String, sub: String?, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (selected) cs.primary else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Rounded.Check, "Đang chọn", tint = cs.primary)
    }
}
