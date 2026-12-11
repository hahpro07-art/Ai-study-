package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlin.math.roundToInt

/**
 * Independent persisted reading position for a single PDF document.
 *
 * Stored locally in Room (`pdf_reading_positions`) so every PDF file restores its own
 * exact page, vertical scroll offset, zoom scale, and horizontal pan completely offline
 * across app restarts, device reboots, and document switches.
 *
 * Deliberately NOT attached via CASCADE to content re-indexing tables so re-indexing or
 * OCR updates NEVER wipe the student's reading position unless the PDF itself is deleted.
 */
@Entity(
    tableName = "pdf_reading_positions",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["lastReadAtMillis"])
    ]
)
data class PdfReadingPositionEntity(
    @PrimaryKey val documentId: String,
    val subjectId: String,
    val pageNumber: Int = 1, // 1-based authoritative page
    val visiblePageNumber: Int = 1, // 1-based dominant visible page on exit
    val scrollOffsetPx: Int = 0, // vertical LazyColumn scroll offset inside the page
    val scrollOffsetFraction: Float = 0f, // normalized [0f..1f] vertical scroll within the page
    val zoomScale: Float = 1f,
    val panOffsetX: Float = 0f,
    val panOffsetY: Float = 0f,
    val lastReadAtMillis: Long = System.currentTimeMillis()
)

/**
 * Independent persisted navigation & scroll state for the Knowledge Base list/tabs.
 *
 * Keyed by [scopeKey] (`"kb::<subjectId>::<documentId>"` or `"kb::<subjectId>::ALL"`)
 * so each subject and per-file Knowledge Base independently restores:
 * - active sub-tab (`MAP`, `CONNECTED_IDEAS`, `COVERAGE`, `SUMMARY`),
 * - Knowledge Base logical page number (`listPageNumber`, 1-based),
 * - exact list scroll position (`firstVisibleItemIndex`, `firstVisibleItemScrollOffset`),
 * - last opened topic & explanation IDs,
 * - zoom scale if applied.
 */
@Entity(
    tableName = "kb_reading_positions",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["documentId"]),
        Index(value = ["lastReadAtMillis"])
    ]
)
data class KnowledgeBasePositionEntity(
    @PrimaryKey val scopeKey: String,
    val subjectId: String,
    val documentId: String = "",
    val subTabKey: String = "MAP",
    val listPageNumber: Int = 1,
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
    val lastOpenedTopicId: String = "",
    val lastOpenedExplanationId: String = "",
    val zoomScale: Float = 1f,
    val lastReadAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        fun buildScopeKey(subjectId: String, documentId: String? = null): String {
            val cleanDoc = documentId?.trim().orEmpty()
            return if (cleanDoc.isBlank()) {
                "kb::${subjectId.trim()}::ALL"
            } else {
                "kb::${subjectId.trim()}::$cleanDoc"
            }
        }
    }
}

/**
 * Independent persisted reading position inside a specific Knowledge Base Topic / Explanation.
 *
 * Keyed by [topicKey] so every topic across every document maintains its own exact scroll index,
 * pixel offset, normalized progress fraction, section anchor, and zoom level independently.
 */
@Entity(
    tableName = "topic_reading_positions",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["documentId"]),
        Index(value = ["topicId"]),
        Index(value = ["explanationId"]),
        Index(value = ["lastReadAtMillis"])
    ]
)
data class TopicReadingPositionEntity(
    @PrimaryKey val topicKey: String,
    val subjectId: String,
    val documentId: String,
    val topicId: String,
    val explanationId: String,
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
    val scrollProgressFraction: Float = 0f,
    val sectionId: String = "",
    val sectionTitle: String = "",
    val sectionIndex: Int = 0,
    val zoomScale: Float = 1f,
    val lastReadAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        fun buildTopicKey(
            documentId: String,
            topicId: String,
            explanationId: String = ""
        ): String {
            val cleanDoc = documentId.trim()
            val cleanTopic = topicId.trim()
            val cleanExp = explanationId.trim()
            return when {
                cleanTopic.isNotBlank() -> "topic::$cleanDoc::$cleanTopic"
                cleanExp.isNotBlank() -> "exp::$cleanExp"
                else -> "topic::$cleanDoc::default"
            }
        }
    }
}

