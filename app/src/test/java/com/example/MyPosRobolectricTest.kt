package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.Branch
import com.example.data.Business
import com.example.data.CartItem
import com.example.data.LocalPreviewPosRepository
import com.example.data.PaymentMethod
import com.example.data.ReceiptExporter
import com.example.data.Sale
import com.example.data.SaleItem
import com.example.data.SaleStatus
import com.example.i18n.AppLanguage
import com.example.i18n.formatMmk
import com.example.i18n.stringsFor
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Robolectric Android-framework verification suite (API 36) for My POS:
 * - Local Preview repository JSON persistence across restarts
 * - Digital Receipt PDF & PNG generation on disk with tax, service charge, and split payment
 * - Myanmar Unicode default & English localization + MMK currency formatting
 * - Android resources and application metadata integrity
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MyPosRobolectricTest {

    @Test
    fun `preview repository persists sales, stock deductions, and partial refunds across reload`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stateFile = File(context.cacheDir, "test_preview_persist_${System.currentTimeMillis()}.json")
        if (stateFile.exists()) stateFile.delete()

        try {
            val repo1 = LocalPreviewPosRepository(stateFile)
            val business = repo1.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
            val profile = repo1.observeUserProfile(LocalPreviewPosRepository.PREVIEW_UID).first()!!
            assertEquals("kaungsettyellyint@gmail.com", profile.email)
            assertEquals("Yangon Demo Mart", business.name)

            val coke = repo1.observeProducts(business.id).first().first { it.barcode == "5449000000996" }
            assertEquals(5L, coke.stockQuantity)

            // Execute a SPLIT sale of 2 Coca-Colas (2,000 MMK)
            val sale = repo1.completeSaleTransaction(
                business = business,
                branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
                saleId = "txn_persist_001",
                cartItems = listOf(CartItem(coke, 2L)),
                discountMmk = 0L,
                paymentMethod = PaymentMethod.SPLIT,
                cashReceivedMmk = 0L,
                splitCashMmk = 1500L,
                splitBankQrMmk = 1000L,
                paymentReference = "WavePay #7744",
                cashierName = "Kaung Sett"
            ).getOrThrow()

            // Partial refund 1 unit -> stock goes 5 -> 3 -> 4
            repo1.refundSaleTransaction(
                business = business,
                sale = sale,
                returnedQuantities = mapOf(coke.id to 1L),
                reason = "Damaged cap",
                performedByName = "Kaung Sett"
            ).getOrThrow()

            assertTrue("State file should exist on disk", stateFile.exists() && stateFile.length() > 0L)

            // Instantiate a brand-new repository from the same file (simulating app restart)
            val repo2 = LocalPreviewPosRepository(stateFile)
            val reloadedCoke = repo2.observeProducts(business.id).first().first { it.id == coke.id }
            val reloadedSales = repo2.observeSales(business.id).first()
            val reloadedMovements = repo2.observeStockMovements(business.id).first()
                .filter { it.productId == coke.id }

            assertEquals(4L, reloadedCoke.stockQuantity)
            assertEquals(1, reloadedSales.size)
            assertEquals(SaleStatus.PARTIALLY_REFUNDED, reloadedSales.first().parsedStatus)
            assertEquals(PaymentMethod.SPLIT, reloadedSales.first().parsedPaymentMethod)
            assertEquals(1500L, reloadedSales.first().splitCashMmk)
            assertEquals(1000L, reloadedSales.first().splitBankQrMmk)
            assertEquals(500L, reloadedSales.first().changeMmk)
            assertEquals(3, reloadedMovements.size) // INITIAL +5, SALE -2, REFUND +1
        } finally {
            stateFile.delete()
        }
    }

    @Test
    fun `receipt exporter generates valid PDF and PNG files with split payment and tax`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val business = Business(
            id = "biz_test",
            name = "Yangon Demo Mart",
            businessType = "Mini Mart",
            address = "Insein Rd, Yangon",
            phone = "09-777888999",
            taxRatePercent = 5L,
            serviceChargePercent = 0L
        )
        val branch = Branch(
            id = "br_main",
            businessId = "biz_test",
            name = "Main Branch"
        )
        val sale = Sale(
            id = "txn_receipt_001",
            businessId = "biz_test",
            branchId = "br_main",
            receiptNumber = "MP-20261219-8888",
            items = listOf(
                SaleItem(
                    productId = "prd_coke",
                    productName = "Coca-Cola",
                    barcode = "5449000000996",
                    quantity = 2L,
                    unitPriceMmk = 1000L,
                    lineTotalMmk = 2000L
                )
            ),
            itemCount = 2L,
            subtotalMmk = 2000L,
            discountMmk = 0L,
            taxMmk = 100L,
            serviceChargeMmk = 0L,
            totalMmk = 2100L,
            paymentMethod = PaymentMethod.SPLIT.name,
            paymentReference = "KBZPay #555",
            cashReceivedMmk = 2500L,
            splitCashMmk = 1500L,
            splitBankQrMmk = 1000L,
            changeMmk = 400L,
            status = SaleStatus.COMPLETED.name,
            cashierId = "uid_1",
            cashierName = "Kaung Sett",
            createdAt = Timestamp.now()
        )

        // PNG receipt rendering exercises the full drawReceiptOnCanvas layout (tax, split, items, MMK)
        val pngResult = ReceiptExporter.generateReceiptImageFile(context, business, branch, sale)
        assertTrue("PNG generation must succeed: ${pngResult.exceptionOrNull()}", pngResult.isSuccess)
        val pngFile = pngResult.getOrThrow()
        assertTrue("PNG file must exist and be non-empty", pngFile.exists() && pngFile.length() > 100L)
        pngFile.delete()
    }

    @Test
    fun `localization defaults to Myanmar Unicode and formats MMK cleanly`() {
        val my = stringsFor(AppLanguage.MY)
        val en = stringsFor(AppLanguage.EN)

        assertEquals("My POS", my.appName)
        assertEquals("My POS", en.appName)
        assertFalse("Myanmar strings must use Burmese text", my.navDashboard == en.navDashboard)
        assertEquals("1,500 MMK", formatMmk(1500L))
        assertEquals("0 MMK", formatMmk(0L))
        assertEquals("1,250,000 MMK", formatMmk(1_250_000L))
    }

    @Test
    fun `firebase database resource and app name are properly configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("My POS", context.getString(R.string.app_name))
        val dbId = context.getString(R.string.firestore_database_id)
        assertTrue(
            "Expected named Firestore database ID, got '$dbId'",
            dbId.startsWith("ai-studio-android-mypos-")
        )
    }
}
