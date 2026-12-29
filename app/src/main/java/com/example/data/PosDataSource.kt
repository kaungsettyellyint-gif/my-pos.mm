package com.example.data

import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.Flow

class InsufficientStockException(
    val productName: String,
    val available: Long,
    val requested: Long
) : Exception("Insufficient stock for $productName (available: $available, requested: $requested)")

class DuplicateBarcodeException(
    val barcode: String,
    val existingProductName: String
) : Exception("Barcode '$barcode' is already assigned to '$existingProductName'")

class UnauthorizedPaymentActionException(
    message: String
) : Exception(message)

class MmQrNotConfiguredException :
    Exception("MM QR has not been configured by the business owner.")

/**
 * Unified POS data contract implemented by:
 * - [PosRepository]: Real Firebase Cloud Firestore backend for authenticated Google users
 * - [LocalPreviewPosRepository]: Debug-only local persisted demo store for AI Studio Preview Mode
 */
interface PosDataSource {
    suspend fun ensureFirebaseConnected(businessId: String? = null): Result<Unit> = Result.success(Unit)

    fun observeUserProfile(userId: String): Flow<UserProfile?>
    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit>

    suspend fun createBusinessWithSetup(
        businessName: String,
        businessType: String,
        address: String,
        phone: String,
        mainBranchName: String,
        ownerName: String,
        preloadDemoMart: Boolean
    ): Result<String>

    suspend fun joinBusinessAsEmployee(businessIdInput: String, displayName: String): Result<Unit>

    fun observeBusiness(businessId: String): Flow<Business?>
    fun observeBranches(businessId: String): Flow<List<Branch>>
    fun observeMembers(businessId: String): Flow<List<BusinessMember>>
    fun observeInvites(businessId: String): Flow<List<StaffInvite>>
    fun observeProducts(businessId: String): Flow<List<Product>>
    fun observeSales(businessId: String): Flow<List<Sale>>
    fun observeStockMovements(businessId: String): Flow<List<StockMovement>>
    fun observePaymentSettings(businessId: String): Flow<List<BusinessPaymentSettings>>
    fun observePaymentTransactions(businessId: String): Flow<List<PaymentTransaction>>

    suspend fun updateBusinessProfile(
        businessId: String,
        name: String,
        businessType: String,
        address: String,
        phone: String,
        ownerName: String,
        taxRatePercent: Long = 0L,
        serviceChargePercent: Long = 0L
    ): Result<Unit>

    suspend fun addBranch(
        business: Business,
        name: String,
        address: String,
        phone: String
    ): Result<Unit>

    suspend fun inviteEmployee(
        business: Business,
        branchId: String,
        emailInput: String
    ): Result<Unit>

    suspend fun saveBusinessPaymentSettings(
        business: Business,
        branchId: String,
        mmQrImageUrl: String?,
        mmQrConfigured: Boolean,
        actorRole: UserRole = UserRole.OWNER,
        hasPaymentSettingsPermission: Boolean = true,
        mmQrStoragePath: String? = null,
        mmQrStorageBackend: String = QrStorageBackend.FIREBASE_STORAGE.name
    ): Result<BusinessPaymentSettings>

    suspend fun saveProduct(
        business: Business,
        branchId: String,
        existingProduct: Product?,
        name: String,
        sku: String,
        barcode: String,
        category: String,
        unit: String,
        variants: List<String>,
        imageUri: String?,
        purchasePriceMmk: Long,
        sellingPriceMmk: Long,
        stockQuantity: Long,
        minStockAlert: Long,
        performedByName: String
    ): Result<Unit>

    suspend fun setProductArchived(
        businessId: String,
        productId: String,
        archived: Boolean
    ): Result<Unit>

    suspend fun deleteProduct(businessId: String, productId: String): Result<Unit>

