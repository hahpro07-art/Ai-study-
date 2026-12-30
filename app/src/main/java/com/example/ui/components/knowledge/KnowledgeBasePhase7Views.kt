package com.example.ui.components.knowledge

import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import com.example.ui.components.KnowraMenu as DropdownMenu
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PdfFileEntity
import com.example.domain.intelligence.CoverageFileStatus
import com.example.domain.intelligence.FileCoverageSummary
import com.example.domain.intelligence.KnowledgeGraphNode
import com.example.domain.intelligence.KnowledgeNodeKind
import com.example.domain.intelligence.KnowledgeRelationGraph
import com.example.domain.intelligence.KnowledgeRelationProvenance
import com.example.domain.intelligence.SummaryTreeNode
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Consistent subject/file scope bar visible across all four Knowledge Base areas.
 * Defaults to the selected file and requires explicit opt-in for "All files in this subject".
 */
@Composable
fun KnowledgeBaseScopeBar(
    isArabic: Boolean,
    subjectFiles: List<PdfFileEntity>,
    selectedScopeFileId: String?,
    isExplicitAllFiles: Boolean,
    onSelectScopeFile: (String?) -> Unit,
    onOpenSmartTeacher: (() -> Unit)? = null,
    onOpenExams: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val activeFile = remember(subjectFiles, selectedScopeFileId, isExplicitAllFiles) {
        if (isExplicitAllFiles) null
        else subjectFiles.firstOrNull { it.id == selectedScopeFileId } ?: subjectFiles.firstOrNull()
    }
    val scopeLabel = when {
        isExplicitAllFiles -> if (isArabic) "كل ملفات المادة (${subjectFiles.size})" else "${com.example.core.uiLabel("All files")} (${subjectFiles.size})"
        activeFile != null -> activeFile.displayName
        else -> if (isArabic) "لا توجد ملفات" else com.example.core.uiLabel("No files")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isExplicitAllFiles) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
                border = studioHairlineBorder(0.6f),
                modifier = Modifier
                    .fillMaxWidth().heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = subjectFiles.isNotEmpty()) { showMenu = true }
                    .testTag("kb_scope_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isExplicitAllFiles) Icons.Rounded.FolderOpen else Icons.Rounded.Description,
                        contentDescription = if (isArabic) "نطاق المواضيع" else com.example.core.uiLabel("Topics scope"),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        modifier = Modifier.weight(1f),
                        text = scopeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                subjectFiles.forEach { file ->
                    DropdownMenuItem(
                        text = { Text(file.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            onSelectScopeFile(file.id)
                            showMenu = false
                        },
                        modifier = Modifier.testTag("kb_scope_file_${file.id}")
                    )
                }
                if (subjectFiles.isNotEmpty()) HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(if (isArabic) "كل ملفات هذه المادة" else com.example.core.uiLabel("All files in this subject")) },
                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        onSelectScopeFile(null)
                        showMenu = false
                    },
                    modifier = Modifier.testTag("kb_scope_all_files")
                )
            }
        }

        if (onOpenSmartTeacher != null) {
            androidx.compose.material3.FilledTonalIconButton(
                onClick = onOpenSmartTeacher,
                modifier = Modifier.heightIn(min = 48.dp).testTag("kb_link_smart_teacher")
            ) {
                Icon(Icons.Rounded.School, if (isArabic) "المعلّم الذكي" else com.example.core.uiLabel("Smart Teacher"))
            }
        }

        if (onOpenExams != null) {
            androidx.compose.material3.FilledTonalIconButton(
                onClick = onOpenExams,
                modifier = Modifier.heightIn(min = 48.dp).testTag("kb_link_exams")
            ) {
                Icon(Icons.Rounded.Quiz, if (isArabic) "الامتحانات" else com.example.core.uiLabel("Exams"))
            }
        }
    }
}

