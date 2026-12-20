package com.playmusic.app.ui.karaoke

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Tab Karaoke: chọn bài để hát, quản lý beat AI. Màn hình hát mở toàn màn hình. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KaraokeTab(vm: PlayerVM, granted: Boolean, onGrant: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Song?>(null) }
    val beats = vm.beatSongs()
    val songs = vm.sorted(filterSongs(vm.library, query))
    val beatIds = beats.map { it.mediaId }.toSet()
    LazyColumn(Modifier.fillMaxSize()) {
        item { PmTopBar("Karaoke", "Hát cùng beat, lời chạy theo nhạc") }
        if (!granted) {
            item {
                EmptyState(Icons.Rounded.Mic, "Cần quyền đọc nhạc", "Cho phép đọc nhạc trên máy để chọn bài hát karaoke.") {
                    Button(onClick = onGrant) { Text("Cấp quyền") }
                }
            }
            return@LazyColumn
        }
        // ---- đang phát ----
        vm.current?.let { cur ->
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
                        .background(Brush.horizontalGradient(listOf(PmSecondary.copy(alpha = 0.85f), PmPrimary.copy(alpha = 0.85f))))
                        .clickable { vm.karaokeCurrent() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SongArt(cur.localConfiguration?.uri, cur.mediaMetadata.artworkUri, Modifier.size(56.dp), 12.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("ĐANG PHÁT", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                        Text(cur.mediaMetadata.title?.toString() ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (vm.hasBeat(cur.mediaId)) "Đã có beat AI" else if (cur.mediaId.startsWith("yt:")) "Bài YouTube • giảm giọng" else "Chưa có beat • giảm giọng",
                            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    }
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Mic, "Hát bài này", tint = PmSecondary)
                    }
                }
            }
        }
        // ---- tiến độ tách giọng ----
        vm.karaokeSong?.let { s ->
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceVariant).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = cs.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text("Đang tạo beat: ${s.title}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${vm.karaokeStage ?: "Đang chuẩn bị"}… ${(vm.karaokeProgress * 100).toInt()}%",
                                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { vm.cancelBeat() }) { Text("Hủy") }
                    }
                    LinearProgressIndicator(progress = { vm.karaokeProgress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Text("Giữ app mở trong lúc tách. Máy có thể ấm lên.", color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        // ---- hướng dẫn ngắn ----
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoChip(Icons.Rounded.GraphicEq, "Giảm giọng", "Dùng ngay, mọi bài", Modifier.weight(1f))
                InfoChip(Icons.Rounded.AutoAwesome, "Beat AI", "Tách giọng sạch, 1–3 phút/bài", Modifier.weight(1f))
            }
        }
        // ---- bài đã có beat ----
        if (beats.isNotEmpty() && query.isBlank()) {
            item { SectionHeader("Đã có beat AI (${beats.size})") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(beats, key = { _, s -> "b" + s.mediaId }) { _, s ->
                        Column(Modifier.width(128.dp).clickable { vm.startKaraoke(s, beats) }) {
                            Box {
                                SongArt(s.uri, null, Modifier.size(128.dp), 14.dp)
                                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(34.dp).clip(CircleShape).background(AccentBrush),
                                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Mic, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                            }
                            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                            Text(s.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        // ---- tất cả bài ----
        item { SectionHeader("Chọn bài để hát") }
        item {
            PmSearchField(query, { query = it }, "Tìm bài hát, ca sĩ…", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp))
        }
        if (songs.isEmpty()) item {
            EmptyState(Icons.Rounded.MusicOff, "Không có bài nào", "Tải bài từ tab YouTube hoặc chép nhạc vào máy để hát karaoke.")
        }
        itemsIndexed(songs, key = { _, s -> s.mediaId }) { _, s ->
            val has = s.mediaId in beatIds
            SongItem(
                s, vm.current?.mediaId == s.mediaId,
                onClick = { vm.startKaraoke(s, songs) },
                onMore = { menu = s },
                subtitle = (if (has) "✓ Beat AI • " else "") + "${s.artist} • ${formatTime(s.durationMs)}"
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    menu?.let { s ->
        val has = s.mediaId in beatIds
        ModalBottomSheet(onDismissRequest = { menu = null }, containerColor = cs.surface) {
            Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            SheetAction(Icons.Rounded.Mic, if (has) "Hát với beat AI" else "Hát ngay (giảm giọng)") { vm.startKaraoke(s, songs); menu = null }
            if (!has) SheetAction(Icons.Rounded.AutoAwesome, "Tạo beat AI cho bài này") { vm.createBeat(s); menu = null }
            if (has) {
                SheetAction(Icons.Rounded.Refresh, "Tạo lại beat AI") { vm.deleteBeatOf(s.mediaId); vm.createBeat(s); menu = null }
                SheetAction(Icons.Rounded.DeleteOutline, "Xóa beat AI", danger = true) { vm.deleteBeatOf(s.mediaId); menu = null }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoChip(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        }
    }
}
