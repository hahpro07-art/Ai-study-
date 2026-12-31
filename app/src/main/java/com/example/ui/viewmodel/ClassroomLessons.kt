package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.BoardElementType
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.IdeaTeachingStatus
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.PreparationStage
import com.example.data.ai.ProfessorControlAction
import com.example.data.ai.ProfessorDockSide
import com.example.data.ai.TutorExpression
import com.example.data.local.PdfChunkEntity
import com.example.domain.tutor.ClassroomTimelineEngine
import com.example.domain.tutor.LessonPreparationEngine
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun StudySession.launchBackgroundIdeaPrefetch(
    subjectId: String,
    subjectTitle: String,
    plan: LessonPreparationPlan,
    chunks: List<com.example.data.local.PdfChunkEntity>,
    language: AppLanguage
) {
    lessonPrefetchJob?.cancel()
    lessonPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
        val isAr = language == AppLanguage.AR
        val remainingIdeas = plan.mainIdeas.filter { !it.isPrepared }.take(1)
        if (remainingIdeas.isEmpty()) return@launch

        _autonomousTutorState.update { it.copy(isPrefetchingNextIdea = true) }
        try {
            for (idea in remainingIdeas) {
                // Stop cleanly if user switched subject or topic
                if (_workspace.value.activeSubjectId != subjectId || !_autonomousTutorState.value.isAutopilotEnabled) break
                if (_autonomousTutorState.value.preparationPlan.topicId != plan.topicId) break
                val alreadyPrepared = _autonomousTutorState.value.classroomBoards
                    .firstOrNull { it.conceptIndex == idea.ideaIndex }?.isPrepared == true
                if (alreadyPrepared) continue

                _autonomousTutorState.update {
                    it.copy(
                        isPrefetchingNextIdea = true,
                        preparationPlan = it.preparationPlan.copy(currentlyPreparingIdeaTitle = idea.title),
                        prefetchStatusLabel = if (isAr) {
                            "الأستاذ يحضّر الفكرة ${idea.ideaIndex + 1} (${idea.title}) في الخلفية..."
                        } else {
                            "${com.example.core.uiLabel("Professor is preparing Idea")} ${idea.ideaIndex + 1} (${idea.title}) ${com.example.core.uiLabel("in background")}..."
                        }
                    )
                }

                val prepared = runCatching {
                    aiService.autonomousTutorClient.generatePreparedIdeaBoard(
                        subjectTitle = subjectTitle,
                        plan = _autonomousTutorState.value.preparationPlan,
                        ideaIndex = idea.ideaIndex,
                        chunks = chunks,
                        preferredStyle = _autonomousTutorState.value.preferredStyle,
                        language = language,
                        selectedModel = preferences.value.selectedModel
                    )
                }.getOrNull() ?: continue

                _autonomousTutorState.update { st ->
                    if (st.preparationPlan.topicId != plan.topicId) return@update st
                    val merged = LessonPreparationEngine.mergePreparedIdeaBoard(st.classroomBoards, prepared)
                    val updatedMainIdeas = st.preparationPlan.mainIdeas.map { node ->
                        if (node.ideaIndex == idea.ideaIndex) {
                            val nextStatus = if (node.status == IdeaTeachingStatus.COMPLETED) {
                                IdeaTeachingStatus.COMPLETED
                            } else {
                                IdeaTeachingStatus.READY
                            }
                            node.copy(
                                isPrepared = true,
                                status = nextStatus,
                                questionCount = prepared.questions.size
                            )
                        } else node
                    }
                    val preparedCount = updatedMainIdeas.count { it.isPrepared }
                    val allDone = updatedMainIdeas.isNotEmpty() && preparedCount >= updatedMainIdeas.size
                    val nextPlan = st.preparationPlan.copy(
                        preparedCount = preparedCount,
                        currentlyPreparingIdeaTitle = if (allDone) "" else st.preparationPlan.currentlyPreparingIdeaTitle,
                        stage = if (allDone) PreparationStage.FULLY_PREPARED else PreparationStage.PREFETCHING_NEXT_IDEAS,
                        mainIdeas = updatedMainIdeas
                    )
                    val nextBusy = LessonPreparationEngine.buildGroundedBusyActivities(merged, nextPlan, language)
                    st.copy(
                        preparationPlan = nextPlan,
                        classroomBoards = merged,
                        busyActivities = nextBusy
                    )
                }
                persistAutonomousSession(subjectId)
                // Polite pause between background calls to preserve API quota & keep UI smooth
                delay(1200L)
            }
        } finally {
            _autonomousTutorState.update { st ->
                val allReady = st.preparationPlan.mainIdeas.isNotEmpty() &&
                    st.preparationPlan.mainIdeas.all { it.isPrepared }
                st.copy(
                    isPrefetchingNextIdea = false,
                    preparationPlan = st.preparationPlan.copy(currentlyPreparingIdeaTitle = ""),
                    prefetchStatusLabel = if (allReady) {
                        if (isAr) "جميع أفكار الدرس جاهزة للشرح الفوري" else com.example.core.uiLabel("All lesson ideas are prepared and ready")
                    } else ""
                )
            }
        }
    }
}

