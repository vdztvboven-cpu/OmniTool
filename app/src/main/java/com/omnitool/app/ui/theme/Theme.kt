package com.omnitool.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object OmniColors {
    val Background = Color(0xFF0B0F14)
    val Surface = Color(0xFF131A22)
    val SurfaceElevated = Color(0xFF1A2430)
    val SurfaceHighlight = Color(0xFF223040)
    val Border = Color(0xFF263547)

    val Primary = Color(0xFF00E5FF)
    val PrimaryDim = Color(0xFF0097A7)
    val AccentGreen = Color(0xFF00E676)
    val AccentAmber = Color(0xFFFFB300)
    val AccentRed = Color(0xFFFF5252)
    val AccentPurple = Color(0xFFB388FF)
    val AccentBlue = Color(0xFF448AFF)
    val AccentTeal = Color(0xFF1DE9B6)

    val TextPrimary = Color(0xFFEAF2F8)
    val TextSecondary = Color(0xFF94A7BA)
    val TextMuted = Color(0xFF5E7186)

    fun signalColor(rssi: Int): Color = when {
        rssi >= -55 -> AccentGreen
        rssi >= -70 -> Primary
        rssi >= -82 -> AccentAmber
        else -> AccentRed
    }
}

private val OmniDarkColorScheme = darkColorScheme(
    primary = OmniColors.Primary,
    onPrimary = Color(0xFF002026),
    secondary = OmniColors.AccentGreen,
    onSecondary = Color(0xFF002412),
    tertiary = OmniColors.AccentPurple,
    background = OmniColors.Background,
    onBackground = OmniColors.TextPrimary,
    surface = OmniColors.Surface,
    onSurface = OmniColors.TextPrimary,
    surfaceVariant = OmniColors.SurfaceElevated,
    onSurfaceVariant = OmniColors.TextSecondary,
    outline = OmniColors.Border,
    error = OmniColors.AccentRed
)

private val OmniTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = 0.2.sp,
        color = OmniColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.1.sp,
        color = OmniColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = OmniColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = OmniColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        color = OmniColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        color = OmniColors.TextMuted
    )
)

@Composable
fun OmniToolTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OmniDarkColorScheme,
        typography = OmniTypography,
        content = content
    )
}
