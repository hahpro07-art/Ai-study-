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
 * KNOWRA layout grid. 8dp increments for layout, 4dp solely for tight inline details.
 */
object ScholarSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 16.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 24.dp
    val xxl = 32.dp
    val section = 40.dp
    val page = 48.dp
}

/**
 * Soft, modern rounded-rectangle geometry across buttons, chips, and containers.
 */
object ScholarRadius {
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 24.dp
    val pill = 999.dp
}

/**
 * Restrained elevation values — rely primarily on calm surface contrast and subtle hairlines.
 */
object ScholarElevation {
    val flat = 0.dp
    val subtle = 1.dp
    val raised = 2.dp
    val floating = 8.dp
}

/**
 * Standard accessible dimensions and adaptive width constraints.
 */
object ScholarSizes {
    val minTouchTarget = 48.dp
    val buttonHeight = 48.dp
    val compactButtonHeight = 40.dp
    val inputMinHeight = 56.dp
    val iconXs = 16.dp
    val iconSm = 16.dp
    val iconMd = 24.dp
    val iconLg = 24.dp
    val dividerThickness = 1.dp
    val maxReadableWidth = 760.dp
    val maxPopoverWidth = 680.dp
    val maxUtilityWidth = 544.dp
    val maxDashboardWidth = 1140.dp
}

const val SCHOLAR_LAYOUT_GRID_DP = 8

object ScholarSurfaces {
    val canvas: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.background
    val supporting: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerLow
    val content: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface
    val toolbar: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainer
    val overlay: Color @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh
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
) {
    /** Canonical aliases for new Modern Academic UI modules. */
    val skyAccent: Color get() = brassAccent
    val skyOnDark: Color get() = brassOnDark
    val documentGrounded: Color get() = success
    val documentGroundedContainer: Color get() = successContainer
    val generalKnowledge: Color get() = warning
    val generalKnowledgeContainer: Color get() = warningContainer
    val processingActive: Color get() = info
    val processingActiveContainer: Color get() = infoContainer
}

val LightScholarSemanticColors = ScholarSemanticColors(
    success = SuccessGreen,
    onSuccess = Color.White,
    successContainer = SuccessGreenContainer,
    onSuccessContainer = Color(0xFF064E3B),
    warning = WarningAmber,
    onWarning = Color.White,
    warningContainer = WarningAmberContainer,
    onWarningContainer = Color(0xFF78350F),
    info = InfoBlue,
    onInfo = Color.White,
    infoContainer = InfoBlueContainer,
    onInfoContainer = Color(0xFF004587),
    hairlineBorder = SubtleBorderLight,
    subtleSurface = SoftPaperLow,
    elevatedSurface = PaperWhite,
    mutedInk = InkMutedLight,
    obsidianSurface = ObsidianInk,
    obsidianSurfaceElevated = ObsidianElevated,
    obsidianBorder = ObsidianBorder,
    onObsidian = Color(0xFFF1F5F9),
    onObsidianMuted = Color(0xFFB4C2D6),
    brassAccent = CalmSkyAccent,
    brassOnDark = CalmSkyOnDark,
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
    onWarningContainer = Color(0xFFFDE68A),
    info = InfoBlueDark,
    onInfo = Color(0xFF06213D),
    infoContainer = InfoBlueContainerDark,
    onInfoContainer = Color(0xFFD6ECFF),
    hairlineBorder = SubtleBorderDark,
    subtleSurface = SlateSurfaceLow,
    elevatedSurface = SlateSurface,
    mutedInk = DarkTextMuted,
    obsidianSurface = DeepSlate,
    obsidianSurfaceElevated = SlateSurface,
    obsidianBorder = SubtleBorderDark,
    onObsidian = DarkTextPrimary,
    onObsidianMuted = DarkTextSecondary,
    brassAccent = CalmSkyOnDark,
    brassOnDark = CalmSkyOnDark,
    isDark = true
)

val LocalScholarColors = staticCompositionLocalOf { LightScholarSemanticColors }

val MaterialTheme.scholarColors: ScholarSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalScholarColors.current

/**
 * Semantic dark-board tokens for the Classroom Board workspace,
 * aligned with the KNOWRA Midnight Navy × Electric Blue × Ice Cyan identity.
 */
object ScholarClassroomPalette {
    val statusInk = Color(0xFFEAF3FC)
    val iconMuted = Color(0xFF65D5F5)
    val captionSurface = Color(0xFF101F3D)
    val captionInk = Color(0xFFF1F5FA)
}