internal fun StudySession.switchClassroomBoard(boardId: String, autoSpeak: Boolean = false) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val st = _autonomousTutorState.value
    val target = st.classroomBoards.firstOrNull { it.id == boardId } ?: return

    // If this concept board is not yet prepared by background prefetch, prepare it on-demand now
    if (target.kind == ClassroomBoardKind.CONCEPT && !target.isPrepared && target.conceptIndex >= 0) {
        prepareSingleIdeaOnDemand(target.conceptIndex, autoSpeak = true)
        return
    }

    // Never prematurely mark an idea COMPLETED on tab switch; only transition READY -> TEACHING when opened/spoken.
    val updatedBoards = st.classroomBoards.map { b ->
        if (b.id == boardId && (b.kind == ClassroomBoardKind.CONCEPT || b.kind == ClassroomBoardKind.INTRO)) {
            val nextStatus = when {
                b.teachingStatus == IdeaTeachingStatus.COMPLETED || b.isExplained -> IdeaTeachingStatus.COMPLETED
                autoSpeak || b.spokenSegmentIndices.isNotEmpty() -> IdeaTeachingStatus.TEACHING
                b.isPrepared -> IdeaTeachingStatus.READY
                else -> b.teachingStatus
            }
            b.copy(
                teachingStatus = nextStatus,
                isExplained = nextStatus == IdeaTeachingStatus.COMPLETED
            )
        } else b
    }
    val updatedTarget = updatedBoards.firstOrNull { it.id == boardId } ?: target
    val updatedPlan = if (target.conceptIndex >= 0) {
        st.preparationPlan.copy(
            mainIdeas = st.preparationPlan.mainIdeas.map { node ->
                if (node.ideaIndex == target.conceptIndex) {
                    node.copy(
                        status = updatedTarget.teachingStatus,
                        isExplained = updatedTarget.teachingStatus == IdeaTeachingStatus.COMPLETED
                    )
                } else node
            }
        )
    } else st.preparationPlan

    val nextEventId = if (autoSpeak && target.segments.isNotEmpty()) UUID.randomUUID().toString() else st.latestTurnEventId
    val nextBusy = LessonPreparationEngine.buildGroundedBusyActivities(
        boards = updatedBoards,
        plan = updatedPlan,
        language = preferences.value.language
    )

    _autonomousTutorState.update { cur ->
        cur.copy(
            classroomBoards = updatedBoards,
            preparationPlan = updatedPlan,
            activeBoardId = boardId,
            activeSegmentIndexSaved = target.lastSpokenSegmentIndex.coerceIn(0, (target.segments.size - 1).coerceAtLeast(0)),
            boardElements = target.boardElements,
            segments = target.segments,
            currentHeadline = target.title,
            currentSubConcept = target.summary,
            latestTurnEventId = nextEventId,
            pendingIncompleteGuardTargetBoardId = null,
            pendingIncompleteGuardMissingPoints = emptyList(),
            teachingState = if (target.kind == ClassroomBoardKind.PRACTICE_QA || target.kind == ClassroomBoardKind.QUIZ) {
                AutonomousTeachingState.LISTENING
            } else {
                AutonomousTeachingState.PRESENTING
            },
            tutorExpression = if (target.kind == ClassroomBoardKind.PRACTICE_QA || target.kind == ClassroomBoardKind.QUIZ) {
                TutorExpression.QUESTIONING
            } else {
                TutorExpression.EXPLAINING
            },
            showLessonOutlineSheet = false,
            busyActivities = nextBusy
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

private fun StudySession.prepareSingleIdeaOnDemand(ideaIndex: Int, autoSpeak: Boolean) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val st = _autonomousTutorState.value
    val plan = st.preparationPlan
    val lang = preferences.value.language
    val isAr = lang == AppLanguage.AR
    val boardId = LessonPreparationEngine.conceptBoardId(ideaIndex)
    if (st.isApplyingProfessorAction && st.activeBoardId == boardId && professorActionJob?.isActive == true) return

    professorActionJob?.cancel()
    professorActionJob = viewModelScope.launch {
        _autonomousTutorState.update { cur ->
            cur.copy(
                activeBoardId = boardId,
                showLessonOutlineSheet = false,
                isApplyingProfessorAction = true,
                tutorExpression = TutorExpression.THINKING,
                prefetchStatusLabel = if (isAr) "الأستاذ يجهّز هذه الفكرة الآن..." else "${com.example.core.uiLabel("Professor is preparing this idea now")}..."
            )
        }
        try {
            val allChunks = knowledge.chunks(subjectId)
            val topicChunks = st.activeTopic?.let { selectChunksForTopic(allChunks, it, null) } ?: com.example.data.ai.ClassroomAiPrompts.sampleLesson(allChunks, 16)
            val prepared = aiService.autonomousTutorClient.generatePreparedIdeaBoard(
                subjectTitle = subject.title,
                plan = plan,
                ideaIndex = ideaIndex,
                chunks = topicChunks,
                preferredStyle = st.preferredStyle,
                language = lang,
                selectedModel = preferences.value.selectedModel
            ).copy(
                teachingStatus = IdeaTeachingStatus.TEACHING,
                isExplained = false
            )

            _autonomousTutorState.update { cur ->
                val merged = LessonPreparationEngine.mergePreparedIdeaBoard(cur.classroomBoards, prepared)
                val updatedMainIdeas = cur.preparationPlan.mainIdeas.map { node ->
                    if (node.ideaIndex == ideaIndex) {
                        node.copy(
                            isPrepared = true,
                            isExplained = false,
                            status = IdeaTeachingStatus.TEACHING,
                            questionCount = prepared.questions.size
                        )
                    } else node
                }
                val nextPlan = cur.preparationPlan.copy(
                    preparedCount = updatedMainIdeas.count { it.isPrepared },
                    mainIdeas = updatedMainIdeas
                )
                val nextBusy = LessonPreparationEngine.buildGroundedBusyActivities(merged, nextPlan, lang)
                cur.copy(
                    preparationPlan = nextPlan,
                    classroomBoards = merged,
                    activeBoardId = prepared.id,
                    activeSegmentIndexSaved = 0,
                    boardElements = prepared.boardElements,
                    segments = prepared.segments,
                    currentHeadline = prepared.title,
                    currentSubConcept = prepared.summary,
                    latestTurnEventId = if (autoSpeak && prepared.segments.isNotEmpty()) UUID.randomUUID().toString() else cur.latestTurnEventId,
                    teachingState = AutonomousTeachingState.PRESENTING,
                    tutorExpression = TutorExpression.EXPLAINING,
                    isApplyingProfessorAction = false,
                    prefetchStatusLabel = "",
                    busyActivities = nextBusy
                )
            }
            persistAutonomousSession(subjectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _autonomousTutorState.update { cur ->
                cur.copy(
                    isApplyingProfessorAction = false,
                    prefetchStatusLabel = "",
                    errorMessage = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر تحضير هذه الفكرة الآن.",
                        fallbackEn = "Could not prepare this idea right now."
                    )
                )
            }
        }
    }
}

internal fun StudySession.jumpToOutlineIdea(ideaIndex: Int) {
    switchClassroomBoard(LessonPreparationEngine.conceptBoardId(ideaIndex), autoSpeak = true)
}

internal fun StudySession.goToNextIdeaBoard(forceAdvance: Boolean = false) {
    val st = _autonomousTutorState.value
    val boards = st.classroomBoards
    if (boards.isEmpty()) {
        requestNextAutonomousTurn(studentInput = null, isInterrupt = false)
        return
    }
    val currentIdx = boards.indexOfFirst { it.id == st.activeBoardId }.coerceAtLeast(0)
    val currentBoard = boards.getOrNull(currentIdx)
    val nextBoard = boards.getOrNull(currentIdx + 1) ?: return

    // Strict Idea Completeness Guard: never advance past an unfinished CONCEPT idea without explicit confirmation
    if (!forceAdvance && currentBoard != null && currentBoard.kind == ClassroomBoardKind.CONCEPT && currentBoard.isPrepared) {
        val ideaNode = st.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == currentBoard.conceptIndex }
        val audit = ClassroomTimelineEngine.evaluateIdeaCompleteness(
            board = currentBoard,
            ideaNode = ideaNode,
            activeSegmentIndex = st.activeSegmentIndexSaved
        )
        if (!audit.canAutoAdvance) {
            val isAr = preferences.value.language == AppLanguage.AR
            val missing = buildList {
                addAll(audit.missingPoints)
                val remainingSegs = (audit.totalSegmentsCount - audit.spokenSegmentsCount).coerceAtLeast(0)
                if (remainingSegs > 0) {
                    add(
                        if (isAr) "تبقّى $remainingSegs فقرة شرح صوتي لم تُكتمل بعد"
                        else "$remainingSegs ${com.example.core.uiLabel("spoken explanation segment(s) remaining")}"
                    )
                }
                if (!audit.visualDrawn) {
                    add(
                        if (isAr) "لم يكتمل رسم المخطط التوضيحي على اللوح بعد"
                        else com.example.core.uiLabel("Whiteboard diagram drawing has not completed yet")
                    )
                }
            }.distinct()
            _autonomousTutorState.update { cur ->
                cur.copy(
                    pendingIncompleteGuardTargetBoardId = nextBoard.id,
                    pendingIncompleteGuardMissingPoints = missing
                )
            }
            return
        }
    }

    switchClassroomBoard(nextBoard.id, autoSpeak = true)
}

