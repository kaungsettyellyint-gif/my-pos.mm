package com.example.data

import android.content.Context
import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Debug/AI Studio Preview ONLY local persistent implementation of [PosDataSource].
 *
 * Strictly gated behind `BuildConfig.DEBUG` in [MainActivity] and [PreferencesRepository].
 * Never used in release/production builds and never impersonates Firebase Authentication.
 * Stores state in app-private JSON file so preview edits, sales, stock deductions, and
 * refunds persist cleanly across preview refreshes and app restarts.
 */
class LocalPreviewPosRepository(
    private val persistenceFile: File? = null
) : PosDataSource {

    companion object {
        const val PREVIEW_UID = "preview_owner_kaungsettyellyint"
        const val PREVIEW_EMAIL = "kaungsettyellyint@gmail.com"
        const val PREVIEW_DISPLAY_NAME = "Kaung Sett (Preview Owner)"
        const val PREVIEW_BUSINESS_ID = "biz_preview_demo_mart"
        const val PREVIEW_BRANCH_ID = "br_preview_main"
        private const val TAG = "PreviewPosRepo"

        fun create(context: Context): LocalPreviewPosRepository {
            val file = File(context.applicationContext.filesDir, "mypos_preview_state_v1.json")
            return LocalPreviewPosRepository(file)
        }
    }

    private data class StoreState(
        val profile: UserProfile,
        val business: Business,
        val branches: List<Branch>,
        val members: List<BusinessMember>,
        val invites: List<StaffInvite>,
        val products: List<Product>,
        val sales: List<Sale>,
        val movements: List<StockMovement>,
        val paymentSettings: List<BusinessPaymentSettings> = emptyList(),
        val paymentTransactions: List<PaymentTransaction> = emptyList(),
        val suppliers: List<Supplier> = emptyList(),
        val purchases: List<Purchase> = emptyList(),
        val expenses: List<OperatingExpense> = emptyList(),
        val customers: List<CustomerRecord> = emptyList(),
        val auditLogs: List<AuditLogEntry> = emptyList()
    )

    private val mutex = Mutex()
    private val stateFlow: MutableStateFlow<StoreState> = MutableStateFlow(loadOrSeedState())

    private fun generateSafeId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private fun generateReceiptNumber(): String {
        val datePart = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val suffix = (1000..9999).random()
        return "MP-$datePart-$suffix"
    }

    // --- OBSERVERS ---

    override fun observeUserProfile(userId: String): Flow<UserProfile?> =
        stateFlow.map { it.profile }

    override suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> = Result.success(Unit)

    override fun observeBusiness(businessId: String): Flow<Business?> =
        stateFlow.map { if (it.business.id == businessId) it.business else null }

    override fun observeBranches(businessId: String): Flow<List<Branch>> =
        stateFlow.map { it.branches.sortedByDescending { b -> b.mainBranch } }

    override fun observeMembers(businessId: String): Flow<List<BusinessMember>> =
        stateFlow.map { it.members.sortedBy { m -> m.role } }

    override fun observeInvites(businessId: String): Flow<List<StaffInvite>> =
        stateFlow.map { it.invites.asReversed().sortedByDescending { i -> i.createdAt ?: Timestamp(0, 0) } }

    override fun observeProducts(businessId: String): Flow<List<Product>> =
        stateFlow.map { it.products.sortedBy { p -> p.name.lowercase(Locale.US) } }

    override fun observeSales(businessId: String): Flow<List<Sale>> =
        stateFlow.map { it.sales.asReversed().sortedByDescending { s -> s.createdAt ?: Timestamp(0, 0) } }

    override fun observeStockMovements(businessId: String): Flow<List<StockMovement>> =
        stateFlow.map { it.movements.asReversed().sortedByDescending { m -> m.createdAt ?: Timestamp(0, 0) } }

    override fun observePaymentSettings(businessId: String): Flow<List<BusinessPaymentSettings>> =
        stateFlow.map { it.paymentSettings.filter { s -> s.businessId == businessId } }

    override fun observePaymentTransactions(businessId: String): Flow<List<PaymentTransaction>> =
        stateFlow.map {
            it.paymentTransactions
                .filter { tx -> tx.businessId == businessId }
                .asReversed()
                .sortedByDescending { tx -> tx.createdAt ?: Timestamp(0, 0) }
        }

    override fun observeSuppliers(businessId: String): Flow<List<Supplier>> =
        stateFlow.map { it.suppliers.sortedBy { s -> s.name.lowercase(Locale.US) } }

    override fun observePurchases(businessId: String): Flow<List<Purchase>> =
        stateFlow.map { it.purchases.asReversed().sortedByDescending { p -> p.createdAt ?: Timestamp(0, 0) } }

    override fun observeExpenses(businessId: String): Flow<List<OperatingExpense>> =
        stateFlow.map { it.expenses.asReversed().sortedByDescending { e -> e.effectiveTimestampMs } }

    override fun observeCustomers(businessId: String): Flow<List<CustomerRecord>> =
        stateFlow.map { it.customers.sortedBy { c -> c.name.lowercase(Locale.US) } }

    override fun observeAuditLogs(businessId: String): Flow<List<AuditLogEntry>> =
        stateFlow.map { it.auditLogs.asReversed().sortedByDescending { a -> a.createdAt ?: Timestamp(0, 0) } }

    // --- BUSINESS, BRANCH & STAFF ---

    override suspend fun createBusinessWithSetup(
        businessName: String,
        businessType: String,
        address: String,
        phone: String,
        mainBranchName: String,
        ownerName: String,
        preloadDemoMart: Boolean
    ): Result<String> = Result.success(stateFlow.value.business.id)

    override suspend fun joinBusinessAsEmployee(businessIdInput: String, displayName: String): Result<Unit> =
        Result.failure(IllegalStateException("Employee invite join requires a real Google Sign-In session."))

    override suspend fun updateBusinessProfile(
        businessId: String,
        name: String,
        businessType: String,
        address: String,
        phone: String,
        ownerName: String,
        taxRatePercent: Long,
        serviceChargePercent: Long
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Business name is required" }
            val now = Timestamp.now()
            val cur = stateFlow.value
            val updated = cur.business.copy(
                name = cleanName,
                businessType = businessType.trim().ifBlank { "Mini Mart" }.take(80),
                address = address.trim().take(300),
                phone = phone.trim().take(40),
                ownerName = ownerName.trim().ifBlank { "Owner" }.take(100),
                taxRatePercent = taxRatePercent.coerceIn(0L, 50L),
                serviceChargePercent = serviceChargePercent.coerceIn(0L, 50L),
                updatedAt = now
            )
            commitState(cur.copy(business = updated))
        }
    }

    override suspend fun addBranch(
        business: Business,
        name: String,
        address: String,
        phone: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(100)
            require(cleanName.isNotBlank()) { "Branch name is required" }
            val now = Timestamp.now()
            val cur = stateFlow.value
            val branch = Branch(
                id = generateSafeId("br"),
                businessId = business.id,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                name = cleanName,
                address = address.trim().take(300),
                phone = phone.trim().take(40),
                mainBranch = false,
                createdAt = now,
                updatedAt = now
            )
            commitState(cur.copy(branches = cur.branches + branch))
        }
    }

    override suspend fun inviteEmployee(
        business: Business,
        branchId: String,
        emailInput: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val normalizedEmail = emailInput.trim().lowercase(Locale.US)
            require(normalizedEmail.contains("@") && normalizedEmail.length in 3..150) {
                "Valid employee Google email required"
            }
            val now = Timestamp.now()
            val cur = stateFlow.value
            val invite = StaffInvite(
                id = normalizedEmail,
                businessId = business.id,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                email = normalizedEmail,
                role = UserRole.EMPLOYEE.name,
                branchId = branchId,
                status = "PENDING",
                createdAt = now,
                updatedAt = now
            )
            val filtered = cur.invites.filterNot { it.email.equals(normalizedEmail, ignoreCase = true) }
            commitState(cur.copy(invites = filtered + invite))
        }
    }

    override suspend fun saveBusinessPaymentSettings(
        business: Business,
        branchId: String,
        mmQrImageUrl: String?,
        mmQrConfigured: Boolean,
        actorRole: UserRole,
        hasPaymentSettingsPermission: Boolean,
        mmQrStoragePath: String?,
        mmQrStorageBackend: String
    ): Result<BusinessPaymentSettings> = mutex.withLock {
        runCatching {
            if (actorRole != UserRole.OWNER && !hasPaymentSettingsPermission) {
                throw UnauthorizedPaymentActionException(
                    "Only business owners or authorized managers can update MM QR payment settings."
                )
            }
            val cleanBranch = branchId.trim().ifBlank { "default" }.take(64)
            val rawUrl = mmQrImageUrl?.trim()?.takeIf { it.isNotBlank() }
            val cleanUrl = if (rawUrl != null) {
                val isValid = (rawUrl.startsWith("https://") && rawUrl.length <= 2_000) ||
                    (rawUrl.startsWith("file://") && rawUrl.length <= 2_000) ||
                    ((rawUrl.startsWith("data:image/png;base64,") ||
                        rawUrl.startsWith("data:image/jpeg;base64,")) && rawUrl.length <= 800_000)
                if (!isValid) {
                    throw IllegalArgumentException("Invalid MM QR image reference.")
                }
                rawUrl
            } else {
                null
            }
            val isConfigured = mmQrConfigured && !cleanUrl.isNullOrBlank()
            val cleanPath = if (isConfigured) mmQrStoragePath?.trim()?.takeIf { it.isNotBlank() }?.take(300) else null
            val validBackend = runCatching { QrStorageBackend.valueOf(mmQrStorageBackend) }
                .getOrDefault(QrStorageBackend.LOCAL_PREVIEW).name
            val now = Timestamp.now()
            val cur = stateFlow.value
            val setting = BusinessPaymentSettings(
                id = cleanBranch,
                businessId = business.id,
                branchId = cleanBranch,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                mmQrImageUrl = if (isConfigured) cleanUrl else null,
                mmQrStoragePath = cleanPath,
                mmQrStorageBackend = validBackend,
                mmQrConfigured = isConfigured,
                updatedBy = PREVIEW_UID,
                updatedAt = now
            )
            val updated = cur.paymentSettings.filterNot { it.id == cleanBranch } + setting
            commitState(cur.copy(paymentSettings = updated))
            setting
        }
    }

    // --- PRODUCT MANAGEMENT (WITH DUPLICATE BARCODE GUARD & ARCHIVING) ---

    override suspend fun saveProduct(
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
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Product name is required" }
            val cleanSku = sku.trim().take(64)
            val cleanBarcode = barcode.trim().take(64)
            val cleanCategory = category.trim().ifBlank { "General" }.take(60)
            val cleanUnit = unit.trim().ifBlank { "pcs" }.take(24)
            val cleanVariants = variants.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(20)
            val safePurchase = purchasePriceMmk.coerceIn(0L, 1_000_000_000L)
            val safeSelling = sellingPriceMmk.coerceIn(0L, 1_000_000_000L)
            val safeStock = stockQuantity.coerceIn(0L, 10_000_000L)
            val safeAlert = minStockAlert.coerceIn(0L, 1_000_000L)
            val cleanImage = imageUri?.trim()?.takeIf { it.isNotBlank() }?.take(500)

            val cur = stateFlow.value
            if (cleanBarcode.isNotBlank()) {
                val duplicate = cur.products.firstOrNull { p ->
                    p.id != existingProduct?.id &&
                        !p.archived &&
                        p.barcode.equals(cleanBarcode, ignoreCase = true)
                }
                if (duplicate != null) {
                    throw DuplicateBarcodeException(cleanBarcode, duplicate.name)
                }
            }

            val now = Timestamp.now()
            if (existingProduct == null) {
                val productId = generateSafeId("prd")
                val product = Product(
                    id = productId,
                    businessId = business.id,
                    branchId = branchId,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    name = cleanName,
                    sku = cleanSku,
                    barcode = cleanBarcode,
                    category = cleanCategory,
                    unit = cleanUnit,
                    variants = cleanVariants,
                    imageUri = cleanImage,
                    purchasePriceMmk = safePurchase,
                    sellingPriceMmk = safeSelling,
                    stockQuantity = safeStock,
                    minStockAlert = safeAlert,
                    active = true,
                    archived = false,
                    createdAt = now,
                    updatedAt = now
                )
                val newMovements = if (safeStock > 0L) {
                    cur.movements + StockMovement(
                        id = generateSafeId("mov"),
                        businessId = business.id,
                        branchId = branchId,
                        ownerId = business.ownerId,
                        memberUids = business.memberUids,
                        productId = productId,
                        productName = cleanName,
                        type = StockMovementType.INITIAL.name,
                        quantityDelta = safeStock,
                        previousStock = 0L,
                        newStock = safeStock,
                        note = "Initial product creation",
                        performedBy = PREVIEW_UID,
                        performedByName = performedByName.take(100),
                        createdAt = now
                    )
                } else cur.movements
                commitState(cur.copy(products = cur.products + product, movements = newMovements))
            } else {
                val current = cur.products.firstOrNull { it.id == existingProduct.id }
                    ?: throw IllegalStateException("Product not found")
                val delta = safeStock - current.stockQuantity
                val updatedProduct = current.copy(
                    name = cleanName,
                    sku = cleanSku,
                    barcode = cleanBarcode,
                    category = cleanCategory,
                    unit = cleanUnit,
                    variants = cleanVariants,
                    imageUri = cleanImage,
                    purchasePriceMmk = safePurchase,
                    sellingPriceMmk = safeSelling,
                    stockQuantity = safeStock,
                    minStockAlert = safeAlert,
                    updatedAt = now
                )
                val updatedProducts = cur.products.map { if (it.id == existingProduct.id) updatedProduct else it }
                val newMovements = if (delta != 0L) {
                    cur.movements + StockMovement(
                        id = generateSafeId("mov"),
                        businessId = business.id,
                        branchId = current.branchId,
                        ownerId = business.ownerId,
                        memberUids = business.memberUids,
                        productId = current.id,
                        productName = cleanName,
                        type = StockMovementType.ADJUSTMENT.name,
                        quantityDelta = delta,
                        previousStock = current.stockQuantity,
                        newStock = safeStock,
                        note = "Edited from product details",
                        performedBy = PREVIEW_UID,
                        performedByName = performedByName.take(100),
                        createdAt = now
                    )
                } else cur.movements
                commitState(cur.copy(products = updatedProducts, movements = newMovements))
            }
        }
    }

    override suspend fun setProductArchived(
        businessId: String,
        productId: String,
        archived: Boolean
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            val now = Timestamp.now()
            val updated = cur.products.map { p ->
                if (p.id == productId) p.copy(archived = archived, active = !archived, updatedAt = now) else p
            }
            commitState(cur.copy(products = updated))
        }
    }

    override suspend fun deleteProduct(businessId: String, productId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            commitState(cur.copy(products = cur.products.filterNot { it.id == productId }))
        }
    }

    // --- ATOMIC IDEMPOTENT CHECKOUT ---

    override suspend fun completeSaleTransaction(
        business: Business,
        branchId: String,
        saleId: String,
        cartItems: List<CartItem>,
        discountMmk: Long,
        paymentMethod: PaymentMethod,
        cashReceivedMmk: Long,
        splitCashMmk: Long,
        splitBankQrMmk: Long,
        paymentReference: String?,
        cashierName: String
    ): Result<Sale> = mutex.withLock {
        runCatching {
            require(cartItems.isNotEmpty()) { "Cart cannot be empty" }
            require(saleId.isNotBlank()) { "Sale ID required for idempotency" }

            val cur = stateFlow.value
            // 1. Idempotency guard: never double-deduct on retried saleId
            cur.sales.firstOrNull { it.id == saleId }?.let { existingSale ->
                return@runCatching existingSale
            }

            // 2. Validate authoritative stock for every item before any mutation
            val productMap = cur.products.associateBy { it.id }.toMutableMap()
            val saleItems = mutableListOf<SaleItem>()
            val newMovements = mutableListOf<StockMovement>()
            val now = Timestamp.now()
            val receiptNumber = generateReceiptNumber()
            val cleanCashier = cashierName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100)
            val cleanRef = paymentReference?.trim()?.takeIf { it.isNotBlank() }?.take(120)

            var subtotal = 0L
            var totalCogs = 0L
            var itemCount = 0L

            for (cartItem in cartItems) {
                val prod = productMap[cartItem.product.id]
                    ?: throw IllegalStateException("Product not found: ${cartItem.product.name}")
                require(cartItem.quantity > 0L) { "Invalid quantity for ${prod.name}" }
                if (prod.stockQuantity < cartItem.quantity) {
                    throw InsufficientStockException(prod.name, prod.stockQuantity, cartItem.quantity)
                }
                val effectiveUnitPrice = cartItem.product.sellingPriceMmk
                    .takeIf { it in 1L..1_000_000_000L } ?: prod.sellingPriceMmk
                val unitCost = prod.purchasePriceMmk.coerceAtLeast(0L)
                val lineTotal = effectiveUnitPrice * cartItem.quantity
                val lineCogs = unitCost * cartItem.quantity
                subtotal += lineTotal
                totalCogs += lineCogs
                itemCount += cartItem.quantity
                saleItems.add(
                    SaleItem(
                        productId = prod.id,
                        productName = prod.name,
                        barcode = prod.barcode,
                        quantity = cartItem.quantity,
                        unitPriceMmk = effectiveUnitPrice,
                        lineTotalMmk = lineTotal,
                        unitCostMmk = unitCost,
                        cogsMmk = lineCogs
                    )
                )
            }

            // 3. Exact integer MMK totals + payment validation
            val totals = PosPricingCalculator.calculateTotals(
                subtotalMmk = subtotal,
                discountMmk = discountMmk,
                taxRatePercent = cur.business.taxRatePercent,
                serviceChargePercent = cur.business.serviceChargePercent
            )
            val settlement = PosPricingCalculator.validatePayment(
                method = paymentMethod,
                totalMmk = totals.totalMmk,
                cashReceivedMmk = cashReceivedMmk,
                splitCashMmk = splitCashMmk,
                splitBankQrMmk = splitBankQrMmk
            )

            // 4. Commit stock deductions + movements atomically
            for (line in saleItems) {
                val prod = productMap.getValue(line.productId)
                val prevStock = prod.stockQuantity
                val nextStock = prevStock - line.quantity
                productMap[line.productId] = prod.copy(stockQuantity = nextStock, updatedAt = now)
                newMovements.add(
                    StockMovement(
                        id = "${saleId}_${line.productId}".take(128),
                        businessId = business.id,
                        branchId = branchId,
                        ownerId = business.ownerId,
                        memberUids = business.memberUids,
                        productId = line.productId,
                        productName = line.productName,
                        type = StockMovementType.SALE.name,
                        quantityDelta = -line.quantity,
                        previousStock = prevStock,
                        newStock = nextStock,
                        referenceId = saleId,
                        note = "Sale $receiptNumber",
                        performedBy = PREVIEW_UID,
                        performedByName = cleanCashier,
                        createdAt = now
                    )
                )
            }

            val paymentTxId = if (paymentMethod == PaymentMethod.CASH) "ptx_$saleId".take(128) else null
            val completedSale = Sale(
                id = saleId,
                businessId = business.id,
                branchId = branchId,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                receiptNumber = receiptNumber,
                items = saleItems,
                itemCount = itemCount,
                subtotalMmk = totals.subtotalMmk,
                discountMmk = totals.discountMmk,
                taxMmk = totals.taxMmk,
                serviceChargeMmk = totals.serviceChargeMmk,
                totalMmk = totals.totalMmk,
                totalCogsMmk = totalCogs,
                refundedAmountMmk = 0L,
                paymentMethod = paymentMethod.name,
                paymentReference = cleanRef,
                paymentTransactionId = paymentTxId,
                idempotencyKey = saleId,
                cashReceivedMmk = settlement.cashReceivedMmk,
                splitCashMmk = settlement.splitCashMmk,
                splitBankQrMmk = settlement.splitBankQrMmk,
                changeMmk = settlement.changeMmk,
                status = SaleStatus.COMPLETED.name,
                cashierId = PREVIEW_UID,
                cashierName = cleanCashier,
                refundedQuantities = emptyMap(),
                createdAt = now,
                completedAt = now,
                updatedAt = now
            )

            val branchName = cur.branches.firstOrNull { it.id == branchId }?.name.orEmpty()
            val newPaymentTransactions = if (paymentTxId != null) {
                cur.paymentTransactions + PaymentTransaction(
                    id = paymentTxId,
                    businessId = business.id,
                    branchId = branchId,
                    branchName = branchName,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    saleDraftId = saleId,
                    paymentMethod = paymentMethod.name,
                    items = saleItems,
                    itemCount = itemCount,
                    subtotalMmk = totals.subtotalMmk,
                    discountMmk = totals.discountMmk,
                    taxMmk = totals.taxMmk,
                    serviceChargeMmk = totals.serviceChargeMmk,
                    amountMMK = totals.totalMmk,
                    status = PaymentTransactionStatus.COMPLETED.name,
                    createdBy = PREVIEW_UID,
                    createdByName = cleanCashier,
                    confirmedBy = PREVIEW_UID,
                    confirmedByName = cleanCashier,
                    completedSaleId = saleId,
                    receiptNumber = receiptNumber,
                    idempotencyKey = saleId,
                    createdAt = now,
                    confirmedAt = now,
                    updatedAt = now
                )
            } else {
                cur.paymentTransactions
            }

            val updatedProducts = cur.products.map { productMap.getValue(it.id) }
            commitState(
                cur.copy(
                    products = updatedProducts,
                    sales = cur.sales + completedSale,
                    movements = cur.movements + newMovements,
                    paymentTransactions = newPaymentTransactions
                )
            )
            completedSale
        }
    }

    // --- MYANMAR MM QR PAYMENT LIFECYCLE (PENDING -> MANUAL CONFIRMATION) ---

    override suspend fun createPendingMmQrPayment(
        business: Business,
        branchId: String,
        branchName: String,
        transactionId: String,
        saleDraftId: String,
        idempotencyKey: String,
        cartItems: List<CartItem>,
        discountMmk: Long,
        cashierName: String
    ): Result<PaymentTransaction> = mutex.withLock {
        runCatching {
            require(cartItems.isNotEmpty()) { "Cart cannot be empty" }
            val cur = stateFlow.value

            // Idempotency guard on repeated taps
            cur.paymentTransactions.firstOrNull {
                it.id == transactionId || it.idempotencyKey == idempotencyKey
            }?.let { existing ->
                return@runCatching existing
            }

            // Verify merchant MM QR is configured for this branch or business default
            val qrSetting = cur.paymentSettings.firstOrNull {
                it.branchId == branchId && it.isUsable
            } ?: cur.paymentSettings.firstOrNull {
                it.branchId == "default" && it.isUsable
            } ?: throw MmQrNotConfiguredException()

            val productMap = cur.products.associateBy { it.id }
            val saleItems = mutableListOf<SaleItem>()
            var subtotal = 0L
            var itemCount = 0L
            for (cartItem in cartItems) {
                val prod = productMap[cartItem.product.id]
                    ?: throw IllegalStateException("Product not found: ${cartItem.product.name}")
                require(cartItem.quantity > 0L) { "Invalid quantity for ${prod.name}" }
                if (prod.stockQuantity < cartItem.quantity) {
                    throw InsufficientStockException(prod.name, prod.stockQuantity, cartItem.quantity)
                }
                val effectiveUnitPrice = cartItem.product.sellingPriceMmk
                    .takeIf { it in 1L..1_000_000_000L } ?: prod.sellingPriceMmk
                val lineTotal = effectiveUnitPrice * cartItem.quantity
                subtotal += lineTotal
                itemCount += cartItem.quantity
                saleItems.add(
                    SaleItem(
                        productId = prod.id,
                        productName = prod.name,
                        barcode = prod.barcode,
                        quantity = cartItem.quantity,
                        unitPriceMmk = effectiveUnitPrice,
                        lineTotalMmk = lineTotal
                    )
                )
            }

            val totals = PosPricingCalculator.calculateTotals(
                subtotalMmk = subtotal,
                discountMmk = discountMmk,
                taxRatePercent = cur.business.taxRatePercent,
                serviceChargePercent = cur.business.serviceChargePercent
            )
            val now = Timestamp.now()
            val cleanCashier = cashierName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100)
            val tx = PaymentTransaction(
                id = transactionId,
                businessId = business.id,
                branchId = branchId,
                branchName = branchName.trim().take(100),
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                saleDraftId = saleDraftId,
                paymentMethod = PaymentMethod.MM_QR.name,
                items = saleItems,
                itemCount = itemCount,
                subtotalMmk = totals.subtotalMmk,
                discountMmk = totals.discountMmk,
                taxMmk = totals.taxMmk,
                serviceChargeMmk = totals.serviceChargeMmk,
                amountMMK = totals.totalMmk,
                status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                createdBy = PREVIEW_UID,
                createdByName = cleanCashier,
                idempotencyKey = idempotencyKey,
                createdAt = now,
                updatedAt = now,
                isLocalOfflinePending = false
            )
            // CRITICAL: Do NOT deduct stock or create a Sale record while PENDING_CONFIRMATION.
            commitState(cur.copy(paymentTransactions = cur.paymentTransactions + tx))
            tx
        }
    }

    override suspend fun syncPendingMmQrPayment(
        business: Business,
        pendingTx: PaymentTransaction
    ): Result<PaymentTransaction> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            cur.paymentTransactions.firstOrNull {
                it.id == pendingTx.id || it.idempotencyKey == pendingTx.idempotencyKey
            }?.let { existing ->
                return@runCatching existing
            }
            val now = Timestamp.now()
            val synced = pendingTx.copy(
                businessId = business.id,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                isLocalOfflinePending = false,
                updatedAt = now
            )
            commitState(cur.copy(paymentTransactions = cur.paymentTransactions + synced))
            synced
        }
    }

    override suspend fun confirmMmQrPaymentTransaction(
        business: Business,
        paymentTransaction: PaymentTransaction,
        confirmerRole: UserRole,
        hasConfirmPermission: Boolean,
        confirmerName: String
    ): Result<Sale> = mutex.withLock {
        runCatching {
            val allowed = confirmerRole == UserRole.OWNER ||
                confirmerRole == UserRole.MANAGER ||
                hasConfirmPermission
            if (!allowed) {
                throw UnauthorizedPaymentActionException(
                    "Only the business owner or an authorized manager can confirm MM QR payments."
                )
            }

            val cur = stateFlow.value
            val currentTx = cur.paymentTransactions.firstOrNull { it.id == paymentTransaction.id }
                ?: throw IllegalStateException("Payment transaction not found")

            val deterministicSaleId = "sale_${currentTx.idempotencyKey}".take(128)

            // Idempotency guard: if already completed, return the single completed sale without touching stock
            if (currentTx.parsedStatus == PaymentTransactionStatus.COMPLETED) {
                val existingSale = cur.sales.firstOrNull {
                    it.id == deterministicSaleId || it.id == currentTx.completedSaleId
                } ?: throw IllegalStateException("Payment was already confirmed.")
                return@runCatching existingSale
            }

            if (currentTx.parsedStatus != PaymentTransactionStatus.PENDING_CONFIRMATION) {
                throw IllegalStateException(
                    "Only pending MM QR payments can be confirmed (current status: ${currentTx.status})."
                )
            }

            // Secondary idempotency guard by deterministic saleId
            cur.sales.firstOrNull { it.id == deterministicSaleId }?.let { existingSale ->
                return@runCatching existingSale
            }

            // Validate authoritative stock for every item before mutating
            val productMap = cur.products.associateBy { it.id }.toMutableMap()
            val now = Timestamp.now()
            val receiptNumber = generateReceiptNumber()
            val cleanConfirmer = confirmerName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100)
            val newMovements = mutableListOf<StockMovement>()

            for (line in currentTx.items) {
                val prod = productMap[line.productId]
                    ?: throw IllegalStateException("Product not found: ${line.productName}")
                if (prod.stockQuantity < line.quantity) {
                    throw InsufficientStockException(prod.name, prod.stockQuantity, line.quantity)
                }
            }

            // Atomic stock deduction + point-in-time COGS snapshot + audit movement records
            val enrichedItems = mutableListOf<SaleItem>()
            var totalCogs = 0L
            for (line in currentTx.items) {
                val prod = productMap.getValue(line.productId)
                val prevStock = prod.stockQuantity
                val nextStock = prevStock - line.quantity
                val unitCost = prod.purchasePriceMmk.coerceAtLeast(0L)
                val lineCogs = unitCost * line.quantity
                totalCogs += lineCogs
                enrichedItems.add(line.copy(unitCostMmk = unitCost, cogsMmk = lineCogs))
                productMap[line.productId] = prod.copy(stockQuantity = nextStock, updatedAt = now)
                newMovements.add(
                    StockMovement(
                        id = "${deterministicSaleId}_${line.productId}".take(128),
                        businessId = business.id,
                        branchId = currentTx.branchId,
                        ownerId = business.ownerId,
                        memberUids = business.memberUids,
                        productId = line.productId,
                        productName = line.productName,
                        type = StockMovementType.SALE.name,
                        quantityDelta = -line.quantity,
                        previousStock = prevStock,
                        newStock = nextStock,
                        unitCostMmk = unitCost,
                        referenceId = deterministicSaleId,
                        note = "MM QR Sale $receiptNumber",
                        performedBy = PREVIEW_UID,
                        performedByName = cleanConfirmer,
                        createdAt = now
                    )
                )
            }

            val completedSale = Sale(
                id = deterministicSaleId,
                businessId = business.id,
                branchId = currentTx.branchId,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                receiptNumber = receiptNumber,
                items = enrichedItems,
                itemCount = currentTx.itemCount,
                subtotalMmk = currentTx.subtotalMmk,
                discountMmk = currentTx.discountMmk,
                taxMmk = currentTx.taxMmk,
                serviceChargeMmk = currentTx.serviceChargeMmk,
                totalMmk = currentTx.amountMMK,
                totalCogsMmk = totalCogs,
                refundedAmountMmk = 0L,
                paymentMethod = PaymentMethod.MM_QR.name,
                paymentReference = "MM QR • Verified by $cleanConfirmer".take(120),
                paymentTransactionId = currentTx.id,
                idempotencyKey = currentTx.idempotencyKey,
                cashReceivedMmk = currentTx.amountMMK,
                splitCashMmk = 0L,
                splitBankQrMmk = 0L,
                changeMmk = 0L,
                status = SaleStatus.COMPLETED.name,
                cashierId = currentTx.createdBy,
                cashierName = currentTx.createdByName,
                refundedQuantities = emptyMap(),
                createdAt = now,
                completedAt = now,
                updatedAt = now
            )

            val confirmedTx = currentTx.copy(
                completedSaleId = deterministicSaleId,
                receiptNumber = receiptNumber,
                status = PaymentTransactionStatus.COMPLETED.name,
                confirmedBy = PREVIEW_UID,
                confirmedByName = cleanConfirmer,
                confirmedAt = now,
                updatedAt = now,
                isLocalOfflinePending = false
            )

            commitState(
                cur.copy(
                    products = cur.products.map { productMap.getValue(it.id) },
                    sales = cur.sales + completedSale,
                    movements = cur.movements + newMovements,
                    paymentTransactions = cur.paymentTransactions.map {
                        if (it.id == currentTx.id) confirmedTx else it
                    }
                )
            )
            completedSale
        }
    }

    override suspend fun cancelPendingMmQrPayment(
        business: Business,
        paymentTransactionId: String,
        reason: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            val currentTx = cur.paymentTransactions.firstOrNull { it.id == paymentTransactionId }
                ?: throw IllegalStateException("Payment transaction not found")
            if (currentTx.parsedStatus != PaymentTransactionStatus.PENDING_CONFIRMATION) {
                throw IllegalStateException("Only pending payments can be cancelled.")
            }
            val now = Timestamp.now()
            val cancelled = currentTx.copy(
                status = PaymentTransactionStatus.CANCELLED.name,
                cancelReason = reason.trim().ifBlank { "Cancelled by user" }.take(200),
                updatedAt = now,
                isLocalOfflinePending = false
            )
            commitState(
                cur.copy(
                    paymentTransactions = cur.paymentTransactions.map {
                        if (it.id == paymentTransactionId) cancelled else it
                    }
                )
            )
        }
    }

    override suspend fun expirePendingMmQrPayment(
        business: Business,
        paymentTransactionId: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            val currentTx = cur.paymentTransactions.firstOrNull { it.id == paymentTransactionId }
                ?: return@runCatching
            if (currentTx.parsedStatus != PaymentTransactionStatus.PENDING_CONFIRMATION) {
                return@runCatching
            }
            val now = Timestamp.now()
            val expired = currentTx.copy(
                status = PaymentTransactionStatus.EXPIRED.name,
                updatedAt = now,
                isLocalOfflinePending = false
            )
            commitState(
                cur.copy(
                    paymentTransactions = cur.paymentTransactions.map {
                        if (it.id == paymentTransactionId) expired else it
                    }
                )
            )
        }
    }

    // --- ATOMIC PARTIAL & FULL REFUND ---

    override suspend fun refundSaleTransaction(
        business: Business,
        sale: Sale,
        returnedQuantities: Map<String, Long>,
        reason: String,
        performedByName: String
    ): Result<Sale> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            val currentSale = cur.sales.firstOrNull { it.id == sale.id }
                ?: throw IllegalStateException("Sale not found")
            if (currentSale.parsedStatus == SaleStatus.REFUNDED) {
                throw IllegalStateException("Sale has already been fully refunded.")
            }

            val requestedReturns = returnedQuantities.filterValues { it > 0L }
            require(requestedReturns.isNotEmpty()) { "Select at least 1 unit to refund." }

            val soldByProduct = currentSale.items.associateBy { it.productId }
            val updatedRefundMap = currentSale.refundedQuantities.toMutableMap()

            for ((productId, returnQty) in requestedReturns) {
                val soldLine = soldByProduct[productId]
                    ?: throw IllegalArgumentException("Product $productId is not part of this sale.")
                val alreadyRefunded = currentSale.alreadyRefundedQty(productId)
                val remaining = soldLine.quantity - alreadyRefunded
                if (returnQty > remaining) {
                    throw IllegalArgumentException(
                        "Cannot refund $returnQty of ${soldLine.productName}; only $remaining remaining."
                    )
                }
                updatedRefundMap[productId] = alreadyRefunded + returnQty
            }

            val allReturned = currentSale.items.all { item ->
                (updatedRefundMap[item.productId] ?: 0L) >= item.quantity
            }
            val nextStatus = if (allReturned) SaleStatus.REFUNDED else SaleStatus.PARTIALLY_REFUNDED
            val cleanReason = reason.trim().ifBlank { "Customer refund" }.take(200)
            val cleanPerformer = performedByName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100)
            val now = Timestamp.now()

            val productMap = cur.products.associateBy { it.id }.toMutableMap()
            val newMovements = mutableListOf<StockMovement>()

            for ((productId, returnQty) in requestedReturns) {
                val prod = productMap[productId] ?: continue
                val prevStock = prod.stockQuantity
                val nextStock = prevStock + returnQty
                productMap[productId] = prod.copy(stockQuantity = nextStock, updatedAt = now)
                val cumulative = updatedRefundMap.getValue(productId)
                newMovements.add(
                    StockMovement(
                        id = "ref_${currentSale.id}_${productId}_$cumulative".take(128),
                        businessId = business.id,
                        branchId = currentSale.branchId,
                        ownerId = business.ownerId,
                        memberUids = business.memberUids,
                        productId = productId,
                        productName = prod.name,
                        type = StockMovementType.REFUND.name,
                        quantityDelta = returnQty,
                        previousStock = prevStock,
                        newStock = nextStock,
                        referenceId = currentSale.id,
                        note = "Refund ${currentSale.receiptNumber} (+$returnQty): $cleanReason".take(200),
                        performedBy = PREVIEW_UID,
                        performedByName = cleanPerformer,
                        createdAt = now
                    )
                )
            }

            val computedRefundedAmount = if (allReturned) {
                currentSale.totalMmk
            } else {
                currentSale.items.sumOf { item ->
                    val refQty = (updatedRefundMap[item.productId] ?: 0L).coerceIn(0L, item.quantity)
                    refQty * item.unitPriceMmk
                }.coerceAtMost(currentSale.totalMmk)
            }

            val updatedSale = currentSale.copy(
                status = nextStatus.name,
                refundedQuantities = updatedRefundMap,
                refundedAmountMmk = computedRefundedAmount,
                refundedBy = PREVIEW_UID,
                refundReason = cleanReason,
                refundedAt = now,
                updatedAt = now
            )

            val updatedPaymentTransactions = if (nextStatus == SaleStatus.REFUNDED) {
                val linkedId = currentSale.paymentTransactionId
                cur.paymentTransactions.map { tx ->
                    if ((linkedId != null && tx.id == linkedId) || tx.completedSaleId == currentSale.id) {
                        tx.copy(status = PaymentTransactionStatus.REFUNDED.name, updatedAt = now)
                    } else {
                        tx
                    }
                }
            } else {
                cur.paymentTransactions
            }

            commitState(
                cur.copy(
                    products = cur.products.map { productMap.getValue(it.id) },
                    sales = cur.sales.map { if (it.id == currentSale.id) updatedSale else it },
                    movements = cur.movements + newMovements,
                    paymentTransactions = updatedPaymentTransactions
                )
            )
            updatedSale
        }
    }

    // --- ATOMIC RESTOCK / ADJUSTMENT ---

    override suspend fun updateStockTransaction(
        business: Business,
        product: Product,
        type: StockMovementType,
        targetOrDeltaQuantity: Long,
        note: String,
        performedByName: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            val currentProd = cur.products.firstOrNull { it.id == product.id }
                ?: throw IllegalStateException("Product not found")
            val prevStock = currentProd.stockQuantity
            val newStock = when (type) {
                StockMovementType.RESTOCK -> {
                    require(targetOrDeltaQuantity > 0L) { "Restock quantity must be positive" }
                    prevStock + targetOrDeltaQuantity
                }
                else -> {
                    require(targetOrDeltaQuantity >= 0L) { "Adjusted stock cannot be negative" }
                    targetOrDeltaQuantity
                }
            }
            val delta = newStock - prevStock
            if (delta == 0L) return@runCatching

            val now = Timestamp.now()
            val updatedProd = currentProd.copy(stockQuantity = newStock, updatedAt = now)
            val mov = StockMovement(
                id = generateSafeId("mov"),
                businessId = business.id,
                branchId = currentProd.branchId,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                productId = currentProd.id,
                productName = currentProd.name,
                type = type.name,
                quantityDelta = delta,
                previousStock = prevStock,
                newStock = newStock,
                note = note.trim().take(200).ifBlank { null },
                performedBy = PREVIEW_UID,
                performedByName = performedByName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100),
                createdAt = now
            )
            commitState(
                cur.copy(
                    products = cur.products.map { if (it.id == currentProd.id) updatedProd else it },
                    movements = cur.movements + mov
                )
            )
        }
    }

    // --- BUSINESS INTELLIGENCE: SUPPLIERS, PURCHASES, EXPENSES, CUSTOMERS ---

    override suspend fun saveSupplier(
        business: Business,
        existing: Supplier?,
        name: String,
        phone: String,
        email: String,
        address: String,
        note: String
    ): Result<Supplier> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Supplier name is required" }
            val now = Timestamp.now()
            val cur = stateFlow.value
            val id = existing?.id?.takeIf { it.isNotBlank() } ?: generateSafeId("sup")
            val supplier = Supplier(
                id = id,
                businessId = business.id,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                name = cleanName,
                phone = phone.trim().take(40),
                email = email.trim().take(150),
                address = address.trim().take(300),
                note = note.trim().take(500),
                active = true,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )
            val updated = cur.suppliers.filterNot { it.id == id } + supplier
            commitState(cur.copy(suppliers = updated))
            supplier
        }
    }

    override suspend fun deleteSupplier(businessId: String, supplierId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            commitState(cur.copy(suppliers = cur.suppliers.filterNot { it.id == supplierId }))
        }
    }

    override suspend fun recordPurchaseTransaction(
        business: Business,
        branchId: String,
        supplierId: String,
        supplierName: String,
        invoiceNumber: String,
        items: List<PurchaseItem>,
        paidAmountMmk: Long,
        note: String,
        recordedByName: String
    ): Result<Purchase> = mutex.withLock {
        runCatching {
            require(items.isNotEmpty()) { "Purchase must include at least one item" }
            val safeId = generateSafeId("pur")
            val cur = stateFlow.value
            val now = Timestamp.now()
            val productMap = cur.products.associateBy { it.id }.toMutableMap()
            val normalizedItems = mutableListOf<PurchaseItem>()
            val newMovements = mutableListOf<StockMovement>()
            val cleanSupplier = supplierName.trim().ifBlank { "Walk-in Supplier" }.take(120)
            val cleanInvoice = invoiceNumber.trim().take(64)
            val cleanPerformer = recordedByName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100)

            for (line in items) {
                require(line.quantity > 0L) { "Purchase quantity must be positive" }
                require(line.unitCostMmk >= 0L) { "Unit cost cannot be negative" }
                val prod = productMap[line.productId]
                    ?: throw IllegalStateException("Product not found: ${line.productName}")
                val prevStock = prod.stockQuantity
                val newStock = prevStock + line.quantity
                val prevCost = prod.purchasePriceMmk.coerceAtLeast(0L)
                val weightedCost = if (prevStock <= 0L || prevCost <= 0L) {
                    line.unitCostMmk
                } else {
                    ((prevStock * prevCost) + (line.quantity * line.unitCostMmk)) / newStock
                }
                productMap[prod.id] = prod.copy(
                    stockQuantity = newStock,
                    purchasePriceMmk = weightedCost,
                    updatedAt = now
                )
                val normItem = line.copy(
                    productName = prod.name,
                    lineTotalMmk = line.quantity * line.unitCostMmk
                )
                normalizedItems.add(normItem)
                newMovements.add(
                    StockMovement(
                        id = "pur_${safeId}_${prod.id}".take(128),
                        businessId = business.id,
                        branchId = branchId,
                        ownerId = business.ownerId,
                        memberUids = business.memberUids,
                        productId = prod.id,
                        productName = prod.name,
                        type = StockMovementType.PURCHASE.name,
                        quantityDelta = line.quantity,
                        previousStock = prevStock,
                        newStock = newStock,
                        unitCostMmk = line.unitCostMmk,
                        referenceId = safeId,
                        note = "Purchase from $cleanSupplier${if (cleanInvoice.isNotBlank()) " ($cleanInvoice)" else ""}".take(200),
                        performedBy = PREVIEW_UID,
                        performedByName = cleanPerformer,
                        createdAt = now
                    )
                )
            }

            val totalCostMmk = normalizedItems.sumOf { it.lineTotalMmk }
            val safePaid = paidAmountMmk.coerceIn(0L, totalCostMmk)
            val outstandingMmk = totalCostMmk - safePaid
            val status = when {
                safePaid >= totalCostMmk -> PurchasePaymentStatus.PAID
                safePaid > 0L -> PurchasePaymentStatus.PARTIAL
                else -> PurchasePaymentStatus.UNPAID
            }
            val purchase = Purchase(
                id = safeId,
                businessId = business.id,
                branchId = branchId,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                supplierId = supplierId,
                supplierName = cleanSupplier,
                invoiceNumber = cleanInvoice,
                items = normalizedItems,
                totalCostMmk = totalCostMmk,
                paidAmountMmk = safePaid,
                outstandingAmountMmk = outstandingMmk,
                paymentStatus = status.name,
                note = note.trim().take(500),
                recordedBy = PREVIEW_UID,
                recordedByName = cleanPerformer,
                createdAt = now,
                updatedAt = now
            )
            val audit = AuditLogEntry(
                id = "aud_pur_$safeId".take(128),
                businessId = business.id,
                branchId = branchId,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                actorUid = PREVIEW_UID,
                actorName = cleanPerformer,
                action = "RECORD_PURCHASE",
                entityType = "PURCHASE",
                entityId = safeId,
                summary = "Purchased ${normalizedItems.sumOf { it.quantity }} units from $cleanSupplier ($totalCostMmk MMK)",
                createdAt = now
            )
            commitState(
                cur.copy(
                    products = cur.products.map { productMap.getValue(it.id) },
                    purchases = cur.purchases + purchase,
                    movements = cur.movements + newMovements,
                    auditLogs = cur.auditLogs + audit
                )
            )
            purchase
        }
    }

    override suspend fun settlePurchasePayment(
        business: Business,
        purchaseId: String,
        additionalPaymentMmk: Long,
        note: String
    ): Result<Unit> = mutex.withLock {
        runCatching {
            require(additionalPaymentMmk > 0L) { "Payment amount must be positive" }
            val cur = stateFlow.value
            val existing = cur.purchases.firstOrNull { it.id == purchaseId }
                ?: throw IllegalStateException("Purchase not found")
            val nextPaid = (existing.paidAmountMmk + additionalPaymentMmk).coerceAtMost(existing.totalCostMmk)
            val nextOutstanding = existing.totalCostMmk - nextPaid
            val nextStatus = when {
                nextPaid >= existing.totalCostMmk -> PurchasePaymentStatus.PAID
                nextPaid > 0L -> PurchasePaymentStatus.PARTIAL
                else -> PurchasePaymentStatus.UNPAID
            }
            val updated = existing.copy(
                paidAmountMmk = nextPaid,
                outstandingAmountMmk = nextOutstanding,
                paymentStatus = nextStatus.name,
                note = if (note.isNotBlank()) note.trim().take(500) else existing.note,
                updatedAt = Timestamp.now()
            )
            commitState(
                cur.copy(
                    purchases = cur.purchases.map { if (it.id == purchaseId) updated else it }
                )
            )
        }
    }

    override suspend fun saveOperatingExpense(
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
    ): Result<OperatingExpense> = mutex.withLock {
        runCatching {
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotBlank()) { "Expense title is required" }
            require(amountMmk > 0L) { "Expense amount must be positive" }
            val now = Timestamp.now()
            val cur = stateFlow.value
            val id = existing?.id?.takeIf { it.isNotBlank() } ?: generateSafeId("exp")
            val safeIncurred = incurredAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            val expense = OperatingExpense(
                id = id,
                businessId = business.id,
                branchId = branchId,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                category = category.name,
                title = cleanTitle,
                amountMmk = amountMmk,
                paymentMethod = paymentMethod.name,
                note = note.trim().take(500),
                incurredAtMs = safeIncurred,
                recordedBy = PREVIEW_UID,
                recordedByName = recordedByName.trim().ifBlank { PREVIEW_DISPLAY_NAME }.take(100),
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )
            commitState(
                cur.copy(expenses = cur.expenses.filterNot { it.id == id } + expense)
            )
            expense
        }
    }

    override suspend fun deleteOperatingExpense(businessId: String, expenseId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            commitState(cur.copy(expenses = cur.expenses.filterNot { it.id == expenseId }))
        }
    }

    override suspend fun saveCustomer(
        business: Business,
        existing: CustomerRecord?,
        name: String,
        phone: String,
        email: String,
        address: String,
        notes: String
    ): Result<CustomerRecord> = mutex.withLock {
        runCatching {
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Customer name is required" }
            val now = Timestamp.now()
            val cur = stateFlow.value
            val id = existing?.id?.takeIf { it.isNotBlank() } ?: generateSafeId("cus")
            val customer = CustomerRecord(
                id = id,
                businessId = business.id,
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                name = cleanName,
                phone = phone.trim().take(40),
                email = email.trim().take(150),
                address = address.trim().take(300),
                notes = notes.trim().take(500),
                totalSpentMmk = existing?.totalSpentMmk ?: 0L,
                visitCount = existing?.visitCount ?: 0L,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )
            commitState(
                cur.copy(customers = cur.customers.filterNot { it.id == id } + customer)
            )
            customer
        }
    }

    override suspend fun deleteCustomer(businessId: String, customerId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val cur = stateFlow.value
            commitState(cur.copy(customers = cur.customers.filterNot { it.id == customerId }))
        }
    }

    // --- LOCAL JSON PERSISTENCE ---

    private suspend fun commitState(next: StoreState) {
        stateFlow.value = next
        val targetFile = persistenceFile ?: return
        withContext(Dispatchers.IO) {
            try {
                targetFile.parentFile?.mkdirs()
                targetFile.writeText(serializeState(next).toString())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist preview state: ${e.message}")
            }
        }
    }

    private fun loadOrSeedState(): StoreState {
        val file = persistenceFile
        if (file != null && file.exists()) {
            try {
                val root = JSONObject(file.readText())
                return deserializeState(root)
            } catch (e: Exception) {
                Log.w(TAG, "Preview state file unreadable, re-seeding clean demo mart: ${e.message}")
            }
        }
        val seeded = createInitialSeedState()
        if (file != null) {
            try {
                file.parentFile?.mkdirs()
                file.writeText(serializeState(seeded).toString())
            } catch (_: Exception) {
                // Non-fatal on initial seed
            }
        }
        return seeded
    }

    private fun createInitialSeedState(): StoreState {
        val now = Timestamp.now()
        val members = listOf(PREVIEW_UID)

        val profile = UserProfile(
            id = PREVIEW_UID,
            userId = PREVIEW_UID,
            email = PREVIEW_EMAIL,
            displayName = PREVIEW_DISPLAY_NAME,
            businessId = PREVIEW_BUSINESS_ID,
            branchId = PREVIEW_BRANCH_ID,
            role = UserRole.OWNER.name,
            createdAt = now,
            updatedAt = now
        )
        val business = Business(
            id = PREVIEW_BUSINESS_ID,
            ownerId = PREVIEW_UID,
            memberUids = members,
            name = "Yangon Demo Mart",
            businessType = "Mini Mart",
            address = "No. 42, Pyay Road, Kamayut, Yangon",
            phone = "09-777888999",
            currency = "MMK",
            joinCode = "DEMO26",
            ownerName = PREVIEW_DISPLAY_NAME,
            taxRatePercent = 0L,
            serviceChargePercent = 0L,
            createdAt = now,
            updatedAt = now
        )
        val mainBranch = Branch(
            id = PREVIEW_BRANCH_ID,
            businessId = PREVIEW_BUSINESS_ID,
            ownerId = PREVIEW_UID,
            memberUids = members,
            name = "Main Branch (Kamayut)",
            address = business.address,
            phone = business.phone,
            mainBranch = true,
            createdAt = now,
            updatedAt = now
        )
        val ownerMember = BusinessMember(
            id = PREVIEW_UID,
            userId = PREVIEW_UID,
            businessId = PREVIEW_BUSINESS_ID,
            ownerId = PREVIEW_UID,
            memberUids = members,
            displayName = PREVIEW_DISPLAY_NAME,
            email = PREVIEW_EMAIL,
            role = UserRole.OWNER.name,
            branchId = PREVIEW_BRANCH_ID,
            active = true,
            createdAt = now,
            updatedAt = now
        )

        val coke = Product(
            id = "prd_coca_cola",
            businessId = PREVIEW_BUSINESS_ID,
            branchId = PREVIEW_BRANCH_ID,
            ownerId = PREVIEW_UID,
            memberUids = members,
            name = "Coca-Cola",
            sku = "BEV-001",
            barcode = "5449000000996",
            category = "Beverages",
            unit = "bottle",
            variants = listOf("330ml Can", "500ml Bottle"),
            imageUri = PresetProductImages.COCA_COLA,
            purchasePriceMmk = 750L,
            sellingPriceMmk = 1000L,
            stockQuantity = 5L,
            minStockAlert = 3L,
            active = true,
            archived = false,
            createdAt = now,
            updatedAt = now
        )
        val water = Product(
            id = "prd_water",
            businessId = PREVIEW_BUSINESS_ID,
            branchId = PREVIEW_BRANCH_ID,
            ownerId = PREVIEW_UID,
            memberUids = members,
            name = "Drinking Water",
            sku = "BEV-002",
            barcode = "8850999320014",
            category = "Beverages",
            unit = "bottle",
            variants = listOf("1L"),
            imageUri = PresetProductImages.WATER,
            purchasePriceMmk = 300L,
            sellingPriceMmk = 500L,
            stockQuantity = 10L,
            minStockAlert = 4L,
            active = true,
            archived = false,
            createdAt = now,
            updatedAt = now
        )
        val noodles = Product(
            id = "prd_noodles",
            businessId = PREVIEW_BUSINESS_ID,
            branchId = PREVIEW_BRANCH_ID,
            ownerId = PREVIEW_UID,
            memberUids = members,
            name = "Instant Noodles",
            sku = "FOOD-001",
            barcode = "8850123456789",
            category = "Snacks & Food",
            unit = "pack",
            variants = listOf("Chicken", "Spicy"),
            imageUri = PresetProductImages.NOODLES,
            purchasePriceMmk = 700L,
            sellingPriceMmk = 1000L,
            stockQuantity = 20L,
            minStockAlert = 5L,
            active = true,
            archived = false,
            createdAt = now,
            updatedAt = now
        )
        val products = listOf(coke, water, noodles)
        val initialMovements = products.map { p ->
            StockMovement(
                id = "mov_init_${p.id}",
                businessId = PREVIEW_BUSINESS_ID,
                branchId = PREVIEW_BRANCH_ID,
                ownerId = PREVIEW_UID,
                memberUids = members,
                productId = p.id,
                productName = p.name,
                type = StockMovementType.INITIAL.name,
                quantityDelta = p.stockQuantity,
                previousStock = 0L,
                newStock = p.stockQuantity,
                note = "Demo Mart initial inventory",
                performedBy = PREVIEW_UID,
                performedByName = PREVIEW_DISPLAY_NAME,
                createdAt = now
            )
        }

        return StoreState(
            profile = profile,
            business = business,
            branches = listOf(mainBranch),
            members = listOf(ownerMember),
            invites = emptyList(),
            products = products,
            sales = emptyList(),
            movements = initialMovements
        )
    }

    private fun serializeState(state: StoreState): JSONObject = JSONObject().apply {
        put("business", JSONObject().apply {
            put("id", state.business.id)
            put("ownerId", state.business.ownerId)
            put("name", state.business.name)
            put("businessType", state.business.businessType)
            put("address", state.business.address)
            put("phone", state.business.phone)
            put("currency", state.business.currency)
            put("joinCode", state.business.joinCode)
            put("ownerName", state.business.ownerName)
            put("taxRatePercent", state.business.taxRatePercent)
            put("serviceChargePercent", state.business.serviceChargePercent)
        })
        put("branches", JSONArray().apply {
            state.branches.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("address", b.address)
                    put("phone", b.phone)
                    put("mainBranch", b.mainBranch)
                })
            }
        })
        put("invites", JSONArray().apply {
            state.invites.forEach { inv ->
                put(JSONObject().apply {
                    put("id", inv.id)
                    put("email", inv.email)
                    put("branchId", inv.branchId)
                    put("status", inv.status)
                })
            }
        })
        put("products", JSONArray().apply {
            state.products.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("branchId", p.branchId)
                    put("name", p.name)
                    put("sku", p.sku)
                    put("barcode", p.barcode)
                    put("category", p.category)
                    put("unit", p.unit)
                    put("variants", JSONArray(p.variants))
                    if (p.imageUri != null) put("imageUri", p.imageUri)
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
            state.sales.forEach { s ->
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
                    if (s.paymentReference != null) put("paymentReference", s.paymentReference)
                    put("cashReceivedMmk", s.cashReceivedMmk)
                    put("splitCashMmk", s.splitCashMmk)
                    put("splitBankQrMmk", s.splitBankQrMmk)
                    put("changeMmk", s.changeMmk)
                    put("status", s.status)
                    put("cashierName", s.cashierName)
                    if (s.refundReason != null) put("refundReason", s.refundReason)
                    put("createdAtMs", s.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                    put("refundedQuantities", JSONObject().apply {
                        s.refundedQuantities.forEach { (k, v) -> put(k, v) }
                    })
                    put("items", JSONArray().apply {
                        s.items.forEach { item ->
                            put(JSONObject().apply {
                                put("productId", item.productId)
                                put("productName", item.productName)
                                put("barcode", item.barcode)
                                put("quantity", item.quantity)
                                put("unitPriceMmk", item.unitPriceMmk)
                                put("lineTotalMmk", item.lineTotalMmk)
                            })
                        }
                    })
                })
            }
        })
        put("movements", JSONArray().apply {
            state.movements.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("branchId", m.branchId)
                    put("productId", m.productId)
                    put("productName", m.productName)
                    put("type", m.type)
                    put("quantityDelta", m.quantityDelta)
                    put("previousStock", m.previousStock)
                    put("newStock", m.newStock)
                    if (m.referenceId != null) put("referenceId", m.referenceId)
                    if (m.note != null) put("note", m.note)
                    put("performedByName", m.performedByName)
                    put("createdAtMs", m.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                })
            }
        })
        put("paymentSettings", JSONArray().apply {
            state.paymentSettings.forEach { ps ->
                put(JSONObject().apply {
                    put("id", ps.id)
                    put("branchId", ps.branchId)
                    if (ps.mmQrImageUrl != null) put("mmQrImageUrl", ps.mmQrImageUrl)
                    if (ps.mmQrStoragePath != null) put("mmQrStoragePath", ps.mmQrStoragePath)
                    put("mmQrStorageBackend", ps.mmQrStorageBackend)
                    put("mmQrConfigured", ps.mmQrConfigured)
                    put("updatedBy", ps.updatedBy)
                    put("updatedAtMs", ps.updatedAt?.toDate()?.time ?: System.currentTimeMillis())
                })
            }
        })
        put("paymentTransactions", JSONArray().apply {
            state.paymentTransactions.forEach { pt ->
                put(JSONObject().apply {
                    put("id", pt.id)
                    put("branchId", pt.branchId)
                    put("branchName", pt.branchName)
                    put("saleDraftId", pt.saleDraftId)
                    put("paymentMethod", pt.paymentMethod)
                    put("itemCount", pt.itemCount)
                    put("subtotalMmk", pt.subtotalMmk)
                    put("discountMmk", pt.discountMmk)
                    put("taxMmk", pt.taxMmk)
                    put("serviceChargeMmk", pt.serviceChargeMmk)
                    put("amountMMK", pt.amountMMK)
                    put("status", pt.status)
                    put("createdBy", pt.createdBy)
                    put("createdByName", pt.createdByName)
                    if (pt.confirmedBy != null) put("confirmedBy", pt.confirmedBy)
                    if (pt.confirmedByName != null) put("confirmedByName", pt.confirmedByName)
                    if (pt.cancelledBy != null) put("cancelledBy", pt.cancelledBy)
                    if (pt.cancelReason != null) put("cancelReason", pt.cancelReason)
                    if (pt.completedSaleId != null) put("completedSaleId", pt.completedSaleId)
                    if (pt.receiptNumber != null) put("receiptNumber", pt.receiptNumber)
                    put("idempotencyKey", pt.idempotencyKey)
                    put("createdAtMs", pt.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                    if (pt.confirmedAt != null) put("confirmedAtMs", pt.confirmedAt.toDate().time)
                    put("items", JSONArray().apply {
                        pt.items.forEach { item ->
                            put(JSONObject().apply {
                                put("productId", item.productId)
                                put("productName", item.productName)
                                put("barcode", item.barcode)
                                put("quantity", item.quantity)
                                put("unitPriceMmk", item.unitPriceMmk)
                                put("lineTotalMmk", item.lineTotalMmk)
                            })
                        }
                    })
                })
            }
        })
    }

    private fun deserializeState(root: JSONObject): StoreState {
        val seed = createInitialSeedState()
        val bizJson = root.getJSONObject("business")
        val bizId = bizJson.optString("id", PREVIEW_BUSINESS_ID)
        val members = listOf(PREVIEW_UID)

        val business = seed.business.copy(
            id = bizId,
            name = bizJson.optString("name", seed.business.name),
            businessType = bizJson.optString("businessType", seed.business.businessType),
            address = bizJson.optString("address", seed.business.address),
            phone = bizJson.optString("phone", seed.business.phone),
            joinCode = bizJson.optString("joinCode", seed.business.joinCode),
            ownerName = bizJson.optString("ownerName", seed.business.ownerName),
            taxRatePercent = bizJson.optLong("taxRatePercent", 0L),
            serviceChargePercent = bizJson.optLong("serviceChargePercent", 0L)
        )

        val branchesArr = root.optJSONArray("branches")
        val branches = if (branchesArr != null && branchesArr.length() > 0) {
            (0 until branchesArr.length()).map { i ->
                val b = branchesArr.getJSONObject(i)
                Branch(
                    id = b.getString("id"),
                    businessId = bizId,
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    name = b.getString("name"),
                    address = b.optString("address", ""),
                    phone = b.optString("phone", ""),
                    mainBranch = b.optBoolean("mainBranch", i == 0)
                )
            }
        } else seed.branches

        val invitesArr = root.optJSONArray("invites")
        val invites = if (invitesArr != null) {
            (0 until invitesArr.length()).map { i ->
                val inv = invitesArr.getJSONObject(i)
                StaffInvite(
                    id = inv.getString("id"),
                    businessId = bizId,
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    email = inv.getString("email"),
                    branchId = inv.optString("branchId", PREVIEW_BRANCH_ID),
                    status = inv.optString("status", "PENDING")
                )
            }
        } else emptyList()

        val productsArr = root.optJSONArray("products")
        val products = if (productsArr != null) {
            (0 until productsArr.length()).map { i ->
                val p = productsArr.getJSONObject(i)
                val vArr = p.optJSONArray("variants")
                val variants = if (vArr != null) {
                    (0 until vArr.length()).map { vi -> vArr.getString(vi) }
                } else emptyList()
                Product(
                    id = p.getString("id"),
                    businessId = bizId,
                    branchId = p.optString("branchId", PREVIEW_BRANCH_ID),
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    name = p.getString("name"),
                    sku = p.optString("sku", ""),
                    barcode = p.optString("barcode", ""),
                    category = p.optString("category", "General"),
                    unit = p.optString("unit", "pcs"),
                    variants = variants,
                    imageUri = p.optString("imageUri", "").takeIf { it.isNotBlank() },
                    purchasePriceMmk = p.optLong("purchasePriceMmk", 0L),
                    sellingPriceMmk = p.optLong("sellingPriceMmk", 0L),
                    stockQuantity = p.optLong("stockQuantity", 0L),
                    minStockAlert = p.optLong("minStockAlert", 3L),
                    active = p.optBoolean("active", true),
                    archived = p.optBoolean("archived", false)
                )
            }
        } else seed.products

        val salesArr = root.optJSONArray("sales")
        val sales = if (salesArr != null) {
            (0 until salesArr.length()).map { i ->
                val s = salesArr.getJSONObject(i)
                val itemsArr = s.optJSONArray("items")
                val items = if (itemsArr != null) {
                    (0 until itemsArr.length()).map { ii ->
                        val itObj = itemsArr.getJSONObject(ii)
                        SaleItem(
                            productId = itObj.getString("productId"),
                            productName = itObj.getString("productName"),
                            barcode = itObj.optString("barcode", ""),
                            quantity = itObj.getLong("quantity"),
                            unitPriceMmk = itObj.getLong("unitPriceMmk"),
                            lineTotalMmk = itObj.getLong("lineTotalMmk")
                        )
                    }
                } else emptyList()
                val refObj = s.optJSONObject("refundedQuantities")
                val refMap = buildMap<String, Long> {
                    if (refObj != null) {
                        val keys = refObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            put(k, refObj.optLong(k, 0L))
                        }
                    }
                }
                val ts = Timestamp(Date(s.optLong("createdAtMs", System.currentTimeMillis())))
                Sale(
                    id = s.getString("id"),
                    businessId = bizId,
                    branchId = s.optString("branchId", PREVIEW_BRANCH_ID),
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    receiptNumber = s.getString("receiptNumber"),
                    items = items,
                    itemCount = s.optLong("itemCount", 0L),
                    subtotalMmk = s.optLong("subtotalMmk", 0L),
                    discountMmk = s.optLong("discountMmk", 0L),
                    taxMmk = s.optLong("taxMmk", 0L),
                    serviceChargeMmk = s.optLong("serviceChargeMmk", 0L),
                    totalMmk = s.optLong("totalMmk", 0L),
                    paymentMethod = s.optString("paymentMethod", PaymentMethod.CASH.name),
                    paymentReference = s.optString("paymentReference", "").takeIf { it.isNotBlank() },
                    cashReceivedMmk = s.optLong("cashReceivedMmk", 0L),
                    splitCashMmk = s.optLong("splitCashMmk", 0L),
                    splitBankQrMmk = s.optLong("splitBankQrMmk", 0L),
                    changeMmk = s.optLong("changeMmk", 0L),
                    status = s.optString("status", SaleStatus.COMPLETED.name),
                    cashierId = PREVIEW_UID,
                    cashierName = s.optString("cashierName", PREVIEW_DISPLAY_NAME),
                    refundedQuantities = refMap,
                    refundReason = s.optString("refundReason", "").takeIf { it.isNotBlank() },
                    createdAt = ts,
                    updatedAt = ts
                )
            }
        } else emptyList()

        val movArr = root.optJSONArray("movements")
        val movements = if (movArr != null) {
            (0 until movArr.length()).map { i ->
                val m = movArr.getJSONObject(i)
                val ts = Timestamp(Date(m.optLong("createdAtMs", System.currentTimeMillis())))
                StockMovement(
                    id = m.getString("id"),
                    businessId = bizId,
                    branchId = m.optString("branchId", PREVIEW_BRANCH_ID),
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    productId = m.getString("productId"),
                    productName = m.getString("productName"),
                    type = m.getString("type"),
                    quantityDelta = m.getLong("quantityDelta"),
                    previousStock = m.getLong("previousStock"),
                    newStock = m.getLong("newStock"),
                    referenceId = m.optString("referenceId", "").takeIf { it.isNotBlank() },
                    note = m.optString("note", "").takeIf { it.isNotBlank() },
                    performedBy = PREVIEW_UID,
                    performedByName = m.optString("performedByName", PREVIEW_DISPLAY_NAME),
                    createdAt = ts
                )
            }
        } else seed.movements

        val paySettingsArr = root.optJSONArray("paymentSettings")
        val paymentSettings = if (paySettingsArr != null) {
            (0 until paySettingsArr.length()).map { i ->
                val ps = paySettingsArr.getJSONObject(i)
                val ts = Timestamp(Date(ps.optLong("updatedAtMs", System.currentTimeMillis())))
                BusinessPaymentSettings(
                    id = ps.optString("id", ps.optString("branchId", PREVIEW_BRANCH_ID)),
                    businessId = bizId,
                    branchId = ps.optString("branchId", PREVIEW_BRANCH_ID),
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    mmQrImageUrl = ps.optString("mmQrImageUrl", "").takeIf { it.isNotBlank() },
                    mmQrStoragePath = ps.optString("mmQrStoragePath", "").takeIf { it.isNotBlank() },
                    mmQrStorageBackend = ps.optString("mmQrStorageBackend", QrStorageBackend.LOCAL_PREVIEW.name),
                    mmQrConfigured = ps.optBoolean("mmQrConfigured", false),
                    updatedBy = ps.optString("updatedBy", PREVIEW_UID),
                    updatedAt = ts
                )
            }
        } else emptyList()

        val payTxArr = root.optJSONArray("paymentTransactions")
        val paymentTransactions = if (payTxArr != null) {
            (0 until payTxArr.length()).map { i ->
                val pt = payTxArr.getJSONObject(i)
                val itemsArr = pt.optJSONArray("items")
                val items = if (itemsArr != null) {
                    (0 until itemsArr.length()).map { ii ->
                        val itObj = itemsArr.getJSONObject(ii)
                        SaleItem(
                            productId = itObj.getString("productId"),
                            productName = itObj.getString("productName"),
                            barcode = itObj.optString("barcode", ""),
                            quantity = itObj.getLong("quantity"),
                            unitPriceMmk = itObj.getLong("unitPriceMmk"),
                            lineTotalMmk = itObj.getLong("lineTotalMmk")
                        )
                    }
                } else emptyList()
                val createdTs = Timestamp(Date(pt.optLong("createdAtMs", System.currentTimeMillis())))
                val confirmedTs = if (pt.has("confirmedAtMs")) Timestamp(Date(pt.optLong("confirmedAtMs"))) else null
                PaymentTransaction(
                    id = pt.getString("id"),
                    businessId = bizId,
                    branchId = pt.optString("branchId", PREVIEW_BRANCH_ID),
                    branchName = pt.optString("branchName", "Main Branch"),
                    ownerId = PREVIEW_UID,
                    memberUids = members,
                    saleDraftId = pt.optString("saleDraftId", ""),
                    paymentMethod = pt.optString("paymentMethod", PaymentMethod.MM_QR.name),
                    items = items,
                    itemCount = pt.optLong("itemCount", 0L),
                    subtotalMmk = pt.optLong("subtotalMmk", 0L),
                    discountMmk = pt.optLong("discountMmk", 0L),
                    taxMmk = pt.optLong("taxMmk", 0L),
                    serviceChargeMmk = pt.optLong("serviceChargeMmk", 0L),
                    amountMMK = pt.optLong("amountMMK", 0L),
                    status = pt.optString("status", PaymentTransactionStatus.PENDING_CONFIRMATION.name),
                    createdBy = pt.optString("createdBy", PREVIEW_UID),
                    createdByName = pt.optString("createdByName", PREVIEW_DISPLAY_NAME),
                    confirmedBy = pt.optString("confirmedBy", "").takeIf { it.isNotBlank() },
                    confirmedByName = pt.optString("confirmedByName", "").takeIf { it.isNotBlank() },
                    cancelledBy = pt.optString("cancelledBy", "").takeIf { it.isNotBlank() },
                    cancelReason = pt.optString("cancelReason", "").takeIf { it.isNotBlank() },
                    completedSaleId = pt.optString("completedSaleId", "").takeIf { it.isNotBlank() },
                    receiptNumber = pt.optString("receiptNumber", "").takeIf { it.isNotBlank() },
                    idempotencyKey = pt.optString("idempotencyKey", ""),
                    createdAt = createdTs,
                    confirmedAt = confirmedTs,
                    updatedAt = createdTs
                )
            }
        } else emptyList()

        return seed.copy(
            business = business,
            branches = branches,
            invites = invites,
            products = products,
            sales = sales,
            movements = movements,
            paymentSettings = paymentSettings,
            paymentTransactions = paymentTransactions
        )
    }
}
