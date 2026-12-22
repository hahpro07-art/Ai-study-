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
    onSecondaryContainer = Color(0xFF0B3554),
    tertiary = EditorialBurgundy,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = ScholarIndigoContainer,
    onTertiaryContainer = Color(0xFF22304D),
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
    outline = Color(0xFF94A3B8),
    outlineVariant = SubtleBorderLight,
    error = ErrorCoral,
    onError = Color.White,
    errorContainer = ErrorCoralContainer,
    onErrorContainer = Color(0xFF7A271A)
)

private val DarkStudyColorScheme = darkColorScheme(
    primary = OxfordCobaltLight,
    onPrimary = Color(0xFF081B36),
    primaryContainer = OxfordCobaltContainerDark,
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = CalmSkyOnDark,
    onSecondary = Color(0xFF062138),
    secondaryContainer = CalmSkyContainerDark,
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = ScholarIndigoLight,
    onTertiary = Color(0xFF1A2540),
    tertiaryContainer = ScholarIndigoContainerDark,
    onTertiaryContainer = Color(0xFFDBE4F5),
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
    outline = Color(0xFF435B80),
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
    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))
