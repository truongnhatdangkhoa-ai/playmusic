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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.playmusic.app.data.repository.LrcLine

/** Màu kiểu karaoke: chữ chưa hát trắng viền xanh, chữ đã hát xanh viền trắng */
private val KaraBlue = Color(0xFF1530E6)
private val KaraShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(3f, 4f), 6f)

/** Dòng lời để hiển thị (bỏ dòng trống) kèm thời điểm kết thúc */
private data class StageLine(val line: LrcLine, val end: Long)

/**
 * Lời chạy kiểu video karaoke: hai dòng so le (dòng chẵn lệch trái ở trên, dòng lẻ lệch phải ở dưới),
 * chữ đổi màu dần theo từng chữ (nếu lời có thời gian từng chữ) hoặc đều theo thời gian dòng.
 */
@Composable
fun KaraokeStage(lines: List<LrcLine>, pos: Long, modifier: Modifier = Modifier, maxFont: TextUnit = 34.sp, gap: Dp = 14.dp) {
    val shown = remember(lines) {
        val out = ArrayList<StageLine>()
        lines.forEachIndexed { i, l ->
            if (l.text.isBlank()) return@forEachIndexed
            val nextT = lines.getOrNull(i + 1)?.timeMs ?: (l.timeMs + 6000)
            val end = if (l.endMs > l.timeMs) minOf(l.endMs, nextT) else nextT
            out += StageLine(l, end)
        }
        out
    }
    val i = shown.indexOfLast { it.line.timeMs <= pos + 80 }
    // chọn dòng cho từng ô: ô 0 = dòng chẵn, ô 1 = dòng lẻ
    val slots = arrayOfNulls<Pair<StageLine, Float>>(2)   // dòng + tỉ lệ đã tô (−1 = tính theo chữ)
    if (i < 0) {
        shown.getOrNull(0)?.let { slots[0] = it to 0f }
        shown.getOrNull(1)?.let { slots[1] = it to 0f }
    } else {
        val cur = shown[i]
        slots[i % 2] = cur to -1f
        val span = (cur.end - cur.line.timeMs).coerceAtLeast(1)
        val early = pos - cur.line.timeMs < span * 0.3f && pos < cur.end
        val other = if (early && i > 0) shown[i - 1] to 1f else shown.getOrNull(i + 1)?.let { it to 0f }
        slots[(i + 1) % 2] = other
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        StageText(slots[0], pos, leftAligned = true, maxFont = maxFont)
        StageText(slots[1], pos, leftAligned = false, maxFont = maxFont)
    }
}

@Composable
private fun StageText(slot: Pair<StageLine, Float>?, pos: Long, leftAligned: Boolean, maxFont: TextUnit) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padPx = with(density) { 10.dp.toPx() }
        val availPx = (constraints.maxWidth - padPx * 2).toInt().coerceAtLeast(1)
        val text = slot?.first?.line?.text ?: ""
        // cỡ chữ lớn nhất mà vẫn vừa 1 dòng
        val layout: TextLayoutResult = remember(text, availPx, maxFont) {
            fun measure(size: TextUnit) = measurer.measure(
                text, TextStyle(fontSize = size, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.2.sp),
                softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = Constraints.Infinity)
            )
            val first = measure(maxFont)
            if (first.size.width <= availPx) first
            else measure((maxFont.value * availPx / first.size.width).coerceAtLeast(13f).sp)
        }
        val strokePx = with(density) { layout.layoutInput.style.fontSize.toPx() } * 0.16f
        val heightDp = with(density) { (layout.size.height + strokePx * 2).toDp() }
        Canvas(Modifier.fillMaxWidth().height(heightDp)) {
            if (slot == null || text.isBlank()) return@Canvas
            val w = layout.size.width.toFloat()
            val x0 = if (leftAligned) padPx else (size.width - padPx - w).coerceAtLeast(0f)
            val top = Offset(x0, strokePx)
            val fill = if (slot.second >= 0f) slot.second * w else fillWidth(slot.first, layout, pos)
            val stroke = Stroke(width = strokePx, join = StrokeJoin.Round)
            // chữ chưa hát: viền xanh, ruột trắng
            drawText(layout, KaraBlue, top, shadow = KaraShadow, drawStyle = stroke)
            drawText(layout, Color.White, top)
            // phần đã hát: viền trắng, ruột xanh
            if (fill > 0f) clipRect(right = x0 + fill) {
                drawText(layout, Color.White, top, drawStyle = stroke)
                drawText(layout, KaraBlue, top)
            }
        }
    }
}

/** Độ rộng (px) phần chữ đã hát tại thời điểm pos */
private fun fillWidth(s: StageLine, layout: TextLayoutResult, pos: Long): Float {
    val l = s.line
    val w = layout.size.width.toFloat()
    if (pos <= l.timeMs) return 0f
    if (pos >= s.end) return w
    val len = l.text.length
    fun x(offset: Int) = layout.getHorizontalPosition(offset.coerceIn(0, len), true)
    if (l.words.isNotEmpty()) {
        val k = l.words.indexOfLast { it.timeMs <= pos }
        if (k < 0) return 0f
        val word = l.words[k]
        val wEnd = l.words.getOrNull(k + 1)?.timeMs ?: s.end
        val p = ((pos - word.timeMs).toFloat() / (wEnd - word.timeMs).coerceAtLeast(1)).coerceIn(0f, 1f)
        val a = x(word.start); val b = x(word.end)
        // khoảng trống giữa hai chữ tô ngay khi sang chữ sau
        return a + (b - a) * p
    }
    // không có thời gian từng chữ: tô đều trong 90% thời gian của dòng
    val p = ((pos - l.timeMs).toFloat() / ((s.end - l.timeMs) * 0.9f)).coerceIn(0f, 1f)
    return w * p
}
