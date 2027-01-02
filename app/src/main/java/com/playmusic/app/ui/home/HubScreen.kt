package com.playmusic.app.ui.home

import com.playmusic.app.*
import com.playmusic.app.R
import com.playmusic.app.truyen.Truyen
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.truyen.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Trang chủ của điện thoại: nửa trên là thứ đang nghe (đĩa than hoặc bìa truyện), nửa dưới là bốn dải
 * Nghe nhạc, Karaoke, YouTube, Truyện. Bấm phát trên dải nào thì nửa trên đổi theo dải đó.
 */
@Composable
fun HubScreen(vm: PlayerVM, onOpenNow: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val story = Truyen.active && Truyen.current != null
    val dark = LocalIsDark.current
    val glow by animateColorAsState(
        (if (story) Color(0xFF14505E) else cs.primary).copy(alpha = if (story) (if (dark) 0.85f else 0.35f) else 0.24f), tween(600), label = "nen")
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to glow.compositeOver(cs.background), 0.55f to cs.background)).statusBarsPadding()) {
        // máy thấp: thu nhỏ đĩa trước, hết chỗ thì cuộn
        val art = (maxHeight - 56.dp - 420.dp - 112.dp).coerceIn(132.dp, 216.dp)
        val full = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = full)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp).height(50.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(10.dp))
                Text("Kỳ Kỳ", fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.showSearch = true }) { Icon(Icons.Rounded.Search, "Tìm kiếm", Modifier.size(28.dp)) }
                IconButton(onClick = { vm.mainTab = TAB_SETTINGS }) { Icon(Icons.Rounded.Settings, "Cài đặt", Modifier.size(26.dp)) }
            }
            NowArea(vm, story, art, onOpenNow)
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Strips(vm, story)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun NowArea(vm: PlayerVM, story: Boolean, art: Dp, onOpenNow: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val book = Truyen.current
    val item = vm.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val some = story || item != null
        IconButton(onClick = { if (story) Truyen.prev() else vm.previous() }, enabled = some, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, if (story) "Câu trước" else "Bài trước", Modifier.size(36.dp)) }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.width(maxOf(art, 160.dp)).height(art + 30.dp), contentAlignment = Alignment.TopCenter) {
            if (story && book != null) BookCover(book, Modifier.height(art).shadow(14.dp, RoundedCornerShape(16.dp)).clickable { vm.openStory(book.id) }, 18, 16)
            else VinylDisc(item?.localConfiguration?.uri, item?.mediaMetadata?.artworkUri, vm.isPlaying,
                Modifier.size(art).clip(CircleShape).clickable { if (item != null) onOpenNow() else vm.mainTab = TAB_MUSIC })
            Box(Modifier.align(Alignment.BottomCenter).size(74.dp).background(cs.background, CircleShape), contentAlignment = Alignment.Center) {
                if (story) StoryPlayButton(64) else MusicPlayButton(vm, 64)
            }
        }
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = { if (story) Truyen.next() else vm.next() }, enabled = some, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipNext, if (story) "Câu sau" else "Bài kế", Modifier.size(36.dp)) }
    }
    val title = if (story) book?.title else item?.mediaMetadata?.title?.toString()
    val sub = if (story) book?.ct?.ifEmpty { "Chương ${book.ch}" } else item?.mediaMetadata?.artist?.toString()
    Column(Modifier.fillMaxWidth().clickable { if (story) vm.openStory(book?.id) else if (item != null) onOpenNow() else vm.mainTab = TAB_MUSIC }.padding(horizontal = 32.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title ?: "Chưa phát gì", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(sub ?: "Bấm phát để nghe ngẫu nhiên nhạc trên máy", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Phát tiếp bài đang dở; chưa có bài nào thì trộn nhạc trên máy */
private fun playMusic(vm: PlayerVM) {
    when {
        vm.current != null -> vm.togglePlay()
        vm.library.isNotEmpty() -> if (vm.mostPlayed(1).isNotEmpty()) vm.playSmartMix() else vm.playList(vm.library, vm.library.indices.random(), true, "Thư viện")
        else -> vm.mainTab = TAB_MUSIC
    }
}

@Composable
private fun MusicPlayButton(vm: PlayerVM, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable { playMusic(vm) }, contentAlignment = Alignment.Center) {
        if (vm.loadingStream != null) CircularProgressIndicator(Modifier.size((size * 0.5f).dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp)
        else Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (vm.isPlaying) "Tạm dừng nhạc" else "Phát nhạc",
            Modifier.size((size * 0.62f).dp), tint = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun Strips(vm: PlayerVM, story: Boolean) {
    val cs = MaterialTheme.colorScheme
    val item = vm.current
    val book = Truyen.current ?: Truyen.books.firstOrNull()
    Strip("Nghe nhạc", item?.mediaMetadata?.title?.toString() ?: if (vm.library.isEmpty()) "Nhạc trên máy của bạn" else "${vm.library.size} bài trên máy",
        cs.surfaceVariant, cs.onSurface, cs.onSurfaceVariant, { vm.mainTab = TAB_MUSIC }) {
        // đĩa than thò ra ở mép phải, cố ý bị cắt bớt
        Box(Modifier.align(Alignment.CenterEnd).requiredSize(150.dp).offset(x = 14.dp)) {
            VinylDisc(item?.localConfiguration?.uri, item?.mediaMetadata?.artworkUri, vm.isPlaying && !story, Modifier.fillMaxSize())
        }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)) { MusicPlayButton(vm, 48) }
    }
    Strip("Karaoke", "Hát cùng beat", Color(0xFF5B1F45), Color.White, Color(0xFFF0CFE2), { vm.mainTab = TAB_KARAOKE }) {
        Text(buildAnnotatedString {
            withStyle(SpanStyle(color = Color(0xFFFFD400))) { append("Hàng cây") }
            append(" nghiêng\ntrong gió")
        }, Modifier.align(Alignment.CenterEnd).padding(end = 20.dp), color = Color.White, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
    }
    Strip("YouTube", "Tìm, nghe, tải nhạc", Color(0xFF4A2020), Color.White, Color(0xFFF0D3CF), { vm.mainTab = TAB_YOUTUBE }) {
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 20.dp).size(64.dp, 46.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFFE5322D)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
        }
    }
    Strip("Truyện", book?.title ?: "Đọc và nghe truyện", StoryDeep, Color.White, Color(0xFFCFE3E7), { vm.openStory() }) {
        if (book != null) BookCover(book, Modifier.align(Alignment.CenterEnd).padding(end = 40.dp).requiredHeight(104.dp), 11, 8)
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)) { StoryPlayButton(48) }
    }
}

@Composable
private fun Strip(title: String, sub: String, bg: Color, ink: Color, soft: Color, onClick: () -> Unit, art: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(22.dp)).background(bg).clickable(onClick = onClick)) {
        art()
        Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp).fillMaxWidth(0.52f)) {
            Text(title, color = ink, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, color = soft, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
