package com.example.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Generates a portable, owner-scoped JSON backup of all business records (Business profile,
 * Branches, Products, Sales, Stock Movements, and Payment Transactions) and writes it via
 * Android Storage Access Framework (zero storage permissions required).
 */
object BusinessBackupExporter {

    fun buildBackupFileName(businessName: String, nowMs: Long = System.currentTimeMillis()): String {
        val safeBiz = businessName.trim()
            .replace(Regex("[^a-zA-Z0-9]+"), "_")
            .trim('_')
            .take(30)
            .ifBlank { "MyPOS" }
        val fmt = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "MyPOS_Backup_${safeBiz}_${fmt.format(Date(nowMs))}.json"
    }

    fun buildBackupJson(
        ownerUid: String,
        ownerEmail: String,
        ownerDisplayName: String,
        business: Business,
        branches: List<Branch>,
        products: List<Product>,
        sales: List<Sale>,
        stockMovements: List<StockMovement>,
        paymentTransactions: List<PaymentTransaction>,
        exportedAtMs: Long = System.currentTimeMillis()
    ): String {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val root = JSONObject().apply {
            put("backupVersion", 1)
            put("app", "My POS")
            put("exportedAtUtc", isoFmt.format(Date(exportedAtMs)))
            put("exportedAtMs", exportedAtMs)
            put("ownerAccount", JSONObject().apply {
                put("ownerUid", ownerUid)
                put("ownerEmail", ownerEmail)
                put("displayName", ownerDisplayName)
            })
            put("business", JSONObject().apply {
                put("id", business.id)
                put("ownerId", business.ownerId)
                put("ownerUid", business.resolvedOwnerUid)
                put("ownerEmail", business.ownerEmail.ifBlank { ownerEmail })
                put("status", business.status.ifBlank { "ACTIVE" })
                put("name", business.name)
                put("businessType", business.businessType)
                put("address", business.address)
                put("phone", business.phone)
                put("currency", business.currency)
                put("ownerName", business.ownerName)
                put("taxRatePercent", business.taxRatePercent)
                put("serviceChargePercent", business.serviceChargePercent)
            })
            put("summary", JSONObject().apply {
                put("branchCount", branches.size)
                put("productCount", products.size)
                put("saleCount", sales.size)
                put("stockMovementCount", stockMovements.size)
                put("paymentTransactionCount", paymentTransactions.size)
            })
            put("branches", JSONArray().apply {
                branches.forEach { br ->
                    put(JSONObject().apply {
                        put("id", br.id)
                        put("name", br.name)
                        put("address", br.address)
                        put("phone", br.phone)
                        put("mainBranch", br.mainBranch)
                    })
                }
            })
            put("products", JSONArray().apply {
                products.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("branchId", p.branchId)
                        put("name", p.name)
                        put("sku", p.sku)
                        put("barcode", p.barcode)
                        put("category", p.category)
                        put("unit", p.unit)
                        put("purchasePriceMmk", p.purchasePriceMmk)
                        put("sellingPriceMmk", p.sellingPriceMmk)
                        put("stockQuantity", p.stockQuantity)
                        put("minStockAlert", p.minStockAlert)
                        put("active", p.active)
                        put("archived", p.archived)
                    })
                }
            })
            put("sales", JSONArray().apply {
                sales.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("branchId", s.branchId)
                        put("receiptNumber", s.receiptNumber)
                        put("itemCount", s.itemCount)
                        put("subtotalMmk", s.subtotalMmk)
                        put("discountMmk", s.discountMmk)
                        put("taxMmk", s.taxMmk)
                        put("serviceChargeMmk", s.serviceChargeMmk)
                        put("totalMmk", s.totalMmk)
                        put("paymentMethod", s.paymentMethod)
                        put("status", s.status)
                        put("cashierName", s.cashierName)
                        put("createdAtMs", s.createdAt?.toDate()?.time ?: 0L)
                        put("items", JSONArray().apply {
                            s.items.forEach { item ->
                                put(JSONObject().apply {
                                    put("productId", item.productId)
                                    put("productName", item.productName)
                                    put("quantity", item.quantity)
                                    put("unitPriceMmk", item.unitPriceMmk)
                                    put("lineTotalMmk", item.lineTotalMmk)
                                })
                            }
                        })
                    })
                }
            })
            put("stockMovements", JSONArray().apply {
                stockMovements.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("branchId", m.branchId)
                        put("productId", m.productId)
                        put("productName", m.productName)
                        put("type", m.type)
                        put("quantityDelta", m.quantityDelta)
                        put("previousStock", m.previousStock)
                        put("newStock", m.newStock)
                        put("note", m.note.orEmpty())
                        put("createdAtMs", m.createdAt?.toDate()?.time ?: 0L)
                    })
                }
            })
            put("paymentTransactions", JSONArray().apply {
                paymentTransactions.forEach { tx ->
                    put(JSONObject().apply {
                        put("id", tx.id)
                        put("branchId", tx.branchId)
                        put("paymentMethod", tx.paymentMethod)
                        put("amountMMK", tx.amountMMK)
                        put("status", tx.status)
                        put("receiptNumber", tx.receiptNumber.orEmpty())
                        put("createdAtMs", tx.createdAt?.toDate()?.time ?: 0L)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun writeBackupToUri(context: Context, uri: Uri, backupJson: String): Result<Int> = runCatching {
        val bytes = backupJson.toByteArray(Charsets.UTF_8)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: throw IllegalStateException("Unable to open selected backup file for writing.")
        bytes.size
    }
}
