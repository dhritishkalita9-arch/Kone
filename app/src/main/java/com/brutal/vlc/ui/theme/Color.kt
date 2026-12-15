package com.brutal.vlc.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object BrutalColors {
    val WarmOffWhite = Color(0xFFF4F1EA)
    val PureWhite = Color(0xFFFFFFFF)
    val SandSurface = Color(0xFFE8E3D9)
    val PureBlack = Color(0xFF000000)
    val MutedCharcoal = Color(0xFF3A3A3A)

    val AmoledBlack = Color(0xFF000000)
    val CharcoalCard = Color(0xFF1E1E1E)
    val CharcoalAlt = Color(0xFF121212)
    val MutedLight = Color(0xFFBDBDBD)
    val DarkShadowGray = Color(0xFF3A3A3A)

    // See-through translucent Neo-Brutalist HUD tokens (~32% bar tint, ~28% controls, ~68% sheets)
    val PlayerHudSurface = Color(0x52121212)
    val PlayerHudControl = Color(0x47141414)
    val PlayerHudSheet = Color(0xB0101010)
    val PlayerHudBorder = Color(0xCCFFFFFF)
    val PlayerHudShadow = Color(0x7A000000)

    // Pop accents
    val AcidYellow = Color(0xFFFFE600)
    val ElectricMint = Color(0xFF2EFF9B)
    val NeonGreenTrack = Color(0xFF22FF66)
    val PunchPink = Color(0xFFFF2E7E)
    val BoostOrange = Color(0xFFFF7A00)
    val SignalOrange = Color(0xFFFF7A00)
    val CyanPop = Color(0xFF00E5FF)
    val CobaltBlue = Color(0xFF1E4DFF)
}

@Immutable
data class BrutalPalette(
    val isDark: Boolean,
    val isHud: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val ink: Color,
    val inkMuted: Color,
    val border: Color,
    val shadow: Color,
    val accentYellow: Color,
    val accentMint: Color,
    val accentPink: Color,
    val boostOrange: Color,
    val accentCyan: Color,
    val borderWidth: Dp,
    val cardBorderWidth: Dp,
    val shadowOffset: Dp,
)

val LightBrutalPalette = BrutalPalette(
    isDark = false,
    isHud = false,
    canvas = BrutalColors.WarmOffWhite,
    surface = BrutalColors.PureWhite,
    surfaceAlt = BrutalColors.SandSurface,
    ink = BrutalColors.PureBlack,
    inkMuted = BrutalColors.MutedCharcoal,
    border = BrutalColors.PureBlack,
    shadow = BrutalColors.PureBlack,
    accentYellow = BrutalColors.AcidYellow,
    accentMint = BrutalColors.ElectricMint,
    accentPink = BrutalColors.PunchPink,
    boostOrange = BrutalColors.BoostOrange,
    accentCyan = BrutalColors.CyanPop,
    borderWidth = 2.5.dp,
    cardBorderWidth = 3.dp,
    shadowOffset = 4.dp,
)

val DarkBrutalPalette = BrutalPalette(
    isDark = true,
    isHud = false,
    canvas = BrutalColors.AmoledBlack,
    surface = BrutalColors.CharcoalCard,
    surfaceAlt = BrutalColors.CharcoalAlt,
    ink = BrutalColors.PureWhite,
    inkMuted = BrutalColors.MutedLight,
    border = BrutalColors.PureWhite,
    shadow = BrutalColors.DarkShadowGray,
    accentYellow = BrutalColors.AcidYellow,
    accentMint = BrutalColors.ElectricMint,
    accentPink = BrutalColors.PunchPink,
    boostOrange = BrutalColors.BoostOrange,
    accentCyan = BrutalColors.CyanPop,
    borderWidth = 2.5.dp,
    cardBorderWidth = 3.dp,
    shadowOffset = 4.dp,
)

val PlayerHudBrutalPalette = BrutalPalette(
    isDark = true,
    isHud = true,
    canvas = BrutalColors.AmoledBlack,
    surface = BrutalColors.PlayerHudSurface,
    surfaceAlt = BrutalColors.PlayerHudSheet,
    ink = BrutalColors.PureWhite,
    inkMuted = BrutalColors.MutedLight,
    border = BrutalColors.PlayerHudBorder,
    shadow = BrutalColors.PlayerHudShadow,
    accentYellow = BrutalColors.AcidYellow,
    accentMint = BrutalColors.ElectricMint,
    accentPink = BrutalColors.PunchPink,
    boostOrange = BrutalColors.BoostOrange,
    accentCyan = BrutalColors.CyanPop,
    borderWidth = 1.5.dp,
    cardBorderWidth = 2.dp,
    shadowOffset = 3.dp,
)

val LocalBrutalPalette = staticCompositionLocalOf { LightBrutalPalette }
