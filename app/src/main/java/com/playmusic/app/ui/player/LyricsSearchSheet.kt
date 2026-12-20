package com.playmusic.app.ui.player

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Tìm lời thủ công: sửa từ khóa, chọn kết quả LRCLIB, hoặc lấy phụ đề YouTube. Lựa chọn được nhớ cho bài này. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSearchSheet(vm: PlayerVM, onDismiss: () -> Unit) {
    val md = vm.current?.mediaMetadata
    val initial = remember(vm.current?.mediaId) {
        val c = Lyrics.candidates(md?.title?.toString() ?: "", md?.artist?.toString() ?: "").firstOrNull()
        if (c != null) "${c.second} ${c.first}".trim() else (md?.title?.toString() ?: "")
    }
    var q by remember(initial) { mutableStateOf(initial) }
    LaunchedEffect(initial) { if (initial.isNotBlank()) vm.searchLyricsManual(initial) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Tìm lời bài hát", style = MaterialTheme.typography.titleLarge)
            Text("Sửa tên bài / ca sĩ cho đúng rồi tìm. Chọn một kết quả, app sẽ nhớ cho bài này.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            PmSearchField(q, { q = it }, "Tên bài và ca sĩ", Modifier.fillMaxWidth().padding(vertical = 10.dp),
                onSearch = { vm.searchLyricsManual(q) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.searchLyricsManual(q) }, enabled = q.isNotBlank()) { Text("Tìm") }
                if (vm.currentYtId() != null) OutlinedButton(onClick = { vm.useYoutubeCaptions(); onDismiss() }) {
                    Icon(Icons.Rounded.Subtitles, null); Spacer(Modifier.width(6.dp)); Text("Dùng phụ đề YouTube")
                }
            }
        }
        if (vm.lyricSearching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            if (!vm.lyricSearching && vm.lyricCandidates.isEmpty()) item {
                Text("Chưa có kết quả. Thử bỏ bớt chữ (chỉ để tên bài) hoặc viết không dấu.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
            items(vm.lyricCandidates) { c ->
                Row(Modifier.fillMaxWidth().clickable { vm.chooseLyrics(c); onDismiss() }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (c.synced) Icons.Rounded.Lyrics else Icons.Rounded.Notes, null,
                        tint = if (c.synced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("${c.artist} • ${formatTime(c.durationSec * 1000L)} • " + if (c.synced) "chạy theo nhạc" else "không đồng bộ",
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
