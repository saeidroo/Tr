package com.stormsignal.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val StormDarkColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = StormBgDeep,
    primaryContainer = AccentCyanSoft,
    onPrimaryContainer = StormTextPrimary,
    secondary = BullEmerald,
    onSecondary = StormBgDeep,
    secondaryContainer = BullEmeraldSoft,
    onSecondaryContainer = BullEmeraldGlow,
    tertiary = AccentIndigo,
    onTertiary = StormBgDeep,
    background = StormBgDeep,
    onBackground = StormTextPrimary,
    surface = StormSurface,
    onSurface = StormTextPrimary,
    surfaceVariant = StormSurfaceElevated,
    onSurfaceVariant = StormTextSecondary,
    surfaceContainerLow = StormSurface,
    surfaceContainer = StormSurfaceElevated,
    surfaceContainerHigh = StormSurfaceHighest,
    outline = StormBorder,
    outlineVariant = StormBorderSubtle,
    error = BearCrimson,
    onError = StormTextPrimary,
    errorContainer = BearCrimsonSoft,
    onErrorContainer = BearCrimsonGlow
)

private val StormShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun StormSignalTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = StormDarkColorScheme,
            typography = StormTypography,
            shapes = StormShapes,
            content = content
        )
    }
}
