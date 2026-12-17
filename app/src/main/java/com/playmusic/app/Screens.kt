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
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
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
                onValueChange = { vm.onQueryChange(it) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Tìm bài hát hoặc dán link YouTube") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                trailingIcon = {
                    if (vm.query.isNotEmpty() || vm.results.isNotEmpty()) {
                        IconButton(onClick = { vm.goHome() }) { Icon(Icons.Rounded.Close, "Xóa") }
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
        if (vm.showSuggestions && vm.suggestions.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
                itemsIndexed(vm.suggestions) { _, sug ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.pickSuggestion(sug) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(16.dp))
                        Text(sug, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = { vm.onQueryChange(sug) }) {
                            Icon(Icons.Rounded.NorthWest, "Điền vào ô tìm", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        } else if (vm.results.isEmpty() && !vm.searching && vm.searchError == null) {
            YouTubeHome(vm)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(vm.results, key = { _, r -> r.id }) { _, item -> YtRow(vm, item) }
            }
        }
    }
}

@Composable
private fun YouTubeHome(vm: PlayerVM) {
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadPopular() }
    LazyColumn(Modifier.fillMaxSize()) {
        if (vm.history.isNotEmpty()) {
            item(key = "h_title") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Tìm gần đây", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { vm.clearHistory() }) { Text("Xóa hết") }
                }
            }
            item(key = "h_list") {
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(vm.history.size) { i ->
                        val h = vm.history[i]
                        androidx.compose.material3.InputChip(
                            selected = false,
                            onClick = { vm.pickSuggestion(h) },
                            label = { Text(h, maxLines = 1) },
                            leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(18.dp)) },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, "Xóa", Modifier.size(18.dp).clickable { vm.removeHistory(h) })
                            }
                        )
                    }
                }
            }
        }
        item(key = "p_title") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("Nhạc Việt thịnh hành", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.loadPopular(force = true) }, enabled = !vm.loadingPopular) {
                    Icon(Icons.Rounded.Refresh, "Tải lại")
                }
            }
        }
        if (vm.loadingPopular && vm.popular.isEmpty()) {
            item(key = "p_loading") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
        }
        itemsIndexed(vm.popular, key = { _, r -> "p_" + r.id }) { _, item -> YtRow(vm, item) }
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
            modifier = Modifier.width(96.dp).height(54.dp).clickable { vm.openVideo(item) }.clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${item.channel} · ${formatTime(item.durationSec * 1000)}",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        IconButton(onClick = { vm.openVideo(item) }) {
            Icon(Icons.Rounded.OndemandVideo, "Xem video", tint = MaterialTheme.colorScheme.tertiary)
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
        SettingCard("Giao diện", "Chọn màn hình tối hoặc sáng.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Tối" to 1, "Sáng" to 2, "Theo máy" to 0).forEach { (label, mode) ->
                    FilterChip(selected = vm.themeMode == mode, onClick = { vm.updateTheme(mode) }, label = { Text(label) })
                }
            }
        }
        SettingCard("Cập nhật ứng dụng", "App kiểm tra bản mới trên GitHub mỗi lần mở. Bản mới tải ngầm, bạn vẫn dùng app bình thường.") {
            vm.bgUpdate?.let { st ->
                if (st.done) {
                    Button(onClick = { vm.installDownloaded() }) {
                        Icon(Icons.Rounded.SystemUpdate, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Cài đặt bản ${st.version}")
                    }
                } else {
                    Text("Đang tải bản ${st.version}" + (st.progress?.let { " · ${(it * 100).toInt()}%" } ?: "…"),
                        color = MaterialTheme.colorScheme.secondary)
                    LinearProgressIndicator(
                        progress = { st.progress ?: 0f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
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
