package com.example.ui.viewmodel

import android.graphics.Bitmap
import com.example.core.AppLanguage
import com.example.core.AppLogger
import com.example.data.ai.AutonomousTeachingSessionEnvelope
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.AutonomousTeachingStyle
import com.example.data.ai.AutonomousTurnContext
import com.example.data.ai.BoardElementType
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.InterruptAnchor
import com.example.data.ai.PreparationStage
import com.example.data.ai.SmartboardElement
import com.example.data.ai.SpokenBoardSegment
import com.example.data.ai.TopicCoverageStatus
import com.example.data.ai.TutorExpression
import com.example.data.local.AutonomousTutorSessionEntity
import com.example.data.local.CourseTopicEntity
import com.example.data.remote.StudySubject
import com.example.domain.pdf.DocumentFormat
import com.example.domain.pdf.MaterialPipelineStage
import com.example.domain.pdf.MaterialPipelineState
import com.example.domain.pdf.MultiFormatDocumentExtractor
import com.example.domain.tutor.AutonomousTeachingStateMachine
import com.example.domain.tutor.LessonPreparationEngine
import com.example.domain.tutor.PostPresentationDecision
import com.example.domain.tutor.SmartboardValidator
import com.example.domain.voice.CloudTtsResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun StudySession.selectAutonomousTopic(topicId: String, autoStartLesson: Boolean = true) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    tutorTurnJob?.cancel()
    autopilotAdvanceJob?.cancel()
    val chosenTopic = _autonomousTutorState.value.syllabusTopics.firstOrNull { it.id == topicId }
    val topicObjectives = chosenTopic?.let { parseJsonStringList(it.objectivesJson) }.orEmpty()
    _autonomousTutorState.update {
        it.copy(
            activeTopicId = topicId,
            teachingState = AutonomousTeachingState.PLANNING,
            isLessonPaused = false,
            boardElements = emptyList(),
            segments = emptyList(),
            checkpointQuestion = "",
            checkpointHint = "",
            latestAnswerEvaluation = null,
            completedObjectivesList = emptyList(),
            remainingObjectivesList = topicObjectives,
            currentSubConcept = "",
            rollingContextSummary = "",
            askedQuestionsHistory = emptyList(),
            reteachAttemptsByConcept = emptyMap(),
            suggestNextTopic = false,
            autoListenTriggerId = null,
            errorMessage = null
        )
    }
    viewModelScope.launch {
        persistAutonomousSession(subjectId)
        if (autoStartLesson) {
            requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
        }
    }
}

