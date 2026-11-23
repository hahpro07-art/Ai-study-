package com.example.domain.study

import kotlin.math.max
import kotlin.math.roundToInt

enum class RecallQuality(val score: Int) {
    AGAIN(1),
    HARD(3),
    GOOD(4),
    EASY(5)
}

data class Sm2Result(
    val easeFactor: Float,
    val intervalDays: Int,
    val repetitions: Int,
    val nextReviewAtMillis: Long,
    val mastered: Boolean
)

/**
 * Standard SM-2 Spaced Repetition Scheduler for Flashcards.
 * Calculates optimal next review dates based on student recall quality.
 */
object Sm2Scheduler {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun schedule(
        currentEaseFactor: Float,
        currentIntervalDays: Int,
        currentRepetitions: Int,
        quality: RecallQuality,
        nowMillis: Long = System.currentTimeMillis()
    ): Sm2Result {
        val q = quality.score
        val oldEf = currentEaseFactor.coerceIn(1.3f, 3.0f)

        val newEf = max(
            1.3f,
            oldEf + (0.1f - (5 - q) * (0.08f + (5 - q) * 0.02f))
        )

        val (newReps, newIntervalDays) = if (q < 3) {
            0 to 0 // Review again right away / today
        } else {
            val reps = currentRepetitions + 1
            val baseInterval = when (reps) {
                1 -> if (quality == RecallQuality.EASY) 3 else 1
                2 -> if (quality == RecallQuality.HARD) 3 else if (quality == RecallQuality.EASY) 7 else 6
                else -> {
                    val mult = when (quality) {
                        RecallQuality.HARD -> 1.2f
                        RecallQuality.EASY -> newEf * 1.3f
                        else -> newEf
                    }
                    (currentIntervalDays.coerceAtLeast(1) * mult).roundToInt().coerceAtLeast(1)
                }
            }
            reps to baseInterval.coerceAtMost(180)
        }

        val nextReviewAt = if (newIntervalDays == 0) {
            nowMillis + 10L * 60L * 1000L // Due again in 10 minutes
        } else {
            nowMillis + newIntervalDays.toLong() * DAY_MS
        }

        return Sm2Result(
            easeFactor = newEf,
            intervalDays = newIntervalDays,
            repetitions = newReps,
            nextReviewAtMillis = nextReviewAt,
            mastered = newReps >= 2 && newIntervalDays >= 4
        )
    }

    fun isDue(nextReviewAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return nextReviewAtMillis <= nowMillis
    }
}

