package com.playmusic.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun SongRow(song: Song, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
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
    }
}

@Composable
fun LibraryScreen(vm: PlayerVM, granted: Boolean, onGrant: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val downloaded = vm.library.filter { it.downloaded }
    val list = if (tab == 0) vm.library else downloaded
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Thư viện", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp))
        if (!granted) {
            Column(Modifier.padding(16.dp)) {
                Text("Cho phép đọc nhạc trên máy để hiện thư viện.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onGrant) { Text("Cấp quyền") }
            }
        } else {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Tất cả (${vm.library.size})") })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Đã tải (${downloaded.size})") })
            }
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { vm.playList(list, 0, shuffleMode = false) },
                    enabled = list.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Theo thứ tự")
                }
                OutlinedButton(
                    onClick = { vm.playList(list, list.indices.random(), shuffleMode = true) },
                    enabled = list.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Shuffle, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Ngẫu nhiên")
                }
            }
            if (list.isEmpty()) {
                Text(
                    if (tab == 0) "Chưa có bài nhạc nào trên máy." else "Chưa tải bài nào từ YouTube.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list, key = { _, s -> s.mediaId }) { i, s ->
                    SongRow(s, isCurrent = vm.current?.mediaId == s.mediaId) { vm.playList(list, i) }
                }
            }
        }
    }
}

@Composable
fun YouTubeScreen(vm: PlayerVM) {
    val ready by YouTube.ready.collectAsState()
    val initError by YouTube.initError.collectAsState()
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("YouTube", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp))
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = { vm.query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Tìm bài hát hoặc dán link YouTube") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                trailingIcon = {
                    if (vm.query.isNotEmpty()) {
                        IconButton(onClick = { vm.query = "" }) { Icon(Icons.Rounded.Close, "Xóa") }
                    }
                },
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { vm.search() },
                modifier = Modifier.size(52.dp).clip(CircleShape).background(WarmBrush)
            ) { Icon(Icons.Rounded.Search, "Tìm", tint = androidx.compose.ui.graphics.Color.Black) }
        }
        if (!ready) {
            Text(
                initError ?: "Đang chuẩn bị công cụ tải (lần đầu có thể mất vài giây)…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        if (vm.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        vm.searchError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(vm.results, key = { _, r -> r.id }) { _, item -> YtRow(vm, item) }
        }
    }
}

@Composable
private fun YtRow(vm: PlayerVM, item: YtItem) {
    val progress = vm.downloads[item.id]
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(104.dp).height(58.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${item.channel} · ${formatTime(item.durationSec * 1000)}",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (vm.loadingStream == item.id) {
            CircularProgressIndicator(Modifier.size(24.dp).padding(2.dp), strokeWidth = 2.dp)
        } else {
            IconButton(onClick = { vm.playYoutube(item) }) {
                Icon(Icons.Rounded.PlayArrow, "Nghe thử", tint = MaterialTheme.colorScheme.secondary)
            }
        }
        when {
            progress == null -> IconButton(onClick = { vm.download(item) }) {
                Icon(Icons.Rounded.Download, "Tải về", tint = MaterialTheme.colorScheme.primary)
            }
            progress < 0f -> Icon(Icons.Rounded.DownloadDone, "Đã tải", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(12.dp))
            else -> CircularProgressIndicator(
                progress = { (progress / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp
            )
        }
    }
}

@Composable
fun SettingsScreen(vm: PlayerVM) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(72.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                ScreenTitle("PlayMusic")
                Text("Phiên bản ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingCard("Cập nhật ứng dụng", "App kiểm tra bản mới trên GitHub mỗi lần mở. Bấm để kiểm tra ngay.") {
            Button(onClick = { vm.checkUpdate(silent = false) }, enabled = !vm.checkingUpdate) {
                Icon(Icons.Rounded.SystemUpdate, null)
                Spacer(Modifier.width(8.dp))
                Text(if (vm.checkingUpdate) "Đang kiểm tra…" else "Kiểm tra cập nhật")
            }
        }
        SettingCard("Công cụ tải (yt-dlp)", "Khi YouTube đổi cách phát, tìm kiếm hoặc tải có thể lỗi. Bấm cập nhật để sửa, không cần cài lại app.") {
            Button(onClick = { vm.updateYtdlp() }, enabled = !vm.updatingYtdlp) {
                Icon(Icons.Rounded.Refresh, null)
                Spacer(Modifier.width(8.dp))
                Text(if (vm.updatingYtdlp) "Đang cập nhật…" else "Cập nhật yt-dlp")
            }
        }
        SettingCard("Nơi lưu bài tải", "Music/PlayMusic trong bộ nhớ máy. Bài tải về tự vào thư viện và nghe được offline.") {}
    }
}

@Composable
private fun SettingCard(title: String, desc: String, action: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        action()
    }
}