internal fun StudySession.toggleAutonomousAutopilot() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    autopilotAdvanceJob?.cancel()
    _autonomousTutorState.update { st ->
        st.copy(isAutopilotEnabled = !st.isAutopilotEnabled)
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.toggleAutonomousVoiceAutoListen() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        st.copy(isVoiceAutoListenEnabled = !st.isVoiceAutoListenEnabled)
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.toggleAutonomousLessonPause() {
    autopilotAdvanceJob?.cancel()
    _autonomousTutorState.update { st ->
        val nextPaused = !st.isLessonPaused
        st.copy(
            isLessonPaused = nextPaused,
            teachingState = if (nextPaused) AutonomousTeachingState.IDLE else AutonomousTeachingState.RESUMING
        )
    }
    val st = _autonomousTutorState.value
    if (!st.isLessonPaused && st.isAutopilotEnabled && !st.isGeneratingTurn &&
        st.checkpointQuestion.isBlank() && !st.suggestNextTopic && st.syllabusTopics.isNotEmpty()
    ) {
        requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
    }
}

internal fun StudySession.consumeAutoListenTrigger() {
    _autonomousTutorState.update { it.copy(autoListenTriggerId = null) }
}

internal fun StudySession.setAutonomousListeningState(listening: Boolean) {
    _autonomousTutorState.update { st ->
        val nextState = when {
            listening -> AutonomousTeachingState.LISTENING
            st.isGeneratingTurn -> st.teachingState
            st.checkpointQuestion.isNotBlank() -> AutonomousTeachingState.LISTENING
            st.suggestNextTopic -> AutonomousTeachingState.COMPLETED
            else -> AutonomousTeachingState.IDLE
        }
        st.copy(teachingState = nextState)
    }
}

/**
 * Called when the professor finishes speaking all segments of the current turn.
 * Drives the Autonomous Teaching Engine loop:
 * - If the turn ends with a checkpointQuestion -> enters LISTENING & emits autoListenTriggerId
 *   so the microphone opens automatically AFTER the professor stops speaking.
 * - If no checkpointQuestion and objectives remain & Autopilot is ON -> automatically generates
 *   the next sub-concept turn after a brief natural pacing pause without manual button taps!
 * - If topic objectives are complete -> transitions to COMPLETED.
 */
internal fun StudySession.onAutonomousTurnPresentationFinished(turnEventId: String) {
    if (turnEventId.isNotBlank() && turnEventId == lastCompletedPresentationEventId) return
    lastCompletedPresentationEventId = turnEventId
    val st = _autonomousTutorState.value
    val decision = AutonomousTeachingStateMachine.decideAfterPresentation(
        isLessonPaused = st.isLessonPaused,
        isGeneratingTurn = st.isGeneratingTurn,
        isAutopilotEnabled = st.isAutopilotEnabled,
        checkpointQuestion = st.checkpointQuestion,
        isTopicCompleted = st.suggestNextTopic,
        hasActiveInterrupt = st.interruptStack.isNotEmpty()
    )

    when (decision) {
        PostPresentationDecision.START_LISTENING_FOR_ANSWER -> {
            _autonomousTutorState.update {
                it.copy(
                    teachingState = AutonomousTeachingState.LISTENING,
                    tutorExpression = TutorExpression.LISTENING,
                    autoListenTriggerId = if (it.isVoiceAutoListenEnabled) "listen_${System.currentTimeMillis()}" else null
                )
            }
        }
        PostPresentationDecision.COMPLETE_TOPIC -> {
            _autonomousTutorState.update {
                it.copy(
                    teachingState = AutonomousTeachingState.COMPLETED,
                    tutorExpression = TutorExpression.ENCOURAGING
                )
            }
        }
        PostPresentationDecision.AUTO_ADVANCE_NEXT_STEP -> {
            autopilotAdvanceJob?.cancel()
            _autonomousTutorState.update {
                it.copy(teachingState = AutonomousTeachingState.RESUMING)
            }
            autopilotAdvanceJob = viewModelScope.launch {
                delay(950L)
                val fresh = _autonomousTutorState.value
                if (!fresh.isLessonPaused && fresh.isAutopilotEnabled &&
                    !fresh.isGeneratingTurn && !fresh.isBuildingSyllabus &&
                    fresh.checkpointQuestion.isBlank() && !fresh.suggestNextTopic
                ) {
                    requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
                }
            }
        }
        PostPresentationDecision.PAUSE_OR_IDLE -> {
            _autonomousTutorState.update {
                if (!it.isGeneratingTurn && it.teachingState == AutonomousTeachingState.PRESENTING) {
                    it.copy(teachingState = AutonomousTeachingState.IDLE)
                } else it
            }
        }
    }
}

internal fun StudySession.updateAutonomousTopicStatus(topicId: String, status: TopicCoverageStatus) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val topic = _autonomousTutorState.value.syllabusTopics.firstOrNull { it.id == topicId } ?: return
    viewModelScope.launch {
        val updated = topic.copy(
            coverageStatus = status.key,
            objectivesCoveredCount = if (status == TopicCoverageStatus.MASTERED) topic.objectivesTotalCount else topic.objectivesCoveredCount,
            understandingScore = if (status == TopicCoverageStatus.MASTERED) 100 else topic.understandingScore,
            updatedAtMillis = System.currentTimeMillis()
        )
        cloudRepo.upsertCourseTopic(updated)
        if (!isUnfiledSubject(subjectId)) {
            val updatedTopics = _autonomousTutorState.value.syllabusTopics.map { if (it.id == topicId) updated else it }
            val newPct = computeAutonomousCoveragePercent(updatedTopics)
            cloudRepo.updateSubjectProgress(subjectId = subjectId, progressPercent = newPct)
        }
    }
}

internal fun StudySession.setAutonomousTeachingStyle(style: AutonomousTeachingStyle) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { it.copy(preferredStyle = style) }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.consumeAutonomousTurnEvent() {
    _autonomousTutorState.update { it.copy(latestTurnEventId = null) }
}

