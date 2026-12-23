package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import kotlinx.coroutines.delay

/**
 * Non-intrusive offline indicator:
 *  - Shows a brief warning pill when connectivity drops (or when the user taps the corner icon).
 *  - Automatically collapses after [autoCollapseMs] (default 4s) into a tiny corner icon badge
 *    so it never clutters or blocks reading/study text while remaining offline.
 *  - Disappears completely once connectivity is restored.
 */
@Composable
fun AutoHidingOfflineIndicator(
    isOnline: Boolean,
    message: String,
    modifier: Modifier = Modifier,
    autoCollapseMs: Long = 4_000L
) {
    var expanded by remember { mutableStateOf(!isOnline) }
    var expandTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(isOnline, expandTrigger) {
        if (isOnline) {
            expanded = false
        } else {
            expanded = true
            delay(autoCollapseMs)
            expanded = false
        }
    }

    AnimatedVisibility(
        visible = !isOnline,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.88f)) togetherWith
                    (fadeOut() + scaleOut(targetScale = 0.88f))
            },
            label = "offline_indicator_mode"
        ) { isExpanded ->
            if (isExpanded) {
                Surface(
                    color = MaterialTheme.scholarColors.warningContainer.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(ScholarRadius.pill),
                    shadowElevation = 4.dp,
                    border = BorderStroke(
                        0.75.dp,
                        MaterialTheme.scholarColors.warning.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(ScholarRadius.pill))
                        .clickable { expanded = false }
                        .testTag("offline_warning_pill_expanded")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = message,
                            tint = MaterialTheme.scholarColors.onWarningContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.scholarColors.onWarningContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                // Ultra-compact edge icon badge — never obscures content while preserving 48dp touch target
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { expandTrigger++ }
                        .testTag("offline_warning_corner_badge")
                ) {
                    Surface(
                        color = MaterialTheme.scholarColors.warningContainer.copy(alpha = 0.82f),
                        shape = CircleShape,
                        shadowElevation = 2.dp,
                        border = BorderStroke(
                            0.75.dp,
                            MaterialTheme.scholarColors.warning.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = message,
                                tint = MaterialTheme.scholarColors.onWarningContainer,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
