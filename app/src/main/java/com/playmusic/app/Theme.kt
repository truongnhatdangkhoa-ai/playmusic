package com.playmusic.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val Orange = Color(0xFFFF8A3D)
val Pink = Color(0xFFFF4F8B)
val Purple = Color(0xFFA06BFF)
val Cyan = Color(0xFF28D7E8)
val Bg = Color(0xFF0A0C18)
val Panel = Color(0xFF12152A)
val PanelHi = Color(0xFF1C2040)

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
    onSurfaceVariant = Color(0xFF9AA0C0),
    outline = Color(0xFF3A4066),
)

@Composable
fun PlayMusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
