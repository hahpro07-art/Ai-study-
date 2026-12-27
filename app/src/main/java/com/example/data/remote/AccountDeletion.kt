package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.data.backup.BackupScheduler
import com.example.data.backup.ScholarAIBackupManager
import com.example.data.local.StudyLocalDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Coordinates 7-day scheduled account deletion across WorkManager, Google Drive backups,
 * Firestore user subcollections, optional local device data erasure, and Firebase Auth.
 */
object AccountDeletion {
    private const val TAG = "KNOWRA_AccountDeletion"
    private const val GRACE_PERIOD_MS = 7L * 24L * 60L * 60L * 1000L
    private const val KEY_DUE_AT = "dueAt"
    private const val KEY_ERASE_LOCAL = "eraseLocal"
    private const val KEY_STARTED = "started"
    internal const val INPUT_UID = "uid"

    private val USER_SUBCOLLECTIONS = listOf(
        "subjects",
        "artifacts",
        "flashcards",
        "quizResults",
        "chatMessages",
        "activities",
        "knowledgeMaps",
        "knowledgeTopics",
        "documentCoverage",
        "topicExplanations"
    )

    fun prefs(context: Context, uid: String): SharedPreferences {
        val safeUid = uid.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return context.applicationContext.getSharedPreferences(
            "knowra_account_deletion_$safeUid",
            Context.MODE_PRIVATE
        )
    }

    fun due(context: Context, uid: String): Long {
        if (uid.isBlank()) return 0L
        return prefs(context, uid).getLong(KEY_DUE_AT, 0L)
    }

    fun started(context: Context, uid: String): Boolean {
        if (uid.isBlank()) return false
        return prefs(context, uid).getBoolean(KEY_STARTED, false)
    }

    fun request(context: Context, user: FirebaseUser, eraseLocal: Boolean) {
        val uid = user.uid
        require(uid.isNotBlank()) { "User UID is required to schedule deletion" }
        val dueAt = System.currentTimeMillis() + GRACE_PERIOD_MS
        val committed = prefs(context, uid).edit()
            .putLong(KEY_DUE_AT, dueAt)
            .putBoolean(KEY_ERASE_LOCAL, eraseLocal)
            .putBoolean(KEY_STARTED, false)
            .commit()
        check(committed) { "Could not persist deletion schedule" }
        enqueue(context, uid)
    }

    fun cancel(context: Context, uid: String): Boolean {
        if (uid.isBlank() || started(context, uid)) return false
        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(workName(uid))
        }.onFailure {
            Log.w(TAG, "Failed to cancel deletion work for $uid: ${it.javaClass.simpleName}")
        }
        return prefs(context, uid).edit()
            .remove(KEY_DUE_AT)
            .remove(KEY_ERASE_LOCAL)
            .remove(KEY_STARTED)
            .commit()
    }

    fun enqueue(context: Context, uid: String) {
        if (uid.isBlank()) return
        val dueAt = due(context, uid)
        if (dueAt <= 0L) return
        val delayMs = (dueAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<AccountDeletionWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(workDataOf(INPUT_UID to uid))
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(workName(uid), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(uid: String): String = "knowra_account_deletion_$uid"

    internal suspend fun executeDeletion(context: Context, uid: String): Boolean =
        withContext(Dispatchers.IO) {
            val store = prefs(context, uid)
            val dueAt = store.getLong(KEY_DUE_AT, 0L)
            if (dueAt <= 0L || System.currentTimeMillis() < dueAt) {
                return@withContext false
            }
            val user = FirebaseAuth.getInstance().currentUser
            if (user == null || user.uid != uid) {
                return@withContext false
            }
            val eraseLocal = store.getBoolean(KEY_ERASE_LOCAL, false)
            store.edit().putBoolean(KEY_STARTED, true).commit()

            BackupScheduler.cancelAllScheduledBackups(context)
            ScholarAIBackupManager.getInstance(context).removeAccountBackups(uid)

            val dbId = context.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            val userDoc = db.collection("users").document(uid)
            for (collectionName in USER_SUBCOLLECTIONS) {
                deleteCollectionInBatches(db, userDoc.collection(collectionName))
            }

            if (eraseLocal) {
                runCatching { StudyLocalDatabase.getInstance(context).clearAllTables() }
                runCatching {
                    context.filesDir?.listFiles()?.forEach { child ->
                        child.deleteRecursively()
                    }
                }
            }

            try {
                user.delete().await()
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                Log.w(TAG, "Recent login required to complete Firebase Auth deletion")
                return@withContext false
            }

            store.edit()
                .remove(KEY_DUE_AT)
                .remove(KEY_ERASE_LOCAL)
                .remove(KEY_STARTED)
                .commit()
            true
        }

    private suspend fun deleteCollectionInBatches(
        db: FirebaseFirestore,
        collection: com.google.firebase.firestore.CollectionReference
    ) {
        while (true) {
            val snap = collection.limit(200).get().await()
            if (snap.isEmpty) break
            val batch = db.batch()
            for (doc in snap.documents) {
                batch.delete(doc.reference)
            }
            batch.commit().await()
            if (snap.size() < 200) break
        }
    }
}

class AccountDeletionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val uid = inputData.getString(AccountDeletion.INPUT_UID).orEmpty()
        if (uid.isBlank()) return Result.failure()
        val dueAt = AccountDeletion.due(applicationContext, uid)
        if (dueAt <= 0L) return Result.success()
        if (System.currentTimeMillis() < dueAt) {
            AccountDeletion.enqueue(applicationContext, uid)
            return Result.success()
        }
        return try {
            if (AccountDeletion.executeDeletion(applicationContext, uid)) {
                Result.success()
            } else {
                Result.retry()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("KNOWRA_AccountDeletion", "Deletion attempt deferred: ${e.javaClass.simpleName}")
            Result.retry()
        }
    }
}