internal fun StudySession.confirmForceAdvanceToNextIdea() {
    val targetId = _autonomousTutorState.value.pendingIncompleteGuardTargetBoardId
    _autonomousTutorState.update {
        it.copy(
            pendingIncompleteGuardTargetBoardId = null,
            pendingIncompleteGuardMissingPoints = emptyList()
        )
    }
    if (!targetId.isNullOrBlank()) {
        switchClassroomBoard(targetId, autoSpeak = true)
    } else {
        goToNextIdeaBoard(forceAdvance = true)
    }
}

internal fun StudySession.dismissIncompleteGuard() {
    _autonomousTutorState.update {
        it.copy(
            pendingIncompleteGuardTargetBoardId = null,
            pendingIncompleteGuardMissingPoints = emptyList()
        )
    }
}

internal fun StudySession.completeRemainingPointsForActiveIdea() {
    val st = _autonomousTutorState.value
    val activeBoard = st.activeClassroomBoard ?: return
    val firstUnspoken = (0 until activeBoard.segments.size)
        .firstOrNull { it !in activeBoard.spokenSegmentIndices }
        ?: 0
    _autonomousTutorState.update { cur ->
        cur.copy(
            pendingIncompleteGuardTargetBoardId = null,
            pendingIncompleteGuardMissingPoints = emptyList(),
            activeSegmentIndexSaved = firstUnspoken,
            segments = activeBoard.segments,
            latestTurnEventId = UUID.randomUUID().toString(),
            teachingState = AutonomousTeachingState.PRESENTING,
            tutorExpression = TutorExpression.EXPLAINING
        )
    }
}

