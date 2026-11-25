package com.example.domain.tutor

import com.example.data.ai.BoardElementType
import com.example.data.ai.ChalkColorRole
import com.example.data.ai.ClassroomBoard
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.ClassroomTimelineCue
import com.example.data.ai.IdeaCompletenessChecklist
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.PreparedIdeaNode
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.VisualCueAction

/**
 * Computed visual rendering state for a single SmartboardElement at a given
 * (activeSegmentIndex, segmentProgress) point on the Classroom Timeline.
 */
data class TimelineElementRenderState(
    val elementId: String,
    val isVisible: Boolean = true,
    val isHighlighted: Boolean = false,
    val isErased: Boolean = false,
    val elementRevealProgress: Float = 1f,
    val primitiveProgress: Map<Int, Float> = emptyMap(),
    val highlightedPrimitives: Set<Int> = emptySet(),
    val erasedPrimitives: Set<Int> = emptySet(),
    val primitiveOffsets: Map<Int, Pair<Float, Float>> = emptyMap(),
    val strokeProgress: Map<Int, Float> = emptyMap(),
    val highlightedStrokes: Set<Int> = emptySet(),
    val addedLabels: List<String> = emptyList(),
    val highlightColorRole: ChalkColorRole = ChalkColorRole.CHALK_YELLOW
)

/**
 * Snapshot of the entire classroom whiteboard synchronized to the professor's speech.
 */
data class ClassroomTimelineState(
    val activeSegmentIndex: Int = 0,
    val segmentProgress: Float = 0f,
    val elementStates: Map<String, TimelineElementRenderState> = emptyMap(),
    val activeElementId: String? = null,
    val activeAction: VisualCueAction? = null,
    val drawnPrimitiveCount: Int = 0,
    val totalPrimitiveCount: Int = 0
)

/**
 * Strict completeness audit for a single main idea, preventing premature advancement
 * before the professor finishes explaining, drawing, and summarizing the idea.
 */
data class IdeaCompletionAudit(
    val status: IdeaTeachingStatus,
    val requiredPoints: List<String>,
    val coveredPoints: List<String>,
    val missingPoints: List<String>,
    val spokenSegmentsCount: Int,
    val totalSegmentsCount: Int,
    val visualDrawn: Boolean,
    val checklist: IdeaCompletenessChecklist,
    val canAutoAdvance: Boolean,
    val completionPercent: Int
)

/**
 * Pure, deterministic, unit-testable engine governing:
 * 1. Speech <-> Progressive Whiteboard Drawing synchronization (`computeTimelineState`).
 * 2. Automatic cue synthesis when AI returns diagram elements without explicit `timelineCues`.
 * 3. Strict 5-state Idea Completion Guard (`evaluateIdeaCompleteness`, `applySegmentCompleted`).
 */
object ClassroomTimelineEngine {

