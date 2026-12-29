package com.example.data.local

import android.content.Context
import com.example.data.PaymentMethod
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.SaleItem
import com.example.data.UnauthorizedPaymentActionException
import com.example.data.UserRole
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

interface OfflineMmQrConfirmationStore {
    fun observeForBusiness(businessId: String): Flow<List<OfflineMmQrConfirmationEntity>>

    suspend fun enqueueLocalConfirmation(
        transaction: PaymentTransaction,
        confirmingUserId: String,
        confirmingUserName: String,
        confirmingRole: UserRole,
        hasConfirmPermission: Boolean,
        confirmedAtMillis: Long = System.currentTimeMillis()
    ): OfflineMmQrConfirmationEntity

    suspend fun getWaitingForBusiness(businessId: String): List<OfflineMmQrConfirmationEntity>
    suspend fun getAllWaiting(): List<OfflineMmQrConfirmationEntity>
    suspend fun getByTransactionId(transactionId: String): OfflineMmQrConfirmationEntity?

    suspend fun markSyncedCompleted(
        transactionId: String,
        completedSaleId: String,
        receiptNumber: String,
        attemptAtMillis: Long = System.currentTimeMillis()
    )

    suspend fun markSyncRetryOrFailed(
        transactionId: String,
        nextStatus: PaymentTransactionStatus,
        retryCount: Int,
        errorMessage: String,
        isPermanentFailure: Boolean,
        attemptAtMillis: Long = System.currentTimeMillis()
    )

    suspend fun removeConfirmation(transactionId: String)
}

object PaymentTransactionSnapshotCodec {

    fun encode(tx: PaymentTransaction): String {
        val itemsArr = JSONArray()
        tx.items.forEach { item ->
            itemsArr.put(
                JSONObject().apply {
                    put("productId", item.productId)
                    put("productName", item.productName)
                    put("barcode", item.barcode)
                    put("quantity", item.quantity)
                    put("unitPriceMmk", item.unitPriceMmk)
                    put("lineTotalMmk", item.lineTotalMmk)
                }
            )
        }
        val membersArr = JSONArray()
        tx.memberUids.forEach { membersArr.put(it) }

        return JSONObject().apply {
            put("id", tx.id)
            put("businessId", tx.businessId)
            put("branchId", tx.branchId)
            put("branchName", tx.branchName)
            put("ownerId", tx.ownerId)
            put("memberUids", membersArr)
            put("saleDraftId", tx.saleDraftId)
            put("paymentMethod", tx.paymentMethod)
            put("items", itemsArr)
            put("itemCount", tx.itemCount)
            put("subtotalMmk", tx.subtotalMmk)
            put("discountMmk", tx.discountMmk)
            put("taxMmk", tx.taxMmk)
            put("serviceChargeMmk", tx.serviceChargeMmk)
            put("amountMMK", tx.amountMMK)
            put("status", PaymentTransactionStatus.PENDING_CONFIRMATION.name)
            put("createdBy", tx.createdBy)
            put("createdByName", tx.createdByName)
            put("idempotencyKey", tx.idempotencyKey.ifBlank { tx.id })
            put("createdAtMs", tx.createdAt?.toDate()?.time ?: System.currentTimeMillis())
            put("isLocalOfflinePending", tx.isLocalOfflinePending)
        }.toString()
    }

