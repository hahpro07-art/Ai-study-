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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightStudyColorScheme = lightColorScheme(
    primary = OxfordCobalt,
    onPrimary = Color(0xFFFDFCFA),
    primaryContainer = OxfordCobaltContainer,
    onPrimaryContainer = OxfordCobaltDeep,
    secondary = BurnishedBrass,
    onSecondary = Color(0xFFFDFCFA),
    secondaryContainer = ScholarAmberContainer,
    onSecondaryContainer = Color(0xFF633B0E),
    tertiary = EditorialBurgundy,
    onTertiary = Color(0xFFFDFCFA),
    tertiaryContainer = ScholarIndigoContainer,
    onTertiaryContainer = Color(0xFF47162C),
    background = WarmIvory,
    onBackground = InkPrimary,
    surface = PaperWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftStone,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PaperWhite,
    surfaceContainerLow = WarmIvory,
    surfaceContainer = SoftPaperLow,
    surfaceContainerHigh = SoftStone,
    surfaceContainerHighest = SoftPaperHigh,
    outline = Color(0xFF9C9486),
    outlineVariant = SubtleBorderLight,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorCoralContainer,
    onErrorContainer = Color(0xFF7D1913)
)

private val DarkStudyColorScheme = darkColorScheme(
    primary = OxfordCobaltLight,
    onPrimary = Color(0xFF0A1B42),
    primaryContainer = OxfordCobaltContainerDark,
    onPrimaryContainer = Color(0xFFD6E2FF),
    secondary = ChampagneGold,
    onSecondary = Color(0xFF3A2306),
    secondaryContainer = ScholarAmberContainerDark,
    onSecondaryContainer = Color(0xFFFCE2B0),
    tertiary = ScholarIndigoLight,
    onTertiary = Color(0xFF3E1226),
    tertiaryContainer = ScholarIndigoContainerDark,
    onTertiaryContainer = Color(0xFFFAD8E7),
    background = MidnightNavy,
    onBackground = DarkTextPrimary,
    surface = DeepSlate,
    onSurface = DarkTextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = MidnightNavy,
    surfaceContainerLow = DeepSlate,
    surfaceContainer = SlateSurfaceLow,
    surfaceContainerHigh = SlateSurface,
    surfaceContainerHighest = HighestSlate,
    outline = Color(0xFF4B5D7C),
    outlineVariant = SubtleBorderDark,
    error = ErrorCoralDark,
    onError = Color(0xFF470E0B),
    errorContainer = ErrorCoralContainerDark,
    onErrorContainer = Color(0xFFFCDAD7)
)

@Composable
fun StudyCompanionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkStudyColorScheme else LightStudyColorScheme
    val semanticColors = if (darkTheme) DarkScholarSemanticColors else LightScholarSemanticColors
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
            typography = Typography,
            shapes = ScholarShapes,
            content = content
        )
    }
}

@Composable
fun studioHairlineBorder(alpha: Float = 0.85f): BorderStroke =
    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))
