package com.example.data

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class UserRole {
    OWNER,
    MANAGER,
    EMPLOYEE;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: EMPLOYEE
    }
}

enum class PaymentMethod {
    CASH,
    MM_QR,
    BANK_QR,
    SPLIT;

    val isMmQr: Boolean get() = this == MM_QR || this == BANK_QR

    companion object {
        fun fromRaw(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name == raw } ?: CASH
    }
}

enum class PaymentTransactionStatus {
    PENDING_CONFIRMATION,
    LOCAL_CONFIRMATION_PENDING_SYNC,
    COMPLETED,
    CANCELLED,
    EXPIRED,
    SYNC_FAILED,
    REFUNDED;

    companion object {
        fun fromRaw(raw: String?): PaymentTransactionStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_CONFIRMATION
    }
}

enum class SaleStatus {
    COMPLETED,
    PARTIALLY_REFUNDED,
    REFUNDED;

    companion object {
        fun fromRaw(raw: String?): SaleStatus =
            entries.firstOrNull { it.name == raw } ?: COMPLETED
    }
}

enum class StockMovementType {
    INITIAL,
    SALE,
    RESTOCK,
    ADJUSTMENT,
    REFUND,
    PURCHASE,
    DAMAGED;

    companion object {
        fun fromRaw(raw: String?): StockMovementType =
            entries.firstOrNull { it.name == raw } ?: ADJUSTMENT
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val businessId: String? = null,
    val branchId: String? = null,
    val role: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
}

@Keep
@IgnoreExtraProperties
data class Business(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val status: String = "ACTIVE",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val businessType: String = "Mini Mart",
    val address: String = "",
    val phone: String = "",
    val currency: String = "MMK",
    val timezone: String = "Asia/Yangon",
    val joinCode: String = "",
    val ownerName: String = "",
    val taxRatePercent: Long = 0L,
    val serviceChargePercent: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val resolvedOwnerUid: String
        get() = ownerUid.ifBlank { ownerId }
}

@Keep
@IgnoreExtraProperties
data class BusinessMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val businessId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val displayName: String = "",
    val email: String = "",
    val role: String = UserRole.EMPLOYEE.name,
    val branchId: String = "",
    val active: Boolean = true,
    val canConfirmMmQr: Boolean = false,
    val canManagePaymentSettings: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)

    @get:Exclude
    val hasMmQrConfirmPermission: Boolean
        get() = parsedRole == UserRole.OWNER || parsedRole == UserRole.MANAGER || canConfirmMmQr

    @get:Exclude
    val hasPaymentSettingsPermission: Boolean
        get() = parsedRole == UserRole.OWNER || canManagePaymentSettings
}