/**
 * Area 1: RELATED — Interactive relationship graph with pan/zoom, anti-overlap layout,
 * provenance tags (Extracted vs AI-inferred), selected-node inspector, and accessible list fallback.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KnowledgeRelatedSection(
    isArabic: Boolean,
    graph: KnowledgeRelationGraph,
    isBuilding: Boolean,
    hasMultipleFiles: Boolean,
    onAnalyzeRelations: () -> Unit,
    onOpenSource: (fileName: String, pageNumber: Int) -> Unit,
    onAskSmartTeacher: (topicTitle: String, pageNumber: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    var listMode by remember(graph.isDenseFallbackRecommended) {
        mutableStateOf(graph.isDenseFallbackRecommended)
    }
    var selectedNodeId by remember(graph.nodes) {
        mutableStateOf(graph.nodes.firstOrNull { it.kind == KnowledgeNodeKind.CONCEPT }?.id ?: graph.nodes.firstOrNull()?.id)
    }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val selectedNode = remember(graph.nodes, selectedNodeId) {
        graph.nodes.firstOrNull { it.id == selectedNodeId }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("kb_related_section"),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "related_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !listMode,
                        onClick = { listMode = false },
                        leadingIcon = { Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isArabic) "مخطط" else com.example.core.uiLabel("Graph")) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("kb_related_mode_graph")
                    )
                    FilterChip(
                        selected = listMode,
                        onClick = { listMode = true },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (isArabic) "قائمة" else com.example.core.uiLabel("List")) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("kb_related_mode_list")
                    )
                }
                if (hasMultipleFiles) {
                    TextButton(
                        onClick = onAnalyzeRelations,
                        enabled = !isBuilding,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("kb_related_analyze_button")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isArabic) "تحديث الروابط" else com.example.core.uiLabel("Analyze"))
                    }
                }
            }
        }

        if (graph.isEmpty) {
            item(key = "related_empty") {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_related_empty_state")
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(34.dp))
                        Text(
                            text = if (isArabic) {
                                "لا توجد علاقات مستخرجة في هذا النطاق بعد. فهرس الملفات أو اختر «كل ملفات هذه المادة» لاكتشاف الروابط."
                            } else {
                                "${com.example.core.uiLabel("No extracted relationships in this scope yet. Index files or choose All files in this subject to discover connections")}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (!listMode) {
            item(key = "related_graph_canvas") {
                val primaryColor = MaterialTheme.colorScheme.primary
                val secondaryColor = MaterialTheme.colorScheme.secondary
                val warningColor = MaterialTheme.scholarColors.warning
                val outlineColor = MaterialTheme.colorScheme.outlineVariant
                val surfaceColor = MaterialTheme.colorScheme.surface

                Surface(
                    shape = RoundedCornerShape(ScholarRadius.lg),
                    color = surfaceColor,
                    border = studioHairlineBorder(0.75f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .testTag("kb_related_graph_canvas")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        var nodePositions by remember(graph.nodes) { mutableStateOf<Map<String, Offset>>(emptyMap()) }
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(graph.nodes) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        zoomScale = (zoomScale * zoom).coerceIn(0.75f, 2.2f)
                                        panOffset += pan
                                    }
                                }
                                .pointerInput(graph.nodes, zoomScale, panOffset) {
                                    detectTapGestures { tap ->
                                        val center = Offset(size.width / 2f, size.height / 2f)
                                        val hit = nodePositions.entries.minByOrNull { (_, pos) ->
                                            val screen = center + (pos - center) * zoomScale + panOffset
                                            hypot(tap.x - screen.x, tap.y - screen.y)
                                        }
                                        if (hit != null) {
                                            val screen = center + (hit.value - center) * zoomScale + panOffset
                                            if (hypot(tap.x - screen.x, tap.y - screen.y) <= 44f * zoomScale) {
                                                selectedNodeId = hit.key
                                            }
                                        }
                                    }
                                }
                        ) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val radiusX = (size.width * 0.36f).coerceAtLeast(80f)
                            val radiusY = (size.height * 0.34f).coerceAtLeast(65f)
                            val computed = LinkedHashMap<String, Offset>()
                            val fileNodes = graph.nodes.filter { it.kind == KnowledgeNodeKind.FILE }
                            val conceptNodes = graph.nodes.filter { it.kind == KnowledgeNodeKind.CONCEPT }

                            fileNodes.forEachIndexed { idx, node ->
                                val angle = (2.0 * Math.PI * idx / fileNodes.size.coerceAtLeast(1)) - Math.PI / 2
                                computed[node.id] = Offset(
                                    x = center.x + (radiusX * cos(angle)).toFloat(),
                                    y = center.y + (radiusY * sin(angle)).toFloat()
                                )
                            }
                            conceptNodes.forEachIndexed { idx, node ->
                                val innerRatio = if (fileNodes.isEmpty()) 0.7f else 0.45f
                                val angle = (2.0 * Math.PI * idx / conceptNodes.size.coerceAtLeast(1))
                                computed[node.id] = Offset(
                                    x = center.x + (radiusX * innerRatio * cos(angle)).toFloat(),
                                    y = center.y + (radiusY * innerRatio * sin(angle)).toFloat()
                                )
                            }
                            nodePositions = computed

                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                            graph.edges.forEach { edge ->
                                val a = computed[edge.fromId] ?: return@forEach
                                val b = computed[edge.toId] ?: return@forEach
                                val sa = center + (a - center) * zoomScale + panOffset
                                val sb = center + (b - center) * zoomScale + panOffset
                                val isAi = edge.provenance == KnowledgeRelationProvenance.AI_INFERRED
                                val isHighlighted = edge.fromId == selectedNodeId || edge.toId == selectedNodeId
                                drawLine(
                                    color = when {
                                        isHighlighted && isAi -> warningColor
                                        isHighlighted -> secondaryColor
                                        else -> outlineColor.copy(alpha = 0.6f)
                                    },
                                    start = sa,
                                    end = sb,
                                    strokeWidth = if (isHighlighted) 3.5f else 2f,
                                    pathEffect = if (isAi) dashEffect else null
                                )
                            }

                            graph.nodes.forEach { node ->
                                val p = computed[node.id] ?: return@forEach
                                val sp = center + (p - center) * zoomScale + panOffset
                                val isSel = node.id == selectedNodeId
                                val baseColor: Color = when {
                                    node.kind == KnowledgeNodeKind.FILE -> primaryColor
                                    node.provenance == KnowledgeRelationProvenance.AI_INFERRED -> warningColor
                                    else -> secondaryColor
                                }
                                val r = (if (node.kind == KnowledgeNodeKind.FILE) 20f else 15f) * zoomScale.coerceAtMost(1.4f)
                                drawCircle(color = baseColor.copy(alpha = if (isSel) 0.95f else 0.72f), radius = r, center = sp)
                                if (isSel) {
                                    drawCircle(
                                        color = baseColor,
                                        radius = r + 6f,
                                        center = sp,
                                        style = Stroke(width = 2.5f)
                                    )
                                }
                            }
                        }

                        // Compact legend (Extracted solid vs AI-inferred dashed)
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (isArabic) "● مستخرج" else "● ${com.example.core.uiLabel("Extracted")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = if (isArabic) "◌ استدلال AI" else "◌ ${com.example.core.uiLabel("AI-inferred")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.scholarColors.warning
                            )
                        }

                        if (zoomScale != 1f || panOffset != Offset.Zero) {
                            TextButton(
                                onClick = {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                },
                                modifier = Modifier.align(Alignment.TopEnd).heightIn(min = 48.dp)
                            ) {
                                Text(if (isArabic) "إعادة ضبط" else com.example.core.uiLabel("Reset"))
                            }
                        }
                    }
                }
            }

            // Accessible quick-select chips for nodes under the graph
            item(key = "related_node_chips") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    graph.nodes.forEach { node ->
                        FilterChip(
                            selected = node.id == selectedNodeId,
                            onClick = { selectedNodeId = node.id },
                            label = { Text(node.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("kb_graph_node_${node.id}")
                        )
                    }
                }
            }
        } else {
            // Accessible list fallback
            items(graph.nodes.filter { it.kind == KnowledgeNodeKind.CONCEPT }, key = { "list_${it.id}" }) { node ->
                val linkedFiles = graph.edges
                    .filter { it.toId == node.id || it.fromId == node.id }
                    .mapNotNull { e ->
                        val otherId = if (e.toId == node.id) e.fromId else e.toId
                        graph.nodes.firstOrNull { it.id == otherId }
                    }
                Surface(
                    onClick = { selectedNodeId = node.id },
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = if (node.id == selectedNodeId) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_related_list_item_${node.id}")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(node.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            ProvenanceBadge(provenance = node.provenance, isArabic = isArabic)
                        }
                        if (linkedFiles.isNotEmpty()) {
                            Text(
                                text = linkedFiles.joinToString(" ↔ ") { it.label },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Selected node inspector card
        if (selectedNode != null) {
            item(key = "related_inspector") {
                val relatedNodes = graph.edges
                    .filter { it.fromId == selectedNode.id || it.toId == selectedNode.id }
                    .mapNotNull { e ->
                        val otherId = if (e.fromId == selectedNode.id) e.toId else e.fromId
                        graph.nodes.firstOrNull { it.id == otherId }
                    }
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.7f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_related_node_inspector")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedNode.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            ProvenanceBadge(provenance = selectedNode.provenance, isArabic = isArabic)
                        }
                        if (selectedNode.summary.isNotBlank()) {
                            Text(selectedNode.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (relatedNodes.isNotEmpty()) {
                            Text(
                                text = (if (isArabic) "مرتبط بـ: " else "${com.example.core.uiLabel("Linked")}: ") + relatedNodes.joinToString(" • ") { it.label },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (selectedNode.fileName.isNotBlank() && selectedNode.pageNumber != null) {
                                OutlinedButton(
                                    onClick = { onOpenSource(selectedNode.fileName, selectedNode.pageNumber) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isArabic) "ص ${selectedNode.pageNumber}" else "${com.example.core.sourcePagePrefix()}${selectedNode.pageNumber}")
                                }
                            }
                            if (selectedNode.kind == KnowledgeNodeKind.CONCEPT) {
                                Button(
                                    onClick = { onAskSmartTeacher(selectedNode.label, selectedNode.pageNumber) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("kb_related_ask_teacher")
                                ) {
                                    Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isArabic) "اشرح في المعلّم الذكي" else com.example.core.uiLabel("Ask Smart Teacher"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Area 2: SUMMARY — Expandable/collapsible concept tree grounded in the active scope.
 */
