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
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = OxfordCobaltContainer,
    onPrimaryContainer = OxfordCobaltDeep,
    secondary = CalmSkyAccent,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = CalmSkyContainer,
    onSecondaryContainer = Color(0xFF004587),
    tertiary = EditorialBurgundy,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = ScholarIndigoContainer,
    onTertiaryContainer = Color(0xFF1E293B),
    background = WarmIvory,
    onBackground = InkPrimary,
    surface = PaperWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftStone,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PaperWhite,
    surfaceContainerLow = SoftPaperLow,
    surfaceContainer = SoftStone,
    surfaceContainerHigh = SoftPaperHigh,
    surfaceContainerHighest = SoftPaperHighest,
    outline = Color(0xFF94A3B8),
    outlineVariant = SubtleBorderLight,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorCoralContainer,
    onErrorContainer = Color(0xFF7A271A)
)

private val DarkStudyColorScheme = darkColorScheme(
    primary = OxfordCobaltLight,
    onPrimary = Color(0xFF071529),
    primaryContainer = OxfordCobaltContainerDark,
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = CalmSkyOnDark,
    onSecondary = Color(0xFF071A2F),
    secondaryContainer = CalmSkyContainerDark,
    onSecondaryContainer = Color(0xFFD6ECFF),
    tertiary = ScholarIndigoLight,
    onTertiary = Color(0xFF121C2A),
    tertiaryContainer = ScholarIndigoContainerDark,
    onTertiaryContainer = Color(0xFFE2E8F0),
    background = MidnightNavy,
    onBackground = DarkTextPrimary,
    surface = DeepSlate,
    onSurface = DarkTextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = MidnightNavy,
    surfaceContainerLow = SlateSurfaceLow,
    surfaceContainer = SlateSurface,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = HighestSlate,
    outline = Color(0xFF3E5575),
    outlineVariant = SubtleBorderDark,
    error = ErrorCoralDark,
    onError = Color(0xFF451210),
    errorContainer = ErrorCoralContainerDark,
    onErrorContainer = Color(0xFFFECACA)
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
    BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))
