package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightStudyColorScheme = lightColorScheme(
    primary = KnowraMidnightNavy,
    onPrimary = Color.White,
    primaryContainer = OxfordCobaltContainer,
    onPrimaryContainer = OxfordCobaltDeep,
    secondary = CalmSkyAccent,
    onSecondary = Color.White,
    secondaryContainer = CalmSkyContainer,
    onSecondaryContainer = Color(0xFF0A437E),
    tertiary = KnowraDeepNavy,
    onTertiary = Color.White,
    tertiaryContainer = ScholarIndigoContainer,
    onTertiaryContainer = KnowraInkPrimary,
    background = KnowraSoftBg,
    onBackground = KnowraInkPrimary,
    surface = KnowraSurface,
    onSurface = KnowraInkPrimary,
    surfaceVariant = SoftStone,
    onSurfaceVariant = KnowraInkSecondary,
    surfaceContainerLowest = KnowraSurface,
    surfaceContainerLow = SoftPaperLow,
    surfaceContainer = SoftStone,
    surfaceContainerHigh = SoftPaperHigh,
    surfaceContainerHighest = SoftPaperHighest,
    outline = Color(0xFF94A3B8),
    outlineVariant = KnowraSubtleBorder,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorCoralContainer,
    onErrorContainer = Color(0xFF7A271A)
)

private val DarkStudyColorScheme = darkColorScheme(
    primary = KnowraIceCyan,
    onPrimary = KnowraMidnightNavy,
    primaryContainer = KnowraDeepNavy,
    onPrimaryContainer = Color(0xFFE6F4FF),
    secondary = Color(0xFF4FA8F5),
    onSecondary = KnowraMidnightNavy,
    secondaryContainer = CalmSkyContainerDark,
    onSecondaryContainer = Color(0xFFD6EEFF),
    tertiary = ScholarIndigoLight,
    onTertiary = KnowraMidnightNavy,
    tertiaryContainer = ScholarIndigoContainerDark,
    onTertiaryContainer = Color(0xFFE2ECF7),
    background = KnowraMidnightNavy,
    onBackground = DarkTextPrimary,
    surface = DeepSlate,
    onSurface = DarkTextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = SlateSurfaceLow,
    surfaceContainerLow = Color(0xFF0E1B34),
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = HighestSlate,
    outline = Color(0xFF3A547A),
    outlineVariant = SubtleBorderDark,
    error = ErrorCoralDark,
    onError = Color(0xFF451210),
    errorContainer = ErrorCoralContainerDark,
    onErrorContainer = Color(0xFFFECACA)
)

@Composable
fun StudyCompanionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isArabic: Boolean? = null,
    content: @Composable () -> Unit
) {
    val effectiveIsArabic = isArabic ?: (LocalLayoutDirection.current == LayoutDirection.Rtl)
    val colorScheme = if (darkTheme) DarkStudyColorScheme else LightStudyColorScheme
    val semanticColors = if (darkTheme) DarkScholarSemanticColors else LightScholarSemanticColors
    val typography = remember(effectiveIsArabic) { knowraTypography(effectiveIsArabic) }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalScholarColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = ScholarShapes,
            content = content
        )
    }
}

@Composable
fun studioHairlineBorder(alpha: Float = 0.85f): BorderStroke =
    BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))
