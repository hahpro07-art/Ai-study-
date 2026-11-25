package com.example.domain.tutor

import com.example.core.AppLanguage
import com.example.data.ai.BoardElementType
import com.example.data.ai.BusyActivityItem
import com.example.data.ai.BusyActivityKind
import com.example.data.ai.ChalkColorRole
import com.example.data.ai.ClassroomBoard
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.IdeaCompletenessChecklist
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.InBoardQuestion
import com.example.data.ai.InBoardQuestionType
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment

/**
 * Pure, deterministic, unit-testable service for:
 *  1. Generating dynamic multi-board classroom structures from a LessonPreparationPlan
 *     (Intro + 1 Concept board per main idea + Example/Comparison boards + Practice Q&A + Full Quiz).
 *  2. Merging background-prepared concept details without losing solved questions or student progress.
 *  3. Generating grounded busy-time learning activities strictly from already-covered lesson content.
 *  4. Evaluating objective questions locally and calculating accurate lesson progress.
 */
object LessonPreparationEngine {

    const val BOARD_ID_INTRO = "board_intro"
    const val BOARD_ID_COMPARISON = "board_comparison"
    const val BOARD_ID_PRACTICE = "board_practice_qa"
    const val BOARD_ID_QUIZ = "board_full_quiz"

    fun conceptBoardId(ideaIndex: Int): String = "board_concept_$ideaIndex"

