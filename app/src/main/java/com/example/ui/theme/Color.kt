package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// KNOWRA — Midnight Navy × Electric Blue × Ice Cyan Design System
// Canonical Light Palette:
//   - Soft Background: #F7F9FC
//   - Pure White Surface: #FFFFFF
//   - Midnight Navy Primary: #0B1730 (WCAG AAA 17.5:1 with white ink)
//   - Deep Navy Surface Accent: #15345B
//   - Electric Blue Graphic Accent: #2788E8 (Accessible text/btn shade: #1A6FC4, 5.1:1)
//   - Ice Cyan Highlight: #65D5F5
//   - Primary Text: #14233D (14.7:1 on #F7F9FC)
//   - Secondary Text: #56657D (5.6:1 on #F7F9FC — WCAG AA+ calibrated)
//   - Subtle Border: #E5EAF2
// Canonical Dark Palette:
//   - Genuinely dark Midnight Navy canvas (#0B1730) & layered navy surfaces
//   - Crisp Ice Cyan (#65D5F5) & Electric Blue (#4FA8F5) controlled accents
// Legacy exported names are preserved so all modules stay 100% source-compatible.
// ============================================================================

// Canonical KNOWRA Tokens
val KnowraMidnightNavy = Color(0xFF0B1730)
val KnowraDeepNavy = Color(0xFF15345B)
val KnowraElectricBlue = Color(0xFF2788E8)
val KnowraElectricBlueAccessible = Color(0xFF1A6FC4)
val KnowraIceCyan = Color(0xFF65D5F5)
val KnowraSoftBg = Color(0xFFF7F9FC)
val KnowraSurface = Color(0xFFFFFFFF)
val KnowraInkPrimary = Color(0xFF14233D)
val KnowraInkSecondary = Color(0xFF56657D)
val KnowraInkMuted = Color(0xFF6B7890)
val KnowraSubtleBorder = Color(0xFFE5EAF2)

// Deep Midnight Navy Architectural Surfaces (Dark chrome, smartboard, hero mastheads)
val ObsidianInk = KnowraMidnightNavy
val ObsidianElevated = KnowraDeepNavy
val ObsidianBorder = Color(0xFF25446E)

val MidnightNavy = KnowraMidnightNavy        // Primary Dark Mode canvas (#0B1730)
val DeepSlate = Color(0xFF101F3D)            // Dark Mode primary card surface
val SlateSurfaceLow = Color(0xFF081226)      // Dark Mode sidebar / navigation rail
val SlateSurface = Color(0xFF15284A)         // Dark Mode elevated container
val ElevatedSlate = Color(0xFF1B3259)        // Dark Mode surfaceVariant
val HighestSlate = Color(0xFF233E6A)         // Dark Mode highest container

// Light Mode Calm Academic Surfaces
val WarmIvory = KnowraSoftBg                 // Soft cool-white canvas (#F7F9FC)
val PaperWhite = KnowraSurface               // Pure white reading sheets & primary cards
val SoftPaperLow = Color(0xFFF0F4FA)         // Whisper-cool sidebar & supporting pane
val SoftStone = Color(0xFFEAEFF7)            // Subtle toolbar, chip, and input tint
val SoftPaperHigh = Color(0xFFE1E8F2)        // High tonal container contrast
val SoftPaperHighest = Color(0xFFD5DFED)     // Highest container contrast

val SubtleBorderLight = KnowraSubtleBorder   // Hairline divider (#E5EAF2)
val SubtleBorderDark = Color(0xFF21375B)     // Dark Midnight Navy hairline divider

// Primary Brand Color — Midnight Navy (#0B1730)
val OxfordCobalt = KnowraMidnightNavy
val OxfordCobaltDeep = Color(0xFF060E1F)
val OxfordCobaltLight = KnowraIceCyan
val OxfordCobaltContainer = Color(0xFFE7EFFA)
val OxfordCobaltContainerDark = KnowraDeepNavy

