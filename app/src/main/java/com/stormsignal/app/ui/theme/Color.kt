package com.stormsignal.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Matte Institutional Dark Palette (High-contrast card separation, zero neon glare)
val StormBgDeep = Color(0xFF070B11)
val StormBgAuroraTop = Color(0xFF0A101A)
val StormBgAuroraMid = Color(0xFF070B11)
val StormSurface = Color(0xFF151E2E)
val StormSurfaceElevated = Color(0xFF1D293D)
val StormSurfaceHighest = Color(0xFF26354E)
val StormBorder = Color(0xFF344662)
val StormBorderSubtle = Color(0xFF25344B)

val StormTextPrimary = Color(0xFFF0F5FA)
val StormTextSecondary = Color(0xFFB3C2D6)
val StormTextMuted = Color(0xFF889BB6) // >= 5.2:1 on #151E2E

// Matte Institutional Light Palette (Strong white-on-cool-slate separation)
val LightBg = Color(0xFFE9EEF5)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceElevated = Color(0xFFF3F6FB)
val LightSurfaceHighest = Color(0xFFE2E8F2)
val LightBorder = Color(0xFFBAC6D9)
val LightBorderSubtle = Color(0xFFCDD6E4)

val LightTextPrimary = Color(0xFF0D1524)
val LightTextSecondary = Color(0xFF3B485B)
val LightTextMuted = Color(0xFF56657A) // >= 5.5:1 on #FFFFFF

// Semantic Colors — Dark Mode
val BullEmerald = Color(0xFF22B086)
val BullEmeraldSoft = Color(0xFF0F2E26)
val BullEmeraldGlow = Color(0xFF5AD4AE)

val BearCrimson = Color(0xFFE06565)
val BearCrimsonSoft = Color(0xFF331A1D)
val BearCrimsonGlow = Color(0xFFF09292)

val WarnAmber = Color(0xFFDF9D38)
val WarnAmberSoft = Color(0xFF2E2311)
val WarnAmberGlow = Color(0xFFF0C06E)

val AccentCyan = Color(0xFF3A9EBA)
val AccentCyanSoft = Color(0xFF122B35)
val AccentIndigo = Color(0xFF5B97DB)
val AccentViolet = Color(0xFF7C8FC0)

// Semantic Colors — Light Mode
val LightBullEmerald = Color(0xFF0F7657)
val LightBullEmeraldSoft = Color(0xFFE6F6F0)
val LightBullEmeraldText = Color(0xFF0C6047)

val LightBearCrimson = Color(0xFFB42318)
val LightBearCrimsonSoft = Color(0xFFFDECEC)
val LightBearCrimsonText = Color(0xFF912018)

val LightWarnAmber = Color(0xFF9A5B00)
val LightWarnAmberSoft = Color(0xFFFEF4E5)
val LightWarnAmberText = Color(0xFF7C4800)

val LightInfoBlue = Color(0xFF1D4ED8)
val LightInfoBlueSoft = Color(0xFFEBF2FE)
val LightInfoBlueText = Color(0xFF1E40AF)

// Secondary Institutional Accents (retained for existing screen references)
val NeonCyan = Color(0xFF3A9EBA)
val NeonEmerald = Color(0xFF22B086)
val NeonMagenta = Color(0xFFE06565)
val NeonPurple = Color(0xFF7C8FC0)
val NeonGold = Color(0xFFDF9D38)
val NeonBlue = Color(0xFF5B97DB)

// Surface & Table Tokens
val NeonCardGradStart = Color(0xFF151F2E)
val NeonCardGradEnd = Color(0xFF101723)
val TableHeaderBg = Color(0xFF1A2537)
val TableRowAltBg = Color(0xFF131C2B)

// Chart Overlay Colors
val ChartEma20 = Color(0xFF3A9EBA)
val ChartEma50 = Color(0xFFDF9D38)
val ChartEma200 = Color(0xFF8FA0C8)
val ChartVwap = Color(0xFF5B97DB)
val ChartGrid = Color(0xFF1C2738)

@Immutable
data class StormSemanticColors(
    val isDark: Boolean,
    val bull: Color,
    val bullSoft: Color,
    val bullOnSoft: Color,
    val bear: Color,
    val bearSoft: Color,
    val bearOnSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val warnOnSoft: Color,
    val info: Color,
    val infoSoft: Color,
    val infoOnSoft: Color,
    val neutral: Color,
    val neutralSoft: Color,
    val textMuted: Color,
    val cardBorder: Color,
    val surfaceElevated: Color
)

val DarkSemanticColors = StormSemanticColors(
    isDark = true,
    bull = BullEmerald,
    bullSoft = BullEmeraldSoft,
    bullOnSoft = BullEmeraldGlow,
    bear = BearCrimson,
    bearSoft = BearCrimsonSoft,
    bearOnSoft = BearCrimsonGlow,
    warn = WarnAmber,
    warnSoft = WarnAmberSoft,
    warnOnSoft = WarnAmberGlow,
    info = AccentIndigo,
    infoSoft = Color(0xFF13263E),
    infoOnSoft = Color(0xFF8BB8EC),
    neutral = StormTextSecondary,
    neutralSoft = StormSurfaceHighest,
    textMuted = StormTextMuted,
    cardBorder = StormBorder,
    surfaceElevated = StormSurfaceElevated
)

val LightSemanticColors = StormSemanticColors(
    isDark = false,
    bull = LightBullEmerald,
    bullSoft = LightBullEmeraldSoft,
    bullOnSoft = LightBullEmeraldText,
    bear = LightBearCrimson,
    bearSoft = LightBearCrimsonSoft,
    bearOnSoft = LightBearCrimsonText,
    warn = LightWarnAmber,
    warnSoft = LightWarnAmberSoft,
    warnOnSoft = LightWarnAmberText,
    info = LightInfoBlue,
    infoSoft = LightInfoBlueSoft,
    infoOnSoft = LightInfoBlueText,
    neutral = LightTextSecondary,
    neutralSoft = LightSurfaceHighest,
    textMuted = LightTextMuted,
    cardBorder = LightBorder,
    surfaceElevated = LightSurfaceElevated
)
