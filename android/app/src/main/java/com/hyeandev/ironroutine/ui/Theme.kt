package com.hyeandev.ironroutine.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Bg = Color(0xFF141517)
    val Panel = Color(0xFF1E2023)
    val Line = Color(0xFF2E3136)
    val Chalk = Color(0xFFE9E5DB)
    val Dim = Color(0xFF8B8E94)
    val Kb = Color(0xFFF2B705)
    val Fail = Color(0xFFE5484D)
    val Rest = Color(0xFF4A6B8A)
    val Heart = Color(0xFFFF5C6C)
    val Ok = Color(0xFF5FB37A)
}

@Composable
fun IronTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Kb,
            onPrimary = Color.Black,
            secondary = Palette.Rest,
            background = Palette.Bg,
            onBackground = Palette.Chalk,
            surface = Palette.Panel,
            onSurface = Palette.Chalk,
            surfaceVariant = Palette.Panel,
            onSurfaceVariant = Palette.Dim,
            surfaceContainer = Palette.Panel,
            surfaceContainerHigh = Palette.Panel,
            outline = Palette.Line,
            error = Palette.Fail,
        ),
        content = content,
    )
}
