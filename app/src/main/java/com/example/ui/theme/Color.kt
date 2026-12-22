package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// ScholarAI — Modern Academic / Premium Minimal Identity
// Deep Midnight Navy + Calm Sky Blue + Cool Off-White & Slate Surfaces
// Legacy exported val names retained for full source compatibility across modules.
// ============================================================================

// Signature Midnight Navy Surfaces (Dark headers, split chrome, & Dark Mode foundation)
val ObsidianInk = Color(0xFF0B1629)        // Deep Midnight Navy anchor surface
val ObsidianElevated = Color(0xFF142440)   // Elevated Midnight Navy surface
val ObsidianBorder = Color(0xFF253A5E)     // Subtle navy hairline border

val MidnightNavy = Color(0xFF081120)       // Deepest Dark Mode background
val DeepSlate = Color(0xFF0F1C32)          // Dark Mode primary card surface
val SlateSurfaceLow = Color(0xFF13223B)    // Dark Mode subtle container
val SlateSurface = Color(0xFF192B49)       // Dark Mode elevated container
val ElevatedSlate = Color(0xFF213659)      // Dark Mode surfaceVariant
val HighestSlate = Color(0xFF2B436B)       // Dark Mode highest container

// Calm Cool Off-White & Slate Light Surfaces (Modern Academic minimalism)
val WarmIvory = Color(0xFFF5F7FA)          // Calm off-white background
val PaperWhite = Color(0xFFFFFFFF)         // Clean elevated surface
val SoftPaperLow = Color(0xFFEEF2F7)       // Subtle tonal container
val SoftStone = Color(0xFFE6ECF4)          // Surface variant / gentle chip fill
val SoftPaperHigh = Color(0xFFDBE4F0)      // High container contrast
val SoftPaperHighest = Color(0xFFCFD9E8)   // Highest container contrast

val SubtleBorderLight = Color(0xFFD5DFEC)  // Crisp low-noise hairline border
val SubtleBorderDark = Color(0xFF24385A)   // Calm Midnight Navy hairline border

// Primary Brand Color — Deep Midnight Navy / Refined Cobalt-Blue
val OxfordCobalt = Color(0xFF0F274A)       // Authoritative Midnight Navy primary (Light)
val OxfordCobaltDeep = Color(0xFF0A1B35)   // Deep navy container ink
val OxfordCobaltLight = Color(0xFF60A5FA)  // Calm modern blue primary (Dark)
val OxfordCobaltContainer = Color(0xFFE0ECF9)
val OxfordCobaltContainerDark = Color(0xFF162C4F)

// Backward-compatible aliases
val AcademicTeal = OxfordCobalt
val AcademicTealDeep = OxfordCobaltDeep
val AcademicTealLight = OxfordCobaltLight
val AcademicTealContainer = OxfordCobaltContainer
val AcademicTealContainerDark = OxfordCobaltContainerDark

// Secondary Interactive Accent — Calm Modern Sky Blue (replaces old brass/gold)
val CalmSkyAccent = Color(0xFF0E5A8A)      // WCAG AAA readable sky-blue accent on light
val CalmSkyOnDark = Color(0xFF56B4F9)      // Calm crisp sky blue on Midnight Navy
val CalmSkyContainer = Color(0xFFE0F2FE)   // Soft sky container (Light)
val CalmSkyContainerDark = Color(0xFF0F2D4A) // Deep sky container (Dark)

// Legacy secondary names mapped cleanly to calm Sky Blue so every screen unifies automatically
val BurnishedBrass = CalmSkyAccent
val ChampagneGold = CalmSkyOnDark
val ScholarAmber = CalmSkyAccent
val ScholarAmberLight = CalmSkyOnDark
val ScholarAmberContainer = CalmSkyContainer
val ScholarAmberContainerDark = CalmSkyContainerDark

// Tertiary Editorial Accent — Muted Steel Indigo
val EditorialBurgundy = Color(0xFF3B4F78)
val ScholarIndigo = EditorialBurgundy
val ScholarIndigoLight = Color(0xFFA5B8E0)
val ScholarIndigoContainer = Color(0xFFE6ECF7)
val ScholarIndigoContainerDark = Color(0xFF1E2B47)

// Crisp Ink Hierarchy (WCAG AA/AAA calibrated)
val InkPrimary = Color(0xFF0F172A)
val InkSecondary = Color(0xFF475569)
val InkMutedLight = Color(0xFF64748B)
val DarkTextPrimary = Color(0xFFF1F5F9)
val DarkTextSecondary = Color(0xFF9FB2CC)
val DarkTextMuted = Color(0xFF6B81A1)

// Semantic Status & Source Provenance Colors (always paired with icons + text labels)
val SuccessGreen = Color(0xFF0E6F52)
val SuccessGreenContainer = Color(0xFFDDF3EC)
val SuccessGreenDark = Color(0xFF34D399)
val SuccessGreenContainerDark = Color(0xFF0B3126)

val WarningAmber = Color(0xFFB45309)
val WarningAmberContainer = Color(0xFFFEF3C7)
val WarningAmberDark = Color(0xFFFBBF24)
val WarningAmberContainerDark = Color(0xFF3B2809)

val InfoBlue = Color(0xFF0E5A8A)
val InfoBlueContainer = Color(0xFFE0F2FE)
val InfoBlueDark = Color(0xFF56B4F9)
val InfoBlueContainerDark = Color(0xFF0F2D4A)

val ErrorCoral = Color(0xFFB42318)
val ErrorCoralContainer = Color(0xFFFEE4E2)
val ErrorCoralDark = Color(0xFFF87171)
val ErrorCoralContainerDark = Color(0xFF451614)

// Calm Academic Subject Spine Palette (harmonious with Midnight Navy & Sky Blue)
val SubjectAccentColors = listOf(
    Color(0xFF0F274A), // Midnight Navy
    Color(0xFF0E5A8A), // Calm Sky Blue
    Color(0xFF285E61), // Deep Slate Teal
    Color(0xFF3B4F78), // Steel Indigo
    Color(0xFF176B4B), // Botanical Emerald
    Color(0xFF4A4E69), // Slate Lavender
    Color(0xFF1E4E79), // Maritime Blue
    Color(0xFF5A5278)  // Muted Dusk Violet
)