/**
 * Pure-Kotlin validation & safe clamping rules for reading positions.
 * Guarantees that document page count changes, PDF re-indexing, screen resizes,
 * or corrupted values NEVER cause out-of-bounds crashes or invalid zoom/scroll states.
 */
object ReadingPositionValidator {
    const val MIN_ZOOM = 1.0f
    const val MAX_ZOOM = 4.0f
    const val KB_ITEMS_PER_LOGICAL_PAGE = 5

    fun clampPdfPosition(
        position: PdfReadingPositionEntity,
        currentPageCount: Int
    ): PdfReadingPositionEntity {
        val safeTotal = currentPageCount.coerceAtLeast(1)
        val rawPage = position.pageNumber.coerceAtLeast(1)
        val pageOverflowed = rawPage > safeTotal
        val safePage = rawPage.coerceIn(1, safeTotal)
        val safeVisiblePage = position.visiblePageNumber.coerceIn(1, safeTotal)
        val safeZoom = if (position.zoomScale.isFinite()) {
            position.zoomScale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        } else {
            1.0f
        }
        val safePanX = if (position.panOffsetX.isFinite() && safeZoom > 1.005f) position.panOffsetX else 0f
        val safePanY = if (position.panOffsetY.isFinite() && safeZoom > 1.005f) position.panOffsetY else 0f
        val safeScrollPx = if (pageOverflowed) 0 else position.scrollOffsetPx.coerceAtLeast(0)
        val safeFraction = if (pageOverflowed || !position.scrollOffsetFraction.isFinite()) {
            0f
        } else {
            position.scrollOffsetFraction.coerceIn(0f, 1f)
        }
        return position.copy(
            pageNumber = safePage,
            visiblePageNumber = safeVisiblePage,
            scrollOffsetPx = safeScrollPx,
            scrollOffsetFraction = safeFraction,
            zoomScale = safeZoom,
            panOffsetX = safePanX,
            panOffsetY = safePanY
        )
    }

    /**
     * Resolves the best vertical pixel scroll offset for a restored PDF page once the page's
     * rendered height at the target zoom is known. Prefers [scrollOffsetFraction] when available
     * (so orientation/split-screen resizes keep the same paragraph in view) and falls back to
     * [scrollOffsetPx].
     */
    fun resolveVerticalScrollOffsetPx(
        saved: PdfReadingPositionEntity,
        zoomedPageHeightPx: Float
    ): Int {
        if (zoomedPageHeightPx <= 1f) return saved.scrollOffsetPx.coerceAtLeast(0)
        val maxOffset = (zoomedPageHeightPx * 0.94f).roundToInt().coerceAtLeast(0)
        val fromFraction = if (saved.scrollOffsetFraction > 0.001f && saved.scrollOffsetFraction.isFinite()) {
            (saved.scrollOffsetFraction.coerceIn(0f, 0.95f) * zoomedPageHeightPx).roundToInt()
        } else {
            -1
        }
        return when {
            fromFraction > 0 -> fromFraction.coerceIn(0, maxOffset)
            saved.scrollOffsetPx > 0 -> saved.scrollOffsetPx.coerceIn(0, maxOffset)
            else -> 0
        }
    }

    fun clampKbPosition(
        position: KnowledgeBasePositionEntity,
        totalItemsCount: Int
    ): KnowledgeBasePositionEntity {
        val maxIndex = (totalItemsCount - 1).coerceAtLeast(0)
        val safeIdx = position.firstVisibleItemIndex.coerceIn(0, maxIndex)
        val safeOffset = if (safeIdx == position.firstVisibleItemIndex) {
            position.firstVisibleItemScrollOffset.coerceAtLeast(0)
        } else {
            0
        }
        val safeZoom = if (position.zoomScale.isFinite()) {
            position.zoomScale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        } else {
            1.0f
        }
        return position.copy(
            listPageNumber = position.listPageNumber.coerceAtLeast(1),
            firstVisibleItemIndex = safeIdx,
            firstVisibleItemScrollOffset = safeOffset,
            zoomScale = safeZoom
        )
    }

