package com.playmusic.app.ui.library

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.models.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    actionDescription: String = "",
    onAction: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongArt(song.uri, null, Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                "${song.artist} · ${formatTime(song.durationMs)}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (isCurrent) Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
        if (actionIcon != null && onAction != null) {
            IconButton(onClick = onAction) {
                Icon(actionIcon, actionDescription, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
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


/** Ảnh bìa playlist: ghép 4 ảnh bìa đầu tiên như ZingMP3. */
@Composable
fun PlaylistCover(vm: PlayerVM, playlist: Playlist, modifier: Modifier) {
    val songs = vm.songsOf(playlist).take(4)
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center) {
        when {
            songs.isEmpty() -> Icon(Icons.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            songs.size < 4 -> SongArt(songs[0].uri, null, Modifier.fillMaxSize(), 0.dp)
            else -> Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f)) {
                    for (c in 0..1) SongArt(songs[r * 2 + c].uri, null, Modifier.weight(1f).fillMaxSize(), 0.dp)
                }
            }
        }
    }
}

@Composable
private fun LibCard(icon: ImageVector, title: String, count: Int, onClick: () -> Unit) {
    Column(
        Modifier.width(132.dp).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick).padding(16.dp)
    ) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SectionTitle(text: String, onMore: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 22.dp, bottom = 10.dp)
            .then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (onMore != null) Icon(Icons.Rounded.KeyboardArrowRight, null)
    }
}

@Composable
fun LibraryScreen(vm: PlayerVM, granted: Boolean, onGrant: () -> Unit) {
    // null = trang chính; "all" | "fav" | "dl" | "recent" | "pl:<id>"
    var section by rememberSaveable { mutableStateOf<String?>(null) }
    if (!granted) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            ScreenTitle("Thư viện", Modifier.padding(top = 12.dp, bottom = 8.dp))
            Text("Cho phép đọc nhạc trên máy để hiện thư viện.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGrant) { Text("Cấp quyền") }
        }
        return
    }
    val sec = section
    when {
        sec == null -> LibraryHome(vm) { section = it }
        sec.startsWith("pl:") -> {
            val p = vm.playlists.firstOrNull { it.id == sec.removePrefix("pl:") }
            if (p == null) section = null else PlaylistDetail(vm, p) { section = null }
        }
        sec == "fav" -> SongListScreen(vm, "Yêu thích", vm.favoriteSongs, "Yêu thích", false) { section = null }
        sec == "dl" -> SongListScreen(vm, "Đã tải", vm.library.filter { it.downloaded }, "Đã tải", true) { section = null }
        sec == "recent" -> SongListScreen(vm, "Nghe gần đây", vm.recentSongs, "Nghe gần đây", false) { section = null }
        else -> SongListScreen(vm, "Bài hát trên máy", vm.library, "Thư viện", false) { section = null }
    }
}

