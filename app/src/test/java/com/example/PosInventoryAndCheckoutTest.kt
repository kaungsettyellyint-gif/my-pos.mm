package com.example

import com.example.data.CartItem
import com.example.data.DuplicateBarcodeException
import com.example.data.InsufficientStockException
import com.example.data.LocalPreviewPosRepository
import com.example.data.PaymentMethod
import com.example.data.PosPricingCalculator
import com.example.data.SaleStatus
import com.example.data.StockMovementType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM verification suite for My POS core transactional integrity:
 * - Exact 10-step Coca-Cola inventory flow (5 -> sell 1 -> 4 -> sell 2 -> 2 -> block sell 3 -> partial refund 1 -> 3 -> full refund 2nd -> 4)
 * - Idempotent checkout retry protection (same saleId never double-deducts)
 * - Duplicate barcode rejection
 * - Exact integer MMK pricing, tax, service charge, and split payment validation
 * - Restock and stock adjustment audit trail
 */
class PosInventoryAndCheckoutTest {

    @Test
    fun `10-step Coca-Cola inventory flow with oversell guard and partial refund`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val biz = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()
        assertNotNull("Expected seeded Yangon Demo Mart business", biz)
        val business = biz!!

        // Step 1: Verify Coca-Cola initial stock = 5
        val initialProducts = repo.observeProducts(business.id).first()
        val coke0 = initialProducts.first { it.barcode == "5449000000996" }
        assertEquals("Coca-Cola", coke0.name)
        assertEquals(1000L, coke0.sellingPriceMmk)
        assertEquals(5L, coke0.stockQuantity)

