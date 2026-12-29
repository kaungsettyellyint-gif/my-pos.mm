package com.example

import com.example.data.CartItem
import com.example.data.LocalPreviewPosRepository
import com.example.data.MmQrNotConfiguredException
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.PaymentMethod
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.SaleItem
import com.example.data.UnauthorizedPaymentActionException
import com.example.data.UserRole
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * End-to-end verification suite for My POS Advanced Cash & Myanmar MM QR Payment Module:
 * - TEST A: Cash Payment (5,000 MMK) + change calculation + double-tap idempotency
 * - TEST B: Myanmar MM QR Payment (5,000 MMK) unconfigured block -> pending -> owner manual confirm
 * - TEST C: Duplicate MM QR confirmation idempotency (1 sale, 1 stock deduction)
 * - TEST D: Cancel pending MM QR payment (0 revenue, stock untouched, terminal lock)
 * - TEST E: RBAC permissions (Cashier blocked from MM QR confirmation & QR settings; Owner/Manager allowed)
 * - TEST F: Offline pending MM QR persistence, never auto-completed, safe sync as PENDING_CONFIRMATION
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentModuleTests {

    @Test
    fun `TEST A - Cash payment 5000 MMK records sale once, computes change, deducts stock once, and is idempotent`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val coke = repo.observeProducts(business.id).first().first { it.barcode == "5449000000996" }
        assertEquals(5L, coke.stockQuantity)
        assertEquals(1000L, coke.sellingPriceMmk)

        // 5 x 1,000 MMK = 5,000 MMK cart; cash received = 10,000 MMK -> change = 5,000 MMK
        val saleId = "txn_test_a_cash_5000"
        val res1 = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = saleId,
            cartItems = listOf(CartItem(coke, 5L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 10_000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Kaung Sett"
        )
        assertTrue("Cash sale should succeed", res1.isSuccess)
        val sale1 = res1.getOrThrow()
        assertEquals(5_000L, sale1.totalMmk)
        assertEquals(10_000L, sale1.cashReceivedMmk)
        assertEquals(5_000L, sale1.changeMmk)
        assertEquals(PaymentMethod.CASH, sale1.parsedPaymentMethod)
        assertTrue("Receipt number must be generated", sale1.receiptNumber.isNotBlank())

        // Inventory deducted once: 5 -> 0
        val cokeAfter1 = repo.observeProducts(business.id).first().first { it.id == coke.id }
        assertEquals(0L, cokeAfter1.stockQuantity)

        // Simulate repeated tap on CONFIRM CASH PAYMENT with the exact same saleId
        val res2 = repo.completeSaleTransaction(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            saleId = saleId,
            cartItems = listOf(CartItem(coke, 5L)),
            discountMmk = 0L,
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 10_000L,
            splitCashMmk = 0L,
            splitBankQrMmk = 0L,
            paymentReference = null,
            cashierName = "Kaung Sett"
        )
        assertTrue("Duplicate confirm tap must be idempotent", res2.isSuccess)
        assertEquals(sale1.id, res2.getOrThrow().id)
        assertEquals(1, repo.observeSales(business.id).first().size)
        assertEquals(0L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)

        // PaymentTransaction audit record created as COMPLETED CASH
        val txs = repo.observePaymentTransactions(business.id).first()
        assertEquals(1, txs.size)
        assertEquals(PaymentMethod.CASH, txs.first().parsedPaymentMethod)
        assertEquals(PaymentTransactionStatus.COMPLETED, txs.first().parsedStatus)
        assertEquals(5_000L, txs.first().amountMMK)
    }

    @Test
    fun `TEST B - MM QR 5000 MMK blocked when unconfigured, stays pending with 0 revenue until owner confirms`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID
        val coke = repo.observeProducts(business.id).first().first { it.barcode == "5449000000996" }

        // 1. Before owner uploads MM QR -> must fail with exact required message
        val blockedAttempt = repo.createPendingMmQrPayment(
            business = business,
            branchId = branchId,
            branchName = "Main Branch",
            transactionId = "mmqr_unconfigured",
            saleDraftId = "sale_unconfigured",
            idempotencyKey = "idem_unconfigured",
            cartItems = listOf(CartItem(coke, 5L)),
            discountMmk = 0L,
            cashierName = "Cashier"
        )
        assertTrue("MM QR must fail when unconfigured", blockedAttempt.isFailure)
        assertTrue(blockedAttempt.exceptionOrNull() is MmQrNotConfiguredException)
        assertEquals(
            "MM QR has not been configured by the business owner.",
            blockedAttempt.exceptionOrNull()?.message
        )

        // 2. Owner configures real merchant MM QR image
        val saveQr = repo.saveBusinessPaymentSettings(
            business = business,
            branchId = branchId,
            mmQrImageUrl = "https://firebasestorage.example/merchant_mmqr.png",
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true
        )
        assertTrue("Owner saving MM QR settings must succeed", saveQr.isSuccess)
        val settings = repo.observePaymentSettings(business.id).first()
        assertTrue(settings.first { it.branchId == branchId }.isUsable)

        // 3. Create PENDING_CONFIRMATION MM QR payment for 5,000 MMK
        val pendingRes = repo.createPendingMmQrPayment(
            business = business,
            branchId = branchId,
            branchName = "Main Branch",
            transactionId = "mmqr_test_b_5000",
            saleDraftId = "sale_test_b_5000",
            idempotencyKey = "idem_test_b_5000",
            cartItems = listOf(CartItem(coke, 5L)),
            discountMmk = 0L,
            cashierName = "Cashier"
        )
        assertTrue("Pending MM QR creation should succeed", pendingRes.isSuccess)
        val pendingTx = pendingRes.getOrThrow()
        assertEquals(PaymentTransactionStatus.PENDING_CONFIRMATION, pendingTx.parsedStatus)
        assertEquals(PaymentMethod.MM_QR, pendingTx.parsedPaymentMethod)
        assertEquals(5_000L, pendingTx.amountMMK)

        // 4. Before confirmation: NO completed sales, NO stock deduction!
        assertEquals(0, repo.observeSales(business.id).first().size)
        assertEquals(5L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)

        // 5. Owner manually confirms ("ငွေပေးချေခြင်း အတည်ပြုပြီး")
        val confirmRes = repo.confirmMmQrPaymentTransaction(
            business = business,
            paymentTransaction = pendingTx,
            confirmerRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmerName = "Kaung Sett"
        )
        assertTrue("Owner confirmation should succeed", confirmRes.isSuccess)
        val completedSale = confirmRes.getOrThrow()
        assertEquals(5_000L, completedSale.totalMmk)
        assertEquals(PaymentMethod.MM_QR, completedSale.parsedPaymentMethod)
        assertTrue(completedSale.receiptNumber.isNotBlank())
        assertEquals(pendingTx.id, completedSale.paymentTransactionId)

        // 6. After confirmation: 1 completed MM QR sale, stock deducted once (5 -> 0), tx COMPLETED
        assertEquals(1, repo.observeSales(business.id).first().size)
        assertEquals(0L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)
        val updatedTx = repo.observePaymentTransactions(business.id).first().first { it.id == pendingTx.id }
        assertEquals(PaymentTransactionStatus.COMPLETED, updatedTx.parsedStatus)
        assertEquals(completedSale.id, updatedTx.completedSaleId)
        assertNotNull(updatedTx.confirmedAt)
    }

    @Test
    fun `TEST C - Duplicate MM QR confirmation creates only 1 sale and deducts stock exactly once`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID
        val water = repo.observeProducts(business.id).first().first { it.barcode == "8850999320014" }
        val initialStock = water.stockQuantity // 10

        repo.saveBusinessPaymentSettings(
            business = business,
            branchId = branchId,
            mmQrImageUrl = "https://firebasestorage.example/merchant_mmqr.png",
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true
        ).getOrThrow()

        val pendingTx = repo.createPendingMmQrPayment(
            business = business,
            branchId = branchId,
            branchName = "Main Branch",
            transactionId = "mmqr_test_c_dup",
            saleDraftId = "sale_test_c_dup",
            idempotencyKey = "idem_test_c_dup",
            cartItems = listOf(CartItem(water, 3L)),
            discountMmk = 0L,
            cashierName = "Cashier"
        ).getOrThrow()

        // First confirmation
        val sale1 = repo.confirmMmQrPaymentTransaction(
            business = business,
            paymentTransaction = pendingTx,
            confirmerRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmerName = "Kaung Sett"
        ).getOrThrow()

        // Second confirmation attempt (e.g. double-tap or network retry)
        val sale2 = repo.confirmMmQrPaymentTransaction(
            business = business,
            paymentTransaction = pendingTx,
            confirmerRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmerName = "Kaung Sett"
        ).getOrThrow()

        assertEquals("Both confirmations must resolve to the exact same Sale ID", sale1.id, sale2.id)
        assertEquals("Only 1 completed sale must exist", 1, repo.observeSales(business.id).first().size)
        val finalStock = repo.observeProducts(business.id).first().first { it.id == water.id }.stockQuantity
        assertEquals("Stock must be deducted exactly once (10 -> 7)", initialStock - 3L, finalStock)
    }

    @Test
    fun `TEST D - Cancelling pending MM QR leaves stock and revenue untouched and blocks future confirmation`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID
        val coke = repo.observeProducts(business.id).first().first { it.barcode == "5449000000996" }

        repo.saveBusinessPaymentSettings(
            business = business,
            branchId = branchId,
            mmQrImageUrl = "https://firebasestorage.example/merchant_mmqr.png",
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true
        ).getOrThrow()

        val pendingTx = repo.createPendingMmQrPayment(
            business = business,
            branchId = branchId,
            branchName = "Main Branch",
            transactionId = "mmqr_test_d_cancel",
            saleDraftId = "sale_test_d_cancel",
            idempotencyKey = "idem_test_d_cancel",
            cartItems = listOf(CartItem(coke, 5L)),
            discountMmk = 0L,
            cashierName = "Cashier"
        ).getOrThrow()

        val cancelRes = repo.cancelPendingMmQrPayment(
            business = business,
            paymentTransactionId = pendingTx.id,
            reason = "Customer decided not to pay"
        )
        assertTrue("Cancel pending MM QR must succeed", cancelRes.isSuccess)

        val cancelledTx = repo.observePaymentTransactions(business.id).first().first { it.id == pendingTx.id }
        assertEquals(PaymentTransactionStatus.CANCELLED, cancelledTx.parsedStatus)
        assertEquals(0, repo.observeSales(business.id).first().size)
        assertEquals(5L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)

        // Subsequent confirmation attempt on a CANCELLED transaction MUST fail
        val confirmAfterCancel = repo.confirmMmQrPaymentTransaction(
            business = business,
            paymentTransaction = cancelledTx,
            confirmerRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmerName = "Kaung Sett"
        )
        assertTrue("Confirming a cancelled payment must be rejected", confirmAfterCancel.isFailure)
        assertEquals(0, repo.observeSales(business.id).first().size)
        assertEquals(5L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)
    }

    @Test
    fun `TEST E - RBAC blocks cashier from confirming MM QR and editing QR settings while owner and manager succeed`() = runTest {
        val repo = LocalPreviewPosRepository(persistenceFile = null)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID
        val coke = repo.observeProducts(business.id).first().first { it.barcode == "5449000000996" }

        // 1. Cashier (EMPLOYEE without explicit permission) CANNOT change merchant MM QR image
        val cashierQrEdit = repo.saveBusinessPaymentSettings(
            business = business,
            branchId = branchId,
            mmQrImageUrl = "https://attacker.example/fake_qr.png",
            mmQrConfigured = true,
            actorRole = UserRole.EMPLOYEE,
            hasPaymentSettingsPermission = false
        )
        assertTrue("Cashier must be blocked from editing MM QR settings", cashierQrEdit.isFailure)
        assertTrue(cashierQrEdit.exceptionOrNull() is UnauthorizedPaymentActionException)

        // 2. Owner configures legitimate merchant MM QR
        assertTrue(
            repo.saveBusinessPaymentSettings(
                business = business,
                branchId = branchId,
                mmQrImageUrl = "https://firebasestorage.example/real_merchant_qr.png",
                mmQrConfigured = true,
                actorRole = UserRole.OWNER,
                hasPaymentSettingsPermission = true
            ).isSuccess
        )

        val pendingTx = repo.createPendingMmQrPayment(
            business = business,
            branchId = branchId,
            branchName = "Main Branch",
            transactionId = "mmqr_test_e_rbac",
            saleDraftId = "sale_test_e_rbac",
            idempotencyKey = "idem_test_e_rbac",
            cartItems = listOf(CartItem(coke, 2L)),
            discountMmk = 0L,
            cashierName = "Cashier Aye"
        ).getOrThrow()

        // 3. Cashier (EMPLOYEE without permission) CANNOT confirm MM QR payment
        val cashierConfirm = repo.confirmMmQrPaymentTransaction(
            business = business,
            paymentTransaction = pendingTx,
            confirmerRole = UserRole.EMPLOYEE,
            hasConfirmPermission = false,
            confirmerName = "Cashier Aye"
        )
        assertTrue("Cashier must be blocked from confirming MM QR payment", cashierConfirm.isFailure)
        assertTrue(cashierConfirm.exceptionOrNull() is UnauthorizedPaymentActionException)
        assertEquals(0, repo.observeSales(business.id).first().size)
        assertEquals(5L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)

        // 4. Manager (UserRole.MANAGER) CAN confirm MM QR payment
        val managerConfirm = repo.confirmMmQrPaymentTransaction(
            business = business,
            paymentTransaction = pendingTx,
            confirmerRole = UserRole.MANAGER,
            hasConfirmPermission = true,
            confirmerName = "Manager Ko Ko"
        )
        assertTrue("Authorized manager should be able to confirm MM QR payment", managerConfirm.isSuccess)
        assertEquals(1, repo.observeSales(business.id).first().size)
        assertEquals(3L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)
    }

    @Test
    fun `TEST F - Offline pending MM QR persists safely as PENDING_CONFIRMATION and syncs without auto-completing`() = runTest {
        val tempFile = File.createTempFile("mypos_offline_queue_test_", ".json")
        try {
            val repo = LocalPreviewPosRepository(persistenceFile = null)
            val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
            val branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID
            val coke = repo.observeProducts(business.id).first().first { it.barcode == "5449000000996" }

            // Configure MM QR before network goes offline
            repo.saveBusinessPaymentSettings(
                business = business,
                branchId = branchId,
                mmQrImageUrl = "https://firebasestorage.example/merchant_mmqr.png",
                mmQrConfigured = true,
                actorRole = UserRole.OWNER,
                hasPaymentSettingsPermission = true
            ).getOrThrow()

            // Simulate offline queue write — even if a buggy caller tried to pass COMPLETED status,
            // OfflinePendingPaymentQueue MUST force PENDING_CONFIRMATION!
            val queue1 = OfflinePendingPaymentQueue(queueFile = tempFile)
            val attemptedCompletedOffline = PaymentTransaction(
                id = "mmqr_test_f_offline",
                businessId = business.id,
                branchId = branchId,
                branchName = "Main Branch",
                ownerId = business.ownerId,
                memberUids = business.memberUids,
                saleDraftId = "sale_test_f_offline",
                paymentMethod = PaymentMethod.MM_QR.name,
                items = listOf(
                    SaleItem(
                        productId = coke.id,
                        productName = coke.name,
                        barcode = coke.barcode,
                        quantity = 5L,
                        unitPriceMmk = 1000L,
                        lineTotalMmk = 5000L
                    )
                ),
                itemCount = 5L,
                subtotalMmk = 5000L,
                amountMMK = 5000L,
                status = PaymentTransactionStatus.COMPLETED.name, // intentionally wrong to verify safety guard
                createdBy = business.ownerId,
                createdByName = "Cashier Offline",
                idempotencyKey = "idem_test_f_offline",
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now()
            )
            queue1.enqueuePending(attemptedCompletedOffline)

            // Reload from disk with a brand-new OfflinePendingPaymentQueue instance (app restart durability)
            val queue2 = OfflinePendingPaymentQueue(queueFile = tempFile)
            val restored = queue2.snapshotForBusiness(business.id)
            assertEquals(1, restored.size)
            assertEquals(
                "Offline queue must NEVER mark a payment COMPLETED",
                PaymentTransactionStatus.PENDING_CONFIRMATION,
                restored.first().parsedStatus
            )
            assertTrue(restored.first().isLocalOfflinePending)

            // While offline: stock untouched & 0 completed sales
            assertEquals(0, repo.observeSales(business.id).first().size)
            assertEquals(5L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)

            // Connectivity restored -> sync offline queue to repository
            val syncedCount = queue2.syncWith(business.id) { pendingTx ->
                repo.syncPendingMmQrPayment(business, pendingTx)
            }
            assertEquals(1, syncedCount)
            assertTrue("Offline queue must be drained after successful sync", queue2.snapshotForBusiness(business.id).isEmpty())

            // Synced record is STILL PENDING_CONFIRMATION — still 0 completed sales & stock untouched until Owner confirms!
            val syncedRemote = repo.observePaymentTransactions(business.id).first().first { it.id == "mmqr_test_f_offline" }
            assertEquals(PaymentTransactionStatus.PENDING_CONFIRMATION, syncedRemote.parsedStatus)
            assertFalse(syncedRemote.isLocalOfflinePending)
            assertEquals(0, repo.observeSales(business.id).first().size)
            assertEquals(5L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)

            // Finally, Owner manually confirms the synced transaction -> completes sale & deducts stock once
            val finalSale = repo.confirmMmQrPaymentTransaction(
                business = business,
                paymentTransaction = syncedRemote,
                confirmerRole = UserRole.OWNER,
                hasConfirmPermission = true,
                confirmerName = "Kaung Sett"
            ).getOrThrow()
            assertEquals(5_000L, finalSale.totalMmk)
            assertEquals(PaymentMethod.MM_QR, finalSale.parsedPaymentMethod)
            assertEquals(1, repo.observeSales(business.id).first().size)
            assertEquals(0L, repo.observeProducts(business.id).first().first { it.id == coke.id }.stockQuantity)
        } finally {
            tempFile.delete()
        }
    }
}