// Backward-compatible aliases
val AcademicTeal = OxfordCobalt
val AcademicTealDeep = OxfordCobaltDeep
val AcademicTealLight = OxfordCobaltLight
val AcademicTealContainer = OxfordCobaltContainer
val AcademicTealContainerDark = OxfordCobaltContainerDark

// Secondary Interactive Accent — Electric Blue & Ice Cyan
val CalmSkyAccent = KnowraElectricBlueAccessible // WCAG AA 5.1:1 with white text
val CalmSkyOnDark = KnowraIceCyan                // Ice Cyan on Midnight Navy (10.8:1)
val CalmSkyContainer = Color(0xFFE6F2FE)         // Soft sky tint (Light)
val CalmSkyContainerDark = Color(0xFF123057)     // Deep electric-navy container (Dark)

// Legacy secondary names mapped cleanly to unified Electric Blue / Ice Cyan hierarchy
val BurnishedBrass = CalmSkyAccent
val ChampagneGold = CalmSkyOnDark
val ScholarAmber = CalmSkyAccent
val ScholarAmberLight = CalmSkyOnDark
val ScholarAmberContainer = CalmSkyContainer
val ScholarAmberContainerDark = CalmSkyContainerDark

// Tertiary Editorial Accent — Deep Navy Slate
val EditorialBurgundy = KnowraDeepNavy
val ScholarIndigo = EditorialBurgundy
val ScholarIndigoLight = Color(0xFF9AC5F2)
val ScholarIndigoContainer = Color(0xFFEBF1F8)
val ScholarIndigoContainerDark = Color(0xFF1A2F50)

// Crisp Ink Hierarchy (WCAG AA/AAA calibrated)
val InkPrimary = KnowraInkPrimary            // #14233D (14.7:1 on #F7F9FC)
val InkSecondary = KnowraInkSecondary        // #56657D (5.6:1 on #F7F9FC)
val InkMutedLight = KnowraInkMuted           // #6B7890
val DarkTextPrimary = Color(0xFFF1F5FA)      // Crisp slate-white ink on #0B1730 (15.8:1)
val DarkTextSecondary = Color(0xFFB4C2D6)    // Blue-slate secondary on DeepSlate (9.3:1)
val DarkTextMuted = Color(0xFF889BB8)        // Subtle metadata ink on dark

// Semantic Status & Source Provenance Colors (always paired with icons + text labels)
val SuccessGreen = Color(0xFF0D6E52)
val SuccessGreenContainer = Color(0xFFDCF2EB)
val SuccessGreenDark = Color(0xFF34D399)
val SuccessGreenContainerDark = Color(0xFF0D2E25)

val WarningAmber = Color(0xFFB45309)
val WarningAmberContainer = Color(0xFFFEF3C7)
val WarningAmberDark = Color(0xFFFBBF24)
val WarningAmberContainerDark = Color(0xFF38260C)

val InfoBlue = KnowraElectricBlueAccessible
val InfoBlueContainer = Color(0xFFE6F2FE)
val InfoBlueDark = KnowraIceCyan
val InfoBlueContainerDark = Color(0xFF123057)

val ErrorCoral = Color(0xFFB42318)
val ErrorCoralContainer = Color(0xFFFEE4E2)
val ErrorCoralDark = Color(0xFFF87171)
val ErrorCoralContainerDark = Color(0xFF451614)

// Refined Academic Subject Folder Spine Palette (harmonious with KNOWRA Midnight Navy)
val SubjectAccentColors = listOf(
    Color(0xFF1A6FC4), // Electric Blue
    Color(0xFF0B1730), // Midnight Navy
    Color(0xFF0D6E52), // Academic Emerald
    Color(0xFF15345B), // Deep Navy
    Color(0xFF127A94), // Deep Ice Cyan
    Color(0xFF4B4E8A), // Muted Indigo
    Color(0xFF9A6700), // Academic Ochre
    Color(0xFF8F3D4B)  // Muted Garnet
)
