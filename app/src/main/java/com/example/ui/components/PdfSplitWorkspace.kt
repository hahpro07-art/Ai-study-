package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class WorkspaceSplitDisplayMode {
    SPLIT,
    MAXIMIZE_PDF,
    MAXIMIZE_AI
}

/**
 * Professional Tablet-First PDF + AI Split-Screen Workspace Container.
 *
 * Features:
 * - Both panels (LEFT: Native PDF Reader + Annotations, RIGHT: AI Study Assistant) remain
 *   active simultaneously in side-by-side split-screen mode.
 * - Draggable divider between panels (`splitRatio` 0.25f..0.75f, double-tap divider to reset to 50/50).
 * - Quick actions in a compact control bar to:
 *   - Maximize PDF panel (`MAXIMIZE_PDF`)
 *   - Maximize AI panel (`MAXIMIZE_AI`)
 *   - Restore 50/50 Split-Screen mode (`SPLIT`)
 * - Adaptive layout on portrait / compact screens:
 *   - Allows switching between PDF panel, AI panel, or enabling simultaneous vertical split-screen.
 * - Preserves current PDF page, zoom/pan state, and AI conversation across all layout resizes.
 */
@Composable
fun PdfSplitWorkspace(
    splitDisplayMode: WorkspaceSplitDisplayMode,
    splitRatio: Float,
    onSplitDisplayModeChange: (WorkspaceSplitDisplayMode) -> Unit,
    onSplitRatioChange: (Float) -> Unit,
    pdfPanelContent: @Composable (Modifier) -> Unit,
    aiPanelContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_split_workspace_root")
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val isWideTabletOrLandscape = maxWidth >= 720.dp || maxWidth > maxHeight

        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Split-Screen Quick Control Bar
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .testTag("split_workspace_control_bar"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT,
                            onClick = {
                                onSplitDisplayModeChange(WorkspaceSplitDisplayMode.SPLIT)
                            },
                            label = {
                                Text(
                                    text = "شاشة مقسمة (PDF + AI)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.VerticalSplit,
                                    contentDescription = "استعادة الشاشة المقسمة",
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("split_mode_restore_button")
                        )

                        FilterChip(
                            selected = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF,
                            onClick = {
                                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_PDF) {
                                    onSplitDisplayModeChange(WorkspaceSplitDisplayMode.SPLIT)
                                } else {
                                    onSplitDisplayModeChange(WorkspaceSplitDisplayMode.MAXIMIZE_PDF)
                                }
                            },
                            label = {
                                Text(
                                    text = "تكبير PDF",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = "تكبير لوحة PDF",
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("split_mode_maximize_pdf_button")
                        )

                        FilterChip(
                            selected = splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI,
                            onClick = {
                                if (splitDisplayMode == WorkspaceSplitDisplayMode.MAXIMIZE_AI) {
                                    onSplitDisplayModeChange(WorkspaceSplitDisplayMode.SPLIT)
                                } else {
                                    onSplitDisplayModeChange(WorkspaceSplitDisplayMode.MAXIMIZE_AI)
                                }
                            },
                            label = {
                                Text(
                                    text = "تكبير المساعد الذكي",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "تكبير لوحة المساعد الذكي",
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("split_mode_maximize_ai_button")
                        )
                    }

                    if (splitDisplayMode == WorkspaceSplitDisplayMode.SPLIT) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val pdfPct = (splitRatio * 100).toInt()
                            val aiPct = 100 - pdfPct
                            Text(
                                text = "PDF $pdfPct% • AI $aiPct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                            if (kotlin.math.abs(splitRatio - 0.50f) > 0.02f) {
                                IconButton(
                                    onClick = { onSplitRatioChange(0.50f) },
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("split_ratio_reset_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FullscreenExit,
                                        contentDescription = "إعادة ضبط التقسيم 50/50",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        IconButton(
                            onClick = { onSplitDisplayModeChange(WorkspaceSplitDisplayMode.SPLIT) },
                            modifier = Modifier
                                .size(28.dp)
                                .testTag("split_quick_restore_icon_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.FullscreenExit,
                                contentDescription = "العودة للشاشة المقسمة",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Main Workspace Body
            when (splitDisplayMode) {
                WorkspaceSplitDisplayMode.MAXIMIZE_PDF -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        pdfPanelContent(Modifier.fillMaxSize())
                    }
                }

                WorkspaceSplitDisplayMode.MAXIMIZE_AI -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        aiPanelContent(Modifier.fillMaxSize())
                    }
                }

                WorkspaceSplitDisplayMode.SPLIT -> {
                    if (isWideTabletOrLandscape) {
                        // Side-by-Side Split-Screen with Draggable Divider
                        // Note: LEFT panel is PDF Viewer, RIGHT panel is AI Study Assistant
                        val clampedRatio = splitRatio.coerceIn(0.25f, 0.75f)
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("split_workspace_side_by_side_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // LEFT PANEL: PDF Document Viewer
                            Box(
                                modifier = Modifier
                                    .weight(clampedRatio)
                                    .fillMaxHeight()
                            ) {
                                pdfPanelContent(Modifier.fillMaxSize())
                            }

                            // DRAGGABLE DIVIDER HANDLE
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .fillMaxHeight()
                                    .pointerInput(totalWidthPx) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                onSplitRatioChange(0.50f)
                                            }
                                        )
                                    }
                                    .pointerInput(totalWidthPx) {
                                        detectHorizontalDragGestures { change, dragAmount ->
                                            change.consume()
                                            val deltaRatio = dragAmount / totalWidthPx
                                            // Adjust ratio safely (respecting RTL/LTR layout visual feel)
                                            val next = (splitRatio - deltaRatio).coerceIn(0.25f, 0.75f)
                                            onSplitRatioChange(next)
                                        }
                                    }
                                    .testTag("split_workspace_draggable_divider"),
                                contentAlignment = Alignment.Center
                            ) {
                                // Vertical track line
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .fillMaxHeight(0.92f)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                )
                                // Center pill grip handle
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    tonalElevation = 4.dp,
                                    modifier = Modifier
                                        .width(12.dp)
                                        .height(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            repeat(3) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(4.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.onSecondaryContainer)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // RIGHT PANEL: AI Study Assistant
                            Box(
                                modifier = Modifier
                                    .weight((1f - clampedRatio).coerceIn(0.25f, 0.75f))
                                    .fillMaxHeight()
                            ) {
                                aiPanelContent(Modifier.fillMaxSize())
                            }
                        }
                    } else {
                        // Portrait / Narrow Adaptive Split-Screen (Top: PDF Viewer, Bottom: AI Study Assistant)
                        val clampedRatio = splitRatio.coerceIn(0.30f, 0.70f)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("split_workspace_portrait_column")
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(clampedRatio)
                                    .fillMaxWidth()
                            ) {
                                pdfPanelContent(Modifier.fillMaxSize())
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .weight((1f - clampedRatio).coerceIn(0.30f, 0.70f))
                                    .fillMaxWidth()
                            ) {
                                aiPanelContent(Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
}
