package io.github.mcfreeman92.tvremote.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Background = Color(0xFF0E1217)
    val Surface = Color(0xFF1A212A)
    val SurfacePressed = Color(0xFF2B3644)
    val Outline = Color(0xFF3A4654)
    val Text = Color(0xFFF2F5F8)
    val TextDim = Color(0xFFA9B6C3)
    val Accent = Color(0xFF4FC3F7)
    val Good = Color(0xFF4ADE80)
    val Warn = Color(0xFFFFB74D)
    val Bad = Color(0xFFFF6B6B)
}

@Composable
fun RemoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            background = Palette.Background,
            surface = Palette.Surface,
            onBackground = Palette.Text,
            onSurface = Palette.Text,
            outline = Palette.Outline,
        ),
        content = content,
    )
}
