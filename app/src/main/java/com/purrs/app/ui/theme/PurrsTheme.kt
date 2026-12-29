package com.purrs.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.purrs.app.data.PurrsAccent

/**
 * Exact minimalist Purrs color tokens extracted from styles.css.
 * Flat surfaces, hairline borders, no gradients or heavy shadows.
 */
@Immutable
data class PurrsColors(
    val bg: Color,
    val surface: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val textMuted: Color,
    val placeholder: Color,
    val bubbleOut: Color,
    val bubbleIn: Color,
    val accent: Color,
    val accentFg: Color,
    val iconActiveBg: Color,
    val quoteBg: Color,
    val quoteBorder: Color,
    val quoteSender: Color,
    val statusSent: Color,
    val statusSeen: Color,
    val statusOffline: Color,
    val statusOnline: Color,
    val toastBg: Color,
    val toastFg: Color,
    val error: Color,
    val isDark: Boolean,
)

private fun lightPurrsColors(accent: PurrsAccent): PurrsColors {
    val (bubbleOut, accentColor, iconActive) = when (accent) {
        PurrsAccent.SLATE -> Triple(Color(0xFFEBE8E1), Color(0xFF3D3B37), Color(0xFFEEECE6))
        PurrsAccent.SAGE -> Triple(Color(0xFFE2EBE4), Color(0xFF4D6B57), Color(0xFFE5EDE7))
        PurrsAccent.ROSE -> Triple(Color(0xFFF1E4E7), Color(0xFF7F545D), Color(0xFFF1E6E8))
        PurrsAccent.LAVENDER -> Triple(Color(0xFFEAE6F3), Color(0xFF61577A), Color(0xFFEBE7F3))
    }
    return PurrsColors(
        bg = Color(0xFFF7F6F3),
        surface = Color(0xFFFFFFFF),
        surfaceSubtle = Color(0xFFFBFBFA),
        border = Color(0xFFE6E3DC),
        borderStrong = Color(0xFFD4D0C7),
        text = Color(0xFF2C2B28),
        textMuted = Color(0xFF8A867E),
        placeholder = Color(0xFFB1ADA4),
        bubbleOut = bubbleOut,
        bubbleIn = Color(0xFFFFFFFF),
        accent = accentColor,
        accentFg = Color(0xFFFBFBFA),
        iconActiveBg = iconActive,
        quoteBg = Color(0x0B2C2B28),
        quoteBorder = Color(0xFFB8B3A8),
        quoteSender = Color(0xFF6B675F),
        statusSent = Color(0xFF9E9A91),
        statusSeen = Color(0xFF6D6960),
        statusOffline = Color(0xFFB8B4AB),
        statusOnline = Color(0xFF22C55E),
        toastBg = Color(0xFF3D3B37),
        toastFg = Color(0xFFF7F6F3),
        error = Color(0xFF8F4A43),
        isDark = false,
    )
}

private fun darkPurrsColors(accent: PurrsAccent): PurrsColors {
    val (bubbleOut, accentColor, iconActive) = when (accent) {
        PurrsAccent.SLATE -> Triple(Color(0xFF2D2B27), Color(0xFFD8D4CB), Color(0xFF2A2926))
        PurrsAccent.SAGE -> Triple(Color(0xFF243028), Color(0xFFA6C4B0), Color(0xFF253028))
        PurrsAccent.ROSE -> Triple(Color(0xFF332528), Color(0xFFD4A6AF), Color(0xFF322528))
        PurrsAccent.LAVENDER -> Triple(Color(0xFF2A2634), Color(0xFFBDB3D6), Color(0xFF2B2735))
    }
    return PurrsColors(
        bg = Color(0xFF181817),
        surface = Color(0xFF22211F),
        surfaceSubtle = Color(0xFF1D1C1A),
        border = Color(0xFF2E2C29),
        borderStrong = Color(0xFF3D3A35),
        text = Color(0xFFE6E3DC),
        textMuted = Color(0xFF98938A),
        placeholder = Color(0xFF68645D),
        bubbleOut = bubbleOut,
        bubbleIn = Color(0xFF21201E),
        accent = accentColor,
        accentFg = Color(0xFF181817),
        iconActiveBg = iconActive,
        quoteBg = Color(0x0FE6E3DC),
        quoteBorder = Color(0xFF635F57),
        quoteSender = Color(0xFFBDB8AE),
        statusSent = Color(0xFF7F7B73),
        statusSeen = Color(0xFFB2ADA3),
        statusOffline = Color(0xFF5A5751),
        statusOnline = Color(0xFF22C55E),
        toastBg = Color(0xFFE6E3DC),
        toastFg = Color(0xFF181817),
        error = Color(0xFFD6857D),
        isDark = true,
    )
}

val LocalPurrsColors = staticCompositionLocalOf { lightPurrsColors(PurrsAccent.SLATE) }

private val PurrsTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun PurrsTheme(
    darkMode: Boolean = false,
    accent: PurrsAccent = PurrsAccent.SLATE,
    content: @Composable () -> Unit,
) {
    val colors = if (darkMode) darkPurrsColors(accent) else lightPurrsColors(accent)

    val m3Scheme = if (darkMode) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentFg,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surfaceSubtle,
            onSurfaceVariant = colors.textMuted,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            error = colors.error,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentFg,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.surfaceSubtle,
            onSurfaceVariant = colors.textMuted,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            error = colors.error,
        )
    }

    CompositionLocalProvider(LocalPurrsColors provides colors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = PurrsTypography,
            content = content,
        )
    }
}

object PurrsThemeTokens {
    val colors: PurrsColors
        @Composable
        get() = LocalPurrsColors.current
}