    fun buildInitialBoardsFromPlan(
        plan: LessonPreparationPlan,
        language: AppLanguage,
        starterQuestions: List<InBoardQuestion> = emptyList()
    ): List<ClassroomBoard> {
        val isAr = language == AppLanguage.AR
        val boards = mutableListOf<ClassroomBoard>()

        // 1. Intro / Overview Board
        val introKeyPoints = plan.mainIdeas.mapIndexed { idx, idea ->
            "${idx + 1}. ${idea.title}"
        }
        val introDefs = plan.mainIdeas.flatMap { it.definitions }.distinctBy { it.term.lowercase() }.take(6)
        val introSegments = buildList {
            val greeting = if (isAr) {
                "أهلاً بك في درس ${plan.lessonTitle}. لقد حلّلت محتوى المادة بالكامل وقسّمتها إلى ${plan.mainIdeas.size} أفكار رئيسية مترابطة لنفهمها معاً خطوة بخطوة."
            } else {
                "Welcome to ${plan.lessonTitle}. I have analyzed the full lesson and structured it into ${plan.mainIdeas.size} connected main ideas so we master them step by step."
            }
            add(
                SpokenBoardSegment(
                    segmentId = "intro_seg_0",
                    spokenText = greeting,
                    displayCaption = greeting,
                    isFromSource = true
                )
            )
            if (plan.analysisSummary.isNotBlank()) {
                add(
                    SpokenBoardSegment(
                        segmentId = "intro_seg_1",
                        spokenText = plan.analysisSummary,
                        displayCaption = plan.analysisSummary,
                        isFromSource = true
                    )
                )
            }
        }
        val introElements = buildList {
            if (introKeyPoints.isNotEmpty()) {
                add(
                    SmartboardElement(
                        id = "intro_roadmap",
                        type = BoardElementType.FLOWCHART,
                        title = if (isAr) "خريطة أفكار الدرس" else "Lesson Roadmap",
                        flowSteps = introKeyPoints,
                        colorRole = ChalkColorRole.CHALK_CYAN
                    )
                )
            }
            introDefs.take(3).forEachIndexed { idx, def ->
                add(
                    SmartboardElement(
                        id = "intro_def_$idx",
                        type = BoardElementType.DEFINITION,
                        title = def.term,
                        content = def.definition,
                        colorRole = ChalkColorRole.CHALK_YELLOW
                    )
                )
            }
        }
        boards.add(
            ClassroomBoard(
                id = BOARD_ID_INTRO,
                kind = ClassroomBoardKind.INTRO,
                title = if (isAr) "لوحة المقدمة" else "Intro Board",
                conceptIndex = -1,
                summary = plan.analysisSummary,
                keyPoints = introKeyPoints,
                definitions = introDefs,
                boardElements = introElements,
                segments = introSegments,
                isExplained = false,
                isPrepared = true
            )
        )

        // 2. Dynamic Concept Boards (1 per main idea — Idea 1, Idea 2, Idea 3, ... N)
        plan.mainIdeas.forEachIndexed { idx, idea ->
            val ideaQuestions = starterQuestions.filter { it.conceptIndex == idx }
            val starterElements = buildList {
                if (idea.subPoints.isNotEmpty()) {
                    add(
                        SmartboardElement(
                            id = "idea_${idx}_flow",
                            type = BoardElementType.FLOWCHART,
                            title = idea.title,
                            flowSteps = idea.subPoints,
                            colorRole = ChalkColorRole.CHALK_CYAN
                        )
                    )
                }
                idea.definitions.forEachIndexed { dIdx, def ->
                    add(
                        SmartboardElement(
                            id = "idea_${idx}_def_$dIdx",
                            type = BoardElementType.DEFINITION,
                            title = def.term,
                            content = def.definition,
                            colorRole = ChalkColorRole.CHALK_YELLOW
                        )
                    )
                }
            }
            boards.add(
                ClassroomBoard(
                    id = conceptBoardId(idx),
                    kind = ClassroomBoardKind.CONCEPT,
                    title = if (isAr) "الفكرة ${idx + 1}: ${idea.title}" else "Idea ${idx + 1}: ${idea.title}",
                    conceptIndex = idx,
                    summary = idea.subPoints.joinToString(" • "),
                    keyPoints = idea.subPoints,
                    examples = listOfNotNull(idea.starterExample.takeIf { it.isNotBlank() }),
                    relationToPrevious = idea.relationsNote,
                    difficultConcepts = idea.difficultTerms,
                    definitions = idea.definitions,
                    boardElements = starterElements,
                    segments = emptyList(),
                    questions = ideaQuestions,
                    isExplained = idea.status == IdeaTeachingStatus.COMPLETED || idea.isExplained,
                    isPrepared = idea.isPrepared,
                    sourceCitation = idea.sourceRef,
                    teachingStatus = idea.status,
                    checklist = IdeaCompletenessChecklist(requiredPoints = idea.subPoints)
                )
            )
        }

        // 3. Dynamic Comparison & Relations Board (when >= 2 ideas have relationships)
        val relationRows = plan.mainIdeas.mapIndexedNotNull { idx, idea ->
            if (idea.relationsNote.isBlank() && idea.difficultTerms.isEmpty()) null
            else listOf(
                idea.title,
                idea.subPoints.firstOrNull().orEmpty(),
                idea.relationsNote.ifBlank { idea.difficultTerms.joinToString("، ") }
            )
        }
        if (plan.mainIdeas.size >= 2 && relationRows.isNotEmpty()) {
            val compElem = SmartboardElement(
                id = "board_comparison_table",
                type = BoardElementType.TABLE,
                title = if (isAr) "مقارنة وربط أفكار الدرس" else "Lesson Concepts Comparison",
                tableHeaders = if (isAr) listOf("الفكرة", "الجوهر الأساسي", "العلاقة والنقاط الدقيقة")
                else listOf("Concept", "Core Focus", "Relationship & Key Nuance"),
                tableRows = relationRows,
                colorRole = ChalkColorRole.CHALK_GREEN
            )
            val compSummary = if (isAr) {
                "مقارنة سريعة توضح كيف ترتبط أفكار الدرس ببعضها والفروق الجوهرية بينها."
            } else {
                "Side-by-side comparison linking the lesson's ideas and highlighting key distinctions."
            }
            boards.add(
                ClassroomBoard(
                    id = BOARD_ID_COMPARISON,
                    kind = ClassroomBoardKind.COMPARISON,
                    title = if (isAr) "لوحة المقارنة والربط" else "Comparison Board",
                    conceptIndex = -1,
                    summary = compSummary,
                    keyPoints = plan.mainIdeas.mapNotNull { it.relationsNote.takeIf { r -> r.isNotBlank() } },
                    boardElements = listOf(compElem),
                    segments = listOf(
                        SpokenBoardSegment(
                            segmentId = "comp_seg_0",
                            spokenText = compSummary + " " + plan.mainIdeas.mapNotNull {
                                it.relationsNote.takeIf { r -> r.isNotBlank() }?.let { rel -> "${it.title}: $rel" }
                            }.joinToString(". "),
                            displayCaption = compSummary,
                            isFromSource = true
                        )
                    ),
                    isPrepared = true
                )
            )
        }

        // 4. Dedicated Questions & Practice Board (Board 3+)
        boards.add(
            ClassroomBoard(
                id = BOARD_ID_PRACTICE,
                kind = ClassroomBoardKind.PRACTICE_QA,
                title = if (isAr) "لوحة الأسئلة والتطبيق" else "Questions & Practice",
                conceptIndex = -1,
                summary = if (isAr) "أسئلة متنوعة مرتبطة بكل فكرة من الدرس مع التلميحات والتصحيح التفاعلي."
                else "Interactive questions linked to each concept with hints and professor feedback.",
                questions = starterQuestions,
                isPrepared = true
            )
        )

        // 5. Full Multi-Question Assessment Board
        boards.add(
            ClassroomBoard(
                id = BOARD_ID_QUIZ,
                kind = ClassroomBoardKind.QUIZ,
                title = if (isAr) "لوحة الاختبار" else "Full Quiz",
                conceptIndex = -1,
                summary = if (isAr) "أنشئ اختباراً مخصصاً متعدد الأسئلة على أفكار الدرس مع التصحيح وخطة المراجعة."
                else "Build a custom multi-question exam covering selected ideas with grading and review plan.",
                isPrepared = true
            )
        )

        return boards
    }

