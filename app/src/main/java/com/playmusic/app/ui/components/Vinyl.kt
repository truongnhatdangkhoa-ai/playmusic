package com.playmusic.app.ui.components

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Góc xoay của đĩa: quay khi đang phát, dừng đúng góc khi tạm dừng */
@Composable
fun rememberSpin(playing: Boolean, secondsPerTurn: Int = 10): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) {
            while (true) {
                val start = angle.value % 360f
                angle.snapTo(start)
                angle.animateTo(start + 360f, tween(secondsPerTurn * 1000, easing = LinearEasing))
            }
        }
    }
    return angle
}

/**
 * Đĩa than: ảnh bìa ở giữa, rãnh đĩa và ánh sáng phản chiếu. Xoay khi đang phát,
 * dừng đúng góc khi tạm dừng. secondsPerTurn: thời gian một vòng.
 */
@Composable
fun VinylDisc(
    mediaUri: Uri?,
    artUri: Uri?,
    playing: Boolean,
    modifier: Modifier,
    secondsPerTurn: Int = 10,
    showGrooves: Boolean = true,
) {
    val angle = rememberSpin(playing, secondsPerTurn)
    var sizePx by remember { mutableStateOf(0) }
    val labelDp = with(LocalDensity.current) { (sizePx * 0.42f).toDp() }

    Box(
        modifier.aspectRatio(1f).shadow(18.dp(), CircleShape).clip(CircleShape)
            .onSizeChanged { sizePx = it.width },
        contentAlignment = Alignment.Center
    ) {
        // chỉ xoay lớp đã vẽ sẵn; đọc góc ở đây (không ở ngoài) để khỏi dựng và vẽ lại cả đĩa 60 lần mỗi giây
        Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.value }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val c = center
                // mặt đĩa
                drawCircle(Brush.radialGradient(listOf(Color(0xFF26262C), Color(0xFF0B0B0E)), c, r), r, c)
                if (showGrooves) {
                    var gr = r * 0.97f
                    var k = 0
                    while (gr > r * 0.25f) {
                        drawCircle(
                            Color.White.copy(alpha = if (k % 3 == 0) 0.07f else 0.035f), gr, c,
                            style = Stroke(width = r * 0.006f)
                        )
                        gr -= r * 0.022f
                        k++
                    }
                }
                // vệt sáng phản chiếu (xoay theo đĩa cho thấy chuyển động)
                drawArc(
                    Brush.sweepGradient(
                        0f to Color.Transparent, 0.08f to Color.White.copy(alpha = 0.10f), 0.16f to Color.Transparent,
                        0.5f to Color.Transparent, 0.58f to Color.White.copy(alpha = 0.07f), 0.66f to Color.Transparent,
                        1f to Color.Transparent, center = c
                    ),
                    0f, 360f, true
                )
                // viền màu theo logo
                drawCircle(
                    Brush.sweepGradient(listOf(Orange, Pink, Purple, Cyan, Orange), c),
                    r * 0.995f, c, style = Stroke(width = r * 0.02f)
                )
                // vòng quanh nhãn đĩa
                drawCircle(Color(0xFF1A1A20), r * 0.24f, c)
            }
            if (sizePx > 0) {
                SongArt(mediaUri, artUri, Modifier.size(labelDp).clip(CircleShape), 0.dp())
            }
            // lỗ giữa đĩa
            Canvas(Modifier.size(labelDp / 6)) {
                drawCircle(Color(0xFF0A0A0D))
                drawCircle(Color.White.copy(alpha = 0.25f), style = Stroke(width = size.minDimension * 0.12f))
            }
        }
        // bóng sáng cố định phía trên (không xoay) cho cảm giác bóng đĩa
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Transparent),
                    start = Offset(0f, 0f), end = Offset(size.width, size.height)
                )
            )
        }
    }
}

private fun Int.dp() = androidx.compose.ui.unit.Dp(this.toFloat())

/**
 * Bàn xoay: đĩa than + cần đọc. Khi phát, cần đọc hạ xuống mặt đĩa; khi dừng, cần nhấc ra ngoài.
 */
@Composable
fun Turntable(mediaUri: Uri?, artUri: Uri?, playing: Boolean, modifier: Modifier) {
    val arm by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (playing) 0f else -24f,
        animationSpec = tween(700), label = "tonearm"
    )
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        VinylDisc(mediaUri, artUri, playing, Modifier.fillMaxSize(0.86f))
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val pivot = Offset(w * 0.93f, w * 0.07f)
            rotate(arm, pivot) {
                val elbow = Offset(w * 0.86f, w * 0.52f)
                val head = Offset(w * 0.70f, w * 0.70f)
                val metal = Brush.linearGradient(listOf(Color(0xFFE9E7F2), Color(0xFF9C98AE), Color(0xFFDAD7E6)), pivot, head)
                // bóng của cần
                drawLine(Color.Black.copy(alpha = 0.25f), pivot + Offset(4f, 6f), elbow + Offset(4f, 6f), strokeWidth = w * 0.022f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color.Black.copy(alpha = 0.25f), elbow + Offset(4f, 6f), head + Offset(4f, 6f), strokeWidth = w * 0.022f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(metal, pivot, elbow, strokeWidth = w * 0.02f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(metal, elbow, head, strokeWidth = w * 0.02f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                // đầu kim
                rotate(42f, head) {
                    drawRoundRect(Color(0xFF2B2A33), topLeft = head - Offset(w * 0.03f, w * 0.045f),
                        size = androidx.compose.ui.geometry.Size(w * 0.06f, w * 0.09f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.012f))
                    drawRect(primary, topLeft = head - Offset(w * 0.03f, w * 0.045f), size = androidx.compose.ui.geometry.Size(w * 0.06f, w * 0.012f))
                }
                // trụ xoay
                drawCircle(Color(0xFF2B2A33), radius = w * 0.055f, center = pivot)
                drawCircle(metal, radius = w * 0.038f, center = pivot)
                drawCircle(primary, radius = w * 0.014f, center = pivot)
            }
        }
    }
}
