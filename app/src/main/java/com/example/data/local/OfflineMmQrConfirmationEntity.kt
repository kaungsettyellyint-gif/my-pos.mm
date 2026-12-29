package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.PaymentTransactionStatus

/**
 * Durable Room record for an authorized business owner/manager's offline MM QR payment confirmation.
 *
 * CRITICAL SAFETY INVARIANT:
 * - This record represents a LOCAL confirmation intent queued while offline.
 * - It MUST NOT be counted in official daily sales or trigger local inventory deduction until
 *   the server atomically confirms the transaction via [com.example.sync.OfflineMmQrConfirmationSyncEngine].
 */
@Entity(
    tableName = "offline_mmqr_confirmations",
    indices = [
        Index(value = ["businessId"]),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["syncStatus"])
    ]
)
data class OfflineMmQrConfirmationEntity(
    @PrimaryKey val transactionId: String,
    val businessId: String,
    val branchId: String,
    val branchName: String,
    val confirmingUserId: String,
    val confirmingUserName: String,
    val confirmingRole: String,
    val hasConfirmPermission: Boolean,
    val confirmedAtMillis: Long,
    val amountMmk: Long,
    val idempotencyKey: String,
    val syncStatus: String = PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val lastAttemptAtMillis: Long? = null,
    val isPermanentFailure: Boolean = false,
    val pendingTransactionJson: String? = null,
    val completedSaleId: String? = null,
    val receiptNumber: String? = null
)
