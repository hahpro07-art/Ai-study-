package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// ScholarAI — Paper-First Academic Studio (Freenotes × awesome-design-md)
// Inspired by Notion/DESIGN.md + Claude/DESIGN.md on GitHub (VoltAgent)
// Pure Paper White + Warm Parchment + Signal Blue + Warm Charcoal Dark Mode
// Legacy exported val names retained for full source compatibility across modules.
// ============================================================================

// High-Contrast Architectural Ink Surfaces (Final Answer callouts, dark chrome accents)
val ObsidianInk = Color(0xFF1F2328)        // Refined warm charcoal ink surface
val ObsidianElevated = Color(0xFF2B3036)   // Elevated charcoal surface
val ObsidianBorder = Color(0xFF3C424A)     // Calm hairline border on dark callouts

val MidnightNavy = Color(0xFF141413)       // Warm literary charcoal Dark Mode canvas
val DeepSlate = Color(0xFF1D1C1A)          // Dark Mode primary card surface
val SlateSurfaceLow = Color(0xFF181715)    // Dark Mode subtle container
val SlateSurface = Color(0xFF23221F)       // Dark Mode elevated container
val ElevatedSlate = Color(0xFF2B2A26)      // Dark Mode surfaceVariant
val HighestSlate = Color(0xFF35332E)       // Dark Mode highest container

// Light Paper-First Surfaces (Notion Canvas + Claude Warm Parchment)
val WarmIvory = Color(0xFFFAF9F5)          // Calm warm parchment background
val PaperWhite = Color(0xFFFFFFFF)         // Pure paper sheet / card surface
val SoftPaperLow = Color(0xFFF5F4ED)       // Warm parchment sidebar & subtle fill
val SoftStone = Color(0xFFF0EEE6)          // Linen surface variant / gentle chip fill
val SoftPaperHigh = Color(0xFFEAE7DE)      // High container contrast
val SoftPaperHighest = Color(0xFFE2DFD5)   // Highest container contrast

val SubtleBorderLight = Color(0xFFE6DFD8)  // Whisper-thin warm paper hairline border
val SubtleBorderDark = Color(0xFF33312C)   // Calm warm charcoal hairline border

// Primary Brand Color — Notion-inspired Deep Signal Blue (WCAG AAA 7.3:1 with white text)
val OxfordCobalt = Color(0xFF0055AA)       // Crisp academic Signal Blue primary (Light)
val OxfordCobaltDeep = Color(0xFF003E7D)   // Deep Signal Blue ink on selected rows
val OxfordCobaltLight = Color(0xFF60AEFA)  // Accessible sky-blue primary (Dark)
val OxfordCobaltContainer = Color(0xFFE6F3FE) // Ice Blue soft tint (Light)
val OxfordCobaltContainerDark = Color(0xFF132C4A) // Deep sky tint (Dark)

// Backward-compatible aliases
val AcademicTeal = OxfordCobalt
val AcademicTealDeep = OxfordCobaltDeep
val AcademicTealLight = OxfordCobaltLight
val AcademicTealContainer = OxfordCobaltContainer
val AcademicTealContainerDark = OxfordCobaltContainerDark

// Secondary Interactive Accent — Signal Blue Link / Accent (WCAG AA+ 5.4:1 with white)
val CalmSkyAccent = Color(0xFF0066C4)      // Interactive blue accent on light
val CalmSkyOnDark = Color(0xFF66B2FF)      // Crisp accessible blue on dark surfaces
val CalmSkyContainer = Color(0xFFE6F3FE)   // Ice Blue soft container (Light)
val CalmSkyContainerDark = Color(0xFF132C4A) // Deep sky container (Dark)

// Legacy secondary names mapped cleanly so every screen unifies automatically
val BurnishedBrass = CalmSkyAccent
val ChampagneGold = CalmSkyOnDark
val ScholarAmber = CalmSkyAccent
val ScholarAmberLight = CalmSkyOnDark
val ScholarAmberContainer = CalmSkyContainer
val ScholarAmberContainerDark = CalmSkyContainerDark

// Tertiary Editorial Accent — Muted Warm Slate / Sage Ink
val EditorialBurgundy = Color(0xFF4A5568)
val ScholarIndigo = EditorialBurgundy
val ScholarIndigoLight = Color(0xFFB3C0D1)
val ScholarIndigoContainer = Color(0xFFECEEF2)
val ScholarIndigoContainerDark = Color(0xFF262A30)

// Crisp Ink Hierarchy (Warm Charcoal / Graphite — WCAG AA/AAA calibrated)
val InkPrimary = Color(0xFF141413)         // Book-print warm near-black ink
val InkSecondary = Color(0xFF5E5D59)       // Warm graphite secondary text
val InkMutedLight = Color(0xFF78736F)      // Pencil muted caption ink
val DarkTextPrimary = Color(0xFFF5F4ED)    // Warm parchment ink on dark
val DarkTextSecondary = Color(0xFFB5B2A8)  // Soft muted parchment on dark
val DarkTextMuted = Color(0xFF8C887E)      // Subtle metadata ink on dark

// Semantic Status & Source Provenance Colors (always paired with icons + text labels)
val SuccessGreen = Color(0xFF0E6F52)
val SuccessGreenContainer = Color(0xFFDDF3EC)
val SuccessGreenDark = Color(0xFF34D399)
val SuccessGreenContainerDark = Color(0xFF0F2E24)

val WarningAmber = Color(0xFFB45309)
val WarningAmberContainer = Color(0xFFFEF3C7)
val WarningAmberDark = Color(0xFFFBBF24)
val WarningAmberContainerDark = Color(0xFF3A270B)

val InfoBlue = Color(0xFF0066C4)
val InfoBlueContainer = Color(0xFFE6F3FE)
val InfoBlueDark = Color(0xFF60AEFA)
val InfoBlueContainerDark = Color(0xFF132C4A)

val ErrorCoral = Color(0xFFB42318)
val ErrorCoralContainer = Color(0xFFFEE4E2)
val ErrorCoralDark = Color(0xFFF87171)
val ErrorCoralContainerDark = Color(0xFF451614)

// Calm Paper-Friendly Subject Folder Spine Palette (inspired by stationery tabs)
val SubjectAccentColors = listOf(
    Color(0xFF0066C4), // Signal Blue
    Color(0xFF0E6F52), // Sage Emerald
    Color(0xFFC96442), // Warm Terracotta (Claude-inspired)
    Color(0xFF4A5568), // Warm Slate
    Color(0xFF286C7A), // Muted Teal
    Color(0xFF6B4E9B), // Soft Iris
    Color(0xFF9A6700), // Ochre Honey
    Color(0xFF5E5D59)  // Graphite
)
