// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.Modifier
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The SaveKey colours, as in the iPhone and Android apps: the logo's slate, orange and ivory; in
 * light mode the iPhone's light grey background with white rows; the iPhone's blue accent.
 */
@Immutable
data class SaveKeyPalette(
    val background: Color,
    val row: Color,
    val text: Color,
    val secondaryText: Color,
    val tertiaryText: Color,
    val separator: Color,
    val selected: Color,
    /** KeePass icons: orange symbol on a slate tile (light), slate on orange (dark). */
    val iconTile: Color,
    val iconSymbol: Color,
    /** Links and text buttons: blue, or the logo's orange (Settings › Colours). */
    val accent: Color,
    /** Filled buttons ("Open existing database", "Unlock"): the accent, or the logo's orange in pastel with dark text. */
    val buttonFill: Color,
    val onButtonFill: Color,
    val red: Color,
    val blue: Color,
    val green: Color,
    val yellow: Color,
    val orange: Color,
    val mint: Color,
    val isDark: Boolean,
)

object SaveKeyColors {
    val Slate = Color(0xFF283438)
    val SlateRow = Color(0xFF334247)
    val Orange = Color(0xFFF15A30)
    val Ivory = Color(0xFFFFFFF0)
    val OrangePastel = Color(0xFFF7A48D)

    val Light = SaveKeyPalette(
        background = Color(0xFFF2F2F7),
        row = Color.White,
        text = Color.Black,
        secondaryText = Color(0x993C3C43),
        tertiaryText = Color(0x4D3C3C43),
        separator = Color(0x4A3C3C43),
        selected = Color(0x26336BC7),
        iconTile = Slate,
        iconSymbol = Orange,
        accent = Color(0xFF336BC7),
        buttonFill = Color(0xFF336BC7),
        onButtonFill = Color.White,
        red = Color(0xFFFF3B30),
        blue = Color(0xFF007AFF),
        green = Color(0xFF34C759),
        yellow = Color(0xFFFFCC00),
        orange = Color(0xFFFF9500),
        mint = Color(0xFF00C7BE),
        isDark = false,
    )

    val Dark = SaveKeyPalette(
        background = Slate,
        row = SlateRow,
        text = Ivory,
        secondaryText = Color(0x99FFFFF0),
        tertiaryText = Color(0x4DFFFFF0),
        separator = Color(0x33FFFFFF),
        selected = Color(0x40669EF5),
        iconTile = Orange,
        iconSymbol = Slate,
        accent = Color(0xFF669EF5),
        buttonFill = Color(0xFF669EF5),
        onButtonFill = Color.White,
        red = Color(0xFFFF453A),
        blue = Color(0xFF0A84FF),
        green = Color(0xFF30D158),
        yellow = Color(0xFFFFD60A),
        orange = Color(0xFFFF9F0A),
        mint = Color(0xFF63E6E2),
        isDark = true,
    )
}

val LocalPalette = staticCompositionLocalOf { SaveKeyColors.Light }

/** The current SaveKey colours: `SK.colors.row`, `SK.colors.accent`… */
object SK {
    val colors: SaveKeyPalette
        @Composable get() = LocalPalette.current
}

@Composable
fun SaveKeyTheme(dark: Boolean = isSystemInDarkTheme(), orange: Boolean = false, content: @Composable () -> Unit) {
    val base = if (dark) SaveKeyColors.Dark else SaveKeyColors.Light
    // "Orange" (Settings › Colours): links in the logo's orange, filled buttons in its pastel.
    val p = if (orange) base.copy(accent = SaveKeyColors.Orange, buttonFill = SaveKeyColors.OrangePastel, onButtonFill = SaveKeyColors.Slate) else base
    // Material components (buttons, text fields, dialogs) pick up the same colours.
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = Color.White, background = p.background, onBackground = p.text,
            surface = p.background, onSurface = p.text, surfaceVariant = p.row, onSurfaceVariant = p.secondaryText,
            surfaceContainerHigh = p.row, outline = p.separator, error = p.red,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = Color.White, background = p.background, onBackground = p.text,
            surface = p.background, onSurface = p.text, surfaceVariant = p.row, onSurfaceVariant = p.secondaryText,
            surfaceContainerHigh = p.row, outline = p.separator, error = p.red,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** A filled button in SaveKey's colours: pastel orange with dark text. */
@Composable
fun SKButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick, modifier = modifier, enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = SK.colors.buttonFill, contentColor = SK.colors.onButtonFill),
        content = content,
    )
}

/** Switches as on iPhone and Android: green when on, with a white knob. */
@Composable
fun switchColors(): SwitchColors = SwitchDefaults.colors(
    checkedTrackColor = SK.colors.green,
    checkedThumbColor = Color.White,
    checkedBorderColor = SK.colors.green,
)
