package com.stormsignal.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val StormDarkColorScheme = darkColorScheme(
    primary = BullEmerald,
    onPrimary = StormBgDeep,
    primaryContainer = BullEmeraldSoft,
    onPrimaryContainer = BullEmeraldGlow,
    secondary = AccentIndigo,
    onSecondary = StormBgDeep,
    secondaryContainer = Color(0xFF13263E),
    onSecondaryContainer = Color(0xFF8BB8EC),
    tertiary = WarnAmber,
    onTertiary = StormBgDeep,
    tertiaryContainer = WarnAmberSoft,
    onTertiaryContainer = WarnAmberGlow,
    background = StormBgDeep,
    onBackground = StormTextPrimary,
    surface = StormSurface,
    onSurface = StormTextPrimary,
    surfaceVariant = StormSurfaceElevated,
    onSurfaceVariant = StormTextSecondary,
    surfaceContainerLow = StormSurface,
    surfaceContainer = StormSurfaceElevated,
    surfaceContainerHigh = StormSurfaceHighest,
    surfaceContainerHighest = StormSurfaceHighest,
    outline = StormBorder,
    outlineVariant = StormBorderSubtle,
    error = BearCrimson,
    onError = StormBgDeep,
    errorContainer = BearCrimsonSoft,
    onErrorContainer = BearCrimsonGlow
)

private val StormLightColorScheme = lightColorScheme(
    primary = LightBullEmerald,
    onPrimary = Color.White,
    primaryContainer = LightBullEmeraldSoft,
    onPrimaryContainer = LightBullEmeraldText,
    secondary = LightInfoBlue,
    onSecondary = Color.White,
    secondaryContainer = LightInfoBlueSoft,
    onSecondaryContainer = LightInfoBlueText,
    tertiary = LightWarnAmber,
    onTertiary = Color.White,
    tertiaryContainer = LightWarnAmberSoft,
    onTertiaryContainer = LightWarnAmberText,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceElevated,
    surfaceContainerHigh = LightSurfaceHighest,
    surfaceContainerHighest = LightSurfaceHighest,
    outline = LightBorder,
    outlineVariant = LightBorderSubtle,
    error = LightBearCrimson,
    onError = Color.White,
    errorContainer = LightBearCrimsonSoft,
    onErrorContainer = LightBearCrimsonText
)

private val StormShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

val LocalStormColors = staticCompositionLocalOf { DarkSemanticColors }

object StormTheme {
    val colors: StormSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalStormColors.current
}

@Composable
fun StormSignalTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StormDarkColorScheme else StormLightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalStormColors provides semanticColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StormTypography,
            shapes = StormShapes,
            content = content
        )
    }
}
