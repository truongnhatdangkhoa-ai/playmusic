package com.playmusic.app.ui.library

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

val LibTabs = listOf("Bài hát", "Playlist", "Đã tải", "Yêu thích", "Lịch sử")

/** Ảnh bìa playlist: ghép 4 ảnh bìa đầu tiên */
@Composable
fun PlaylistCover(vm: PlayerVM, playlist: Playlist, modifier: Modifier) {
    CollageCover(vm.songsOf(playlist), modifier, Icons.Rounded.QueueMusic)
}

@Composable
fun CollageCover(songs: List<Song>, modifier: Modifier, icon: ImageVector) {
    val s = songs.take(4)
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        when {
            s.isEmpty() -> Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            s.size < 4 -> SongArt(s[0].uri, null, Modifier.fillMaxSize(), 0.dp)
            else -> Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f)) {
                    for (c in 0..1) SongArt(s[r * 2 + c].uri, null, Modifier.weight(1f).fillMaxSize(), 0.dp)
                }
            }
        }
    }
}

/** Menu thao tác một bài (dùng chung cho mọi danh sách) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsSheet(vm: PlayerVM, song: Song, playlist: Playlist? = null, onDismiss: () -> Unit) {
    var addTo by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    if (addTo) { AddToPlaylistDialog(vm, song) { addTo = false; onDismiss() }; return }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false; onDismiss() },
            title = { Text("Xóa bài này khỏi máy?") },
            text = { Text("\"${song.title}\" sẽ bị xóa hẳn khỏi bộ nhớ máy, không khôi phục được. Android có thể hỏi xác nhận thêm một lần.") },
            confirmButton = { TextButton(onClick = { vm.deleteSongs(listOf(song)); onDismiss() }) { Text("Xóa", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false; onDismiss() }) { Text("Hủy") } }
        )
        return
    }
    val fav = vm.isFavorite(song.mediaId)
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SongArt(song.uri, null, Modifier.size(56.dp), 12.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${song.artist} • ${formatTime(song.durationMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${song.folder} • ${formatSize(song.sizeBytes)} • nghe ${vm.playCount(song.mediaId)} lần",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SheetAction(Icons.Rounded.PlaylistPlay, "Phát tiếp theo") { vm.playNextSong(song); onDismiss() }
        SheetAction(Icons.Rounded.QueueMusic, "Thêm vào hàng đợi") { vm.addToQueue(song); onDismiss() }
        SheetAction(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (fav) "Bỏ khỏi Yêu thích" else "Thêm vào Yêu thích") { vm.toggleFavorite(song.mediaId); onDismiss() }
        SheetAction(Icons.Rounded.PlaylistAdd, "Thêm vào playlist") { addTo = true }
        if (playlist != null) SheetAction(Icons.Rounded.RemoveCircleOutline, "Xóa khỏi playlist \"${playlist.name}\"") {
            vm.removeFromPlaylist(playlist.id, song.mediaId); onDismiss()
        }
        SheetAction(Icons.Rounded.DeleteOutline, "Xóa khỏi máy", danger = true) { confirm = true }
        Spacer(Modifier.height(24.dp))
    }
}

/** Nút Phát theo thứ tự / Ngẫu nhiên */
@Composable
fun PlayButtons(enabled: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onPlay, enabled = enabled, modifier = Modifier.weight(1f).height(46.dp)) {
            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Phát tất cả")
        }
        FilledTonalButton(onClick = onShuffle, enabled = enabled, modifier = Modifier.weight(1f).height(46.dp)) {
            Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Ngẫu nhiên")
        }
    }
}