internal fun StudySession.goToPreviousIdeaBoard() {
    val st = _autonomousTutorState.value
    val boards = st.classroomBoards
    if (boards.isEmpty()) return
    val currentIdx = boards.indexOfFirst { it.id == st.activeBoardId }.coerceAtLeast(0)
    val prevBoard = boards.getOrNull(currentIdx - 1) ?: return
    switchClassroomBoard(prevBoard.id, autoSpeak = false)
}

internal fun StudySession.jumpToQuestionsBoard() {
    val st = _autonomousTutorState.value
    val currentId = st.activeBoardId
    val targetId = st.classroomBoards.firstOrNull { it.kind == ClassroomBoardKind.PRACTICE_QA }?.id
        ?: st.classroomBoards.firstOrNull { it.kind == ClassroomBoardKind.QUIZ }?.id
        ?: return
    if (currentId != targetId) {
        _autonomousTutorState.update { it.copy(previousBoardIdBeforeQuiz = currentId) }
    }
    switchClassroomBoard(targetId, autoSpeak = false)
}

internal fun StudySession.returnToExplanationFromQuestions() {
    val st = _autonomousTutorState.value
    val backId = st.previousBoardIdBeforeQuiz.takeIf { id ->
        st.classroomBoards.any { it.id == id }
    } ?: st.classroomBoards.firstOrNull { it.kind == ClassroomBoardKind.CONCEPT }?.id
        ?: st.classroomBoards.firstOrNull()?.id
        ?: return
    switchClassroomBoard(backId, autoSpeak = false)
}

