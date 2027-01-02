package com.playmusic.app.ui.theme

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
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.youtube.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily

/** Một phong cách giao diện: bảng màu tối, góc bo, kiểu chữ. Bản sáng được suy ra từ bản tối. */
data class AppStyle(
    val id: String, val name: String, val desc: String,
    val primary: Color, val secondary: Color, val heart: Color,
    val bg: Color, val surface: Color, val card: Color, val textSub: Color,
    val corner: Int = 16, val font: FontFamily = FontFamily.Default,
    val onPrimary: Color = Color.White,
    /** font riêng cho tên màn hình, tên bài; bỏ trống là dùng chung font */
    val head: FontFamily = font,
    /** có giá trị là phong cách có hình nền, nền tối hay sáng cố định theo hình */
    val scene: Scene? = null,
)

val AppStyles = listOf(
    AppStyle("tim", "Tím hiện đại", "Mặc định, tím dịu, bo tròn vừa",
        Color(0xFFB66CFF), Color(0xFF8C65FF), Color(0xFFFF6FAE),
        Color(0xFF101014), Color(0xFF1C1C25), Color(0xFF252532), Color(0xFFA5A5B2)),
    AppStyle("neon", "Neon đêm", "Xanh điện và hồng neon, góc vuông sắc",
        Color(0xFF00E5FF), Color(0xFFFF2BD6), Color(0xFFFF2BD6),
        Color(0xFF07070D), Color(0xFF12121C), Color(0xFF1A1A28), Color(0xFF9A9AB8), corner = 6, onPrimary = Color(0xFF001014)),
    AppStyle("retro", "Đĩa than cổ điển", "Nâu ấm, vàng hổ phách, chữ có chân",
        Color(0xFFF2A541), Color(0xFFD9653B), Color(0xFFE8604C),
        Color(0xFF17110D), Color(0xFF231A14), Color(0xFF2E231B), Color(0xFFBFA996), corner = 12, font = FontFamily.Serif, onPrimary = Color(0xFF2A1700)),
    AppStyle("ocean", "Đại dương", "Xanh biển sâu, ngọc lam, bo tròn mềm",
        Color(0xFF2EC4B6), Color(0xFF3A86FF), Color(0xFFFF6B8B),
        Color(0xFF08131F), Color(0xFF0F1E2E), Color(0xFF16283B), Color(0xFF8FA6BD), corner = 24, onPrimary = Color(0xFF00201C)),
    AppStyle("sunset", "Hoàng hôn", "Cam san hô và hồng, ấm áp",
        Color(0xFFFF7A59), Color(0xFFFF3D7F), Color(0xFFFF3D7F),
        Color(0xFF170D14), Color(0xFF24141F), Color(0xFF301B29), Color(0xFFC2A0B2), corner = 20),
    AppStyle("forest", "Rừng thông", "Xanh lá dịu mắt, tự nhiên",
        Color(0xFF4CD07D), Color(0xFFA3D65C), Color(0xFFFF8A65),
        Color(0xFF0C130F), Color(0xFF142019), Color(0xFF1B2A21), Color(0xFF9DB3A5), corner = 14, onPrimary = Color(0xFF00210E)),
    AppStyle("mono", "Đen trắng tối giản", "Chỉ đen, trắng, xám; chữ máy đánh",
        Color(0xFFFFFFFF), Color(0xFF9E9E9E), Color(0xFFFFFFFF),
        Color(0xFF000000), Color(0xFF0E0E0E), Color(0xFF1A1A1A), Color(0xFF9A9A9A), corner = 4, font = FontFamily.Monospace, onPrimary = Color.Black),
    AppStyle("sakura", "Hoa anh đào", "Hồng phấn và tím nhạt, bo tròn lớn",
        Color(0xFFFF8FB1), Color(0xFFC38FFF), Color(0xFFFF5C8A),
        Color(0xFF1A1418), Color(0xFF261D23), Color(0xFF33272F), Color(0xFFC4AEBB), corner = 28, onPrimary = Color(0xFF3A0016)),
) + SceneStyles

/** Phong cách đang dùng (đổi ở Cài đặt, áp dụng ngay cho toàn app) */
object AppTheme {
    var style by mutableStateOf(AppStyles[0])
}

// ===== Màu dùng trong các màn hình: đọc theo phong cách đang chọn =====
val PmPrimary: Color get() = AppTheme.style.primary
val PmSecondary: Color get() = AppTheme.style.secondary
val PmHeart: Color get() = AppTheme.style.heart
val PmDarkBg: Color get() = AppTheme.style.bg
val PmDarkSurface: Color get() = AppTheme.style.surface
val PmDarkCard: Color get() = AppTheme.style.card
val PmTextSub: Color get() = AppTheme.style.textSub
/** Màu chữ/biểu tượng đặt trên nền màu nhấn */
val PmOnAccent: Color get() = AppTheme.style.onPrimary

// Tên cũ giữ lại để các màn hình cũ vẫn chạy
val Orange: Color get() = PmPrimary
val Pink: Color get() = PmHeart
val Purple: Color get() = PmSecondary
val Cyan: Color get() = PmPrimary
val Bg: Color get() = PmDarkBg
val Panel: Color get() = PmDarkSurface
val PanelHi: Color get() = PmDarkCard

/** Gradient nhấn theo hai màu của phong cách */
val AccentBrush: Brush get() = Brush.linearGradient(listOf(PmSecondary, PmPrimary))
val WarmBrush: Brush get() = AccentBrush

