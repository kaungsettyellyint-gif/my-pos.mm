package com.example.data

import android.content.Context
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date

/**
 * Offline-safe local queue for un-synced PENDING_CONFIRMATION MM QR payment transactions.
 *
 * Guarantees:
 * - Network interruptions never lose a pending payment created at checkout.
 * - Queued transactions ALWAYS stay PENDING_CONFIRMATION (never auto-confirmed or completed offline).
 * - Syncing replays the exact transactionId & idempotencyKey so duplicates cannot occur.
 */
class OfflinePendingPaymentQueue(
    private val queueFile: File? = null
) {
    companion object {
        fun create(context: Context): OfflinePendingPaymentQueue {
            val file = File(context.applicationContext.filesDir, "mypos_offline_pending_payments_v1.json")
            return OfflinePendingPaymentQueue(file)
        }
    }

    private val mutex = Mutex()
    private val itemsFlow = MutableStateFlow<List<PaymentTransaction>>(loadFromDisk())

    fun observeQueuedForBusiness(businessId: String): Flow<List<PaymentTransaction>> =
        itemsFlow.map { list ->
            list.filter { it.businessId == businessId }
                .asReversed()
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun snapshotForBusiness(businessId: String): List<PaymentTransaction> =
        itemsFlow.value.filter { it.businessId == businessId }

    suspend fun enqueuePending(tx: PaymentTransaction): PaymentTransaction = mutex.withLock {
        // Strict invariant: offline queued payments can NEVER be marked COMPLETED
        val safePending = tx.copy(
            status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
            confirmedBy = null,
            confirmedByName = null,
            confirmedAt = null,
            completedSaleId = null,
            isLocalOfflinePending = true
        )
        val existing = itemsFlow.value
        val updated = if (existing.any { it.id == safePending.id || it.idempotencyKey == safePending.idempotencyKey }) {
            existing.map {
                if (it.id == safePending.id || it.idempotencyKey == safePending.idempotencyKey) safePending else it
            }
        } else {
            existing + safePending
        }
        itemsFlow.value = updated
        persistToDisk(updated)
        safePending
    }

    suspend fun cancelQueued(transactionId: String, cancelledBy: String, reason: String): Boolean = mutex.withLock {
        val current = itemsFlow.value
        if (current.none { it.id == transactionId }) return@withLock false
        val updated = current.filterNot { it.id == transactionId }
        itemsFlow.value = updated
        persistToDisk(updated)
        true
    }

    suspend fun markSynced(transactionId: String) = mutex.withLock {
        val updated = itemsFlow.value.filterNot { it.id == transactionId }
        itemsFlow.value = updated
        persistToDisk(updated)
    }

    suspend fun syncWith(
        businessId: String,
        uploader: suspend (PaymentTransaction) -> Result<PaymentTransaction>
    ): Int {
        val toSync = mutex.withLock {
            itemsFlow.value.filter {
                it.businessId == businessId &&
                    it.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION
            }
        }
        var syncedCount = 0
        for (pending in toSync) {
            val res = uploader(pending)
            if (res.isSuccess) {
                markSynced(pending.id)
                syncedCount++
            }
        }
        return syncedCount
    }

    private fun loadFromDisk(): List<PaymentTransaction> {
        val file = queueFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText()
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                val items = (0 until itemsArr.length()).map { j ->
                    val it = itemsArr.getJSONObject(j)
                    SaleItem(
                        productId = it.optString("productId"),
                        productName = it.optString("productName"),
                        barcode = it.optString("barcode"),
                        quantity = it.optLong("quantity"),
                        unitPriceMmk = it.optLong("unitPriceMmk"),
                        lineTotalMmk = it.optLong("lineTotalMmk")
                    )
                }
                val memberArr = obj.optJSONArray("memberUids") ?: JSONArray()
                val memberUids = (0 until memberArr.length()).map { j -> memberArr.optString(j) }
                val createdTs = Timestamp(Date(obj.optLong("createdAtMs", System.currentTimeMillis())))
                PaymentTransaction(
                    id = obj.optString("id"),
                    businessId = obj.optString("businessId"),
                    branchId = obj.optString("branchId"),
                    branchName = obj.optString("branchName"),
                    ownerId = obj.optString("ownerId"),
                    memberUids = memberUids,
                    saleDraftId = obj.optString("saleDraftId"),
                    paymentMethod = obj.optString("paymentMethod", PaymentMethod.MM_QR.name),
                    items = items,
                    itemCount = obj.optLong("itemCount"),
                    subtotalMmk = obj.optLong("subtotalMmk"),
                    discountMmk = obj.optLong("discountMmk"),
                    taxMmk = obj.optLong("taxMmk"),
                    serviceChargeMmk = obj.optLong("serviceChargeMmk"),
                    amountMMK = obj.optLong("amountMMK"),
                    status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                    createdBy = obj.optString("createdBy"),
                    createdByName = obj.optString("createdByName"),
                    idempotencyKey = obj.optString("idempotencyKey"),
                    createdAt = createdTs,
                    updatedAt = createdTs,
                    isLocalOfflinePending = true
                )
            }
        }.getOrElse { emptyList() }
    }

    private suspend fun persistToDisk(items: List<PaymentTransaction>) {
        val file = queueFile ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                val arr = JSONArray()
                items.forEach { tx ->
                    arr.put(JSONObject().apply {
                        put("id", tx.id)
                        put("businessId", tx.businessId)
                        put("branchId", tx.branchId)
                        put("branchName", tx.branchName)
                        put("ownerId", tx.ownerId)
                        put("memberUids", JSONArray(tx.memberUids))
                        put("saleDraftId", tx.saleDraftId)
                        put("paymentMethod", tx.paymentMethod)
                        put("items", JSONArray().apply {
                            tx.items.forEach { line ->
                                put(JSONObject().apply {
                                    put("productId", line.productId)
                                    put("productName", line.productName)
                                    put("barcode", line.barcode)
                                    put("quantity", line.quantity)
                                    put("unitPriceMmk", line.unitPriceMmk)
                                    put("lineTotalMmk", line.lineTotalMmk)
                                })
                            }
                        })
                        put("itemCount", tx.itemCount)
                        put("subtotalMmk", tx.subtotalMmk)
                        put("discountMmk", tx.discountMmk)
                        put("taxMmk", tx.taxMmk)
                        put("serviceChargeMmk", tx.serviceChargeMmk)
                        put("amountMMK", tx.amountMMK)
                        put("status", PaymentTransactionStatus.PENDING_CONFIRMATION.name)
                        put("createdBy", tx.createdBy)
                        put("createdByName", tx.createdByName)
                        put("idempotencyKey", tx.idempotencyKey)
                        put("createdAtMs", tx.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                    })
                }
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(arr.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(arr.toString())
                    tmp.delete()
                }
            }
        }
    }
}
