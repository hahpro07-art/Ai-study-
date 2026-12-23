package com.example.ui.components.office

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.office.DocxBlock
import com.example.domain.office.DocxDocument
import com.example.domain.office.OfficeTextAlign
import com.example.ui.theme.ScholarRadius

/**
 * Offline visual Word (.docx) document viewer displaying headings, rich formatting,
 * colors, highlights, RTL/LTR paragraphs, lists, inline images, and bordered tables
 * on an academic A4-style paper surface.
 */
@Composable
internal fun DocxStyledDocumentViewer(
    document: DocxDocument,
    isAr: Boolean,
    modifier: Modifier = Modifier
) {
    if (document.blocks.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "المستند فارغ أو تعذّرت قراءة تنسيقه." else "Document is empty or unreadable.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    var textScale by remember { mutableFloatStateOf(1f) }
    val transformState = rememberTransformableState { zoomChange, _, _ ->
        textScale = (textScale * zoomChange).coerceIn(0.8f, 1.85f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { textScale = if (textScale > 1.15f) 1f else 1.35f })
            }
            .then(if (textScale > 1.02f) Modifier.transformable(state = transformState) else Modifier)
            .testTag("docx_visual_viewer")
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White,
                    shadowElevation = 4.dp,
                    border = BorderStroke(0.5.dp, Color(0xFFCBD5E1)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 780.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (block in document.blocks) {
                            when (block) {
                                is DocxBlock.Paragraph -> DocxParagraphView(block, textScale)
                                is DocxBlock.Image -> DocxImageView(block)
                                is DocxBlock.Table -> DocxTableView(block, textScale)
                            }
                        }
                    }
                }
            }
        }

        if (textScale > 1.05f || textScale < 0.95f) {
            Surface(
                onClick = { textScale = 1f },
                shape = RoundedCornerShape(ScholarRadius.pill),
                color = MaterialTheme.colorScheme.primaryContainer,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            ) {
                Text(
                    text = "${(textScale * 100).toInt()}% • ${if (isAr) "إعادة الضبط" else "Reset"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun DocxParagraphView(
    para: DocxBlock.Paragraph,
    textScale: Float
) {
    val baseSp = when (para.headingLevel) {
        1 -> 22f
        2 -> 18.5f
        3 -> 16f
        4 -> 14.5f
        else -> 13.5f
    }
    val isHeading = para.headingLevel > 0
    val direction = if (para.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val align = when (para.align) {
        OfficeTextAlign.CENTER -> TextAlign.Center
        OfficeTextAlign.END -> TextAlign.End
        OfficeTextAlign.JUSTIFY -> TextAlign.Justify
        OfficeTextAlign.START -> if (para.isRtl) TextAlign.Right else TextAlign.Left
    }

    val annotated: AnnotatedString = remember(para, textScale, baseSp) {
        buildAnnotatedString {
            if (!para.bulletPrefix.isNullOrBlank()) {
                pushStyle(
                    SpanStyle(
                        color = Color(0xFF0F172A),
                        fontSize = (baseSp * textScale).sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                append("${para.bulletPrefix}  ")
                pop()
            }
            for (run in para.runs) {
                val deco = when {
                    run.underline && run.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                    run.underline -> TextDecoration.Underline
                    run.strike -> TextDecoration.LineThrough
                    else -> TextDecoration.None
                }
                val defaultInk = if (isHeading) Color(0xFF0F172A) else Color(0xFF1E293B)
                val sizeSp = ((run.fontSizeSp ?: baseSp) * textScale).coerceIn(10f, 38f).sp
                pushStyle(
                    SpanStyle(
                        color = run.colorArgb?.let { Color(it) } ?: defaultInk,
                        background = run.highlightArgb?.let { Color(it) } ?: Color.Unspecified,
                        fontSize = sizeSp,
                        fontWeight = if (run.bold || isHeading) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = deco
                    )
                )
                append(run.text)
                pop()
            }
        }
    }

    val mod = Modifier
        .fillMaxWidth()
        .padding(top = if (isHeading) 10.dp else 0.dp, start = (para.indentLevel * 18).dp)
        .then(
            if (para.shadingColorArgb != null) {
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(para.shadingColorArgb))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            } else {
                Modifier
            }
        )
        .then(
            if (para.hasLeftBorder) {
                Modifier
                    .border(BorderStroke(0.dp, Color.Transparent))
                    .padding(start = 10.dp)
            } else {
                Modifier
            }
        )

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(
            text = annotated,
            textAlign = align,
            lineHeight = (baseSp * textScale * 1.48f).sp,
            modifier = mod
        )
    }
}

@Composable
private fun DocxImageView(image: DocxBlock.Image) {
    val bmp = remember(image.bitmap) {
        image.bitmap.takeIf { !it.isRecycled }?.asImageBitmap()
    } ?: return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .aspectRatio(image.aspectRatio)
                .clip(RoundedCornerShape(8.dp))
                .border(0.5.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
        )
    }
}

@Composable
private fun DocxTableView(
    table: DocxBlock.Table,
    textScale: Float
) {
    val hScroll = rememberScrollState()
    val maxCols = table.rows.maxOfOrNull { row -> row.sumOf { it.colSpan } } ?: 1
    val minCellWidth = if (maxCols <= 4) 110.dp else 135.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(0.75.dp, Color(0xFFCBD5E1), RoundedCornerShape(6.dp))
            .horizontalScroll(hScroll)
    ) {
        Column {
            for (row in table.rows) {
                Row(modifier = Modifier.background(Color.White)) {
                    for (cell in row) {
                        val bg = when {
                            cell.fillColorArgb != null -> Color(cell.fillColorArgb)
                            cell.isHeader -> Color(0xFFF1F5F9)
                            else -> Color.White
                        }
                        Box(
                            modifier = Modifier
                                .width(minCellWidth * cell.colSpan.coerceAtLeast(1))
                                .background(bg)
                                .border(0.5.dp, Color(0xFFCBD5E1))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (p in cell.paragraphs) {
                                    DocxParagraphView(
                                        para = if (cell.isHeader) {
                                            p.copy(runs = p.runs.map { it.copy(bold = true) })
                                        } else {
                                            p
                                        },
                                        textScale = textScale * 0.9f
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