        // Step 2: Sell 1 unit -> stock must become 4
        val sale1Res = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = "txn_coke_step1",
            cartItems = listOf(CartItem(coke0, 1L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 1000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Kaung Sett"
        )
        assertTrue("Sale 1 should succeed", sale1Res.isSuccess)
        val cokeAfter1 = repo.observeProducts(business.id).first().first { it.id == coke0.id }
        assertEquals(4L, cokeAfter1.stockQuantity)

        // Step 3: Sell 2 units -> stock must become 2
        val sale2Res = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = "txn_coke_step2",
            cartItems = listOf(CartItem(cokeAfter1, 2L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.BANK_QR,
            cashReceivedMmk = 2000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = "KBZPay #1002",
            cashierName = "Kaung Sett"
        )
        assertTrue("Sale 2 should succeed", sale2Res.isSuccess)
        val sale2 = sale2Res.getOrThrow()
        assertEquals(2000L, sale2.totalMmk)
        val cokeAfter2 = repo.observeProducts(business.id).first().first { it.id == coke0.id }
        assertEquals(2L, cokeAfter2.stockQuantity)

        // Step 4: Attempt to sell 3 units when only 2 left -> MUST FAIL with InsufficientStockException
        val oversellRes = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = "txn_coke_oversell",
            cartItems = listOf(CartItem(cokeAfter2, 3L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 3000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Kaung Sett"
        )
        assertTrue("Oversell must fail", oversellRes.isFailure)
        val err = oversellRes.exceptionOrNull()
        assertTrue("Expected InsufficientStockException, got $err", err is InsufficientStockException)
        val stockErr = err as InsufficientStockException
        assertEquals(2L, stockErr.available)
        assertEquals(3L, stockErr.requested)
        // Stock MUST remain untouched at 2
        assertEquals(2L, repo.observeProducts(business.id).first().first { it.id == coke0.id }.stockQuantity)

        // Step 5: Partial refund 1 returned unit from the 2-unit sale -> stock becomes 3, status PARTIALLY_REFUNDED
        val partialRefundRes = repo.refundSaleTransaction(
            business = business,
            sale = sale2,
            returnedQuantities = mapOf(coke0.id to 1L),
            reason = "Customer returned 1 bottle",
            performedByName = "Kaung Sett"
        )
        assertTrue("Partial refund should succeed", partialRefundRes.isSuccess)
        val partiallyRefundedSale = partialRefundRes.getOrThrow()
        assertEquals(SaleStatus.PARTIALLY_REFUNDED, partiallyRefundedSale.parsedStatus)
        assertEquals(1L, partiallyRefundedSale.alreadyRefundedQty(coke0.id))
        assertEquals(1L, partiallyRefundedSale.remainingRefundableQty(coke0.id))
        val cokeAfterPartial = repo.observeProducts(business.id).first().first { it.id == coke0.id }
        assertEquals(3L, cokeAfterPartial.stockQuantity)

        // Step 6: Inspect Coca-Cola stock movements in chronological order (oldest -> newest)
        val cokeMovements = repo.observeStockMovements(business.id).first()
            .filter { it.productId == coke0.id }
            .reversed()
        assertEquals(4, cokeMovements.size)
        // Movement 0: INITIAL +5 (0 -> 5)
        assertEquals(StockMovementType.INITIAL, cokeMovements[0].parsedType)
        assertEquals(5L, cokeMovements[0].quantityDelta)
        assertEquals(0L, cokeMovements[0].previousStock)
        assertEquals(5L, cokeMovements[0].newStock)
        // Movement 1: SALE -1 (5 -> 4)
        assertEquals(StockMovementType.SALE, cokeMovements[1].parsedType)
        assertEquals(-1L, cokeMovements[1].quantityDelta)
        assertEquals(5L, cokeMovements[1].previousStock)
        assertEquals(4L, cokeMovements[1].newStock)
        // Movement 2: SALE -2 (4 -> 2)
        assertEquals(StockMovementType.SALE, cokeMovements[2].parsedType)
        assertEquals(-2L, cokeMovements[2].quantityDelta)
        assertEquals(4L, cokeMovements[2].previousStock)
        assertEquals(2L, cokeMovements[2].newStock)
        // Movement 3: REFUND +1 (2 -> 3)
        assertEquals(StockMovementType.REFUND, cokeMovements[3].parsedType)
        assertEquals(1L, cokeMovements[3].quantityDelta)
        assertEquals(2L, cokeMovements[3].previousStock)
        assertEquals(3L, cokeMovements[3].newStock)

        // Step 7: Refund remaining 1 unit -> stock becomes 4, status becomes terminal REFUNDED
        val finalRefundRes = repo.refundSaleTransaction(
            business = business,
            sale = partiallyRefundedSale,
            returnedQuantities = mapOf(coke0.id to 1L),
            reason = "Customer returned 2nd bottle",
            performedByName = "Kaung Sett"
        )
        assertTrue("Final partial refund should succeed", finalRefundRes.isSuccess)
        val fullyRefunded = finalRefundRes.getOrThrow()
        assertEquals(SaleStatus.REFUNDED, fullyRefunded.parsedStatus)
        assertEquals(4L, repo.observeProducts(business.id).first().first { it.id == coke0.id }.stockQuantity)

        // Step 8: Attempting to refund an already REFUNDED sale must fail
        val overRefund = repo.refundSaleTransaction(
            business = business,
            sale = fullyRefunded,
            returnedQuantities = mapOf(coke0.id to 1L),
            reason = "Duplicate refund attempt",
            performedByName = "Kaung Sett"
        )
        assertTrue("Terminal REFUNDED sale must block further refunds", overRefund.isFailure)
        assertEquals(4L, repo.observeProducts(business.id).first().first { it.id == coke0.id }.stockQuantity)
    }

    @Test
    fun `idempotent checkout retry with same saleId never deducts stock twice`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val water = repo.observeProducts(business.id).first().first { it.barcode == "8850999320014" }
        assertEquals(10L, water.stockQuantity)

        val saleId = "txn_idempotent_retry_001"
        val firstAttempt = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = saleId,
            cartItems = listOf(CartItem(water, 3L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 2000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Kaung Sett"
        ).getOrThrow()

        // Retry exact same saleId (simulating network retry / double click)
        val retryAttempt = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = saleId,
            cartItems = listOf(CartItem(water, 3L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 2000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Kaung Sett"
        ).getOrThrow()

        assertEquals(firstAttempt.id, retryAttempt.id)
        assertEquals(firstAttempt.receiptNumber, retryAttempt.receiptNumber)
        // Stock deducted ONCE only: 10 - 3 = 7 (NOT 4!)
        val waterAfter = repo.observeProducts(business.id).first().first { it.id == water.id }
        assertEquals(7L, waterAfter.stockQuantity)
    }

    @Test
    fun `duplicate barcode is rejected for active products`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!

        val res = repo.saveProduct(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            existingProduct = null,
            name = "Coca-Cola Duplicate",
            sku = "BEV-DUP",
            barcode = "5449000000996", // already assigned to Coca-Cola
            category = "Beverages",
            unit = "bottle",
            variants = emptyList(),
            imageUri = null,
            purchasePriceMmk = 700L,
            sellingPriceMmk = 1000L,
            stockQuantity = 10L,
            minStockAlert = 2L,
            performedByName = "Kaung Sett"
        )
        assertTrue("Duplicate barcode must fail", res.isFailure)
        assertTrue(
            "Expected DuplicateBarcodeException",
            res.exceptionOrNull() is DuplicateBarcodeException
        )
    }

    @Test
    fun `integer MMK pricing calculator handles discount tax service charge and split payment`() {
        // Subtotal 10,000 MMK - 1,000 discount = 9,000 taxable base
        // 5% tax = 450 MMK, 10% service charge = 900 MMK -> Total = 10,350 MMK
        val totals = PosPricingCalculator.calculateTotals(
            subtotalMmk = 10_000L,
            discountMmk = 1_000L,
            taxRatePercent = 5L,
            serviceChargePercent = 10L
        )
        assertEquals(10_000L, totals.subtotalMmk)
        assertEquals(1_000L, totals.discountMmk)
        assertEquals(9_000L, totals.taxableBaseMmk)
        assertEquals(450L, totals.taxMmk)
        assertEquals(900L, totals.serviceChargeMmk)
        assertEquals(10_350L, totals.totalMmk)

        // Split payment: 5,000 Bank/QR + 6,000 Cash = 11,000 received -> 650 MMK change
        val split = PosPricingCalculator.validatePayment(
            method = PaymentMethod.SPLIT,
            totalMmk = totals.totalMmk,
            cashReceivedMmk = 0L,
            splitCashMmk = 6_000L,
            splitBankQrMmk = 5_000L
        )
        assertEquals(11_000L, split.cashReceivedMmk)
        assertEquals(6_000L, split.splitCashMmk)
        assertEquals(5_000L, split.splitBankQrMmk)
        assertEquals(650L, split.changeMmk)

        // Half-up rounding test: 5% of 150 MMK = 7.5 -> rounds half-up to 8 MMK
        val oddTotals = PosPricingCalculator.calculateTotals(
            subtotalMmk = 150L,
            discountMmk = 0L,
            taxRatePercent = 5L,
            serviceChargePercent = 0L
        )
        assertEquals(8L, oddTotals.taxMmk)
        assertEquals(158L, oddTotals.totalMmk)
    }

    @Test
    fun `restock and manual adjustment create accurate movement records`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val noodles = repo.observeProducts(business.id).first().first { it.barcode == "8850123456789" }
        assertEquals(20L, noodles.stockQuantity)

        // Restock +15 -> 35
        assertTrue(
            repo.updateStockTransaction(
                business = business,
                product = noodles,
                type = StockMovementType.RESTOCK,
                targetOrDeltaQuantity = 15L,
                note = "Supplier delivery",
                performedByName = "Kaung Sett"
            ).isSuccess
        )
        val afterRestock = repo.observeProducts(business.id).first().first { it.id == noodles.id }
        assertEquals(35L, afterRestock.stockQuantity)

        // Manual stock count adjustment -> set to 30 (delta -5)
        assertTrue(
            repo.updateStockTransaction(
                business = business,
                product = afterRestock,
                type = StockMovementType.ADJUSTMENT,
                targetOrDeltaQuantity = 30L,
                note = "Damaged packs removed",
                performedByName = "Kaung Sett"
            ).isSuccess
        )
        val afterAdjust = repo.observeProducts(business.id).first().first { it.id == noodles.id }
        assertEquals(30L, afterAdjust.stockQuantity)

        val moves = repo.observeStockMovements(business.id).first()
            .filter { it.productId == noodles.id }
            .reversed()
        assertEquals(3, moves.size)
        assertEquals(StockMovementType.RESTOCK, moves[1].parsedType)
        assertEquals(15L, moves[1].quantityDelta)
        assertEquals(StockMovementType.ADJUSTMENT, moves[2].parsedType)
        assertEquals(-5L, moves[2].quantityDelta)
        assertEquals(35L, moves[2].previousStock)
        assertEquals(30L, moves[2].newStock)
    }
}
