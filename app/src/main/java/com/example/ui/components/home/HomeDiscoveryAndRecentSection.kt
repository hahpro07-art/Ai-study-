package com.example.ui.components.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import com.example.ui.components.ScholarBadgeTone
import com.example.ui.components.ScholarGroupedContainer
import com.example.ui.components.ScholarSectionHeader
import com.example.ui.components.ScholarStatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.SubjectAccentColors
import com.example.ui.theme.studioHairlineBorder

@Composable
fun HomeRecentDocumentsShelf(
    language: AppLanguage,
    recentDocuments: List<PdfFileEntity>,
    subjectsById: Map<String, StudySubject>,
    onOpenDocument: (subjectId: String, fileId: String) -> Unit,
    onOpenMaterialsTab: () -> Unit,
    isTablet: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (recentDocuments.isEmpty()) return
    val isAr = language == AppLanguage.AR

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
    ) {
        ScholarSectionHeader(
            title = if (isAr) "أحدث المستندات" else "Recent Materials",
            icon = Icons.Rounded.History,
            countBadge = "${recentDocuments.size}",
            trailing = {
                TextButton(
                    onClick = onOpenMaterialsTab,
                    modifier = Modifier
                        .heightIn(min = ScholarSizes.minTouchTarget)
                        .testTag("home_view_all_materials_button")
                ) {
                    Text(
                        text = if (isAr) "عرض الكل" else "All Files",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(recentDocuments, key = { it.id }) { doc ->
                val subj = subjectsById[doc.subjectId]
                val accent = subj?.let {
                    SubjectAccentColors[it.colorIndex.coerceIn(0, SubjectAccentColors.lastIndex)]
                } ?: MaterialTheme.colorScheme.primary
                val docIcon = when (doc.documentKind) {
                    "WHITEBOARD" -> Icons.Rounded.Draw
                    "QUICK_NOTE", "NOTEBOOK" -> Icons.Rounded.NoteAlt
                    else -> when (doc.docFormat.uppercase()) {
                        "PDF" -> Icons.Rounded.PictureAsPdf
                        "PPTX" -> Icons.Rounded.Slideshow
                        "XLSX" -> Icons.Rounded.TableChart
                        "EPUB" -> Icons.Rounded.MenuBook
                        else -> Icons.Rounded.Description
                    }
                }
                val pageTotal = doc.pageCount.coerceAtLeast(1)
                val progress = (doc.lastReadPage.toFloat() / pageTotal.toFloat()).coerceIn(0f, 1f)

                Surface(
                    onClick = { onOpenDocument(doc.subjectId, doc.id) },
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier
                        .width(if (isTablet) 256.dp else 218.dp)
                        .heightIn(min = 104.dp)
                        .testTag("home_recent_doc_${doc.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(ScholarRadius.xs))
                                    .background(accent.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = docIcon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = doc.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subj?.title ?: doc.docFormat,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isAr) "ص ${doc.lastReadPage} / $pageTotal" else "p. ${doc.lastReadPage} / $pageTotal",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${(progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                color = accent,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(ScholarRadius.pill))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HomeQuickDiscoveryStrip(
    strings: StudyStrings,
    language: AppLanguage,
    onQuickSnapSolve: () -> Unit,
    onQuickSmartboard: () -> Unit,
    onQuickExamLab: () -> Unit,
    onOpenMaterialsTab: () -> Unit,
    isTablet: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
    ) {
        if (!isTablet) {
            ScholarSectionHeader(
                title = if (isAr) "الوصول السريع للأدوات" else "Quick Study Tools",
                icon = Icons.Rounded.AutoAwesome
            )
            ScholarGroupedContainer {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ScholarSpacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.xs)
                ) {
                    DiscoveryShortcutTile(
                        icon = Icons.Rounded.DocumentScanner,
                        label = strings.navSolver,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onQuickSnapSolve,
                        testTag = "home_quick_solver_button",
                        modifier = Modifier.weight(1f)
                    )
                    DiscoveryShortcutTile(
                        icon = Icons.Rounded.Draw,
                        label = if (isAr) "السبورة" else "Board",
                        accent = MaterialTheme.colorScheme.secondary,
                        onClick = onQuickSmartboard,
                        testTag = "home_quick_smartboard_button",
                        modifier = Modifier.weight(1f)
                    )
                    DiscoveryShortcutTile(
                        icon = Icons.Rounded.Quiz,
                        label = strings.navTools,
                        accent = MaterialTheme.colorScheme.tertiary,
                        onClick = onQuickExamLab,
                        testTag = "home_quick_tools_button",
                        modifier = Modifier.weight(1f)
                    )
                    DiscoveryShortcutTile(
                        icon = Icons.Rounded.FolderCopy,
                        label = strings.navMaterials,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onOpenMaterialsTab,
                        testTag = "home_quick_materials_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            // On tablets, NavigationRail already keeps Solver, Tools & Materials permanently reachable.
            // Show only a clean single-row launchpad for Smartboard & Interactive Practice without duplication.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ScholarSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onQuickSmartboard,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("home_quick_smartboard_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Draw,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Text(
                            text = if (isAr) "السبورة الذكية السريعة" else "Quick Smartboard",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    onClick = onQuickExamLab,
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("home_quick_tools_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(ScholarRadius.xs))
                                .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Quiz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Text(
                            text = if (isAr) "مختبر الاختبارات والمراجعة" else "Exam & Flashcard Lab",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryShortcutTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(ScholarRadius.sm),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = studioHairlineBorder(0.55f),
        modifier = modifier
            .heightIn(min = 68.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(ScholarRadius.xs))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