    /**
     * Merges a newly prepared Concept Board into the existing board list and syncs its questions
     * into the Practice Q&A board without overwriting any questions the student already solved.
     */
    fun mergePreparedIdeaBoard(
        existingBoards: List<ClassroomBoard>,
        preparedBoard: ClassroomBoard
    ): List<ClassroomBoard> {
        val targetId = preparedBoard.id
        var replaced = false
        val updated = existingBoards.map { board ->
            if (board.id == targetId) {
                replaced = true
                // Preserve already-submitted answers on existing questions with matching IDs
                val existingById = board.questions.associateBy { it.id }
                val mergedQuestions = preparedBoard.questions.map { q ->
                    existingById[q.id]?.takeIf { it.isSubmitted } ?: q
                }
                val mergedStatus = when {
                    board.teachingStatus == IdeaTeachingStatus.COMPLETED -> IdeaTeachingStatus.COMPLETED
                    board.teachingStatus == IdeaTeachingStatus.TEACHING -> IdeaTeachingStatus.TEACHING
                    else -> IdeaTeachingStatus.READY
                }
                preparedBoard.copy(
                    questions = mergedQuestions,
                    isExplained = board.isExplained && board.teachingStatus == IdeaTeachingStatus.COMPLETED,
                    isPrepared = true,
                    teachingStatus = mergedStatus,
                    spokenSegmentIndices = board.spokenSegmentIndices,
                    lastSpokenSegmentIndex = board.lastSpokenSegmentIndex.coerceIn(0, (preparedBoard.segments.lastIndex).coerceAtLeast(0)),
                    checklist = if (board.spokenSegmentIndices.isNotEmpty()) board.checklist else preparedBoard.checklist
                )
            } else {
                board
            }
        }.toMutableList()

        if (!replaced) {
            val practiceIdx = updated.indexOfFirst { it.kind == ClassroomBoardKind.PRACTICE_QA }
            if (practiceIdx >= 0) updated.add(practiceIdx, preparedBoard) else updated.add(preparedBoard)
        }

        // Sync new questions into the unified Practice Q&A board while preserving solved state
        val practiceIndex = updated.indexOfFirst { it.id == BOARD_ID_PRACTICE }
        if (practiceIndex >= 0 && preparedBoard.questions.isNotEmpty()) {
            val practiceBoard = updated[practiceIndex]
            val existingById = practiceBoard.questions.associateBy { it.id }
            val existingPrompts = practiceBoard.questions.map { it.prompt.lowercase() }.toSet()
            val additions = preparedBoard.questions.filter { q ->
                q.id !in existingById && q.prompt.lowercase() !in existingPrompts
            }
            if (additions.isNotEmpty()) {
                updated[practiceIndex] = practiceBoard.copy(
                    questions = practiceBoard.questions + additions
                )
            }
        }
        return updated
    }

