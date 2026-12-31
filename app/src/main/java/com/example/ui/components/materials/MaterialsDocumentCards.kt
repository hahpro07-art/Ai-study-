package com.example.ui.components.materials

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FilterAltOff
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.example.ui.components.KnowraMenu as DropdownMenu
import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AppLanguage
import com.example.core.StudyStrings
import com.example.data.local.PdfFileEntity
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.ScholarSizes
import com.example.ui.theme.ScholarSpacing
import com.example.ui.theme.scholarColors
import com.example.ui.theme.studioHairlineBorder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DocumentKindMeta(
    val labelAr: String,
    val labelEn: String,
    val badgeText: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun rememberDocumentKindMeta(doc: PdfFileEntity): DocumentKindMeta {
    val semantic = MaterialTheme.scholarColors
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val error = MaterialTheme.colorScheme.error

    return when (doc.documentKind.uppercase()) {
        "QUICK_NOTE" -> DocumentKindMeta(
            labelAr = "ملاحظة سريعة",
            labelEn = "Quick Note",
            badgeText = "NOTE",
            icon = Icons.Rounded.EditNote,
            accent = primary
        )
        "WHITEBOARD" -> DocumentKindMeta(
            labelAr = "سبورة",
            labelEn = "Whiteboard",
            badgeText = "BOARD",
            icon = Icons.Rounded.Draw,
            accent = secondary
        )
        "NOTEBOOK" -> DocumentKindMeta(
            labelAr = "دفتر",
            labelEn = "Notebook",
            badgeText = "BOOK",
            icon = Icons.AutoMirrored.Rounded.NoteAdd,
            accent = tertiary
        )
        "IMAGE" -> DocumentKindMeta(
            labelAr = "صور",
            labelEn = "Images",
            badgeText = "IMG",
            icon = Icons.Rounded.Image,
            accent = semantic.success
        )
        "EPUB" -> DocumentKindMeta(
            labelAr = "كتاب EPUB",
            labelEn = "EPUB",
            badgeText = "EPUB",
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            accent = primary
        )
        "OFFICE" -> {
            val fmt = doc.docFormat.uppercase().ifBlank { "DOC" }
            val officeIcon = when (fmt) {
                "PPTX" -> Icons.Rounded.Slideshow
                "XLSX" -> Icons.Rounded.TableChart
                else -> Icons.Rounded.Description
            }
            val officeAccent = when (fmt) {
                "PPTX" -> error
                "XLSX" -> semantic.success
                else -> primary
            }
            DocumentKindMeta(
                labelAr = fmt,
                labelEn = fmt,
                badgeText = fmt,
                icon = officeIcon,
                accent = officeAccent
            )
        }
        else -> DocumentKindMeta(
            labelAr = "ملف PDF",
            labelEn = "PDF",
            badgeText = doc.docFormat.uppercase().ifBlank { "PDF" },
            icon = Icons.Rounded.PictureAsPdf,
            accent = error
        )
    }
}

fun formatShortDocDate(millis: Long): String {
    if (millis <= 0L) return ""
    return runCatching {
        SimpleDateFormat("MMM d", Locale.US).format(Date(millis))
    }.getOrDefault("")
}

internal enum class PdfLibraryAction(val ar: String, val en: String) {
    COPY("إنشاء نسخة", "Duplicate"),
    COVER("اختيار صفحة الغلاف", "Choose cover page"),
    EXPORT("تصدير الملف الأصلي", "Export original"),
    LOCK("قفل الفتح من المكتبة", "Lock library access"),
    HISTORY("استعادة نسخة سابقة", "Restore previous version")
}

@Composable
private fun PdfLibraryItems(ar: Boolean, locked: Boolean, select: (PdfLibraryAction) -> Unit) {
    PdfLibraryAction.entries.forEach { action ->
        DropdownMenuItem(text = {
            Text(if (locked && action == PdfLibraryAction.LOCK) {
                if (ar) "إزالة قفل المكتبة" else "Remove library lock"
            } else if (ar) action.ar else action.en)
        }, leadingIcon = { Icon(when (action) {
            PdfLibraryAction.COPY -> Icons.Rounded.ContentCopy
            PdfLibraryAction.COVER -> Icons.Rounded.Image
            PdfLibraryAction.EXPORT -> Icons.Rounded.UploadFile
            PdfLibraryAction.LOCK -> Icons.Rounded.Lock
            PdfLibraryAction.HISTORY -> Icons.Rounded.History
        }, null) }, onClick = { select(action) }, modifier = Modifier.testTag("library_pdf_${action.name}"))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryDocumentGridCard(
    doc: PdfFileEntity,
    folderName: String,
    folderAccent: Color,
    isTrashMode: Boolean,
    language: AppLanguage,
    strings: StudyStrings,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    locked: Boolean = false,
    authorize: (() -> Unit) -> Unit = { it() },
    pdfAction: ((String) -> Unit)? = null,
    onMoveToSubject: (() -> Unit)? = null,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    thumbnailContent: @Composable (Modifier) -> Unit,
    isBeingDragged: Boolean = false,
    onDragStart: ((PdfFileEntity, Offset) -> Unit)? = null,
    onDragMove: ((Offset) -> Unit)? = null,
    onDragMovePosition: ((Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val semantic = MaterialTheme.scholarColors
    val kindMeta = rememberDocumentKindMeta(doc)
    val haptic = LocalHapticFeedback.current
    var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var cardOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var showOverflow by remember { mutableStateOf(false) }

    val pageLabel = strings.pagesCount(doc.pageCount)
    val sizeLabel = formatLibraryStorageBytes(doc.fileSizeBytes, isAr)
    val dateLabel = formatShortDocDate(doc.addedAtMillis)
    val progressLabel = if (!isTrashMode && doc.pageCount > 1 && doc.lastReadPage > 1) {
        if (isAr) "ص ${doc.lastReadPage}/${doc.pageCount}" else "${com.example.core.uiLabel("Page")} ${doc.lastReadPage}/${doc.pageCount}"
    } else null

    Card(
        shape = RoundedCornerShape(ScholarRadius.lg),
        border = studioHairlineBorder(0.75f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isBeingDragged) 6.dp else 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isBeingDragged) 0.42f else 1f }
            .onGloballyPositioned { coords ->
                cardCoords = coords
                if (coords.isAttached) cardOriginInRoot = coords.positionInRoot()
            }
            .combinedClickable(enabled = !isTrashMode, onClick = { authorize(onOpen) },
                onLongClick = { authorize { showOverflow = true } })
            .testTag("library_doc_card_${doc.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.84f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (locked) Text(if (isAr) "مقفل" else "Locked")
                else thumbnailContent(Modifier.fillMaxSize())

                Surface(
                    color = kindMeta.accent,
                    shape = RoundedCornerShape(ScholarRadius.xs),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = kindMeta.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = kindMeta.badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }


                if (progressLabel != null) {
                    Surface(
                        color = semantic.obsidianSurface.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(ScholarRadius.xs),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = progressLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = semantic.onObsidian,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (!isTrashMode) {
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        if (onDragStart != null) {
                            Box(contentAlignment = Alignment.Center,
                                modifier = Modifier.then(
                if (!isTrashMode && onDragStart != null) {
                    Modifier.pointerInput(doc.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val active = cardCoords
                                val startRoot = if (active != null && active.isAttached) {
                                    active.localToRoot(startOffset)
                                } else {
                                    cardOriginInRoot + startOffset
                                }
                                onDragStart.invoke(doc, startRoot)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val active = cardCoords
                                val rootPos = if (active != null && active.isAttached) {
                                    active.localToRoot(change.position)
                                } else {
                                    null
                                }
                                if (onDragMovePosition != null && rootPos != null) {
                                    onDragMovePosition.invoke(rootPos)
                                } else {
                                    onDragMove?.invoke(dragAmount)
                                }
                            },
                            onDragEnd = { onDragEnd?.invoke() },
                            onDragCancel = { onDragCancel?.invoke() }
                        )
                    }
                } else Modifier
            ).size(ScholarSizes.minTouchTarget)
                                    .onGloballyPositioned { cardCoords = it
                                        if (it.isAttached) cardOriginInRoot = it.positionInRoot() }
                            ) {
                                Icon(Icons.Rounded.DragHandle, contentDescription = if (isAr) "اسحب لنقل الملف" else "Drag to move file",
                                    modifier = Modifier.size(18.dp))
                            }
                        }
                        DropdownMenu(
                            expanded = showOverflow,
                            onDismissRequest = { showOverflow = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "فتح المستند" else com.example.core.uiLabel("Open Document")) },
                                leadingIcon = { Icon(kindMeta.icon, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    authorize(onOpen)
                                }
                            )
                            if (pdfAction != null) PdfLibraryItems(isAr, locked) {
                                showOverflow = false
                                pdfAction(it.name)
                            }
                            DropdownMenuItem(
                                text = { Text(strings.rename) },
                                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onRename()
                                }
                            )
                            if (onMoveToSubject != null) {
                                DropdownMenuItem(
                                    text = { Text(if (isAr) "نقل إلى مادة..." else "${com.example.core.uiLabel("Move to Subject")}...") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        showOverflow = false
                                        onMoveToSubject()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isAr) "نقل إلى السلة" else com.example.core.uiLabel("Move to Trash"),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    showOverflow = false
                                    onMoveToTrash()
                                }
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(folderAccent)
                    )
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Text(
                    text = buildString {
                        append(pageLabel)
                        if (doc.fileSizeBytes > 0L) append(" • ").append(sizeLabel)
                        if (dateLabel.isNotBlank()) append(" • ").append(dateLabel)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (isTrashMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onRestore,
                            shape = RoundedCornerShape(ScholarRadius.sm),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = ScholarSizes.minTouchTarget)
                        ) {
                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isAr) "استعادة" else com.example.core.uiLabel("Restore"),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = onDeletePermanently,
                            modifier = Modifier.size(ScholarSizes.minTouchTarget)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteForever,
                                contentDescription = if (isAr) "حذف نهائي" else com.example.core.uiLabel("Delete permanently"),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryDocumentListRow(
    doc: PdfFileEntity,
    folderName: String,
    folderAccent: Color,
    isTrashMode: Boolean,
    language: AppLanguage,
    strings: StudyStrings,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    locked: Boolean = false,
    authorize: (() -> Unit) -> Unit = { it() },
    pdfAction: ((String) -> Unit)? = null,
    onMoveToSubject: (() -> Unit)? = null,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    thumbnailContent: @Composable (Modifier) -> Unit,
    isBeingDragged: Boolean = false,
    onDragStart: ((PdfFileEntity, Offset) -> Unit)? = null,
    onDragMove: ((Offset) -> Unit)? = null,
    onDragMovePosition: ((Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val kindMeta = rememberDocumentKindMeta(doc)
    val sizeLabel = formatLibraryStorageBytes(doc.fileSizeBytes, isAr)
    val dateLabel = formatShortDocDate(doc.addedAtMillis)
    val haptic = LocalHapticFeedback.current
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rowOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var showOverflow by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(ScholarRadius.md),
        border = studioHairlineBorder(0.75f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isBeingDragged) 0.42f else 1f }
            .onGloballyPositioned { coords ->
                rowCoords = coords
                if (coords.isAttached) rowOriginInRoot = coords.positionInRoot()
            }
            .combinedClickable(enabled = !isTrashMode, onClick = { authorize(onOpen) },
                onLongClick = { authorize { showOverflow = true } })
            .testTag("library_doc_card_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 72.dp)
                    .clip(RoundedCornerShape(ScholarRadius.xs))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (locked) Text(if (isAr) "مقفل" else "Locked")
                else thumbnailContent(Modifier.fillMaxSize())
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = kindMeta.accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(ScholarRadius.xs)
                    ) {
                        Text(
                            text = kindMeta.badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = kindMeta.accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = doc.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(folderAccent)
                    )
                    Text(
                        text = buildString {
                            append(folderName)
                            append(" • ").append(strings.pagesCount(doc.pageCount))
                            if (doc.fileSizeBytes > 0L) append(" • ").append(sizeLabel)
                            if (dateLabel.isNotBlank()) append(" • ").append(dateLabel)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

            }

            if (isTrashMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRestore,
                        modifier = Modifier.size(ScholarSizes.minTouchTarget)
                    ) {
                        Icon(
                            Icons.Rounded.RestoreFromTrash,
                            contentDescription = if (isAr) "استعادة" else com.example.core.uiLabel("Restore"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onDeletePermanently,
                        modifier = Modifier.size(ScholarSizes.minTouchTarget)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteForever,
                            contentDescription = if (isAr) "حذف نهائي" else com.example.core.uiLabel("Delete permanently"),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            } else {
                Box {
                    if (onDragStart != null) {
                            Box(contentAlignment = Alignment.Center,
                                modifier = Modifier.then(
                if (!isTrashMode && onDragStart != null) {
                    Modifier.pointerInput(doc.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val active = rowCoords
                                val startRoot = if (active != null && active.isAttached) {
                                    active.localToRoot(startOffset)
                                } else {
                                    rowOriginInRoot + startOffset
                                }
                                onDragStart.invoke(doc, startRoot)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val active = rowCoords
                                val rootPos = if (active != null && active.isAttached) {
                                    active.localToRoot(change.position)
                                } else {
                                    null
                                }
                                if (onDragMovePosition != null && rootPos != null) {
                                    onDragMovePosition.invoke(rootPos)
                                } else {
                                    onDragMove?.invoke(dragAmount)
                                }
                            },
                            onDragEnd = { onDragEnd?.invoke() },
                            onDragCancel = { onDragCancel?.invoke() }
                        )
                    }
                } else Modifier
            ).size(ScholarSizes.minTouchTarget)
                                    .onGloballyPositioned { rowCoords = it
                                        if (it.isAttached) rowOriginInRoot = it.positionInRoot() }
                            ) {
                                Icon(Icons.Rounded.DragHandle, contentDescription = if (isAr) "اسحب لنقل الملف" else "Drag to move file",
                                    modifier = Modifier.size(18.dp))
                            }
                        }
                        DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isAr) "فتح المستند" else com.example.core.uiLabel("Open Document")) },
                            leadingIcon = { Icon(kindMeta.icon, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                authorize(onOpen)
                            }
                        )
                        if (pdfAction != null) PdfLibraryItems(isAr, locked) {
                            showOverflow = false
                            pdfAction(it.name)
                        }
                        DropdownMenuItem(
                            text = { Text(strings.rename) },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                onRename()
                            }
                        )
                        if (onMoveToSubject != null) {
                            DropdownMenuItem(
                                text = { Text(if (isAr) "نقل إلى مادة..." else "${com.example.core.uiLabel("Move to Subject")}...") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    onMoveToSubject()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isAr) "نقل إلى السلة" else com.example.core.uiLabel("Move to Trash"),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                showOverflow = false
                                onMoveToTrash()
                            }
                        )
                    }
                }
            }
        }
    }
}

enum class LibraryEmptyReason {
    EMPTY_UNFILED,
    EMPTY_LIBRARY,
    EMPTY_FOLDER,
    NO_SEARCH_OR_FILTER_MATCH,
    EMPTY_TRASH
}

@Composable
fun MaterialsEmptyState(
    reason: LibraryEmptyReason,
    folderTitle: String?,
    language: AppLanguage,
    onCreateOrImport: () -> Unit,
    onImportPdf: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.AR
    val icon: ImageVector
    val title: String
    val subtitle: String

    when (reason) {
        LibraryEmptyReason.EMPTY_UNFILED -> {
            icon = Icons.Rounded.Inbox
            title = if (isAr) "لا توجد ملفات غير موزعة" else com.example.core.uiLabel("No unfiled documents")
            subtitle = if (isAr) {
                "استورد أي ملف PDF سريع هنا ثم وزّعه لاحقاً على المادة الدراسية المناسبة."
            } else {
                "${com.example.core.uiLabel("Import standalone PDFs here anytime, then move them into a subject whenever you're ready")}."
            }
        }
        LibraryEmptyReason.EMPTY_TRASH -> {
            icon = Icons.Rounded.DeleteOutline
            title = if (isAr) "سلة المحذوفات فارغة" else com.example.core.uiLabel("Trash is empty")
            subtitle = if (isAr) {
                "عندما تنقل أي ملف إلى السلة، يمكنك استعادته أو حذفه نهائياً من هنا."
            } else {
                "${com.example.core.uiLabel("Files you move to Trash will appear here so you can restore or delete them permanently")}."
            }
        }
        LibraryEmptyReason.NO_SEARCH_OR_FILTER_MATCH -> {
            icon = Icons.Rounded.SearchOff
            title = if (isAr) "لا توجد نتائج مطابقة" else com.example.core.uiLabel("No matching materials")
            subtitle = if (isAr) {
                "جرّب كلمات بحث مختلفة."
            } else {
                "${com.example.core.uiLabel("Try a different search term")}."
            }
        }
        LibraryEmptyReason.EMPTY_FOLDER -> {
            icon = Icons.Rounded.FolderOff
            title = if (isAr) "المجلد «${folderTitle.orEmpty()}» فارغ" else "${com.example.core.uiLabel("No files in")} \"${folderTitle.orEmpty()}\""
            subtitle = if (isAr) {
                "استورد ملف PDF أو مستند Word/EPUB أو أنشئ دفتراً وابدأ الدراسة."
            } else {
                "${com.example.core.uiLabel("Import a PDF, Office/EPUB document, or create a notebook in this subject")}."
            }
        }
        LibraryEmptyReason.EMPTY_LIBRARY -> {
            icon = Icons.Rounded.UploadFile
            title = if (isAr) "لا توجد مستندات بعد" else com.example.core.uiLabel("No study materials yet")
            subtitle = if (isAr) {
                "استورد ملفات PDF والكتب والصور أو أنشئ ملاحظات وسبورات منظمة حسب المواد."
            } else {
                "${com.example.core.uiLabel("Import PDFs, books, slides, and photos—or create organized notebooks and whiteboards")}."
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(ScholarSpacing.xl)
            .testTag("library_empty_state_${reason.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(ScholarRadius.xl),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = studioHairlineBorder(0.75f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                when (reason) {
                    LibraryEmptyReason.EMPTY_TRASH -> Unit
                    LibraryEmptyReason.NO_SEARCH_OR_FILTER_MATCH -> {
                        FilledTonalButton(
                            onClick = onClearFilters,
                            shape = RoundedCornerShape(ScholarRadius.md),
                            modifier = Modifier
                                .heightIn(min = ScholarSizes.minTouchTarget)
                                .testTag("library_clear_filters_button")
                        ) {
                            Icon(Icons.Rounded.FilterAltOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isAr) "مسح الفلاتر والبحث" else com.example.core.uiLabel("Clear Search & Filters"))
                        }
                    }
                    LibraryEmptyReason.EMPTY_UNFILED,
                    LibraryEmptyReason.EMPTY_FOLDER,
                    LibraryEmptyReason.EMPTY_LIBRARY -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onImportPdf,
                                shape = RoundedCornerShape(ScholarRadius.md),
                                modifier = Modifier
                                    .heightIn(min = ScholarSizes.minTouchTarget)
                                    .testTag("library_empty_import_pdf_button")
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isAr) "استيراد PDF" else com.example.core.uiLabel("Import PDF"),
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = onCreateOrImport,
                                shape = RoundedCornerShape(ScholarRadius.md),
                                modifier = Modifier.heightIn(min = ScholarSizes.minTouchTarget)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isAr) "إنشاء" else com.example.core.uiLabel("Create"), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