internal fun StudySession.toggleProfessorInBoard() {
    val subjectId = _workspace.value.activeSubjectId
    _autonomousTutorState.update { it.copy(showProfessorInBoard = !it.showProfessorInBoard) }
    if (subjectId != null) {
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }
}

internal fun StudySession.flipProfessorDockSide() {
    val subjectId = _workspace.value.activeSubjectId
    _autonomousTutorState.update { st ->
        val nextSide = if (st.professorDockSide == ProfessorDockSide.RIGHT) {
            ProfessorDockSide.LEFT
        } else {
            ProfessorDockSide.RIGHT
        }
        st.copy(professorDockSide = nextSide)
    }
    if (subjectId != null) {
        viewModelScope.launch { persistAutonomousSession(subjectId) }
    }
}

internal fun StudySession.setBoardFullscreen(fullscreen: Boolean) {
    val st = _autonomousTutorState.value
    _autonomousTutorState.update { it.copy(isBoardFullscreen = fullscreen) }
    // If student enters Fullscreen Virtual Classroom on an empty chalkboard, automatically start
    // preparing & explaining directly on the chalkboard so the professor writes right away!
    if (fullscreen &&
        st.classroomBoards.isEmpty() &&
        st.segments.isEmpty() &&
        st.boardElements.isEmpty() &&
        !st.isGeneratingTurn &&
        !st.isBuildingSyllabus
    ) {
        val subjectId = _workspace.value.activeSubjectId
        val hasMaterial = subjectId != null &&
            (subjectPdfFiles.value.isNotEmpty() || st.syllabusTopics.isNotEmpty())
        if (hasMaterial) {
            prepareFullLessonForActiveTopic(forceRebuild = false)
        }
    }
}

internal fun StudySession.setLessonOutlineSheetVisible(visible: Boolean) {
    _autonomousTutorState.update { it.copy(showLessonOutlineSheet = visible) }
}

internal fun StudySession.setVoicePickerSheetVisible(visible: Boolean) {
    _autonomousTutorState.update { it.copy(showVoicePickerSheet = visible) }
}

