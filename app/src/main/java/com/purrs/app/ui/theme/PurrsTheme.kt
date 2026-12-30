package com.purrs.app.ui.theme

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.purrs.app.R
import com.purrs.app.data.ExperienceMode
import com.purrs.app.data.PurrsAccent

/**
 * Exact minimalist Purrs color tokens extracted from styles.css,
 * plus warm soft Comfort Light palette for Comfort (Old) mode.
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

/**
 * Comfort (Old) mode warm soft light palette:
 * Gentle cream/off-white background, crisp high-contrast dark text, soft warm bubbles.
 */
private fun comfortLightPurrsColors(accent: PurrsAccent): PurrsColors {
    val (bubbleOut, accentColor, iconActive) = when (accent) {
        PurrsAccent.SLATE -> Triple(Color(0xFFECE6DA), Color(0xFF38352F), Color(0xFFF1ECE1))
        PurrsAccent.SAGE -> Triple(Color(0xFFE0ECE3), Color(0xFF3F614A), Color(0xFFE6F0E8))
        PurrsAccent.ROSE -> Triple(Color(0xFFF2E2E6), Color(0xFF774B55), Color(0xFFF4E6E9))
        PurrsAccent.LAVENDER -> Triple(Color(0xFFE9E4F4), Color(0xFF594F73), Color(0xFFECE7F5))
    }
    return PurrsColors(
        bg = Color(0xFFFAF7F0),
        surface = Color(0xFFFFFFFF),
        surfaceSubtle = Color(0xFFF6F2E9),
        border = Color(0xFFE1DACD),
        borderStrong = Color(0xFFC8BFB0),
        text = Color(0xFF1C1B18),
        textMuted = Color(0xFF5E5A52),
        placeholder = Color(0xFF8F897F),
        bubbleOut = bubbleOut,
        bubbleIn = Color(0xFFFFFFFF),
        accent = accentColor,
        accentFg = Color(0xFFFFFFFF),
        iconActiveBg = iconActive,
        quoteBg = Color(0x0E1C1B18),
        quoteBorder = Color(0xFF9F988B),
        quoteSender = Color(0xFF4F4B44),
        statusSent = Color(0xFF777268),
        statusSeen = Color(0xFF4E4A42),
        statusOffline = Color(0xFFA8A297),
        statusOnline = Color(0xFF1FA650),
        toastBg = Color(0xFF2B2925),
        toastFg = Color(0xFFFAF7F0),
        error = Color(0xFF9E3B33),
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

@Volatile
private var cachedPurrsFontFamily: FontFamily? = null

/**
 * Safely resolves the bundled Inter font family on first use, validating all four
 * static TTF resources before exposing them to Compose and using OptionalLocal so
 * font resolution can never throw on startup. Falls back cleanly to SansSerif.
 */
private fun resolvePurrsFontFamily(context: Context): FontFamily {
    cachedPurrsFontFamily?.let { return it }
    val appContext = context.applicationContext
    val resolved = runCatching {
        val required = intArrayOf(
            R.font.inter_regular,
            R.font.inter_medium,
            R.font.inter_semibold,
            R.font.inter_bold,
        )
        val allLoaded = required.all { resId ->
            runCatching { ResourcesCompat.getFont(appContext, resId) }.getOrNull() != null
        }
        if (allLoaded) {
            FontFamily(
                Font(
                    resId = R.font.inter_regular,
                    weight = FontWeight.Normal,
                    style = FontStyle.Normal,
                    loadingStrategy = FontLoadingStrategy.OptionalLocal,
                ),
                Font(
                    resId = R.font.inter_medium,
                    weight = FontWeight.Medium,
                    style = FontStyle.Normal,
                    loadingStrategy = FontLoadingStrategy.OptionalLocal,
                ),
                Font(
                    resId = R.font.inter_semibold,
                    weight = FontWeight.SemiBold,
                    style = FontStyle.Normal,
                    loadingStrategy = FontLoadingStrategy.OptionalLocal,
                ),
                Font(
                    resId = R.font.inter_bold,
                    weight = FontWeight.Bold,
                    style = FontStyle.Normal,
                    loadingStrategy = FontLoadingStrategy.OptionalLocal,
                ),
            )
        } else {
            FontFamily.SansSerif
        }
    }.getOrElse { FontFamily.SansSerif }

    cachedPurrsFontFamily = resolved
    return resolved
}

private fun buildPurrsTypography(
    fontFamily: FontFamily,
    experienceMode: ExperienceMode,
    largeText: Boolean,
): Typography {
    val isComfort = experienceMode == ExperienceMode.COMFORT
    val (titleSize, titleLine) = when {
        isComfort && largeText -> 21.sp to 27.sp
        isComfort -> 19.sp to 25.sp
        largeText -> 19.sp to 25.sp
        else -> 17.sp to 22.sp
    }
    val (titleSmallSize, titleSmallLine) = when {
        isComfort && largeText -> 18.sp to 23.sp
        isComfort -> 16.5.sp to 21.5.sp
        largeText -> 16.5.sp to 21.5.sp
        else -> 15.sp to 20.sp
    }
    val (bodyLargeSize, bodyLargeLine) = when {
        isComfort && largeText -> 18.5.sp to 26.sp
        isComfort -> 16.5.sp to 23.5.sp
        largeText -> 17.5.sp to 25.sp
        else -> 15.sp to 21.5.sp
    }
    val (bodyMediumSize, bodyMediumLine) = when {
        isComfort && largeText -> 17.sp to 23.5.sp
        isComfort -> 15.5.sp to 21.5.sp
        largeText -> 15.5.sp to 21.5.sp
        else -> 14.sp to 19.5.sp
    }
    val (bodySmallSize, bodySmallLine) = when {
        isComfort && largeText -> 14.5.sp to 19.5.sp
        isComfort -> 13.sp to 18.sp
        largeText -> 13.sp to 18.sp
        else -> 12.sp to 16.sp
    }
    val (labelMediumSize, labelMediumLine) = when {
        isComfort && largeText -> 14.sp to 18.5.sp
        isComfort -> 13.sp to 17.5.sp
        largeText -> 13.sp to 17.5.sp
        else -> 12.sp to 16.sp
    }
    val (labelSmallSize, labelSmallLine) = when {
        isComfort && largeText -> 12.5.sp to 16.5.sp
        isComfort -> 11.5.sp to 15.sp
        largeText -> 11.5.sp to 15.sp
        else -> 10.5.sp to 14.sp
    }

    return Typography(
        titleMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = titleSize,
            lineHeight = titleLine,
            letterSpacing = (-0.2).sp,
        ),
        titleSmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = titleSmallSize,
            lineHeight = titleSmallLine,
            letterSpacing = (-0.2).sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = bodyLargeSize,
            lineHeight = bodyLargeLine,
            letterSpacing = (-0.05).sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = bodyMediumSize,
            lineHeight = bodyMediumLine,
        ),
        bodySmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = bodySmallSize,
            lineHeight = bodySmallLine,
        ),
        labelMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = labelMediumSize,
            lineHeight = labelMediumLine,
        ),
        labelSmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = labelSmallSize,
            lineHeight = labelSmallLine,
            letterSpacing = 0.05.sp,
        ),
    )
}

@Composable
fun PurrsTheme(
    darkMode: Boolean = false,
    accent: PurrsAccent = PurrsAccent.SLATE,
    experienceMode: ExperienceMode = ExperienceMode.CLASSIC,
    largeText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val fontFamily = remember(context.applicationContext) {
        resolvePurrsFontFamily(context)
    }

    val colors = when {
        darkMode -> darkPurrsColors(accent)
        experienceMode == ExperienceMode.COMFORT -> comfortLightPurrsColors(accent)
        else -> lightPurrsColors(accent)
    }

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

    val typography = remember(fontFamily, experienceMode, largeText) {
        buildPurrsTypography(
            fontFamily = fontFamily,
            experienceMode = experienceMode,
            largeText = largeText,
        )
    }

    CompositionLocalProvider(LocalPurrsColors provides colors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = typography,
            content = content,
        )
    }
}

object PurrsThemeTokens {
    val colors: PurrsColors
        @Composable
        get() = LocalPurrsColors.current
}
