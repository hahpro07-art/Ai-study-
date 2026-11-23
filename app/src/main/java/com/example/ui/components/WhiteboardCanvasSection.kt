package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.StudyStrings
import com.example.data.ai.BoardItemKind
import com.example.data.ai.ChalkColorRole
import com.example.data.ai.WhiteboardBoardItem
import com.example.data.ai.WhiteboardDiagramLink
import com.example.data.ai.WhiteboardDrawingPrimitive
import com.example.data.ai.WhiteboardSlide

private val BoardBgTop = Color(0xFF0D231F)
private val BoardBgBottom = Color(0xFF15342E)
private val WoodFrameOuter = Color(0xFF5D3F2E)
private val WoodFrameInner = Color(0xFF8C6239)
private val BrassTrim = Color(0xFFD4B270)

private val ChalkWhite = Color(0xFFF4F7F4)
private val ChalkYellow = Color(0xFFFFE082)
private val ChalkCyan = Color(0xFF80DEEA)
private val ChalkGreen = Color(0xFFA5D6A7)
private val ChalkCoral = Color(0xFFFFAB91)

fun chalkColorFor(role: ChalkColorRole): Color = when (role) {
    ChalkColorRole.CHALK_WHITE -> ChalkWhite
    ChalkColorRole.CHALK_YELLOW -> ChalkYellow
    ChalkColorRole.CHALK_CYAN -> ChalkCyan
    ChalkColorRole.CHALK_GREEN -> ChalkGreen
    ChalkColorRole.CHALK_CORAL -> ChalkCoral
}