internal fun StudySession.clearAutonomousSmartboard() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { it.copy(boardElements = emptyList()) }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.requestNextAutonomousTurn(
    studentInput: String? = null,
    isInterrupt: Boolean = false
) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val st = _autonomousTutorState.value
    if (st.isGeneratingTurn || st.isBuildingSyllabus || tutorTurnJob?.isActive == true) {
        return
    }
    val activeTopic = st.activeTopic ?: return
    val lang = preferences.value.language
    val isAr = lang == AppLanguage.AR
    if (!networkMonitor.isCurrentlyOnline()) {
        _autonomousTutorState.update {
            it.copy(
                isGeneratingTurn = false,
                teachingState = AutonomousTeachingState.ERROR,
                errorMessage = if (isAr) "لا يوجد اتصال بالإنترنت لتشغيل الدرس التفاعلي."
                else "${com.example.core.uiLabel("No internet connection for interactive lesson generation")}."
            )
        }
        return
    }
    val reqKey = "tutor_turn:$subjectId"
    if (!requestCoordinator.tryAcquire(reqKey)) return
    autopilotAdvanceJob?.cancel()

    val hasAnswer = !studentInput.isNullOrBlank() && !isInterrupt
    val initialTeachingState = when {
        hasAnswer -> AutonomousTeachingState.EVALUATING
        isInterrupt -> AutonomousTeachingState.GENERATING
        else -> AutonomousTeachingState.GENERATING
    }

    tutorTurnJob = viewModelScope.launch {
        _autonomousTutorState.update {
            it.copy(
                isGeneratingTurn = true,
                isLessonPaused = false,
                teachingState = initialTeachingState,
                autoListenTriggerId = null,
                errorMessage = null,
                tutorExpression = TutorExpression.THINKING,
                pipelineState = it.pipelineState.copy(
                    currentStage = MaterialPipelineStage.LESSON_GENERATION,
                    progressFraction = 0.92f,
                    statusDetail = if (hasAnswer) {
                        if (isAr) "الأستاذ يحلل إجابتك علمياً ويجهز التغذية الراجعة على السبورة..." else "${com.example.core.uiLabel("Professor is semantically evaluating your answer")}..."
                    } else {
                        if (isAr) "جاري تحضير خطوة الشرح والسبورة: ${activeTopic.topicTitle}..." else "${com.example.core.uiLabel("Generating lesson turn for")} ${activeTopic.topicTitle}..."
                    },
                    isRunning = true,
                    failedStage = null,
                    failureReason = null
                )
            )
        }
        try {
            // Push interrupt anchor BEFORE answering an out-of-flow student interrupt
            val updatedStack = if (isInterrupt && !studentInput.isNullOrBlank()) {
                val anchor = InterruptAnchor(
                    topicId = activeTopic.id,
                    topicTitle = activeTopic.topicTitle,
                    turnNumber = st.turnCount,
                    resumeNote = st.currentHeadline.ifBlank { activeTopic.topicTitle },
                    savedBoardJson = SmartboardElement.listToJson(st.boardElements)
                )
                (st.interruptStack + anchor).takeLast(4)
            } else {
                st.interruptStack
            }

            val allChunks = knowledge.chunks(subjectId)
            val topicChunks = selectChunksForTopic(allChunks, activeTopic, studentInput)
            val unextractable = parseJsonStringList(st.extractionReport?.unextractablePagesJson ?: "[]")

            val allObjectives = parseJsonStringList(activeTopic.objectivesJson)
            val completedObjs = st.completedObjectivesList
            val remainingObjs = st.remainingObjectivesList.ifEmpty {
                allObjectives.filter { o -> completedObjs.none { it.equals(o, ignoreCase = true) } }
            }
            val conceptKey = st.currentSubConcept.ifBlank { activeTopic.topicTitle }.trim().lowercase()
            val reteachCount = st.reteachAttemptsByConcept[conceptKey] ?: 0

            val turn = aiService.autonomousTutorClient.generateAutonomousTutorTurn(
                subjectTitle = subject.title,
                activeTopic = activeTopic,
                topicChunks = topicChunks,
                unextractablePages = unextractable,
                currentBoard = st.boardElements,
                recentSegments = st.segments,
                preferredStyle = st.preferredStyle,
                studentInput = studentInput,
                isInterruptQuestion = isInterrupt,
                activeInterruptAnchor = null,
                language = lang,
                selectedModel = preferences.value.selectedModel,
                turnContext = AutonomousTurnContext(
                    completedObjectives = completedObjs,
                    remainingObjectives = remainingObjs,
                    currentSubConcept = st.currentSubConcept,
                    rollingContextSummary = st.rollingContextSummary,
                    askedQuestionsHistory = st.askedQuestionsHistory,
                    pendingCheckpointQuestion = st.checkpointQuestion,
                    reteachAttemptCount = reteachCount,
                    forceAdvanceAfterReteach = reteachCount >= AutonomousTeachingStateMachine.MAX_RETEACH_ATTEMPTS,
                    turnNumber = st.turnCount,
                    isAutopilotMode = st.isAutopilotEnabled
                )
            )

            if (turn.segments.isEmpty() && turn.boardOperations.isEmpty()) {
                throw IllegalStateException(
                    if (isAr) "أعاد النموذج استجابة فارغة دون شرح أو رسوم سبورة."
                    else "${com.example.core.uiLabel("AI Tutor returned an empty turn without spoken segments or board items")}."
                )
            }

            applyAutonomousTurnResult(
                subjectId = subjectId,
                subject = subject,
                activeTopic = activeTopic,
                turn = turn,
                nextInterruptStack = if (isInterrupt && turn.resumeAnchorNote.isNotBlank() && updatedStack.isNotEmpty()) {
                    updatedStack.dropLast(1) + updatedStack.last().copy(resumeNote = turn.resumeAnchorNote)
                } else updatedStack,
                hadStudentAnswer = hasAnswer
            )
            _autonomousTutorState.update {
                it.copy(
                    pipelineState = MaterialPipelineState(
                        currentStage = MaterialPipelineStage.PROFESSOR_TEACHING_MODE,
                        completedStages = MaterialPipelineStage.entries.toSet(),
                        progressFraction = 1f,
                        statusDetail = if (isAr) "الأستاذ يشرح الآن على السبورة الذكية" else com.example.core.uiLabel("Professor teaching mode active"),
                        isRunning = false,
                        failedStage = null,
                        failureReason = null,
                        targetTopicId = activeTopic.id
                    )
                )
            }
        } catch (e: CancellationException) {
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = false,
                    teachingState = AutonomousTeachingState.IDLE,
                    pipelineState = it.pipelineState.copy(isRunning = false)
                )
            }
            throw e
        } catch (e: Exception) {
            AppLogger.e(VM_TAG, "Autonomous tutor turn failed", e)
            val errText = formatDetailedError(
                e,
                fallbackAr = "تعذّر توليد خطوة الشرح من المدرّس الذكي.",
                fallbackEn = "Failed to generate tutor teaching step."
            )
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = false,
                    teachingState = AutonomousTeachingState.ERROR,
                    errorMessage = errText,
                    pipelineState = it.pipelineState.copy(
                        currentStage = MaterialPipelineStage.LESSON_GENERATION,
                        isRunning = false,
                        failedStage = MaterialPipelineStage.LESSON_GENERATION,
                        failureReason = errText
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
}

internal fun StudySession.resumeFromInterrupt() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val st = _autonomousTutorState.value
    val anchor = st.interruptStack.lastOrNull() ?: return
    val remainingStack = st.interruptStack.dropLast(1)
    val restoredBoard = SmartboardElement.listFromJson(anchor.savedBoardJson)
    val targetTopic = st.syllabusTopics.firstOrNull { it.id == anchor.topicId } ?: st.activeTopic ?: return
    autopilotAdvanceJob?.cancel()

    viewModelScope.launch {
        _autonomousTutorState.update {
            it.copy(
                isGeneratingTurn = true,
                teachingState = AutonomousTeachingState.RESUMING,
                activeTopicId = targetTopic.id,
                boardElements = restoredBoard,
                interruptStack = remainingStack,
                errorMessage = null
            )
        }
        try {
            val allChunks = knowledge.chunks(subjectId)
            val topicChunks = selectChunksForTopic(allChunks, targetTopic, null)
            val unextractable = parseJsonStringList(st.extractionReport?.unextractablePagesJson ?: "[]")

            val turn = aiService.autonomousTutorClient.generateAutonomousTutorTurn(
                subjectTitle = subject.title,
                activeTopic = targetTopic,
                topicChunks = topicChunks,
                unextractablePages = unextractable,
                currentBoard = restoredBoard,
                recentSegments = st.segments,
                preferredStyle = st.preferredStyle,
                studentInput = null,
                isInterruptQuestion = false,
                activeInterruptAnchor = anchor,
                language = preferences.value.language,
                selectedModel = preferences.value.selectedModel,
                turnContext = AutonomousTurnContext(
                    completedObjectives = st.completedObjectivesList,
                    remainingObjectives = st.remainingObjectivesList,
                    currentSubConcept = st.currentSubConcept,
                    rollingContextSummary = st.rollingContextSummary,
                    askedQuestionsHistory = st.askedQuestionsHistory,
                    turnNumber = st.turnCount,
                    isAutopilotMode = st.isAutopilotEnabled
                )
            )
            applyAutonomousTurnResult(
                subjectId = subjectId,
                subject = subject,
                activeTopic = targetTopic,
                turn = turn,
                nextInterruptStack = remainingStack,
                hadStudentAnswer = false
            )
        } catch (e: CancellationException) {
            _autonomousTutorState.update {
                it.copy(isGeneratingTurn = false, teachingState = AutonomousTeachingState.IDLE)
            }
            throw e
        } catch (e: Exception) {
            _autonomousTutorState.update {
                it.copy(
                    isGeneratingTurn = false,
                    teachingState = AutonomousTeachingState.ERROR,
                    errorMessage = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر استئناف الدرس بعد المقاطعة.",
                        fallbackEn = "Failed to resume lesson after interrupt."
                    )
                )
            }
        }
    }
}

