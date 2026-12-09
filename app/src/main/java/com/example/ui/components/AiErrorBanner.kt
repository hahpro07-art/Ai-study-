package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing

/**
 * Quiet Intelligence Diagnostic Error Card:
 * Calm, hairline-bordered error panel offering a 1-tap shortcut straight to
 * AI Engine / API Key settings and optional Retry without visual clutter.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    val looksLikeTokenOrKeyIssue = lower.contains("app check") ||
        lower.contains("firebase") ||
        lower.contains("token") ||
        lower.contains("api key") ||
        lower.contains("مفتاح") ||
        lower.contains("الحصة") ||
        lower.contains("quota")

    val lines = message.lines().map { it.trim() }.filter { it.isNotBlank() }
    val headline = lines.firstOrNull().orEmpty()
    val body = lines.drop(1).joinToString("\n")

    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(ScholarRadius.md),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_actionable_error_card")
    ) {
        Column(
            modifier = Modifier.padding(ScholarSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ScholarSpacing.sm)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(ScholarRadius.sm))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (looksLikeTokenOrKeyIssue) Icons.Rounded.Key else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = headline.ifBlank {
                            if (isAr) "تعذّر إتمام طلب الذكاء الاصطناعي" else "Could not complete AI request"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    if (body.isNotBlank()) {
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.88f)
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
                            Icons.Rounded.Close,
                            contentDescription = if (isAr) "إغلاق التنبيه" else "Dismiss notice",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (onOpenAiEngineClick != null || onRetry != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (onOpenAiEngineClick != null) {
                        Button(
                            onClick = onOpenAiEngineClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.buttonHeight)
                                .testTag("error_open_ai_engine_button")
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "محرك الذكاء الاصطناعي / API" else "AI Engine / API Key",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (onRetry != null) {
                        OutlinedButton(
                            onClick = onRetry,
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.buttonHeight)
                                .testTag("error_retry_button")
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "إعادة المحاولة" else "Retry",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