    fun computeKbLogicalPage(firstVisibleItemIndex: Int, itemsPerPage: Int = KB_ITEMS_PER_LOGICAL_PAGE): Int {
        val step = itemsPerPage.coerceAtLeast(1)
        return (firstVisibleItemIndex.coerceAtLeast(0) / step) + 1
    }

    fun clampTopicPosition(
        position: TopicReadingPositionEntity,
        totalItemsCount: Int
    ): TopicReadingPositionEntity {
        val maxIndex = (totalItemsCount - 1).coerceAtLeast(0)
        val safeIdx = position.firstVisibleItemIndex.coerceIn(0, maxIndex)
        val safeOffset = if (safeIdx == position.firstVisibleItemIndex) {
            position.firstVisibleItemScrollOffset.coerceAtLeast(0)
        } else {
            0
        }
        val safeFrac = if (position.scrollProgressFraction.isFinite()) {
            position.scrollProgressFraction.coerceIn(0f, 1f)
        } else {
            0f
        }
        val safeZoom = if (position.zoomScale.isFinite()) {
            position.zoomScale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        } else {
            1.0f
        }
        return position.copy(
            firstVisibleItemIndex = safeIdx,
            firstVisibleItemScrollOffset = safeOffset,
            scrollProgressFraction = safeFrac,
            sectionIndex = position.sectionIndex.coerceAtLeast(0),
            zoomScale = safeZoom
        )
    }
}

/**
 * Race-condition guard preventing premature saving of default positions (e.g., page 1 / offset 0)
 * while an asynchronous reading position restore is still waiting for PDF Renderer dimensions
 * or LazyColumn layout, and preventing stale restores from applying after fast file/topic switching.
 */
class ReadingPositionRestoreGuard {
    private var activeTargetKey: String = ""
    private var restoreGeneration: Long = 0L
    private var restoreInProgress: Boolean = false
    private var restoreCompletedForKey: String = ""
    private var lastRestoreCompletedAtMs: Long = 0L

    @Synchronized
    fun beginRestore(targetKey: String): Long {
        activeTargetKey = targetKey
        restoreGeneration += 1L
        restoreInProgress = true
        return restoreGeneration
    }

    @Synchronized
    fun isGenerationCurrent(targetKey: String, generation: Long): Boolean {
        return activeTargetKey == targetKey && restoreGeneration == generation
    }

    @Synchronized
    fun markRestoreCompleted(
        targetKey: String,
        generation: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isGenerationCurrent(targetKey, generation)) return false
        restoreInProgress = false
        restoreCompletedForKey = targetKey
        lastRestoreCompletedAtMs = nowMs
        return true
    }

    /**
     * Returns true ONLY if saving a user scroll/zoom update for [targetKey] is safe:
     * - [targetKey] matches the currently active target,
     * - no restore is currently in flight,
     * - restore for [targetKey] has finished and settled past the brief post-restore echo window.
     */
    @Synchronized
    fun canPersistUpdate(
        targetKey: String,
        nowMs: Long = System.currentTimeMillis(),
        postRestoreSettleMs: Long = 160L
    ): Boolean {
        if (targetKey.isBlank() || targetKey != activeTargetKey) return false
        if (restoreInProgress) return false
        if (restoreCompletedForKey != targetKey) return false
        return (nowMs - lastRestoreCompletedAtMs) >= postRestoreSettleMs
    }

    @Synchronized
    fun isRestoring(targetKey: String): Boolean =
        restoreInProgress && activeTargetKey == targetKey

    @Synchronized
    fun reset() {
        activeTargetKey = ""
        restoreInProgress = false
        restoreCompletedForKey = ""
        lastRestoreCompletedAtMs = 0L
    }
}