internal suspend fun StudySession.applyAutonomousTurnResult(
    subjectId: String,
    subject: StudySubject,
    activeTopic: CourseTopicEntity,
    turn: com.example.data.ai.AutonomousTutorTurn,
    nextInterruptStack: List<InterruptAnchor>,
    hadStudentAnswer: Boolean = false
) {
    val currentState = _autonomousTutorState.value
    val nextTurnNumber = currentState.turnCount + 1
    val lang = preferences.value.language
    val enrichedOps = SmartboardValidator.enrichBoardOperationsForTurn(
        turn = turn,
        turnNumber = nextTurnNumber,
        language = lang
    )
    val nextBoard = SmartboardValidator.applyOperations(currentState.boardElements, enrichedOps)

    // Ensure spoken segments link cleanly to synthesized checkpoint / evaluation board elements
    val patchedSegments = turn.segments.mapIndexed { idx, seg ->
        if (idx == turn.segments.lastIndex && turn.checkpointQuestion.isNotBlank()) {
            val qElId = nextBoard.lastOrNull { it.type == BoardElementType.CHECKPOINT_QUESTION }?.id
            if (!qElId.isNullOrBlank() && qElId !in seg.linkedElementIds) {
                seg.copy(linkedElementIds = seg.linkedElementIds + qElId)
            } else seg
        } else if (idx == 0 && turn.answerEvaluation?.isEvaluated == true) {
            val eElId = nextBoard.lastOrNull { it.type == BoardElementType.ANSWER_EVALUATION }?.id
            if (!eElId.isNullOrBlank() && eElId !in seg.linkedElementIds) {
                seg.copy(linkedElementIds = listOf(eElId) + seg.linkedElementIds)
            } else seg
        } else seg
    }

    val allObjectives = parseJsonStringList(activeTopic.objectivesJson)
    val progression = AutonomousTeachingStateMachine.computePostTurnProgression(
        allTopicObjectives = allObjectives,
        priorCompletedObjectives = currentState.completedObjectivesList,
        priorReteachAttempts = currentState.reteachAttemptsByConcept,
        turn = turn,
        hadStudentAnswer = hadStudentAnswer
    )

    val totalObjectivesCount = allObjectives.size.coerceAtLeast(activeTopic.objectivesTotalCount.coerceAtLeast(1))
    val nextCoveredCount = progression.completedObjectives.size.coerceIn(0, totalObjectivesCount)
    val isCompleted = progression.isTopicCompleted

    val updatedTopic = activeTopic.copy(
        coverageStatus = when {
            isCompleted -> TopicCoverageStatus.MASTERED.key
            else -> TopicCoverageStatus.IN_PROGRESS.key
        },
        objectivesCoveredCount = nextCoveredCount,
        objectivesTotalCount = totalObjectivesCount,
        understandingScore = if (turn.weakConceptDetected.isNotBlank()) {
            (activeTopic.understandingScore - 15).coerceIn(25, 100)
        } else {
            ((nextCoveredCount * 100) / totalObjectivesCount).coerceIn(30, 100)
        },
        updatedAtMillis = System.currentTimeMillis()
    )
    cloudRepo.upsertCourseTopic(updatedTopic)

    if (turn.weakConceptDetected.isNotBlank()) {
        cloudRepo.recordTopicMasteryBatch(subjectId, mapOf(turn.weakConceptDetected to (0 to 1)))
    } else if (turn.coveredObjectives.isNotEmpty()) {
        cloudRepo.recordTopicMasteryBatch(subjectId, mapOf(activeTopic.topicTitle to (1 to 1)))
    }

    val updatedQaHistory = if (turn.answerEvaluation?.isEvaluated == true) {
        (currentState.qaHistory + turn.answerEvaluation).takeLast(12)
    } else {
        currentState.qaHistory
    }
    val updatedAskedQuestions = if (turn.checkpointQuestion.isNotBlank()) {
        (currentState.askedQuestionsHistory + turn.checkpointQuestion).distinct().takeLast(15)
    } else {
        currentState.askedQuestionsHistory
    }
    val lessonSummary = turn.rollingSummary.ifBlank {
        listOf(currentState.rollingContextSummary, turn.turnHeadline)
            .filter { it.isNotBlank() }
            .joinToString(" -> ")
            .takeLast(600)
    }

    val nextRollingSummary = if (turn.weakConceptDetected.isBlank()) lessonSummary
        else lessonSummary.take(465) + "\nCheck again with a different example: " + turn.weakConceptDetected.take(120)
    val eventId = "turn_${System.currentTimeMillis()}"
    _autonomousTutorState.update { st ->
        st.copy(
            sessionId = st.sessionId.ifBlank { "session_${subjectId.take(10)}" },
            preferredStyle = turn.chosenStyle,
            teachingState = progression.nextTeachingState,
            turnCount = nextTurnNumber,
            currentHeadline = turn.turnHeadline,
            currentSubConcept = turn.currentSubConcept.ifBlank { st.currentSubConcept },
            stageFocus = turn.stageFocus,
            tutorExpression = turn.tutorExpression,
            recommended3DConcept = turn.recommended3DConcept,
            boardElements = nextBoard,
            segments = patchedSegments,
            latestTurnEventId = eventId,
            checkpointQuestion = turn.checkpointQuestion,
            checkpointHint = turn.checkpointHint,
            questionType = turn.questionType,
            latestAnswerEvaluation = turn.answerEvaluation?.takeIf { it.isEvaluated },
            qaHistory = updatedQaHistory,
            completedObjectivesList = progression.completedObjectives,
            remainingObjectivesList = progression.remainingObjectives,
            rollingContextSummary = nextRollingSummary,
            askedQuestionsHistory = updatedAskedQuestions,
            reteachAttemptsByConcept = progression.updatedReteachAttempts,
            interruptStack = nextInterruptStack,
            suggestNextTopic = isCompleted,
            isGeneratingTurn = false,
            errorMessage = null
        )
    }
    persistAutonomousSession(subjectId)

    if (!isUnfiledSubject(subjectId)) {
        val refreshedTopics = cloudRepo.getCourseTopics(subjectId)
        val realPct = computeAutonomousCoveragePercent(refreshedTopics)
        if (realPct > subject.progressPercent) {
            cloudRepo.updateSubjectProgress(subjectId = subjectId, progressPercent = realPct)
        }
    }

    // Trigger async Gemini scientific image generation for any new AI_SCIENTIFIC_IMAGE element lacking cache
    nextBoard.filter {
        it.type == BoardElementType.AI_SCIENTIFIC_IMAGE &&
            it.imageCachePath.isBlank() &&
            it.imagePrompt.isNotBlank()
    }.forEach { elem ->
        generateScientificImageForElement(subjectId, elem.id, elem.imagePrompt)
    }
}

