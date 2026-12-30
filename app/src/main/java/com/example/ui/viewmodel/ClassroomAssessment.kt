package com.example.ui.viewmodel

import com.example.core.AppLanguage
import com.example.data.ai.ClassroomBoardKind
import com.example.data.ai.ExamDifficulty
import com.example.data.ai.LessonPreparationPlan
import com.example.data.ai.TutorExpression
import com.example.domain.tutor.LessonPreparationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun StudySession.revealInBoardQuestionHint(boardId: String, questionId: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        st.copy(
            classroomBoards = st.classroomBoards.map { board ->
                if (board.id == boardId || board.kind == ClassroomBoardKind.PRACTICE_QA) {
                    board.copy(
                        questions = board.questions.map { q ->
                            if (q.id == questionId) q.copy(hintRevealed = true) else q
                        }
                    )
                } else board
            }
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.retryInBoardQuestion(boardId: String, questionId: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        st.copy(
            classroomBoards = st.classroomBoards.map { board ->
                if (board.id == boardId || board.kind == ClassroomBoardKind.PRACTICE_QA) {
                    board.copy(
                        questions = board.questions.map { q ->
                            if (q.id == questionId) {
                                q.copy(studentAnswer = "", isSubmitted = false, isCorrect = null, aiFeedback = "")
                            } else q
                        }
                    )
                } else board
            }
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.submitInBoardQuestionAnswer(boardId: String, questionId: String, studentAnswer: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val cleaned = studentAnswer.trim()
    if (cleaned.isEmpty()) return
    val st = _autonomousTutorState.value
    val question = st.classroomBoards
        .flatMap { it.questions }
        .firstOrNull { it.id == questionId } ?: return
    val lang = preferences.value.language
    val isAr = lang == AppLanguage.AR

    val localGrade = LessonPreparationEngine.evaluateObjectiveAnswerLocally(question, cleaned)
    if (localGrade != null) {
        val feedback = if (localGrade) {
            if (isAr) "أحسنت! إجابة صحيحة تماماً. ${question.explanation}"
            else "${com.example.core.uiLabel("Excellent! That is completely correct")}. ${question.explanation}"
        } else {
            if (isAr) "محاولة جيدة، لكن الإجابة الأدق هي: ${question.correctAnswer}. ${question.explanation}"
            else "${com.example.core.uiLabel("Good attempt! The accurate answer is")}: ${question.correctAnswer}. ${question.explanation}"
        }
        applyInBoardQuestionEvaluation(subjectId, questionId, cleaned, localGrade, feedback)
        return
    }

    // Open-ended question -> semantic evaluation via Gemini
    viewModelScope.launch {
        _autonomousTutorState.update { cur ->
            cur.copy(
                evaluatingQuestionIds = cur.evaluatingQuestionIds + questionId,
                tutorExpression = TutorExpression.THINKING
            )
        }
        try {
            val chunks = knowledge.chunks(subjectId).take(10)
            val (isCorrect, feedback) = aiService.autonomousTutorClient.evaluateInBoardQuestionAnswer(
                question = question,
                studentAnswer = cleaned,
                chunks = chunks,
                language = lang,
                selectedModel = preferences.value.selectedModel
            )
            applyInBoardQuestionEvaluation(subjectId, questionId, cleaned, isCorrect, feedback)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fallbackFeedback = if (isAr) {
                "الإجابة المرجعية: ${question.correctAnswer}. ${question.explanation}"
            } else {
                "${com.example.core.uiLabel("Reference answer")}: ${question.correctAnswer}. ${question.explanation}"
            }
            applyInBoardQuestionEvaluation(subjectId, questionId, cleaned, false, fallbackFeedback)
        } finally {
            _autonomousTutorState.update { cur ->
                cur.copy(evaluatingQuestionIds = cur.evaluatingQuestionIds - questionId)
            }
        }
    }
}

private fun StudySession.applyInBoardQuestionEvaluation(
    subjectId: String,
    questionId: String,
    studentAnswer: String,
    isCorrect: Boolean,
    feedback: String
) {
    _autonomousTutorState.update { st ->
        st.copy(
            classroomBoards = st.classroomBoards.map { board ->
                board.copy(
                    questions = board.questions.map { q ->
                        if (q.id == questionId) {
                            q.copy(
                                studentAnswer = studentAnswer,
                                isSubmitted = true,
                                isCorrect = isCorrect,
                                aiFeedback = feedback
                            )
                        } else q
                    }
                )
            },
            tutorExpression = if (isCorrect) TutorExpression.ENCOURAGING else TutorExpression.ANSWERING
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.updateInBoardQuizConfig(count: Int, difficulty: ExamDifficulty, ideaIndices: List<Int>) {
    _autonomousTutorState.update { st ->
        st.copy(
            inBoardQuiz = st.inBoardQuiz.copy(
                selectedQuestionCount = count.coerceIn(3, 15),
                selectedDifficulty = difficulty.name,
                selectedIdeaIndices = ideaIndices.toSet()
            )
        )
    }
}

internal fun StudySession.generateInBoardMultiQuiz() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val subject = resolveSubjectOrUnfiled(subjectId) ?: return
    val st = _autonomousTutorState.value
    if (st.inBoardQuiz.isGenerating) return

    viewModelScope.launch {
        val lang = preferences.value.language
        _autonomousTutorState.update { cur ->
            cur.copy(
                inBoardQuiz = cur.inBoardQuiz.copy(isGenerating = true, errorMessage = null, isCompleted = false),
                tutorExpression = TutorExpression.THINKING
            )
        }
        try {
            val allChunks = knowledge.chunks(subjectId)
            val topicChunks = st.activeTopic?.let { selectChunksForTopic(allChunks, it, null) } ?: allChunks.take(16)
            val effectivePlan = if (st.preparationPlan.mainIdeas.isNotEmpty()) {
                st.preparationPlan
            } else {
                LessonPreparationPlan(
                    topicId = st.activeTopicId.ifBlank { subjectId },
                    lessonTitle = st.activeTopic?.topicTitle ?: subject.title
                )
            }
            val quizCfg = st.inBoardQuiz
            val resolvedDifficulty = ExamDifficulty.entries.firstOrNull {
                it.name.equals(quizCfg.selectedDifficulty, ignoreCase = true)
            } ?: ExamDifficulty.MEDIUM
            val questions = aiService.autonomousTutorClient.generateInBoardMultiQuiz(
                subjectTitle = subject.title,
                plan = effectivePlan,
                ideaIndices = quizCfg.selectedIdeaIndices.toList(),
                questionCount = quizCfg.selectedQuestionCount,
                difficulty = resolvedDifficulty,
                chunks = topicChunks,
                language = lang,
                selectedModel = preferences.value.selectedModel
            )
            if (questions.isEmpty()) {
                throw IllegalStateException(
                    if (lang == AppLanguage.AR) "لم يتم توليد أسئلة اختبار صالحة."
                    else "${com.example.core.uiLabel("No valid quiz questions were generated", lang)}."
                )
            }
            _autonomousTutorState.update { cur ->
                cur.copy(
                    inBoardQuiz = cur.inBoardQuiz.copy(
                        questions = questions,
                        currentIndex = 0,
                        isCompleted = false,
                        isGenerating = false,
                        errorMessage = null
                    ),
                    tutorExpression = TutorExpression.QUESTIONING
                )
            }
            persistAutonomousSession(subjectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _autonomousTutorState.update { cur ->
                cur.copy(
                    inBoardQuiz = cur.inBoardQuiz.copy(
                        isGenerating = false,
                        errorMessage = formatDetailedError(
                            e,
                            fallbackAr = "تعذّر إنشاء الاختبار التفاعلي حالياً.",
                            fallbackEn = "Could not generate the interactive quiz."
                        )
                    )
                )
            }
        }
    }
}

internal fun StudySession.selectInBoardQuizQuestion(index: Int) {
    _autonomousTutorState.update { st ->
        val maxIdx = (st.inBoardQuiz.questions.size - 1).coerceAtLeast(0)
        st.copy(inBoardQuiz = st.inBoardQuiz.copy(currentIndex = index.coerceIn(0, maxIdx)))
    }
}

internal fun StudySession.revealInBoardQuizHint(questionId: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        st.copy(
            inBoardQuiz = st.inBoardQuiz.copy(
                questions = st.inBoardQuiz.questions.map { q ->
                    if (q.id == questionId) q.copy(hintRevealed = true) else q
                }
            )
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.submitInBoardQuizAnswer(questionId: String, studentAnswer: String) {
    val subjectId = _workspace.value.activeSubjectId ?: return
    val cleaned = studentAnswer.trim()
    if (cleaned.isEmpty()) return
    val st = _autonomousTutorState.value
    val question = st.inBoardQuiz.questions.firstOrNull { it.id == questionId } ?: return
    val lang = preferences.value.language
    val isAr = lang == AppLanguage.AR

    val localGrade = LessonPreparationEngine.evaluateObjectiveAnswerLocally(question, cleaned)
    if (localGrade != null) {
        val feedback = if (localGrade) {
            if (isAr) "إجابة ممتازة وصحيحة! ${question.explanation}"
            else "${com.example.core.uiLabel("Great job, that is correct")}! ${question.explanation}"
        } else {
            if (isAr) "الإجابة الصحيحة هي: ${question.correctAnswer}. ${question.explanation}"
            else "${com.example.core.uiLabel("Correct answer")}: ${question.correctAnswer}. ${question.explanation}"
        }
        applyQuizQuestionEvaluation(subjectId, questionId, cleaned, localGrade, feedback)
        return
    }

    viewModelScope.launch {
        _autonomousTutorState.update { cur ->
            cur.copy(evaluatingQuestionIds = cur.evaluatingQuestionIds + questionId)
        }
        try {
            val chunks = knowledge.chunks(subjectId).take(10)
            val (isCorrect, feedback) = aiService.autonomousTutorClient.evaluateInBoardQuestionAnswer(
                question = question,
                studentAnswer = cleaned,
                chunks = chunks,
                language = lang,
                selectedModel = preferences.value.selectedModel
            )
            applyQuizQuestionEvaluation(subjectId, questionId, cleaned, isCorrect, feedback)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            applyQuizQuestionEvaluation(subjectId, questionId, cleaned, false, question.explanation)
        } finally {
            _autonomousTutorState.update { cur ->
                cur.copy(evaluatingQuestionIds = cur.evaluatingQuestionIds - questionId)
            }
        }
    }
}

private fun StudySession.applyQuizQuestionEvaluation(
    subjectId: String,
    questionId: String,
    studentAnswer: String,
    isCorrect: Boolean,
    feedback: String
) {
    _autonomousTutorState.update { st ->
        st.copy(
            inBoardQuiz = st.inBoardQuiz.copy(
                questions = st.inBoardQuiz.questions.map { q ->
                    if (q.id == questionId) {
                        q.copy(
                            studentAnswer = studentAnswer,
                            isSubmitted = true,
                            isCorrect = isCorrect,
                            aiFeedback = feedback
                        )
                    } else q
                }
            ),
            tutorExpression = if (isCorrect) TutorExpression.ENCOURAGING else TutorExpression.ANSWERING
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.finishInBoardMultiQuiz() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        val weakTitles = st.inBoardQuiz.questions
            .filter { it.isSubmitted && it.isCorrect == false }
            .mapNotNull { q ->
                q.conceptTitle.ifBlank {
                    st.preparationPlan.mainIdeas.firstOrNull { it.ideaIndex == q.conceptIndex }?.title.orEmpty()
                }.takeIf { it.isNotBlank() }
            }
            .distinct()
        st.copy(
            inBoardQuiz = st.inBoardQuiz.copy(
                isCompleted = true,
                weakConceptsToReview = weakTitles
            )
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.resetInBoardMultiQuiz() {
    val subjectId = _workspace.value.activeSubjectId ?: return
    _autonomousTutorState.update { st ->
        st.copy(
            inBoardQuiz = st.inBoardQuiz.copy(
                questions = emptyList(),
                currentIndex = 0,
                pendingSelections = emptyMap(),
                isCompleted = false,
                errorMessage = null
            )
        )
    }
    viewModelScope.launch { persistAutonomousSession(subjectId) }
}

internal fun StudySession.selectPendingInBoardQuizOption(questionId: String, optionText: String) {
    _autonomousTutorState.update { st ->
        st.copy(
            inBoardQuiz = st.inBoardQuiz.copy(
                pendingSelections = st.inBoardQuiz.pendingSelections + (questionId to optionText)
            )
        )
    }
}

internal fun StudySession.retestWeakInBoardQuizIdeas() {
    val st = _autonomousTutorState.value
    val weakIndices = st.inBoardQuiz.questions
        .filter { it.isSubmitted && it.isCorrect == false }
        .map { it.conceptIndex }
        .toSet()
        .ifEmpty { st.inBoardQuiz.selectedIdeaIndices }
    _autonomousTutorState.update { cur ->
        cur.copy(
            inBoardQuiz = cur.inBoardQuiz.copy(
                selectedIdeaIndices = weakIndices,
                pendingSelections = emptyMap(),
                isCompleted = false,
                errorMessage = null
            )
        )
    }
    generateInBoardMultiQuiz()
}
