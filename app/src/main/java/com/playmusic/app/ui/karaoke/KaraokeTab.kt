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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/** Tab Karaoke: hát bài trên máy hoặc YouTube, tạo và quản lý beat AI. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KaraokeTab(vm: PlayerVM, granted: Boolean, onGrant: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var source by rememberSaveable { mutableIntStateOf(0) }       // 0 = trên máy, 1 = YouTube, 2 = beat đã tạo
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Song?>(null) }
    var confirmDel by remember { mutableStateOf<KaraokeEngine.BeatInfo?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    val songs = remember(vm.library, vm.songSort, query) { vm.sorted(filterSongs(vm.library, query)) }
    val beatKeys = remember(vm.beatList) { vm.beatList.map { it.file.nameWithoutExtension }.toSet() }

    LazyColumn(Modifier.fillMaxSize()) {
        item { PmTopBar("Karaoke", "Hát cùng beat, lời chạy theo nhạc", if (TvMode.on) null else ({ vm.goBack() })) }
        // ---- đang phát ----
        vm.current?.let { cur ->
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
                        .background(Brush.horizontalGradient(listOf(PmSecondary.copy(alpha = 0.85f), PmPrimary.copy(alpha = 0.85f))))
                        .tvRemember().clickable { vm.karaokeCurrent() }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SongArt(cur.localConfiguration?.uri, cur.mediaMetadata.artworkUri, Modifier.size(56.dp), 12.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("ĐANG PHÁT", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                        Text(cur.mediaMetadata.title?.toString() ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (vm.hasBeat(cur.mediaId)) "Đã có beat AI" else "Chưa có beat • có thể dùng giảm giọng",
                            color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                    }
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Mic, "Hát bài này", tint = PmSecondary)
                    }
                }
            }
        }
        // ---- tiến độ tách giọng ----
        vm.karaokeTitle?.let { t ->
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceVariant).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = cs.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text("Đang tạo beat: $t", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${vm.karaokeStage ?: "Đang chuẩn bị"}… ${(vm.karaokeProgress * 100).toInt()}%",
                                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { vm.cancelBeat() }) { Text("Hủy") }
                    }
                    LinearProgressIndicator(progress = { vm.karaokeProgress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Text(if (vm.beatSaving) "Đã tách xong, có thể hát ngay. Beat đang được lưu ngầm." else "Bạn có thể tắt màn hình hoặc dùng app khác. Máy có thể ấm lên.", color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        // ---- chọn nguồn ----
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                val opts = listOf("Trên máy", "YouTube", "Beat (${vm.beatList.size})")
                opts.forEachIndexed { i, label ->
                    SegmentedButton(selected = source == i, onClick = { source = i },
                        shape = SegmentedButtonDefaults.itemShape(i, opts.size)) { Text(label, maxLines = 1) }
                }
            }
        }
        when (source) {
            // ===== bài trên máy =====
            0 -> {
                if (!granted) item {
                    EmptyState(Icons.Rounded.Mic, "Cần quyền đọc nhạc", "Cho phép đọc nhạc trên máy để chọn bài hát karaoke.") {
                        Button(onClick = onGrant) { Text("Cấp quyền") }
                    }
                } else {
                    item { PmSearchField(query, { query = it }, "Tìm bài hát, ca sĩ…", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) }
                    if (songs.isEmpty()) item {
                        EmptyState(Icons.Rounded.MusicOff, "Không có bài nào", "Chuyển sang mục YouTube để hát bài trực tuyến.")
                    }
                    itemsIndexed(songs, key = { _, s -> s.mediaId }) { _, s ->
                        val has = KaraokeEngine.key(s.mediaId) in beatKeys
                        SongItem(s, vm.current?.mediaId == s.mediaId, onClick = { vm.startKaraoke(s, songs) }, onMore = { menu = s },
                            subtitle = (if (has) "✓ Beat AI • " else "") + "${s.artist} • ${formatTime(s.durationMs)}")
                    }
                }
            }
            // ===== YouTube =====
            1 -> {
                item {
                    PmSearchField(vm.karaokeQuery, { vm.karaokeQuery = it }, "Tìm bài trên YouTube để hát",
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), onSearch = { vm.searchKaraokeYt() })
                }
                if (vm.karaokeSearching) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp)) }
                if (!vm.karaokeSearching && vm.karaokeYt.isEmpty()) item {
                    EmptyState(Icons.Rounded.SmartDisplay, "Hát bài trực tuyến",
                        "Tìm bài trên YouTube rồi bấm Hát (giảm giọng ngay) hoặc Tạo beat AI (app tải tạm âm thanh để tách, không cần tải bài về).")
                }
                items(vm.karaokeYt, key = { "y" + it.id }) { y -> YtKaraokeRow(vm, y, "yt:${y.id}".let { KaraokeEngine.key(it) } in beatKeys) }
            }
            // ===== beat đã tạo =====
            else -> {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lọc giọng mạnh khi tạo beat", style = MaterialTheme.typography.bodyLarge)
                            Text("Bớt giọng còn sót, nhạc nền có thể hơi khô. Beat cũ cần \"Tạo lại\" để áp dụng.",
                                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = vm.beatStrong, onCheckedChange = { vm.setBeatStrongPref(it) })
                    }
                }
                if (vm.beatList.isEmpty()) item {
                    EmptyState(Icons.Rounded.AutoAwesome, "Chưa có beat nào", "Chọn một bài ở mục Trên máy hoặc YouTube, bấm ⋮ hoặc Tạo beat AI.")
                } else item {
                    val (n, size) = vm.beatStats()
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$n beat • ${formatSize(size)}", color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(onClick = { confirmAll = true }) { Text("Xóa tất cả", color = cs.error) }
                    }
                }
                items(vm.beatList, key = { it.file.name }) { b ->
                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).tvRemember().clickable { vm.playBeat(b) }.padding(start = 20.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(AccentBrush), contentAlignment = Alignment.Center) {
                            if (b.ytId != null) AsyncImage("https://i.ytimg.com/vi/${b.ytId}/mqdefault.jpg", null,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Icon(Icons.Rounded.Mic, null, tint = PmOnAccent)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text((if (b.ytId != null) "YouTube • " else "Trên máy • ") + (b.artist.ifBlank { "" }) + " • " + formatSize(b.file.length()),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        }
                        IconButton(onClick = { vm.playBeat(b) }, modifier = Modifier.tvRemember()) { Icon(Icons.Rounded.Mic, "Hát", tint = cs.primary) }
                        Box {
                            var more by remember { mutableStateOf(false) }
                            IconButton(onClick = { more = true }) { Icon(Icons.Rounded.MoreVert, "Tùy chọn beat") }
                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                DropdownMenuItem(text = { Text("Lưu vào thư mục Nhạc") }, leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                                    onClick = { more = false; vm.exportBeat(b) })
                                DropdownMenuItem(text = { Text("Tạo lại beat") }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                    enabled = vm.karaokeTitle == null, onClick = { more = false; vm.recreateBeat(b) })
                            }
                        }
                        IconButton(onClick = { confirmDel = b }) { Icon(Icons.Rounded.DeleteOutline, "Xóa beat", tint = cs.error) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    menu?.let { s ->
        val has = KaraokeEngine.key(s.mediaId) in beatKeys
        PmSheet({ menu = null }) {
            Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            SheetAction(Icons.Rounded.Mic, if (has) "Hát với beat AI" else "Hát ngay (giảm giọng)") { vm.startKaraoke(s, songs); menu = null }
            if (!has) SheetAction(Icons.Rounded.AutoAwesome, "Tạo beat AI cho bài này") { vm.createBeat(s); menu = null }
            if (has) {
                SheetAction(Icons.Rounded.Refresh, "Tạo lại beat AI") { vm.createBeat(s); menu = null }
                SheetAction(Icons.Rounded.DeleteOutline, "Xóa beat AI", danger = true) { vm.deleteBeatOf(s.mediaId); menu = null }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmAll) ConfirmDialog("Xóa tất cả ${vm.beatList.size} beat?", "Muốn hát lại bằng beat phải tách giọng lại từng bài. Bài gốc vẫn giữ nguyên.",
        "Xóa tất cả", { confirmAll = false }) { vm.deleteAllBeats() }
    confirmDel?.let { b ->
        AlertDialog(
            onDismissRequest = { confirmDel = null },
            title = { Text("Xóa beat này?") },
            text = { Text("\"${b.title}\" — chỉ xóa bản beat, bài gốc vẫn giữ nguyên.") },
            confirmButton = { TextButton(onClick = { vm.deleteBeat(b); confirmDel = null }) { Text("Xóa", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDel = null }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun YtKaraokeRow(vm: PlayerVM, item: YtItem, hasBeat: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(item.thumbnail, null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(cs.surfaceVariant))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text("${item.channel} • ${formatTime(item.durationSec * 1000)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.startKaraokeYt(item) }, contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(32.dp).tvRemember()) {
                    Icon(Icons.Rounded.Mic, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                    Text(if (hasBeat) "Hát (beat)" else "Hát", style = MaterialTheme.typography.labelMedium)
                }
                if (!hasBeat) FilledTonalButton(
                    onClick = { vm.createBeatYt(item) }, enabled = vm.karaokeTitle == null,
                    contentPadding = PaddingValues(horizontal = 12.dp), modifier = Modifier.height(32.dp)
                ) { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Tạo beat", style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}