internal fun StudySession.retryScientificImage(elementId: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val elem = _autonomousTutorState.value.boardElements.firstOrNull { it.id == elementId } ?: return
    if (elem.imagePrompt.isBlank()) return
    generateScientificImageForElement(subjectId, elementId, elem.imagePrompt)
}

private fun StudySession.generateScientificImageForElement(
    subjectId: String,
    elementId: String,
    imagePrompt: String
) {
    viewModelScope.launch {
        _autonomousTutorState.update { st ->
            st.copy(
                generatingImageElementIds = st.generatingImageElementIds + elementId,
                imageErrorsByElementId = st.imageErrorsByElementId - elementId
            )
        }
        try {
            val bitmap = aiService.autonomousTutorClient.generateScientificIllustration(
                scientificPrompt = imagePrompt,
                language = preferences.value.language
            )
            val cachedFile = storageManager.saveSmartboardImage(subjectId, elementId, bitmap)
            bitmap.recycle()
            _autonomousTutorState.update { st ->
                st.copy(
                    boardElements = st.boardElements.map { el ->
                        if (el.id == elementId) el.copy(imageCachePath = cachedFile.absolutePath) else el
                    },
                    generatingImageElementIds = st.generatingImageElementIds - elementId
                )
            }
            persistAutonomousSession(subjectId)
        } catch (e: CancellationException) {
            _autonomousTutorState.update { st ->
                st.copy(generatingImageElementIds = st.generatingImageElementIds - elementId)
            }
            throw e
        } catch (e: Exception) {
            AppLogger.w(VM_TAG, "Scientific image generation failed for $elementId", e)
            _autonomousTutorState.update { st ->
                st.copy(
                    generatingImageElementIds = st.generatingImageElementIds - elementId,
                    imageErrorsByElementId = st.imageErrorsByElementId + (
                        elementId to formatDetailedError(
                            e,
                            fallbackAr = "فشل توليد الصورة العلمية عبر Gemini.",
                            fallbackEn = "Failed to generate scientific illustration."
                        )
                    )
                )
            }
        }
    }
}