    /**
     * Generates grounded educational activities from already-explained or prepared boards so the
     * student is actively engaged whenever the professor is preparing the next idea in the background.
     * NEVER fabricates random off-topic questions.
     */
    fun buildGroundedBusyActivities(
        boards: List<ClassroomBoard>,
        plan: LessonPreparationPlan,
        language: AppLanguage
    ): List<BusyActivityItem> {
        val isAr = language == AppLanguage.AR
        val eligibleBoards = boards
            .filter { it.kind == ClassroomBoardKind.CONCEPT || it.kind == ClassroomBoardKind.INTRO }
            .filter { it.isExplained || it.isPrepared }

        val activities = mutableListOf<BusyActivityItem>()

        // 1. Key Definitions & Terminology Flashcards
        val seenTerms = mutableSetOf<String>()
        eligibleBoards.forEach { board ->
            board.definitions.forEachIndexed { idx, def ->
                if (seenTerms.add(def.term.lowercase())) {
                    activities.add(
                        BusyActivityItem(
                            id = "busy_def_${board.id}_$idx",
                            kind = BusyActivityKind.KEY_DEFINITION,
                            title = if (isAr) "مصطلح مهم: ${def.term}" else "Key Term: ${def.term}",
                            frontPrompt = if (isAr) "ما المقصود بمصطلح «${def.term}»؟" else "What does \"${def.term}\" mean?",
                            backAnswer = def.definition,
                            conceptIndex = board.conceptIndex
                        )
                    )
                }
            }
        }

        // 2. Quick MCQ Warmups from prepared concept questions
        boards.flatMap { it.questions }
            .filter { !it.isSubmitted && (it.type == InBoardQuestionType.MCQ || it.type == InBoardQuestionType.TRUE_FALSE) && it.options.size >= 2 }
            .take(4)
            .forEach { q ->
                activities.add(
                    BusyActivityItem(
                        id = "busy_mcq_${q.id}",
                        kind = BusyActivityKind.MCQ_WARMUP,
                        title = q.conceptTitle.ifBlank { if (isAr) "اختبار سريع" else "Quick Check" },
                        frontPrompt = q.prompt,
                        backAnswer = q.explanation.ifBlank { q.correctAnswer },
                        options = q.options,
                        correctOption = q.correctAnswer,
                        conceptIndex = q.conceptIndex
                    )
                )
            }

        // 3. Step Ordering Activity from multi-step concepts
        eligibleBoards.filter { it.keyPoints.size >= 3 }.take(2).forEach { board ->
            activities.add(
                BusyActivityItem(
                    id = "busy_steps_${board.id}",
                    kind = BusyActivityKind.STEP_ORDERING,
                    title = if (isAr) "رتّب خطوات: ${board.title}" else "Review Steps: ${board.title}",
                    frontPrompt = if (isAr) "راجع الترتيب المنطقي للنقاط الأساسية في ${board.title}" else "Review the logical sequence of ${board.title}",
                    backAnswer = board.keyPoints.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n"),
                    orderedSteps = board.keyPoints.take(5),
                    conceptIndex = board.conceptIndex
                )
            )
        }

        // 4. Quick Concept Recap Cards from explained ideas
        eligibleBoards.filter { it.kind == ClassroomBoardKind.CONCEPT && it.summary.isNotBlank() }.take(3).forEach { board ->
            activities.add(
                BusyActivityItem(
                    id = "busy_recap_${board.id}",
                    kind = BusyActivityKind.QUICK_REVIEW,
                    title = board.title,
                    frontPrompt = if (isAr) "استرجع الفكرة الأساسية لـ ${board.title} قبل الانتقال للفكرة التالية" else "Recall the core takeaway of ${board.title}",
                    backAnswer = buildString {
                        append(board.summary)
                        if (board.examples.isNotEmpty()) {
                            append("\n\n")
                            append(if (isAr) "مثال: " else "Example: ")
                            append(board.examples.first())
                        }
                    },
                    conceptIndex = board.conceptIndex
                )
            )
        }

        // Fallback to plan-level starter definitions if boards haven't completed yet
        if (activities.isEmpty()) {
            plan.mainIdeas.forEachIndexed { idx, idea ->
                idea.definitions.forEachIndexed { dIdx, def ->
                    activities.add(
                        BusyActivityItem(
                            id = "busy_plan_def_${idx}_$dIdx",
                            kind = BusyActivityKind.FLASHCARD,
                            title = def.term,
                            frontPrompt = if (isAr) "عرّف المصطلح: ${def.term}" else "Define: ${def.term}",
                            backAnswer = def.definition,
                            conceptIndex = idx
                        )
                    )
                }
            }
        }

        return activities.distinctBy { it.id }.take(10)
    }

