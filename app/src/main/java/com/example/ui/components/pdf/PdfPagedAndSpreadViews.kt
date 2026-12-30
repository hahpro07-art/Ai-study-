package com.example.ui.components.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.ecosystem.PdfZoomPreset
import com.example.domain.pdf.PdfPageRenderer
import com.example.domain.pdf.PdfSpreadCalculator
import com.example.ui.theme.ScholarRadius
import com.example.ui.theme.scholarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun buildNightModeColorFilter(): ColorFilter {
    val matrix = floatArrayOf(
        -0.88f, 0f, 0f, 0f, 224f,
        0f, -0.88f, 0f, 0f, 224f,
        0f, 0f, -0.84f, 0f, 220f,
        0f, 0f, 0f, 1f, 0f
    )
    return ColorFilter.colorMatrix(ColorMatrix(matrix))
}

@Composable
internal fun PdfSinglePagePagerView(
    pdfFileId: String,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    currentPageNumber: Int,
    totalPages: Int,
    zoomPreset: PdfZoomPreset,
    nightMode: Boolean,
    isAr: Boolean,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val initialIdx = (currentPageNumber - 1).coerceIn(0, safeTotal - 1)
    val pagerState = rememberPagerState(initialPage = initialIdx) { safeTotal }

    LaunchedEffect(currentPageNumber) {
        val target = (currentPageNumber - 1).coerceIn(0, safeTotal - 1)
        if (pagerState.currentPage != target) {
            pagerState.scrollToPage(target)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        val p = pagerState.currentPage + 1
        if (p != currentPageNumber) {
            onPageChanged(p)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_single_page_pager")
    ) { pageIdx ->
        val pageNum = pageIdx + 1
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            PdfStaticRenderedPageCard(
                pdfFileId = pdfFileId,
                pdfLocalFile = pdfLocalFile,
                pdfPageRenderer = pdfPageRenderer,
                pageNumber = pageNum,
                zoomPreset = zoomPreset,
                nightMode = nightMode,
                isAr = isAr,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
internal fun PdfTwoPageSpreadPagerView(
    pdfFileId: String,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    currentPageNumber: Int,
    totalPages: Int,
    zoomPreset: PdfZoomPreset,
    nightMode: Boolean,
    isAr: Boolean,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val spreads = remember(totalPages) { PdfSpreadCalculator.buildSpreads(totalPages) }
    val initialSpread = PdfSpreadCalculator.spreadIndexForPage(currentPageNumber, totalPages)
    val pagerState = rememberPagerState(initialPage = initialSpread.coerceIn(0, (spreads.size - 1).coerceAtLeast(0))) {
        spreads.size.coerceAtLeast(1)
    }

    LaunchedEffect(currentPageNumber, spreads.size) {
        val targetSpread = PdfSpreadCalculator.spreadIndexForPage(currentPageNumber, totalPages)
            .coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
        if (pagerState.currentPage != targetSpread) {
            pagerState.scrollToPage(targetSpread)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        val spread = spreads.getOrNull(pagerState.currentPage) ?: return@LaunchedEffect
        val firstPage = spread.first
        if (firstPage != currentPageNumber && spread.second != currentPageNumber) {
            onPageChanged(firstPage)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_two_page_spread_pager")
    ) { spreadIdx ->
        val (leftPage, rightPage) = spreads[spreadIdx]
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rightPage == null) {
                PdfStaticRenderedPageCard(
                    pdfFileId = pdfFileId,
                    pdfLocalFile = pdfLocalFile,
                    pdfPageRenderer = pdfPageRenderer,
                    pageNumber = leftPage,
                    zoomPreset = zoomPreset,
                    nightMode = nightMode,
                    isAr = isAr,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .fillMaxHeight()
                )
            } else {
                PdfStaticRenderedPageCard(
                    pdfFileId = pdfFileId,
                    pdfLocalFile = pdfLocalFile,
                    pdfPageRenderer = pdfPageRenderer,
                    pageNumber = leftPage,
                    zoomPreset = zoomPreset,
                    nightMode = nightMode,
                    isAr = isAr,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                PdfStaticRenderedPageCard(
                    pdfFileId = pdfFileId,
                    pdfLocalFile = pdfLocalFile,
                    pdfPageRenderer = pdfPageRenderer,
                    pageNumber = rightPage,
                    zoomPreset = zoomPreset,
                    nightMode = nightMode,
                    isAr = isAr,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun PdfStaticRenderedPageCard(
    pdfFileId: String,
    pdfLocalFile: File?,
    pdfPageRenderer: PdfPageRenderer?,
    pageNumber: Int,
    zoomPreset: PdfZoomPreset,
    nightMode: Boolean,
    isAr: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val nightFilter = remember(nightMode) { if (nightMode) buildNightModeColorFilter() else null }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val targetWidthPx = with(density) {
            com.example.domain.pdf.PdfRenderCache.quantizeTargetWidthPx(
                maxWidth.toPx().toInt().coerceIn(720, 2880),
                1.0f
            )
        }
        val bitmap by produceState<Bitmap?>(
            initialValue = null,
            key1 = pdfFileId,
            key2 = pageNumber,
            key3 = "${pdfLocalFile?.absolutePath}:${pdfLocalFile?.lastModified()}:$targetWidthPx"
        ) {
            if (pdfLocalFile == null || pdfPageRenderer == null || !pdfLocalFile.exists()) {
                value = null
                return@produceState
            }
            value = withContext(Dispatchers.IO) {
                runCatching {
                    pdfPageRenderer.renderPageBitmap(
                        file = pdfLocalFile,
                        pageIndexZeroBased = (pageNumber - 1).coerceAtLeast(0),
                        targetWidthPx = targetWidthPx
                    )
                }.getOrNull()
            }
        }

        val scaleMode = when (zoomPreset) {
            PdfZoomPreset.FIT_WIDTH -> ContentScale.FillWidth
            PdfZoomPreset.FIT_PAGE -> ContentScale.Fit
            PdfZoomPreset.AUTO -> ContentScale.Fit
        }

        val imgBitmap = remember(bitmap) { bitmap?.takeIf { !it.isRecycled }?.asImageBitmap() }
        val aspect = remember(bitmap) {
            val b = bitmap
            if (b != null && b.height > 0) (b.width.toFloat() / b.height.toFloat()).coerceIn(0.45f, 2.2f) else 0.707f
        }

        Box(
            modifier = Modifier
                .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                .background(if (nightMode) Color(0xFF14181F) else Color.White, RoundedCornerShape(4.dp))
                .border(BorderStroke(0.75.dp, MaterialTheme.scholarColors.hairlineBorder)),
            contentAlignment = Alignment.Center
        ) {
            if (imgBitmap != null) {
                Image(
                    bitmap = imgBitmap,
                    contentDescription = if (isAr) "صفحة PDF رقم $pageNumber" else "${com.example.core.uiLabel("PDF page")} $pageNumber",
                    contentScale = scaleMode,
                    colorFilter = nightFilter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
            Surface(
                shape = RoundedCornerShape(ScholarRadius.pill),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Text(
                    text = pageNumber.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}
