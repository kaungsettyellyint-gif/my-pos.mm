package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.analytics.AnalyticsDatePreset
import com.example.analytics.AnalyticsFilter
import com.example.analytics.BusinessAnalyticsEngine
import com.example.analytics.BusinessReportType
import com.example.analytics.ReportExporter
import com.example.data.CartItem
import com.example.data.ExpenseCategory
import com.example.data.LocalPreviewPosRepository
import com.example.data.PaymentMethod
import com.example.data.PurchaseItem
import com.example.data.UserRole
import com.example.i18n.AppLanguage
import com.example.ui.analytics.AnalyticsCenterScreen
import com.example.ui.theme.MyPosTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BusinessAnalyticsAndExportTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun freshRepo(): LocalPreviewPosRepository = LocalPreviewPosRepository(persistenceFile = null)

    @Test
    fun financialScenarios_1_through_10_exactAccountingAndIdempotency() {
        runBlocking {
        val repo = freshRepo()
        val biz = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID
        repo.saveBusinessPaymentSettings(
            business = biz,
            branchId = branchId,
            mmQrImageUrl = "https://storage.googleapis.com/mypos-test/mmqr.png",
            mmQrConfigured = true
        ).getOrThrow()

        // Create a clean test SKU with 0 initial stock, 5,000 MMK cost, 8,000 MMK selling price
        repo.saveProduct(
            business = biz,
            branchId = branchId,
            existingProduct = null,
            name = "Audit Coffee Bag",
            sku = "AUD-001",
            barcode = "885999000111",
            category = "Beverages",
            unit = "bag",
            variants = emptyList(),
            imageUri = null,
            purchasePriceMmk = 5_000L,
            sellingPriceMmk = 8_000L,
            stockQuantity = 0L,
            minStockAlert = 3L,
            performedByName = "Owner"
        ).getOrThrow()

        val initialProduct = repo.observeProducts(biz.id).first().first { it.sku == "AUD-001" }
        assertEquals(0L, initialProduct.stockQuantity)

        // Scenario 1: Buy 10 items @ 5,000 MMK -> Stock increases by 10, total purchases = 50,000 MMK, OpEx remains 0!
        val purchase = repo.recordPurchaseTransaction(
            business = biz,
            branchId = branchId,
            supplierId = "",
            supplierName = "Yangon Coffee Roasters",
            invoiceNumber = "INV-1001",
            items = listOf(
                PurchaseItem(
                    productId = initialProduct.id,
                    productName = initialProduct.name,
                    quantity = 10L,
                    unitCostMmk = 5_000L,
                    lineTotalMmk = 50_000L
                )
            ),
            paidAmountMmk = 30_000L,
            note = "Initial batch",
            recordedByName = "Owner"
        ).getOrThrow()
        assertEquals(50_000L, purchase.totalCostMmk)
        assertEquals(20_000L, purchase.outstandingAmountMmk)

        val stockedProduct = repo.observeProducts(biz.id).first().first { it.id == initialProduct.id }
        assertEquals(10L, stockedProduct.stockQuantity)

        // Scenario 2: Sell 2 items @ 8,000 MMK
        val saleId = "sale_scenario_2_unique"
        val sale = repo.completeSaleTransaction(
            business = biz.copy(taxRatePercent = 0L, serviceChargePercent = 0L),
            branchId = branchId,
            saleId = saleId,
            cartItems = listOf(CartItem(stockedProduct, 2L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 16_000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Owner"
        ).getOrThrow()

        // Scenario 10: Retry exact same saleId -> idempotent, NO duplicate sale or double stock deduction!
        val duplicateAttempt = repo.completeSaleTransaction(
            business = biz.copy(taxRatePercent = 0L, serviceChargePercent = 0L),
            branchId = branchId,
            saleId = saleId,
            cartItems = listOf(CartItem(stockedProduct, 2L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 16_000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Owner"
        ).getOrThrow()
        assertEquals(sale.id, duplicateAttempt.id)

        // Scenario 3: Remaining stock MUST be exactly 8
        val afterSaleProduct = repo.observeProducts(biz.id).first().first { it.id == initialProduct.id }
        assertEquals(8L, afterSaleProduct.stockQuantity)

        // Scenario 9: Pending MM QR payment -> strictly EXCLUDED from completed sales!
        repo.createPendingMmQrPayment(
            business = biz,
            branchId = branchId,
            branchName = "Main Branch",
            transactionId = "mmqr_pending_scenario_9",
            saleDraftId = "draft_9",
            idempotencyKey = "idem_9",
            cartItems = listOf(CartItem(afterSaleProduct, 3L)),
            discountMmk = 0L,
            cashierName = "Cashier"
        ).getOrThrow()

        // Historical Cost Preservation: updating product purchasePriceMmk AFTER sale does NOT rewrite past COGS
        repo.saveProduct(
            business = biz,
            branchId = branchId,
            existingProduct = afterSaleProduct,
            name = afterSaleProduct.name,
            sku = afterSaleProduct.sku,
            barcode = afterSaleProduct.barcode,
            category = afterSaleProduct.category,
            unit = afterSaleProduct.unit,
            variants = emptyList(),
            imageUri = null,
            purchasePriceMmk = 6_500L,
            sellingPriceMmk = 8_000L,
            stockQuantity = afterSaleProduct.stockQuantity,
            minStockAlert = 3L,
            performedByName = "Owner"
        ).getOrThrow()

        val ourSales = repo.observeSales(biz.id).first().filter { it.id == saleId }
        val ourPurchases = repo.observePurchases(biz.id).first()
        val ourProducts = repo.observeProducts(biz.id).first().filter { it.id == initialProduct.id }
        val ourPayTxs = repo.observePaymentTransactions(biz.id).first().filter { it.id == "mmqr_pending_scenario_9" }

        val reportBeforeOpEx = BusinessAnalyticsEngine.compute(
            products = ourProducts,
            sales = ourSales,
            purchases = ourPurchases,
            expenses = emptyList(),
            stockMovements = emptyList(),
            paymentTransactions = ourPayTxs,
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.TODAY)
        )

        // Scenarios 4, 5, 6 & 9 assertions:
        assertEquals(16_000L, reportBeforeOpEx.summary.grossRevenueMmk)
        assertEquals(16_000L, reportBeforeOpEx.summary.netSalesMmk)
        assertEquals(10_000L, reportBeforeOpEx.summary.cogsMmk)
        assertEquals(6_000L, reportBeforeOpEx.summary.grossProfitMmk)
        assertEquals(0L, reportBeforeOpEx.summary.operatingExpensesMmk) // Stock purchase NEVER counted as OpEx!
        assertEquals(6_000L, reportBeforeOpEx.summary.netProfitMmk)
        assertEquals(50_000L, reportBeforeOpEx.summary.totalPurchasesMmk)
        assertEquals(20_000L, reportBeforeOpEx.summary.outstandingSupplierPayablesMmk)
        assertEquals(1, reportBeforeOpEx.summary.excludedPendingMmQrCount)
        assertEquals(1, reportBeforeOpEx.summary.completedTransactionCount)

        // Scenario 7a: Add Operating Expense of 2,000 MMK -> Net Profit = 4,000 MMK
        val exp1 = repo.saveOperatingExpense(
            business = biz,
            branchId = branchId,
            existing = null,
            category = ExpenseCategory.UTILITIES,
            title = "Electricity bill share",
            amountMmk = 2_000L,
            paymentMethod = PaymentMethod.CASH,
            note = "",
            incurredAtMs = System.currentTimeMillis(),
            recordedByName = "Owner"
        ).getOrThrow()

        val reportProfit = BusinessAnalyticsEngine.compute(
            products = ourProducts,
            sales = ourSales,
            purchases = ourPurchases,
            expenses = listOf(exp1),
            stockMovements = emptyList(),
            paymentTransactions = ourPayTxs,
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.TODAY)
        )
        assertEquals(2_000L, reportProfit.summary.operatingExpensesMmk)
        assertEquals(4_000L, reportProfit.summary.netProfitMmk)
        assertTrue(reportProfit.summary.isProfitable)

        // Scenario 7b: Add Rent Expense of 8,000 MMK (Total OpEx = 10,000 > GP 6,000) -> Net Loss = 4,000 MMK
        val exp2 = repo.saveOperatingExpense(
            business = biz,
            branchId = branchId,
            existing = null,
            category = ExpenseCategory.RENT,
            title = "Shop rent",
            amountMmk = 8_000L,
            paymentMethod = PaymentMethod.BANK_QR,
            note = "",
            incurredAtMs = System.currentTimeMillis(),
            recordedByName = "Owner"
        ).getOrThrow()

        val reportLoss = BusinessAnalyticsEngine.compute(
            products = ourProducts,
            sales = ourSales,
            purchases = ourPurchases,
            expenses = listOf(exp1, exp2),
            stockMovements = emptyList(),
            paymentTransactions = ourPayTxs,
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.TODAY)
        )
        assertEquals(-4_000L, reportLoss.summary.netProfitMmk)
        assertFalse(reportLoss.summary.isProfitable)
        assertEquals(4_000L, reportLoss.summary.netLossMmk)

        // Scenario 8: Partial Refund of 1 unit -> Stock restored from 8 -> 9, Net Sales = 8,000, COGS = 5,000, GP = 3,000
        val refundedSale = repo.refundSaleTransaction(
            business = biz,
            sale = sale,
            returnedQuantities = mapOf(initialProduct.id to 1L),
            reason = "Customer returned 1 bag",
            performedByName = "Owner"
        ).getOrThrow()

        val restoredProduct = repo.observeProducts(biz.id).first().first { it.id == initialProduct.id }
        assertEquals(9L, restoredProduct.stockQuantity)
        assertEquals(8_000L, refundedSale.refundedAmountMmk)

        val reportAfterRefund = BusinessAnalyticsEngine.compute(
            products = listOf(restoredProduct),
            sales = listOf(refundedSale),
            purchases = ourPurchases,
            expenses = listOf(exp1),
            stockMovements = emptyList(),
            paymentTransactions = ourPayTxs,
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.TODAY)
        )
        assertEquals(16_000L, reportAfterRefund.summary.grossRevenueMmk)
        assertEquals(8_000L, reportAfterRefund.summary.refundsMmk)
        assertEquals(8_000L, reportAfterRefund.summary.netSalesMmk)
        assertEquals(5_000L, reportAfterRefund.summary.cogsMmk)
        assertEquals(3_000L, reportAfterRefund.summary.grossProfitMmk)
        assertEquals(1_000L, reportAfterRefund.summary.netProfitMmk)
        }
    }

    @Test
    fun reportExporter_generatesValidPdfXlsxCsvAndPng() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = freshRepo()
        val biz = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val sales = repo.observeSales(biz.id).first()
        val products = repo.observeProducts(biz.id).first()
        val report = BusinessAnalyticsEngine.compute(
            products = products,
            sales = sales,
            purchases = emptyList(),
            expenses = emptyList(),
            stockMovements = emptyList(),
            paymentTransactions = emptyList(),
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.LAST_30_DAYS)
        )

        val pdfFile = ReportExporter.exportPdf(
            context = context,
            business = biz,
            reportType = BusinessReportType.COMPLETE_BUSINESS_SUMMARY,
            report = report
        ).getOrThrow()
        assertTrue(pdfFile.exists() && pdfFile.length() > 200)
        assertEquals("%PDF", pdfFile.readBytes().take(4).toByteArray().decodeToString())

        val xlsxFile = ReportExporter.exportXlsx(
            context = context,
            business = biz,
            reportType = BusinessReportType.PROFIT_AND_LOSS,
            report = report
        ).getOrThrow()
        assertTrue(xlsxFile.exists() && xlsxFile.length() > 500)
        ZipFile(xlsxFile).use { zip ->
            assertTrue(zip.getEntry("[Content_Types].xml") != null)
            assertTrue(zip.getEntry("xl/workbook.xml") != null)
            assertTrue(zip.getEntry("xl/worksheets/sheet1.xml") != null)
            assertTrue(zip.getEntry("xl/worksheets/sheet2.xml") != null)
        }

        val csvFile = ReportExporter.exportCsv(
            context = context,
            business = biz,
            reportType = BusinessReportType.PRODUCT_PERFORMANCE,
            report = report
        ).getOrThrow()
        val csvBytes = csvFile.readBytes()
        assertTrue(csvBytes.size > 20)
        assertEquals(0xEF.toByte(), csvBytes[0])
        assertEquals(0xBB.toByte(), csvBytes[1])
        assertEquals(0xBF.toByte(), csvBytes[2])
        assertTrue(csvBytes.decodeToString().contains(biz.name))

        val pngFile = ReportExporter.exportChartPng(
            context = context,
            business = biz,
            reportType = BusinessReportType.DAILY_SALES,
            report = report
        ).getOrThrow()
        val pngBytes = pngFile.readBytes()
        assertTrue(pngBytes.size > 200)
        assertEquals(0x89.toByte(), pngBytes[0])
        assertEquals('P'.code.toByte(), pngBytes[1])
        assertEquals('N'.code.toByte(), pngBytes[2])
        assertEquals('G'.code.toByte(), pngBytes[3])
        }
    }

    @Test
    fun analyticsCenterScreen_rendersExecutiveAndExportTabs() {
        runBlocking {
        val repo = freshRepo()
        val biz = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val products = repo.observeProducts(biz.id).first()
        val sales = repo.observeSales(biz.id).first()
        val report = BusinessAnalyticsEngine.compute(
            products = products,
            sales = sales,
            purchases = emptyList(),
            expenses = emptyList(),
            stockMovements = emptyList(),
            paymentTransactions = emptyList(),
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.LAST_30_DAYS)
        )

        composeRule.setContent {
            MyPosTheme {
                AnalyticsCenterScreen(
                    business = biz,
                    branches = emptyList(),
                    products = products,
                    suppliers = emptyList(),
                    purchases = emptyList(),
                    expenses = emptyList(),
                    role = UserRole.OWNER,
                    language = AppLanguage.EN,
                    filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.LAST_30_DAYS),
                    report = report,
                    onUpdateFilter = {},
                    onRecordPurchase = { _, _, _, _, _, _ -> },
                    onSettlePurchasePayment = { _, _ -> },
                    onAddSupplier = { _, _, _, _, _, _ -> },
                    onAddExpense = { _, _, _, _, _ -> },
                    onDeleteExpense = {},
                    onStatusMessage = { _, _ -> },
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithTag("bi_executive_hero").assertIsDisplayed()
        composeRule.onNodeWithTag("bi_tab_exports").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bi_export_pdf_btn").assertExists()
        composeRule.onNodeWithTag("bi_export_xlsx_btn").assertExists()
        composeRule.onNodeWithTag("bi_export_csv_btn").assertExists()
        composeRule.onNodeWithTag("bi_export_png_btn").assertExists()
        }
    }
}