    /**
     * Resolves explicit timeline cues if present; otherwise synthesizes progressive
     * segment-aligned cues so elements and vector primitives NEVER appear all at once
     * before the professor mentions them.
     */
    fun resolveEffectiveCues(board: ClassroomBoard): List<ClassroomTimelineCue> {
        val validElementIds = board.boardElements.map { it.id }.toSet()
        val explicit = board.timelineCues.filter { it.targetElementId in validElementIds }
        if (explicit.isNotEmpty()) return explicit

        val elements = board.boardElements
        if (elements.isEmpty()) return emptyList()
        val totalSegments = board.segments.size.coerceAtLeast(1)

        val cues = mutableListOf<ClassroomTimelineCue>()
        var cueCounter = 1

        // Map each element to the earliest segment referencing it, or distribute evenly across segments.
        val linkedSegByEl = mutableMapOf<String, Int>()
        board.segments.forEachIndexed { segIdx, seg ->
            seg.linkedElementIds.forEach { elId ->
                if (elId in validElementIds && elId !in linkedSegByEl) {
                    linkedSegByEl[elId] = segIdx
                }
            }
        }

        elements.forEachIndexed { elIdx, element ->
            val baseSeg = linkedSegByEl[element.id]
                ?: ((elIdx * totalSegments) / elements.size.coerceAtLeast(1)).coerceIn(0, totalSegments - 1)

            when {
                element.primitives.isNotEmpty() -> {
                    val primCount = element.primitives.size
                    val spanSegments = if (elements.count { it.primitives.isNotEmpty() } == 1 && totalSegments >= 2) {
                        // Single primary vector diagram: spread primitives across all segments cleanly!
                        totalSegments
                    } else {
                        minOf(2, totalSegments - baseSeg).coerceAtLeast(1)
                    }
                    val startSeg = if (spanSegments == totalSegments) 0 else baseSeg
                    val primsPerSeg = ((primCount + spanSegments - 1) / spanSegments).coerceAtLeast(1)
                    var cursor = 0
                    for (offset in 0 until spanSegments) {
                        if (cursor >= primCount) break
                        val end = minOf(cursor + primsPerSeg, primCount)
                        val indices = (cursor until end).toList()
                        cues.add(
                            ClassroomTimelineCue(
                                id = "auto_cue_${cueCounter++}",
                                segmentIndex = (startSeg + offset).coerceIn(0, totalSegments - 1),
                                startFraction = 0.04f,
                                endFraction = 0.92f,
                                targetElementId = element.id,
                                primitiveIndices = indices,
                                action = VisualCueAction.DRAW_STEP
                            )
                        )
                        cursor = end
                    }
                }
                element.svgStrokes.isNotEmpty() -> {
                    val strokeCount = element.svgStrokes.size
                    val spanSegments = minOf(totalSegments - baseSeg, 3).coerceAtLeast(1)
                    val perSeg = ((strokeCount + spanSegments - 1) / spanSegments).coerceAtLeast(1)
                    var cursor = 0
                    for (offset in 0 until spanSegments) {
                        if (cursor >= strokeCount) break
                        val end = minOf(cursor + perSeg, strokeCount)
                        cues.add(
                            ClassroomTimelineCue(
                                id = "auto_cue_${cueCounter++}",
                                segmentIndex = (baseSeg + offset).coerceIn(0, totalSegments - 1),
                                startFraction = 0.05f,
                                endFraction = 0.92f,
                                targetElementId = element.id,
                                strokeIndices = (cursor until end).toList(),
                                action = VisualCueAction.DRAW_STEP
                            )
                        )
                        cursor = end
                    }
                }
                else -> {
                    cues.add(
                        ClassroomTimelineCue(
                            id = "auto_cue_${cueCounter++}",
                            segmentIndex = baseSeg,
                            startFraction = 0.05f,
                            endFraction = 0.85f,
                            targetElementId = element.id,
                            action = VisualCueAction.DRAW_STEP
                        )
                    )
                }
            }
        }
        return cues
    }

