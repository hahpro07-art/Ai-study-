package com.example.domain.pdf

import android.util.Log
import com.example.BuildConfig

enum class PdfNavigationReason {
    DOCUMENT_OPEN,
    EXPLICIT_BUTTON,
    EXPLICIT_THUMBNAIL,
    EXPLICIT_SEARCH_OR_ANCHOR,
    EXPLICIT_AI_SYNC,
    USER_PASSIVE_SCROLL,
    LAYOUT_RESIZE_ANCHOR
}

data class PdfNavigationSnapshot(
    val documentId: String = "",
    val authoritativePage: Int = 1,
    val pageCount: Int = 1,
    val sequenceToken: Long = 0L,
    val pendingProgrammaticToken: Long = 0L,
    val lastReason: PdfNavigationReason = PdfNavigationReason.DOCUMENT_OPEN
)

/**
 * Deterministic Single-Source-of-Truth state machine for PDF page navigation.
 *
 * Eliminates race conditions and page jumping/reversion caused by:
 * - Stale `LazyColumn` scroll emissions arriving after a newer explicit jump (Prev/Next,
 *   thumbnail tap, search result, or AI source anchor).
 * - Rapid A -> B -> C page transitions where intermediate scroll settles late.
 * - Viewport width/height shifts during split-screen resizing, AI panel open/close,
 *   orientation change, or stylus activation/deactivation.
 */
class PdfNavigationStateController {
    private var snapshot: PdfNavigationSnapshot = PdfNavigationSnapshot()
    private var stabilityLockUntilMs: Long = 0L
    private var activeStylusStrokeLock: Boolean = false
    private var activeResizeLock: Boolean = false

    fun currentSnapshot(): PdfNavigationSnapshot = snapshot

    val authoritativePage: Int
        get() = snapshot.authoritativePage

    val sequenceToken: Long
        get() = snapshot.sequenceToken

    val pendingProgrammaticToken: Long
        get() = snapshot.pendingProgrammaticToken

    /**
     * Resets/initializes navigation state when opening a PDF document (or updating pageCount).
     */
    fun onDocumentOpened(
        documentId: String,
        initialPage: Int,
        pageCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ): PdfNavigationSnapshot {
        val safeCount = pageCount.coerceAtLeast(1)
        val safePage = initialPage.coerceIn(1, safeCount)
        val nextToken = snapshot.sequenceToken + 1L
        snapshot = PdfNavigationSnapshot(
            documentId = documentId,
            authoritativePage = safePage,
            pageCount = safeCount,
            sequenceToken = nextToken,
            pendingProgrammaticToken = nextToken,
            lastReason = PdfNavigationReason.DOCUMENT_OPEN
        )
        stabilityLockUntilMs = nowMs + EXPLICIT_NAV_GUARD_MS
        trace("open doc=$documentId page=$safePage/$safeCount token=$nextToken")
        return snapshot
    }

    /**
     * Records an explicit user/system navigation command (Prev/Next, thumbnail, anchor, jump).
     * Advances the monotonic [sequenceToken] so any older passive scroll callback is rejected.
     */
    fun requestExplicitNavigation(
        documentId: String,
        targetPage: Int,
        pageCount: Int = snapshot.pageCount,
        reason: PdfNavigationReason = PdfNavigationReason.EXPLICIT_BUTTON,
        nowMs: Long = System.currentTimeMillis()
    ): PdfNavigationSnapshot {
        val safeCount = pageCount.coerceAtLeast(1)
        val clamped = targetPage.coerceIn(1, safeCount)
        val nextToken = snapshot.sequenceToken + 1L
        snapshot = PdfNavigationSnapshot(
            documentId = documentId.ifBlank { snapshot.documentId },
            authoritativePage = clamped,
            pageCount = safeCount,
            sequenceToken = nextToken,
            pendingProgrammaticToken = nextToken,
            lastReason = reason
        )
        stabilityLockUntilMs = nowMs + EXPLICIT_NAV_GUARD_MS
        trace("explicit doc=${snapshot.documentId} -> page=$clamped reason=$reason token=$nextToken")
        return snapshot
    }

