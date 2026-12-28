package com.playmusic.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playmusic.app.data.local.Taste
import com.playmusic.app.ui.theme.AppStyles
import com.playmusic.app.ui.theme.AppTheme
import kotlinx.coroutines.launch
import java.io.File
import javax.swing.JFileChooser

// ===================== Trang chủ =====================
@Composable
fun HomeScreen(app: App) {
    LaunchedEffect(Unit) { app.loadHome() }
    val hour = remember { java.time.LocalTime.now().hour }
    ScrollList(Modifier.fillMaxSize()) {
        item { Heading(when (hour) { in 4..10 -> "Chào buổi sáng"; in 11..17 -> "Chào buổi chiều"; else -> "Chào buổi tối" }, "Hôm nay nghe gì?") }
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Tile("Phát ngẫu nhiên", "${app.songs.size} bài trên máy", Icons.Rounded.Shuffle, Modifier.weight(1f)) {
                    if (app.songs.isEmpty()) app.tab = Tab.LIBRARY else { if (!app.shuffle) app.toggleShuffle(); app.play(app.songs, app.songs.indices.random()) }
                }
                Tile("Yêu thích", "${app.favorites.size} bài", Icons.Rounded.Favorite, Modifier.weight(1f)) { if (app.favorites.isEmpty()) app.say("Chưa có bài yêu thích") else app.play(app.favorites, 0) }
                Tile("Hát karaoke", if (app.beatList.isEmpty()) "Tách giọng bất kỳ bài nào" else "${app.beatList.size} beat đã tạo", Icons.Rounded.Mic, Modifier.weight(1f)) { app.tab = Tab.KARAOKE }
            }
        }
        if (app.recent.isNotEmpty()) shelf(app, "Nghe gần đây", app.recent.take(20))
        app.reco.forEach { r -> shelf(app, r.title, r.items.map(Track::of)) }
        if (app.popular.isNotEmpty()) shelf(app, "Đang thịnh hành", app.popular.map(Track::of))
        if (app.loadingHome) item { Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
        else if (app.popular.isEmpty() && app.recent.isEmpty()) item { Empty(Icons.Rounded.WifiOff, "Chưa tải được nhạc trên mạng", "Kiểm tra kết nối rồi thử lại. Nhạc trên máy vẫn nghe bình thường.") { FilledTonalButton({ app.loadHome(true) }) { Text("Thử lại") } } }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.shelf(app: App, title: String, list: List<Track>) = item(title) {
    val st = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            Ico(Icons.AutoMirrored.Rounded.ArrowBack, "Lùi", 18.dp, enabled = st.canScrollBackward) { scope.launch { st.animateScrollToItem((st.firstVisibleItemIndex - 4).coerceAtLeast(0)) } }
            Ico(Icons.AutoMirrored.Rounded.ArrowForward, "Tiếp", 18.dp, enabled = st.canScrollForward) { scope.launch { st.animateScrollToItem((st.firstVisibleItemIndex + 4).coerceAtMost(list.lastIndex)) } }
        }
        LazyRow(state = st, horizontalArrangement = Arrangement.spacedBy(8.dp)) { itemsIndexed(list, key = { _, t -> t.id }) { i, t -> VideoCard(app, t) { app.play(list, i) } } }
    }
}

