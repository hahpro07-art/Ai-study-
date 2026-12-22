package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// ScholarAI — Midnight Navy × Calm Sky Blue Academic Studio
// Refined editorial hierarchy:
//   - Light Mode: Crisp alabaster canvas (#FAF9F5), pure white reading sheets,
//     cool slate-blue chrome, Midnight Navy primary (#0F2547, WCAG AAA 14.8:1),
//     restrained Calm Sky Blue interactive accents (#0066C4, WCAG AA+ 5.4:1).
//   - Dark Mode: Deep Midnight Navy canvas (#091221), layered Navy-Slate
//     surfaces (#101C30 / #16253D), crisp slate-white ink, Calm Sky Blue (#67B7FA).
// Legacy exported val names retained for full source compatibility across modules.
// ============================================================================

// Deep Midnight Navy Architectural Surfaces (High-contrast callouts, dark chrome, smartboard)
val ObsidianInk = Color(0xFF0E1B2F)        // Deep Midnight Navy surface
val ObsidianElevated = Color(0xFF162844)   // Elevated Midnight Navy surface
val ObsidianBorder = Color(0xFF284166)     // Calm slate-navy hairline border

val MidnightNavy = Color(0xFF091221)       // Primary Dark Mode Midnight Navy canvas
val DeepSlate = Color(0xFF101C30)          // Dark Mode primary card surface
val SlateSurfaceLow = Color(0xFF0C1728)    // Dark Mode sidebar / navigation rail
val SlateSurface = Color(0xFF16253D)       // Dark Mode elevated container
val ElevatedSlate = Color(0xFF1E304C)      // Dark Mode surfaceVariant
val HighestSlate = Color(0xFF283D5E)       // Dark Mode highest container

// Light Mode Academic Surfaces (Calm Alabaster + Crisp White Reading Sheets + Cool Slate Chrome)
val WarmIvory = Color(0xFFFAF9F5)          // Calm alabaster app canvas
val PaperWhite = Color(0xFFFFFFFF)         // Pure white reading sheets & primary cards
val SoftPaperLow = Color(0xFFF3F6FA)       // Cool slate-tinted sidebar & supporting pane
val SoftStone = Color(0xFFEBF0F6)          // Subtle toolbar, chip, and input tint
val SoftPaperHigh = Color(0xFFE2E8F0)      // High tonal container contrast
val SoftPaperHighest = Color(0xFFD6DFEB)   // Highest container contrast

val SubtleBorderLight = Color(0xFFDCE3ED)  // Crisp cool-slate hairline divider
val SubtleBorderDark = Color(0xFF223550)   // Crisp Midnight Navy hairline divider

// Primary Brand Color — True Midnight Navy (WCAG AAA 14.8:1 with white text)
val OxfordCobalt = Color(0xFF0F2547)       // Authoritative Midnight Navy primary (Light)
val OxfordCobaltDeep = Color(0xFF091830)   // Deepest Midnight Navy ink on selected rows
val OxfordCobaltLight = Color(0xFF7CC4FA)  // Calm Sky Blue primary (Dark)
val OxfordCobaltContainer = Color(0xFFE7EFFA) // Crisp Navy-Sky tint (Light)
val OxfordCobaltContainerDark = Color(0xFF142A4A) // Subtle Navy-Sky tint (Dark)

// Backward-compatible aliases
val AcademicTeal = OxfordCobalt
val AcademicTealDeep = OxfordCobaltDeep
val AcademicTealLight = OxfordCobaltLight
val AcademicTealContainer = OxfordCobaltContainer
val AcademicTealContainerDark = OxfordCobaltContainerDark

// Secondary Interactive Accent — Calm Sky Blue (WCAG AA+ 5.4:1 with white text)
val CalmSkyAccent = Color(0xFF0066C4)      // Restrained Calm Sky Blue accent (Light)
val CalmSkyOnDark = Color(0xFF67B7FA)      // Crisp accessible Calm Sky Blue (Dark)
val CalmSkyContainer = Color(0xFFE6F1FC)   // Whisper-soft Sky Blue container (Light)
val CalmSkyContainerDark = Color(0xFF102A49) // Deep Sky-Navy container (Dark)

// Legacy secondary names mapped cleanly to unified Calm Sky Blue hierarchy
val BurnishedBrass = CalmSkyAccent
val ChampagneGold = CalmSkyOnDark
val ScholarAmber = CalmSkyAccent
val ScholarAmberLight = CalmSkyOnDark
val ScholarAmberContainer = CalmSkyContainer
val ScholarAmberContainerDark = CalmSkyContainerDark

// Tertiary Editorial Accent — Cool Slate Steel
val EditorialBurgundy = Color(0xFF3E5066)
val ScholarIndigo = EditorialBurgundy
val ScholarIndigoLight = Color(0xFFA9BCD4)
val ScholarIndigoContainer = Color(0xFFECEFF4)
val ScholarIndigoContainerDark = Color(0xFF202D40)

// Crisp Ink Hierarchy (Navy-Charcoal / Cool Slate — WCAG AA/AAA calibrated)
val InkPrimary = Color(0xFF0D1726)         // Deep navy-charcoal primary ink (16.9:1 on #FAF9F5)
val InkSecondary = Color(0xFF475569)       // Cool slate secondary text (7.2:1 on #FAF9F5)
val InkMutedLight = Color(0xFF64748B)      // Calm metadata ink
val DarkTextPrimary = Color(0xFFF1F5F9)    // Crisp slate-white ink on Midnight Navy (17.1:1)
val DarkTextSecondary = Color(0xFFB4C2D6)  // Calm blue-slate secondary on DeepSlate (9.1:1)
val DarkTextMuted = Color(0xFF8395AE)      // Subtle metadata ink on dark

// Semantic Status & Source Provenance Colors (always paired with icons + text labels)
val SuccessGreen = Color(0xFF0D6E52)
val SuccessGreenContainer = Color(0xFFDCF2EB)
val SuccessGreenDark = Color(0xFF34D399)
val SuccessGreenContainerDark = Color(0xFF0D2E25)

val WarningAmber = Color(0xFFB45309)
val WarningAmberContainer = Color(0xFFFEF3C7)
val WarningAmberDark = Color(0xFFFBBF24)
val WarningAmberContainerDark = Color(0xFF38260C)

val InfoBlue = Color(0xFF0066C4)
val InfoBlueContainer = Color(0xFFE6F1FC)
val InfoBlueDark = Color(0xFF67B7FA)
val InfoBlueContainerDark = Color(0xFF102A49)

val ErrorCoral = Color(0xFFB42318)
val ErrorCoralContainer = Color(0xFFFEE4E2)
val ErrorCoralDark = Color(0xFFF87171)
val ErrorCoralContainerDark = Color(0xFF451614)

// Refined Academic Subject Folder Spine Palette (calm, harmonious with Midnight Navy)
val SubjectAccentColors = listOf(
    Color(0xFF0066C4), // Calm Sky Blue
    Color(0xFF0F2547), // Midnight Navy
    Color(0xFF0D6E52), // Academic Emerald
    Color(0xFF3E5066), // Steel Slate
    Color(0xFF1E6B7B), // Deep Cyan-Slate
    Color(0xFF5A4E8C), // Muted Indigo
    Color(0xFF9A6700), // Academic Ochre
    Color(0xFF8F3D4B)  // Muted Garnet
)
