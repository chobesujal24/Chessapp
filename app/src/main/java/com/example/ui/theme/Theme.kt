package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

val LocalAcasTheme = compositionLocalOf { AcasAppThemes.first() }

private fun buildExpressiveColorScheme(palette: AcasAppThemePalette): ColorScheme = if (palette.isDark) {
    darkColorScheme(
        primary = palette.accentPrimary,
        onPrimary = palette.onAccent,
        primaryContainer = palette.accentContainer,
        onPrimaryContainer = palette.accentBright,
        secondary = palette.secondary,
        onSecondary = Color(0xFF071E36),
        secondaryContainer = palette.surfaceHigh,
        onSecondaryContainer = palette.secondary,
        tertiary = palette.tertiary,
        onTertiary = Color(0xFF2D1605),
        tertiaryContainer = palette.surfaceContainer,
        onTertiaryContainer = palette.tertiary,
        background = palette.bgMid,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceContainer,
        onSurfaceVariant = palette.textSecondary,
        surfaceContainerLowest = palette.bgDeep,
        surfaceContainerLow = palette.surface,
        surfaceContainer = palette.surfaceContainer,
        surfaceContainerHigh = palette.surfaceHigh,
        surfaceContainerHighest = palette.surfaceHighest,
        inverseSurface = Color(0xFFE8EEF7),
        inverseOnSurface = Color(0xFF111722),
        outline = palette.outline,
        outlineVariant = palette.outlineSubtle,
        error = palette.danger,
        onError = Color(0xFF330A0D),
        errorContainer = palette.dangerContainer,
        onErrorContainer = palette.danger
    )
} else {
    lightColorScheme(
        primary = palette.accentPrimary,
        onPrimary = palette.onAccent,
        primaryContainer = palette.accentContainer,
        onPrimaryContainer = Color(0xFF16326E),
        secondary = palette.secondary,
        onSecondary = Color.White,
        secondaryContainer = palette.accentContainer,
        onSecondaryContainer = palette.accentBright,
        tertiary = palette.tertiary,
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFEF3E7),
        onTertiaryContainer = Color(0xFF8A4319),
        background = palette.bgMid,
        onBackground = palette.textPrimary,
        surface = Color(0xFFFFFFFF),
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceContainer,
        onSurfaceVariant = palette.textSecondary,
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF8FAFC),
        surfaceContainer = Color(0xFFF1F5F9),
        surfaceContainerHigh = palette.surfaceHigh,
        surfaceContainerHighest = palette.surfaceHighest,
        inverseSurface = Color(0xFF161E2E),
        inverseOnSurface = Color(0xFFF1F5F9),
        outline = palette.outline,
        outlineVariant = palette.outlineSubtle,
        error = palette.danger,
        onError = Color.White,
        errorContainer = palette.dangerContainer,
        onErrorContainer = Color(0xFF9F1239)
    )
}

private val AcasExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun AcasMobileTheme(
    appThemeId: String = "soft_pastel_light",
    fontChoice: AcasFontChoice = AcasFontChoice.PLUS_JAKARTA_SANS,
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val palette = remember(appThemeId) { appThemeById(appThemeId) }
    val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (palette.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        remember(palette) { buildExpressiveColorScheme(palette) }
    }
    val typography = remember(fontChoice) { buildAcasTypography(fontChoice) }

    CompositionLocalProvider(LocalAcasTheme provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AcasExpressiveShapes,
            content = content
        )
    }
}
