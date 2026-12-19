package com.playmusic.app.ui.theme

import com.playmusic.app.*
import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.models.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.youtube.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val Orange = Color(0xFFFF8A3D)
val Pink = Color(0xFFFF4F8B)
val Purple = Color(0xFFA06BFF)
val Cyan = Color(0xFF28D7E8)
val Bg = Color(0xFF0A0C18)
val Panel = Color(0xFF12152A)
val PanelHi = Color(0xFF262B55)

val AccentBrush = Brush.linearGradient(listOf(Orange, Pink, Purple, Cyan))
val WarmBrush = Brush.linearGradient(listOf(Orange, Pink))

private val DarkColors = darkColorScheme(
    primary = Orange,
    onPrimary = Color.Black,
    secondary = Cyan,
    onSecondary = Color.Black,
    tertiary = Purple,
    background = Bg,
    onBackground = Color(0xFFEDEFFA),
    surface = Panel,
    onSurface = Color(0xFFEDEFFA),
    surfaceVariant = PanelHi,
    surfaceContainer = Color(0xFF1A1E3C),
    onSurfaceVariant = Color(0xFF9AA0C0),
    outline = Color(0xFF3A4066),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFE8641A),
    onPrimary = Color.White,
    secondary = Color(0xFF0A9FB0),
    onSecondary = Color.White,
    tertiary = Color(0xFF7C4DFF),
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF14162B),
    surface = Color.White,
    onSurface = Color(0xFF14162B),
    surfaceVariant = Color(0xFFE9EBF5),
    onSurfaceVariant = Color(0xFF545A7A),
    outline = Color(0xFFBFC4DA),
    error = Color(0xFFD32F2F),
)

/** 0 = theo hệ thống, 1 = tối, 2 = sáng */
@Composable
fun PlayMusicTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