@Composable
fun LibraryScreen(vm: PlayerVM, granted: Boolean, onGrant: () -> Unit) {
    val sub = vm.libSub
    if (sub != null) {
        BackHandler { vm.libSub = null }
        when {
            sub.startsWith("pl:") -> {
                val p = vm.playlists.firstOrNull { it.id == sub.removePrefix("pl:") }
                if (p == null) SideEffect { vm.libSub = null } else PlaylistDetail(vm, p) { vm.libSub = null }
            }
            sub == "smart:recent" -> SmartList(vm, "Nghe gần đây", vm.recentSongs) { vm.libSub = null }
            sub == "smart:most" -> SmartList(vm, "Nghe nhiều nhất", vm.mostPlayed(), showCounts = true) { vm.libSub = null }
            sub == "smart:new" -> SmartList(vm, "Mới thêm", vm.newlyAdded()) { vm.libSub = null }
            sub == "smart:mix" -> SmartList(vm, "Smart Mix", remember { vm.smartMixLocal() }) { vm.libSub = null }
            else -> SideEffect { vm.libSub = null }
        }
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    var sortMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PmTopBar("Thư viện") {
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.Rounded.Sort, "Sắp xếp") }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    Text("Sắp xếp theo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    SongSort.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.label) },
                            onClick = { vm.updateSort(s); sortMenu = false },
                            trailingIcon = { if (vm.songSort == s) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) }
                        )
                    }
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(LibTabs) { i, t ->
                FilterChip(
                    selected = vm.libTab == i, onClick = { vm.libTab = i },
                    label = { Text(t) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    border = null
                )
            }
        }
        if (!granted) {
            EmptyState(Icons.Rounded.LibraryMusic, "Cần quyền đọc nhạc", "Cho phép PlayMusic đọc nhạc trên máy để hiện thư viện.") {
                Button(onClick = onGrant) { Text("Cấp quyền") }
            }
            return@Column
        }
        PmSearchField(query, { query = it }, "Tìm trong thư viện…", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp))
        when (vm.libTab) {
            1 -> PlaylistTab(vm, query)
            4 -> HistoryTab(vm, query)
            else -> {
                val songs = remember(vm.library, vm.favorites, vm.songSort, vm.libTab, query) {
                    val base = when (vm.libTab) { 2 -> vm.library.filter { it.downloaded }; 3 -> vm.favoriteSongs; else -> vm.library }
                    vm.sorted(filterSongs(base, query))
                }
                SongsTab(vm, songs, LibTabs[vm.libTab], vm.libTab)
            }
        }
    }
}

fun filterSongs(list: List<Song>, q: String): List<Song> {
    if (q.isBlank()) return list
    val p = Taste.plain(q.trim())
    return list.filter { it.searchText.contains(p) }
}

