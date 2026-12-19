/* Material 3 palette for the dark scoreboard and profile editor. */
package com.evang2.dartsscorer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Explicit foreground pairs keep the warm button and green surfaces legible. */
private val Scoreboard = darkColorScheme(
    primary = Coral, onPrimary = Color(0xFF341008),
    secondary = Mint, onSecondary = Felt,
    background = Felt, onBackground = Color(0xFFF3F6EF),
    surface = Felt, onSurface = Color(0xFFF3F6EF),
    surfaceVariant = Panel, onSurfaceVariant = Color(0xFFBBCBC4),
    surfaceContainerHigh = Panel, outline = Color(0xFF92A79F)
)

/** @param content Screens that use the shared scoreboard palette. */
@Composable
fun DartsScorerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scoreboard, typography = Typography, content = content)
}
