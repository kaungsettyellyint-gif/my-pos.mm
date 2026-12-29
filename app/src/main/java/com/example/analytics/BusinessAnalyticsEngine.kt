package com.example.analytics

import com.example.data.Branch
import com.example.data.ExpenseCategory
import com.example.data.OperatingExpense
import com.example.data.PaymentMethod
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.Product
import com.example.data.Purchase
import com.example.data.Sale
import com.example.data.SaleStatus
import com.example.data.StockMovement
import com.example.data.StockMovementType
import com.example.data.Supplier
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToLong

enum class AnalyticsDatePreset(val labelEn: String, val labelMy: String) {
    TODAY("Today", "ယနေ့"),
    YESTERDAY("Yesterday", "မနေ့က"),
    LAST_7_DAYS("Last 7 Days", "၇ ရက်"),
    LAST_30_DAYS("Last 30 Days", "၃၀ ရက်"),
    THIS_MONTH("This Month", "ယခုလ"),
    LAST_MONTH("Last Month", "ပြီးခဲ့သောလ"),
    THIS_QUARTER("This Quarter", "ယခုသုံးလပတ်"),
    THIS_YEAR("This Year", "ယခုနှစ်"),
    LAST_YEAR("Last Year", "ပြီးခဲ့သောနှစ်"),
    CUSTOM("Custom Range", "စိတ်ကြိုက်ရက်")
}

data class AnalyticsFilter(
    val datePreset: AnalyticsDatePreset = AnalyticsDatePreset.LAST_30_DAYS,
    val customStartMs: Long? = null,
    val customEndMs: Long? = null,
    val branchId: String? = null,
    val productId: String? = null,
    val category: String? = null,
    val employeeId: String? = null,
    val paymentMethod: PaymentMethod? = null,
    val timezoneId: String = "Asia/Yangon"
)

data class DateWindow(
    val startMs: Long,
    val endMs: Long,
    val previousStartMs: Long,
    val previousEndMs: Long
)

data class FinancialSummary(
    val grossRevenueMmk: Long = 0L,
    val discountsMmk: Long = 0L,
    val taxMmk: Long = 0L,
    val serviceChargeMmk: Long = 0L,
    val refundsMmk: Long = 0L,
    val netSalesMmk: Long = 0L,
    val cogsMmk: Long = 0L,
    val grossProfitMmk: Long = 0L,
    val grossMarginPercent: Double = 0.0,
    val operatingExpensesMmk: Long = 0L,
    val damagedInventoryCostMmk: Long = 0L,
    val netProfitMmk: Long = 0L,
    val netLossMmk: Long = 0L,
    val netMarginPercent: Double = 0.0,
    val totalPurchasesMmk: Long = 0L,
    val totalPurchasesPaidMmk: Long = 0L,
    val outstandingSupplierPayablesMmk: Long = 0L,
    val totalPurchaseUnits: Long = 0L,
    val inventoryValuationMmk: Long = 0L,
    val inventoryRetailValueMmk: Long = 0L,
    val totalUnitsInStock: Long = 0L,
    val completedTransactionCount: Int = 0,
    val refundedTransactionCount: Int = 0,
    val averageOrderValueMmk: Long = 0L,
    val excludedPendingMmQrCount: Int = 0,
    val excludedPendingMmQrMmk: Long = 0L,
    val previousNetSalesMmk: Long = 0L,
    val previousNetProfitMmk: Long = 0L,
    val salesChangePercent: Double = 0.0,
    val profitChangePercent: Double = 0.0
) {
    val isProfitable: Boolean get() = netProfitMmk >= 0L
}

data class TrendBucket(
    val key: String,
    val label: String,
    val netSalesMmk: Long,
    val purchasesMmk: Long,
    val cogsMmk: Long,
    val grossProfitMmk: Long,
    val expensesMmk: Long,
    val netProfitMmk: Long,
    val transactionCount: Int
)

data class BreakdownEntry(
    val id: String,
    val label: String,
    val amountMmk: Long,
    val secondaryAmountMmk: Long = 0L,
    val count: Int = 0,
    val sharePercent: Double = 0.0
)

data class ProductAnalyticsRow(
    val productId: String,
    val productName: String,
    val sku: String,
    val barcode: String,
    val category: String,
    val quantityPurchased: Long,
    val quantitySold: Long,
    val returnedQuantity: Long,
    val damagedOrAdjustedQuantity: Long,
    val purchaseCostMmk: Long,
    val averageCostMmk: Long,
    val sellingPriceMmk: Long,
    val totalSalesRevenueMmk: Long,
    val totalCogsMmk: Long,
    val grossProfitMmk: Long,
    val profitMarginPercent: Double,
    val remainingStock: Long,
    val minStockAlert: Long,
    val stockValuationMmk: Long,
    val isLowStock: Boolean,
    val isOutOfStock: Boolean
)

