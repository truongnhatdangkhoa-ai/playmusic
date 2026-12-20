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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Chế độ lái xe: chữ to, nút rất lớn, màn hình luôn sáng. */
@Composable
fun CarModeScreen(vm: PlayerVM, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val md = vm.current?.mediaMetadata
    val song = vm.currentLocalSong()
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B0B0F)).statusBarsPadding().navigationBarsPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.DirectionsCar, null, tint = PmPrimary)
            Text("Chế độ lái xe", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp).weight(1f))
            Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF252532))) { Text("Thoát", color = Color.White) }
        }
        Spacer(Modifier.weight(1f))
        Text(md?.title?.toString() ?: "Chưa phát bài nào", color = Color.White, fontSize = 34.sp, lineHeight = 40.sp,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(md?.artist?.toString() ?: "", color = Color(0xFFA5A5B2), fontSize = 22.sp, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        LinearProgressIndicator(
            progress = { if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = PmPrimary, trackColor = Color(0xFF2E2E3D), drawStopIndicator = {}
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            CarButton(Icons.Rounded.SkipPrevious, "Bài trước", 96) { vm.previous() }
            Box(Modifier.size(140.dp).clip(CircleShape).background(AccentBrush).clickable { vm.togglePlay() }, contentAlignment = Alignment.Center) {
                Icon(if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Tạm dừng", Modifier.size(84.dp), tint = Color.White)
            }
            CarButton(Icons.Rounded.SkipNext, "Bài kế", 96) { vm.next() }
        }
        Spacer(Modifier.height(28.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            CarButton(Icons.Rounded.Shuffle, "Ngẫu nhiên", 72, active = vm.shuffle) { vm.toggleShuffle() }
            if (song != null) {
                val fav = vm.isFavorite(song.mediaId)
                CarButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Yêu thích", 72, active = fav) { vm.toggleFavorite(song.mediaId) }
            }
            CarButton(Icons.Rounded.AutoAwesome, "Smart Mix", 72) { vm.playSmartMix() }
        }
        Spacer(Modifier.weight(0.6f))
    }
}

@Composable
private fun CarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, size: Int, active: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(if (active) PmPrimary.copy(alpha = 0.3f) else Color(0xFF252532)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size((size * 0.55f).dp), tint = if (active) PmPrimary else Color.White)
    }
}
