package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.domain.pdf.PdfFloatingCorner
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Pure, deterministic parser and validator for direct PDF page jump inputs.
 * Handles Arabic-Indic digits (`٠-٩`), ASCII digits (`0-9`), whitespace, negatives,
 * non-numeric garbage, and out-of-range numbers safely.
 */
object PdfPageJumpParser {

    sealed interface Result {
        data class Jump(val page: Int, val wasClamped: Boolean) : Result
        data object Invalid : Result
    }

    /**
     * Converts Arabic-Indic / Extended Arabic-Indic numerals to ASCII digits and strips non-digits.
     */
    fun filterDigits(raw: String, maxLength: Int = 5): String {
        val sb = StringBuilder(raw.length.coerceAtMost(maxLength))
        for (ch in raw) {
            val ascii = when (ch) {
                in '0'..'9' -> ch
                in '\u0660'..'\u0669' -> ('0'.code + (ch.code - '\u0660'.code)).toChar()
                in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - '\u06F0'.code)).toChar()
                else -> null
            }
            if (ascii != null) {
                sb.append(ascii)
                if (sb.length >= maxLength) break
            }
        }
        return sb.toString()
    }

    /**
     * Parses a raw page input against [totalPages].
     * - Blank, non-numeric, negative, or `<= 0` inputs return [Result.Invalid].
     * - Positive values above [totalPages] clamp cleanly to [totalPages] with `wasClamped = true`.
     */
    fun parse(raw: String, totalPages: Int): Result {
        val safeTotal = totalPages.coerceAtLeast(1)
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("-")) return Result.Invalid
        val normalized = buildString(trimmed.length) {
            for (ch in trimmed) {
                val mapped = when (ch) {
                    in '0'..'9' -> ch
                    in '\u0660'..'\u0669' -> ('0'.code + (ch.code - '\u0660'.code)).toChar()
                    in '\u06F0'..'\u06F9' -> ('0'.code + (ch.code - '\u06F0'.code)).toChar()
                    else -> return Result.Invalid
                }
                append(mapped)
            }
        }
        val parsed = normalized.toIntOrNull() ?: return Result.Invalid
        if (parsed < 1) return Result.Invalid
        return if (parsed > safeTotal) {
            Result.Jump(page = safeTotal, wasClamped = true)
        } else {
            Result.Jump(page = parsed, wasClamped = false)
        }
    }
}

/**
 * Compact inline Page Jump input widget placed inside the PDF header bar: `[ 25 ] / 120`.
 * Automatically syncs with manual scrolling when unfocused, accepts direct numeric entry,
 * validates & clamps range on Enter/Go/Confirm, and never blocks or shrinks the PDF viewport.
 */