@Composable
private fun Tile(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.clip(MaterialTheme.shapes.medium).background(Brush.horizontalGradient(listOf(cs.primary.copy(alpha = 0.28f), cs.surfaceVariant))).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(30.dp), tint = cs.primary)
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ===================== YouTube =====================
@Composable
fun YouTubeScreen(app: App) {
    LaunchedEffect(Unit) { app.loadHome() }
    Column(Modifier.fillMaxSize()) {
        Heading("YouTube")
        Field(app.query, { app.onQuery(it) }, "Tìm bài hát, ca sĩ hoặc dán link YouTube", Modifier.fillMaxWidth().widthIn(max = 760.dp)) { app.search() }
        if (app.suggestions.isNotEmpty()) FlowChips(app.suggestions, Icons.Rounded.Search) { app.search(it) }
        Spacer(Modifier.height(10.dp))
        if (app.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        app.searchError?.let { Empty(Icons.Rounded.SearchOff, "Chưa có kết quả", it) { FilledTonalButton({ app.search() }) { Text("Tìm lại") } } }
        val list = remember(app.results, app.popular) { app.results.ifEmpty { app.popular }.map(Track::of) }
        ScrollList(Modifier.weight(1f)) {
            if (app.query.isBlank() && app.results.isEmpty()) {
                if (app.history.isNotEmpty()) item {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Tìm gần đây", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground); TextButton({ app.saveHistory(emptyList()) }) { Text("Xóa") } }
                    FlowChips(app.history, Icons.Rounded.History) { app.search(it) }
                }
                if (list.isNotEmpty()) item { Text("Đang thịnh hành", Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground) }
            }
            if (app.searchError == null) itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                TrackRow(app, t, { app.play(list, i) }, {
                    Ico(Icons.Rounded.SmartDisplay, "Xem video", 22.dp) { app.openVideo(t, list) }
                    Ico(Icons.Rounded.Mic, "Hát karaoke", 22.dp) { app.openKaraoke(t) }
                    if (app.isDownloaded(t)) Icon(Icons.Rounded.DownloadDone, "Đã tải", Modifier.padding(9.dp).size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    else Ico(Icons.Rounded.Download, "Tải về máy", 22.dp, enabled = t.ytId !in app.downloads) { app.download(t) }
                })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(list: List<String>, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: (String) -> Unit) =
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { s -> AssistChip({ onClick(s) }, { Text(s, maxLines = 1) }, leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) }) }
    }

// ===================== Thư viện =====================
private enum class Lib(val label: String) { SONGS("Bài hát"), PLAYLISTS("Playlist"), FAVORITES("Yêu thích"), RECENT("Nghe gần đây") }
private enum class Sort(val label: String) { TITLE("Tên bài"), ARTIST("Ca sĩ"), DURATION("Thời lượng"), NEW("Mới thêm") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(app: App) {
    var sub by remember { mutableStateOf(Lib.SONGS) }
    var q by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(Sort.TITLE) }
    var sorting by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    val open = app.playlists.firstOrNull { it.id == openId }
    if (creating) AskName("Tạo playlist mới", ok = "Tạo", onDismiss = { creating = false }) { app.createPlaylist(it) }
    if (open != null) { PlaylistView(app, open) { openId = null }; return }

    Column(Modifier.fillMaxSize()) {
        Heading("Thư viện") {
            if (app.scanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            Ico(Icons.Rounded.Refresh, "Quét lại nhạc trên máy", enabled = !app.scanning) { app.rescan() }
            Ico(Icons.Rounded.CreateNewFolder, "Thêm thư mục nhạc") { pickFolder()?.let { app.updateFolders(app.folders + it) } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Lib.entries.forEach { l -> FilterChip(sub == l, { sub = l }, { Text(l.label) }) }
            Spacer(Modifier.weight(1f))
            if (sub != Lib.PLAYLISTS) Field(q, { q = it }, "Tìm trong thư viện", Modifier.width(300.dp))
            if (sub == Lib.SONGS) Box {
                Ico(Icons.Rounded.SwapVert, "Sắp xếp: ${sort.label}") { sorting = true }
                DropdownMenu(sorting, { sorting = false }) { Sort.entries.forEach { s -> DropdownMenuItem({ Text(s.label) }, { sort = s; sorting = false }, trailingIcon = { if (s == sort) Icon(Icons.Rounded.Check, null) }) } }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (sub == Lib.PLAYLISTS) {
            ScrollList(Modifier.weight(1f)) {
                item { OutlinedButton({ creating = true }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text("Playlist mới") } }
                itemsIndexed(app.playlists, key = { _, p -> p.id }) { _, p ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { openId = p.id }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(p.tracks.firstOrNull(), Modifier.size(56.dp))
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text("${p.tracks.size} bài", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Ico(Icons.Rounded.PlayArrow, "Phát playlist", enabled = p.tracks.isNotEmpty()) { app.play(p.tracks, 0) }
                    }
                }
            }
            return@Column
        }
        val base = when (sub) { Lib.SONGS -> app.songs; Lib.FAVORITES -> app.favorites; else -> app.recent }
        val list = remember(base, q, sort, sub) {
            val key = Taste.plain(q.trim())
            val f = if (key.isEmpty()) base else base.filter { it.searchText.contains(key) }
            if (sub != Lib.SONGS) f else when (sort) {
                Sort.TITLE -> f.sortedBy { Taste.plain(it.title) }
                Sort.ARTIST -> f.sortedWith(compareBy({ Taste.plain(it.artist) }, { Taste.plain(it.title) }))
                Sort.DURATION -> f.sortedBy { it.durationMs }
                Sort.NEW -> f.sortedByDescending { it.path?.let { p -> File(p).lastModified() } ?: 0 }
            }
        }
        if (list.isEmpty()) {
            if (sub == Lib.SONGS && q.isBlank()) Empty(Icons.Rounded.LibraryMusic, if (app.scanning) "Đang tìm nhạc trên máy" else "Chưa có nhạc", "App đọc nhạc trong: " + app.folders.joinToString(", ") { it.path }) {
                Button({ pickFolder()?.let { app.updateFolders(app.folders + it) } }) { Text("Chọn thư mục nhạc") }
            } else Empty(Icons.Rounded.SearchOff, "Không có bài nào", if (q.isBlank()) "Bài bạn nghe hoặc thả tim sẽ hiện ở đây." else "Thử từ khóa khác. Gõ không dấu cũng được.")
        } else ScrollList(Modifier.weight(1f)) {
            item { ListActions(app, list) }
            itemsIndexed(list, key = { _, t -> t.id }) { i, t -> TrackRow(app, t, { app.play(list, i) }) }
        }
    }
}

@Composable
private fun ListActions(app: App, list: List<Track>) = Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    Button({ if (app.shuffle) app.toggleShuffle(); app.play(list, 0) }) { Icon(Icons.Rounded.PlayArrow, null); Text("Phát tất cả") }
    FilledTonalButton({ if (!app.shuffle) app.toggleShuffle(); app.play(list, list.indices.random()) }) { Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Ngẫu nhiên") }
    Text("${list.size} bài", color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PlaylistView(app: App, p: PlaylistD, back: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (renaming) AskName("Đổi tên playlist", p.name, "Lưu", { renaming = false }) { app.renamePlaylist(p, it) }
    if (deleting) Confirm("Xóa playlist?", "\"${p.name}\" sẽ bị xóa. Các bài hát vẫn còn.", "Xóa", { deleting = false }) { app.deletePlaylist(p); back() }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ico(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại", onClick = back)
            Box(Modifier.weight(1f).padding(top = 12.dp, start = 6.dp)) { Heading(p.name) { Ico(Icons.Rounded.Edit, "Đổi tên") { renaming = true }; Ico(Icons.Rounded.Delete, "Xóa playlist") { deleting = true } } }
        }
        if (p.tracks.isEmpty()) Empty(Icons.AutoMirrored.Rounded.QueueMusic, "Playlist trống", "Bấm chuột phải vào một bài bất kỳ rồi chọn Thêm vào playlist.")
        else ScrollList(Modifier.weight(1f)) {
            item { ListActions(app, p.tracks) }
            itemsIndexed(p.tracks, key = { _, t -> t.id }) { i, t ->
                TrackRow(app, t, { app.play(p.tracks, i) }) { DropdownMenuItem({ Text("Bỏ khỏi playlist") }, { app.removeFromPlaylist(p, t) }, leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, null, Modifier.size(20.dp)) }) }
            }
        }
    }
}

fun pickFolder(): File? = JFileChooser().run {
    fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Chọn thư mục nhạc"; approveButtonText = "Chọn"
    if (showDialog(null, "Chọn") == JFileChooser.APPROVE_OPTION) selectedFile else null
}

// ===================== Karaoke =====================
@Composable
fun KaraokeTab(app: App) {
    var q by remember { mutableStateOf("") }
    var sub by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { app.refreshTakes() }
    Column(Modifier.fillMaxSize()) {
        Heading("Karaoke", "Tách giọng ca sĩ bằng AI ngay trên máy, lời chạy theo nhạc, thu âm và ghép giọng.")
        app.working?.let { w ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${w.stage}: ${w.track.title}", maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                    LinearProgressIndicator({ w.progress }, Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                TextButton({ app.cancelMakeBeat() }) { Text("Hủy") }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Trên máy", "Beat đã tạo (${app.beatList.size})", "Bản thu (${app.takes.size})").forEachIndexed { i, s -> FilterChip(sub == i, { sub = i }, { Text(s) }) }
            Spacer(Modifier.weight(1f))
            if (sub != 2) Field(q, { q = it }, if (sub == 0) "Tìm trên máy, Enter để tìm YouTube" else "Tìm beat", Modifier.width(360.dp)) { if (sub == 0 && q.isNotBlank()) { app.tab = Tab.YOUTUBE; app.search("$q karaoke") } }
        }
        Spacer(Modifier.height(12.dp))
        if (sub == 2) {
            if (app.takes.isEmpty()) Empty(Icons.Rounded.MicNone, "Chưa có bản thu", "Mở một bài karaoke rồi bấm Thu âm để hát.")
            else ScrollList(Modifier.weight(1f)) {
                itemsIndexed(app.takes, key = { _, f -> f.path }) { _, f ->
                    var ask by remember { mutableStateOf(false) }
                    if (ask) Confirm("Xóa bản thu?", f.name, "Xóa", { ask = false }) { if (app.current?.path == f.path) app.player.stop(); f.delete(); app.refreshTakes() }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { app.playFile(f) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
                        Text(f.nameWithoutExtension, Modifier.weight(1f).padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.onSurface)
                        Ico(Icons.Rounded.FolderOpen, "Mở thư mục") { openFolder(f) }
                        Ico(Icons.Rounded.Delete, "Xóa bản thu") { ask = true }
                    }
                }
            }
            return@Column
        }
        val base = if (sub == 0) app.songs else app.beatList
        val list = remember(base, q) { val k = Taste.plain(q.trim()); if (k.isEmpty()) base else base.filter { it.searchText.contains(k) } }
        if (list.isEmpty()) Empty(Icons.Rounded.Mic, if (sub == 0) "Chưa có bài trên máy" else "Chưa có beat", if (sub == 0) "Tìm bài trên YouTube rồi bấm biểu tượng micro để hát." else "Bấm Hát ở một bài, app sẽ tự tạo beat và giữ lại cho lần sau.") {
            Button({ app.tab = Tab.YOUTUBE }) { Text("Tìm trên YouTube") }
        } else ScrollList(Modifier.weight(1f)) {
            itemsIndexed(list, key = { _, t -> t.id }) { _, t ->
                TrackRow(app, t, { app.openKaraoke(t) }, {
                    if (app.hasBeat(t)) Text("Có beat", Modifier.padding(end = 10.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    FilledTonalButton({ app.openKaraoke(t) }) { Icon(Icons.Rounded.Mic, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Hát") }
                }) { if (app.hasBeat(t)) DropdownMenuItem({ Text("Xóa beat") }, { app.deleteBeat(t) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(20.dp)) }) }
            }
        }
    }
}

// ===================== Cài đặt =====================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: App, exit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    ScrollList(Modifier.fillMaxSize()) {
        item { Heading("Cài đặt") }
        item {
            Section("Phong cách") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppStyles.forEach { s ->
                        val on = AppTheme.style.id == s.id
                        Column(Modifier.width(190.dp).clip(RoundedCornerShape(14.dp)).background(s.bg).border(2.dp, if (on) cs.primary else cs.outline, RoundedCornerShape(14.dp)).clickable { app.updateStyle(s.id) }.padding(14.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(s.primary, s.secondary, s.card).forEach { Box(Modifier.size(20.dp).clip(CircleShape).background(it)) } }
                            Text(s.name, Modifier.padding(top = 10.dp), color = Color.White, style = MaterialTheme.typography.titleSmall, fontFamily = s.font)
                            Text(s.desc, color = s.textSub, style = MaterialTheme.typography.bodySmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Choice("Sáng/tối", listOf("Theo giờ", "Sáng", "Tối"), app.darkPref) { app.updateDark(it) }
            }
        }
        item {
            Section("Phát nhạc") {
                Toggle("Cân bằng âm lượng giữa các bài", "Bài thu nhỏ được nâng lên, bài quá to được hạ xuống", app.level) { app.updateLevel(it) }
                Toggle("Tự phát bài liên quan", "Hết danh sách YouTube thì phát tiếp bài tương tự", app.autoNext) { app.updateAutoNext(it) }
                val q = listOf(480, 720, 1080)
                Choice("Độ nét video", q.map { "${it}p" }, q.indexOf(app.videoHeight)) { app.updateVideoHeight(q[it]) }
            }
        }
        item {
            Section("Thư mục nhạc") {
                app.folders.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, null, tint = cs.onSurfaceVariant)
                        Text(f.path, Modifier.weight(1f).padding(horizontal = 12.dp), color = cs.onSurface)
                        if (app.folders.size > 1) Ico(Icons.Rounded.Close, "Bỏ thư mục này (không xóa nhạc)", 18.dp) { app.updateFolders(app.folders - f) }
                    }
                }
                OutlinedButton({ pickFolder()?.let { app.updateFolders(app.folders + it) } }) { Text("Thêm thư mục") }
                Text("Bài tải về và bản thu được lưu ở ${app.saveDir.path}", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            var size by remember { mutableLongStateOf(app.proxy.cacheSize()) }
            Section("Dữ liệu") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nhạc YouTube nghe tạm: ${com.playmusic.app.models.formatSize(size)} (tối đa 1 GB)", Modifier.weight(1f), color = cs.onSurface)
                    TextButton({ app.proxy.clearCache(); size = app.proxy.cacheSize() }) { Text("Xóa bộ nhớ tạm") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gợi ý học theo thói quen nghe, chỉ lưu trên máy này", Modifier.weight(1f), color = cs.onSurface)
                    TextButton({ app.resetTaste() }) { Text("Học lại từ đầu") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gặp lỗi? Chép nhật ký rồi dán gửi cho người làm app. Nhật ký chỉ có tên máy khách, tốc độ tải và lỗi gần đây.", Modifier.weight(1f), color = cs.onSurface)
                    TextButton({ Log.copy(); app.say("Đã chép nhật ký") }) { Text("Chép nhật ký lỗi") }
                }
            }
        }
        item {
            Section("Phiên bản ${Update.version}") {
                val u = app.update; val p = app.updateProgress
                when {
                    p != null -> { Text("Đang tải bản mới", color = cs.onSurface); LinearProgressIndicator({ p }, Modifier.fillMaxWidth()) }
                    u != null -> Row(verticalAlignment = Alignment.CenterVertically) { Text("Có bản ${u.version}. App sẽ tự đóng để cài rồi bạn mở lại.", Modifier.weight(1f), color = cs.onSurface); Button({ app.installUpdate(exit) }) { Text("Cập nhật") } }
                    else -> OutlinedButton({ app.checkUpdate(true) }) { Text("Kiểm tra bản mới") }
                }
            }
        }
        item {
            Section("Phím tắt") {
                Text("Dấu cách: phát hoặc dừng  •  ← →: tua 10 giây  •  Ctrl + ← →: chuyển bài  •  ↑ ↓: âm lượng  •  F11: toàn màn hình  •  Ctrl + F: tìm nhạc  •  Esc: quay lại", color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    content()
}

@Composable
private fun Toggle(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, color = MaterialTheme.colorScheme.onSurface)
        Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
    Switch(on, onChange)
}

@Composable
private fun Choice(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
    options.forEachIndexed { i, o -> FilterChip(i == selected, { onSelect(i) }, { Text(o) }) }
}