    /**
     * Fast local grading for objective questions (MCQ, True/False, Fill-in-Blank).
     * Returns null when the question is open-ended and requires Gemini semantic evaluation.
     */
    fun evaluateObjectiveAnswerLocally(
        question: InBoardQuestion,
        studentAnswer: String
    ): Boolean? {
        val cleanStudent = normalizeAnswer(studentAnswer)
        val cleanCorrect = normalizeAnswer(question.correctAnswer)
        if (cleanStudent.isEmpty() || cleanCorrect.isEmpty()) return null

        return when (question.type) {
            InBoardQuestionType.MCQ,
            InBoardQuestionType.TRUE_FALSE -> {
                if (cleanStudent == cleanCorrect) return true
                // Handle Arabic/English True/False equivalence
                val truthy = setOf("true", "صح", "صحيح", "نعم", "صواب")
                val falsy = setOf("false", "خطا", "خطأ", "لا", "غير صحيح")
                if (cleanStudent in truthy && cleanCorrect in truthy) return true
                if (cleanStudent in falsy && cleanCorrect in falsy) return true
                // Handle option letter prefix like "أ)" or "A." matching full option text
                cleanStudent.contains(cleanCorrect) || cleanCorrect.contains(cleanStudent)
            }
            InBoardQuestionType.FILL_BLANK -> {
                cleanStudent == cleanCorrect ||
                    (cleanCorrect.length >= 3 && cleanStudent.contains(cleanCorrect))
            }
            else -> null
        }
    }

    fun computeLessonProgressPercent(
        boards: List<ClassroomBoard>,
        plan: LessonPreparationPlan
    ): Int {
        val conceptBoards = boards.filter { it.kind == ClassroomBoardKind.CONCEPT }
        if (conceptBoards.isEmpty() && plan.mainIdeas.isEmpty()) return 0
        val totalConcepts = maxOf(conceptBoards.size, plan.mainIdeas.size).coerceAtLeast(1)
        val conceptCredit = conceptBoards.sumOf { board ->
            when (board.teachingStatus) {
                IdeaTeachingStatus.COMPLETED -> 1.0
                IdeaTeachingStatus.TEACHING -> {
                    val segTotal = board.segments.size.coerceAtLeast(1)
                    (board.spokenSegmentIndices.size.toDouble() / segTotal.toDouble()).coerceIn(0.1, 0.85)
                }
                else -> if (board.isExplained) 1.0 else 0.0
            }
        }
        val allQuestions = boards.flatMap { it.questions }.distinctBy { it.id }
        val solvedQuestions = allQuestions.count { it.isSubmitted }
        val conceptShare = (conceptCredit / totalConcepts.toDouble()) * 80.0
        val questionShare = if (allQuestions.isEmpty()) {
            if (conceptCredit >= totalConcepts.toDouble() - 0.01) 20.0 else 0.0
        } else {
            (solvedQuestions.toDouble() / allQuestions.size.toDouble()) * 20.0
        }
        return (conceptShare + questionShare).toInt().coerceIn(0, 100)
    }

    private fun normalizeAnswer(raw: String): String = raw
        .trim()
        .lowercase()
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ة', 'ه')
        .replace('ى', 'ي')
        .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        .replace(Regex("\\s+"), " ")
}
