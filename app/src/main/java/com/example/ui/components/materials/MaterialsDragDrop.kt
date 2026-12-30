package com.example.ui.components.materials

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.data.local.PdfFileEntity
import com.example.data.local.UNFILED_SUBJECT_ID
import com.example.data.remote.StudySubject
import com.example.domain.core.SemesterFolder
import com.example.ui.theme.ScholarRadius
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Pure Kotlin hit-tester mapping a pointer position to the best matching subject/unfiled drop zone.
 * Zone keys may be namespaced (e.g., `sidebar:sub_1` or `dock:sub_1`) so multiple drop targets
 * for the same subject can stay registered simultaneously.
 */
internal fun findDropTargetSubjectId(
    pointerInRoot: Offset,
    dropZones: Map<String, Rect>,
    sourceSubjectId: String,
    hitSlopPx: Float = 18f
): String? {
    val normalizedSource = sourceSubjectId.ifBlank { UNFILED_SUBJECT_ID }
    var bestTarget: String? = null
    var bestDistance = Float.MAX_VALUE

    for ((zoneKey, rect) in dropZones) {
        if (rect.isEmpty) continue
        val subjectId = zoneKey.substringAfter(':', zoneKey)
        if (subjectId == normalizedSource) continue
        val expanded = Rect(
            left = rect.left - hitSlopPx,
            top = rect.top - hitSlopPx,
            right = rect.right + hitSlopPx,
            bottom = rect.bottom + hitSlopPx
        )
        if (expanded.contains(pointerInRoot)) {
            val center = rect.center
            val dist = hypot(pointerInRoot.x - center.x, pointerInRoot.y - center.y)
            if (dist < bestDistance) {
                bestDistance = dist
                bestTarget = subjectId
            }
        }
    }
    return bestTarget
}

/**
 * Pure Kotlin hit-tester mapping a pointer position to the best matching parent Folder drop zone
 * (or [SemesterFolder.ROOT_DROP_TARGET_ID] to move a subject back outside folders).
 */
internal fun findDropTargetFolderId(
    pointerInRoot: Offset,
    folderDropZones: Map<String, Rect>,
    sourceFolderId: String?,
    hitSlopPx: Float = 14f
): String? {
    val normalizedSource = sourceFolderId?.takeIf { it.isNotBlank() } ?: SemesterFolder.ROOT_DROP_TARGET_ID
    var bestTarget: String? = null
    var bestIsDirectHit = false
    var bestDistance = Float.MAX_VALUE

    for ((zoneKey, rect) in folderDropZones) {
        if (rect.isEmpty) continue
        val folderId = zoneKey.substringAfter(':', zoneKey)
        if (folderId == normalizedSource) continue
        val isDirectHit = rect.contains(pointerInRoot)
        val isSlopHit = !isDirectHit && Rect(
            left = rect.left - hitSlopPx,
            top = rect.top - hitSlopPx,
            right = rect.right + hitSlopPx,
            bottom = rect.bottom + hitSlopPx
        ).contains(pointerInRoot)
        if (isDirectHit || isSlopHit) {
            val center = rect.center
            val dist = hypot(pointerInRoot.x - center.x, pointerInRoot.y - center.y)
            val isBetter = (isDirectHit && !bestIsDirectHit) ||
                (isDirectHit == bestIsDirectHit && dist < bestDistance)
            if (isBetter) {
                bestIsDirectHit = isDirectHit
                bestDistance = dist
                bestTarget = folderId
            }
        }
    }
    return bestTarget
}

@Stable
class MaterialsDragDropState {
    var draggingDoc by mutableStateOf<PdfFileEntity?>(null)
        private set
    var draggingSubject by mutableStateOf<StudySubject?>(null)
        private set
    var draggingSubjectSourceFolderId by mutableStateOf<String?>(null)
        private set
    var pointerInRoot by mutableStateOf(Offset.Zero)
        private set
    var rootOriginInRoot by mutableStateOf(Offset.Zero)
    val dropZones = mutableStateMapOf<String, Rect>()
    val folderDropZones = mutableStateMapOf<String, Rect>()