    fun decode(rawJson: String?): PaymentTransaction? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val itemsJson = obj.optJSONArray("items") ?: JSONArray()
            val items = mutableListOf<SaleItem>()
            for (i in 0 until itemsJson.length()) {
                val itObj = itemsJson.getJSONObject(i)
                items.add(
                    SaleItem(
                        productId = itObj.optString("productId"),
                        productName = itObj.optString("productName"),
                        barcode = itObj.optString("barcode"),
                        quantity = itObj.optLong("quantity"),
                        unitPriceMmk = itObj.optLong("unitPriceMmk"),
                        lineTotalMmk = itObj.optLong("lineTotalMmk")
                    )
                )
            }
            val membersJson = obj.optJSONArray("memberUids") ?: JSONArray()
            val members = (0 until membersJson.length()).map { membersJson.getString(it) }
            val createdMs = obj.optLong("createdAtMs", System.currentTimeMillis())
            val ts = Timestamp(Date(createdMs))
            PaymentTransaction(
                id = obj.optString("id"),
                businessId = obj.optString("businessId"),
                branchId = obj.optString("branchId"),
                branchName = obj.optString("branchName"),
                ownerId = obj.optString("ownerId"),
                memberUids = members,
                saleDraftId = obj.optString("saleDraftId"),
                paymentMethod = obj.optString("paymentMethod", PaymentMethod.MM_QR.name),
                items = items,
                itemCount = obj.optLong("itemCount"),
                subtotalMmk = obj.optLong("subtotalMmk"),
                discountMmk = obj.optLong("discountMmk"),
                taxMmk = obj.optLong("taxMmk"),
                serviceChargeMmk = obj.optLong("serviceChargeMmk"),
                amountMMK = obj.optLong("amountMMK"),
                status = obj.optString("status", PaymentTransactionStatus.PENDING_CONFIRMATION.name),
                createdBy = obj.optString("createdBy"),
                createdByName = obj.optString("createdByName"),
                idempotencyKey = obj.optString("idempotencyKey"),
                createdAt = ts,
                updatedAt = ts,
                isLocalOfflinePending = obj.optBoolean("isLocalOfflinePending", false)
            )
        }.getOrNull()
    }
}

private fun validateOfflineConfirmationRequest(
    transaction: PaymentTransaction,
    confirmingUserId: String,
    confirmingRole: UserRole,
    hasConfirmPermission: Boolean
) {
    val authorized = confirmingRole == UserRole.OWNER ||
        confirmingRole == UserRole.MANAGER ||
        hasConfirmPermission
    if (!authorized) {
        throw UnauthorizedPaymentActionException(
            "Only the business owner or an authorized manager can confirm MM QR payments."
        )
    }
    require(confirmingUserId.isNotBlank()) { "Confirming user ID is required." }
    require(transaction.id.isNotBlank()) { "Transaction ID is required." }
    require(transaction.businessId.isNotBlank()) { "Business ID is required." }

    val status = transaction.parsedStatus
    if (status == PaymentTransactionStatus.CANCELLED ||
        status == PaymentTransactionStatus.EXPIRED ||
        status == PaymentTransactionStatus.REFUNDED ||
        status == PaymentTransactionStatus.COMPLETED
    ) {
        throw IllegalStateException(
            "Cannot queue offline confirmation when payment status is ${status.name}."
        )
    }
}