/** Bảng màu của phong cách có hình nền: lấy thẳng từ bảng màu, không suy từ bản tối */
private fun sceneColors(st: AppStyle, sc: Scene): androidx.compose.material3.ColorScheme {
    val base = if (sc.light) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = st.primary, onPrimary = st.onPrimary,
        primaryContainer = lerp(st.bg, st.primary, 0.25f), onPrimaryContainer = sc.ink,
        secondary = st.secondary, onSecondary = st.onPrimary,
        secondaryContainer = lerp(st.card, st.primary, 0.22f), onSecondaryContainer = sc.ink,
        tertiary = st.heart,
        background = st.bg, onBackground = sc.ink,
        surface = st.surface, onSurface = sc.ink,
        surfaceVariant = st.card, onSurfaceVariant = st.textSub,
        surfaceContainerLowest = st.surface, surfaceContainerLow = st.surface,
        surfaceContainer = st.surface, surfaceContainerHigh = st.card,
        surfaceContainerHighest = lerp(st.card, sc.ink, 0.06f),
        surfaceTint = st.primary,
        outline = lerp(st.card, sc.ink, 0.3f), outlineVariant = lerp(st.card, sc.ink, 0.12f),
        error = if (sc.light) Color(0xFFB3261E) else Color(0xFFFF8A94),
    )
}

private fun darkColors(st: AppStyle) = darkColorScheme(
    primary = st.primary,
    onPrimary = st.onPrimary,
    primaryContainer = lerp(st.bg, st.primary, 0.28f),
    onPrimaryContainer = lerp(Color.White, st.primary, 0.15f),
    secondary = st.secondary,
    onSecondary = Color.White,
    tertiary = st.heart,
    background = st.bg,
    onBackground = Color.White,
    surface = st.surface,
    onSurface = Color.White,
    surfaceVariant = st.card,
    onSurfaceVariant = st.textSub,
    surfaceContainer = st.surface,
    surfaceContainerHigh = st.card,
    surfaceContainerHighest = lerp(st.card, Color.White, 0.06f),
    outline = lerp(st.card, Color.White, 0.14f),
    outlineVariant = lerp(st.card, Color.White, 0.05f),
    error = Color(0xFFFF6B7A),
)

private fun lightColors(st: AppStyle): androidx.compose.material3.ColorScheme {
    val mono = st.id == "mono"
    val p = if (mono) Color(0xFF111111) else lerp(st.primary, Color.Black, 0.28f)
    val sec = if (mono) Color(0xFF555555) else lerp(st.secondary, Color.Black, 0.25f)
    val ink = Color(0xFF17151F)
    return lightColorScheme(
        primary = p,
        onPrimary = Color.White,
        primaryContainer = lerp(Color.White, st.primary, 0.2f),
        onPrimaryContainer = lerp(ink, p, 0.4f),
        secondary = sec,
        onSecondary = Color.White,
        tertiary = lerp(st.heart, Color.Black, 0.15f),
        background = lerp(Color.White, st.primary, 0.04f),
        onBackground = ink,
        surface = Color.White,
        onSurface = ink,
        surfaceVariant = lerp(Color.White, st.primary, 0.09f),
        onSurfaceVariant = lerp(Color(0xFF5E5C6E), p, 0.2f),
        surfaceContainer = Color.White,
        surfaceContainerHigh = lerp(Color.White, st.primary, 0.09f),
        surfaceContainerHighest = lerp(Color.White, st.primary, 0.14f),
        outline = lerp(Color.White, st.primary, 0.3f),
        outlineVariant = lerp(Color.White, st.primary, 0.16f),
        error = Color(0xFFD32F2F),
    )
}

private fun typographyFor(f: FontFamily, h: FontFamily) = Typography().let { t ->
    fun TextStyle.f() = copy(fontFamily = f)
    t.copy(
        displayLarge = t.displayLarge.f(), displayMedium = t.displayMedium.f(), displaySmall = t.displaySmall.f(),
        headlineLarge = t.headlineLarge.f(),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 28.sp, fontFamily = h),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold, fontFamily = h),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold, fontFamily = h),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFamily = f),
        titleSmall = t.titleSmall.f(),
        bodyLarge = t.bodyLarge.f(), bodyMedium = t.bodyMedium.f(), bodySmall = t.bodySmall.f(),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontFamily = f),
        labelMedium = t.labelMedium.f(), labelSmall = t.labelSmall.f(),
    )
}

private fun shapesFor(c: Int) = Shapes(
    extraSmall = RoundedCornerShape((c / 4).dp),
    small = RoundedCornerShape((c * 10 / 16).dp),
    medium = RoundedCornerShape(c.dp),
    large = RoundedCornerShape((c * 22 / 16).dp),
)

/** true khi đang ở giao diện tối (dùng cho vài chi tiết như bóng, lớp phủ) */
val LocalIsDark = staticCompositionLocalOf { true }

@Composable
fun PlayMusicTheme(dark: Boolean, content: @Composable () -> Unit) {
    val st = AppTheme.style
    val colors = androidx.compose.runtime.remember(st, dark) { if (st.scene != null) sceneColors(st, st.scene) else if (dark) darkColors(st) else lightColors(st) }
    val typo = androidx.compose.runtime.remember(st.font, st.head) { typographyFor(st.font, st.head) }
    val shapes = androidx.compose.runtime.remember(st.corner) { shapesFor(st.corner) }
    androidx.compose.runtime.CompositionLocalProvider(LocalIsDark provides dark) {
        MaterialTheme(colorScheme = colors, typography = typo, shapes = shapes, content = content)
    }
}
