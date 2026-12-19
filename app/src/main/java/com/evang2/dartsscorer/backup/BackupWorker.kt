/* Automatic backups only run after opt-in. WorkManager waits for connectivity across restarts. */
package com.evang2.dartsscorer.backup

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.*
import com.evang2.dartsscorer.data.local.DatabaseProvider
import com.google.android.gms.auth.api.identity.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.IOException

/** Only one writer may look up and create the backup at a time. */
private val driveLock = Mutex()

/** @return Account preference and status only. Never persist OAuth credentials. */
internal fun Context.settings() = getSharedPreferences("darts_drive", Context.MODE_PRIVATE)

/** @param token Temporary access token. @param operation Drive request. @return Result or a reconnect prompt. */
suspend fun <T> Context.authorized(token: String, operation: (Drive) -> T): T = withContext(Dispatchers.IO) {
    try {
        operation(Drive(token))
    } catch (e: DriveFailure) {
        if (e.status == 401) {
            Identity.getAuthorizationClient(this@authorized)
                .clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        }
        throw e
    }
}

/** @param token Short-lived token. Read inside the lock to avoid uploading an old queued snapshot. */
suspend fun Context.uploadSnapshot(token: String) = driveLock.withLock {
    withContext(Dispatchers.IO) {
        val snapshot = DatabaseProvider.get(this@uploadSnapshot).matchDao().snapshot()
        // A queued worker must never replace a backup after local data was cleared.
        check(snapshot.players.isNotEmpty())
        val bytes = encodeBackup(snapshot)
        authorized(token) { it.upload(bytes) }
        settings().edit().putLong("last", System.currentTimeMillis()).putString("status", "Backup saved").apply()
    }
}

/** @param context Application context. Replace redundant queued work with one full snapshot. */
fun scheduleBackup(context: Context) {
    val prefs = context.settings()
    if (!prefs.getBoolean("auto", false)) return
    val job = OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    ).build()
    WorkManager.getInstance(context).enqueueUniqueWork("darts-drive", ExistingWorkPolicy.REPLACE, job)
    prefs.edit().putString("status", "Waiting for backup").apply()
}

/** @param context Application context. @param params WorkManager retry and scheduling metadata. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    /** @return Retry transient network failures, never launch an interactive sign-in from background work. */
    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = context.settings()
        val account = prefs.getString("account", null) ?: return Result.success()
        if (!prefs.getBoolean("auto", false)) return Result.success()
        if (prefs.getBoolean("wifi", true)) {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            if (cm?.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) {
                prefs.edit().putString("status", "Waiting for Wi-Fi").apply()
                return Result.retry()
            }
        }
        return try {
            val token = grant(context, account).accessToken ?: error("Consent required")
            if (prefs.getBoolean("auto", false) && prefs.getString("account", null) == account)
                context.uploadSnapshot(token)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            val retry = runAttemptCount < 5 && e is IOException &&
                (e !is DriveFailure || e.status == 429 || e.status >= 500)
            prefs.edit().putString("status", if (retry) "Network error · retry queued" else
                "Backup failed · open Storage and try manually").apply()
            if (retry) Result.retry() else Result.failure()
        }
    }
}