    val isDraggingAny: Boolean
        get() = draggingDoc != null || draggingSubject != null

    val hoveredTargetId: String?
        get() {
            val doc = draggingDoc ?: return null
            return findDropTargetSubjectId(
                pointerInRoot = pointerInRoot,
                dropZones = dropZones,
                sourceSubjectId = doc.subjectId
            )
        }

    val hoveredFolderTargetId: String?
        get() {
            if (draggingSubject == null) return null
            return findDropTargetFolderId(
                pointerInRoot = pointerInRoot,
                folderDropZones = folderDropZones,
                sourceFolderId = draggingSubjectSourceFolderId
            )
        }

    fun startDrag(doc: PdfFileEntity, initialPointerInRoot: Offset) {
        draggingSubject = null
        draggingSubjectSourceFolderId = null
        draggingDoc = doc
        pointerInRoot = initialPointerInRoot
    }

    fun startSubjectDrag(
        subject: StudySubject,
        sourceFolderId: String?,
        initialPointerInRoot: Offset
    ) {
        draggingDoc = null
        draggingSubject = subject
        draggingSubjectSourceFolderId = sourceFolderId
        pointerInRoot = initialPointerInRoot
    }

    fun updateDragBy(delta: Offset) {
        if (isDraggingAny) {
            pointerInRoot += delta
        }
    }

    fun updateDragPosition(pointerInRoot: Offset) {
        if (isDraggingAny) {
            this.pointerInRoot = pointerInRoot
        }
    }

    fun endDrag(): Pair<PdfFileEntity, String>? {
        val doc = draggingDoc
        val target = hoveredTargetId
        draggingDoc = null
        pointerInRoot = Offset.Zero
        return if (doc != null && target != null) doc to target else null
    }

    /**
     * Ends an active subject drag. Returns `(subject, targetFolderId)` where `targetFolderId` is
     * `null` when dropped onto the root/unassigned drop zone, or `null` pair if dropped nowhere.
     */
    fun endSubjectDrag(): Pair<StudySubject, String?>? {
        val subject = draggingSubject
        val rawTarget = hoveredFolderTargetId
        draggingSubject = null
        draggingSubjectSourceFolderId = null
        pointerInRoot = Offset.Zero
        if (subject == null || rawTarget == null) return null
        val targetId = rawTarget.takeUnless { it == SemesterFolder.ROOT_DROP_TARGET_ID }
        return subject to targetId
    }

    fun cancelDrag() {
        draggingDoc = null
        pointerInRoot = Offset.Zero
    }

    fun cancelSubjectDrag() {
        draggingSubject = null
        draggingSubjectSourceFolderId = null
        pointerInRoot = Offset.Zero
    }

    fun registerDropZone(zoneKey: String, boundsInRoot: Rect) {
        if (dropZones[zoneKey] != boundsInRoot) {
            dropZones[zoneKey] = boundsInRoot
        }
    }

    fun unregisterDropZone(zoneKey: String) {
        dropZones.remove(zoneKey)
    }

    fun unregisterDropZonesWithPrefix(prefix: String) {
        val matchingKeys = dropZones.keys.filter { it.startsWith(prefix) }
        matchingKeys.forEach { dropZones.remove(it) }
    }

    fun registerFolderDropZone(zoneKey: String, boundsInRoot: Rect) {
        if (folderDropZones[zoneKey] != boundsInRoot) {
            folderDropZones[zoneKey] = boundsInRoot
        }
    }

    fun unregisterFolderDropZone(zoneKey: String) {
        folderDropZones.remove(zoneKey)
    }

    fun unregisterFolderDropZonesWithPrefix(prefix: String) {
        val matchingKeys = folderDropZones.keys.filter { it.startsWith(prefix) }
        matchingKeys.forEach { folderDropZones.remove(it) }
    }
}

