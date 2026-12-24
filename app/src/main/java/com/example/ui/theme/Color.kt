package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// KNOWRA — Unified Midnight Navy × Electric Blue × Ice Cyan Design System
// Single source of truth for Light Mode and Dark Mode across all screens:
//   - Light Mode: Soft neutral canvas (#F7F9FC), crisp white sheets (#FFFFFF),
//     Midnight Navy primary (#0B1730, WCAG AAA 17.5:1), accessible Electric Blue
//     interactive accents (#1A6FC4, WCAG AA 5.1:1 on white; vivid #2788E8 for
//     non-text highlights/indicators), Ice Cyan highlights (#65D5F5).
//   - Dark Mode: Deep Midnight Navy canvas (#0B1730), layered navy surfaces
//     (#081226 / #101F3D / #15284A / #1B3259 / #233E6A), crisp off-white ink
//     (#F1F5FA, 15.8:1), Ice Cyan primary (#65D5F5) & Electric Blue (#4FA8F5).
// Legacy val names are retained and mapped directly to this unified palette
// so every existing screen inherits consistent colors without regressions.
// ============================================================================

// Canonical KNOWRA Brand Tokens
val KnowraMidnightNavy = Color(0xFF0B1730)     // Primary brand anchor (Light primary / Dark canvas)
val KnowraDeepNavy = Color(0xFF15345B)         // Secondary deep navy container / structural accent
val KnowraElectricBlue = Color(0xFF2788E8)     // Vivid Electric Blue (icons, rings, charts, accents)
val KnowraElectricBlueAccessible = Color(0xFF1A6FC4) // WCAG AA 5.1:1 Electric Blue for text/buttons on white
val KnowraIceCyan = Color(0xFF65D5F5)          // Luminous Ice Cyan highlight & dark-mode primary
val KnowraSoftBg = Color(0xFFF7F9FC)           // Light Mode soft neutral canvas
val KnowraSurface = Color(0xFFFFFFFF)          // Pure white reading sheets & primary cards
val KnowraSubtleBorder = Color(0xFFE5EAF2)     // Clean hairline divider (Light)
val KnowraInkPrimary = Color(0xFF14233D)       // Primary readable navy ink (Light)
val KnowraInkSecondary = Color(0xFF56657D)     // WCAG AA 5.6:1 calibrated secondary ink (Light)

// Deep Midnight Navy Architectural Surfaces (Dark chrome, callouts, smartboard)
val ObsidianInk = KnowraMidnightNavy           // Deep Midnight Navy surface
val ObsidianElevated = KnowraDeepNavy          // Elevated Midnight Navy surface
val ObsidianBorder = Color(0xFF264066)         // Subtle navy hairline border

val MidnightNavy = KnowraMidnightNavy          // Primary Dark Mode canvas (#0B1730)
val DeepSlate = Color(0xFF101F3D)              // Dark Mode primary card surface
val SlateSurfaceLow = Color(0xFF081226)        // Dark Mode sidebar / navigation rail
val SlateSurface = Color(0xFF15284A)           // Dark Mode elevated container
val ElevatedSlate = Color(0xFF1B3259)          // Dark Mode surfaceVariant
val HighestSlate = Color(0xFF233E6A)           // Dark Mode highest container

// Light Mode Neutral Surfaces (Calm Soft Gray Canvas + Crisp White Reading Sheets)
val WarmIvory = KnowraSoftBg                   // App canvas (#F7F9FC)
val PaperWhite = KnowraSurface                 // Pure white reading sheets & primary cards
val SoftPaperLow = Color(0xFFF1F5FA)           // Subtle sidebar & supporting pane
val SoftStone = Color(0xFFEBEEF5)              // Subtle toolbar, chip, and input tint
val SoftPaperHigh = Color(0xFFE2E8F2)          // High tonal container contrast
val SoftPaperHighest = Color(0xFFD5DDEB)       // Highest container contrast

val SubtleBorderLight = KnowraSubtleBorder     // Crisp neutral hairline divider (#E5EAF2)
val SubtleBorderDark = Color(0xFF223759)       // Crisp Midnight Navy hairline divider