data class SupplierAnalyticsRow(
    val supplierId: String,
    val supplierName: String,
    val purchaseCount: Int,
    val totalUnitsPurchased: Long,
    val totalPurchasedMmk: Long,
    val totalPaidMmk: Long,
    val outstandingBalanceMmk: Long
)

data class BusinessAnalyticsReport(
    val window: DateWindow,
    val filter: AnalyticsFilter,
    val summary: FinancialSummary,
    val trendBuckets: List<TrendBucket>,
    val paymentMethodBreakdown: List<BreakdownEntry>,
    val branchBreakdown: List<BreakdownEntry>,
    val employeeBreakdown: List<BreakdownEntry>,
    val expenseCategoryBreakdown: List<BreakdownEntry>,
    val productRows: List<ProductAnalyticsRow>,
    val bestSellingProducts: List<ProductAnalyticsRow>,
    val highestProfitProducts: List<ProductAnalyticsRow>,
    val lowestProfitProducts: List<ProductAnalyticsRow>,
    val slowMovingProducts: List<ProductAnalyticsRow>,
    val unsoldProducts: List<ProductAnalyticsRow>,
    val lowStockProducts: List<ProductAnalyticsRow>,
    val outOfStockProducts: List<ProductAnalyticsRow>,
    val supplierRows: List<SupplierAnalyticsRow>,
    val filteredSales: List<Sale>,
    val filteredPurchases: List<Purchase>,
    val filteredExpenses: List<OperatingExpense>
)

/**
 * Auditable Financial Accounting & Business Intelligence Engine for My POS.
 *
 * ACCOUNTING GUARANTEES:
 * 1. Gross Revenue = sum of completed sale subtotals before discounts & refunds.
 * 2. Net Sales = Gross Revenue - Discounts + Tax + Service Charge - Refunds.
 * 3. COGS = actual point-in-time product unit cost for non-refunded units sold
 *    (historical cost snapshots preserved per SaleItem; falls back to product purchasePriceMmk for legacy records).
 * 4. Gross Profit = Net Sales - COGS.
 * 5. Operating Expenses = recorded operating expenses ONLY (never double-counts stock purchases!).
 * 6. Net Profit = Gross Profit - Operating Expenses (Net Loss = max(0, -Net Profit)).
 * 7. Pending / unconfirmed / cancelled / expired MM QR transactions are strictly EXCLUDED from completed sales.
 */
object BusinessAnalyticsEngine {

