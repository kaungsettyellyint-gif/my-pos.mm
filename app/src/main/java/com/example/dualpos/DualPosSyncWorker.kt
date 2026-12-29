package com.example.dualpos

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.PreferencesRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * WorkManager recovery worker that restores Dual-Tablet session heartbeat & pairing verification
 * after network interruption or app restart without creating any duplicate sales.
 */
class DualPosSessionSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = PreferencesRepository(applicationContext).preferencesFlow.first()
        val config = prefs.dualPosConfig
        if (!config.hasActivePairing) {
            return Result.success()
        }

        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (currentUser == null) {
            return Result.retry()
        }

        val databaseId = applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        runCatching { db.enableNetwork().await() }
        val repo = FirestoreDualPosRepository(db)

        val heartbeatResult = when (config.deviceRole) {
            DeviceRole.OWNER_POS -> repo.sendOwnerHeartbeat(config.pairedBusinessId, config.pairedSessionId)
            DeviceRole.CUSTOMER_DISPLAY -> repo.sendCustomerHeartbeat(config.pairedBusinessId, config.pairedSessionId)
            DeviceRole.UNSELECTED -> kotlin.Result.success(Unit)
        }

        return if (heartbeatResult.isSuccess) {
            Result.success()
        } else {
            Log.w(TAG, "Dual-POS heartbeat recovery will retry: ${heartbeatResult.exceptionOrNull()?.message}")
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "mypos_dual_tablet_session_recovery"
        private const val TAG = "DualPosSessionSyncWorker"

        fun buildWorkRequest(): OneTimeWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return OneTimeWorkRequestBuilder<DualPosSessionSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                .addTag(UNIQUE_WORK_NAME)
                .build()
        }

        fun enqueue(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(
                        UNIQUE_WORK_NAME,
                        ExistingWorkPolicy.REPLACE,
                        buildWorkRequest()
                    )
            }.onFailure { err ->
                Log.w(TAG, "Unable to enqueue DualPosSessionSyncWorker", err)
            }
        }
    }
}