@Composable
private fun SongsTab(vm: PlayerVM, songs: List<Song>, title: String, tab: Int) {
    var menu by remember { mutableStateOf<Song?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$title (${songs.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (tab == 2 && songs.isNotEmpty()) TextButton(onClick = { confirmAll = true }) {
                    Text("Xóa tất cả", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (songs.isEmpty()) {
            item {
                when (tab) {
                    2 -> EmptyState(Icons.Rounded.Download, "Chưa có bài đã tải", "Tìm bài ở tab YouTube và bấm Tải về để nghe offline.")
                    3 -> EmptyState(Icons.Rounded.FavoriteBorder, "Chưa có bài yêu thích", "Bấm ♡ ở trình phát hoặc trong menu ⋮ của bài.")
                    else -> EmptyState(Icons.Rounded.MusicOff, "Không có bài nào", "Không tìm thấy nhạc trên máy (hoặc thư mục đang bị ẩn trong Cài đặt).")
                }
            }
        } else {
            item { PlayButtons(true, { vm.playList(songs, 0, false, title) }, { vm.playList(songs, songs.indices.random(), true, title) }) }
        }
        itemsIndexed(songs, key = { _, s -> s.mediaId }) { i, s ->
            SongItem(s, vm.current?.mediaId == s.mediaId, onClick = { vm.playList(songs, i, source = title) }, onMore = { menu = s })
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    menu?.let { SongActionsSheet(vm, it) { menu = null } }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Xóa ${songs.size} bài đã tải?") },
            text = { Text("Các file sẽ bị xóa hẳn khỏi bộ nhớ máy, không khôi phục được.") },
            confirmButton = { TextButton(onClick = { vm.deleteSongs(songs); confirmAll = false }) { Text("Xóa", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun SmartRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(AccentBrush), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = PmOnAccent, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PlaylistTab(vm: PlayerVM, query: String) {
    var creating by remember { mutableStateOf(false) }
    val lists = vm.playlists.filter { query.isBlank() || Taste.plain(it.name).contains(Taste.plain(query)) }
    LazyColumn(Modifier.fillMaxSize()) {
        if (query.isBlank()) {
            item { Text("Playlist thông minh", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 4.dp)) }
            item { SmartRow(Icons.Rounded.AutoAwesome, "Smart Mix", "Trộn theo thói quen nghe của bạn") { vm.libSub = "smart:mix" } }
            item { SmartRow(Icons.Rounded.History, "Nghe gần đây", "${vm.recentSongs.size} bài") { vm.libSub = "smart:recent" } }
            item { SmartRow(Icons.Rounded.TrendingUp, "Nghe nhiều nhất", "${vm.mostPlayed().size} bài") { vm.libSub = "smart:most" } }
            item { SmartRow(Icons.Rounded.NewReleases, "Mới thêm", "Bài mới tải hoặc mới chép vào máy") { vm.libSub = "smart:new" } }
        }
        item { Text("Playlist của bạn", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp)) }
        item {
            Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text("Tạo playlist", style = MaterialTheme.typography.titleMedium)
            }
        }
        items(lists, key = { it.id }) { p ->
            Row(Modifier.fillMaxWidth().clickable { vm.libSub = "pl:" + p.id }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PlaylistCover(vm, p, Modifier.size(56.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Playlist • ${vm.songsOf(p).size} bài", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    if (creating) NameDialog("Playlist mới", "", "Tạo", { vm.createPlaylist(it); creating = false }, { creating = false })
}

fun dayLabel(t: Long): String {
    val c = Calendar.getInstance()
    val today = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    c.add(Calendar.DAY_OF_YEAR, -1)
    val yest = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    c.timeInMillis = t
    val d = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    return when (d) { today -> "Hôm nay"; yest -> "Hôm qua"; else -> SimpleDateFormat("EEEE, dd/MM/yyyy", Locale("vi")).format(t).replaceFirstChar { it.uppercase() } }
}

@Composable
private fun HistoryTab(vm: PlayerVM, query: String) {
    var menu by remember { mutableStateOf<Song?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val entries = remember(vm.library, vm.statsVersion, query) {
        vm.historyEntries().filter { (s, _) -> query.isBlank() || filterSongs(listOf(s), query).isNotEmpty() }
    }
    val days = remember(entries) { entries.map { dayLabel(it.second) } }
    val fmt = remember { SimpleDateFormat("HH:mm", Locale("vi")) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Lịch sử nghe (${entries.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (entries.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Xóa lịch sử") }
            }
        }
        if (entries.isEmpty()) item { EmptyState(Icons.Rounded.History, "Chưa có lịch sử", "Bài nghe từ 30 giây trở lên sẽ được ghi lại ở đây.") }
        var lastDay = ""
        entries.forEachIndexed { i, (s, t) ->
            val day = days[i]
            if (day != lastDay) {
                lastDay = day
                item(key = "d_$i") {
                    Text(day, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp))
                }
            }
            item(key = "h_$i") {
                SongItem(s, vm.current?.mediaId == s.mediaId,
                    onClick = { val l = entries.map { it.first }.distinctBy { it.mediaId }; vm.playList(l, l.indexOfFirst { it.mediaId == s.mediaId }.coerceAtLeast(0), source = "Lịch sử nghe") },
                    onMore = { menu = s }, subtitle = "${s.artist} • ${fmt.format(t)}")
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    menu?.let { SongActionsSheet(vm, it) { menu = null } }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Xóa lịch sử nghe?") },
        text = { Text("Chỉ xóa lịch sử, số lần nghe và nhạc vẫn giữ nguyên.") },
        confirmButton = { TextButton(onClick = { vm.clearPlayHistory(); confirm = false }) { Text("Xóa") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Hủy") } }
    )
}

/** Danh sách thông minh: Nghe gần đây / Nghe nhiều nhất / Mới thêm / Smart Mix */
@Composable
fun SmartList(vm: PlayerVM, title: String, songs: List<Song>, showCounts: Boolean = false, onBack: () -> Unit) {
    var menu by remember { mutableStateOf<Song?>(null) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { PmTopBar(title, "${songs.size} bài", onBack = onBack) }
        if (songs.isEmpty()) item {
            EmptyState(Icons.Rounded.AutoAwesome, "Chưa có dữ liệu", "Danh sách sẽ tự đầy lên khi bạn nghe nhạc.")
        } else item { PlayButtons(true, { vm.playList(songs, 0, false, title) }, { vm.playList(songs, songs.indices.random(), true, title) }) }
        itemsIndexed(songs, key = { _, s -> s.mediaId }) { i, s ->
            SongItem(s, vm.current?.mediaId == s.mediaId, onClick = { vm.playList(songs, i, source = title) }, onMore = { menu = s },
                subtitle = if (showCounts) "${s.artist} • ${vm.playCount(s.mediaId)} lượt nghe" else null,
                leading = if (showCounts) ({
                    Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = if (i < 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(22.dp))
                }) else null)
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    menu?.let { SongActionsSheet(vm, it) { menu = null } }
}

@Composable
private fun PlaylistDetail(vm: PlayerVM, playlist: Playlist, onBack: () -> Unit) {
    val songs = vm.songsOf(playlist)
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Song?>(null) }
    if (picking) { SongPicker(vm, playlist, onDone = { picking = false }); return }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PmTopBar("", onBack = onBack) {
                IconButton(onClick = { renaming = true }) { Icon(Icons.Rounded.Edit, "Đổi tên") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.DeleteOutline, "Xóa playlist") }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                PlaylistCover(vm, playlist, Modifier.size(180.dp))
                Text(playlist.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 14.dp, start = 20.dp, end = 20.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${songs.size} bài • ${formatTime(songs.sumOf { it.durationMs })}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { PlayButtons(songs.isNotEmpty(), { vm.playList(songs, 0, false, playlist.name) }, { vm.playList(songs, songs.indices.random(), true, playlist.name) }) }
        item {
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Icon(Icons.Rounded.PlaylistAdd, null); Spacer(Modifier.width(8.dp)); Text("Thêm bài")
            }
        }
        if (songs.isEmpty()) item { EmptyState(Icons.Rounded.QueueMusic, "Playlist trống", "Bấm \"Thêm bài\" để chọn nhiều bài cùng lúc.") }
        itemsIndexed(songs, key = { _, s -> s.mediaId }) { i, s ->
            SongItem(s, vm.current?.mediaId == s.mediaId, onClick = { vm.playList(songs, i, source = playlist.name) }, onMore = { menu = s })
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    menu?.let { SongActionsSheet(vm, it, playlist) { menu = null } }
    if (renaming) NameDialog("Đổi tên playlist", playlist.name, "Lưu", { vm.renamePlaylist(playlist.id, it); renaming = false }, { renaming = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Xóa playlist?") },
        text = { Text("Chỉ xóa danh sách \"${playlist.name}\", các bài nhạc vẫn còn trên máy.") },
        confirmButton = { TextButton(onClick = { vm.deletePlaylist(playlist.id); confirmDelete = false; onBack() }) { Text("Xóa") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Hủy") } }
    )
}

@Composable
fun NameDialog(title: String, initial: String, confirmText: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text("Tên playlist") }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
fun AddToPlaylistDialog(vm: PlayerVM, song: Song, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog(
            title = "Playlist mới", initial = "", confirmText = "Tạo và thêm",
            onConfirm = { vm.createPlaylist(it, song.mediaId); onDismiss() },
            onDismiss = { creating = false }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm vào playlist") },
        text = {
            Column {
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                vm.playlists.forEach { p ->
                    Text(
                        "${p.name} (${p.songIds.size})",
                        Modifier.fillMaxWidth().clickable { vm.addToPlaylist(p.id, song.mediaId); onDismiss() }.padding(vertical = 12.dp)
                    )
                }
                Text(
                    "+ Tạo playlist mới",
                    Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

@Composable
private fun SongPicker(vm: PlayerVM, playlist: Playlist, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    var filter by rememberSaveable { mutableStateOf("") }
    var onlyDownloaded by rememberSaveable { mutableStateOf(false) }
    val selected = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val candidates = remember(vm.library, playlist.songIds, onlyDownloaded, filter) {
        val existing = playlist.songIds.toSet()
        filterSongs(vm.library.filter { it.mediaId !in existing && (!onlyDownloaded || it.downloaded) }, filter)
    }
    val allSelected = candidates.isNotEmpty() && candidates.all { it.mediaId in selected }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.Rounded.Close, "Đóng") }
            Column(Modifier.weight(1f)) {
                Text("Thêm vào \"${playlist.name}\"", style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Đã chọn ${selected.size} bài", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    vm.addManyToPlaylist(playlist.id, vm.library.map { it.mediaId }.filter { it in selected })
                    onDone()
                },
                enabled = selected.isNotEmpty()
            ) { Text("Thêm (${selected.size})") }
        }
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, singleLine = true,
            placeholder = { Text("Lọc theo tên bài, nghệ sĩ") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !onlyDownloaded, onClick = { onlyDownloaded = false }, label = { Text("Tất cả") })
            FilterChip(selected = onlyDownloaded, onClick = { onlyDownloaded = true }, label = { Text("Đã tải") })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                if (allSelected) selected.removeAll(candidates.map { it.mediaId }.toSet())
                else candidates.forEach { if (it.mediaId !in selected) selected.add(it.mediaId) }
            }, enabled = candidates.isNotEmpty()) { Text(if (allSelected) "Bỏ chọn" else "Chọn tất cả") }
        }
        if (candidates.isEmpty()) {
            Text("Không còn bài nào để thêm.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(candidates, key = { it.mediaId }) { s ->
                val checked = s.mediaId in selected
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { if (checked) selected.remove(s.mediaId) else selected.add(s.mediaId) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = checked,
                        onCheckedChange = { if (it) selected.add(s.mediaId) else selected.remove(s.mediaId) }
                    )
                    SongArt(s.uri, null, Modifier.size(46.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("${s.artist} · ${formatTime(s.durationMs)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
