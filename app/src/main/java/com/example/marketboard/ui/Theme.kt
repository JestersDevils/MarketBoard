package com.example.marketboard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Background = Color(0xFF0B0F14)
    val Card = Color(0xFF151B23)
    val Grid = Color(0xFF2A323D)
    val TextPrimary = Color(0xFFF2F5F8)
    val TextSecondary = Color(0xFF9AA4B0)
    val Up = Color(0xFF22C55E)
    val Down = Color(0xFFEF4444)
    val Neutral = Color(0xFF9AA4B0)
    val Amber = Color(0xFFF5B841)
}

@Composable
fun MarketBoardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Palette.Background,
            surface = Palette.Card,
            onBackground = Palette.TextPrimary,
            onSurface = Palette.TextPrimary,
            primary = Palette.TextPrimary,
        ),
        content = content,
    )
}
