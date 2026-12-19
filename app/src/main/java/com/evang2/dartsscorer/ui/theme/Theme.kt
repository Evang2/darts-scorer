/* Material 3 palette for the dark scoreboard and profile editor. */
package com.evang2.dartsscorer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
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

/** Light surfaces use dark accents to keep active scores and controls readable. */
private val Day = lightColorScheme(
    primary = Color(0xFF993A1B), onPrimary = Color.White,
    secondary = Color(0xFF00654C), onSecondary = Color.White,
    background = Color(0xFFF7FAF6), surface = Color(0xFFF7FAF6),
    surfaceVariant = Color(0xFFDCE9E1), onSurfaceVariant = Color(0xFF233F34),
    surfaceContainerHigh = Color(0xFFE5EEE7)
)

/** @param dark Select the scoreboard or daylight palette. @param content Screens that use the shared scoreboard palette. */
@Composable
fun DartsScorerTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Scoreboard else Day, typography = Typography, content = content)
}