@Composable
fun DragDropFloatingSubjectDock(
    dragState: MaterialsDragDropState,
    subjects: List<StudySubject>,
    language: AppLanguage,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val draggingDoc = dragState.draggingDoc
    val hoveredTarget = dragState.hoveredTargetId
    val sourceSubjectId = draggingDoc?.subjectId?.ifBlank { UNFILED_SUBJECT_ID }

    LaunchedEffect(draggingDoc == null) {
        if (draggingDoc == null) {
            dragState.unregisterDropZonesWithPrefix("dock:")
        }
    }
    DisposableEffect(Unit) {
        onDispose { dragState.unregisterDropZonesWithPrefix("dock:") }
    }

    AnimatedVisibility(
        visible = draggingDoc != null,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.lg),
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.98f),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("drag_drop_subject_dock")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isAr) "اسحب وأفلت على المادة المستهدفة" else com.example.core.uiLabel("Drop onto target subject"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isUnfiledSource = sourceSubjectId == UNFILED_SUBJECT_ID
                    val isUnfiledHovered = hoveredTarget == UNFILED_SUBJECT_ID
                    Surface(
                        shape = RoundedCornerShape(ScholarRadius.pill),
                        color = when {
                            isUnfiledHovered -> MaterialTheme.colorScheme.primary
                            isUnfiledSource -> MaterialTheme.colorScheme.surfaceContainerLow
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (isUnfiledHovered) 2.dp else 1.dp,
                            color = if (isUnfiledHovered) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    dragState.registerDropZone("dock:$UNFILED_SUBJECT_ID", coords.boundsInRoot())
                                }
                            }
                            .testTag("drop_zone_dock_unfiled")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkBorder,
                                contentDescription = null,
                                tint = if (isUnfiledHovered) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isUnfiledHovered) FontWeight.Bold else FontWeight.Medium,
                                color = if (isUnfiledHovered) MaterialTheme.colorScheme.onPrimary
                                else if (isUnfiledSource) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    subjects.forEach { subject ->
                        val isSource = sourceSubjectId == subject.id
                        val isHovered = hoveredTarget == subject.id
                        val dotColor = subjectFolderColor(subject.colorIndex)
                        Surface(
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = when {
                                isHovered -> MaterialTheme.colorScheme.primary
                                isSource -> MaterialTheme.colorScheme.surfaceContainerLow
                                else -> MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (isHovered) 2.dp else 1.dp,
                                color = if (isHovered) MaterialTheme.colorScheme.primary
                                else dotColor.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    if (coords.isAttached) {
                                        dragState.registerDropZone("dock:${subject.id}", coords.boundsInRoot())
                                    }
                                }
                                .testTag("drop_zone_dock_${subject.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(if (isHovered) MaterialTheme.colorScheme.onPrimary else dotColor)
                                )
                                Text(
                                    text = subject.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isHovered) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isHovered) MaterialTheme.colorScheme.onPrimary
                                    else if (isSource) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DragDropFloatingGhostCard(
    dragState: MaterialsDragDropState,
    subjectsById: Map<String, StudySubject>,
    language: AppLanguage
) {
    val doc = dragState.draggingDoc ?: return
    val isAr = language == AppLanguage.AR
    val parentDirection = LocalLayoutDirection.current
    val hoveredId = dragState.hoveredTargetId
    val hoveredLabel = when (hoveredId) {
        null -> null
        UNFILED_SUBJECT_ID -> if (isAr) "غير موزع" else com.example.core.uiLabel("Unfiled")
        else -> subjectsById[hoveredId]?.title
    }
    var overlayOriginInRoot by remember { mutableStateOf<Offset?>(null) }
    val localOffset = dragState.pointerInRoot - (overlayOriginInRoot ?: dragState.rootOriginInRoot)
    val kindMeta = rememberDocumentKindMeta(doc)
    var ghostSize by remember { mutableStateOf(IntSize.Zero) }

    // Physical LTR overlay so pointerInRoot/dragAmount map 1:1 to screen coordinates in both Arabic RTL & English LTR
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) overlayOriginInRoot = coords.positionInRoot()
                }
        ) {
            val density = LocalDensity.current
            val containerW = with(density) { maxWidth.toPx() }
            val containerH = with(density) { maxHeight.toPx() }
            val maxX = (containerW - ghostSize.width.toFloat()).coerceAtLeast(0f)
            val maxY = (containerH - ghostSize.height.toFloat()).coerceAtLeast(0f)
            val anchorX = (localOffset.x - ghostSize.width * 0.5f).coerceIn(0f, maxX)
            val anchorY = (localOffset.y - ghostSize.height * 0.85f).coerceIn(0f, maxY)

            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = if (hoveredLabel != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (hoveredLabel != null) MaterialTheme.colorScheme.primary else kindMeta.accent
                ),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset(
                            x = anchorX.roundToInt(),
                            y = anchorY.roundToInt()
                        )
                    }
                    .onSizeChanged { ghostSize = it }
                    .widthIn(min = 160.dp, max = 230.dp)
                    .testTag("drag_drop_ghost_card")
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides parentDirection) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = kindMeta.icon,
                                contentDescription = null,
                                tint = kindMeta.accent,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = doc.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (hoveredLabel != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = if (isAr) "إفلات في: $hoveredLabel" else "${com.example.core.uiLabel("Drop in")}: $hoveredLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DragDropFloatingSubjectGhostCard(
    dragState: MaterialsDragDropState,
    foldersById: Map<String, SemesterFolder>,
    language: AppLanguage
) {
    val subject = dragState.draggingSubject ?: return
    val isAr = language == AppLanguage.AR
    val parentDirection = LocalLayoutDirection.current
    val hoveredId = dragState.hoveredFolderTargetId
    val hoveredLabel = when (hoveredId) {
        null -> null
        SemesterFolder.ROOT_DROP_TARGET_ID -> if (isAr) "خارج المجلدات" else com.example.core.uiLabel("Outside folders")
        else -> foldersById[hoveredId]?.name
    }
    var overlayOriginInRoot by remember { mutableStateOf<Offset?>(null) }
    val localOffset = dragState.pointerInRoot - (overlayOriginInRoot ?: dragState.rootOriginInRoot)
    val accent = subjectFolderColor(subject.colorIndex)
    var ghostSize by remember { mutableStateOf(IntSize.Zero) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) overlayOriginInRoot = coords.positionInRoot()
                }
        ) {
            val density = LocalDensity.current
            val containerW = with(density) { maxWidth.toPx() }
            val containerH = with(density) { maxHeight.toPx() }
            val maxX = (containerW - ghostSize.width.toFloat()).coerceAtLeast(0f)
            val maxY = (containerH - ghostSize.height.toFloat()).coerceAtLeast(0f)
            val anchorX = (localOffset.x - ghostSize.width * 0.5f).coerceIn(0f, maxX)
            val anchorY = (localOffset.y - ghostSize.height * 0.85f).coerceIn(0f, maxY)

            Surface(
                shape = RoundedCornerShape(ScholarRadius.md),
                color = if (hoveredLabel != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (hoveredLabel != null) MaterialTheme.colorScheme.primary else accent
                ),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset(
                            x = anchorX.roundToInt(),
                            y = anchorY.roundToInt()
                        )
                    }
                    .onSizeChanged { ghostSize = it }
                    .widthIn(min = 160.dp, max = 236.dp)
                    .testTag("drag_drop_subject_ghost_card")
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides parentDirection) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                text = subject.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (hoveredLabel != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (isAr) "إفلات في: $hoveredLabel" else "${com.example.core.uiLabel("Drop in")}: $hoveredLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = if (isAr) "اسحب لإفلات المادة داخل مجلد" else com.example.core.uiLabel("Drag onto a folder"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
