package com.example.data.remote

import android.content.Context
import androidx.work.*
import com.example.core.PreferencesRepository
import com.example.data.backup.ScholarAIBackupManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/** A per-installation request. Never use the device clock as authority for destructive work. */
internal object AccountDeletion {
    const val GRACE = 7L * 24 * 60 * 60 * 1000
    private val lock = Any()
    fun prefs(context: Context, uid: String) =
        context.getSharedPreferences("account_removal_$uid", Context.MODE_PRIVATE)

    fun due(context: Context, uid: String) = prefs(context, uid).getLong("due", 0)
    fun started(context: Context, uid: String) = prefs(context, uid).getBoolean("started", false)

    fun eligible(due: Long, now: Long, signedIn: Long): Boolean =
        due > 0L && now >= due && signedIn > 0L && now - signedIn in 0L..240000L

    private fun millis(timestamp: Long) = if (timestamp < 100000000000L) timestamp * 1000L else timestamp

    suspend fun request(context: Context, user: FirebaseUser, eraseLocal: Boolean) {
        val now = millis(user.getIdToken(true).await().issuedAtTimestamp)
        check(now > 0 && FirebaseAuth.getInstance().currentUser?.uid == user.uid)
        synchronized(lock) {
            check(due(context, user.uid) == 0L)
            check(prefs(context, user.uid).edit().putLong("due", now + GRACE)
                .putBoolean("eraseLocal", eraseLocal).commit())
            enqueue(context, user.uid, GRACE)
        }
    }

    fun cancel(context: Context, uid: String): Boolean = synchronized(lock) {
        if (started(context, uid)) return false
        if (!prefs(context, uid).edit().clear().commit()) return false
        WorkManager.getInstance(context).cancelUniqueWork("remove_account_$uid")
        true
    }

    fun enqueue(context: Context, uid: String, delay: Long = 0L) {
        val job = OneTimeWorkRequestBuilder<AccountDeletionWorker>()
            .setInputData(workDataOf("uid" to uid, "due" to due(context, uid)))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("remove_account_$uid",
            if (delay > 0) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, job)
    }

    suspend fun begin(context: Context, user: FirebaseUser, due: Long): Boolean {
        val token = user.getIdToken(true).await()
        if (!eligible(due, millis(token.issuedAtTimestamp), millis(token.authTimestamp))) return false
        return synchronized(lock) {
            if (due(context, user.uid) != due || FirebaseAuth.getInstance().currentUser?.uid != user.uid) false
            else prefs(context, user.uid).edit().putBoolean("started", true).commit()
        }
    }
}

class AccountDeletionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val uid = inputData.getString("uid") ?: return Result.failure()
        val context = applicationContext
        val due = inputData.getLong("due", 0L)
        if (due <= 0 || AccountDeletion.due(context, uid) != due) return Result.success()
        val user = FirebaseAuth.getInstance().currentUser?.takeIf { it.uid == uid } ?: return Result.success()
        val local = AccountDeletion.prefs(context, uid)
        try {
            val prefs = PreferencesRepository(context)
            val eraseLocal = local.getBoolean("eraseLocal", false)
            val owner = prefs.getPreferencesNow().accountIdentity.localDataOwnerUid
            if (eraseLocal && owner != uid) return Result.failure()
            if (!AccountDeletion.begin(context, user, due)) return Result.success()
            val backup = ScholarAIBackupManager.getInstance(context)
            backup.removeAccountBackups(uid)
            StudyCloudRepository(context).deleteOwnedRecords(uid)
            check(FirebaseAuth.getInstance().currentUser?.uid == uid)
            if (eraseLocal) check(prefs.getPreferencesNow().accountIdentity.localDataOwnerUid == uid)
            user.delete().await()
            local.edit().clear().commit()
            if (eraseLocal) {
                checkNotNull(context.getSystemService(android.app.ActivityManager::class.java)).clearApplicationUserData()
            } else {
                prefs.updateGoogleDriveConnection(connected = false, email = "", clearFolderIds = true)
            }
            return Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}