    suspend fun completeSaleTransaction(
        business: Business,
        branchId: String,
        saleId: String,
        cartItems: List<CartItem>,
        discountMmk: Long,
        paymentMethod: PaymentMethod,
        cashReceivedMmk: Long,
        splitCashMmk: Long = 0L,
        splitBankQrMmk: Long = 0L,
        paymentReference: String?,
        cashierName: String
    ): Result<Sale>

    suspend fun createPendingMmQrPayment(
        business: Business,
        branchId: String,
        branchName: String,
        transactionId: String,
        saleDraftId: String,
        idempotencyKey: String,
        cartItems: List<CartItem>,
        discountMmk: Long,
        cashierName: String
    ): Result<PaymentTransaction>

    suspend fun syncPendingMmQrPayment(
        business: Business,
        pendingTx: PaymentTransaction
    ): Result<PaymentTransaction>

    suspend fun confirmMmQrPaymentTransaction(
        business: Business,
        paymentTransaction: PaymentTransaction,
        confirmerRole: UserRole,
        hasConfirmPermission: Boolean,
        confirmerName: String
    ): Result<Sale>

    suspend fun cancelPendingMmQrPayment(
        business: Business,
        paymentTransactionId: String,
        reason: String
    ): Result<Unit>

    suspend fun expirePendingMmQrPayment(
        business: Business,
        paymentTransactionId: String
    ): Result<Unit>

    suspend fun refundSaleTransaction(
        business: Business,
        sale: Sale,
        returnedQuantities: Map<String, Long>,
        reason: String,
        performedByName: String
    ): Result<Sale>

    suspend fun updateStockTransaction(
        business: Business,
        product: Product,
        type: StockMovementType,
        targetOrDeltaQuantity: Long,
        note: String,
        performedByName: String
    ): Result<Unit>

    // --- BUSINESS INTELLIGENCE: SUPPLIERS, PURCHASES, EXPENSES, CUSTOMERS & AUDIT LOGS ---
    fun observeSuppliers(businessId: String): Flow<List<Supplier>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observePurchases(businessId: String): Flow<List<Purchase>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeExpenses(businessId: String): Flow<List<OperatingExpense>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeCustomers(businessId: String): Flow<List<CustomerRecord>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeAuditLogs(businessId: String): Flow<List<AuditLogEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun saveSupplier(
        business: Business,
        existing: Supplier?,
        name: String,
        phone: String,
        email: String,
        address: String,
        note: String
    ): Result<Supplier> = Result.failure(UnsupportedOperationException("Suppliers not configured"))

    suspend fun deleteSupplier(businessId: String, supplierId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Suppliers not configured"))

    suspend fun recordPurchaseTransaction(
        business: Business,
        branchId: String,
        supplierId: String,
        supplierName: String,
        invoiceNumber: String,
        items: List<PurchaseItem>,
        paidAmountMmk: Long,
        note: String,
        recordedByName: String
    ): Result<Purchase> = Result.failure(UnsupportedOperationException("Purchases not configured"))

    suspend fun settlePurchasePayment(
        business: Business,
        purchaseId: String,
        additionalPaymentMmk: Long,
        note: String
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Purchases not configured"))

    suspend fun saveOperatingExpense(
        business: Business,
        branchId: String,
        existing: OperatingExpense?,
        category: ExpenseCategory,
        title: String,
        amountMmk: Long,
        paymentMethod: PaymentMethod,
        note: String,
        incurredAtMs: Long,
        recordedByName: String
    ): Result<OperatingExpense> = Result.failure(UnsupportedOperationException("Expenses not configured"))

    suspend fun deleteOperatingExpense(businessId: String, expenseId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Expenses not configured"))

    suspend fun saveCustomer(
        business: Business,
        existing: CustomerRecord?,
        name: String,
        phone: String,
        email: String,
        address: String,
        notes: String
    ): Result<CustomerRecord> = Result.failure(UnsupportedOperationException("Customers not configured"))

    suspend fun deleteCustomer(businessId: String, customerId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Customers not configured"))
}
