package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OfflineMmQrConfirmationDao {

    @Query(
        """
        SELECT * FROM offline_mmqr_confirmations
        WHERE businessId = :businessId
        ORDER BY confirmedAtMillis DESC
        """
    )
    fun observeByBusiness(businessId: String): Flow<List<OfflineMmQrConfirmationEntity>>

    @Query(
        """
        SELECT * FROM offline_mmqr_confirmations
        WHERE businessId = :businessId
          AND syncStatus IN ('LOCAL_CONFIRMATION_PENDING_SYNC', 'SYNC_FAILED')
        ORDER BY confirmedAtMillis ASC
        """
    )
    suspend fun getWaitingForBusiness(businessId: String): List<OfflineMmQrConfirmationEntity>

    @Query(
        """
        SELECT * FROM offline_mmqr_confirmations
        WHERE syncStatus IN ('LOCAL_CONFIRMATION_PENDING_SYNC', 'SYNC_FAILED')
        ORDER BY confirmedAtMillis ASC
        """
    )
    suspend fun getAllWaiting(): List<OfflineMmQrConfirmationEntity>

    @Query("SELECT * FROM offline_mmqr_confirmations WHERE transactionId = :transactionId LIMIT 1")
    suspend fun getByTransactionId(transactionId: String): OfflineMmQrConfirmationEntity?

    @Query("SELECT * FROM offline_mmqr_confirmations WHERE idempotencyKey = :idempotencyKey LIMIT 1")
    suspend fun getByIdempotencyKey(idempotencyKey: String): OfflineMmQrConfirmationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OfflineMmQrConfirmationEntity)

    @Query(
        """
        UPDATE offline_mmqr_confirmations
        SET syncStatus = :syncStatus,
            retryCount = :retryCount,
            lastError = :lastError,
            lastAttemptAtMillis = :lastAttemptAtMillis,
            isPermanentFailure = :isPermanentFailure,
            completedSaleId = :completedSaleId,
            receiptNumber = :receiptNumber
        WHERE transactionId = :transactionId
        """
    )
    suspend fun updateSyncState(
        transactionId: String,
        syncStatus: String,
        retryCount: Int,
        lastError: String?,
        lastAttemptAtMillis: Long,
        isPermanentFailure: Boolean,
        completedSaleId: String?,
        receiptNumber: String?
    )

    @Query("DELETE FROM offline_mmqr_confirmations WHERE transactionId = :transactionId")
    suspend fun deleteByTransactionId(transactionId: String)
}
