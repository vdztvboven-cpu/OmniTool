package com.omnitool.app.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { LIGHT, DARK }

object ThemeController {
    private const val PREFS = "omnitool_prefs"
    private const val KEY_MODE = "theme_mode"

    private val _mode = MutableStateFlow(ThemeMode.LIGHT)
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_MODE, ThemeMode.DARK.name)
        _mode.value = runCatching { ThemeMode.valueOf(saved ?: ThemeMode.DARK.name) }
            .getOrDefault(ThemeMode.DARK)
    }

    fun toggle(context: Context) {
        val next = if (_mode.value == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
        setMode(context, next)
    }

    fun setMode(context: Context, mode: ThemeMode) {
        _mode.value = mode
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .apply()
    }
}

data class OmniPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHighlight: Color,
    val border: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryDim: Color,
    val accentGreen: Color,
    val accentAmber: Color,
    val accentRed: Color,
    val accentPurple: Color,
    val accentBlue: Color,
    val accentTeal: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

private val LightPalette = OmniPalette(
    isDark = false,
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF6F6F7),
    surfaceElevated = Color(0xFFEDEDEF),
    surfaceHighlight = Color(0xFFE4E4E7),
    border = Color(0xFFE0E0E4),
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFFFFFFF),
    primaryDim = Color(0xFF3F3F46),
    accentGreen = Color(0xFF15803D),
    accentAmber = Color(0xFFB45309),
    accentRed = Color(0xFFB91C1C),
    accentPurple = Color(0xFF27272A),
    accentBlue = Color(0xFF18181B),
    accentTeal = Color(0xFF3F3F46),
    textPrimary = Color(0xFF0A0A0A),
    textSecondary = Color(0xFF52525B),
    textMuted = Color(0xFF8E8E93)
)

private val DarkPalette = OmniPalette(
    isDark = true,
    background = Color(0xFF000000),
    surface = Color(0xFF0F0F11),
    surfaceElevated = Color(0xFF18181B),
    surfaceHighlight = Color(0xFF27272A),
    border = Color(0xFF27272A),
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryDim = Color(0xFFD4D4D8),
    accentGreen = Color(0xFF22C55E),
    accentAmber = Color(0xFFEAB308),
    accentRed = Color(0xFFEF4444),
    accentPurple = Color(0xFFE4E4E7),
    accentBlue = Color(0xFFD4D4D8),
    accentTeal = Color(0xFFA1A1AA),
    textPrimary = Color(0xFFFAFAFA),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF71717A)
)

private val LocalOmniPalette = compositionLocalOf { DarkPalette }

object OmniColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.surface
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.surfaceElevated
    val SurfaceHighlight: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.surfaceHighlight
    val Border: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.border

    val Primary: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.primary
    val OnPrimary: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.onPrimary
    val PrimaryDim: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.primaryDim

    val AccentGreen: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.accentGreen
    val AccentAmber: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.accentAmber
    val AccentRed: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.accentRed
    val AccentPurple: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.accentPurple
    val AccentBlue: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.accentBlue
    val AccentTeal: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.accentTeal

    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalOmniPalette.current.textMuted

    @Composable
    @ReadOnlyComposable
    fun signalColor(rssi: Int): Color = when {
        rssi >= -55 -> AccentGreen
        rssi >= -70 -> TextPrimary
        rssi >= -82 -> AccentAmber
        else -> AccentRed
    }
}

private fun omniTypography(p: OmniPalette) = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = (-0.2).sp,
        color = p.textPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        color = p.textPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = p.textPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = p.textSecondary
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        color = p.textSecondary
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        color = p.textMuted
    )
)

@Composable
fun OmniToolTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.primaryDim,
            onSecondary = palette.onPrimary,
            tertiary = palette.textSecondary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.accentRed
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            secondary = palette.primaryDim,
            onSecondary = palette.onPrimary,
            tertiary = palette.textSecondary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.accentRed
        )
    }

    CompositionLocalProvider(LocalOmniPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = omniTypography(palette),
            content = content
        )
    }
}
