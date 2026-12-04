package com.xconflict.game.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object XColors {
    val BgDark = Color(0xFF121214)
    val DrawerDark = Color(0xFF151518)
    val CardDark = Color(0xFF1A1A1E)
    val CardGlass = Color(0xD6151518)
    val RaisedDark = Color(0xFF222227)
    val BorderDark = Color(0xFF2C2C33)
    val BorderHover = Color(0xFF52525B)

    val Orange = Color(0xFFF38020)
    val OrangeBright = Color(0xFFFAAD3F)
    val OrangeTint = Color(0xFF2B1B0E)

    val Green = Color(0xFF22C55E)
    val GreenTint = Color(0xFF0E2918)
    val Red = Color(0xFFEF4444)
    val RedTint = Color(0xFF331417)
    val Cyan = Color(0xFF38BDF8)
    val CyanTint = Color(0xFF0E2533)
    val Purple = Color(0xFFC084FC)

    val TextPrimary = Color(0xFFF4F4F5)
    val TextMuted = Color(0xFFA1A1AA)
    val TextSubtle = Color(0xFF71717A)
}

private val DarkScheme = darkColorScheme(
    primary = XColors.Orange,
    onPrimary = XColors.BgDark,
    secondary = XColors.OrangeBright,
    background = XColors.BgDark,
    surface = XColors.CardDark,
    onBackground = XColors.TextPrimary,
    onSurface = XColors.TextPrimary,
    error = XColors.Red
)

@Composable
fun XConflictTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
