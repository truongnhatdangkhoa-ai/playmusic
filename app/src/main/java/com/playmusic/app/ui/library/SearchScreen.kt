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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Tìm kiếm toàn bộ thư viện: bài hát (tên, ca sĩ, album, thư mục), playlist, và chuyển sang YouTube */
@Composable
fun GlobalSearchScreen(vm: PlayerVM, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var q by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Song?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { focus.requestFocus() } catch (_: Exception) {} }
    val p = Taste.plain(q.trim())
    val songs = remember(vm.library, p) {
        if (p.isEmpty()) emptyList() else {
            val folders = HashMap<String, Boolean>() // nhiều bài chung một thư mục: chỉ so tên thư mục một lần
            vm.library.filter { s -> s.searchText.contains(p) || folders.getOrPut(s.folder) { Taste.plain(s.folder).contains(p) } }.take(100)
        }
    }
    val lists = if (p.isEmpty()) emptyList() else vm.playlists.filter { Taste.plain(it.name).contains(p) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.ArrowBack, "Quay lại") }
            PmSearchField(q, { q = it }, "Tìm bài hát, ca sĩ, album, thư mục…", Modifier.weight(1f).focusRequester(focus))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (p.isEmpty()) {
                item { EmptyState(Icons.Rounded.Search, "Tìm trong thư viện", "Gõ tên bài, ca sĩ, album hoặc thư mục. Không thấy bài? Tìm trên YouTube.") }
            } else {
                if (lists.isNotEmpty()) {
                    item { SectionHeader("Playlist") }
                    items(lists, key = { "p" + it.id }) { pl ->
                        Row(Modifier.fillMaxWidth().clickable { onClose(); vm.openLibrary(1, "pl:" + pl.id) }.padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            PlaylistCover(vm, pl, Modifier.size(52.dp))
                            Spacer(Modifier.width(14.dp))
                            Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                item { SectionHeader("Bài hát (${songs.size})") }
                itemsIndexed(songs, key = { _, s -> s.mediaId }) { i, s ->
                    SongItem(s, vm.current?.mediaId == s.mediaId, onClick = { vm.playList(songs, i, source = "Tìm kiếm") }, onMore = { menu = s })
                }
                item {
                    ListItem(
                        headlineContent = { Text("Tìm \"$q\" trên YouTube") },
                        leadingContent = { Icon(Icons.Rounded.SmartDisplay, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable {
                            onClose(); vm.mainTab = TAB_YOUTUBE; vm.onQueryChange(q); vm.search()
                        }.padding(horizontal = 8.dp),
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    menu?.let { SongActionsSheet(vm, it) { menu = null } }
}