@Composable
fun WhiteboardCanvasSection(
    slide: WhiteboardSlide,
    slideIndex: Int,
    totalSlides: Int,
    revealCharCount: Int,
    totalBoardChars: Int,
    isSpeaking: Boolean,
    isWriting: Boolean,
    liveAdditions: List<WhiteboardBoardItem>,
    liveDrawingAdditions: List<WhiteboardDrawingPrimitive> = emptyList(),
    strings: StudyStrings,
    onRevealAllClick: () -> Unit,
    onJumpToCitation: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "chalk_pulse")
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(480, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "chalk_cursor_alpha"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_wave"
    )

    val isFullyRevealed = revealCharCount >= totalBoardChars

    // Realistic wood-and-brass framed university chalkboard
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = WoodFrameOuter,
        shadowElevation = 6.dp,
        border = BorderStroke(2.dp, WoodFrameInner),
        modifier = modifier
            .fillMaxWidth()
            .testTag("professor_chalkboard_surface")
    ) {
        Column(modifier = Modifier.padding(7.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, BrassTrim.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .background(Brush.verticalGradient(listOf(BoardBgTop, BoardBgBottom)))
            ) {
                // Subtle chalkboard grid & soft chalk dust texture
                Canvas(modifier = Modifier.matchParentSize()) {
                    val gridStep = 28.dp.toPx()
                    val gridColor = Color.White.copy(alpha = 0.035f)
                    var x = gridStep
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += gridStep
                    }
                    var y = gridStep
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += gridStep
                    }
                    // Soft chalk dust glow spots
                    drawCircle(
                        color = Color.White.copy(alpha = 0.025f),
                        radius = size.minDimension * 0.42f,
                        center = Offset(size.width * 0.22f, size.height * 0.28f)
                    )
                    drawCircle(
                        color = ChalkCyan.copy(alpha = 0.02f),
                        radius = size.minDimension * 0.36f,
                        center = Offset(size.width * 0.80f, size.height * 0.72f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 290.dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Board Top HUD: Status + Voice Waveform + Slide Counter
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (isSpeaking || isWriting) ChalkGreen else ChalkYellow.copy(alpha = 0.8f))
                            )
                            if (isSpeaking) {
                                VoiceEqualizerBars(phase = wavePhase)
                            }
                            Text(
                                text = if (isSpeaking || isWriting) strings.whiteboardProfessorLecturing else strings.whiteboardProfessorWaiting,
                                style = MaterialTheme.typography.labelSmall,
                                color = ChalkWhite.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        Surface(
                            color = Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = strings.whiteboardBoardStep(slideIndex + 1, totalSlides),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = ChalkYellow,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Chalkboard Slide Title with hand-drawn chalk underline
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = ChalkYellow,
                            lineHeight = 28.sp
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(3.dp)
                        ) {
                            drawLine(
                                color = ChalkYellow.copy(alpha = 0.65f),
                                start = Offset(0f, size.height / 2f),
                                end = Offset(size.width, size.height / 2f),
                                strokeWidth = 3f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 6f), 0f)
                            )
                        }
                    }

                    // Live Professor Vector Drawing Canvas (curves, axes, vectors, shapes, diagrams)
                    val scene = slide.canvasScene
                    if ((scene != null && scene.primitives.isNotEmpty()) || liveDrawingAdditions.isNotEmpty()) {
                        val drawProgress = if (isFullyRevealed) 1f else {
                            (revealCharCount.toFloat() / totalBoardChars.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 1f)
                        }
                        WhiteboardVectorCanvas(
                            primitives = scene?.primitives.orEmpty(),
                            additionPrimitives = liveDrawingAdditions,
                            caption = scene?.caption.orEmpty(),
                            drawProgress = drawProgress,
                            isActivelyDrawing = (isSpeaking || isWriting) && !isFullyRevealed,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Progressive Chalk Board Items
                    var consumedChars = 0
                    slide.boardItems.forEachIndexed { idx, item ->
                        val itemFullLen = item.text.length + item.subtext.length + 1
                        val availableForItem = (revealCharCount - consumedChars).coerceAtLeast(0)
                        val isCurrentlyWritingThis = availableForItem in 1 until itemFullLen && !isFullyRevealed
                        consumedChars += itemFullLen

                        if (availableForItem > 0) {
                            val visibleText = item.text.take(availableForItem)
                            val subRemaining = (availableForItem - item.text.length).coerceAtLeast(0)
                            val visibleSubtext = if (item.subtext.isNotBlank() && subRemaining > 0) {
                                item.subtext.take(subRemaining)
                            } else ""

                            ChalkBoardLineItem(
                                index = idx,
                                item = item,
                                visibleText = visibleText,
                                visibleSubtext = visibleSubtext,
                                showChalkCursor = isCurrentlyWritingThis,
                                cursorAlpha = cursorAlpha
                            )
                        }
                    }

                    // Animated Chalkboard Flow Diagram when diagramLinks are provided
                    if (slide.diagramLinks.isNotEmpty() && (isFullyRevealed || revealCharCount >= (totalBoardChars * 0.72f).toInt())) {
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn(tween(350)) + expandVertically()
                        ) {
                            ChalkFlowDiagramBox(
                                title = strings.whiteboardDiagramTitle,
                                links = slide.diagramLinks
                            )
                        }
                    }

                    // Live Professor Chalk Additions (written dynamically after student answers/asks!)
                    if (liveAdditions.isNotEmpty()) {
                        HorizontalDivider(
                            color = ChalkGreen.copy(alpha = 0.35f),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = ChalkGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = strings.whiteboardLiveAdditionsTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = ChalkGreen
                            )
                        }
                        liveAdditions.forEachIndexed { idx, addition ->
                            ChalkBoardLineItem(
                                index = idx,
                                item = addition,
                                visibleText = addition.text,
                                visibleSubtext = addition.subtext,
                                showChalkCursor = false,
                                cursorAlpha = 1f
                            )
                        }
                    }

                    // Bottom board row: Citation pill + Show Full Board quick action
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (slide.fileName.isNotBlank()) {
                            Surface(
                                color = Color.White.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onJumpToCitation(slide.fileName, slide.pageNumber) }
                                    .testTag("whiteboard_citation_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = ChalkCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = strings.jumpToPage(slide.fileName.take(22), slide.pageNumber),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ChalkCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.width(4.dp))
                        }

                        if (!isFullyRevealed) {
                            Surface(
                                color = ChalkYellow.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onRevealAllClick)
                                    .testTag("whiteboard_reveal_all_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = ChalkYellow,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = strings.whiteboardShowAllText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ChalkYellow,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Wooden Chalk Tray with colorful chalk sticks
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp, start = 14.dp, end = 14.dp, bottom = 1.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChalkStickPill(ChalkWhite, 26.dp)
                Spacer(Modifier.width(6.dp))
                ChalkStickPill(ChalkYellow, 22.dp)
                Spacer(Modifier.width(6.dp))
                ChalkStickPill(ChalkCyan, 18.dp)
                Spacer(Modifier.width(6.dp))
                ChalkStickPill(ChalkGreen, 20.dp)
            }
        }
    }
}