class RoomOfflineMmQrConfirmationStore(
    private val dao: OfflineMmQrConfirmationDao
) : OfflineMmQrConfirmationStore {

    private val mutex = Mutex()

    override fun observeForBusiness(businessId: String): Flow<List<OfflineMmQrConfirmationEntity>> =
        dao.observeByBusiness(businessId)

    override suspend fun enqueueLocalConfirmation(
        transaction: PaymentTransaction,
        confirmingUserId: String,
        confirmingUserName: String,
        confirmingRole: UserRole,
        hasConfirmPermission: Boolean,
        confirmedAtMillis: Long
    ): OfflineMmQrConfirmationEntity = mutex.withLock {
        validateOfflineConfirmationRequest(
            transaction = transaction,
            confirmingUserId = confirmingUserId,
            confirmingRole = confirmingRole,
            hasConfirmPermission = hasConfirmPermission
        )
        val stableIdempotencyKey = transaction.idempotencyKey.ifBlank { transaction.id }
        val existing = dao.getByTransactionId(transaction.id)
            ?: dao.getByIdempotencyKey(stableIdempotencyKey)
        if (existing != null &&
            (existing.syncStatus == PaymentTransactionStatus.COMPLETED.name ||
                existing.syncStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name)
        ) {
            return@withLock existing
        }

        val entity = OfflineMmQrConfirmationEntity(
            transactionId = transaction.id,
            businessId = transaction.businessId,
            branchId = transaction.branchId.ifBlank { "default" },
            branchName = transaction.branchName.ifBlank { "Main Branch" },
            confirmingUserId = confirmingUserId,
            confirmingUserName = confirmingUserName.trim().ifBlank { "Owner" }.take(100),
            confirmingRole = confirmingRole.name,
            hasConfirmPermission = hasConfirmPermission,
            confirmedAtMillis = confirmedAtMillis,
            amountMmk = transaction.amountMMK,
            idempotencyKey = stableIdempotencyKey,
            syncStatus = PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name,
            retryCount = 0,
            lastError = null,
            lastAttemptAtMillis = null,
            isPermanentFailure = false,
            pendingTransactionJson = PaymentTransactionSnapshotCodec.encode(transaction),
            completedSaleId = null,
            receiptNumber = null
        )
        dao.upsert(entity)
        entity
    }

    override suspend fun getWaitingForBusiness(businessId: String): List<OfflineMmQrConfirmationEntity> =
        dao.getWaitingForBusiness(businessId)

    override suspend fun getAllWaiting(): List<OfflineMmQrConfirmationEntity> =
        dao.getAllWaiting()

    override suspend fun getByTransactionId(transactionId: String): OfflineMmQrConfirmationEntity? =
        dao.getByTransactionId(transactionId)

    override suspend fun markSyncedCompleted(
        transactionId: String,
        completedSaleId: String,
        receiptNumber: String,
        attemptAtMillis: Long
    ) = mutex.withLock {
        val current = dao.getByTransactionId(transactionId) ?: return@withLock
        dao.updateSyncState(
            transactionId = transactionId,
            syncStatus = PaymentTransactionStatus.COMPLETED.name,
            retryCount = current.retryCount,
            lastError = null,
            lastAttemptAtMillis = attemptAtMillis,
            isPermanentFailure = false,
            completedSaleId = completedSaleId,
            receiptNumber = receiptNumber
        )
    }

    override suspend fun markSyncRetryOrFailed(
        transactionId: String,
        nextStatus: PaymentTransactionStatus,
        retryCount: Int,
        errorMessage: String,
        isPermanentFailure: Boolean,
        attemptAtMillis: Long
    ) = mutex.withLock {
        val current = dao.getByTransactionId(transactionId) ?: return@withLock
        dao.updateSyncState(
            transactionId = transactionId,
            syncStatus = nextStatus.name,
            retryCount = retryCount,
            lastError = errorMessage.take(300),
            lastAttemptAtMillis = attemptAtMillis,
            isPermanentFailure = isPermanentFailure,
            completedSaleId = current.completedSaleId,
            receiptNumber = current.receiptNumber
        )
    }

    override suspend fun removeConfirmation(transactionId: String) = mutex.withLock {
        dao.deleteByTransactionId(transactionId)
    }

    companion object {
        fun create(context: Context): RoomOfflineMmQrConfirmationStore {
            return RoomOfflineMmQrConfirmationStore(
                MyPosLocalDatabase.getInstance(context).offlineMmQrConfirmationDao()
            )
        }
    }
}

/**
 * Lightweight in-memory implementation used as default fallback for pure JVM tests
 * that construct [com.example.ui.PosViewModel] without an Android Context.
 */
class InMemoryOfflineMmQrConfirmationStore : OfflineMmQrConfirmationStore {
    private val mutex = Mutex()
    private val entries = MutableStateFlow<Map<String, OfflineMmQrConfirmationEntity>>(emptyMap())

    override fun observeForBusiness(businessId: String): Flow<List<OfflineMmQrConfirmationEntity>> =
        entries.map { map ->
            map.values
                .filter { it.businessId == businessId }
                .sortedByDescending { it.confirmedAtMillis }
        }