internal fun StudySession.redrawActiveBoardDiagrams() {
    val st = _autonomousTutorState.value
    val activeBoard = st.activeClassroomBoard
    val effectiveElements = activeBoard?.boardElements ?: st.boardElements
    val effectiveSegments = activeBoard?.segments?.ifEmpty { st.segments } ?: st.segments
    if (activeBoard == null && effectiveElements.isEmpty() && effectiveSegments.isEmpty()) return

    val hasVectorDiagram = effectiveElements.any {
        it.type == BoardElementType.VECTOR_PRIMITIVE || it.type == BoardElementType.SVG_PATH
    }
    if (hasVectorDiagram || activeBoard == null) {
        // Replay progressive drawing & synchronized narration from segment 0
        _autonomousTutorState.update { cur ->
            cur.copy(
                redrawTriggerCounter = cur.redrawTriggerCounter + 1,
                activeSegmentIndexSaved = 0,
                segments = effectiveSegments,
                latestTurnEventId = UUID.randomUUID().toString(),
                teachingState = AutonomousTeachingState.PRESENTING,
                tutorExpression = TutorExpression.EXPLAINING
            )
        }
    } else {
        runProfessorControlAction(ProfessorControlAction.REDRAW_DIAGRAM, activeBoard.summary)
    }
}