@Composable
private fun ChalkStickPill(color: Color, widthDp: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .width(widthDp)
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.88f))
    )
}

@Composable
private fun VoiceEqualizerBars(phase: Float) {
    val heights = listOf(
        (5f + 9f * phase),
        (12f - 7f * phase),
        (6f + 10f * ((phase + 0.4f) % 1f)),
        (11f - 6f * phase)
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(15.dp)
    ) {
        heights.forEach { h ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ChalkGreen)
            )
        }
    }
}

@Composable
private fun ChalkBoardLineItem(
    index: Int,
    item: WhiteboardBoardItem,
    visibleText: String,
    visibleSubtext: String,
    showChalkCursor: Boolean,
    cursorAlpha: Float
) {
    val chalkColor = chalkColorFor(item.colorRole)
    val displayText = if (showChalkCursor) "$visibleText ▍" else visibleText

    when (item.kind) {
        BoardItemKind.HEADING -> {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.colorRole == ChalkColorRole.CHALK_WHITE) ChalkYellow else chalkColor
                )
                if (visibleSubtext.isNotBlank()) {
                    Text(
                        text = visibleSubtext,
                        style = MaterialTheme.typography.bodySmall,
                        color = ChalkWhite.copy(alpha = 0.72f)
                    )
                }
            }
        }

        BoardItemKind.FORMULA -> {
            Surface(
                color = ChalkCyan.copy(alpha = 0.10f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ChalkCyan.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Functions,
                        contentDescription = null,
                        tint = ChalkCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = displayText,
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = ChalkCyan
                        )
                        if (visibleSubtext.isNotBlank()) {
                            Text(
                                text = visibleSubtext,
                                style = MaterialTheme.typography.bodySmall,
                                color = ChalkWhite.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }

        BoardItemKind.CALLOUT, BoardItemKind.PROFESSOR_NOTE -> {
            val accent = if (item.kind == BoardItemKind.PROFESSOR_NOTE) ChalkGreen else ChalkCoral
            Surface(
                color = accent.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = displayText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                        if (visibleSubtext.isNotBlank()) {
                            Text(
                                text = visibleSubtext,
                                style = MaterialTheme.typography.bodySmall,
                                color = ChalkWhite.copy(alpha = 0.82f)
                            )
                        }
                    }
                }
            }
        }

        BoardItemKind.STEP -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = chalkColor.copy(alpha = 0.22f),
                    shape = CircleShape,
                    modifier = Modifier.size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = chalkColor
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = displayText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = chalkColor.copy(alpha = if (showChalkCursor) cursorAlpha.coerceAtLeast(0.85f) else 1f)
                    )
                    if (visibleSubtext.isNotBlank()) {
                        Text(
                            text = visibleSubtext,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChalkWhite.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }

        BoardItemKind.BULLET -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = chalkColor
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = displayText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = chalkColor
                    )
                    if (visibleSubtext.isNotBlank()) {
                        Text(
                            text = visibleSubtext,
                            style = MaterialTheme.typography.bodySmall,
                            color = ChalkWhite.copy(alpha = 0.72f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChalkFlowDiagramBox(
    title: String,
    links: List<WhiteboardDiagramLink>
) {
    Surface(
        color = Color.Black.copy(alpha = 0.22f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ChalkWhite.copy(alpha = 0.22f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = ChalkCyan
            )
            links.take(4).forEach { link ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = ChalkYellow.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ChalkYellow.copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = link.fromLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ChalkYellow,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(64.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = ChalkCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        if (link.relation.isNotBlank()) {
                            Text(
                                text = link.relation,
                                style = MaterialTheme.typography.labelSmall,
                                color = ChalkWhite.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        color = ChalkGreen.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ChalkGreen.copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = link.toLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ChalkGreen,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
