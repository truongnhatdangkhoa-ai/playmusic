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
import androidx.compose.ui.graphics.drawscope.Fill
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

/** Mẫu B (hồng – vàng): chữ chưa hát trắng viền hồng, chữ đã hát vàng viền hồng đậm */
private val KaraUnsungFill = Color.White
private val KaraUnsungStroke = Color(0xFFC2185B)
private val KaraSungFill = Color(0xFFFFD400)
private val KaraSungStroke = Color(0xFF7A0F3A)
private val KaraShadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(2f, 3f), 2f)

/** Phông của mẫu B, đủ dấu tiếng Việt (giấy phép OFL) */
private val KaraFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.playmusic.app.R.font.be_vietnam_pro_black, FontWeight.Black))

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

/** Một hàng chữ đã đo: bắt đầu ở ký tự [from] của dòng lời */
private class Row(val from: Int, val layout: TextLayoutResult)

@Composable
private fun StageText(slot: Pair<StageLine, Float>?, pos: Long, leftAligned: Boolean, maxFont: TextUnit) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padPx = with(density) { 12.dp.toPx() }
        val availPx = (constraints.maxWidth - padPx * 2).coerceAtLeast(1f)
        val text = slot?.first?.line?.text ?: ""
        val rows: List<Row> = remember(text, availPx, maxFont) {
            fun measure(t: String, size: Float) = measurer.measure(
                t, TextStyle(fontSize = size.sp, fontWeight = FontWeight.Black, fontFamily = KaraFont, letterSpacing = 0.3.sp),
                softWrap = false, maxLines = 1, constraints = Constraints()
            )
            val one = measure(text, maxFont.value)
            if (one.size.width <= availPx || !text.contains(' ')) {
                val size = if (one.size.width <= availPx) maxFont.value else (maxFont.value * availPx / one.size.width).coerceAtLeast(14f)
                return@remember listOf(Row(0, if (size == maxFont.value) one else measure(text, size)))
            }
            // câu dài: ngắt thành 2 hàng ở khoảng trắng gần giữa (ưu tiên sau dấu phẩy)
            val mid = text.length / 2
            val spaces = text.indices.filter { text[it] == ' ' }
            val comma = spaces.filter { it > 0 && text[it - 1] == ',' && kotlin.math.abs(it - mid) < text.length / 4 }
            val cut = (comma.ifEmpty { spaces }).minBy { kotlin.math.abs(it - mid) }
            val a = text.substring(0, cut); val b = text.substring(cut + 1)
            val wa = measure(a, maxFont.value).size.width; val wb = measure(b, maxFont.value).size.width
            val size = (maxFont.value * minOf(1f, availPx / maxOf(wa, wb))).coerceAtLeast(14f)
            listOf(Row(0, measure(a, size)), Row(cut + 1, measure(b, size)))
        }
        val fontPx = with(density) { rows.first().layout.layoutInput.style.fontSize.toPx() }
        val strokePx = (fontPx * 0.18f).coerceAtLeast(3f)
        val rowH = rows.first().layout.size.height.toFloat()
        val heightDp = with(density) { (rowH * rows.size + strokePx * 2).toDp() }
        Canvas(Modifier.fillMaxWidth().height(heightDp)) {
            if (slot == null || text.isBlank()) return@Canvas
            val filled = if (slot.second >= 0f) slot.second * text.length else fillChars(slot.first, pos)
            val stroke = Stroke(width = strokePx, join = StrokeJoin.Round, miter = 2f)
            rows.forEachIndexed { r, row ->
                val lay = row.layout
                val w = lay.size.width.toFloat()
                val x0 = if (leftAligned) padPx else (size.width - padPx - w).coerceAtLeast(0f)
                val top = Offset(x0, strokePx + r * rowH)
                val len = lay.layoutInput.text.length
                val local = filled - row.from
                val fx = when {
                    local <= 0f -> 0f
                    local >= len -> w + strokePx
                    else -> {
                        val i = local.toInt()
                        val xa = lay.getHorizontalPosition(i, true)
                        val xb = lay.getHorizontalPosition((i + 1).coerceAtMost(len), true)
                        xa + (xb - xa) * (local - i)
                    }
                }
                // Phải ghi rõ Fill / Shadow.None: bỏ trống thì Android giữ nguyên kiểu của lần vẽ trước (chữ rỗng ruột)
                // chưa hát: viền hồng, ruột trắng
                drawText(lay, KaraUnsungStroke, top, shadow = KaraShadow, drawStyle = stroke)
                drawText(lay, KaraUnsungFill, top, shadow = Shadow.None, drawStyle = Fill)
                // đã hát: viền hồng đậm, ruột vàng
                if (fx > 0f) clipRect(left = 0f, top = top.y - strokePx, right = x0 + fx, bottom = top.y + rowH + strokePx) {
                    drawText(lay, KaraSungStroke, top, shadow = Shadow.None, drawStyle = stroke)
                    drawText(lay, KaraSungFill, top, shadow = Shadow.None, drawStyle = Fill)
                }
            }
        }
    }
}

/** Số ký tự (có phần lẻ) đã hát tại thời điểm pos */
private fun fillChars(s: StageLine, pos: Long): Float {
    val l = s.line
    val len = l.text.length.toFloat()
    if (pos <= l.timeMs) return 0f
    if (pos >= s.end) return len
    if (l.words.isNotEmpty()) {
        val k = l.words.indexOfLast { it.timeMs <= pos }
        if (k < 0) return 0f
        val word = l.words[k]
        val wEnd = l.words.getOrNull(k + 1)?.timeMs ?: s.end
        val p = ((pos - word.timeMs).toFloat() / (wEnd - word.timeMs).coerceAtLeast(1)).coerceIn(0f, 1f)
        return word.start + (word.end - word.start) * p
    }
    // không có thời gian từng chữ: tô đều trong 90% thời gian của dòng
    return len * ((pos - l.timeMs).toFloat() / ((s.end - l.timeMs) * 0.9f)).coerceIn(0f, 1f)
}
