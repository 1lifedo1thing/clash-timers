package com.kuswa.clashtimer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * One fixed dark wood theme (1.2), no dynamic colour: the app looks like the widget on every phone.
 * Material parts that are still used as they are (text fields, sliders, radio buttons, dialogs,
 * menus, the snackbar) take these colours.
 */
private val WoodScheme = darkColorScheme(
    primary = Wood.Gold,
    onPrimary = Wood.GoldInk,
    primaryContainer = Wood.GoldLo,
    onPrimaryContainer = Wood.GoldInk,
    secondary = Wood.GreenHi,
    onSecondary = Wood.GreenEdge,
    tertiary = Wood.Idle,
    background = Wood.BgLo,
    onBackground = Wood.Text,
    surface = Wood.Lo,
    onSurface = Wood.Text,
    surfaceVariant = Wood.Well,
    onSurfaceVariant = Wood.Sub,
    surfaceContainerLowest = Wood.BgLo,
    surfaceContainerLow = Wood.Edge,
    surfaceContainer = Wood.Button,
    surfaceContainerHigh = Wood.Lo,
    surfaceContainerHighest = Wood.Mid,
    outline = Wood.Dim,
    outlineVariant = Wood.Edge,
    error = Wood.Error,
    onError = Wood.Snack,
    inverseSurface = Wood.Snack,
    inverseOnSurface = Wood.Text,
    inversePrimary = Wood.Gold,
)

@Composable
fun ClashTimerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WoodScheme, typography = Typography, content = content)
}
