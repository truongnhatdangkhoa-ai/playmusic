package com.playmusic.app.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Giao diện cho TV và box: điều khiển bằng remote, không có màn hình cảm ứng. */
object TvMode {
    /** đang dùng giao diện TV */
    var on by mutableStateOf(false)
    /** ô được chọn gần nhất, để đóng màn hình phủ thì quay về đúng chỗ cũ */
    internal var last: FocusRequester? = null

    /** Tự nhận TV. Nhiều box dùng bản Android máy tính bảng nên xét thêm việc thiếu màn hình cảm ứng. */
    fun detect(ctx: Context): Boolean {
        val pm = ctx.packageManager
        val type = ctx.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        return type == Configuration.UI_MODE_TYPE_TELEVISION ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature("android.hardware.type.television") ||
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }

    fun isOk(k: Key) = k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter
}

/** Viền sáng quanh ô đang được remote chọn */
private data class TvIndication(val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TvFocusNode(interactionSource, color)
}

private class TvFocusNode(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
    private var focused = false
    private var pressed = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect {
                when (it) {
                    is FocusInteraction.Focus -> focused = true
                    is FocusInteraction.Unfocus -> focused = false
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                }
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!focused && !pressed) return
        val w = 3.dp.toPx()
        val round = kotlin.math.abs(size.width - size.height) < 2f && size.width < 100.dp.toPx() // nút tròn
        val r = if (round) size.minDimension / 2 else 12.dp.toPx()
        drawRoundRect(color.copy(alpha = if (pressed) 0.3f else 0.16f), cornerRadius = CornerRadius(r))
        drawRoundRect(color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius(r), style = Stroke(w))
    }
}

/** Bọc toàn app: trên TV chỉnh cỡ chữ theo màn hình và làm rõ ô đang chọn. Trên điện thoại không đổi gì. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvEnvironment(dark: Boolean, content: @Composable () -> Unit) {
    if (!TvMode.on) { content(); return }
    val dm = LocalContext.current.resources.displayMetrics
    // nhiều box khai báo sai mật độ điểm ảnh làm chữ quá nhỏ hoặc quá to: luôn coi TV rộng 960dp
    val density = Density(maxOf(dm.widthPixels, dm.heightPixels) / 960f, 1f)
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalIndication provides remember(dark) { TvIndication(if (dark) Color.White else Color(0xFF17151F)) },
        LocalRippleConfiguration provides RippleConfiguration(
            rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.4f, hoveredAlpha = 0.08f, pressedAlpha = 0.5f)),
        content = content
    )
}

/** Ghi nhớ ô này khi được chọn, để quay lại đúng chỗ sau khi đóng màn hình phủ */
fun Modifier.tvRemember(): Modifier = if (!TvMode.on) this else composed {
    val r = remember { FocusRequester() }
    focusRequester(r).onFocusChanged { if (it.hasFocus) TvMode.last = r }
}

/**
 * Một vùng màn hình trên TV: đang [active] thì remote luôn có một ô được chọn bên trong và không đi lạc ra vùng khác.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvFocusArea(active: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    if (!TvMode.on) { Box(modifier, content = content); return }
    val area = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    val saved = remember { arrayOfNulls<FocusRequester>(1) }
    val inside by rememberUpdatedState(active)
    LaunchedEffect(active, has) {
        if (!active) { if (saved[0] == null) saved[0] = TvMode.last; return@LaunchedEffect }
        // vừa trở lại sau khi đóng màn hình phủ: về đúng ô cũ, kể cả khi hệ thống đã tự chọn ô đầu tiên
        saved[0]?.let { back ->
            delay(80)
            saved[0] = null
            try { back.requestFocus() } catch (_: Exception) {}
        }
        if (has) return@LaunchedEffect
        repeat(12) {
            delay(if (it == 0) 60L else 250L)
            // ô cũ có thể không còn: khi đó chọn ô đầu tiên của vùng
            if (!has) try { area.requestFocus() } catch (_: Exception) {}
        }
    }
    Box(
        modifier.focusRequester(area).onFocusChanged { has = it.hasFocus }
            // bị màn hình khác phủ lên thì phải nhường quyền chọn ô cho màn hình đó
            .focusProperties { exit = { if (inside) FocusRequester.Cancel else FocusRequester.Default } }
            .focusGroup(),
        content = content
    )
}

/** Thanh chọn mục bên trái trên TV */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvRail(items: List<Triple<String, ImageVector, Int>>, selected: Int, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val reqs = remember { items.map { FocusRequester() } }
    Column(
        Modifier.width(92.dp).fillMaxHeight()
            // bấm sang trái luôn về đúng mục đang mở
            // bấm lên/xuống ở mục đầu và cuối thì đứng yên, không nhảy sang nội dung
            .focusProperties {
                enter = { _: FocusDirection -> reqs[items.indexOfFirst { it.third == selected }.coerceAtLeast(0)] }
                exit = { d: FocusDirection -> if (d == FocusDirection.Up || d == FocusDirection.Down) FocusRequester.Cancel else FocusRequester.Default }
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        items.forEachIndexed { i, (label, icon, idx) ->
            val sel = idx == selected
            Column(
                Modifier.width(88.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (sel) cs.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .focusRequester(reqs[i]).tvRemember()
                    .clickable { onSelect(idx) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, label, tint = if (sel) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(26.dp))
                Text(label, maxLines = 1, color = if (sel) cs.primary else cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Đoạn chữ dài: bấm lên/xuống trên remote để cuộn */
fun Modifier.tvScroll(state: ScrollState): Modifier = if (!TvMode.on) this else composed {
    val scope = rememberCoroutineScope()
    onKeyEvent { e ->
        val down = e.key == Key.DirectionDown
        if (!down && e.key != Key.DirectionUp) return@onKeyEvent false
        if (if (down) !state.canScrollForward else !state.canScrollBackward) return@onKeyEvent false
        if (e.type == KeyEventType.KeyDown) scope.launch { state.animateScrollBy(if (down) 320f else -320f) }
        true
    }.focusable()
}

/** Thanh kéo dùng chung. Trên TV: chọn thanh rồi bấm trái/phải để giảm/tăng một nấc [tvStep]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    tvStep: Float = (valueRange.endInclusive - valueRange.start) / 20f,
) {
    var focused by remember { mutableStateOf(false) }
    val m = if (!TvMode.on) modifier else modifier
        .onFocusChanged { focused = it.hasFocus }
        .border(2.dp, if (focused) MaterialTheme.colorScheme.onSurface else Color.Transparent, RoundedCornerShape(12.dp))
        .onPreviewKeyEvent { e ->
            val dir = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            if (dir == 0 || !enabled) return@onPreviewKeyEvent false
            if (e.type == KeyEventType.KeyDown) onValueChange((value + dir * tvStep).coerceIn(valueRange.start, valueRange.endInclusive))
            else if (e.type == KeyEventType.KeyUp) onValueChangeFinished?.invoke()
            true
        }
        .padding(horizontal = 6.dp)
    Slider(value = value, onValueChange = onValueChange, modifier = m, enabled = enabled, valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished, colors = colors)
}

/** Bảng trượt từ dưới lên dùng chung; trên TV luôn mở hết cỡ vì không vuốt được */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = TvMode.on),
    containerColor = MaterialTheme.colorScheme.surface,
    content = content
)