    fun resolveDateWindow(
        filter: AnalyticsFilter,
        nowMs: Long = System.currentTimeMillis()
    ): DateWindow {
        val tz = TimeZone.getTimeZone(filter.timezoneId.ifBlank { "Asia/Yangon" })
        fun calAt(ms: Long): Calendar = Calendar.getInstance(tz).apply { timeInMillis = ms }
        fun startOfDay(c: Calendar): Long = (c.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun endOfDay(c: Calendar): Long = (c.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val nowCal = calAt(nowMs)
        val (startMs, endMs) = when (filter.datePreset) {
            AnalyticsDatePreset.TODAY -> startOfDay(nowCal) to endOfDay(nowCal)
            AnalyticsDatePreset.YESTERDAY -> {
                val y = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                startOfDay(y) to endOfDay(y)
            }
            AnalyticsDatePreset.LAST_7_DAYS -> {
                val s = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -6) }
                startOfDay(s) to endOfDay(nowCal)
            }
            AnalyticsDatePreset.LAST_30_DAYS -> {
                val s = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }
                startOfDay(s) to endOfDay(nowCal)
            }
            AnalyticsDatePreset.THIS_MONTH -> {
                val s = (nowCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                startOfDay(s) to endOfDay(nowCal)
            }
            AnalyticsDatePreset.LAST_MONTH -> {
                val s = (nowCal.clone() as Calendar).apply {
                    add(Calendar.MONTH, -1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val e = (s.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                startOfDay(s) to endOfDay(e)
            }
            AnalyticsDatePreset.THIS_QUARTER -> {
                val qStartMonth = (nowCal.get(Calendar.MONTH) / 3) * 3
                val s = (nowCal.clone() as Calendar).apply {
                    set(Calendar.MONTH, qStartMonth)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                startOfDay(s) to endOfDay(nowCal)
            }
            AnalyticsDatePreset.THIS_YEAR -> {
                val s = (nowCal.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.JANUARY)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                startOfDay(s) to endOfDay(nowCal)
            }
            AnalyticsDatePreset.LAST_YEAR -> {
                val s = (nowCal.clone() as Calendar).apply {
                    add(Calendar.YEAR, -1)
                    set(Calendar.MONTH, Calendar.JANUARY)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val e = (s.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.DECEMBER)
                    set(Calendar.DAY_OF_MONTH, 31)
                }
                startOfDay(s) to endOfDay(e)
            }
            AnalyticsDatePreset.CUSTOM -> {
                val s = filter.customStartMs ?: startOfDay((nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) })
                val e = filter.customEndMs ?: endOfDay(nowCal)
                minOf(s, e) to maxOf(s, e)
            }
        }

        val spanMs = (endMs - startMs + 1L).coerceAtLeast(86_400_000L)
        val prevEnd = startMs - 1L
        val prevStart = prevEnd - spanMs + 1L
        return DateWindow(startMs, endMs, prevStart, prevEnd)
    }

    fun compute(
        products: List<Product>,
        sales: List<Sale>,
        purchases: List<Purchase>,
        expenses: List<OperatingExpense>,
        stockMovements: List<StockMovement>,
        paymentTransactions: List<PaymentTransaction>,
        branches: List<Branch>,
        suppliers: List<Supplier>,
        filter: AnalyticsFilter = AnalyticsFilter(),
        nowMs: Long = System.currentTimeMillis()
    ): BusinessAnalyticsReport {
        val window = resolveDateWindow(filter, nowMs)
        val tz = TimeZone.getTimeZone(filter.timezoneId.ifBlank { "Asia/Yangon" })
        val productMap = products.associateBy { it.id }
        val branchNames = branches.associate { it.id to it.name }

        // Deduplicate sales by idempotencyKey / doc id to guarantee zero double-counting
        val uniqueSales = sales
            .distinctBy { sale -> sale.idempotencyKey?.takeIf { it.isNotBlank() } ?: sale.id.ifBlank { sale.receiptNumber } }

        fun saleTimeMs(s: Sale): Long =
            s.completedAt?.toDate()?.time ?: s.createdAt?.toDate()?.time ?: nowMs

        fun purchaseTimeMs(p: Purchase): Long =
            p.createdAt?.toDate()?.time ?: nowMs

        fun movementTimeMs(m: StockMovement): Long =
            m.createdAt?.toDate()?.time ?: nowMs

        fun matchesSaleFilters(s: Sale): Boolean {
            if (!filter.branchId.isNullOrBlank() && s.branchId != filter.branchId) return false
            if (!filter.employeeId.isNullOrBlank() && s.cashierId != filter.employeeId) return false
            if (filter.paymentMethod != null && s.parsedPaymentMethod != filter.paymentMethod) return false
            if (!filter.productId.isNullOrBlank() && s.items.none { it.productId == filter.productId }) return false
            if (!filter.category.isNullOrBlank()) {
                val hasCat = s.items.any { item ->
                    productMap[item.productId]?.category.equals(filter.category, ignoreCase = true)
                }
                if (!hasCat) return false
            }
            return true
        }

        val currentSales = uniqueSales.filter { s ->
            val t = saleTimeMs(s)
            t in window.startMs..window.endMs && matchesSaleFilters(s)
        }
        val prevSales = uniqueSales.filter { s ->
            val t = saleTimeMs(s)
            t in window.previousStartMs..window.previousEndMs && matchesSaleFilters(s)
        }

        val currentPurchases = purchases.filter { p ->
            val t = purchaseTimeMs(p)
            val branchOk = filter.branchId.isNullOrBlank() || p.branchId == filter.branchId
            val prodOk = filter.productId.isNullOrBlank() || p.items.any { it.productId == filter.productId }
            t in window.startMs..window.endMs && branchOk && prodOk
        }
        val currentExpenses = expenses.filter { e ->
            val t = e.effectiveTimestampMs.takeIf { it > 0L } ?: nowMs
            val branchOk = filter.branchId.isNullOrBlank() || e.branchId == filter.branchId
            t in window.startMs..window.endMs && branchOk
        }
        val prevExpenses = expenses.filter { e ->
            val t = e.effectiveTimestampMs.takeIf { it > 0L } ?: nowMs
            val branchOk = filter.branchId.isNullOrBlank() || e.branchId == filter.branchId
            t in window.previousStartMs..window.previousEndMs && branchOk
        }

        val currentMovements = stockMovements.filter { m ->
            val t = movementTimeMs(m)
            val branchOk = filter.branchId.isNullOrBlank() || m.branchId == filter.branchId
            t in window.startMs..window.endMs && branchOk
        }

        // Pending / unconfirmed MM QR payments strictly excluded from completed revenue
        val excludedPendingTxs = paymentTransactions.filter { tx ->
            val branchOk = filter.branchId.isNullOrBlank() || tx.branchId == filter.branchId
            branchOk && (
                tx.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION ||
                    tx.parsedStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC ||
                    tx.parsedStatus == PaymentTransactionStatus.SYNC_FAILED
                )
        }

        data class SaleAccounting(
            val grossRevenueMmk: Long,
            val discountMmk: Long,
            val taxMmk: Long,
            val serviceChargeMmk: Long,
            val refundMmk: Long,
            val netSalesMmk: Long,
            val cogsMmk: Long
        )

        fun computeSaleAccounting(sale: Sale): SaleAccounting {
            // Line filtering when product or category filter is active
            val relevantItems = sale.items.filter { item ->
                val prodMatch = filter.productId.isNullOrBlank() || item.productId == filter.productId
                val catMatch = filter.category.isNullOrBlank() ||
                    productMap[item.productId]?.category.equals(filter.category, ignoreCase = true)
                prodMatch && catMatch
            }
            val isFilteredSubset = !filter.productId.isNullOrBlank() || !filter.category.isNullOrBlank()
            val gross = if (isFilteredSubset) relevantItems.sumOf { it.lineTotalMmk } else sale.subtotalMmk
            val ratio = if (sale.subtotalMmk > 0L) gross.toDouble() / sale.subtotalMmk.toDouble() else 1.0
            val disc = if (isFilteredSubset) (sale.discountMmk * ratio).roundToLong() else sale.discountMmk
            val tax = if (isFilteredSubset) (sale.taxMmk * ratio).roundToLong() else sale.taxMmk
            val svc = if (isFilteredSubset) (sale.serviceChargeMmk * ratio).roundToLong() else sale.serviceChargeMmk

            var refundMmk = 0L
            var cogsMmk = 0L
            if (sale.parsedStatus == SaleStatus.REFUNDED) {
                refundMmk = gross - disc + tax + svc
                cogsMmk = 0L // All units returned -> COGS fully reversed
            } else {
                relevantItems.forEach { item ->
                    val refundedQty = sale.alreadyRefundedQty(item.productId).coerceAtMost(item.quantity)
                    val netSoldQty = (item.quantity - refundedQty).coerceAtLeast(0L)
                    if (refundedQty > 0L) {
                        val lineDiscountShare = if (sale.subtotalMmk > 0L) {
                            (sale.discountMmk.toDouble() * item.lineTotalMmk.toDouble() / sale.subtotalMmk.toDouble())
                        } else 0.0
                        val perUnitNetPrice = if (item.quantity > 0L) {
                            (item.lineTotalMmk - lineDiscountShare) / item.quantity.toDouble()
                        } else item.unitPriceMmk.toDouble()
                        refundMmk += (perUnitNetPrice * refundedQty).roundToLong()
                    }
                    val unitCost = resolveUnitCostAtSale(item.unitCostMmk, item.cogsMmk, item.quantity, productMap[item.productId])
                    cogsMmk += unitCost * netSoldQty
                }
            }

            val netSales = (gross - disc + tax + svc - refundMmk).coerceAtLeast(0L)
            return SaleAccounting(gross, disc, tax, svc, refundMmk, netSales, cogsMmk)
        }

        var grossRev = 0L
        var totalDisc = 0L
        var totalTax = 0L
        var totalSvc = 0L
        var totalRefunds = 0L
        var totalNetSales = 0L
        var totalCogs = 0L
        var completedTxCount = 0
        var refundedTxCount = 0

        val saleAccountingMap = HashMap<String, SaleAccounting>(currentSales.size)
        currentSales.forEach { s ->
            val acc = computeSaleAccounting(s)
            saleAccountingMap[s.id.ifBlank { s.receiptNumber }] = acc
            grossRev += acc.grossRevenueMmk
            totalDisc += acc.discountMmk
            totalTax += acc.taxMmk
            totalSvc += acc.serviceChargeMmk
            totalRefunds += acc.refundMmk
            totalNetSales += acc.netSalesMmk
            totalCogs += acc.cogsMmk
            if (s.parsedStatus == SaleStatus.REFUNDED) {
                refundedTxCount += 1
            } else {
                completedTxCount += 1
                if (s.parsedStatus == SaleStatus.PARTIALLY_REFUNDED) refundedTxCount += 1
            }
        }

        val prevNetSales = prevSales.sumOf { computeSaleAccounting(it).netSalesMmk }
        val prevCogs = prevSales.sumOf { computeSaleAccounting(it).cogsMmk }
        val prevOpex = prevExpenses.sumOf { it.amountMmk }
        val prevNetProfit = (prevNetSales - prevCogs) - prevOpex

        val grossProfit = totalNetSales - totalCogs
        val totalOpex = currentExpenses.sumOf { it.amountMmk }
        val netProfit = grossProfit - totalOpex
        val netLoss = if (netProfit < 0L) abs(netProfit) else 0L

        val damagedCost = currentMovements
            .filter { it.parsedType == StockMovementType.DAMAGED }
            .sumOf { mv ->
                val qty = abs(mv.quantityDelta)
                val cost = mv.unitCostMmk ?: productMap[mv.productId]?.purchasePriceMmk ?: 0L
                qty * cost
            }

        val totalPurchases = currentPurchases.sumOf { it.totalCostMmk }
        val totalPurchasesPaid = currentPurchases.sumOf { it.paidAmountMmk }
        val totalPayables = currentPurchases.sumOf { it.outstandingAmountMmk }
        val totalPurchaseUnits = currentPurchases.sumOf { p -> p.items.sumOf { it.quantity } }

        val activeProducts = products.filter { p ->
            !p.archived &&
                (filter.branchId.isNullOrBlank() || p.branchId == filter.branchId) &&
                (filter.category.isNullOrBlank() || p.category.equals(filter.category, ignoreCase = true)) &&
                (filter.productId.isNullOrBlank() || p.id == filter.productId)
        }
        val inventoryValuation = activeProducts.sumOf { it.stockQuantity.coerceAtLeast(0L) * it.purchasePriceMmk }
        val inventoryRetailVal = activeProducts.sumOf { it.stockQuantity.coerceAtLeast(0L) * it.sellingPriceMmk }
        val totalStockUnits = activeProducts.sumOf { it.stockQuantity.coerceAtLeast(0L) }

        val aov = if (completedTxCount > 0) totalNetSales / completedTxCount else 0L
        val grossMargin = if (totalNetSales > 0L) (grossProfit * 100.0) / totalNetSales.toDouble() else 0.0
        val netMargin = if (totalNetSales > 0L) (netProfit * 100.0) / totalNetSales.toDouble() else 0.0
        val salesDeltaPct = percentChange(totalNetSales, prevNetSales)
        val profitDeltaPct = percentChange(netProfit, prevNetProfit)

        val summary = FinancialSummary(
            grossRevenueMmk = grossRev,
            discountsMmk = totalDisc,
            taxMmk = totalTax,
            serviceChargeMmk = totalSvc,
            refundsMmk = totalRefunds,
            netSalesMmk = totalNetSales,
            cogsMmk = totalCogs,
            grossProfitMmk = grossProfit,
            grossMarginPercent = grossMargin,
            operatingExpensesMmk = totalOpex,
            damagedInventoryCostMmk = damagedCost,
            netProfitMmk = netProfit,
            netLossMmk = netLoss,
            netMarginPercent = netMargin,
            totalPurchasesMmk = totalPurchases,
            totalPurchasesPaidMmk = totalPurchasesPaid,
            outstandingSupplierPayablesMmk = totalPayables,
            totalPurchaseUnits = totalPurchaseUnits,
            inventoryValuationMmk = inventoryValuation,
            inventoryRetailValueMmk = inventoryRetailVal,
            totalUnitsInStock = totalStockUnits,
            completedTransactionCount = completedTxCount,
            refundedTransactionCount = refundedTxCount,
            averageOrderValueMmk = aov,
            excludedPendingMmQrCount = excludedPendingTxs.size,
            excludedPendingMmQrMmk = excludedPendingTxs.sumOf { it.amountMMK },
            previousNetSalesMmk = prevNetSales,
            previousNetProfitMmk = prevNetProfit,
            salesChangePercent = salesDeltaPct,
            profitChangePercent = profitDeltaPct
        )

        // --- TIME SERIES BUCKETS ---
        val useMonthlyBuckets = (window.endMs - window.startMs) > (62L * 86_400_000L)
        val keyFmt = SimpleDateFormat(if (useMonthlyBuckets) "yyyy-MM" else "yyyy-MM-dd", Locale.US).apply { timeZone = tz }
        val labelFmt = SimpleDateFormat(if (useMonthlyBuckets) "MMM yy" else "dd MMM", Locale.US).apply { timeZone = tz }

        data class MutableBucket(
            val key: String,
            val label: String,
            var netSales: Long = 0L,
            var purchases: Long = 0L,
            var cogs: Long = 0L,
            var expenses: Long = 0L,
            var txCount: Int = 0
        )

        val buckets = LinkedHashMap<String, MutableBucket>()
        val cursor = Calendar.getInstance(tz).apply { timeInMillis = window.startMs }
        var guard = 0
        while (cursor.timeInMillis <= window.endMs && guard < 400) {
            val d = cursor.time
            val k = keyFmt.format(d)
            if (!buckets.containsKey(k)) {
                buckets[k] = MutableBucket(k, labelFmt.format(d))
            }
            if (useMonthlyBuckets) cursor.add(Calendar.MONTH, 1) else cursor.add(Calendar.DAY_OF_YEAR, 1)
            guard++
        }

        currentSales.forEach { s ->
            val k = keyFmt.format(Date(saleTimeMs(s)))
            val acc = saleAccountingMap[s.id.ifBlank { s.receiptNumber }] ?: return@forEach
            val b = buckets.getOrPut(k) { MutableBucket(k, labelFmt.format(Date(saleTimeMs(s)))) }
            b.netSales += acc.netSalesMmk
            b.cogs += acc.cogsMmk
            if (s.parsedStatus != SaleStatus.REFUNDED) b.txCount += 1
        }
        currentPurchases.forEach { p ->
            val k = keyFmt.format(Date(purchaseTimeMs(p)))
            val b = buckets.getOrPut(k) { MutableBucket(k, labelFmt.format(Date(purchaseTimeMs(p)))) }
            b.purchases += p.totalCostMmk
        }
        currentExpenses.forEach { e ->
            val ts = e.effectiveTimestampMs.takeIf { it > 0L } ?: nowMs
            val k = keyFmt.format(Date(ts))
            val b = buckets.getOrPut(k) { MutableBucket(k, labelFmt.format(Date(ts))) }
            b.expenses += e.amountMmk
        }

        val trendBuckets = buckets.values.map { b ->
            val gp = b.netSales - b.cogs
            TrendBucket(
                key = b.key,
                label = b.label,
                netSalesMmk = b.netSales,
                purchasesMmk = b.purchases,
                cogsMmk = b.cogs,
                grossProfitMmk = gp,
                expensesMmk = b.expenses,
                netProfitMmk = gp - b.expenses,
                transactionCount = b.txCount
            )
        }

        // --- BREAKDOWNS ---
        val paymentBreakdown = PaymentMethod.entries.mapNotNull { method ->
            val matching = currentSales.filter { it.parsedPaymentMethod == method }
            if (matching.isEmpty()) return@mapNotNull null
            val amt = matching.sumOf { saleAccountingMap[it.id.ifBlank { it.receiptNumber }]?.netSalesMmk ?: 0L }
            BreakdownEntry(
                id = method.name,
                label = when (method) {
                    PaymentMethod.CASH -> "Cash"
                    PaymentMethod.MM_QR -> "Myanmar MM QR"
                    PaymentMethod.BANK_QR -> "Bank QR"
                    PaymentMethod.SPLIT -> "Split"
                },
                amountMmk = amt,
                count = matching.count { it.parsedStatus != SaleStatus.REFUNDED },
                sharePercent = if (totalNetSales > 0L) (amt * 100.0) / totalNetSales.toDouble() else 0.0
            )
        }.sortedByDescending { it.amountMmk }

        val branchBreakdown = currentSales
            .groupBy { it.branchId }
            .map { (bId, list) ->
                val amt = list.sumOf { saleAccountingMap[it.id.ifBlank { it.receiptNumber }]?.netSalesMmk ?: 0L }
                val cogs = list.sumOf { saleAccountingMap[it.id.ifBlank { it.receiptNumber }]?.cogsMmk ?: 0L }
                BreakdownEntry(
                    id = bId,
                    label = branchNames[bId] ?: bId.ifBlank { "Main Branch" },
                    amountMmk = amt,
                    secondaryAmountMmk = amt - cogs,
                    count = list.count { it.parsedStatus != SaleStatus.REFUNDED },
                    sharePercent = if (totalNetSales > 0L) (amt * 100.0) / totalNetSales.toDouble() else 0.0
                )
            }
            .sortedByDescending { it.amountMmk }

        val employeeBreakdown = currentSales
            .groupBy { it.cashierId.ifBlank { it.cashierName } }
            .map { (empId, list) ->
                val amt = list.sumOf { saleAccountingMap[it.id.ifBlank { it.receiptNumber }]?.netSalesMmk ?: 0L }
                val name = list.firstOrNull()?.cashierName?.ifBlank { empId } ?: empId
                BreakdownEntry(
                    id = empId,
                    label = name,
                    amountMmk = amt,
                    count = list.count { it.parsedStatus != SaleStatus.REFUNDED },
                    sharePercent = if (totalNetSales > 0L) (amt * 100.0) / totalNetSales.toDouble() else 0.0
                )
            }
            .sortedByDescending { it.amountMmk }

        val expenseCategoryBreakdown = ExpenseCategory.entries.mapNotNull { cat ->
            val matching = currentExpenses.filter { it.parsedCategory == cat }
            if (matching.isEmpty()) return@mapNotNull null
            val amt = matching.sumOf { it.amountMmk }
            BreakdownEntry(
                id = cat.name,
                label = "${cat.labelEn} • ${cat.labelMy}",
                amountMmk = amt,
                count = matching.size,
                sharePercent = if (totalOpex > 0L) (amt * 100.0) / totalOpex.toDouble() else 0.0
            )
        }.sortedByDescending { it.amountMmk }

        // --- PRODUCT-BY-PRODUCT ANALYSIS ---
        val productRows = activeProducts.map { prod ->
            var qtyPurchased = 0L
            var totalPurchaseCostForAvg = 0L
            currentPurchases.forEach { pur ->
                pur.items.filter { it.productId == prod.id }.forEach { pi ->
                    qtyPurchased += pi.quantity
                    totalPurchaseCostForAvg += pi.lineTotalMmk
                }
            }
            // Include RESTOCK movements if no purchase doc recorded for them
            val restockMovs = currentMovements.filter {
                it.productId == prod.id && it.parsedType == StockMovementType.RESTOCK && it.quantityDelta > 0L
            }
            if (qtyPurchased == 0L && restockMovs.isNotEmpty()) {
                qtyPurchased = restockMovs.sumOf { it.quantityDelta }
                totalPurchaseCostForAvg = restockMovs.sumOf { it.quantityDelta * (it.unitCostMmk ?: prod.purchasePriceMmk) }
            }

            var qtySoldNet = 0L
            var returnedQty = 0L
            var totalRev = 0L
            var totalProdCogs = 0L
            currentSales.forEach { s ->
                s.items.filter { it.productId == prod.id }.forEach { item ->
                    val refQty = if (s.parsedStatus == SaleStatus.REFUNDED) {
                        item.quantity
                    } else {
                        s.alreadyRefundedQty(prod.id).coerceAtMost(item.quantity)
                    }
                    val netQty = (item.quantity - refQty).coerceAtLeast(0L)
                    returnedQty += refQty
                    qtySoldNet += netQty
                    val lineDiscountShare = if (s.subtotalMmk > 0L) {
                        (s.discountMmk.toDouble() * item.lineTotalMmk.toDouble() / s.subtotalMmk.toDouble())
                    } else 0.0
                    val perUnitNet = if (item.quantity > 0L) {
                        (item.lineTotalMmk - lineDiscountShare) / item.quantity.toDouble()
                    } else item.unitPriceMmk.toDouble()
                    totalRev += (perUnitNet * netQty).roundToLong()
                    val unitCost = resolveUnitCostAtSale(item.unitCostMmk, item.cogsMmk, item.quantity, prod)
                    totalProdCogs += unitCost * netQty
                }
            }

            val damagedOrAdjQty = currentMovements
                .filter {
                    it.productId == prod.id &&
                        (it.parsedType == StockMovementType.DAMAGED ||
                            (it.parsedType == StockMovementType.ADJUSTMENT && it.quantityDelta < 0L))
                }
                .sumOf { abs(it.quantityDelta) }

            val avgCost = if (qtyPurchased > 0L) totalPurchaseCostForAvg / qtyPurchased else prod.purchasePriceMmk
            val gp = totalRev - totalProdCogs
            val marginPct = if (totalRev > 0L) (gp * 100.0) / totalRev.toDouble() else 0.0
            val stockVal = prod.stockQuantity.coerceAtLeast(0L) * prod.purchasePriceMmk

            ProductAnalyticsRow(
                productId = prod.id,
                productName = prod.name,
                sku = prod.sku,
                barcode = prod.barcode,
                category = prod.category,
                quantityPurchased = qtyPurchased,
                quantitySold = qtySoldNet,
                returnedQuantity = returnedQty,
                damagedOrAdjustedQuantity = damagedOrAdjQty,
                purchaseCostMmk = prod.purchasePriceMmk,
                averageCostMmk = avgCost,
                sellingPriceMmk = prod.sellingPriceMmk,
                totalSalesRevenueMmk = totalRev,
                totalCogsMmk = totalProdCogs,
                grossProfitMmk = gp,
                profitMarginPercent = marginPct,
                remainingStock = prod.stockQuantity,
                minStockAlert = prod.minStockAlert,
                stockValuationMmk = stockVal,
                isLowStock = prod.isLowStock,
                isOutOfStock = prod.isOutOfStock
            )
        }

        val soldRows = productRows.filter { it.quantitySold > 0L }
        val bestSelling = soldRows.sortedByDescending { it.quantitySold }
        val highestProfit = soldRows.sortedByDescending { it.grossProfitMmk }
        val lowestProfit = soldRows.sortedBy { it.grossProfitMmk }
        val slowMoving = soldRows.filter { it.quantitySold <= 2L }.sortedBy { it.quantitySold }
        val unsold = productRows.filter { it.quantitySold == 0L }.sortedByDescending { it.stockValuationMmk }
        val lowStock = productRows.filter { it.isLowStock }.sortedBy { it.remainingStock }
        val outOfStock = productRows.filter { it.isOutOfStock }

        // --- SUPPLIER ANALYSIS ---
        val supplierById = suppliers.associateBy { it.id }
        val supplierRows = currentPurchases
            .groupBy { it.supplierId.ifBlank { it.supplierName.lowercase(Locale.US) } }
            .map { (key, list) ->
                val name = supplierById[key]?.name ?: list.firstOrNull()?.supplierName?.ifBlank { "General Supplier" } ?: "General Supplier"
                SupplierAnalyticsRow(
                    supplierId = key,
                    supplierName = name,
                    purchaseCount = list.size,
                    totalUnitsPurchased = list.sumOf { p -> p.items.sumOf { it.quantity } },
                    totalPurchasedMmk = list.sumOf { it.totalCostMmk },
                    totalPaidMmk = list.sumOf { it.paidAmountMmk },
                    outstandingBalanceMmk = list.sumOf { it.outstandingAmountMmk }
                )
            }
            .sortedByDescending { it.totalPurchasedMmk }

        return BusinessAnalyticsReport(
            window = window,
            filter = filter,
            summary = summary,
            trendBuckets = trendBuckets,
            paymentMethodBreakdown = paymentBreakdown,
            branchBreakdown = branchBreakdown,
            employeeBreakdown = employeeBreakdown,
            expenseCategoryBreakdown = expenseCategoryBreakdown,
            productRows = productRows.sortedByDescending { it.totalSalesRevenueMmk },
            bestSellingProducts = bestSelling,
            highestProfitProducts = highestProfit,
            lowestProfitProducts = lowestProfit,
            slowMovingProducts = slowMoving,
            unsoldProducts = unsold,
            lowStockProducts = lowStock,
            outOfStockProducts = outOfStock,
            supplierRows = supplierRows,
            filteredSales = currentSales.sortedByDescending { saleTimeMs(it) },
            filteredPurchases = currentPurchases.sortedByDescending { purchaseTimeMs(it) },
            filteredExpenses = currentExpenses.sortedByDescending { it.effectiveTimestampMs }
        )
    }

    private fun resolveUnitCostAtSale(
        recordedUnitCostMmk: Long,
        recordedCogsMmk: Long,
        quantity: Long,
        product: Product?
    ): Long {
        if (recordedUnitCostMmk > 0L) return recordedUnitCostMmk
        if (recordedCogsMmk > 0L && quantity > 0L) return recordedCogsMmk / quantity
        return product?.purchasePriceMmk ?: 0L
    }

    private fun percentChange(current: Long, previous: Long): Double {
        if (previous == 0L) {
            return if (current > 0L) 100.0 else if (current < 0L) -100.0 else 0.0
        }
        return ((current - previous).toDouble() / abs(previous).toDouble()) * 100.0
    }
}
