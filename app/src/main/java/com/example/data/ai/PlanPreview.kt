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
        var counted = false
        source.collect { chunk ->
            if (!counted) {
                counted = true
                record(owner)
            }
            emit(chunk)
        }
    }
}
