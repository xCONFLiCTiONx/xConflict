package com.xconflict.game.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object XColors {
    val BgDark = Color(0xFF0C0D12)
    val DrawerDark = Color(0xFF12141B)
    val CardDark = Color(0xFF171A23)
    val CardGlass = Color(0xCC0F1219)
    val GlassDeep = Color(0xD90A0C12)
    val RaisedDark = Color(0xFF202430)
    val BorderDark = Color(0xFF292E3D)
    val BorderHover = Color(0xFF4B556B)

    val Orange = Color(0xFFF38020)
    val OrangeBright = Color(0xFFFAAD3F)
    val OrangeTint = Color(0xFF2A190C)

    val Green = Color(0xFF22C55E)
    val GreenTint = Color(0xFF0D2818)
    val Red = Color(0xFFEF4444)
    val RedTint = Color(0xFF341317)
    val Cyan = Color(0xFF38BDF8)
    val CyanTint = Color(0xFF0C2333)
    val Purple = Color(0xFFC084FC)
    val BubblePink = Color(0xFFEC4899)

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
