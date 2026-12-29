package com.example

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.Business
import com.example.data.CartItem
import com.example.data.LocalPreviewPosRepository
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.PosDataSource
import com.example.data.Sale
import com.example.data.StockMovementType
import com.example.data.UiState
import com.example.data.UnauthorizedPaymentActionException
import com.example.data.UserRole
import com.example.data.local.MyPosLocalDatabase
import com.example.data.local.RoomOfflineMmQrConfirmationStore
import com.example.sync.OfflineMmQrConfirmationSyncEngine
import com.example.sync.OfflineMmQrSyncWorker
import com.example.sync.StaticConnectivityMonitor
import com.example.ui.PosViewModel
import com.example.updates.PlayUpdatePolicy
import com.google.android.play.core.install.model.AppUpdateType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineMmQrSyncAndUpdateTest {

    private lateinit var context: Context
    private lateinit var tempDbName: String
    private var openDb: MyPosLocalDatabase? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context = ApplicationProvider.getApplicationContext()
        tempDbName = "test_offline_sync_${System.nanoTime()}.db"
    }

    @After
    fun tearDown() {
        openDb?.close()
        openDb = null
        context.deleteDatabase(tempDbName)
        Dispatchers.resetMain()
    }

    private fun createInMemoryDb(): MyPosLocalDatabase {
        return Room.inMemoryDatabaseBuilder(context, MyPosLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { openDb = it }
    }

    private suspend fun createSeededRepo(): Pair<LocalPreviewPosRepository, Business> {
        val storeFile = File.createTempFile("mypos_offline_test_", ".json").apply { deleteOnExit() }
        val repo = LocalPreviewPosRepository(storeFile)
        val biz = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        // Configure merchant MM QR for default branch
        repo.saveBusinessPaymentSettings(
            business = biz,
            branchId = "default",
            mmQrImageUrl = "https://example.com/mypos-mmqr.png",
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true
        ).getOrThrow()
        return repo to biz
    }

    private suspend fun createPendingTx(
        repo: LocalPreviewPosRepository,
        biz: Business,
        txId: String,
        idempotencyKey: String,
        qty: Long = 1L
    ): PaymentTransaction {
        val products = repo.observeProducts(biz.id).first()
        val coke = products.first { it.name.contains("Coca-Cola") }
        val branch = repo.observeBranches(biz.id).first().first()
        return repo.createPendingMmQrPayment(
            business = biz,
            branchId = branch.id,
            branchName = branch.name,
            transactionId = txId,
            saleDraftId = "draft_$txId",
            idempotencyKey = idempotencyKey,
            cartItems = listOf(CartItem(product = coke, quantity = qty)),
            discountMmk = 0L,
            cashierName = "Owner"
        ).getOrThrow()
    }

    /**
     * Wrapper that can toggle simulated network failures on sync/confirm calls cleanly.
     */
    private class FaultInjectingPosDataSource(
        private val delegate: PosDataSource,
        var failWithNetworkError: Boolean = false
    ) : PosDataSource by delegate {
        override suspend fun syncPendingMmQrPayment(
            business: Business,
            pendingTx: PaymentTransaction
        ): Result<PaymentTransaction> {
            if (failWithNetworkError) {
                return Result.failure(IOException("Unable to resolve host firestore.googleapis.com"))
            }
            return delegate.syncPendingMmQrPayment(business, pendingTx)
        }

        override suspend fun confirmMmQrPaymentTransaction(
            business: Business,
            paymentTransaction: PaymentTransaction,
            confirmerRole: UserRole,
            hasConfirmPermission: Boolean,
            confirmerName: String
        ): Result<Sale> {
            if (failWithNetworkError) {
                return Result.failure(IOException("Unable to resolve host firestore.googleapis.com"))
            }
            return delegate.confirmMmQrPaymentTransaction(
                business,
                paymentTransaction,
                confirmerRole,
                hasConfirmPermission,
                confirmerName
            )
        }
    }

    // TEST A: Online MM QR confirmation
    @Test
    fun testA_onlineMmQrConfirmationCompletesOnceAndDeductsStockOnce(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_online_1", idempotencyKey = "idem_online_1", qty = 1L)
        val stockBefore = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity

        val sale = repo.confirmMmQrPaymentTransaction(
            business = biz,
            paymentTransaction = tx,
            confirmerRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmerName = "Shop Owner"
        ).getOrThrow()

        val sales = repo.observeSales(biz.id).first()
        val stockAfter = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val updatedTx = repo.observePaymentTransactions(biz.id).first().first { it.id == tx.id }

        assertEquals(1, sales.size)
        assertEquals(sale.id, sales.first().id)
        assertEquals(PaymentTransactionStatus.COMPLETED, updatedTx.parsedStatus)
        assertEquals(stockBefore - 1L, stockAfter)
    }

    // TEST B: Offline MM QR owner confirmation
    @Test
    fun testB_offlineOwnerConfirmationSavesDurablyWithoutCountingSalesOrDeductingStock(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_offline_1", idempotencyKey = "idem_offline_1", qty = 1L)
        val stockBefore = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity

        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val connectivity = StaticConnectivityMonitor(initialOnline = false)
        var workerScheduledCount = 0

        val vm = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = "Shop Owner",
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity,
            scheduleBackgroundSync = { workerScheduledCount++ }
        )

        // Activate StateFlows so ViewModel populates business/role/metrics
        val collectors = listOf(
            launch(Dispatchers.Unconfined) { vm.businessState.collect {} },
            launch(Dispatchers.Unconfined) { vm.currentRole.collect {} },
            launch(Dispatchers.Unconfined) { vm.canConfirmMmQr.collect {} },
            launch(Dispatchers.Unconfined) { vm.dashboardMetrics.collect {} },
            launch(Dispatchers.Unconfined) { vm.paymentTransactionsState.collect {} }
        )

        withTimeout(3000L) {
            vm.businessState.first { (it as? UiState.Success)?.data != null }
            vm.canConfirmMmQr.first { it }
        }

        // Step 1: Owner taps confirm while offline -> opens offline confirmation dialog (no dead-end error!)
        vm.confirmMmQrPayment(tx, "Confirmed")
        assertNotNull("Expected offline confirmation dialog to open", vm.pendingOfflineConfirmDialogTx.value)
        assertEquals(tx.id, vm.pendingOfflineConfirmDialogTx.value?.id)

        // Step 2: Owner approves local save
        vm.confirmMmQrPaymentOfflineApproved(tx, "အတည်ပြုပြီး — Sync စောင့်ဆိုင်းနေသည်")
        withTimeout(3000L) {
            while (store.getByTransactionId(tx.id) == null) delay(20L)
        }

        val saved = store.getByTransactionId(tx.id)
        assertNotNull(saved)
        assertEquals(PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name, saved!!.syncStatus)
        assertEquals(biz.id, saved.businessId)
        assertEquals(tx.branchId, saved.branchId)
        assertEquals(LocalPreviewPosRepository.PREVIEW_UID, saved.confirmingUserId)
        assertEquals(tx.amountMMK, saved.amountMmk)
        assertEquals(tx.idempotencyKey, saved.idempotencyKey)
        assertTrue("Background WorkManager sync must be scheduled", workerScheduledCount >= 1)

        // CRITICAL SAFETY INVARIANT: Official sales & stock MUST NOT change while waiting for sync!
        val sales = repo.observeSales(biz.id).first()
        val stockNow = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        assertEquals(0, sales.size)
        assertEquals(stockBefore, stockNow)

        withTimeout(3000L) {
            vm.dashboardMetrics.first { it.waitingForSyncCount == 1 }
        }
        assertEquals(0L, vm.dashboardMetrics.value.todaySalesMmk)
        assertEquals(1, vm.dashboardMetrics.value.waitingForSyncCount)
        assertEquals(tx.amountMMK, vm.dashboardMetrics.value.waitingForSyncMmk)

        collectors.forEach { it.cancel() }
    }

    // TEST C: Close and reopen app (file-backed Room DB) while confirmation is queued
    @Test
    fun testC_closeAndReopenRoomDatabasePreservesQueuedConfirmation(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_restart_1", idempotencyKey = "idem_restart_1", qty = 2L)

        // Session 1: Save to real SQLite file-backed Room database and close it completely
        val db1 = Room.databaseBuilder(context, MyPosLocalDatabase::class.java, tempDbName)
            .allowMainThreadQueries()
            .build()
        val store1 = RoomOfflineMmQrConfirmationStore(db1.offlineMmQrConfirmationDao())
        val savedAt = 1_750_000_000_000L
        store1.enqueueLocalConfirmation(
            transaction = tx,
            confirmingUserId = "owner_uid_123",
            confirmingUserName = "U Aung",
            confirmingRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmedAtMillis = savedAt
        )
        db1.close()

        // Session 2: Simulate cold app restart by opening a brand-new Room instance against same DB file
        val db2 = Room.databaseBuilder(context, MyPosLocalDatabase::class.java, tempDbName)
            .allowMainThreadQueries()
            .build()
        openDb = db2
        val store2 = RoomOfflineMmQrConfirmationStore(db2.offlineMmQrConfirmationDao())
        val reloaded = store2.getByTransactionId(tx.id)

        assertNotNull("Queued confirmation must survive app close & reopen", reloaded)
        assertEquals(tx.id, reloaded!!.transactionId)
        assertEquals(biz.id, reloaded.businessId)
        assertEquals(tx.branchId, reloaded.branchId)
        assertEquals("owner_uid_123", reloaded.confirmingUserId)
        assertEquals("U Aung", reloaded.confirmingUserName)
        assertEquals(savedAt, reloaded.confirmedAtMillis)
        assertEquals(tx.amountMMK, reloaded.amountMmk)
        assertEquals(tx.idempotencyKey, reloaded.idempotencyKey)
        assertEquals(PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name, reloaded.syncStatus)
        assertFalse(reloaded.pendingTransactionJson.isNullOrBlank())
    }

    // TEST D: Reconnect internet -> automatic synchronization & WorkManager scheduling verified
    @Test
    fun testD_reconnectInternetTriggersAutomaticSyncAndWorkManagerEnqueued(): Unit = runBlocking {
        // Verify WorkManager schedules unique work with NetworkType.CONNECTED constraint
        val wmConfig = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, wmConfig)
        OfflineMmQrSyncWorker.enqueue(context)
        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(OfflineMmQrSyncWorker.UNIQUE_WORK_NAME)
            .get()
        assertTrue("Expected WorkManager unique sync request to be enqueued", workInfos.isNotEmpty())
        assertEquals(WorkInfo.State.ENQUEUED, workInfos.first().state)
        assertEquals(
            NetworkType.CONNECTED,
            OfflineMmQrSyncWorker.buildWorkRequest().workSpec.constraints.requiredNetworkType
        )

        // Now verify live reconnect auto-sync in PosViewModel
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_reconnect_1", idempotencyKey = "idem_reconnect_1", qty = 1L)
        val stockBefore = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity

        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val connectivity = StaticConnectivityMonitor(initialOnline = false)

        val vm = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = "Shop Owner",
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )
        val collectors = listOf(
            launch(Dispatchers.Unconfined) { vm.businessState.collect {} },
            launch(Dispatchers.Unconfined) { vm.currentRole.collect {} },
            launch(Dispatchers.Unconfined) { vm.canConfirmMmQr.collect {} },
            launch(Dispatchers.Unconfined) { vm.dashboardMetrics.collect {} },
            launch(Dispatchers.Unconfined) { vm.paymentTransactionsState.collect {} }
        )

        withTimeout(3000L) {
            vm.businessState.first { (it as? UiState.Success)?.data != null }
            vm.canConfirmMmQr.first { it }
        }

        // Queue while offline
        vm.confirmMmQrPaymentOfflineApproved(tx, "Saved offline")
        withTimeout(3000L) {
            while (store.getByTransactionId(tx.id) == null) delay(20L)
        }
        assertEquals(0, repo.observeSales(biz.id).first().size)

        // Reconnect internet -> automatic sync triggers without user tap!
        connectivity.setOnline(true)
        withTimeout(4000L) {
            while (repo.observeSales(biz.id).first().isEmpty()) delay(25L)
        }

        val salesAfter = repo.observeSales(biz.id).first()
        val stockAfter = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val recordAfter = store.getByTransactionId(tx.id)
        assertEquals(1, salesAfter.size)
        assertEquals(stockBefore - 1L, stockAfter)
        assertEquals(PaymentTransactionStatus.COMPLETED.name, recordAfter?.syncStatus)
        assertEquals(salesAfter.first().id, recordAfter?.completedSaleId)

        collectors.forEach { it.cancel() }
    }

    // TEST E: Repeat same confirmation request -> ONLY ONE sale created (idempotency)
    @Test
    fun testE_repeatSameConfirmationIsIdempotentAndCreatesOnlyOneSale(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_idem_1", idempotencyKey = "idem_key_unique_1", qty = 1L)
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val engine = OfflineMmQrConfirmationSyncEngine(repo, store)

        // Enqueue same confirmation twice (idempotent queue)
        val firstRecord = store.enqueueLocalConfirmation(tx, "owner_1", "Owner", UserRole.OWNER, true)
        val secondRecord = store.enqueueLocalConfirmation(tx, "owner_1", "Owner", UserRole.OWNER, true)
        assertEquals(firstRecord.transactionId, secondRecord.transactionId)

        // Sync once via engine
        val batch1 = engine.syncForBusiness(biz)
        assertEquals(1, batch1.syncedSales.size)

        // Repeat server confirmation directly with exact same transaction/idempotencyKey
        val repeatSale = repo.confirmMmQrPaymentTransaction(
            business = biz,
            paymentTransaction = tx,
            confirmerRole = UserRole.OWNER,
            hasConfirmPermission = true,
            confirmerName = "Owner"
        ).getOrThrow()

        val allSales = repo.observeSales(biz.id).first()
        assertEquals("Idempotency violation: duplicate sale created!", 1, allSales.size)
        assertEquals(batch1.syncedSales.first().id, repeatSale.id)
    }

    // TEST F: Verify inventory is deducted strictly ONCE across offline confirm + repeated sync
    @Test
    fun testF_inventoryIsDeductedExactlyOnceAcrossOfflineConfirmAndRepeatedSync(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_stock_1", idempotencyKey = "idem_stock_1", qty = 2L)
        val initialStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity

        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val engine = OfflineMmQrConfirmationSyncEngine(repo, store)

        // Offline confirmation queued -> stock must still be initialStock
        store.enqueueLocalConfirmation(tx, "owner_1", "Owner", UserRole.OWNER, true)
        val stockWhileQueued = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        assertEquals(initialStock, stockWhileQueued)

        // Sync #1 -> stock deducted by 2
        engine.syncForBusiness(biz)
        val stockAfterSync1 = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        assertEquals(initialStock - 2L, stockAfterSync1)

        // Repeat sync & duplicate confirmation calls -> stock MUST remain initialStock - 2
        engine.syncForBusiness(biz, includeFailedManualRetry = true)
        repo.confirmMmQrPaymentTransaction(biz, tx, UserRole.OWNER, true, "Owner").getOrThrow()

        val stockFinal = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val saleMovements = repo.observeStockMovements(biz.id).first()
            .filter { it.parsedType == StockMovementType.SALE }

        assertEquals(initialStock - 2L, stockFinal)
        assertEquals("Inventory movement must be recorded exactly once", 1, saleMovements.size)
        assertEquals(-2L, saleMovements.first().quantityDelta)
    }

    // TEST G: Verify unauthorized cashier cannot confirm online OR offline
    @Test
    fun testG_unauthorizedCashierCannotConfirmOnlineOrOffline(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val tx = createPendingTx(repo, biz, txId = "mmqr_rbac_1", idempotencyKey = "idem_rbac_1", qty = 1L)
        val initialStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())

        // 1. Online confirmation attempt by unauthorized cashier -> MUST fail
        val onlineAttempt = repo.confirmMmQrPaymentTransaction(
            business = biz,
            paymentTransaction = tx,
            confirmerRole = UserRole.EMPLOYEE,
            hasConfirmPermission = false,
            confirmerName = "Cashier Mg Mg"
        )
        assertTrue(onlineAttempt.isFailure)
        assertTrue(onlineAttempt.exceptionOrNull() is UnauthorizedPaymentActionException)

        // 2. Offline confirmation attempt by unauthorized cashier -> MUST throw UnauthorizedPaymentActionException
        var offlineError: Throwable? = null
        try {
            store.enqueueLocalConfirmation(
                transaction = tx,
                confirmingUserId = "cashier_uid_99",
                confirmingUserName = "Cashier Mg Mg",
                confirmingRole = UserRole.EMPLOYEE,
                hasConfirmPermission = false
            )
        } catch (t: Throwable) {
            offlineError = t
        }
        assertTrue(offlineError is UnauthorizedPaymentActionException)
        assertNull("Unauthorized cashier must never queue confirmation in Room", store.getByTransactionId(tx.id))
        assertEquals(0, repo.observeSales(biz.id).first().size)
        assertEquals(initialStock, repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity)
    }

    // TEST H: Failed sync marks SYNC_FAILED, protects CANCELLED payments, and retries safely
    @Test
    fun testH_failedSyncMarksSyncFailedProtectsCancelledAndRetriesSafely(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val flakyRepo = FaultInjectingPosDataSource(repo, failWithNetworkError = true)
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val engine = OfflineMmQrConfirmationSyncEngine(flakyRepo, store)

        // H1: Transient network failure -> marks SYNC_FAILED on retry exhaustion / manual retry -> recovers cleanly!
        val tx1 = createPendingTx(repo, biz, txId = "mmqr_retry_1", idempotencyKey = "idem_retry_1", qty = 1L)
        store.enqueueLocalConfirmation(tx1, "owner_1", "Owner", UserRole.OWNER, true)

        val failedBatch = engine.syncForBusiness(biz, includeFailedManualRetry = true)
        assertEquals(0, failedBatch.syncedSales.size)
        assertTrue(failedBatch.retryNeeded)
        assertEquals(1, failedBatch.failedCount)

        val afterFailure = store.getByTransactionId(tx1.id)
        assertEquals(PaymentTransactionStatus.SYNC_FAILED.name, afterFailure?.syncStatus)
        assertFalse(afterFailure!!.isPermanentFailure)
        assertFalse(afterFailure.lastError.isNullOrBlank())

        // Network returns -> safe retry completes the single sale
        flakyRepo.failWithNetworkError = false
        val recoveredBatch = engine.syncForBusiness(biz, includeFailedManualRetry = true)
        assertEquals(1, recoveredBatch.syncedSales.size)
        assertEquals(0, recoveredBatch.failedCount)
        assertEquals(PaymentTransactionStatus.COMPLETED.name, store.getByTransactionId(tx1.id)?.syncStatus)

        // H2: Payment cancelled on server while confirmation was offline -> MUST NEVER be confirmed!
        val txCancelled = createPendingTx(repo, biz, txId = "mmqr_cancelled_1", idempotencyKey = "idem_cancelled_1", qty = 1L)
        store.enqueueLocalConfirmation(txCancelled, "owner_1", "Owner", UserRole.OWNER, true)
        repo.cancelPendingMmQrPayment(biz, txCancelled.id, "Customer left").getOrThrow()

        val cancelledBatch = engine.syncForBusiness(biz, includeFailedManualRetry = true)
        assertEquals(0, cancelledBatch.syncedSales.size)
        assertEquals(1, cancelledBatch.permanentFailureCount)
        val cancelledRecord = store.getByTransactionId(txCancelled.id)
        assertEquals(PaymentTransactionStatus.SYNC_FAILED.name, cancelledRecord?.syncStatus)
        assertTrue(cancelledRecord!!.isPermanentFailure)

        // Only tx1 sale exists; cancelled payment was never confirmed
        assertEquals(1, repo.observeSales(biz.id).first().size)
    }

    // TEST I: Google Play In-App Updates Policy (Flexible vs Immediate selection)
    @Test
    fun testI_playInAppUpdatePolicySelectsFlexibleVsImmediate(): Unit {
        // Normal low-priority fresh update -> Flexible
        assertEquals(
            AppUpdateType.FLEXIBLE,
            PlayUpdatePolicy.selectUpdateType(
                updatePriority = 2,
                stalenessDays = 1,
                isImmediateAllowed = true,
                isFlexibleAllowed = true
            )
        )
        // High priority critical update (>= 4) -> Immediate
        assertEquals(
            AppUpdateType.IMMEDIATE,
            PlayUpdatePolicy.selectUpdateType(
                updatePriority = 4,
                stalenessDays = 0,
                isImmediateAllowed = true,
                isFlexibleAllowed = true
            )
        )
        // Stale update (>= 7 days) -> Immediate
        assertEquals(
            AppUpdateType.IMMEDIATE,
            PlayUpdatePolicy.selectUpdateType(
                updatePriority = 1,
                stalenessDays = 7,
                isImmediateAllowed = true,
                isFlexibleAllowed = true
            )
        )
        // Neither allowed -> null
        assertNull(
            PlayUpdatePolicy.selectUpdateType(
                updatePriority = 5,
                stalenessDays = 10,
                isImmediateAllowed = false,
                isFlexibleAllowed = false
            )
        )
    }
}
