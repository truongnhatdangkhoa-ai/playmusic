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

// ===== Bảng màu PlayMusic: tím hiện đại, tối giản =====
val PmPrimary = Color(0xFFB66CFF)      // tím chính
val PmSecondary = Color(0xFF8C65FF)    // tím xanh phụ
val PmHeart = Color(0xFFFF6FAE)        // hồng cho nút yêu thích
val PmDarkBg = Color(0xFF101014)
val PmDarkSurface = Color(0xFF1C1C25)
val PmDarkCard = Color(0xFF252532)
val PmTextSub = Color(0xFFA5A5B2)

// Tên cũ giữ lại để các màn hình cũ vẫn chạy; tất cả quy về bảng màu tím
val Orange = PmPrimary
val Pink = PmHeart
val Purple = PmSecondary
val Cyan = PmPrimary
val Bg = PmDarkBg
val Panel = PmDarkSurface
val PanelHi = PmDarkCard

/** Gradient nhấn: chỉ hai sắc tím, không neon */
val AccentBrush = Brush.linearGradient(listOf(PmSecondary, PmPrimary))
val WarmBrush = Brush.linearGradient(listOf(PmSecondary, PmPrimary))

private val DarkColors = darkColorScheme(
    primary = PmPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A2A55),
    onPrimaryContainer = Color(0xFFEBDDFF),
    secondary = PmSecondary,
    onSecondary = Color.White,
    tertiary = PmHeart,
    background = PmDarkBg,
    onBackground = Color.White,
    surface = PmDarkSurface,
    onSurface = Color.White,
    surfaceVariant = PmDarkCard,
    onSurfaceVariant = PmTextSub,
    surfaceContainer = PmDarkSurface,
    surfaceContainerHigh = PmDarkCard,
    surfaceContainerHighest = Color(0xFF2E2E3D),
    outline = Color(0xFF3A3A4A),
    outlineVariant = Color(0xFF2A2A36),
    error = Color(0xFFFF6B7A),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF8A3FE0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBDDFF),
    onPrimaryContainer = Color(0xFF2E0F5C),
    secondary = Color(0xFF6A4DE0),
    onSecondary = Color.White,
    tertiary = Color(0xFFE0457E),
    background = Color(0xFFF6F4FB),
    onBackground = Color(0xFF17151F),
    surface = Color.White,
    onSurface = Color(0xFF17151F),
    surfaceVariant = Color(0xFFEEEAF7),
    onSurfaceVariant = Color(0xFF6B6880),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEEEAF7),
    surfaceContainerHighest = Color(0xFFE4DEF2),
    outline = Color(0xFFCFC8E2),
    outlineVariant = Color(0xFFE2DCEF),
    error = Color(0xFFD32F2F),
)

private val PmTypography = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 28.sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val PmShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

/** true khi đang ở giao diện tối (dùng cho vài chi tiết như bóng, lớp phủ) */
val LocalIsDark = staticCompositionLocalOf { true }

@Composable
fun PlayMusicTheme(dark: Boolean, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalIsDark provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = PmTypography,
            shapes = PmShapes,
            content = content
        )
    }
}
