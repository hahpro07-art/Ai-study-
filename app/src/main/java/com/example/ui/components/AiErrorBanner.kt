package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes

/**
 * Compact floating/inline diagnostic pill for warnings, errors, and brief confirmations.
 * Keeps screen real estate clean while letting users expand details or jump straight to AI Engine / Retry.
 */
@Composable
fun AiActionableErrorCard(
    message: String,
    language: AppLanguage,
    onOpenAiEngineClick: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val lower = message.lowercase()
    val looksLikeInfo = remember(lower) {
        isInfoBannerMessage(lower)
    }
    val looksLikeTokenOrKeyIssue = !looksLikeInfo && (
        lower.contains("app check") ||
            lower.contains("firebase") ||
            lower.contains("token") ||
            lower.contains("api key") ||
            lower.contains("مفتاح") ||
            lower.contains("الحصة") ||
            lower.contains("quota")
        )

    val lines = remember(message) {
        message.lines().map { it.trim() }.filter { it.isNotBlank() }
    }
    val headline = lines.firstOrNull().orEmpty().ifBlank {
        if (isAr) "تعذّر إتمام طلب الذكاء الاصطناعي" else "Could not complete AI request"
    }
    val body = remember(lines) { lines.drop(1).joinToString("\n") }
    var expanded by remember(message) { mutableStateOf(false) }

    val containerColor = if (looksLikeInfo) {
        MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f)
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.95f)
    }
    val contentColor = if (looksLikeInfo) {
        MaterialTheme.colorScheme.inverseOnSurface
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val accentColor = if (looksLikeInfo) {
        MaterialTheme.colorScheme.inversePrimary
    } else {
        MaterialTheme.colorScheme.error
    }
    val borderColor = if (looksLikeInfo) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.32f)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(if (expanded) ScholarRadius.md else ScholarRadius.pill),
        shadowElevation = if (looksLikeInfo) 4.dp else 5.dp,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .testTag("ai_actionable_error_card")
    ) {
        Column(
            modifier = Modifier
                .clickable(enabled = body.isNotBlank() || headline.length > 48) {
                    expanded = !expanded
                }
                .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = when {
                        looksLikeInfo -> Icons.Rounded.CheckCircleOutline
                        looksLikeTokenOrKeyIssue -> Icons.Rounded.Key
                        else -> Icons.Rounded.ErrorOutline
                    },
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )

                Text(
                    text = headline,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = if (expanded) 4 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (!looksLikeInfo && onOpenAiEngineClick != null) {
                    IconButton(
                        onClick = onOpenAiEngineClick,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("error_open_ai_engine_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = if (isAr) "محرك الذكاء الاصطناعي / API" else "AI Engine / API Key",
                            tint = accentColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                if (!looksLikeInfo && onRetry != null) {
                    IconButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("error_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = if (isAr) "إعادة المحاولة" else "Retry",
                            tint = contentColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                if (onDismiss != null) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(ScholarSizes.minTouchTarget)
                            .testTag("dismiss_error_banner_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (isAr) "إغلاق التنبيه" else "Dismiss notice",
                            tint = contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded && body.isNotBlank()) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.88f),
                    modifier = Modifier.padding(start = 22.dp, end = 12.dp, bottom = 10.dp)
                )
            }
        }
    }
}

internal fun isInfoBannerMessage(lowerMessage: String): Boolean {
    val errorMarkers = listOf("فشل", "خطأ", "تعذّر", "تعذر", "error", "failed", "unable", "quota", "api key", "token", "مفتاح")
    if (errorMarkers.any { lowerMessage.contains(it) }) return false
    val infoMarkers = listOf("تم ", "تمت ", "بنجاح", "moved", "restored", "saved", "deleted", "exported", "copied")
    return infoMarkers.any { lowerMessage.contains(it) }
}