    override suspend fun enqueueLocalConfirmation(
        transaction: PaymentTransaction,
        confirmingUserId: String,
        confirmingUserName: String,
        confirmingRole: UserRole,
        hasConfirmPermission: Boolean,
        confirmedAtMillis: Long
    ): OfflineMmQrConfirmationEntity = mutex.withLock {
        validateOfflineConfirmationRequest(
            transaction = transaction,
            confirmingUserId = confirmingUserId,
            confirmingRole = confirmingRole,
            hasConfirmPermission = hasConfirmPermission
        )
        val stableKey = transaction.idempotencyKey.ifBlank { transaction.id }
        val existing = entries.value[transaction.id]
            ?: entries.value.values.firstOrNull { it.idempotencyKey == stableKey }
        if (existing != null &&
            (existing.syncStatus == PaymentTransactionStatus.COMPLETED.name ||
                existing.syncStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name)
        ) {
            return@withLock existing
        }
        val entity = OfflineMmQrConfirmationEntity(
            transactionId = transaction.id,
            businessId = transaction.businessId,
            branchId = transaction.branchId.ifBlank { "default" },
            branchName = transaction.branchName.ifBlank { "Main Branch" },
            confirmingUserId = confirmingUserId,
            confirmingUserName = confirmingUserName.trim().ifBlank { "Owner" }.take(100),
            confirmingRole = confirmingRole.name,
            hasConfirmPermission = hasConfirmPermission,
            confirmedAtMillis = confirmedAtMillis,
            amountMmk = transaction.amountMMK,
            idempotencyKey = stableKey,
            syncStatus = PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name,
            pendingTransactionJson = PaymentTransactionSnapshotCodec.encode(transaction)
        )
        entries.value = entries.value + (entity.transactionId to entity)
        entity
    }

    override suspend fun getWaitingForBusiness(businessId: String): List<OfflineMmQrConfirmationEntity> =
        entries.value.values.filter {
            it.businessId == businessId &&
                (it.syncStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name ||
                    it.syncStatus == PaymentTransactionStatus.SYNC_FAILED.name)
        }.sortedBy { it.confirmedAtMillis }

    override suspend fun getAllWaiting(): List<OfflineMmQrConfirmationEntity> =
        entries.value.values.filter {
            it.syncStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name ||
                it.syncStatus == PaymentTransactionStatus.SYNC_FAILED.name
        }.sortedBy { it.confirmedAtMillis }

    override suspend fun getByTransactionId(transactionId: String): OfflineMmQrConfirmationEntity? =
        entries.value[transactionId]

    override suspend fun markSyncedCompleted(
        transactionId: String,
        completedSaleId: String,
        receiptNumber: String,
        attemptAtMillis: Long
    ) = mutex.withLock {
        val current = entries.value[transactionId] ?: return@withLock
        entries.value = entries.value + (
            transactionId to current.copy(
                syncStatus = PaymentTransactionStatus.COMPLETED.name,
                lastError = null,
                lastAttemptAtMillis = attemptAtMillis,
                isPermanentFailure = false,
                completedSaleId = completedSaleId,
                receiptNumber = receiptNumber
            )
        )
    }

    override suspend fun markSyncRetryOrFailed(
        transactionId: String,
        nextStatus: PaymentTransactionStatus,
        retryCount: Int,
        errorMessage: String,
        isPermanentFailure: Boolean,
        attemptAtMillis: Long
    ) = mutex.withLock {
        val current = entries.value[transactionId] ?: return@withLock
        entries.value = entries.value + (
            transactionId to current.copy(
                syncStatus = nextStatus.name,
                retryCount = retryCount,
                lastError = errorMessage.take(300),
                lastAttemptAtMillis = attemptAtMillis,
                isPermanentFailure = isPermanentFailure
            )
        )
    }

    override suspend fun removeConfirmation(transactionId: String) = mutex.withLock {
        entries.value = entries.value - transactionId
    }
}
