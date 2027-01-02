package com.playmusic.app.ui.settings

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
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import com.playmusic.app.truyen.Truyen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Group(icon: ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SwitchRow(title: String, desc: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (desc != null) Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: PlayerVM) {
    val ctx = LocalContext.current
    var sheet by remember { mutableStateOf<String?>(null) }
    var showFolders by remember { mutableStateOf(false) }
    val eq by AudioFx.state.collectAsState()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.exportBackup(it) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importBackup(it) }
    }
    // nhiều TV/box không có trình chọn file hoặc trình duyệt
    fun openPicker(run: () -> Unit) = try { run() } catch (_: android.content.ActivityNotFoundException) {
        vm.status = "Máy này không có ứng dụng để mở mục này"
    }
    var confirmImport by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<String?>(null) }    // beat | history | taste

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PmTopBar("Cài đặt", onBack = if (TvMode.on) null else ({ vm.goBack() }))
        // 1. Giao diện
        Group(Icons.Rounded.Palette, "Giao diện") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Tối" to 1, "Sáng" to 2, "Theo máy" to 0).forEach { (label, mode) ->
                    FilterChip(selected = vm.themeMode == mode, enabled = AppTheme.style.scene == null, onClick = { vm.updateTheme(mode) }, label = { Text(label) })
                }
            }
            Text("Giao diện cho TV", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
            Text("Bật nếu dùng TV hoặc box với remote mà app chưa tự nhận ra.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Tự động" to 0, "Bật" to 1, "Tắt" to 2).forEach { (label, mode) ->
                    FilterChip(selected = vm.tvPref == mode, onClick = { vm.updateTvPref(mode) }, label = { Text(label) })
                }
            }
            Text("Phong cách", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
            Text("Có hình nền, font và màu riêng. Nền sáng hay tối đi theo hình.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            SceneStyles.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { st -> SceneCard(st, vm.styleId == st.id, Modifier.weight(1f)) { vm.updateStyle(st.id) } }
                }
            }
            Text("Chỉ đổi màu", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))
            (AppStyles - SceneStyles.toSet()).chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { st -> StyleCard(st, vm.styleId == st.id, Modifier.weight(1f)) { vm.updateStyle(st.id) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        // 2. Chất lượng phát nhạc
        Group(Icons.Rounded.HighQuality, "Chất lượng phát nhạc") {
            SwitchRow("Tiết kiệm dữ liệu", "Nghe YouTube bằng luồng âm thanh dung lượng thấp (bài tải về vẫn chất lượng cao nhất)",
                vm.audioLowData) { vm.updateAudioLowData(it) }
            SwitchRow("Tự phát bài liên quan", "Hết bài YouTube, tự phát bài YouTube đề xuất", vm.autoplay) { vm.updateAutoplay(it) }
            SwitchRow("Cân bằng âm lượng", "Tự chỉnh để bài to bài nhỏ nghe đều nhau", vm.levelOn) { vm.updateLevel(it) }
            Text("Chuyển bài mượt", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Text("Bài cũ nhỏ dần, bài mới lớn dần", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 2, 4, 6, 8).forEach { v ->
                    FilterChip(selected = vm.fadeSec == v, onClick = { vm.updateFade(v) }, label = { Text(if (v == 0) "Tắt" else "$v giây") })
                }
            }
            OutlinedButton(onClick = { sheet = "speed" }, modifier = Modifier.padding(top = 6.dp)) { Text("Tốc độ phát: ${speedLabel(vm.speed)}") }
            if (!TvMode.on) SwitchRow("Thu nhỏ video khi ra ngoài app", "Đang xem video mà về màn hình chính, video tiếp tục trong khung nhỏ", vm.pipOn) { vm.updatePip(it) }
            Text("Chất lượng video mặc định", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(360, 480, 720, 1080).forEach { h ->
                    FilterChip(selected = vm.videoQuality == h, onClick = { vm.changeVideoQuality(h) }, label = { Text("${h}p") })
                }
            }
            Text("Gợi ý theo gu", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
            Text(if (vm.tasteSummary.isNotBlank()) "Gu hiện tại: ${vm.tasteSummary}" else "Chưa đủ dữ liệu, hãy nghe thêm vài bài",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { ask = "taste" }) { Text("Xóa dữ liệu gợi ý") }
        }
        // 3. Tải xuống
        Group(Icons.Rounded.Download, "Cài đặt tải xuống") {
            InfoRow("Nhạc tải về", "Music/PlayMusic (M4A)")
            InfoRow("Video tải về", "Movies/PlayMusic (MP4)")
            LaunchedEffect(Unit) { vm.refreshCacheUsed() }
            Text("Nhớ tạm nhạc YouTube đã nghe", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
            Text("Nghe lại phát ngay, không tốn mạng. Đang dùng ${formatSize(vm.cacheUsed)}, đầy thì tự xóa bài lâu không nghe.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Tắt", 256 to "256 MB", 512 to "512 MB", 1024 to "1 GB", 2048 to "2 GB").forEach { (mb, l) ->
                    FilterChip(selected = vm.cacheMb == mb, onClick = { vm.updateCacheMb(mb) }, label = { Text(l) })
                }
            }
            if (vm.cacheUsed > 0) TextButton(onClick = { vm.clearCache() }) { Text("Xóa nhạc nhớ tạm") }
            Text("Bài tải về tự vào thư viện và nghe được offline. Nếu tìm kiếm hoặc tải bị lỗi do YouTube đổi, cập nhật công cụ yt-dlp:",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            OutlinedButton(onClick = { vm.updateYtdlp() }, enabled = !vm.updatingYtdlp, modifier = Modifier.padding(top = 6.dp)) {
                Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp))
                Text(if (vm.updatingYtdlp) "Đang cập nhật…" else "Cập nhật yt-dlp")
            }
        }
        // 4. Thư viện
        Group(Icons.Rounded.LibraryMusic, "Thư viện") {
            val all = vm.allSongs
            InfoRow("Bài hát hiển thị", "${vm.library.size} / ${all.size}")
            InfoRow("Tổng dung lượng nhạc", formatSize(all.sumOf { it.sizeBytes }))
            InfoRow("Nhạc đã tải từ YouTube", "${all.count { it.downloaded }} bài • ${formatSize(all.filter { it.downloaded }.sumOf { it.sizeBytes })}")
            InfoRow("Playlist / Yêu thích", "${vm.playlists.size} / ${vm.favoriteSongs.size}")
            Text("Bỏ qua bài ngắn hơn", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 30, 60).forEach { s ->
                    FilterChip(selected = vm.minDurationSec == s, onClick = { vm.updateMinDuration(s) }, label = { Text("$s giây") })
                }
            }
            Row(Modifier.fillMaxWidth().clickable { showFolders = !showFolders }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Thư mục nhạc", style = MaterialTheme.typography.bodyLarge)
                    Text("Bật/tắt thư mục hiển thị trong thư viện (ví dụ ẩn ghi âm, nhạc chuông)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Icon(if (showFolders) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            }
            if (showFolders) vm.folderInfos().forEach { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.path, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${f.count} bài • ${formatSize(f.sizeBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = !f.hidden, onCheckedChange = { vm.toggleFolderHidden(f.path) })
                }
            }
            val (beatCount, beatSize) = vm.beatStats()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Beat karaoke đã tạo", style = MaterialTheme.typography.bodyLarge)
                    Text("$beatCount bài • ${formatSize(beatSize)}" + if (KaraokeEngine.modelReady(ctx)) " • mô hình AI đã tải" else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                if (beatCount > 0) TextButton(onClick = { ask = "beat" }) { Text("Xóa beat") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                OutlinedButton(onClick = { vm.refreshLibrary(); vm.status = "Đã quét lại thư viện" }) { Text("Quét lại thư viện") }
                TextButton(onClick = { ask = "history" }) { Text("Xóa lịch sử nghe") }
            }
        }
        // 5. Equalizer
        Group(Icons.Rounded.Equalizer, "Equalizer") {
            Text(when { !eq.available -> "Chưa sẵn sàng (phát một bài để khởi động) hoặc máy không hỗ trợ"; eq.enabled -> "Đang bật"; else -> "Đang tắt" },
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { sheet = "eq" }, modifier = Modifier.padding(top = 6.dp)) { Text("Mở Equalizer") }
        }
        // 6. Hẹn giờ
        Group(Icons.Rounded.Timer, "Hẹn giờ") {
            SwitchRow("Giảm dần âm lượng", "Khi hẹn giờ theo phút, nhạc nhỏ dần trong 30 giây cuối", vm.sleepFade) { vm.updateSleepFade(it) }
            OutlinedButton(onClick = { sheet = "timer" }, modifier = Modifier.padding(top = 4.dp)) { Text(if (TvMode.on) "Đặt hẹn giờ tắt nhạc" else "Đặt hẹn giờ") }
        }
        // Truyện
        if (!TvMode.on) Group(Icons.Rounded.MenuBook, "Truyện") {
            Text("Giọng đọc, cỡ chữ, lọc quảng cáo và khôi phục tủ truyện nằm trong Cài đặt truyện.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { vm.mainTab = TAB_STORY; Truyen.settings() }) { Text("Cài đặt truyện") }
                OutlinedButton(onClick = { vm.showAmbient = true }) { Text("Nhạc nền") }
            }
        }
        // 7. Sao lưu & phục hồi
        Group(Icons.Rounded.CloudSync, "Sao lưu và phục hồi") {
            Text("Lưu playlist, yêu thích, lịch sử, số lần nghe, gu nghe nhạc và cài đặt ra một file JSON (ví dụ lưu vào Drive hoặc bộ nhớ máy).",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(onClick = {
                    openPicker { exportLauncher.launch("KyKy-saoluu-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json") }
                }) { Icon(Icons.Rounded.Upload, null); Spacer(Modifier.width(6.dp)); Text("Sao lưu") }
                OutlinedButton(onClick = { confirmImport = true }) { Icon(Icons.Rounded.Restore, null); Spacer(Modifier.width(6.dp)); Text("Phục hồi") }
            }
            if (!TvMode.on) {
                Text("Tủ truyện nặng hơn nhiều nên lưu thành một file riêng (.dtbak) trong thư mục Tải xuống. Khôi phục được cả file sao lưu của app Đọc truyện cũ.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { vm.status = "Đang sao lưu tủ truyện…"; Truyen.backup() }) { Text("Sao lưu truyện") }
                    OutlinedButton(onClick = { vm.mainTab = TAB_STORY; Truyen.settings() }) { Text("Khôi phục truyện") }
                }
            }
        }
        // 8. Cập nhật ứng dụng
        Group(Icons.Rounded.SystemUpdate, "Cập nhật ứng dụng") {
            Text("App kiểm tra bản mới trên GitHub mỗi lần mở. Bản mới tải ngầm, bạn vẫn dùng app bình thường.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            vm.bgUpdate?.let { st ->
                if (st.done) Button(onClick = { vm.installDownloaded() }, modifier = Modifier.padding(top = 8.dp)) { Text("Cài đặt bản ${st.version}") }
                else {
                    Text("Đang tải bản ${st.version}" + (st.progress?.let { " • ${(it * 100).toInt()}%" } ?: "…"),
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                    LinearProgressIndicator(progress = { st.progress ?: 0f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
            Button(onClick = { vm.checkUpdate(silent = false) }, enabled = !vm.checkingUpdate, modifier = Modifier.padding(top = 8.dp)) {
                Text(if (vm.checkingUpdate) "Đang kiểm tra…" else "Kiểm tra cập nhật")
            }
        }
        // Nhật ký lỗi
        Group(Icons.Rounded.BugReport, "Nhật ký lỗi") {
            var crash by remember { mutableStateOf(CrashGuard.lastCrash(ctx)) }
            val c = crash
            if (c == null) Text("Chưa ghi nhận lỗi nào.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Text(c.lines().filter { it.isNotBlank() }.take(4).joinToString("\n"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = { CrashGuard.copy(ctx); vm.status = "Đã sao chép lỗi" }) { Text("Sao chép lỗi") }
                    TextButton(onClick = { CrashGuard.clear(ctx); crash = null }) { Text("Xóa") }
                }
            }
        }
        // 9. Thông tin ứng dụng
        Group(Icons.Rounded.Info, "Thông tin ứng dụng") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(com.playmusic.app.R.drawable.logo), null, Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Kỳ Kỳ", style = MaterialTheme.typography.titleMedium)
                    Text("Phiên bản ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("Nghe nhạc trên máy và YouTube, hát karaoke, đọc và nghe truyện. Không quảng cáo, không tài khoản, dữ liệu lưu trên máy. Lời bài hát từ LRCLIB.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            TextButton(onClick = {
                openPicker { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/truongnhatdangkhoa-ai/playmusic"))) }
            }) { Text("Mã nguồn trên GitHub") }
        }
        Spacer(Modifier.height(20.dp))
    }

    when (sheet) {
        "eq" -> EqualizerSheet { sheet = null }
        "timer" -> TimerSheet(vm) { sheet = null }
        "speed" -> SpeedSheet(vm) { sheet = null }
    }
    when (ask) {
        "beat" -> ConfirmDialog("Xóa toàn bộ beat karaoke?", "Muốn hát lại bằng beat phải tách giọng lại từng bài. Bài gốc vẫn giữ nguyên.",
            "Xóa beat", { ask = null }) { vm.deleteAllBeats() }
        "history" -> ConfirmDialog("Xóa lịch sử nghe?", "Chỉ xóa lịch sử, số lần nghe và nhạc vẫn giữ nguyên.",
            "Xóa lịch sử", { ask = null }) { vm.clearPlayHistory() }
        "taste" -> ConfirmDialog("Xóa dữ liệu gợi ý?", "App sẽ học lại gu nghe nhạc của bạn từ đầu.",
            "Xóa dữ liệu", { ask = null }) { vm.resetTaste() }
    }
    if (confirmImport) AlertDialog(
        onDismissRequest = { confirmImport = false },
        title = { Text("Phục hồi từ bản sao lưu?") },
        text = { Text("Dữ liệu hiện tại (playlist, yêu thích, lịch sử, cài đặt) sẽ được thay bằng dữ liệu trong file, rồi app tự khởi động lại. File nhạc không bị ảnh hưởng.") },
        confirmButton = { TextButton(onClick = { confirmImport = false; openPicker { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) } }) { Text("Chọn file") } },
        dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Hủy") } }
    )
}


/** Thẻ xem trước phong cách có hình nền: hình, vật ở giữa, tên viết bằng font của phong cách */
@Composable
private fun SceneCard(st: AppStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val sc = st.scene ?: return
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.clip(shape).background(st.surface)
        .border(if (selected) 3.dp else 1.dp, if (selected) st.primary else MaterialTheme.colorScheme.outline, shape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(sc.bg), null, Modifier.fillMaxSize(), alignment = androidx.compose.ui.BiasAlignment(0f, -0.75f), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Image(painterResource(sc.hero), null, Modifier.size(92.dp))
            if (selected) Icon(Icons.Rounded.CheckCircle, "Đang dùng", tint = sc.onAccent, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(sc.accent).size(24.dp))
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(st.name, color = sc.ink, fontFamily = st.head, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(st.desc, color = st.textSub, fontFamily = st.font, style = MaterialTheme.typography.labelSmall, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Thẻ xem trước một phong cách: nền, thanh phát nhỏ, hai màu nhấn */
@Composable
private fun StyleCard(st: AppStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(st.corner.coerceAtMost(20).dp)
    Column(
        modifier.clip(shape).background(st.bg)
            .border(if (selected) 3.dp else 1.dp, if (selected) st.primary else st.card, shape)
            .clickable(onClick = onClick).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape((st.corner / 2).dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(st.secondary, st.primary))))
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
                Box(Modifier.fillMaxWidth(0.8f).height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.5f).height(6.dp).clip(CircleShape).background(st.textSub))
            }
            if (selected) Icon(Icons.Rounded.CheckCircle, "Đang dùng", tint = st.primary, modifier = Modifier.size(20.dp))
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(st.card)) {
            Box(Modifier.fillMaxWidth(0.45f).fillMaxHeight().clip(CircleShape).background(st.primary))
        }
        Text(st.name, color = Color.White, fontFamily = st.font, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp), maxLines = 1)
        Text(st.desc, color = st.textSub, fontFamily = st.font, style = MaterialTheme.typography.labelSmall, maxLines = 2)
    }
}
