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
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

private val RecRed = Color(0xFFE53950)

/** Ô tăng/giảm nhỏ trên nền tối; chạm vào giá trị để về mặc định */
@Composable
fun Stepper(label: String, value: String, minusDesc: String, plusDesc: String, modifier: Modifier,
            onReset: () -> Unit, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(modifier.height(52.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.1f)), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onMinus, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.Remove, minusDesc, tint = Color.White) }
        Column(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onReset), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(label, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(value, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        IconButton(onClick = onPlus, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.Add, plusDesc, tint = Color.White) }
    }
}

/** Thanh hiện khi đang thu: thời gian, mức âm micro, nút dừng */
@Composable
fun RecordingBar(vm: PlayerVM) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(RecRed.copy(alpha = 0.25f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.FiberManualRecord, null, tint = RecRed)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("Đang thu ${formatTime(vm.recordMs)}", color = Color.White, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { vm.recordLevel }, color = RecRed, trackColor = Color.White.copy(alpha = 0.15f),
                drawStopIndicator = {}, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        Button(onClick = { vm.stopRecording() }, colors = ButtonDefaults.buttonColors(containerColor = RecRed, contentColor = Color.White)) {
            Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(4.dp)); Text("Dừng thu")
        }
    }
}

/** Hỏi thu từ đâu, nhắc đeo tai nghe, xin quyền micro */
@Composable
fun RecordDialog(vm: PlayerVM, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val phones = remember { VocalRecorder.hasHeadphones(ctx) }
    var fromStart by remember { mutableStateOf(true) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startRecording(fromStart) else vm.status = "Cần quyền micro để thu âm (bật trong Cài đặt của máy)"
        onDismiss()
    }
    fun go(start: Boolean) {
        fromStart = start
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.startRecording(start); onDismiss()
        } else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (phones) Icons.Rounded.Headphones else Icons.Rounded.HeadsetOff, null) },
        title = { Text("Thu âm giọng hát") },
        text = {
            Text(if (phones) "Đã thấy tai nghe. App thu giọng riêng rồi ghép với beat, bạn chỉnh âm lượng và nghe thử trước khi lưu."
            else "Chưa thấy tai nghe. Nên đeo tai nghe để micro không thu lại tiếng beat từ loa. Vẫn có thể thu nếu bạn muốn.")
        },
        confirmButton = { TextButton(onClick = { go(true) }) { Text("Thu từ đầu bài") } },
        dismissButton = { TextButton(onClick = { go(false) }) { Text("Thu từ đoạn này") } }
    )
}

/** Sau khi thu: chỉnh âm lượng, vang, độ khớp; nghe thử, lưu, chia sẻ */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TakeSheet(vm: PlayerVM, take: Take) {
    val ctx = LocalContext.current
    var s by remember(take) { mutableStateOf(MixSettings()) }
    var confirmDrop by remember { mutableStateOf(false) }
    val saved = vm.savedTake
    // không cho kéo xuống làm mất bản thu
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden })
    fun change(n: MixSettings) { if (vm.previewing) vm.stopPreview(); s = n }
    ModalBottomSheet(onDismissRequest = { if (saved != null) vm.dropTake() else confirmDrop = true }, sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Bản thu của bạn", style = MaterialTheme.typography.titleLarge)
            Text("${take.title} • ${formatTime(take.durationMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            MixSlider("Giọng hát", s.voice, 0f..2f, "${(s.voice * 100).toInt()}%") { change(s.copy(voice = it)) }
            MixSlider("Nhạc nền", s.beat, 0f..1.5f, "${(s.beat * 100).toInt()}%") { change(s.copy(beat = it)) }
            MixSlider("Độ vang", s.echo, 0f..0.8f, "${(s.echo * 100).toInt()}%") { change(s.copy(echo = it)) }
            MixSlider("Giọng sớm / trễ", s.shiftMs.toFloat(), -600f..600f, "%+d ms".format(s.shiftMs)) { change(s.copy(shiftMs = (it / 10).toInt() * 10)) }
            Text("Giọng chậm hơn nhạc thì kéo sang trái, nhanh hơn thì kéo sang phải.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(14.dp))
            if (vm.mixBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { vm.togglePreview(s) }, enabled = !vm.mixBusy, modifier = Modifier.weight(1f)) {
                    Icon(if (vm.previewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp))
                    Text(if (vm.previewing) "Dừng nghe" else "Nghe thử")
                }
                if (saved == null) Button(onClick = { vm.saveTake(s) }, enabled = !vm.mixBusy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.SaveAlt, null); Spacer(Modifier.width(6.dp)); Text("Lưu")
                } else Button(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, saved)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Chia sẻ bản thu"))
                }, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(6.dp)); Text("Chia sẻ") }
            }
            if (saved != null) Text("Đã lưu vào Music/PlayMusic", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            TextButton(onClick = { if (saved != null) vm.dropTake() else confirmDrop = true }, enabled = !vm.mixBusy, modifier = Modifier.padding(top = 4.dp)) {
                Text(if (saved != null) "Xong" else "Bỏ bản thu này")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmDrop) AlertDialog(
        onDismissRequest = { confirmDrop = false },
        title = { Text("Bỏ bản thu này?") },
        text = { Text("Bản thu chưa lưu sẽ bị xóa.") },
        confirmButton = { TextButton(onClick = { confirmDrop = false; vm.dropTake() }) { Text("Bỏ", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDrop = false }) { Text("Giữ lại") } }
    )
}

@Composable
private fun MixSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, text: String, onChange: (Float) -> Unit) {
    Row { Text(label, Modifier.weight(1f)); Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    PmSlider(value = value, onValueChange = onChange, valueRange = range)
}
