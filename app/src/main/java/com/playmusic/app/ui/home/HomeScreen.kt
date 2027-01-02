package com.playmusic.app.ui.home

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(vm: PlayerVM, granted: Boolean, onGrant: () -> Unit) {
    var menu by remember { mutableStateOf<Song?>(null) }
    val recent = remember(vm.library, vm.recentIds) { vm.recentSongs }
    val most = remember(vm.library, vm.statsVersion) { vm.mostPlayed(12) }
    val fresh = remember(vm.library) { vm.newlyAdded(12) }
    var creating by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        // ---- Đầu trang: TV giữ tên app, điện thoại là phần Nghe nhạc (Trang chủ nằm ở HubScreen) ----
        if (!TvMode.on) item {
            PmTopBar("Nghe nhạc", onBack = { vm.goBack() }) {
                IconButton(onClick = { vm.carMode = true }) { Icon(Icons.Rounded.DirectionsCar, "Chế độ lái xe") }
                IconButton(onClick = { vm.showSearch = true }) { Icon(Icons.Rounded.Search, "Tìm kiếm", Modifier.size(28.dp)) }
            }
        } else item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(com.playmusic.app.R.drawable.logo), null, Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
                Spacer(Modifier.width(10.dp))
                Text(
                    buildAnnotatedString {
                        append("Kỳ ")
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("Kỳ") }
                    },
                    fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { vm.showSearch = true }) { Icon(Icons.Rounded.Search, "Tìm kiếm", Modifier.size(28.dp)) }
            }
        }
        item {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                Text("Âm nhạc của bạn", style = MaterialTheme.typography.headlineSmall)
                Text("Nghe những bản nhạc yêu thích mọi lúc", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!granted) {
            item {
                EmptyState(Icons.Rounded.LibraryMusic, "Cần quyền đọc nhạc", "Cho phép Kỳ Kỳ đọc nhạc trên máy để bắt đầu.") {
                    Button(onClick = onGrant) { Text("Cấp quyền") }
                }
            }
            return@LazyColumn
        }
        // ---- Khu nổi bật: Smart Mix theo thói quen ----
        item {
            val cover = (most.ifEmpty { recent }.ifEmpty { vm.library }).take(4)
            if (vm.library.isNotEmpty()) FeaturedCard(
                title = if (most.isNotEmpty()) "Smart Mix của bạn" else "Bắt đầu nghe",
                sub = if (most.isNotEmpty()) "Trộn từ bài nghe nhiều, yêu thích và ca sĩ bạn thích" else "Phát ngẫu nhiên ${vm.library.size} bài trên máy",
                cover = cover,
                onPlay = { if (most.isNotEmpty()) vm.playSmartMix() else vm.playList(vm.library, vm.library.indices.random(), true, "Thư viện") },
                onOpen = { vm.openLibrary(1, "smart:mix") }
            ) else EmptyState(Icons.Rounded.MusicNote, "Chưa có nhạc trên máy",
                "Tải bài từ phần YouTube hoặc chép nhạc vào máy, thư viện sẽ tự cập nhật.") {
                Button(onClick = { vm.mainTab = TAB_YOUTUBE }) { Text("Mở YouTube") }
            }
        }
        // ---- Truy cập nhanh ----
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Icons.Rounded.MusicNote, "Bài hát", Modifier.weight(1f)) { vm.openLibrary(0) }
                QuickTile(Icons.Rounded.QueueMusic, "Playlist", Modifier.weight(1f)) { vm.openLibrary(1) }
                QuickTile(Icons.Rounded.Favorite, "Yêu thích", Modifier.weight(1f)) { vm.openLibrary(3) }
                QuickTile(Icons.Rounded.Download, "Đã tải", Modifier.weight(1f)) { vm.openLibrary(2) }
            }
        }
        // ---- Tâm trạng (YouTube) ----
        item { SectionHeader("Tâm trạng", "Mix YouTube", { vm.playYoutubeMix() }) }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.moods) { m ->
                    AssistChip(
                        onClick = { vm.playMood(m) },
                        label = { Text(m.name) },
                        leadingIcon = {
                            if (vm.loadingMood == m.name) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Rounded.GraphicEq, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        },
                        shape = RoundedCornerShape(50)
                    )
                }
            }
        }
        // ---- Nghe gần đây ----
        if (recent.isNotEmpty()) {
            item { SectionHeader("Nghe gần đây", "Xem tất cả", { vm.openLibrary(4) }) }
            itemsIndexed(recent.take(5), key = { _, s -> "r_" + s.mediaId }) { i, s ->
                SongItem(s, vm.current?.mediaId == s.mediaId, onClick = { vm.playList(recent, i, source = "Nghe gần đây") }, onMore = { menu = s })
            }
        }
        // ---- Nghe nhiều ----
        if (most.isNotEmpty()) {
            item { SectionHeader("Bạn nghe nhiều", "Xem tất cả", { vm.openLibrary(1, "smart:most") }) }
            item { SongCards(vm, most, "Nghe nhiều nhất", counts = true) }
        }
        // ---- Mới thêm ----
        if (fresh.isNotEmpty()) {
            item { SectionHeader("Mới thêm", "Xem tất cả", { vm.openLibrary(1, "smart:new") }) }
            item { SongCards(vm, fresh, "Mới thêm") }
        }
        // ---- Playlist cá nhân ----
        item { SectionHeader("Playlist của bạn", "Xem tất cả", { vm.openLibrary(1) }) }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(vm.playlists, key = { it.id }) { p ->
                    Column(Modifier.width(136.dp).tvRemember().clickable { vm.openLibrary(1, "pl:" + p.id) }) {
                        PlaylistCover(vm, p, Modifier.size(136.dp))
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        Text("${vm.songsOf(p).size} bài", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item {
                    Column(Modifier.width(136.dp).tvRemember().clickable { creating = true }) {
                        Box(Modifier.size(136.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                        }
                        Text("Tạo playlist", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
    if (creating) NameDialog("Playlist mới", "", "Tạo", { vm.createPlaylist(it); creating = false }, { creating = false })
    menu?.let { SongActionsSheet(vm, it) { menu = null } }
}

@Composable
private fun FeaturedCard(title: String, sub: String, cover: List<Song>, onPlay: () -> Unit, onOpen: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).height(150.dp)
            .clip(RoundedCornerShape(22.dp)).tvRemember()
            .clickable(onClick = if (TvMode.on) onPlay else onOpen) // remote không tới được nút Phát nằm chồng lên thẻ
    ) {
        // nền: ảnh ghép mờ dưới lớp chuyển màu tím
        CollageCover(cover, Modifier.fillMaxSize(), Icons.Rounded.AutoAwesome)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(if (AppTheme.style.scene == null) listOf(Color(0xEE2A1747), Color(0xAA5B2FA0), Color(0x33000000)) else PmPrimary.let {
            listOf(androidx.compose.ui.graphics.lerp(it, Color.Black, 0.72f).copy(alpha = 0.95f), androidx.compose.ui.graphics.lerp(it, Color.Black, 0.5f).copy(alpha = 0.85f), androidx.compose.ui.graphics.lerp(it, Color.Black, 0.3f).copy(alpha = 0.45f)) })))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp).fillMaxWidth(0.72f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge)
            Text(sub, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
        Box(
            Modifier.align(Alignment.BottomEnd).padding(18.dp).size(52.dp).clip(CircleShape)
                .background(Color.White).then(if (TvMode.on) Modifier else Modifier.clickable(onClick = onPlay)),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.PlayArrow, "Phát", tint = PmSecondary, modifier = Modifier.size(32.dp)) }
    }
}

@Composable
private fun SongCards(vm: PlayerVM, songs: List<Song>, source: String, counts: Boolean = false) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(songs, key = { _, s -> source + s.mediaId }) { i, s ->
            Column(Modifier.width(136.dp).tvRemember().clickable { vm.playList(songs, i, source = source) }) {
                SongArt(s.uri, null, Modifier.size(136.dp), 14.dp)
                Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                Text(if (counts) "${vm.playCount(s.mediaId)} lượt nghe" else s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
