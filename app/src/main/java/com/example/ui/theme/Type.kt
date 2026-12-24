package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

// Static bundled fonts from res/font/ (`fvar=False`, `OS2.usWeightClass=400`).
// Each family honestly registers only FontWeight.Normal so we never falsely map
// a Regular font file as Medium, SemiBold, or Bold.
val CairoFontFamily = FontFamily(
    Font(R.font.cairo, FontWeight.Normal)
)

val IbmPlexArabicFontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_arabic, FontWeight.Normal)
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal)
)

val MonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal)
)

/**
 * Builds the KNOWRA typography scale adapted to the active script:
 * - Arabic (RTL): Cairo for UI/headings + IBM Plex Sans Arabic for long-form reading.
 * - English (LTR): Plus Jakarta Sans across headings, body, and UI controls.
 * - Technical/Numeric readouts: JetBrains Mono via [MonoFontFamily].
 */
fun knowraTypography(isArabic: Boolean): Typography {
    val headingFont = if (isArabic) CairoFontFamily else PlusJakartaSansFontFamily
    val bodyFont = if (isArabic) IbmPlexArabicFontFamily else PlusJakartaSansFontFamily
    val lineBoost = if (isArabic) 1.08f else 1.0f

    return Typography(
        displayLarge = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp,
            lineHeight = (44f * lineBoost).sp,
            letterSpacing = (-0.5).sp
        ),
        displayMedium = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            lineHeight = (38f * lineBoost).sp,
            letterSpacing = (-0.25).sp
        ),
        displaySmall = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = (34f * lineBoost).sp,
            letterSpacing = (-0.15).sp
        ),
        headlineLarge = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = (32f * lineBoost).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 21.sp,
            lineHeight = (29f * lineBoost).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = (26f * lineBoost).sp
        ),
        titleLarge = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = (25f * lineBoost).sp
        ),
        titleMedium = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.5.sp,
            lineHeight = (22f * lineBoost).sp
        ),
        titleSmall = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = (20f * lineBoost).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = (25f * lineBoost).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 14.5.sp,
            lineHeight = (22f * lineBoost).sp
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 12.5.sp,
            lineHeight = (18f * lineBoost).sp
        ),
        labelLarge = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        labelMedium = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp,
            lineHeight = 17.sp
        ),
        labelSmall = TextStyle(
            fontFamily = headingFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            lineHeight = 15.sp
        )
    )
}

val Typography = knowraTypography(isArabic = true)