@Composable
fun KnowledgeSummaryTreeSection(
    isArabic: Boolean,
    treeNodes: List<SummaryTreeNode>,
    isBuilding: Boolean,
    hasFiles: Boolean,
    onBuildOrRebuild: () -> Unit,
    onOpenSource: (fileName: String, pageNumber: Int) -> Unit,
    onAskSmartTeacher: (topicTitle: String, pageNumber: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val expandedState = remember(treeNodes) {
        mutableStateMapOf<String, Boolean>().apply {
            treeNodes.forEachIndexed { idx, node -> put(node.id, idx < 2) }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("kb_summary_tree_section"),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "summary_toolbar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { treeNodes.forEach { expandedState[it.id] = true } },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(if (isArabic) "توسيع الكل" else com.example.core.uiLabel("Expand all")) }
                    TextButton(
                        onClick = { treeNodes.forEach { expandedState[it.id] = false } },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(if (isArabic) "طي الكل" else com.example.core.uiLabel("Collapse")) }
                }
                OutlinedButton(
                    onClick = onBuildOrRebuild,
                    enabled = hasFiles && !isBuilding,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("kb_summary_build_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (treeNodes.isEmpty()) (if (isArabic) "بناء" else com.example.core.uiLabel("Build")) else (if (isArabic) "تحديث" else com.example.core.uiLabel("Rebuild")))
                }
            }
        }

        if (treeNodes.isEmpty()) {
            item(key = "summary_empty") {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_summary_empty_state")
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(34.dp))
                        Text(
                            text = if (isArabic) "لا توجد شجرة مفاهيم لهذا النطاق بعد." else "${com.example.core.uiLabel("No concept summary tree for this scope yet")}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(treeNodes, key = { it.id }) { root ->
                val isExpanded = expandedState[root.id] ?: false
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_summary_node_${root.id}")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(ScholarRadius.sm))
                                .clickable { expandedState[root.id] = !isExpanded }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpanded) (if (isArabic) "طي" else com.example.core.uiLabel("Collapse")) else (if (isArabic) "توسيع" else com.example.core.uiLabel("Expand")),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = root.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (root.fileName.isNotBlank() && root.pageNumber != null) {
                                Text(
                                    text = if (isArabic) "ص ${root.pageNumber}" else "${com.example.core.sourcePagePrefix()}${root.pageNumber}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 6.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (root.shortSummary.isNotBlank()) {
                                    Text(
                                        text = root.shortSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (root.fileName.isNotBlank() && root.pageNumber != null) {
                                        TextButton(
                                            onClick = { onOpenSource(root.fileName, root.pageNumber) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            val pageTag = if (isArabic) "ص ${root.pageNumber}" else "${com.example.core.sourcePagePrefix()}${root.pageNumber}"
                                            Text("${root.fileName.removeSuffix(".pdf").take(16)} • $pageTag")
                                        }
                                    }
                                    TextButton(
                                        onClick = { onAskSmartTeacher(root.title, root.pageNumber) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isArabic) "اشرح" else com.example.core.uiLabel("Explain"))
                                    }
                                }
                                root.children.forEach { child ->
                                    Surface(
                                        shape = RoundedCornerShape(ScholarRadius.sm),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth().testTag("kb_summary_child_${child.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "• ${child.title}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (child.fileName.isNotBlank() && child.pageNumber != null) {
                                                    TextButton(
                                                        onClick = { onOpenSource(child.fileName, child.pageNumber) },
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) {
                                                        Text(if (isArabic) "ص ${child.pageNumber}" else "${com.example.core.sourcePagePrefix()}${child.pageNumber}")
                                                    }
                                                }
                                            }
                                            if (child.shortSummary.isNotBlank()) {
                                                Text(
                                                    text = child.shortSummary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Area 4: COVERAGE — Truthful indexing transparency per file with explicit states,
 * verified page counts only, OCR disclosure, and Resume / Reprocess actions.
 */
@Composable
fun KnowledgeCoverageSection(
    isArabic: Boolean,
    summaries: List<FileCoverageSummary>,
    isRunningOcr: Boolean,
    onResumeIndexing: (documentId: String) -> Unit,
    onReprocessFile: (documentId: String) -> Unit,
    onRunRemainingOcr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasOcrPending = remember(summaries) { summaries.any { it.ocrPendingPages > 0 } }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("kb_coverage_section"),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (hasOcrPending) {
            item(key = "coverage_ocr_banner") {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.scholarColors.warningContainer,
                    border = BorderStroke(0.6.dp, MaterialTheme.scholarColors.warning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isArabic) "بعض الصفحات المصوّرة تحتاج OCR لإكمال الفهرسة." else "${com.example.core.uiLabel("Some scanned pages need OCR to complete indexing")}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.scholarColors.warning,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRunRemainingOcr,
                            enabled = !isRunningOcr,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("kb_coverage_run_ocr")
                        ) {
                            Text(if (isArabic) "تشغيل OCR" else com.example.core.uiLabel("Run OCR"))
                        }
                    }
                }
            }
        }

        if (summaries.isEmpty()) {
            item(key = "coverage_empty") {
                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = studioHairlineBorder(0.6f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_coverage_empty_state")
                ) {
                    Text(
                        text = if (isArabic) "لا توجد ملفات في هذا النطاق لعرض تغطية الفهرسة." else "${com.example.core.uiLabel("No files in this scope to show indexing coverage")}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(ScholarSpacing.md)
                    )
                }
            }
        } else {
            items(summaries, key = { it.documentId }) { item ->
                val (badgeLabel, badgeIcon, badgeColor) = when (item.status) {
                    CoverageFileStatus.COMPLETED -> Triple(if (isArabic) "مكتمل" else com.example.core.uiLabel("Completed"), Icons.Rounded.CheckCircle, MaterialTheme.scholarColors.success)
                    CoverageFileStatus.PARTIAL -> Triple(if (isArabic) "جزئي" else com.example.core.uiLabel("Partial"), Icons.Rounded.WarningAmber, MaterialTheme.scholarColors.warning)
                    CoverageFileStatus.QUEUED -> Triple(if (isArabic) "قيد الانتظار" else com.example.core.uiLabel("Queued"), Icons.Rounded.Schedule, MaterialTheme.colorScheme.secondary)
                    CoverageFileStatus.FAILED -> Triple(if (isArabic) "تعذّر" else com.example.core.uiLabel("Failed"), Icons.Rounded.ErrorOutline, MaterialTheme.colorScheme.error)
                    CoverageFileStatus.UNSUPPORTED -> Triple(if (isArabic) "غير مدعوم" else com.example.core.uiLabel("Unsupported"), Icons.Rounded.ErrorOutline, MaterialTheme.colorScheme.onSurfaceVariant)
                    CoverageFileStatus.NOT_INDEXED -> Triple(if (isArabic) "غير مفهرس" else com.example.core.uiLabel("Not Indexed"), Icons.Rounded.Schedule, MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Surface(
                    shape = RoundedCornerShape(ScholarRadius.md),
                    color = MaterialTheme.colorScheme.surface,
                    border = studioHairlineBorder(0.65f),
                    modifier = Modifier.fillMaxWidth().testTag("kb_coverage_file_${item.documentId}")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = item.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(badgeIcon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(16.dp))
                                Text(badgeLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = badgeColor)
                            }
                        }

                        if (item.extractedPages != null && item.totalPages != null) {
                            Text(
                                text = if (isArabic) {
                                    "الصفحات المستخرجة: ${item.extractedPages} من ${item.totalPages}"
                                } else {
                                    "${com.example.core.uiLabel("Extracted pages")}: ${item.extractedPages} ${com.example.core.uiLabel("of")} ${item.totalPages}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            item.pageProgressFraction?.let { frac ->
                                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            }
                        }

                        Text(
                            text = item.reason(isArabic),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (item.canResume || item.canReprocess) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (item.canResume) {
                                    Button(
                                        onClick = { onResumeIndexing(item.documentId) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("kb_coverage_resume_${item.documentId}")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isArabic) "استئناف الفهرسة" else com.example.core.uiLabel("Resume"))
                                    }
                                }
                                if (item.canReprocess) {
                                    OutlinedButton(
                                        onClick = { onReprocessFile(item.documentId) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("kb_coverage_reprocess_${item.documentId}")
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isArabic) "إعادة المعالجة" else com.example.core.uiLabel("Reprocess"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProvenanceBadge(provenance: KnowledgeRelationProvenance, isArabic: Boolean) {
    val isAi = provenance == KnowledgeRelationProvenance.AI_INFERRED
    val bg = if (isAi) MaterialTheme.scholarColors.warningContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (isAi) MaterialTheme.scholarColors.warning else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(shape = RoundedCornerShape(ScholarRadius.pill), color = bg) {
        Text(
            text = if (isAi) {
                if (isArabic) "استدلال AI" else com.example.core.uiLabel("AI-inferred")
            } else {
                if (isArabic) "مستخرج" else com.example.core.uiLabel("Extracted")
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
