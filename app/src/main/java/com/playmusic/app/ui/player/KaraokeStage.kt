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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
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

/** Mẫu chữ chạy: màu ruột và viền của chữ chưa hát / đã hát. [glow] = quầng sáng quanh chữ đã hát. */
enum class KaraStyle(
    val label: String, val hint: String,
    val unsungFill: Color, val unsungStroke: Color, val sungFill: Color, val sungStroke: Color, val glow: Color? = null
) {
    A("Xanh – trắng", "Trắng viền xanh, hát tới đâu xanh tới đó", Color.White, Color(0xFF1530E6), Color(0xFF1530E6), Color.White),
    B("Hồng – vàng", "Trắng viền hồng, hát tới đâu vàng tới đó", Color.White, Color(0xFFC2185B), Color(0xFFFFD400), Color(0xFF7A0F3A)),
    /** Chữ chưa hát tím nhạt trên viền tím than để tách hẳn với chữ trắng đang sáng */
    C("Neon tím", "Chữ đang hát sáng trắng, quầng tím", Color(0xFFB9A8DC), Color(0xFF140C28), Color.White, Color(0xFF6A1FE0), Color(0xFFB66CFF)),
    /** Không có viền; vẽ riêng ở [StageModern] */
    D("Từng chữ sáng", "Một dòng lớn ở giữa, chữ nảy nhẹ khi tới lượt",
        Color.White.copy(alpha = 0.7f), Color.Transparent, Color(0xFFFFE066), Color.Transparent);

    companion object {
        val Default = B
        fun of(id: String?) = entries.firstOrNull { it.name == id } ?: Default
    }
}
private val KaraShadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(2f, 3f), 2f)

/** Phông của các mẫu chữ, đủ dấu tiếng Việt (giấy phép OFL) */
private val KaraFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.playmusic.app.R.font.be_vietnam_pro_black, FontWeight.Black))

/** Dòng lời để hiển thị (bỏ dòng trống) kèm thời điểm kết thúc */
private data class StageLine(val line: LrcLine, val end: Long)

/**
 * Lời chạy kiểu video karaoke: hai dòng so le (dòng chẵn lệch trái ở trên, dòng lẻ lệch phải ở dưới),
 * chữ đổi màu dần theo từng chữ (nếu lời có thời gian từng chữ) hoặc đều theo thời gian dòng.
 */
@Composable
fun KaraokeStage(lines: List<LrcLine>, pos: Long, modifier: Modifier = Modifier, maxFont: TextUnit = 34.sp, gap: Dp = 14.dp,
                 style: KaraStyle = KaraStyle.Default) {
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
    if (style == KaraStyle.D) {
        StageModern(shown.getOrNull(i.coerceAtLeast(0)), shown.getOrNull(i.coerceAtLeast(0) + 1), pos, modifier, maxFont, gap)
        return
    }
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
        StageText(slots[0], pos, leftAligned = true, maxFont = maxFont, style = style)
        StageText(slots[1], pos, leftAligned = false, maxFont = maxFont, style = style)
    }
}

/** Một hàng chữ đã đo: bắt đầu ở ký tự [from] của dòng lời */
private class Row(val from: Int, val layout: TextLayoutResult)

/** Đo dòng lời: vừa thì một hàng, dài thì ngắt thành hai hàng và thu nhỏ chữ cho vừa */
private fun splitRows(measurer: TextMeasurer, text: String, availPx: Float, maxFont: TextUnit): List<Row> {
    fun measure(t: String, size: Float) = measurer.measure(
        t, TextStyle(fontSize = size.sp, fontWeight = FontWeight.Black, fontFamily = KaraFont, letterSpacing = 0.3.sp),
        softWrap = false, maxLines = 1, constraints = Constraints()
    )
    val one = measure(text, maxFont.value)
    if (one.size.width <= availPx || !text.contains(' ')) {
        val size = if (one.size.width <= availPx) maxFont.value else (maxFont.value * availPx / one.size.width).coerceAtLeast(14f)
        return listOf(Row(0, if (size == maxFont.value) one else measure(text, size)))
    }
    // câu dài: ngắt thành 2 hàng ở khoảng trắng gần giữa (ưu tiên sau dấu phẩy)
    val mid = text.length / 2
    val spaces = text.indices.filter { text[it] == ' ' }
    val comma = spaces.filter { it > 0 && text[it - 1] == ',' && kotlin.math.abs(it - mid) < text.length / 4 }
    val cut = (comma.ifEmpty { spaces }).minBy { kotlin.math.abs(it - mid) }
    val a = text.substring(0, cut); val b = text.substring(cut + 1)
    val wa = measure(a, maxFont.value).size.width; val wb = measure(b, maxFont.value).size.width
    val size = (maxFont.value * minOf(1f, availPx / maxOf(wa, wb))).coerceAtLeast(14f)
    return listOf(Row(0, measure(a, size)), Row(cut + 1, measure(b, size)))
}