    /**
     * Computes exact progressive draw/highlight/move/erase state for every element and primitive
     * on the board at the professor's current spoken segment & word progress.
     */
    fun computeTimelineState(
        board: ClassroomBoard,
        activeSegmentIndex: Int,
        segmentProgress: Float,
        revealAllCompleted: Boolean = false
    ): ClassroomTimelineState {
        val elements = board.boardElements
        if (elements.isEmpty()) {
            return ClassroomTimelineState(
                activeSegmentIndex = activeSegmentIndex,
                segmentProgress = segmentProgress.coerceIn(0f, 1f)
            )
        }

        val clampedProgress = segmentProgress.coerceIn(0f, 1f)
        val cues = resolveEffectiveCues(board)
        val cuesByElement = cues.groupBy { it.targetElementId }
        val activeSegment = board.segments.getOrNull(activeSegmentIndex)
        val linkedNow = activeSegment?.linkedElementIds?.toSet().orEmpty()

        var activeElId: String? = null
        var activeAction: VisualCueAction? = null
        var drawnPrimCount = 0
        var totalPrimCount = 0

        val stateMap = linkedMapOf<String, TimelineElementRenderState>()

        for (element in elements) {
            val elCues = cuesByElement[element.id].orEmpty()
            val primCount = element.primitives.size
            val strokeCount = element.svgStrokes.size
            totalPrimCount += primCount

            if (revealAllCompleted || elCues.isEmpty()) {
                val fullPrims = (0 until primCount).associateWith { 1f }
                val fullStrokes = (0 until strokeCount).associateWith { 1f }
                drawnPrimCount += primCount
                val isHl = element.highlighted || element.id in linkedNow
                if (isHl && activeElId == null) {
                    activeElId = element.id
                    activeAction = VisualCueAction.HIGHLIGHT
                }
                stateMap[element.id] = TimelineElementRenderState(
                    elementId = element.id,
                    isVisible = true,
                    isHighlighted = isHl,
                    isErased = false,
                    elementRevealProgress = 1f,
                    primitiveProgress = fullPrims,
                    strokeProgress = fullStrokes
                )
                continue
            }

            // Initialize primitives & strokes to hidden (0f) until their cue fires
            val primProgress = mutableMapOf<Int, Float>()
            val strokeProgress = mutableMapOf<Int, Float>()
            val hlPrims = mutableSetOf<Int>()
            val erasedPrims = mutableSetOf<Int>()
            val primOffsets = mutableMapOf<Int, Pair<Float, Float>>()
            val hlStrokes = mutableSetOf<Int>()
            val addedLabels = mutableListOf<String>()

            var elementVisible = false
            var elementErased = false
            var elementHighlighted = element.id in linkedNow
            var elementReveal = 0f
            var hlColor = ChalkColorRole.CHALK_YELLOW

            for (cue in elCues) {
                val cueEnded = cue.segmentIndex < activeSegmentIndex ||
                    (cue.segmentIndex == activeSegmentIndex && clampedProgress >= cue.endFraction)
                val cueActive = cue.segmentIndex == activeSegmentIndex &&
                    clampedProgress >= cue.startFraction &&
                    clampedProgress <= cue.endFraction
                val cueStarted = cue.segmentIndex < activeSegmentIndex ||
                    (cue.segmentIndex == activeSegmentIndex && clampedProgress >= cue.startFraction)

                if (!cueStarted) continue

                val localT = when {
                    cueEnded -> 1f
                    cueActive -> {
                        val span = (cue.endFraction - cue.startFraction).coerceAtLeast(0.05f)
                        ((clampedProgress - cue.startFraction) / span).coerceIn(0f, 1f)
                    }
                    else -> 0f
                }

                val targetPrims = if (cue.primitiveIndices.isNotEmpty()) {
                    cue.primitiveIndices.filter { it in 0 until primCount }
                } else {
                    (0 until primCount).toList()
                }
                val targetStrokes = if (cue.strokeIndices.isNotEmpty()) {
                    cue.strokeIndices.filter { it in 0 until strokeCount }
                } else {
                    (0 until strokeCount).toList()
                }

                when (cue.action) {
                    VisualCueAction.DRAW_STEP,
                    VisualCueAction.COLOR_REGION -> {
                        elementVisible = true
                        elementErased = false
                        elementReveal = maxOf(elementReveal, localT)
                        if (targetPrims.isNotEmpty()) {
                            // Sequential stroke-by-stroke reveal within the cue's primitive group
                            val groupSize = targetPrims.size.toFloat()
                            targetPrims.forEachIndexed { order, pIdx ->
                                val subStart = order / groupSize
                                val subEnd = (order + 1) / groupSize
                                val pT = ((localT - subStart) / (subEnd - subStart).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                                primProgress[pIdx] = maxOf(primProgress[pIdx] ?: 0f, pT)
                                if (cueActive && pT > 0f && pT < 1f) {
                                    hlPrims.add(pIdx)
                                }
                            }
                        }
                        if (targetStrokes.isNotEmpty()) {
                            val groupSize = targetStrokes.size.toFloat()
                            targetStrokes.forEachIndexed { order, sIdx ->
                                val subStart = order / groupSize
                                val subEnd = (order + 1) / groupSize
                                val sT = ((localT - subStart) / (subEnd - subStart).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                                strokeProgress[sIdx] = maxOf(strokeProgress[sIdx] ?: 0f, sT)
                                if (cueActive && sT > 0f && sT < 1f) {
                                    hlStrokes.add(sIdx)
                                }
                            }
                        }
                        if (cueActive) {
                            elementHighlighted = true
                            activeElId = element.id
                            activeAction = cue.action
                        }
                    }

                    VisualCueAction.HIGHLIGHT,
                    VisualCueAction.FOCUS -> {
                        elementVisible = true
                        if (cue.segmentIndex == activeSegmentIndex) {
                            elementHighlighted = true
                            hlColor = cue.highlightColorRole
                            hlPrims.addAll(targetPrims)
                            hlStrokes.addAll(targetStrokes)
                            activeElId = element.id
                            activeAction = cue.action
                        }
                        // Ensure referenced primitives are visible when highlighted
                        targetPrims.forEach { pIdx -> primProgress[pIdx] = maxOf(primProgress[pIdx] ?: 0f, 1f) }
                        targetStrokes.forEach { sIdx -> strokeProgress[sIdx] = maxOf(strokeProgress[sIdx] ?: 0f, 1f) }
                        elementReveal = maxOf(elementReveal, 1f)
                    }

                    VisualCueAction.ADD_LABEL -> {
                        elementVisible = true
                        elementReveal = maxOf(elementReveal, 1f)
                        if (cue.labelText.isNotBlank() && cue.labelText !in addedLabels) {
                            addedLabels.add(cue.labelText)
                        }
                        targetPrims.forEach { pIdx -> primProgress[pIdx] = maxOf(primProgress[pIdx] ?: 0f, localT) }
                        if (cueActive) {
                            elementHighlighted = true
                            activeElId = element.id
                            activeAction = cue.action
                        }
                    }

                    VisualCueAction.MOVE -> {
                        elementVisible = true
                        elementReveal = maxOf(elementReveal, 1f)
                        val dx = cue.moveDx * localT
                        val dy = cue.moveDy * localT
                        targetPrims.forEach { pIdx ->
                            primProgress[pIdx] = maxOf(primProgress[pIdx] ?: 0f, 1f)
                            val prev = primOffsets[pIdx] ?: (0f to 0f)
                            primOffsets[pIdx] = (prev.first + dx) to (prev.second + dy)
                        }
                        if (cueActive) {
                            activeElId = element.id
                            activeAction = cue.action
                        }
                    }

                    VisualCueAction.ERASE -> {
                        if (cue.primitiveIndices.isEmpty()) {
                            if (cueEnded || localT >= 0.85f) {
                                elementErased = true
                                elementVisible = false
                            }
                        } else {
                            if (cueEnded || localT >= 0.85f) {
                                erasedPrims.addAll(targetPrims)
                            }
                        }
                        if (cueActive) {
                            activeElId = element.id
                            activeAction = cue.action
                        }
                    }
                }
            }

            // Fill remaining non-cued primitives with 0f so future steps remain hidden
            for (i in 0 until primCount) {
                val pVal = primProgress[i] ?: 0f
                primProgress[i] = pVal
                if (pVal >= 0.1f && i !in erasedPrims) drawnPrimCount++
            }
            for (i in 0 until strokeCount) {
                strokeProgress[i] = strokeProgress[i] ?: 0f
            }

            stateMap[element.id] = TimelineElementRenderState(
                elementId = element.id,
                isVisible = elementVisible && !elementErased,
                isHighlighted = elementHighlighted,
                isErased = elementErased,
                elementRevealProgress = elementReveal.coerceIn(0f, 1f),
                primitiveProgress = primProgress,
                highlightedPrimitives = hlPrims,
                erasedPrimitives = erasedPrims,
                primitiveOffsets = primOffsets,
                strokeProgress = strokeProgress,
                highlightedStrokes = hlStrokes,
                addedLabels = addedLabels,
                highlightColorRole = hlColor
            )
        }

        return ClassroomTimelineState(
            activeSegmentIndex = activeSegmentIndex,
            segmentProgress = clampedProgress,
            elementStates = stateMap,
            activeElementId = activeElId,
            activeAction = activeAction,
            drawnPrimitiveCount = drawnPrimCount,
            totalPrimitiveCount = totalPrimCount
        )
    }

    /**
     * Audits whether a main idea has truly covered all required points, drawing, example, and summary.
     * Prevents premature transition to the next idea when content was cut short.
     */
    fun evaluateIdeaCompleteness(
        board: ClassroomBoard,
        ideaNode: PreparedIdeaNode? = null,
        activeSegmentIndex: Int = board.lastSpokenSegmentIndex
    ): IdeaCompletionAudit {
        val totalSegments = board.segments.size
        val spokenSet = board.spokenSegmentIndices
        val requiredPoints = (ideaNode?.subPoints?.takeIf { it.isNotEmpty() } ?: board.keyPoints)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        // Spoken segments that have genuinely completed
        val completedSegments = board.segments.filterIndexed { idx, _ -> idx in spokenSet }
        val spokenBlob = completedSegments.joinToString(" ") {
            "${it.spokenText} ${it.displayCaption}"
        }.lowercase()

        // Match required points by keyword overlap OR proportional segment completion
        val coveredPoints = requiredPoints.filterIndexed { pIdx, point ->
            val keywords = point.lowercase()
                .split(Regex("[\\s،,.:;()\\-/]+"))
                .filter { it.length >= 3 }
            val keywordHit = keywords.isNotEmpty() && keywords.count { spokenBlob.contains(it) } >= minOf(2, keywords.size)
            val proportionalHit = totalSegments > 0 && spokenSet.size >= totalSegments
            val ordinalHit = totalSegments > 0 &&
                requiredPoints.isNotEmpty() &&
                ((pIdx * totalSegments) / requiredPoints.size) in spokenSet
            keywordHit || proportionalHit || ordinalHit
        }
        val missingPoints = requiredPoints.filter { it !in coveredPoints }

        val hasVisualElement = board.boardElements.any {
            it.type == BoardElementType.VECTOR_PRIMITIVE ||
                it.type == BoardElementType.SVG_PATH ||
                it.type == BoardElementType.FLOWCHART ||
                it.type == BoardElementType.TABLE ||
                it.type == BoardElementType.EQUATION
        }
        val timelineAtLatest = if (totalSegments > 0 && spokenSet.isNotEmpty()) {
            computeTimelineState(board, spokenSet.max(), 1f)
        } else null
        val visualDrawn = when {
            !hasVisualElement -> spokenSet.isNotEmpty()
            totalSegments == 0 -> false
            spokenSet.isEmpty() -> false
            timelineAtLatest != null && timelineAtLatest.totalPrimitiveCount > 0 ->
                timelineAtLatest.drawnPrimitiveCount >= timelineAtLatest.totalPrimitiveCount
            else -> timelineAtLatest?.elementStates?.values?.any { it.isVisible } == true
        }

        val definitionCovered = spokenSet.contains(0) || board.definitions.isEmpty() && spokenSet.isNotEmpty()
        val exampleCovered = board.examples.isEmpty() ||
            spokenSet.size >= (totalSegments - 1).coerceAtLeast(1) ||
            spokenBlob.contains("مثال") || spokenBlob.contains("example")
        val summaryCovered = totalSegments > 0 && (totalSegments - 1) in spokenSet
        val checkCovered = board.questions.any { it.isSubmitted }

        val checklist = IdeaCompletenessChecklist(
            requiredPoints = requiredPoints,
            coveredPoints = coveredPoints,
            definitionCovered = definitionCovered,
            visualDrawn = visualDrawn,
            exampleCovered = exampleCovered,
            summaryCovered = summaryCovered,
            checkCovered = checkCovered
        )

        val allSegmentsSpoken = totalSegments > 0 && spokenSet.size >= totalSegments
        val status = when {
            !board.isPrepared && board.segments.isEmpty() -> IdeaTeachingStatus.NOT_STARTED
            allSegmentsSpoken && (checklist.isComplete || missingPoints.isEmpty()) -> IdeaTeachingStatus.COMPLETED
            spokenSet.isNotEmpty() || activeSegmentIndex > 0 || board.teachingStatus == IdeaTeachingStatus.TEACHING ->
                IdeaTeachingStatus.TEACHING
            board.isPrepared -> IdeaTeachingStatus.READY
            else -> IdeaTeachingStatus.NOT_STARTED
        }

        val segRatio = if (totalSegments == 0) 0f else (spokenSet.size.toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
        val combinedPercent = ((segRatio * 0.6f + checklist.completionRatio() * 0.4f) * 100f).toInt().coerceIn(0, 100)

        return IdeaCompletionAudit(
            status = status,
            requiredPoints = requiredPoints,
            coveredPoints = coveredPoints,
            missingPoints = missingPoints,
            spokenSegmentsCount = spokenSet.size,
            totalSegmentsCount = totalSegments,
            visualDrawn = visualDrawn,
            checklist = checklist,
            canAutoAdvance = status == IdeaTeachingStatus.COMPLETED,
            completionPercent = if (status == IdeaTeachingStatus.COMPLETED) 100 else combinedPercent.coerceAtMost(95)
        )
    }

    /**
     * Records genuine completion of a spoken segment, updating checklist & 5-state status.
     */
    fun applySegmentCompleted(
        board: ClassroomBoard,
        completedSegmentIndex: Int,
        ideaNode: PreparedIdeaNode? = null
    ): ClassroomBoard {
        if (board.segments.isEmpty()) return board
        val clamped = completedSegmentIndex.coerceIn(0, board.segments.lastIndex)
        val updatedSpoken = board.spokenSegmentIndices + clamped
        val nextIndex = (clamped + 1).coerceAtMost(board.segments.lastIndex)
        val tentative = board.copy(
            spokenSegmentIndices = updatedSpoken,
            lastSpokenSegmentIndex = nextIndex
        )
        val audit = evaluateIdeaCompleteness(tentative, ideaNode, nextIndex)
        return tentative.copy(
            teachingStatus = audit.status,
            isExplained = audit.status == IdeaTeachingStatus.COMPLETED,
            checklist = audit.checklist
        )
    }

    /**
     * Synthesizes a live interactive ClassroomBoard whenever the professor has already generated
     * single-turn explanation segments, smartboard diagrams/equations, or a checkpoint question
     * before multi-board lesson preparation was triggered — guaranteeing the full-screen chalkboard
     * is NEVER empty when live teaching content already exists.
     */
    fun synthesizeLiveBoardFromTurnState(
        headline: String,
        subConcept: String,
        topicTitle: String,
        boardElements: List<SmartboardElement>,
        segments: List<SpokenBoardSegment>,
        checkpointQuestion: String,
        isAr: Boolean
    ): ClassroomBoard? {
        if (boardElements.isEmpty() && segments.isEmpty() && headline.isBlank() && checkpointQuestion.isBlank()) {
            return null
        }
        val resolvedTitle = headline.trim().ifBlank {
            topicTitle.trim().ifBlank {
                if (isAr) "شرح الدرس المباشر على السبورة" else "Live Chalkboard Lesson"
            }
        }
        val effectiveSegments = if (segments.isNotEmpty()) {
            segments
        } else {
            val fallbackText = buildString {
                if (subConcept.isNotBlank()) append(subConcept.trim())
                if (checkpointQuestion.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(checkpointQuestion.trim())
                }
            }.ifBlank { resolvedTitle }
            listOf(
                SpokenBoardSegment(
                    segmentId = "live_turn_seg_0",
                    spokenText = fallbackText,
                    displayCaption = fallbackText,
                    linkedElementIds = boardElements.map { it.id }
                )
            )
        }
        return ClassroomBoard(
            id = "live_turn_board",
            kind = ClassroomBoardKind.CONCEPT,
            conceptIndex = 0,
            title = resolvedTitle,
            summary = subConcept.trim(),
            boardElements = boardElements,
            segments = effectiveSegments,
            isPrepared = true,
            teachingStatus = IdeaTeachingStatus.TEACHING
        )
    }
}