@Composable
fun PdfHeaderPageJumpBox(
    currentPageNumber: Int,
    totalPages: Int,
    isAr: Boolean,
    onJumpToPage: (Int) -> Unit,
    onInvalidPageInput: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    val focusManager = LocalFocusManager.current
    var draftText by remember { mutableStateOf(currentPageNumber.toString()) }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(currentPageNumber, isFocused) {
        if (!isFocused) {
            draftText = currentPageNumber.toString()
        }
    }

    val submitJump: () -> Unit = {
        when (val result = PdfPageJumpParser.parse(draftText, safeTotal)) {
            is PdfPageJumpParser.Result.Jump -> {
                draftText = result.page.toString()
                focusManager.clearFocus()
                onJumpToPage(result.page)
                if (result.wasClamped) {
                    onInvalidPageInput(
                        if (isAr) "تم الانتقال إلى آخر صفحة ($safeTotal)"
                        else "${com.example.core.uiLabel("Clamped to last page")} ($safeTotal)"
                    )
                }
            }
            PdfPageJumpParser.Result.Invalid -> {
                draftText = currentPageNumber.toString()
                focusManager.clearFocus()
                onInvalidPageInput(
                    if (isAr) "أدخل رقم صفحة بين 1 و $safeTotal"
                    else "${com.example.core.uiLabel("Enter a page between 1 and")} $safeTotal"
                )
            }
        }
    }

    val isDirty = isFocused && draftText != currentPageNumber.toString()

    // Always render `[ 25 ] / 120` in LTR numeric order so `/` never flips awkwardly in Arabic RTL
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = modifier
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (isFocused) 1.4.dp else 0.9.dp,
                    color = if (isFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .height(24.dp)
                    .widthIn(min = 34.dp, max = 52.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    BasicTextField(
                        value = draftText,
                        onValueChange = { incoming ->
                            draftText = PdfPageJumpParser.filterDigits(incoming, maxLength = 5)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = { submitJump() },
                            onDone = { submitJump() }
                        ),
                        modifier = Modifier
                            .onFocusChanged { state ->
                                val wasFocused = isFocused
                                isFocused = state.isFocused
                                if (wasFocused && !state.isFocused) {
                                    // Restore valid number if focus leaves without submitting
                                    val parsed = PdfPageJumpParser.parse(draftText, safeTotal)
                                    if (parsed is PdfPageJumpParser.Result.Jump && parsed.page != currentPageNumber) {
                                        draftText = parsed.page.toString()
                                        onJumpToPage(parsed.page)
                                    } else {
                                        draftText = currentPageNumber.toString()
                                    }
                                }
                            }
                            .testTag("pdf_page_jump_input")
                    )
                }
            }

            Text(
                text = "/ $safeTotal",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            if (isDirty) {
                IconButton(
                    onClick = submitJump,
                    modifier = Modifier.testTag("pdf_page_jump_confirm_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(com.example.ui.theme.ScholarRadius.xs)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = if (isAr) "انتقل للصفحة" else com.example.core.uiLabel("Go to page"),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pure geometry helper computing clamped physical pixel position for a floating control
 * docked to one of the four corners of a PDF viewport.
 */
object FloatingCornerGeometry {
    fun computeCornerOffsetPx(
        corner: PdfFloatingCorner,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        itemWidthPx: Float,
        itemHeightPx: Float,
        edgeMarginPx: Float,
        extraVerticalStackOffsetPx: Float = 0f
    ): Pair<Float, Float> {
        val maxX = (viewportWidthPx - itemWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        val maxY = (viewportHeightPx - itemHeightPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)

        val targetX = if (corner.isLeft) edgeMarginPx else maxX
        val rawY = if (corner.isTop) {
            edgeMarginPx + extraVerticalStackOffsetPx
        } else {
            maxY - extraVerticalStackOffsetPx
        }
        val targetY = rawY.coerceIn(edgeMarginPx, maxY)
        return targetX.coerceIn(0f, (viewportWidthPx - itemWidthPx).coerceAtLeast(0f)) to
            targetY.coerceIn(0f, (viewportHeightPx - itemHeightPx).coerceAtLeast(0f))
    }
}

/**
 * Draggable, 4-corner snap-to-dock floating overlay container.
 * - Uses physical LTR screen coordinates so dragging and corner placement stay 1:1 in both Arabic RTL & English LTR.
 * - Rejects stylus/eraser pointers from initiating drags so Huawei M-Pencil never snags floating tools while writing.
 * - Smoothly springs to the nearest corner on release and clamps safely on orientation/split-screen resize.
 */
@Composable
fun FloatingCornerDockableOverlay(
    corner: PdfFloatingCorner,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    edgeMarginPx: Float,
    extraVerticalStackOffsetPx: Float = 0f,
    onCornerSnapped: (PdfFloatingCorner) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (dragModifier: Modifier) -> Unit
) {
    val parentDirection = LocalLayoutDirection.current
    var itemSize by remember { mutableStateOf(IntSize.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPosX by remember { mutableFloatStateOf(0f) }
    var dragPosY by remember { mutableFloatStateOf(0f) }

    val latestViewportW by rememberUpdatedState(viewportWidthPx)
    val latestViewportH by rememberUpdatedState(viewportHeightPx)
    val latestOnCornerSnapped by rememberUpdatedState(onCornerSnapped)

    val (targetX, targetY) = remember(
        corner,
        viewportWidthPx,
        viewportHeightPx,
        itemSize,
        edgeMarginPx,
        extraVerticalStackOffsetPx
    ) {
        FloatingCornerGeometry.computeCornerOffsetPx(
            corner = corner,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            itemWidthPx = itemSize.width.toFloat().coerceAtLeast(1f),
            itemHeightPx = itemSize.height.toFloat().coerceAtLeast(1f),
            edgeMarginPx = edgeMarginPx,
            extraVerticalStackOffsetPx = extraVerticalStackOffsetPx
        )
    }

    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "floating_corner_x"
    )
    val animatedY by animateFloatAsState(
        targetValue = targetY,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "floating_corner_y"
    )

    val displayX = if (isDragging) dragPosX else animatedX
    val displayY = if (isDragging) dragPosY else animatedY

    val latestTargetX by rememberUpdatedState(targetX)
    val latestTargetY by rememberUpdatedState(targetY)

    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // Physical LTR stationary container WITHOUT pointerInput so touches & stylus strokes outside
    // the floating pill pass straight through to the PDF viewport behind it.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { containerCoords = it }
        ) {
            Box(
                modifier = modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(displayX.roundToInt(), displayY.roundToInt()) }
                    .onGloballyPositioned { itemCoords = it }
                    .onSizeChanged { itemSize = it }
                    .pointerInput(Unit) {
                        val touchSlopPx = viewConfiguration.touchSlop.coerceAtLeast(10f)
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            if (down.type == PointerType.Stylus || down.type == PointerType.Eraser) {
                                return@awaitEachGesture
                            }
                            val cCoords = containerCoords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                            val iCoords = itemCoords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                            val startPos = cCoords.localPositionOf(iCoords, down.position)
                            val initialOrigin = cCoords.localPositionOf(iCoords, Offset.Zero)
                            val pointerId = down.id
                            var startedDrag = false

                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val tracked = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!tracked.pressed) {
                                        if (startedDrag) {
                                            tracked.consume()
                                        }
                                        break
                                    }
                                    val curContainer = containerCoords?.takeIf { it.isAttached } ?: break
                                    val curItem = itemCoords?.takeIf { it.isAttached } ?: break
                                    val currPos = curContainer.localPositionOf(curItem, tracked.position)
                                    val dx = currPos.x - startPos.x
                                    val dy = currPos.y - startPos.y

                                    if (!startedDrag && hypot(dx, dy) > touchSlopPx) {
                                        startedDrag = true
                                        isDragging = true
                                    }

                                    if (startedDrag) {
                                        tracked.consume()
                                        val maxW = (latestViewportW - itemSize.width.toFloat()).coerceAtLeast(0f)
                                        val maxH = (latestViewportH - itemSize.height.toFloat()).coerceAtLeast(0f)
                                        dragPosX = (initialOrigin.x + dx).coerceIn(0f, maxW)
                                        dragPosY = (initialOrigin.y + dy).coerceIn(0f, maxH)
                                    }
                                }
                            } finally {
                                if (startedDrag) {
                                    val centerX = dragPosX + itemSize.width * 0.5f
                                    val centerY = dragPosY + itemSize.height * 0.5f
                                    val snapped = PdfFloatingCorner.snapToNearest(
                                        centerX = centerX,
                                        centerY = centerY,
                                        containerWidth = latestViewportW,
                                        containerHeight = latestViewportH
                                    )
                                    isDragging = false
                                    latestOnCornerSnapped(snapped)
                                }
                            }
                        }
                    }
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides parentDirection) {
                    content(Modifier)
                }
            }
        }
    }
}
