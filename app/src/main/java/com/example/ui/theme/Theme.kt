package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightStudyColorScheme = lightColorScheme(
    primary = AcademicTeal,
    onPrimary = Color.White,
    primaryContainer = AcademicTealContainer,
    onPrimaryContainer = Color(0xFF042F2E),
    secondary = ScholarAmber,
    onSecondary = Color.White,
    secondaryContainer = ScholarAmberContainer,
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = ScholarIndigo,
    onTertiary = Color.White,
    background = WarmIvory,
    onBackground = InkPrimary,
    surface = PaperWhite,
    onSurface = InkPrimary,
    surfaceVariant = SoftStone,
    onSurfaceVariant = InkSecondary,
    outline = SubtleBorderLight,
    outlineVariant = Color(0xFFE7E2D8),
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
    background = MidnightNavy,
    onBackground = DarkTextPrimary,
    surface = DeepSlate,
    onSurface = DarkTextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = DarkTextSecondary,
    outline = SubtleBorderDark,
    outlineVariant = Color(0xFF233550),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val StudyShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun StudyCompanionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkStudyColorScheme else LightStudyColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = StudyShapes,
        content = content
    )
}