/** Vẽ một hàng chữ có viền; phần từ đầu hàng tới [fx] là đã hát */
private fun DrawScope.drawStyled(lay: TextLayoutResult, top: Offset, fx: Float, rowH: Float, strokePx: Float, style: KaraStyle) {
    val stroke = Stroke(width = strokePx, join = StrokeJoin.Round, miter = 2f)
    // Phải ghi rõ Fill / Shadow.None: bỏ trống thì Android giữ nguyên kiểu của lần vẽ trước (chữ rỗng ruột)
    drawText(lay, style.unsungStroke, top, shadow = KaraShadow, drawStyle = stroke)
    drawText(lay, style.unsungFill, top, shadow = Shadow.None, drawStyle = Fill)
    if (fx > 0f) clipRect(left = 0f, top = top.y - strokePx, right = top.x + fx, bottom = top.y + rowH + strokePx) {
        drawText(lay, style.sungStroke, top, shadow = Shadow.None, drawStyle = stroke)
        drawText(lay, style.sungFill, top, shadow = Shadow.None, drawStyle = Fill)
    }
}

/** Quầng sáng của phần đã hát; vẽ trước mọi hàng để không phủ lên chữ của hàng bên cạnh */
private fun DrawScope.drawGlow(lay: TextLayoutResult, top: Offset, fx: Float, rowH: Float, strokePx: Float, glow: Color) {
    if (fx <= 0f) return
    val blur = strokePx * 2.5f
    clipRect(left = 0f, top = top.y - blur * 2, right = top.x + fx, bottom = top.y + rowH + blur * 2) {
        drawText(lay, glow, top, shadow = Shadow(glow, Offset.Zero, blur),
            drawStyle = Stroke(width = strokePx * 1.4f, join = StrokeJoin.Round, miter = 2f))
    }
}

@Composable
private fun StageText(slot: Pair<StageLine, Float>?, pos: Long, leftAligned: Boolean, maxFont: TextUnit, style: KaraStyle) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val padPx = with(density) { 12.dp.toPx() }
        val availPx = (constraints.maxWidth - padPx * 2).coerceAtLeast(1f)
        val text = slot?.first?.line?.text ?: ""
        val rows: List<Row> = remember(text, availPx, maxFont) {
            splitRows(measurer, text, availPx, maxFont)
        }
        val fontPx = with(density) { rows.first().layout.layoutInput.style.fontSize.toPx() }
        val strokePx = (fontPx * 0.18f).coerceAtLeast(3f)
        val rowH = rows.first().layout.size.height.toFloat()
        val heightDp = with(density) { (rowH * rows.size + strokePx * 2).toDp() }
        Canvas(Modifier.fillMaxWidth().height(heightDp)) {
            if (slot == null || text.isBlank()) return@Canvas
            val filled = if (slot.second >= 0f) slot.second * text.length else fillChars(slot.first, pos)
            val placed = rows.mapIndexed { r, row ->
                val lay = row.layout
                val w = lay.size.width.toFloat()
                val x0 = if (leftAligned) padPx else (size.width - padPx - w).coerceAtLeast(0f)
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
                Triple(lay, Offset(x0, strokePx + r * rowH), fx)
            }
            style.glow?.let { g -> placed.forEach { (lay, top, fx) -> drawGlow(lay, top, fx, rowH, strokePx, g) } }
            placed.forEach { (lay, top, fx) -> drawStyled(lay, top, fx, rowH, strokePx, style) }
        }
    }
}

private val ModernShadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 4f), 14f)

/** Một chữ của mẫu D: vị trí trong hàng và thời điểm tới lượt */
private class ModernWord(val layout: TextLayoutResult, val x: Float, val row: Int, val at: Long)