@Composable
private fun LibraryHome(vm: PlayerVM, open: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    val recent = vm.recentSongs
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "head") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Thư viện", Modifier.weight(1f))
                IconButton(onClick = { open("all") }) { Icon(Icons.Rounded.Search, "Tìm trong máy", Modifier.size(28.dp)) }
            }
        }
        item(key = "cards") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { LibCard(Icons.Rounded.LibraryMusic, "Bài hát", vm.library.size) { open("all") } }
                item { LibCard(Icons.Rounded.FavoriteBorder, "Yêu thích", vm.favoriteSongs.size) { open("fav") } }
                item { LibCard(Icons.Rounded.Download, "Đã tải", vm.library.count { it.downloaded }) { open("dl") } }
                item { LibCard(Icons.Rounded.History, "Gần đây", recent.size) { open("recent") } }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent_t") { SectionTitle("Nghe gần đây") { open("recent") } }
            item(key = "recent") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(recent.take(15), key = { _, s -> s.mediaId }) { i, s ->
                        Column(Modifier.width(132.dp).clickable { vm.playList(recent, i, source = "Nghe gần đây") }) {
                            SongArt(s.uri, null, Modifier.size(132.dp), 14.dp)
                            Text(s.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
        item(key = "pl_t") { SectionTitle("Playlist") }
        item(key = "pl_new") {
            Row(
                Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(32.dp))
                }
                Spacer(Modifier.width(16.dp))
                Text("Tạo playlist", style = MaterialTheme.typography.titleMedium)
            }
        }
        items(vm.playlists, key = { "pl_" + it.id }) { p ->
            Row(
                Modifier.fillMaxWidth().clickable { open("pl:" + p.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistCover(vm, p, Modifier.size(64.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${vm.songsOf(p).size} bài", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }
    if (creating) {
        NameDialog("Playlist mới", "", "Tạo", { vm.createPlaylist(it); creating = false }, { creating = false })
    }
}

/** Danh sách bài (Bài hát / Yêu thích / Đã tải / Gần đây): lọc, phát, menu từng bài. */
@Composable
private fun SongListScreen(vm: PlayerVM, title: String, songs: List<Song>, source: String, allowDeleteAll: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var filter by rememberSaveable { mutableStateOf("") }
    var menuSong by remember { mutableStateOf<Song?>(null) }
    var addSong by remember { mutableStateOf<Song?>(null) }
    var confirmDelete by remember { mutableStateOf<List<Song>?>(null) }
    val list = if (filter.isBlank()) songs else songs.filter {
        it.title.contains(filter, true) || it.artist.contains(filter, true)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Quay lại") }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${songs.size} bài", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, singleLine = true,
            placeholder = { Text("Tìm theo tên bài, nghệ sĩ") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { vm.playList(list, 0, shuffleMode = false, source = title) }, enabled = list.isNotEmpty(), modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Theo thứ tự")
            }
            OutlinedButton(onClick = { vm.playList(list, list.indices.random(), shuffleMode = true, source = title) },
                enabled = list.isNotEmpty(), modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Ngẫu nhiên")
            }
        }
        if (list.isEmpty()) {
            Text(
                when (source) {
                    "Yêu thích" -> "Chưa có bài yêu thích. Bấm ♡ ở trình phát hoặc trong menu ⋮ của bài."
                    "Đã tải" -> "Chưa tải bài nào từ YouTube."
                    "Nghe gần đây" -> "Chưa nghe bài nào."
                    else -> "Không có bài nào."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (allowDeleteAll && list.isNotEmpty()) {
                item(key = "delete_all") {
                    TextButton(onClick = { confirmDelete = list }, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(Icons.Rounded.DeleteSweep, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text("Xóa tất cả bài đã tải", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            itemsIndexed(list, key = { _, s -> s.mediaId }) { i, s ->
                SongRow(
                    s, isCurrent = vm.current?.mediaId == s.mediaId,
                    actionIcon = Icons.Rounded.MoreVert, actionDescription = "Tùy chọn",
                    onAction = { menuSong = s }
                ) { vm.playList(list, i, source = title) }
            }
        }
    }
    addSong?.let { AddToPlaylistDialog(vm, it) { addSong = null } }
    menuSong?.let { s ->
        val fav = vm.isFavorite(s.mediaId)
        AlertDialog(
            onDismissRequest = { menuSong = null },
            title = { Text(s.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(if (fav) "Bỏ khỏi Yêu thích" else "Thêm vào Yêu thích",
                        Modifier.fillMaxWidth().clickable { vm.toggleFavorite(s.mediaId); menuSong = null }.padding(vertical = 12.dp))
                    Text("Thêm vào playlist",
                        Modifier.fillMaxWidth().clickable { addSong = s; menuSong = null }.padding(vertical = 12.dp))
                    Text("Xóa khỏi máy",
                        Modifier.fillMaxWidth().clickable { confirmDelete = listOf(s); menuSong = null }.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { menuSong = null }) { Text("Đóng") } }
        )
    }
    confirmDelete?.let { del ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (del.size == 1) "Xóa bài này khỏi máy?" else "Xóa ${del.size} bài?") },
            text = { Text("File nhạc sẽ bị xóa hẳn khỏi bộ nhớ máy, không khôi phục được. Android có thể hỏi xác nhận thêm một lần.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteSongs(del); confirmDelete = null }) {
                    Text("Xóa", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun PlaylistDetail(vm: PlayerVM, playlist: Playlist, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val songs = vm.songsOf(playlist)
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        SongPicker(vm, playlist, onDone = { picking = false })
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Quay lại") }
            PlaylistCover(vm, playlist, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                playlist.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge
            )
            IconButton(onClick = { renaming = true }) { Icon(Icons.Rounded.Edit, "Đổi tên") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, "Xóa playlist") }
        }
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { vm.playList(songs, 0, shuffleMode = false, source = playlist.name) },
                enabled = songs.isNotEmpty(), modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Theo thứ tự")
            }
            OutlinedButton(
                onClick = { vm.playList(songs, songs.indices.random(), shuffleMode = true, source = playlist.name) },
                enabled = songs.isNotEmpty(), modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Shuffle, null)
                Spacer(Modifier.width(6.dp))
                Text("Ngẫu nhiên")
            }
        }
        Button(
            onClick = { picking = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            Icon(Icons.Rounded.PlaylistAdd, null)
            Spacer(Modifier.width(8.dp))
            Text("Thêm nhiều bài")
        }
        if (songs.isEmpty()) {
            Text(
                "Playlist trống. Bấm \"Thêm nhiều bài\" để chọn bài từ máy.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(songs, key = { _, s -> s.mediaId }) { i, s ->
                SongRow(
                    s, isCurrent = vm.current?.mediaId == s.mediaId,
                    actionIcon = Icons.Rounded.Close, actionDescription = "Xóa khỏi playlist",
                    onAction = { vm.removeFromPlaylist(playlist.id, s.mediaId) }
                ) { vm.playList(songs, i, source = playlist.name) }
            }
        }
    }
    if (renaming) {
        NameDialog("Đổi tên playlist", playlist.name, "Lưu", { vm.renamePlaylist(playlist.id, it); renaming = false }, { renaming = false })
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Xóa playlist?") },
            text = { Text("Chỉ xóa danh sách \"${playlist.name}\", các bài nhạc vẫn còn trên máy.") },
            confirmButton = {
                TextButton(onClick = { vm.deletePlaylist(playlist.id); confirmDelete = false; onBack() }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Hủy") } }
        )
    }
}

/** Chọn nhiều bài cùng lúc để thêm vào playlist. */
@Composable
private fun SongPicker(vm: PlayerVM, playlist: Playlist, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    var filter by rememberSaveable { mutableStateOf("") }
    var onlyDownloaded by rememberSaveable { mutableStateOf(false) }
    val selected = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val existing = playlist.songIds.toSet()
    val candidates = vm.library.filter { it.mediaId !in existing }
        .filter { !onlyDownloaded || it.downloaded }
        .filter {
            filter.isBlank() || it.title.contains(filter, true) || it.artist.contains(filter, true)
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