internal fun StudySession.recordActiveBoardSegmentPosition(boardId: String, segmentIndex: Int) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val clamped = segmentIndex.coerceAtLeast(0)
    _autonomousTutorState.update { st ->
        st.copy(
            activeSegmentIndexSaved = clamped,
            classroomBoards = st.classroomBoards.map { b ->
                if (b.id == boardId) {
                    val nextStatus = if (b.teachingStatus == IdeaTeachingStatus.READY || b.teachingStatus == IdeaTeachingStatus.NOT_STARTED) {
                        IdeaTeachingStatus.TEACHING
                    } else b.teachingStatus
                    b.copy(lastSpokenSegmentIndex = clamped, teachingStatus = nextStatus)
                } else b
            }
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.markClassroomSegmentCompleted(boardId: String, segmentIndex: Int) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        val target = st.classroomBoards.firstOrNull { it.id == boardId } ?: return@update st
        val ideaNode = st.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == target.conceptIndex }
        val updatedBoard = ClassroomTimelineEngine.applySegmentCompleted(
            board = target,
            completedSegmentIndex = segmentIndex,
            ideaNode = ideaNode
        )
        val updatedBoards = st.classroomBoards.map { if (it.id == boardId) updatedBoard else it }
        val updatedMainIdeas = if (target.conceptIndex >= 0) {
            st.preparationPlan.mainIdeas.map { node ->
                if (node.ideaIndex == target.conceptIndex) {
                    node.copy(
                        status = updatedBoard.teachingStatus,
                        isExplained = updatedBoard.teachingStatus == IdeaTeachingStatus.COMPLETED,
                        checklist = updatedBoard.checklist
                    )
                } else node
            }
        } else st.preparationPlan.mainIdeas
        st.copy(
            classroomBoards = updatedBoards,
            preparationPlan = st.preparationPlan.copy(mainIdeas = updatedMainIdeas),
            activeSegmentIndexSaved = updatedBoard.lastSpokenSegmentIndex
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.runProfessorControlAction(action: ProfessorControlAction, currentSegmentText: String) {
    when (action) {
        ProfessorControlAction.NEXT_IDEA -> {
            goToNextIdeaBoard(forceAdvance = false)
            return
        }
        ProfessorControlAction.PREVIOUS_IDEA -> {
            goToPreviousIdeaBoard()
            return
        }
        ProfessorControlAction.JUMP_TO_QUESTIONS -> {
            jumpToQuestionsBoard()
            return
        }
        ProfessorControlAction.RETURN_TO_EXPLANATION -> {
            returnToExplanationFromQuestions()
            return
        }
        else -> Unit
    }

    val subjectId = _workspace.value.activeSubjectId ?: return
    val st = _autonomousTutorState.value
    val activeBoard = st.activeClassroomBoard
    if (activeBoard == null) {
        val lang = preferences.value.language
        val prompt = when (action) {
            ProfessorControlAction.RE_EXPLAIN_CURRENT ->
                if (lang == AppLanguage.AR) "أعد شرح النقطة الحالية بأسلوب أوضح ومختلف دون إعادة الدرس من البداية."
                else "${com.example.core.uiLabel("Re-explain the current point in a clearer way without restarting the lesson", lang)}."
            ProfessorControlAction.EXTRA_EXAMPLE ->
                if (lang == AppLanguage.AR) "أعطني مثالاً تطبيقياً إضافياً على هذه الفكرة."
                else "${com.example.core.uiLabel("Give me an extra worked example for this idea", lang)}."
            ProfessorControlAction.SIMPLIFY_IDEA ->
                if (lang == AppLanguage.AR) "بسّط هذه الفكرة بمستوى سهل جداً وتشبيه واضح."
                else "${com.example.core.uiLabel("Simplify this idea with beginner-friendly language and a clear analogy", lang)}."
            ProfessorControlAction.MORE_DETAIL ->
                if (lang == AppLanguage.AR) "اشرح هذه الفكرة بتفصيل أكاديمي أعمق."
                else "${com.example.core.uiLabel("Explain this idea in deeper academic detail", lang)}."
            ProfessorControlAction.SUMMARIZE_IDEA ->
                if (lang == AppLanguage.AR) "لخّص هذه الفكرة في نقاط مركزة."
                else "${com.example.core.uiLabel("Summarize this idea into concise key takeaways", lang)}."
            else -> ""
        }
        if (prompt.isNotBlank()) requestNextAutonomousTurn(studentInput = prompt, isInterrupt = true)
        return
    }

    if (st.isApplyingProfessorAction) return
    professorActionJob?.cancel()
    professorActionJob = viewModelScope.launch {
        val lang = preferences.value.language
        val isAr = lang == AppLanguage.AR
        _autonomousTutorState.update { cur ->
            cur.copy(
                isApplyingProfessorAction = true,
                tutorExpression = TutorExpression.THINKING,
                prefetchStatusLabel = if (isAr) "الأستاذ يجهّز استجابة مخصّصة لطلبك..." else "${com.example.core.uiLabel("Professor is preparing your targeted explanation")}..."
            )
        }
        try {
            val allChunks = knowledge.chunks(subjectId)
            val topicChunks = st.activeTopic?.let { selectChunksForTopic(allChunks, it, currentSegmentText) }
                ?: com.example.data.ai.ClassroomAiPrompts.sampleLesson(allChunks, 12)
            val (newSegments, newElements, addedExample) = aiService.autonomousTutorClient.generateTargetedBoardAction(
                action = action,
                board = activeBoard,
                currentSegmentText = currentSegmentText,
                chunks = topicChunks,
                language = lang,
                selectedModel = preferences.value.selectedModel
            )
            val updatedBoard = activeBoard.copy(
                boardElements = (activeBoard.boardElements + newElements).distinctBy { it.id },
                segments = if (newSegments.isNotEmpty()) activeBoard.segments + newSegments else activeBoard.segments,
                examples = if (addedExample.isNotBlank()) (activeBoard.examples + addedExample).distinct() else activeBoard.examples
            )
            val startPlayIdx = activeBoard.segments.size.coerceAtMost((updatedBoard.segments.size - 1).coerceAtLeast(0))

            _autonomousTutorState.update { cur ->
                cur.copy(
                    classroomBoards = cur.classroomBoards.map { if (it.id == activeBoard.id) updatedBoard else it },
                    boardElements = updatedBoard.boardElements,
                    segments = newSegments.ifEmpty { updatedBoard.segments },
                    activeSegmentIndexSaved = startPlayIdx,
                    latestTurnEventId = UUID.randomUUID().toString(),
                    teachingState = AutonomousTeachingState.PRESENTING,
                    tutorExpression = TutorExpression.EXPLAINING,
                    isApplyingProfessorAction = false,
                    prefetchStatusLabel = ""
                )
            }
            persistAutonomousSession(subjectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _autonomousTutorState.update { cur ->
                cur.copy(
                    isApplyingProfessorAction = false,
                    prefetchStatusLabel = "",
                    errorMessage = formatDetailedError(
                        e,
                        fallbackAr = "تعذّر تنفيذ طلب الأستاذ حالياً.",
                        fallbackEn = "Could not complete the professor action."
                    )
                )
            }
        }
    }
}