// Primary Brand Color — Midnight Navy (Light) / Ice Cyan (Dark)
val OxfordCobalt = KnowraMidnightNavy          // Authoritative Midnight Navy primary (Light)
val OxfordCobaltDeep = Color(0xFF071022)       // Deepest Midnight Navy ink on selected containers
val OxfordCobaltLight = KnowraIceCyan          // Luminous Ice Cyan primary (Dark)
val OxfordCobaltContainer = Color(0xFFE6EFFA)  // Crisp Navy-Blue container tint (Light)
val OxfordCobaltContainerDark = KnowraDeepNavy // Deep Navy container (Dark)

// Backward-compatible aliases
val AcademicTeal = OxfordCobalt
val AcademicTealDeep = OxfordCobaltDeep
val AcademicTealLight = OxfordCobaltLight
val AcademicTealContainer = OxfordCobaltContainer
val AcademicTealContainerDark = OxfordCobaltContainerDark

// Secondary Interactive Accent — Electric Blue (WCAG AA+ 5.1:1 on white)
val CalmSkyAccent = KnowraElectricBlueAccessible // Accessible Electric Blue (Light buttons/text)
val CalmSkyOnDark = KnowraIceCyan                // Luminous Ice Cyan on Dark (#65D5F5)
val CalmSkyContainer = Color(0xFFE4F2FD)         // Whisper-soft Electric Blue tint (Light)
val CalmSkyContainerDark = Color(0xFF102A4F)     // Deep Electric-Navy container (Dark)

// Legacy secondary names mapped cleanly to unified Electric Blue / Ice Cyan hierarchy
val BurnishedBrass = CalmSkyAccent
val ChampagneGold = CalmSkyOnDark
val ScholarAmber = CalmSkyAccent
val ScholarAmberLight = CalmSkyOnDark
val ScholarAmberContainer = CalmSkyContainer
val ScholarAmberContainerDark = CalmSkyContainerDark

// Tertiary Structural Accent — Deep Navy / Cool Slate
val EditorialBurgundy = KnowraDeepNavy
val ScholarIndigo = EditorialBurgundy
val ScholarIndigoLight = Color(0xFF9FB8DA)
val ScholarIndigoContainer = Color(0xFFECF1F7)
val ScholarIndigoContainerDark = Color(0xFF1A2C4A)

// Crisp Ink Hierarchy (WCAG AA/AAA calibrated)
val InkPrimary = KnowraInkPrimary              // 14.7:1 on #F7F9FC
val InkSecondary = KnowraInkSecondary          // 5.6:1 on #F7F9FC
val InkMutedLight = Color(0xFF6B7890)          // Subtle metadata ink
val DarkTextPrimary = Color(0xFFF1F5FA)        // 15.8:1 on #0B1730
val DarkTextSecondary = Color(0xFFB4C2D6)      // 9.3:1 on #101F3D
val DarkTextMuted = Color(0xFF8395B0)          // Subtle metadata ink on dark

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
val InfoBlueContainer = Color(0xFFE4F2FD)
val InfoBlueDark = KnowraIceCyan
val InfoBlueContainerDark = Color(0xFF102A4F)

val ErrorCoral = Color(0xFFB42318)
val ErrorCoralContainer = Color(0xFFFEE4E2)
val ErrorCoralDark = Color(0xFFF87171)
val ErrorCoralContainerDark = Color(0xFF451614)

// Refined Academic Subject Folder Spine Palette (coordinated with Midnight Navy × Electric Blue × Ice Cyan)
val SubjectAccentColors = listOf(
    KnowraElectricBlueAccessible, // Accessible Electric Blue
    KnowraMidnightNavy,           // Midnight Navy
    Color(0xFF0D6E52),            // Academic Emerald
    KnowraDeepNavy,               // Deep Navy
    Color(0xFF0E7490),            // Deep Ice Cyan-Teal
    Color(0xFF3B5B8C),            // Steel Blue
    Color(0xFF9A6700),            // Academic Ochre
    Color(0xFF8F3D4B)             // Muted Garnet
)
