@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.ui.components.office

import com.example.ui.components.KnowraMenuItem as DropdownMenuItem
import com.example.ui.components.KnowraMenu as DropdownMenu
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.ui.theme.ScholarRadius
import java.io.File

private enum class ScanEnhancementFilter { ORIGINAL, CLEAR_SCAN, BW_DOCUMENT }

/**
 * High-resolution adaptive viewer for standalone images and scanned document pages.
 * - Preserves original file bytes, transparency (checkerboard backdrop), and EXIF orientation.
 * - Decodes at 2048px initially and upgrades to 4096px automatically when zooming in.
 * - Provides non-destructive 90° rotation, pinch/double-tap zoom up to 5x, pan, and GPU Scan Clarity filters.
 */
@Composable
internal fun ImageAndScanViewer(
    file: File?,
    isAr: Boolean,
    onOpenExternally: (() -> Unit)? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (file == null || !file.exists()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = if (isAr) "ملف الصورة غير متوفر." else "${com.example.core.uiLabel("Image file is unavailable")}.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val fileMod = file.lastModified()
    val fileLen = file.length()
    var zoomScale by remember(file.absolutePath, fileMod, fileLen) { mutableFloatStateOf(1f) }
    var panOffset by remember(file.absolutePath, fileMod, fileLen) { mutableStateOf(Offset.Zero) }
    var rotationDeg by remember(file.absolutePath, fileMod, fileLen) { mutableIntStateOf(0) }
    var scanFilter by remember(file.absolutePath, fileMod, fileLen) { mutableStateOf(ScanEnhancementFilter.ORIGINAL) }

    val desiredDecodeMaxPx = if (zoomScale >= 1.55f) 4096 else 2048
    val nativeDimensions by produceState<Pair<Int, Int>?>(
        initialValue = null,
        file.absolutePath,
        fileMod,
        fileLen
    ) {
        value = MultiFormatDocumentExtractor.readImageMetadata(file)
    }
    val nativeMaxDim = nativeDimensions?.let { maxOf(it.first, it.second) } ?: Int.MAX_VALUE
    val targetDecodeMaxPx = minOf(desiredDecodeMaxPx, nativeMaxDim.coerceAtLeast(1))

    var lastStableBitmap by remember(file.absolutePath, fileMod, fileLen) { mutableStateOf<Bitmap?>(null) }
    var lastDecodedCap by remember(file.absolutePath, fileMod, fileLen) { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(
        file.absolutePath,
        fileMod,
        fileLen,
        targetDecodeMaxPx
    ) {
        // Skip wasteful re-decode if we already decoded at or above the effective target cap
        val existing = lastStableBitmap
        if (existing != null && !existing.isRecycled && lastDecodedCap >= targetDecodeMaxPx) {
            return@LaunchedEffect
        }
        val loaded = MultiFormatDocumentExtractor.decodeImageForViewing(
            file = file,
            maxDimensionPx = targetDecodeMaxPx,
            preserveTransparency = true
        )
        if (loaded != null) {
            lastStableBitmap = loaded
            lastDecodedCap = targetDecodeMaxPx
        }
    }
    // Never show the previous file while decoding a new image.
    val activeBitmap = lastStableBitmap

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (zoomScale * zoomChange).coerceIn(1f, 5.0f)
        zoomScale = next
        val maxPan = 950f * (next - 1f).coerceAtLeast(0f)
        panOffset = if (next > 1.02f) {
            Offset(
                x = (panOffset.x + panChange.x).coerceIn(-maxPan, maxPan),
                y = (panOffset.y + panChange.y).coerceIn(-maxPan, maxPan)
            )
        } else {
            Offset.Zero
        }
    }

    val colorFilter = remember(scanFilter) {
        when (scanFilter) {
            ScanEnhancementFilter.ORIGINAL -> null
            ScanEnhancementFilter.CLEAR_SCAN -> {
                // Boost contrast & whiten paper background non-destructively
                val contrast = 1.28f
                val translate = -28f
                ColorFilter.colorMatrix(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            ScanEnhancementFilter.BW_DOCUMENT -> {
                // Desaturated high-contrast ink-on-paper scan filter
                val sat = ColorMatrix().apply { setToSaturation(0f) }
                val c = 1.55f
                val t = -55f
                val contrast = ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                sat.timesAssign(contrast)
                ColorFilter.colorMatrix(sat)
            }
        }
    }

    val sizeLabel = remember(file.length(), nativeDimensions) {
        val kb = (file.length() / 1024L).coerceAtLeast(1L)
        val sizeStr = if (kb >= 1024L) String.format("%.1f MB", kb / 1024.0) else "$kb KB"
        val dimsStr = nativeDimensions?.let { (w, h) -> "${w}×${h}px" }
        if (dimsStr != null) "$dimsStr • $sizeStr" else sizeStr
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .testTag("image_and_scan_viewer")
    ) {
        // Non-destructive scan enhancement, rotation, and zoom toolbar
        if (!isFullscreen) Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { rotationDeg = (rotationDeg + 90) % 360 },
                        modifier = Modifier.testTag("image_rotate_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.RotateRight,
                            contentDescription = if (isAr) "تدوير 90°" else "${com.example.core.uiLabel("Rotate 90")}°"
                        )
                    }
                    if (zoomScale > 1.05f || rotationDeg != 0) {
                        IconButton(
                            onClick = {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                                rotationDeg = 0
                            },
                            modifier = Modifier.testTag("image_reset_button")
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = if (isAr) "إعادة الضبط" else com.example.core.uiLabel("Reset view"))
                        }
                    }

                    listOf(
                        ScanEnhancementFilter.ORIGINAL to (if (isAr) "الأصلي" else com.example.core.uiLabel("Original")),
                        ScanEnhancementFilter.CLEAR_SCAN to (if (isAr) "تحسين المستند" else com.example.core.uiLabel("Clear Scan")),
                        ScanEnhancementFilter.BW_DOCUMENT to (if (isAr) "أبيض وأسود" else com.example.core.uiLabel("B&W"))
                    ).forEach { (mode, label) ->
                        val selected = scanFilter == mode
                        Surface(
                            onClick = { scanFilter = mode },
                            shape = RoundedCornerShape(ScholarRadius.pill),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("image_filter_${mode.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                if (mode != ScanEnhancementFilter.ORIGINAL) {
                                    Icon(
                                        Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                    var more by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { more = true }, modifier = Modifier.testTag("image_more_button")) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = if (isAr) "المزيد" else com.example.core.uiLabel("More"))
                        }
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val next = (zoomScale - 0.35f).coerceAtLeast(1f)
                                        zoomScale = next
                                        if (next <= 1.02f) panOffset = Offset.Zero
                                    },
                                    enabled = zoomScale > 1.05f,
                                    modifier = Modifier.testTag("image_zoom_out_button")
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = if (isAr) "تصغير" else com.example.core.uiLabel("Zoom out"))
                                }
                                Text(
                                    text = "${(zoomScale * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = { zoomScale = (zoomScale + 0.45f).coerceAtMost(5.0f) },
                                    enabled = zoomScale < 4.95f,
                                    modifier = Modifier.testTag("image_zoom_in_button")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = if (isAr) "تكبير" else com.example.core.uiLabel("Zoom in"))
                                }
                            }
                            if (onOpenExternally != null) DropdownMenuItem(
                                text = { Text(if (isAr) "فتح بتطبيق آخر" else com.example.core.uiLabel("Open externally")) },
                                modifier = Modifier.testTag("office_open_external_button"),
                                onClick = { more = false; onOpenExternally() }
                            )
                        }
                    }
                    if (onToggleFullscreen != null) {
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("image_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = if (isAr) "ملء الشاشة" else com.example.core.uiLabel("Fullscreen"),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoomScale > 1.25f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoomScale = 2.4f
                            }
                        }
                    )
                }
                .transformable(state = transformState, canPan = { zoomScale > 1.02f }),
            contentAlignment = Alignment.Center
        ) {
            if (activeBitmap == null) {
                val showLoading by produceState(false, file.absolutePath, fileMod, fileLen) {
                    kotlinx.coroutines.delay(180)
                    value = true
                }
                if (showLoading) CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(34.dp))
            } else {
                val imgBmp = remember(activeBitmap) { activeBitmap.asImageBitmap() }
                val hasAlpha = activeBitmap.hasAlpha()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                            rotationZ = rotationDeg.toFloat()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (hasAlpha) {
                        TransparencyCheckerboardBackdrop(modifier = Modifier.fillMaxSize())
                    }
                    Image(
                        bitmap = imgBmp,
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Native pixel dimensions & lossless metadata badge
            Surface(
                shape = RoundedCornerShape(ScholarRadius.pill),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun TransparencyCheckerboardBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cell = 14.dp.toPx()
        val light = Color(0xFFF1F5F9)
        val dark = Color(0xFFE2E8F0)
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) light else dark,
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell)
                )
            }
        }
    }
}