@Keep
@IgnoreExtraProperties
data class StaffInvite(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val email: String = "",
    val role: String = UserRole.EMPLOYEE.name,
    val branchId: String = "",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Branch(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val address: String = "",
    val phone: String = "",
    val mainBranch: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BusinessPaymentSettings(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val mmQrImageUrl: String? = null,
    val mmQrStoragePath: String? = null,
    val mmQrStorageBackend: String = QrStorageBackend.FIREBASE_STORAGE.name,
    val mmQrConfigured: Boolean = false,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val isUsable: Boolean
        get() = mmQrConfigured && !mmQrImageUrl.isNullOrBlank()
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val sku: String = "",
    val barcode: String = "",
    val category: String = "General",
    val unit: String = "pcs",
    val variants: List<String> = emptyList(),
    val imageUri: String? = null,
    val purchasePriceMmk: Long = 0L,
    val sellingPriceMmk: Long = 0L,
    val stockQuantity: Long = 0L,
    val minStockAlert: Long = 5L,
    val active: Boolean = true,
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val isOutOfStock: Boolean get() = stockQuantity <= 0L
    val isLowStock: Boolean get() = stockQuantity > 0L && stockQuantity <= minStockAlert
    val profitPerUnitMmk: Long get() = sellingPriceMmk - purchasePriceMmk
}

@Keep
@IgnoreExtraProperties
data class SaleItem(
    val productId: String = "",
    val productName: String = "",
    val barcode: String = "",
    val quantity: Long = 0L,
    val unitPriceMmk: Long = 0L,
    val lineTotalMmk: Long = 0L,
    val unitCostMmk: Long = 0L,
    val cogsMmk: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val branchName: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val saleDraftId: String = "",
    val paymentMethod: String = PaymentMethod.MM_QR.name,
    val items: List<SaleItem> = emptyList(),
    val itemCount: Long = 0L,
    val subtotalMmk: Long = 0L,
    val discountMmk: Long = 0L,
    val taxMmk: Long = 0L,
    val serviceChargeMmk: Long = 0L,
    val amountMMK: Long = 0L,
    val status: String = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
    val createdBy: String = "",
    val createdByName: String = "",
    val confirmedBy: String? = null,
    val confirmedByName: String? = null,
    val cancelledBy: String? = null,
    val cancelReason: String? = null,
    val completedSaleId: String? = null,
    val receiptNumber: String? = null,
    val idempotencyKey: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val confirmedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val isLocalOfflinePending: Boolean = false,
    @get:Exclude val localSyncError: String? = null,
    @get:Exclude val localConfirmedAtMillis: Long? = null,
    @get:Exclude val localRetryCount: Int = 0
) {
    @get:Exclude
    val parsedPaymentMethod: PaymentMethod get() = PaymentMethod.fromRaw(paymentMethod)

    @get:Exclude
    val parsedStatus: PaymentTransactionStatus get() = PaymentTransactionStatus.fromRaw(status)

    @get:Exclude
    val isWaitingForConfirmationSync: Boolean
        get() = parsedStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC ||
            parsedStatus == PaymentTransactionStatus.SYNC_FAILED
}

@Keep
@IgnoreExtraProperties
data class Sale(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val paymentTransactionId: String? = null,
    val idempotencyKey: String? = null,
    val receiptNumber: String = "",
    val items: List<SaleItem> = emptyList(),
    val itemCount: Long = 0L,
    val subtotalMmk: Long = 0L,
    val discountMmk: Long = 0L,
    val taxMmk: Long = 0L,
    val serviceChargeMmk: Long = 0L,
    val totalMmk: Long = 0L,
    val totalCogsMmk: Long? = null,
    val refundedAmountMmk: Long? = null,
    val customerId: String? = null,
    val customerName: String? = null,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val paymentReference: String? = null,
    val cashReceivedMmk: Long = 0L,
    val splitCashMmk: Long = 0L,
    val splitBankQrMmk: Long = 0L,
    val changeMmk: Long = 0L,
    val status: String = SaleStatus.COMPLETED.name,
    val cashierId: String = "",
    val cashierName: String = "",
    val refundedQuantities: Map<String, Long> = emptyMap(),
    val refundedBy: String? = null,
    val refundReason: String? = null,
    @ServerTimestamp val refundedAt: Timestamp? = null,
    @ServerTimestamp val completedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPaymentMethod: PaymentMethod get() = PaymentMethod.fromRaw(paymentMethod)
    val parsedStatus: SaleStatus get() = SaleStatus.fromRaw(status)

    fun alreadyRefundedQty(productId: String): Long =
        refundedQuantities[productId]?.coerceAtLeast(0L) ?: 0L

    fun remainingRefundableQty(productId: String): Long {
        if (parsedStatus == SaleStatus.REFUNDED) return 0L
        val sold = items.firstOrNull { it.productId == productId }?.quantity ?: 0L
        return (sold - alreadyRefundedQty(productId)).coerceAtLeast(0L)
    }

    val hasRemainingRefundableItems: Boolean
        get() = parsedStatus != SaleStatus.REFUNDED &&
            items.any { remainingRefundableQty(it.productId) > 0L }
}

@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val productId: String = "",
    val productName: String = "",
    val type: String = StockMovementType.ADJUSTMENT.name,
    val quantityDelta: Long = 0L,
    val previousStock: Long = 0L,
    val newStock: Long = 0L,
    val unitCostMmk: Long? = null,
    val referenceId: String? = null,
    val note: String? = null,
    val performedBy: String = "",
    val performedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedType: StockMovementType get() = StockMovementType.fromRaw(type)
}

enum class PurchasePaymentStatus {
    PAID,
    PARTIAL,
    UNPAID;

    companion object {
        fun fromRaw(raw: String?): PurchasePaymentStatus =
            entries.firstOrNull { it.name == raw } ?: PAID
    }
}

enum class ExpenseCategory(val labelEn: String, val labelMy: String) {
    RENT("Rent", "ဆိုင်ငှားခ"),
    UTILITIES("Utilities", "မီတာ/ရေဖိုး"),
    SALARIES("Salaries", "ဝန်ထမ်းလစာ"),
    MARKETING("Marketing", "ကြော်ငြာစရိတ်"),
    SUPPLIES("Store Supplies", "ဆိုင်သုံးပစ္စည်း"),
    TRANSPORT("Transport & Delivery", "သယ်ယူပို့ဆောင်ခ"),
    MAINTENANCE("Maintenance", "ပြုပြင်ထိန်းသိမ်းစရိတ်"),
    TAX_FEE("Tax & License Fees", "အခွန်နှင့်လိုင်စင်"),
    OTHER("Other Expense", "အခြားအသုံးစရိတ်");

    companion object {
        fun fromRaw(raw: String?): ExpenseCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

@Keep
@IgnoreExtraProperties
data class Supplier(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val note: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PurchaseItem(
    val productId: String = "",
    val productName: String = "",
    val quantity: Long = 0L,
    val unitCostMmk: Long = 0L,
    val lineTotalMmk: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class Purchase(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val supplierId: String = "",
    val supplierName: String = "",
    val invoiceNumber: String = "",
    val items: List<PurchaseItem> = emptyList(),
    val totalCostMmk: Long = 0L,
    val paidAmountMmk: Long = 0L,
    val outstandingAmountMmk: Long = 0L,
    val paymentStatus: String = PurchasePaymentStatus.PAID.name,
    val note: String = "",
    val recordedBy: String = "",
    val recordedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val parsedPaymentStatus: PurchasePaymentStatus
        get() = PurchasePaymentStatus.fromRaw(paymentStatus)
}

@Keep
@IgnoreExtraProperties
data class OperatingExpense(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val category: String = ExpenseCategory.OTHER.name,
    val title: String = "",
    val amountMmk: Long = 0L,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val note: String = "",
    val incurredAtMs: Long = 0L,
    val recordedBy: String = "",
    val recordedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val parsedCategory: ExpenseCategory
        get() = ExpenseCategory.fromRaw(category)

    @get:Exclude
    val effectiveTimestampMs: Long
        get() = incurredAtMs.takeIf { it > 0L } ?: createdAt?.toDate()?.time ?: 0L
}

@Keep
@IgnoreExtraProperties
data class CustomerRecord(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val notes: String = "",
    val totalSpentMmk: Long = 0L,
    val visitCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogEntry(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val actorUid: String = "",
    val actorName: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class CartItem(
    val product: Product,
    val quantity: Long
) {
    val lineTotalMmk: Long get() = product.sellingPriceMmk * quantity
}

data class DailySalesPoint(
    val dayLabel: String,
    val totalMmk: Long,
    val transactionCount: Int
)

object PresetProductImages {
    const val COCA_COLA = "preset:coca_cola"
    const val WATER = "preset:water"
    const val NOODLES = "preset:noodles"

    @DrawableRes
    fun resolveDrawable(imageUri: String?): Int? = when (imageUri) {
        COCA_COLA -> R.drawable.img_prod_coca_cola_1797683744231
        WATER -> R.drawable.img_prod_water_1797683743962
        NOODLES -> R.drawable.img_prod_noodles_1797683743476
        else -> null
    }
}
