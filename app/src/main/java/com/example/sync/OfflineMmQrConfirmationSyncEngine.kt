package com.example.sync

import com.example.data.Business
import com.example.data.InsufficientStockException
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.PaymentMethod
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.PosDataSource
import com.example.data.Sale
import com.example.data.UnauthorizedPaymentActionException
import com.example.data.UserRole
import com.example.data.local.OfflineMmQrConfirmationEntity
import com.example.data.local.OfflineMmQrConfirmationStore
import com.example.data.local.PaymentTransactionSnapshotCodec
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Date

data class SyncBatchResult(
    val syncedSales: List<Sale> = emptyList(),
    val retryNeeded: Boolean = false,
    val failedCount: Int = 0,
    val permanentFailureCount: Int = 0,
    val lastError: String? = null
)

data class LiveAuthorizationCheck(
    val authorized: Boolean,
    val effectiveRole: UserRole,
    val hasConfirmPermission: Boolean,
    val reason: String? = null
)

/**
 * Shared synchronization engine for durable offline MM QR owner confirmations.
 *
 * Used by both [com.example.ui.PosViewModel] (live reconnect auto-sync & manual Retry Sync)
 * and [OfflineMmQrSyncWorker] (WorkManager background sync surviving app restarts & reboots).
 */
class OfflineMmQrConfirmationSyncEngine(
    private val repository: PosDataSource,
    private val store: OfflineMmQrConfirmationStore,
    private val offlinePendingQueue: OfflinePendingPaymentQueue? = null
) {

    suspend fun syncForBusiness(
        business: Business,
        includeFailedManualRetry: Boolean = false,
        authorizeRecord: suspend (OfflineMmQrConfirmationEntity) -> LiveAuthorizationCheck = { defaultRoleCheck(it) }
    ): SyncBatchResult {
        val queued = store.getWaitingForBusiness(business.id)
        if (queued.isEmpty()) return SyncBatchResult()

        val syncedSales = mutableListOf<Sale>()
        var retryNeeded = false
        var failedCount = 0
        var permanentFailureCount = 0
        var lastError: String? = null

        for (record in queued) {
            if (record.isPermanentFailure && !includeFailedManualRetry) {
                continue
            }

            // 1. Verify confirming user authorization (owner / authorized manager only)
            val authCheck = authorizeRecord(record)
            if (!authCheck.authorized) {
                val msg = authCheck.reason
                    ?: "Only the business owner or an authorized manager can confirm MM QR payments."
                store.markSyncRetryOrFailed(
                    transactionId = record.transactionId,
                    nextStatus = PaymentTransactionStatus.SYNC_FAILED,
                    retryCount = record.retryCount + 1,
                    errorMessage = msg,
                    isPermanentFailure = true
                )
                failedCount++
                permanentFailureCount++
                lastError = msg
                continue
            }

            // 2. Reconstruct transaction snapshot (or minimal server-lookup stub)
            val baseTx = PaymentTransactionSnapshotCodec.decode(record.pendingTransactionJson)
                ?: PaymentTransaction(
                    id = record.transactionId,
                    businessId = record.businessId,
                    branchId = record.branchId,
                    branchName = record.branchName,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    paymentMethod = PaymentMethod.MM_QR.name,
                    amountMMK = record.amountMmk,
                    status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                    idempotencyKey = record.idempotencyKey,
                    createdAt = Timestamp(Date(record.confirmedAtMillis)),
                    updatedAt = Timestamp(Date(record.confirmedAtMillis)),
                    isLocalOfflinePending = false
                )

            // 3. If original pending transaction was created offline, sync it to server first
            var serverTx = baseTx
            if (baseTx.isLocalOfflinePending) {
                val syncPendingResult = repository.syncPendingMmQrPayment(business, baseTx)
                if (syncPendingResult.isFailure) {
                    val err = syncPendingResult.exceptionOrNull()
                    val outcome = handleSyncError(record, err, includeFailedManualRetry)
                    retryNeeded = retryNeeded || outcome.retryNeeded
                    failedCount++
                    if (outcome.isPermanent) permanentFailureCount++
                    lastError = outcome.message
                    continue
                }
                serverTx = syncPendingResult.getOrThrow()
                offlinePendingQueue?.markSynced(baseTx.id)
            }

            // 4. Never confirm CANCELLED, EXPIRED, or REFUNDED transactions!
            if (serverTx.parsedStatus == PaymentTransactionStatus.CANCELLED ||
                serverTx.parsedStatus == PaymentTransactionStatus.EXPIRED ||
                serverTx.parsedStatus == PaymentTransactionStatus.REFUNDED
            ) {
                val msg = "Payment cannot be confirmed because server status is ${serverTx.parsedStatus.name}."
                store.markSyncRetryOrFailed(
                    transactionId = record.transactionId,
                    nextStatus = PaymentTransactionStatus.SYNC_FAILED,
                    retryCount = record.retryCount + 1,
                    errorMessage = msg,
                    isPermanentFailure = true
                )
                failedCount++
                permanentFailureCount++
                lastError = msg
                continue
            }

            // 5. Confirm atomically on server (idempotent by transactionId + idempotencyKey)
            val confirmResult = repository.confirmMmQrPaymentTransaction(
                business = business,
                paymentTransaction = serverTx.copy(idempotencyKey = record.idempotencyKey),
                confirmerRole = authCheck.effectiveRole,
                hasConfirmPermission = authCheck.hasConfirmPermission,
                confirmerName = record.confirmingUserName
            )

            confirmResult.onSuccess { sale ->
                store.markSyncedCompleted(
                    transactionId = record.transactionId,
                    completedSaleId = sale.id,
                    receiptNumber = sale.receiptNumber
                )
                offlinePendingQueue?.markSynced(record.transactionId)
                syncedSales.add(sale)
            }.onFailure { err ->
                val outcome = handleSyncError(record, err, includeFailedManualRetry)
                retryNeeded = retryNeeded || outcome.retryNeeded
                failedCount++
                if (outcome.isPermanent) permanentFailureCount++
                lastError = outcome.message
            }
        }

        return SyncBatchResult(
            syncedSales = syncedSales,
            retryNeeded = retryNeeded,
            failedCount = failedCount,
            permanentFailureCount = permanentFailureCount,
            lastError = lastError
        )
    }

    private data class ErrorOutcome(
        val retryNeeded: Boolean,
        val isPermanent: Boolean,
        val message: String
    )

    private suspend fun handleSyncError(
        record: OfflineMmQrConfirmationEntity,
        err: Throwable?,
        forceMarkSyncFailed: Boolean
    ): ErrorOutcome {
        val nextRetryCount = record.retryCount + 1
        val permanent = isPermanentConfirmationFailure(err)
        val message = when (err) {
            is InsufficientStockException ->
                "${err.productName}: only ${err.available} left in stock"
            is UnauthorizedPaymentActionException ->
                err.localizedMessage ?: "Unauthorized to confirm MM QR payment"
            else -> err?.localizedMessage ?: "Synchronization failed. Will retry when connection is stable."
        }

        // Permanent failures always transition immediately to SYNC_FAILED.
        // Transient failures mark SYNC_FAILED after threshold or manual retry failure, while remaining retryable.
        val nextStatus = if (permanent || forceMarkSyncFailed || nextRetryCount >= MAX_TRANSIENT_RETRIES_BEFORE_FAILED) {
            PaymentTransactionStatus.SYNC_FAILED
        } else {
            PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC
        }

        store.markSyncRetryOrFailed(
            transactionId = record.transactionId,
            nextStatus = nextStatus,
            retryCount = nextRetryCount,
            errorMessage = message,
            isPermanentFailure = permanent
        )
        return ErrorOutcome(
            retryNeeded = !permanent,
            isPermanent = permanent,
            message = message
        )
    }

    companion object {
        const val MAX_TRANSIENT_RETRIES_BEFORE_FAILED = 3

        fun defaultRoleCheck(record: OfflineMmQrConfirmationEntity): LiveAuthorizationCheck {
            val role = UserRole.fromRaw(record.confirmingRole)
            val allowed = role == UserRole.OWNER || role == UserRole.MANAGER || record.hasConfirmPermission
            return LiveAuthorizationCheck(
                authorized = allowed,
                effectiveRole = role,
                hasConfirmPermission = record.hasConfirmPermission,
                reason = if (allowed) null else "Only the business owner or an authorized manager can confirm MM QR payments."
            )
        }

        fun isPermanentConfirmationFailure(err: Throwable?): Boolean {
            if (err == null) return false
            if (err is UnauthorizedPaymentActionException ||
                err is InsufficientStockException ||
                err is IllegalArgumentException
            ) {
                return true
            }
            if (err is IllegalStateException) {
                val msg = err.message.orEmpty().uppercase()
                if (msg.contains("CANCELLED") ||
                    msg.contains("EXPIRED") ||
                    msg.contains("REFUNDED") ||
                    msg.contains("ONLY PENDING") ||
                    msg.contains("CANNOT CONFIRM") ||
                    msg.contains("NOT FOUND")
                ) {
                    return true
                }
            }
            val firestoreErr = generateSequence(err) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreErr != null) {
                return when (firestoreErr.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    FirebaseFirestoreException.Code.INVALID_ARGUMENT,
                    FirebaseFirestoreException.Code.FAILED_PRECONDITION,
                    FirebaseFirestoreException.Code.NOT_FOUND -> true
                    else -> false
                }
            }
            return false
        }

        fun isLikelyNetworkError(err: Throwable?): Boolean {
            if (err == null) return false
            if (isPermanentConfirmationFailure(err)) return false

            val chain = generateSequence(err) { it.cause }.toList()
            for (item in chain) {
                if (item is IOException || item is UnknownHostException || item is SocketTimeoutException) {
                    return true
                }
                if (item is FirebaseFirestoreException) {
                    if (item.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                        item.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                        item.code == FirebaseFirestoreException.Code.ABORTED
                    ) {
                        return true
                    }
                }
                val msg = item.message.orEmpty().lowercase()
                if (msg.contains("offline") ||
                    msg.contains("network") ||
                    msg.contains("unavailable") ||
                    msg.contains("unable to resolve host") ||
                    msg.contains("failed to get document because the client is offline") ||
                    msg.contains("timeout") ||
                    msg.contains("connection")
                ) {
                    return true
                }
            }
            return false
        }
    }
}