internal suspend fun StudySession.renderSourcePageSnapshot(fileName: String, pageNumber: Int): Bitmap? = withContext(Dispatchers.IO) {
    val files = subjectPdfFiles.value
    val matched = files.firstOrNull {
        it.displayName.equals(fileName, ignoreCase = true) ||
            it.displayName.contains(fileName.removeSuffix(".pdf"), ignoreCase = true)
    } ?: files.firstOrNull() ?: return@withContext null
    val file = File(matched.localPath)
    if (!file.exists()) return@withContext null
    when (DocumentFormat.fromStored(matched.docFormat)) {
        DocumentFormat.PDF -> pageRenderer.renderPageBitmap(file, (pageNumber - 1).coerceAtLeast(0), targetWidthPx = 960)
        DocumentFormat.IMAGE -> MultiFormatDocumentExtractor.decodeSampledImageBitmap(file, maxDimensionPx = 960)
        else -> null
    }
}

internal suspend fun StudySession.synthesizeProfessorCloudSpeech(text: String, language: AppLanguage): CloudTtsResult {
    return aiService.autonomousTutorClient.synthesizeCloudSpeech(text, language)
}

internal suspend fun StudySession.persistAutonomousSession(subjectId: String) {
    val st = _autonomousTutorState.value
    val envelope = AutonomousTeachingSessionEnvelope(
        sessionId = st.sessionId.ifBlank { "session_${subjectId.take(10)}" },
        topicId = st.activeTopicId,
        interruptStack = st.interruptStack,
        completedObjectives = st.completedObjectivesList,
        remainingObjectives = st.remainingObjectivesList,
        currentSubConcept = st.currentSubConcept,
        stageIndex = st.turnCount,
        lastBoardElementId = st.boardElements.lastOrNull()?.id.orEmpty(),
        lastExplanationPoint = st.segments.lastOrNull()?.displayCaption.orEmpty().take(220),
        rollingContextSummary = st.rollingContextSummary,
        qaHistory = st.qaHistory,
        askedQuestionsHistory = st.askedQuestionsHistory,
        reteachAttemptsByConcept = st.reteachAttemptsByConcept,
        teachingState = st.teachingState,
        resumePointNote = st.currentHeadline,
        checkpointQuestion = st.checkpointQuestion,
        checkpointHint = st.checkpointHint,
        questionType = st.questionType,
        currentHeadline = st.currentHeadline,
        isAutopilotEnabled = st.isAutopilotEnabled,
        isVoiceAutoListenEnabled = st.isVoiceAutoListenEnabled,
        preparationPlan = st.preparationPlan,
        classroomBoards = st.classroomBoards,
        activeBoardId = st.activeBoardId,
        activeSegmentIndexSaved = st.activeSegmentIndexSaved,
        showProfessorInBoard = st.showProfessorInBoard,
        professorDockSide = st.professorDockSide,
        previousBoardIdBeforeQuiz = st.previousBoardIdBeforeQuiz,
        inBoardQuiz = st.inBoardQuiz
    )
    runCatching {
        cloudRepo.saveAutonomousSession(
            AutonomousTutorSessionEntity(
                subjectId = subjectId,
                activeTopicId = st.activeTopicId,
                preferredStyleKey = st.preferredStyle.key,
                turnCount = st.turnCount,
                boardElementsJson = SmartboardElement.listToJson(st.boardElements),
                segmentsHistoryJson = SpokenBoardSegment.listToJson(st.segments),
                interruptStackJson = envelope.toJsonString(),
                lastSegmentIndex = st.activeSegmentIndexSaved,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }
}

/**
 * Runs the 3-phase smart pre-preparation flow for the active topic:
 *  - Phase 1 & 2: Full content analysis -> ordered lesson blueprint, sub-points, definitions, relations, starter Qs
 *  - Build dynamic multi-boards (Intro, Idea 1..N, Comparison, Practice Q&A, Quiz)
 *  - Phase 3: Deeply prepare Idea #1 and immediately begin teaching it
 *  - Background Prefetch: Automatically prepare Idea #2, #3... while the professor teaches,
 *    updating grounded busy-time learning activities and persisting progress after each idea.
 */
internal fun StudySession.prepareFullLessonForActiveTopic(forceRebuild: Boolean = false) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val currentSt = _autonomousTutorState.value
    val activeTopic = currentSt.activeTopic
    if (currentSt.isGeneratingTurn || currentSt.isApplyingProfessorAction) return
    if (!forceRebuild && currentSt.classroomBoards.isNotEmpty() &&
        currentSt.preparationPlan.topicId == (activeTopic?.id ?: subjectId)
    ) {
        return
    }
    if (!networkMonitor.isCurrentlyOnline()) {
        val isAr = preferences.value.language == AppLanguage.AR
        _autonomousTutorState.update {
            it.copy(
                isGeneratingTurn = false,
                errorMessage = if (isAr) "لا يوجد اتصال بالإنترنت لتحضير اللوح التفاعلي."
                else "${com.example.core.uiLabel("No internet connection to prepare interactive boards")}."
            )
        }
        return
    }
    val reqKey = "prepare_lesson:$subjectId"
    if (!requestCoordinator.tryAcquire(reqKey)) return

    lessonPrefetchJob?.cancel()
    professorActionJob?.cancel()
    tutorTurnJob?.cancel()

    tutorTurnJob = viewModelScope.launch {
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR
        val topicId = activeTopic?.id ?: "topic_$subjectId"
        val topicTitle = activeTopic?.topicTitle ?: subject.title

        _autonomousTutorState.update { st ->
            st.copy(
                isGeneratingTurn = true,
                errorMessage = null,
                teachingState = AutonomousTeachingState.GENERATING,
                tutorExpression = TutorExpression.THINKING,
                preparationPlan = st.preparationPlan.copy(
                    topicId = topicId,
                    lessonTitle = topicTitle,
                    stage = PreparationStage.ANALYZING_MATERIAL
                ),
                prefetchStatusLabel = if (isAr) "المرحلة 1/3: تحليل محتوى الدرس بالكامل..." else "${com.example.core.uiLabel("Phase 1/3: Analyzing full lesson content")}..."
            )
        }

        try {
            val allChunks = knowledge.chunks(subjectId)
            val topicChunks = if (activeTopic != null) {
                selectChunksForTopic(allChunks, activeTopic, null)
            } else {
                com.example.data.ai.ClassroomAiPrompts.sampleLesson(allChunks, 16)
            }
            if (topicChunks.isEmpty()) {
                throw IllegalStateException(
                    if (isAr) "لا يوجد نص مستخرج بعد. ارفع ملفاً دراسياً أو حلّل المادة أولاً."
                    else "${com.example.core.uiLabel("No extracted text available yet. Upload a study file or analyze material first")}."
                )
            }

            // Phase 1 & 2: Blueprint + Educational Structure
            _autonomousTutorState.update { st ->
                st.copy(
                    preparationPlan = st.preparationPlan.copy(stage = PreparationStage.BUILDING_STRUCTURE),
                    prefetchStatusLabel = if (isAr) "المرحلة 2/3: بناء مخطط الأفكار والألواح المتعددة..." else "${com.example.core.uiLabel("Phase 2/3: Building lesson outline & multi-boards")}..."
                )
            }
            val (blueprintPlan, starterQuestions) = aiService.autonomousTutorClient.generateLessonBlueprint(
                subjectTitle = subject.title,
                topicId = topicId,
                topicTitle = topicTitle,
                chunks = topicChunks,
                language = lang,
                selectedModel = preferences.value.selectedModel
            )
            val initialBoards = LessonPreparationEngine.buildInitialBoardsFromPlan(
                plan = blueprintPlan,
                language = lang,
                starterQuestions = starterQuestions
            )
            val initialBusy = LessonPreparationEngine.buildGroundedBusyActivities(
                boards = initialBoards,
                plan = blueprintPlan,
                language = lang
            )

            // Publish blueprint + intro immediately so student can inspect outline & busy activities during Phase 3!
            _autonomousTutorState.update { st ->
                st.copy(
                    preparationPlan = blueprintPlan.copy(stage = PreparationStage.PREPARING_FIRST_IDEA),
                    classroomBoards = initialBoards,
                    activeBoardId = LessonPreparationEngine.BOARD_ID_INTRO,
                    busyActivities = initialBusy,
                    currentHeadline = blueprintPlan.lessonTitle,
                    prefetchStatusLabel = if (isAr) "المرحلة 3/3: تحضير الفكرة الأولى بعمق للبدء بالشرح..." else "${com.example.core.uiLabel("Phase 3/3: Deeply preparing Idea #1")}..."
                )
            }
            persistAutonomousSession(subjectId)

            // Phase 3: Deeply prepare Idea #1 so professor starts explaining richly right away
            val firstIdeaIndex = blueprintPlan.mainIdeas.firstOrNull()?.ideaIndex ?: 0
            val preparedFirstBoard = aiService.autonomousTutorClient.generatePreparedIdeaBoard(
                subjectTitle = subject.title,
                plan = blueprintPlan,
                ideaIndex = firstIdeaIndex,
                chunks = topicChunks,
                preferredStyle = _autonomousTutorState.value.preferredStyle,
                language = lang,
                selectedModel = preferences.value.selectedModel
            ).copy(
                teachingStatus = IdeaTeachingStatus.TEACHING,
                isExplained = false
            )

            val mergedBoards = LessonPreparationEngine.mergePreparedIdeaBoard(
                existingBoards = _autonomousTutorState.value.classroomBoards,
                preparedBoard = preparedFirstBoard
            )
            val updatedMainIdeas = blueprintPlan.mainIdeas.map { node ->
                if (node.ideaIndex == firstIdeaIndex) {
                    node.copy(
                        isPrepared = true,
                        isExplained = false,
                        status = IdeaTeachingStatus.TEACHING,
                        questionCount = preparedFirstBoard.questions.size
                    )
                } else node
            }
            val updatedPlan = blueprintPlan.copy(
                stage = if (updatedMainIdeas.size > 1) PreparationStage.PREFETCHING_NEXT_IDEAS else PreparationStage.FULLY_PREPARED,
                preparedCount = updatedMainIdeas.count { it.isPrepared },
                mainIdeas = updatedMainIdeas
            )
            val refreshedBusy = LessonPreparationEngine.buildGroundedBusyActivities(
                boards = mergedBoards,
                plan = updatedPlan,
                language = lang
            )
            val turnEventId = UUID.randomUUID().toString()

            _autonomousTutorState.update { st ->
                st.copy(
                    preparationPlan = updatedPlan,
                    classroomBoards = mergedBoards,
                    activeBoardId = preparedFirstBoard.id,
                    activeSegmentIndexSaved = 0,
                    boardElements = preparedFirstBoard.boardElements,
                    segments = preparedFirstBoard.segments,
                    currentHeadline = preparedFirstBoard.title,
                    currentSubConcept = preparedFirstBoard.summary,
                    latestTurnEventId = turnEventId,
                    teachingState = AutonomousTeachingState.PRESENTING,
                    tutorExpression = TutorExpression.EXPLAINING,
                    isGeneratingTurn = false,
                    busyActivities = refreshedBusy,
                    errorMessage = null,
                    prefetchStatusLabel = if (updatedPlan.mainIdeas.size > 1 && _autonomousTutorState.value.isAutopilotEnabled) {
                        if (isAr) "الأستاذ يحضّر الفكرة التالية في الخلفية..." else "${com.example.core.uiLabel("Professor is preparing the next idea in the background")}..."
                    } else ""
                )
            }
            persistAutonomousSession(subjectId)

            // Leave manual lessons on demand. Autopilot may prepare one additional idea.
            if (updatedPlan.mainIdeas.size > 1 && _autonomousTutorState.value.isAutopilotEnabled) {
                launchBackgroundIdeaPrefetch(
                    subjectId = subjectId,
                    subjectTitle = subject.title,
                    plan = updatedPlan,
                    chunks = topicChunks,
                    language = lang
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _autonomousTutorState.update { st ->
                st.copy(
                    isGeneratingTurn = false,
                    teachingState = AutonomousTeachingState.IDLE,
                    tutorExpression = TutorExpression.IDLE,
                    prefetchStatusLabel = "",
                    errorMessage = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر تحضير هيكل الدرس والألواح التفاعلية.",
                        fallbackEn = "Could not prepare interactive lesson boards."
                    )
                )
            }
        } finally {
            requestCoordinator.release(reqKey)
        }
    }
}
