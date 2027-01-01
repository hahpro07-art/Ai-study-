package com.example.data.ai

import android.content.Context
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class PreviewBudget(
    val dailyRequests: Long = 0,
    val freeUsers: Long = 0,
    val plusUsers: Long = 0,
    val proUsers: Long = 0
) {
    private val weight = freeUsers + 3 * plusUsers + 6 * proUsers
    val configured get() = dailyRequests in 1..1_000_000_000L && weight > 0 &&
        listOf(freeUsers, plusUsers, proUsers).all { it in 0..100_000_000L }
    fun limit(plan: String): Long {
        val base = if (configured) dailyRequests * 9 / 10 / weight else 20L
        return base * when (plan) { "plus" -> 3; "pro" -> 6; else -> 1 }
    }
    fun percent(used: Long, plan: String): Int {
        val cap = limit(plan)
        if (cap == 0L) return if (used > 0) 100 else 0
        return (100 * used.coerceIn(0, cap) / cap).toInt()
    }
}

// Observation only. This counter cannot grant entitlements or prevent a request.
internal object PlanPreview {
    fun day(now: Date = Date()) = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("America/Los_Angeles")
    }.format(now)
    fun prefs(context: Context) = context.getSharedPreferences("knowra_plan_preview", Context.MODE_PRIVATE)
    fun db(context: Context) = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

    private fun account() = runCatching {
        FirebaseApp.getInstance().applicationContext to FirebaseAuth.getInstance().currentUser?.uid
    }.getOrNull()

    @Synchronized private fun record(owner: Pair<Context, String?>?) {
        if (owner == null) return
        runCatching {
            val (context, uid) = owner
            val today = day()
            val key = uid ?: "local_guest"
            val local = prefs(context)
            val previous = if (local.getString("date:$key", "") == today) local.getLong("used:$key", 0) else 0
            local.edit().putString("date:$key", today).putLong("used:$key", previous + 1).apply()
            if (uid != null && FirebaseAuth.getInstance().currentUser?.uid == uid &&
                local.getBoolean("sync:$uid", false)) {
                db(context).collection("previewUsage").document(uid).collection("days").document(today)
                    .set(mapOf("used" to FieldValue.increment(1L), "day" to today))
                    .addOnFailureListener { local.edit().putBoolean("sync:$uid", false).apply() }
            }
        }
    }

    suspend fun <T> request(call: suspend () -> T): T {
        val owner = account()
        return call().also { record(owner) }
    }

    fun <T> stream(source: Flow<T>): Flow<T> = flow {
        val owner = account()
        var receivedChunk = false
        source.collect { chunk ->
            emit(chunk)
            receivedChunk = true
        }
        if (receivedChunk) record(owner)
    }
}

// Device estimate only. Neither the clock nor local usage can grant subscription rights.
// Nano-USD avoids rounding every short request up to a whole internal credit.
internal object ProUsage {
    const val CREDIT = 10_000L
    const val MONTH = 360_000L * CREDIT
    private const val LEGACY_MONTH = 240_000L * CREDIT
    const val SIX_HOUR_MS = 21_600_000L
    const val DAY_MS = 86_400_000L

    // Standard Gemini API text/image/video rates. Audio generation and images are separate products.
    fun cost(event: AiUsageEvent): Long {
        if (event.transport != "FIREBASE_SDK" || event.status != "SUCCESS" || !event.usageMetadataAvailable ||
            event.usedCache || event.reusedPreviousResult || event.apiRequestCount <= 0) return 0
        val prompt = event.promptTokens.coerceAtLeast(0).toLong()
        val cached = event.cachedContentTokens.toLong().coerceIn(0, prompt)
        val output = event.outputTokens.coerceAtLeast(0).toLong() + event.thoughtsTokens.coerceAtLeast(0)
        return when (event.modelId.removePrefix("models/")) {
            "gemini-3.1-flash-lite" -> (prompt - cached) * 250 + cached * 25 + output * 1500
            "gemini-3.5-flash-lite" -> (prompt - cached) * 300 + cached * 30 + output * 2500
            else -> 0
        }
    }

    data class Window(val start: Long, val end: Long, val previousStart: Long)

    // Align annual and monthly terms to Play's expiry day in UTC, including short months.
    fun window(expiry: Long, now: Long): Window? {
        if (expiry <= now || expiry - now > 370 * DAY_MS) return null
        fun before(months: Int) = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = expiry
            add(java.util.Calendar.MONTH, -months)
        }.timeInMillis
        var n = 1
        while (before(n) > now) n++
        return Window(before(n), before(n - 1), before(n + 1))
    }

    data class Meter(val unlocked: Long, val total: Long, val used: Long) {
        fun percent(limit: Long) = (used.coerceIn(0, limit) * 100 / limit).toInt()
    }

    fun meter(elapsedMs: Long, used: Long, previousBaseRemaining: Long, periodMs: Long): Meter {
        val elapsed = elapsedMs.coerceAtLeast(0L)
        val day = elapsed / DAY_MS
        val slot = elapsed / SIX_HOUR_MS
        val carry = previousBaseRemaining.coerceIn(0, MONTH) * 35 / 100
        val released = if (elapsed >= periodMs - SIX_HOUR_MS) MONTH else
            minOf((slot + 1) * 3_000L * CREDIT, (day + 1) * 12_000L * CREDIT,
                (day / 7 + 1) * 84_000L * CREDIT, MONTH)
        return Meter(released + carry, MONTH + carry, used)
    }

    @Synchronized
    fun read(context: Context, uid: String, expiry: Long, now: Long): Meter? {
        val window = window(expiry, now) ?: return null
        val prefs = PlanPreview.prefs(context)
        val key = "pro:$uid:"
        val oldEnd = prefs.getLong(key + "end", 0)
        if (oldEnd != window.end) {
            if (oldEnd > window.end) return null
            val previous = if (oldEnd == window.start && prefs.getLong(key + "since", 0) <= window.previousStart + DAY_MS) {
                // Spend the expiring balance first. Never carry the same bonus twice.
                val oldBase = prefs.getLong(key + "base", LEGACY_MONTH)
                oldBase - (prefs.getLong(key + "used", 0) - prefs.getLong(key + "bonus", 0)).coerceIn(0, oldBase)
            } else 0L
            prefs.edit().putLong(key + "end", window.end).putLong(key + "since", now)
                .putLong(key + "previous", previous).putLong(key + "bonus", previous * 35 / 100)
                .putLong(key + "used", 0).putLong(key + "base", MONTH).apply()
        } else if (prefs.getLong(key + "base", LEGACY_MONTH) != MONTH) {
            prefs.edit().putLong(key + "base", MONTH).apply()
        }
        return meter(now - window.start, prefs.getLong(key + "used", 0),
            prefs.getLong(key + "previous", 0), window.end - window.start)
    }

    @Synchronized
    fun record(context: Context, uid: String, event: AiUsageEvent) {
        val amount = cost(event)
        if (amount <= 0 || uid == "local_guest") return
        val prefs = PlanPreview.prefs(context)
        val key = "pro:$uid:"
        if (prefs.getLong(key + "end", 0) <= System.currentTimeMillis()) return
        prefs.edit().putLong(key + "used", prefs.getLong(key + "used", 0) + amount).apply()
    }
}