/** Mẫu D: dòng đang hát lớn ở giữa, từng chữ sáng vàng và nảy nhẹ khi tới lượt; dòng kế tiếp mờ bên dưới. */
@Composable
private fun StageModern(cur: StageLine?, next: StageLine?, pos: Long, modifier: Modifier, maxFont: TextUnit, gap: Dp) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val padPx = with(density) { 14.dp.toPx() }
        val availPx = (constraints.maxWidth - padPx * 2).coerceAtLeast(1f)
        val rows = remember(cur, availPx, maxFont) { splitRows(measurer, cur?.line?.text ?: "", availPx, maxFont) }
        val nextRows = remember(next, availPx, maxFont) { splitRows(measurer, next?.line?.text ?: "", availPx, maxFont * 0.6f) }
        val words = remember(cur, rows) {
            if (cur == null) emptyList() else rows.flatMapIndexed { r, row ->
                val lay = row.layout
                Regex("\\S+").findAll(lay.layoutInput.text.text).map { m ->
                    ModernWord(measurer.measure(m.value, lay.layoutInput.style, softWrap = false, maxLines = 1),
                        lay.getHorizontalPosition(m.range.first, true), r, wordTime(cur, row.from + m.range.first))
                }
            }
        }
        val rowH = rows.first().layout.size.height.toFloat()
        val nextH = nextRows.first().layout.size.height.toFloat()
        val lift = rowH * 0.08f   // chừa chỗ cho chữ nảy lên
        val gapPx = with(density) { gap.toPx() } * 0.6f
        val total = lift + rowH * rows.size + gapPx + nextH * nextRows.size
        Canvas(Modifier.fillMaxWidth().height(with(density) { total.toDp() })) {
            words.forEach { w ->
                val x = (size.width - rows[w.row].layout.size.width) / 2 + w.x
                val y = lift + w.row * rowH
                val b = bounce(pos - w.at)
                val center = Offset(x + w.layout.size.width / 2f, y + w.layout.size.height / 2f)
                withTransform({ translate(0f, -lift * b); scale(1f + 0.06f * b, 1f + 0.06f * b, center) }) {
                    drawText(w.layout, if (pos >= w.at) KaraStyle.D.sungFill else KaraStyle.D.unsungFill, Offset(x, y),
                        shadow = ModernShadow, drawStyle = Fill)
                }
            }
            nextRows.forEachIndexed { r, row ->
                drawText(row.layout, Color.White.copy(alpha = 0.6f),
                    Offset((size.width - row.layout.size.width) / 2, lift + rowH * rows.size + gapPx + r * nextH),
                    shadow = ModernShadow, drawStyle = Fill)
            }
        }
    }
}

/** Độ nảy 0..1 của chữ sau khi tới lượt [t] ms: bật lên nhanh rồi hạ dần */
private fun bounce(t: Long): Float = when {
    t < 0 || t >= 400 -> 0f
    t < 80 -> t / 80f
    else -> 1f - (t - 80) / 320f
}

/** Thời điểm hát tới ký tự [char] của dòng; khớp với [fillChars] */
private fun wordTime(s: StageLine, char: Int): Long {
    val l = s.line
    l.words.lastOrNull { it.start <= char }?.let { return it.timeMs }
    return l.timeMs + ((s.end - l.timeMs) * 0.9f * char / l.text.length.coerceAtLeast(1)).toLong()
}

/** Nút đổi mẫu chữ trên màn hình hát, kèm bảng chọn có xem trước từng mẫu */
@Composable
fun KaraStyleButton(selected: KaraStyle, tint: Color, onPick: (KaraStyle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.FormatColorText, "Mẫu chữ", tint = tint) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            KaraStyle.entries.forEach { st ->
                DropdownMenuItem(
                    leadingIcon = { StylePreview(st) },
                    text = {
                        Column {
                            Text("${st.name} · ${st.label}", fontWeight = FontWeight.Bold)
                            Text(st.hint, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    trailingIcon = { if (st == selected) Icon(Icons.Rounded.Check, "Đang dùng") },
                    onClick = { onPick(st); open = false }
                )
            }
        }
    }
}

/** Hình xem trước nhỏ: chữ đầu đã hát, chữ sau chưa hát */
@Composable
private fun StylePreview(style: KaraStyle) {
    val measurer = rememberTextMeasurer()
    val lay = remember { measurer.measure("La la", TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Black, fontFamily = KaraFont)) }
    Canvas(Modifier.size(72.dp, 36.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF4A4658))) {
        val top = Offset((size.width - lay.size.width) / 2, (size.height - lay.size.height) / 2)
        val fx = lay.getHorizontalPosition(3, true)
        val h = lay.size.height.toFloat()
        val strokePx = 17.sp.toPx() * 0.18f
        if (style == KaraStyle.D) {
            drawText(lay, style.unsungFill, top, shadow = Shadow.None, drawStyle = Fill)
            clipRect(right = top.x + fx) { drawText(lay, style.sungFill, top, shadow = Shadow.None, drawStyle = Fill) }
        } else {
            style.glow?.let { drawGlow(lay, top, fx, h, strokePx, it) }
            drawStyled(lay, top, fx, h, strokePx, style)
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