    /**
     * Confirms that a programmatic scroll to [settledToken] has finished in the UI.
     * Ignores stale confirmations if a newer navigation token was issued in the meantime.
     */
    fun confirmProgrammaticSettled(
        settledToken: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (settledToken != snapshot.pendingProgrammaticToken) {
            trace("ignore stale settle token=$settledToken expected=${snapshot.pendingProgrammaticToken}")
            return false
        }
        snapshot = snapshot.copy(pendingProgrammaticToken = 0L)
        // Brief post-settle cooldown prevents immediate LazyColumn bounce-back emission
        stabilityLockUntilMs = maxOf(stabilityLockUntilMs, nowMs + POST_SETTLE_COOLDOWN_MS)
        trace("settled token=$settledToken page=${snapshot.authoritativePage}")
        return true
    }

    /**
     * Locks passive scroll feedback during transient layout changes (split-screen resize,
     * AI panel toggle, orientation change, pinch zoom).
     */
    fun lockForLayoutChange(
        durationMs: Long = LAYOUT_RESIZE_LOCK_MS,
        nowMs: Long = System.currentTimeMillis()
    ) {
        stabilityLockUntilMs = maxOf(stabilityLockUntilMs, nowMs + durationMs.coerceAtLeast(120L))
        trace("layout lock until +${durationMs}ms keeping page=${snapshot.authoritativePage}")
    }

    fun setResizeInProgress(resizing: Boolean, nowMs: Long = System.currentTimeMillis()) {
        activeResizeLock = resizing
        if (!resizing) {
            stabilityLockUntilMs = maxOf(stabilityLockUntilMs, nowMs + LAYOUT_RESIZE_LOCK_MS)
        }
    }

    fun setStylusWritingActive(writing: Boolean, nowMs: Long = System.currentTimeMillis()) {
        activeStylusStrokeLock = writing
        if (!writing) {
            stabilityLockUntilMs = maxOf(stabilityLockUntilMs, nowMs + POST_STYLUS_LOCK_MS)
        }
    }

    /**
     * Evaluates a passive viewport scroll event reported by `LazyColumn`.
     * Returns the accepted new page number ONLY if:
     * 1. [documentId] matches the active document,
     * 2. [observedToken] matches the current [sequenceToken] (rejecting stale async scroll callbacks),
     * 3. No programmatic navigation, layout resize, or active stylus writing lock is active.
     */
    fun onPassiveScrollCandidate(
        documentId: String,
        candidatePage: Int,
        observedToken: Long = snapshot.sequenceToken,
        nowMs: Long = System.currentTimeMillis()
    ): Int? {
        if (documentId.isNotBlank() && snapshot.documentId.isNotBlank() && documentId != snapshot.documentId) {
            trace("reject scroll wrong doc=$documentId active=${snapshot.documentId}")
            return null
        }
        if (observedToken != snapshot.sequenceToken) {
            trace("reject stale scroll token=$observedToken current=${snapshot.sequenceToken} candidate=$candidatePage")
            return null
        }
        if (snapshot.pendingProgrammaticToken != 0L) {
            trace("reject scroll during pending programmatic token=${snapshot.pendingProgrammaticToken} candidate=$candidatePage")
            return null
        }
        if (activeResizeLock || activeStylusStrokeLock || nowMs < stabilityLockUntilMs) {
            trace("reject scroll during lock resize=$activeResizeLock stylus=$activeStylusStrokeLock candidate=$candidatePage")
            return null
        }

        val clamped = candidatePage.coerceIn(1, snapshot.pageCount.coerceAtLeast(1))
        if (clamped == snapshot.authoritativePage) return null

        snapshot = snapshot.copy(
            authoritativePage = clamped,
            lastReason = PdfNavigationReason.USER_PASSIVE_SCROLL
        )
        trace("accept passive scroll page=$clamped token=${snapshot.sequenceToken}")
        return clamped
    }

    /**
     * Checks whether a delayed persistence/AI sync task captured at [capturedToken] & [capturedDocId]
     * is still current and allowed to update settled page state.
     */
    fun isAsyncSyncStillValid(
        capturedDocId: String,
        capturedPage: Int,
        capturedToken: Long
    ): Boolean {
        return capturedDocId == snapshot.documentId &&
            capturedPage == snapshot.authoritativePage &&
            capturedToken == snapshot.sequenceToken
    }

    private fun trace(message: String) {
        if (BuildConfig.DEBUG) {
            runCatching { Log.d(TAG, message) }
        }
    }

    companion object {
        private const val TAG = "PdfNavState"
        const val EXPLICIT_NAV_GUARD_MS = 320L
        const val POST_SETTLE_COOLDOWN_MS = 180L
        const val LAYOUT_RESIZE_LOCK_MS = 380L
        const val POST_STYLUS_LOCK_MS = 220L
    }
}
