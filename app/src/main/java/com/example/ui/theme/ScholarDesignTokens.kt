package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * ScholarAI Atelier architectural spacing grid (strict 4/8dp rhythm).
 */
object ScholarSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/**
 * Crisp architectural corner geometry — sharper, more disciplined, and distinctly editorial.
 */
object ScholarRadius {
    val xs = 6.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val pill = 999.dp
}

/**
 * Restrained elevation values — rely primarily on surface contrast and sharp architectural rules.
 */
object ScholarElevation {
    val flat = 0.dp
    val subtle = 1.dp
    val raised = 3.dp
    val floating = 8.dp
}

/**
 * Standard accessible dimensions and adaptive width constraints.
 */
object ScholarSizes {
    val minTouchTarget = 48.dp
    val buttonHeight = 48.dp
    val compactButtonHeight = 40.dp
    val inputMinHeight = 52.dp
    val iconXs = 16.dp
    val iconSm = 18.dp
    val iconMd = 20.dp
    val iconLg = 24.dp
    val dividerThickness = 1.dp
    val maxReadableWidth = 760.dp
    val maxDashboardWidth = 1140.dp
}

val ScholarShapes = Shapes(
    extraSmall = RoundedCornerShape(ScholarRadius.xs),
    small = RoundedCornerShape(ScholarRadius.sm),
    medium = RoundedCornerShape(ScholarRadius.md),
    large = RoundedCornerShape(ScholarRadius.lg),
    extraLarge = RoundedCornerShape(ScholarRadius.xl)
)

@Immutable
data class ScholarSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val hairlineBorder: Color,
    val subtleSurface: Color,
    val elevatedSurface: Color,
    val mutedInk: Color,
    val obsidianSurface: Color,
    val obsidianSurfaceElevated: Color,
    val obsidianBorder: Color,
    val onObsidian: Color,
    val onObsidianMuted: Color,
    val brassAccent: Color,
    val brassOnDark: Color,
    val isDark: Boolean
)

val LightScholarSemanticColors = ScholarSemanticColors(
    success = SuccessGreen,
    onSuccess = Color.White,
    successContainer = SuccessGreenContainer,
    onSuccessContainer = Color(0xFF0C402C),
    warning = WarningAmber,
    onWarning = Color.White,
    warningContainer = WarningAmberContainer,
    onWarningContainer = Color(0xFF633B0E),
    info = InfoBlue,
    onInfo = Color.White,
    infoContainer = InfoBlueContainer,
    onInfoContainer = Color(0xFF11265C),
    hairlineBorder = SubtleBorderLight,
    subtleSurface = SoftPaperLow,
    elevatedSurface = PaperWhite,
    mutedInk = InkMutedLight,
    obsidianSurface = ObsidianInk,
    obsidianSurfaceElevated = ObsidianElevated,
    obsidianBorder = ObsidianBorder,
    onObsidian = Color(0xFFF6F4EE),
    onObsidianMuted = Color(0xFFB0BCD2),
    brassAccent = BurnishedBrass,
    brassOnDark = ChampagneGold,
    isDark = false
)

val DarkScholarSemanticColors = ScholarSemanticColors(
    success = SuccessGreenDark,
    onSuccess = Color(0xFF042619),
    successContainer = SuccessGreenContainerDark,
    onSuccessContainer = Color(0xFFA7F3D0),
    warning = WarningAmberDark,
    onWarning = Color(0xFF3A2306),
    warningContainer = WarningAmberContainerDark,
    onWarningContainer = Color(0xFFFCE2B0),
    info = InfoBlueDark,
    onInfo = Color(0xFF0A1B42),
    infoContainer = InfoBlueContainerDark,
    onInfoContainer = Color(0xFFC8DAFF),
    hairlineBorder = SubtleBorderDark,
    subtleSurface = SlateSurfaceLow,
    elevatedSurface = SlateSurface,
    mutedInk = DarkTextMuted,
    obsidianSurface = Color(0xFF0D1424),
    obsidianSurfaceElevated = Color(0xFF16213A),
    obsidianBorder = Color(0xFF2B3D61),
    onObsidian = Color(0xFFF4F6FA),
    onObsidianMuted = Color(0xFFA3B0C6),
    brassAccent = ChampagneGold,
    brassOnDark = ChampagneGold,
    isDark = true
)

val LocalScholarColors = staticCompositionLocalOf { LightScholarSemanticColors }

val MaterialTheme.scholarColors: ScholarSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalScholarColors.current
