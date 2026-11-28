package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightStudyColorScheme = lightColorScheme(
    primary = AcademicTeal,
    onPrimary = Color.White,
    primaryContainer = AcademicTealContainer,
    onPrimaryContainer = AcademicTealDeep,
    secondary = ScholarAmber,
    onSecondary = Color.White,
    secondaryContainer = ScholarAmberContainer,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = ScholarIndigo,
    onTertiary = Color.White,
    tertiaryContainer = ScholarIndigoContainer,
    onTertiaryContainer = Color(0xFF312E81),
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
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkStudyColorScheme = darkColorScheme(
    primary = AcademicTealLight,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = AcademicTealContainerDark,
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = ScholarAmberLight,
    onSecondary = Color(0xFF451A03),
    secondaryContainer = ScholarAmberContainerDark,
    onSecondaryContainer = Color(0xFFFEF3C7),
    tertiary = ScholarIndigoLight,
    onTertiary = Color(0xFF1E1B4B),
    tertiaryContainer = ScholarIndigoContainerDark,
    onTertiaryContainer = Color(0xFFE0E7FF),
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
    outline = Color(0xFF475569),
    outlineVariant = SubtleBorderDark,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

@Composable
fun StudyCompanionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkStudyColorScheme else LightStudyColorScheme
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun studioHairlineBorder(alpha: Float = 0.7f): BorderStroke =
    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))

