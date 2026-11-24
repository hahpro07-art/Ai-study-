package com.example.domain.tutor

import com.example.data.ai.AnswerEvaluationVerdict
import com.example.data.ai.AutonomousTeachingState
import com.example.data.ai.AutonomousTutorTurn
import com.example.data.ai.TutorPedagogicalAction

enum class PostPresentationDecision {
    PAUSE_OR_IDLE,
    START_LISTENING_FOR_ANSWER,
    AUTO_ADVANCE_NEXT_STEP,
    COMPLETE_TOPIC
}

data class PostTurnProgression(
    val nextTeachingState: AutonomousTeachingState,
    val completedObjectives: List<String>,
    val remainingObjectives: List<String>,
    val updatedReteachAttempts: Map<String, Int>,
    val isTopicCompleted: Boolean,
    val shouldForceAdvanceNextReteach: Boolean
)

/**
 * Pure, deterministic state machine governing the Autonomous University Professor's
 * teaching loop, anti-infinite-loop reteach cap, objective completion tracking, and
 * Autopilot continuation decisions.
 */
object AutonomousTeachingStateMachine {

    const val MAX_RETEACH_ATTEMPTS = 2

    fun decideAfterPresentation(
        isLessonPaused: Boolean,
        isGeneratingTurn: Boolean,
        isAutopilotEnabled: Boolean,
        checkpointQuestion: String,
        isTopicCompleted: Boolean,
        hasActiveInterrupt: Boolean
    ): PostPresentationDecision {
        if (isLessonPaused || isGeneratingTurn) {
            return PostPresentationDecision.PAUSE_OR_IDLE
        }
        if (hasActiveInterrupt) {
            // After answering a student interrupt, stay ready so student can ask follow-up or resume
            return PostPresentationDecision.PAUSE_OR_IDLE
        }
        if (checkpointQuestion.isNotBlank()) {
            return PostPresentationDecision.START_LISTENING_FOR_ANSWER
        }
        if (isTopicCompleted) {
            return PostPresentationDecision.COMPLETE_TOPIC
        }
        return if (isAutopilotEnabled) {
            PostPresentationDecision.AUTO_ADVANCE_NEXT_STEP
        } else {
            PostPresentationDecision.PAUSE_OR_IDLE
        }
    }

    fun computePostTurnProgression(
        allTopicObjectives: List<String>,
        priorCompletedObjectives: List<String>,
        priorReteachAttempts: Map<String, Int>,
        turn: AutonomousTutorTurn,
        hadStudentAnswer: Boolean
    ): PostTurnProgression {
        val conceptKey = (turn.weakConceptDetected.ifBlank { turn.currentSubConcept }).trim().lowercase()
        val nextReteachMap = priorReteachAttempts.toMutableMap()

        val evalVerdict = turn.answerEvaluation?.verdict ?: AnswerEvaluationVerdict.NONE
        val isWeakOrReteach = turn.action == TutorPedagogicalAction.RETEACH_ALT_STYLE ||
            turn.weakConceptDetected.isNotBlank() ||
            evalVerdict == AnswerEvaluationVerdict.INCORRECT ||
            evalVerdict == AnswerEvaluationVerdict.UNCLEAR

        if (isWeakOrReteach && conceptKey.isNotBlank()) {
            val currentCount = nextReteachMap[conceptKey] ?: 0
            nextReteachMap[conceptKey] = (currentCount + 1).coerceAtMost(MAX_RETEACH_ATTEMPTS + 1)
        } else if (evalVerdict == AnswerEvaluationVerdict.CORRECT && conceptKey.isNotBlank()) {
            nextReteachMap.remove(conceptKey)
        }

        // Merge newly covered objectives accurately without duplicates; never mark weak concept mastered during reteach
        val mergedCompleted = priorCompletedObjectives.toMutableList()
        if (!isWeakOrReteach) {
            turn.coveredObjectives.forEach { rawObj ->
                val cleaned = rawObj.trim()
                if (cleaned.isNotEmpty() && mergedCompleted.none { it.equals(cleaned, ignoreCase = true) }) {
                    // Match against canonical topic objectives if fuzzy match exists
                    val canonical = allTopicObjectives.firstOrNull {
                        it.equals(cleaned, ignoreCase = true) ||
                            it.contains(cleaned, ignoreCase = true) ||
                            cleaned.contains(it, ignoreCase = true)
                    } ?: cleaned
                    if (mergedCompleted.none { it.equals(canonical, ignoreCase = true) }) {
                        mergedCompleted.add(canonical)
                    }
                }
            }
        }

        val remaining = allTopicObjectives.filter { obj ->
            mergedCompleted.none { done ->
                done.equals(obj, ignoreCase = true) ||
                    done.contains(obj, ignoreCase = true) ||
                    obj.contains(done, ignoreCase = true)
            }
        }

        val isCompleted = !isWeakOrReteach && (
            turn.action == TutorPedagogicalAction.COMPLETE_TOPIC ||
                (allTopicObjectives.isNotEmpty() && remaining.isEmpty())
            )

        val nextState = when {
            isCompleted -> AutonomousTeachingState.COMPLETING
            isWeakOrReteach -> AutonomousTeachingState.RETEACHING
            hadStudentAnswer && turn.answerEvaluation?.isEvaluated == true -> AutonomousTeachingState.PRESENTING
            else -> AutonomousTeachingState.PRESENTING
        }

        val currentReteachCount = if (conceptKey.isNotBlank()) (nextReteachMap[conceptKey] ?: 0) else 0
        val forceAdvance = currentReteachCount >= MAX_RETEACH_ATTEMPTS

        return PostTurnProgression(
            nextTeachingState = nextState,
            completedObjectives = mergedCompleted,
            remainingObjectives = if (isCompleted) emptyList() else remaining,
            updatedReteachAttempts = nextReteachMap,
            isTopicCompleted = isCompleted,
            shouldForceAdvanceNextReteach = forceAdvance
        )
    }
}
