package com.example.sync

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
import com.example.data.Business
import com.example.data.BusinessMember
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.PosRepository
import com.example.data.UserRole
import com.example.data.local.RoomOfflineMmQrConfirmationStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker that automatically uploads durable offline MM QR
 * owner confirmations when internet connectivity returns.
 *
 * Persisted by Android WorkManager + Room SQLite, surviving app restarts and device reboots.
 */
class OfflineMmQrSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = RoomOfflineMmQrConfirmationStore.create(applicationContext)
        val waiting = store.getAllWaiting()
        if (waiting.isEmpty()) {
            return Result.success()
        }

        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (currentUser == null) {
            Log.i(TAG, "No authenticated Firebase user yet; retrying offline MM QR sync later.")
            return Result.retry()
        }

        val databaseId = applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        runCatching { db.enableNetwork().await() }
        val repository = PosRepository(db)
        val offlineQueue = OfflinePendingPaymentQueue.create(applicationContext)
        val engine = OfflineMmQrConfirmationSyncEngine(
            repository = repository,
            store = store,
            offlinePendingQueue = offlineQueue
        )

        var anyRetryNeeded = false
        val byBusiness = waiting.groupBy { it.businessId }

        for ((businessId, _) in byBusiness) {
            try {
                val bizSnap = db.collection("businesses").document(businessId).get().await()
                val business = bizSnap.toObject(
                    Business::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (business == null) {
                    Log.w(TAG, "Business $businessId not found during background sync; skipping.")
                    continue
                }

                val memberSnap = db.collection("businesses").document(businessId)
                    .collection("members").document(currentUser.uid)
                    .get()
                    .await()
                val liveMember = if (memberSnap.exists()) {
                    memberSnap.toObject(
                        BusinessMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }

                val batch = engine.syncForBusiness(
                    business = business,
                    includeFailedManualRetry = false,
                    authorizeRecord = { record ->
                        val isOwnerOnServer = business.ownerId == currentUser.uid
                        val serverRole = when {
                            isOwnerOnServer -> UserRole.OWNER
                            liveMember != null -> liveMember.parsedRole
                            else -> UserRole.EMPLOYEE
                        }
                        val serverAllowed = isOwnerOnServer || (liveMember?.hasMmQrConfirmPermission == true)
                        val sameOrOwner = record.confirmingUserId == currentUser.uid || isOwnerOnServer
                        if (serverAllowed && sameOrOwner) {
                            LiveAuthorizationCheck(
                                authorized = true,
                                effectiveRole = serverRole,
                                hasConfirmPermission = true
                            )
                        } else {
                            LiveAuthorizationCheck(
                                authorized = false,
                                effectiveRole = serverRole,
                                hasConfirmPermission = false,
                                reason = "Server authorization denied for MM QR confirmation sync."
                            )
                        }
                    }
                )
                if (batch.retryNeeded) {
                    anyRetryNeeded = true
                }
            } catch (e: Exception) {
                Log.w(TAG, "Background MM QR sync transient failure for business=$businessId", e)
                if (OfflineMmQrConfirmationSyncEngine.isLikelyNetworkError(e)) {
                    anyRetryNeeded = true
                }
            }
        }

        return if (anyRetryNeeded) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "mypos_offline_mmqr_confirmation_sync"
        private const val TAG = "OfflineMmQrSyncWorker"

        fun buildWorkRequest(): OneTimeWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return OneTimeWorkRequestBuilder<OfflineMmQrSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    15L,
                    TimeUnit.SECONDS
                )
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
                Log.w(TAG, "Unable to enqueue WorkManager sync request", err)
            }
        }
    }
}
