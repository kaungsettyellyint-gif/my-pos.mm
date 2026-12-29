package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.Business
import com.example.data.CartItem
import com.example.data.LocalPreviewPosRepository
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.PosDataSource
import com.example.data.Sale
import com.example.data.UiState
import com.example.data.UserRole
import com.example.data.local.MyPosLocalDatabase
import com.example.data.local.RoomOfflineMmQrConfirmationStore
import com.example.i18n.LocalPosStrings
import com.example.i18n.MyanmarPosStrings
import com.example.sync.ActiveNetworkType
import com.example.sync.AndroidConnectivityMonitor
import com.example.sync.FirebaseConnectionState
import com.example.sync.InternetConnectionState
import com.example.sync.StaticConnectivityMonitor
import com.example.ui.PosViewModel
import com.example.ui.payments.PendingMmQrPaymentsScreen
import com.example.ui.theme.MyPosTheme
import com.google.firebase.firestore.FirebaseFirestoreException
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConnectivityAndMmQrButtonTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDbName: String
    private var openDb: MyPosLocalDatabase? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context = ApplicationProvider.getApplicationContext()
        tempDbName = "test_conn_mmqr_${System.nanoTime()}.db"
    }

    @After
    fun tearDown() {
        Thread.sleep(60L)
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
        val storeFile = File.createTempFile("mypos_conn_test_", ".json").apply { deleteOnExit() }
        val repo = LocalPreviewPosRepository(storeFile)
        val biz = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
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
        val product = products.first { it.name.contains("Coca-Cola") }
        val branch = repo.observeBranches(biz.id).first().first()
        return repo.createPendingMmQrPayment(
            business = biz,
            branchId = branch.id,
            branchName = branch.name,
            transactionId = txId,
            saleDraftId = "draft_$txId",
            idempotencyKey = idempotencyKey,
            cartItems = listOf(CartItem(product = product, quantity = qty)),
            discountMmk = 0L,
            cashierName = "Owner"
        ).getOrThrow()
    }

    private fun buildCapabilities(
        transport: Int?,
        hasInternet: Boolean,
        hasValidated: Boolean
    ): NetworkCapabilities {
        val caps = ShadowNetworkCapabilities.newInstance()
        val shadow = shadowOf(caps)
        if (transport != null) shadow.addTransportType(transport)
        if (hasInternet) shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (hasValidated) shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return caps
    }

    private class ControllableFirebaseDataSource(
        private val delegate: PosDataSource,
        var firebaseConnectError: Throwable? = null,
        var confirmError: Throwable? = null
    ) : PosDataSource by delegate {
        override suspend fun ensureFirebaseConnected(businessId: String?): Result<Unit> {
            firebaseConnectError?.let { return Result.failure(it) }
            return Result.success(Unit)
        }

        override suspend fun confirmMmQrPaymentTransaction(
            business: Business,
            paymentTransaction: PaymentTransaction,
            confirmerRole: UserRole,
            hasConfirmPermission: Boolean,
            confirmerName: String
        ): Result<Sale> {
            confirmError?.let { return Result.failure(it) }
            return delegate.confirmMmQrPaymentTransaction(
                business,
                paymentTransaction,
                confirmerRole,
                hasConfirmPermission,
                confirmerName
            )
        }
    }

    // =========================================================================
    // PART 1 — ANDROID NETWORK & FIREBASE DETECTION TESTS (SCENARIOS A – H)
    // =========================================================================

    @Test
    fun scenarioA_wifiWithInternetAndValidated_reportsInternetAvailable() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        val wifiNet = ShadowNetwork.newInstance(101)
        shadowCm.setDefaultNetworkActive(true)
        shadowCm.setActiveNetworkInfo(null)
        shadowCm.setNetworkCapabilities(
            wifiNet,
            buildCapabilities(
                transport = NetworkCapabilities.TRANSPORT_WIFI,
                hasInternet = true,
                hasValidated = true
            )
        )
        // Ensure activeNetwork resolves to wifiNet
        val active = cm.activeNetwork
        if (active != null) {
            shadowCm.setNetworkCapabilities(
                active,
                buildCapabilities(
                    transport = NetworkCapabilities.TRANSPORT_WIFI,
                    hasInternet = true,
                    hasValidated = true
                )
            )
        }

        val monitor = AndroidConnectivityMonitor(context)
        try {
            // Trigger callback directly if Robolectric activeNetwork was null
            val snap = if (cm.activeNetwork != null) {
                monitor.refresh()
            } else {
                shadowCm.networkCallbacks.forEach { cb ->
                    cb.onCapabilitiesChanged(
                        wifiNet,
                        buildCapabilities(NetworkCapabilities.TRANSPORT_WIFI, hasInternet = true, hasValidated = true)
                    )
                }
                monitor.networkStatus.value
            }
            assertEquals(InternetConnectionState.INTERNET_AVAILABLE, snap.internetState)
            assertEquals(ActiveNetworkType.WIFI, snap.activeNetworkType)
            assertTrue(snap.hasInternetCapability)
            assertTrue(snap.hasValidatedCapability)
            assertTrue(monitor.isOnline.value)
        } finally {
            monitor.stop()
        }
    }

    @Test
    fun scenarioB_mobileDataWithInternetAndValidated_reportsInternetAvailable() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        val active = cm.activeNetwork
        val cellCaps = buildCapabilities(
            transport = NetworkCapabilities.TRANSPORT_CELLULAR,
            hasInternet = true,
            hasValidated = true
        )
        if (active != null) {
            shadowCm.setNetworkCapabilities(active, cellCaps)
        }

        val monitor = AndroidConnectivityMonitor(context)
        try {
            val snap = if (active != null) {
                monitor.refresh()
            } else {
                val cellNet = ShadowNetwork.newInstance(102)
                shadowCm.networkCallbacks.forEach { it.onCapabilitiesChanged(cellNet, cellCaps) }
                monitor.networkStatus.value
            }
            assertEquals(InternetConnectionState.INTERNET_AVAILABLE, snap.internetState)
            assertEquals(ActiveNetworkType.CELLULAR, snap.activeNetworkType)
            assertTrue(monitor.isOnline.value)
        } finally {
            monitor.stop()
        }
    }

    @Test
    fun scenarioC_wifiConnectedWithoutValidatedCapability_reportsInternetUnavailable() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        val active = cm.activeNetwork
        val captivePortalWifiCaps = buildCapabilities(
            transport = NetworkCapabilities.TRANSPORT_WIFI,
            hasInternet = true,
            hasValidated = false
        )
        if (active != null) {
            shadowCm.setNetworkCapabilities(active, captivePortalWifiCaps)
        }

        val monitor = AndroidConnectivityMonitor(context)
        try {
            val snap = if (active != null) {
                monitor.refresh()
            } else {
                val wifiNet = ShadowNetwork.newInstance(103)
                shadowCm.networkCallbacks.forEach { it.onCapabilitiesChanged(wifiNet, captivePortalWifiCaps) }
                monitor.networkStatus.value
            }
            assertEquals(InternetConnectionState.INTERNET_UNAVAILABLE, snap.internetState)
            assertEquals(ActiveNetworkType.WIFI, snap.activeNetworkType)
            assertTrue(snap.hasInternetCapability)
            assertFalse(snap.hasValidatedCapability)
            assertFalse("Wi-Fi without NET_CAPABILITY_VALIDATED must NOT report online", monitor.isOnline.value)
        } finally {
            monitor.stop()
        }
    }

    @Test
    fun scenarioD_switchWifiToMobileData_staysOnlineAndUpdatesNetworkType() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        val wifiNet = ShadowNetwork.newInstance(201)
        val cellNet = ShadowNetwork.newInstance(202)
        val wifiCaps = buildCapabilities(NetworkCapabilities.TRANSPORT_WIFI, hasInternet = true, hasValidated = true)
        val cellCaps = buildCapabilities(NetworkCapabilities.TRANSPORT_CELLULAR, hasInternet = true, hasValidated = true)
        shadowCm.setNetworkCapabilities(wifiNet, wifiCaps)
        shadowCm.setNetworkCapabilities(cellNet, cellCaps)
        cm.activeNetwork?.let { shadowCm.setNetworkCapabilities(it, wifiCaps) }

        val monitor = AndroidConnectivityMonitor(context)
        try {
            // Start on Wi-Fi
            shadowCm.networkCallbacks.forEach { it.onCapabilitiesChanged(cm.activeNetwork ?: wifiNet, wifiCaps) }
            assertEquals(ActiveNetworkType.WIFI, monitor.networkStatus.value.activeNetworkType)
            assertTrue(monitor.isOnline.value)

            // Switch to Cellular
            cm.activeNetwork?.let { shadowCm.setNetworkCapabilities(it, cellCaps) }
            shadowCm.networkCallbacks.forEach { it.onCapabilitiesChanged(cm.activeNetwork ?: cellNet, cellCaps) }

            assertEquals(InternetConnectionState.INTERNET_AVAILABLE, monitor.networkStatus.value.internetState)
            assertEquals(ActiveNetworkType.CELLULAR, monitor.networkStatus.value.activeNetworkType)
            assertTrue(monitor.isOnline.value)
        } finally {
            monitor.stop()
        }
    }

    @Test
    fun scenarioE_airplaneModeOnThenOff_transitionsOfflineThenOnlineAutomatically() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = shadowOf(cm)
        val activeNet = cm.activeNetwork ?: ShadowNetwork.newInstance(301)
        val validWifi = buildCapabilities(NetworkCapabilities.TRANSPORT_WIFI, hasInternet = true, hasValidated = true)
        shadowCm.setNetworkCapabilities(activeNet, validWifi)

        val monitor = AndroidConnectivityMonitor(context)
        try {
            shadowCm.networkCallbacks.forEach { it.onCapabilitiesChanged(activeNet, validWifi) }
            assertTrue(monitor.isOnline.value)

            // Airplane mode ON -> onLost / onUnavailable
            shadowCm.networkCallbacks.forEach { it.onLost(activeNet) }
            assertEquals(InternetConnectionState.INTERNET_UNAVAILABLE, monitor.networkStatus.value.internetState)
            assertFalse(monitor.isOnline.value)

            // Airplane mode OFF -> validated network returns
            shadowCm.setNetworkCapabilities(activeNet, validWifi)
            shadowCm.networkCallbacks.forEach { it.onCapabilitiesChanged(activeNet, validWifi) }
            assertEquals(InternetConnectionState.INTERNET_AVAILABLE, monitor.networkStatus.value.internetState)
            assertTrue(monitor.isOnline.value)
        } finally {
            monitor.stop()
        }
    }

    @Test
    fun scenarioF_backgroundToForegroundResume_refreshesStaleConnectivityAndSyncs(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val tx = createPendingTx(repo, biz, "mmqr_resume_1", "idem_resume_1")

        // Start offline and save local confirmation
        val connectivity = StaticConnectivityMonitor(initialOnline = false)
        val vm = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )
        val bizJob = launch { vm.businessState.collect {} }
        val roleJob = launch { vm.currentRole.collect {} }
        val permJob = launch { vm.canConfirmMmQr.collect {} }

        withTimeout(3000L) {
            while ((vm.businessState.value as? UiState.Success)?.data == null) delay(15L)
        }

        vm.confirmMmQrPaymentOfflineApproved(tx, MyanmarPosStrings.mmQrOfflineSavedBanner)
        withTimeout(3000L) {
            while (store.getByTransactionId(tx.id) == null) delay(15L)
        }

        // Simulate internet returning while backgrounded, then Activity ON_RESUME -> onAppResumed()
        connectivity.setOnline(true, ActiveNetworkType.CELLULAR)
        vm.onAppResumed()

        withTimeout(4000L) {
            while (store.getByTransactionId(tx.id)?.syncStatus != PaymentTransactionStatus.COMPLETED.name) {
                delay(25L)
            }
        }
        assertEquals(FirebaseConnectionState.FIREBASE_CONNECTED, vm.firebaseConnectionState.value)
        assertEquals(1, repo.observeSales(biz.id).first().size)

        bizJob.cancel()
        roleJob.cancel()
        permJob.cancel()
    }

    @Test
    fun scenarioG_internetAvailableButFirebaseDisconnected_doesNotFalselyLabelOfflineAndRecovers(): Unit = runBlocking {
        val (baseRepo, biz) = createSeededRepo()
        val controllable = ControllableFirebaseDataSource(
            delegate = baseRepo,
            firebaseConnectError = FirebaseFirestoreException(
                "Cloud Firestore backend unavailable",
                FirebaseFirestoreException.Code.UNAVAILABLE
            )
        )
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val tx = createPendingTx(baseRepo, biz, "mmqr_fb_down", "idem_fb_down")
        val connectivity = StaticConnectivityMonitor(initialOnline = true)

        val vm = PosViewModel(
            repository = controllable,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )
        val bizJob = launch { vm.businessState.collect {} }
        val roleJob = launch { vm.currentRole.collect {} }
        val permJob = launch { vm.canConfirmMmQr.collect {} }

        withTimeout(3000L) {
            while ((vm.businessState.value as? UiState.Success)?.data == null) delay(15L)
        }

        vm.confirmMmQrPayment(tx, "Confirmed!")
        withTimeout(3000L) {
            while (vm.actionState.value.isBusy) delay(15L)
        }

        // CRITICAL: Internet is STILL reported INTERNET_AVAILABLE, while Firebase is FIREBASE_DISCONNECTED!
        assertEquals(InternetConnectionState.INTERNET_AVAILABLE, vm.networkStatus.value.internetState)
        assertTrue(vm.isOnline.value)
        assertEquals(FirebaseConnectionState.FIREBASE_DISCONNECTED, vm.firebaseConnectionState.value)
        assertTrue(vm.actionState.value.isError)
        assertTrue(vm.actionState.value.bannerMessage.orEmpty().contains("UNAVAILABLE", ignoreCase = true))

        // Recover Firebase and reconnect
        controllable.firebaseConnectError = null
        vm.dismissOfflineConfirmDialog()
        vm.reconnectFirebase("Reconnected")
        withTimeout(3000L) {
            while (vm.firebaseConnectionState.value != FirebaseConnectionState.FIREBASE_CONNECTED) delay(15L)
        }
        assertEquals(FirebaseConnectionState.FIREBASE_CONNECTED, vm.firebaseConnectionState.value)

        // Now online confirmation succeeds cleanly with 1 completed sale!
        vm.confirmMmQrPayment(tx, "Confirmed!")
        withTimeout(3000L) {
            while (vm.actionState.value.completedReceipt == null) delay(15L)
        }
        assertEquals(1, baseRepo.observeSales(biz.id).first().size)

        bizJob.cancel()
        roleJob.cancel()
        permJob.cancel()
    }

    @Test
    fun scenarioH_firestorePermissionDeniedWhileOnline_surfacesRealErrorNotOffline(): Unit = runBlocking {
        val (baseRepo, biz) = createSeededRepo()
        val controllable = ControllableFirebaseDataSource(
            delegate = baseRepo,
            confirmError = FirebaseFirestoreException(
                "Missing or insufficient permissions",
                FirebaseFirestoreException.Code.PERMISSION_DENIED
            )
        )
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val tx = createPendingTx(baseRepo, biz, "mmqr_perm_err", "idem_perm_err")
        val connectivity = StaticConnectivityMonitor(initialOnline = true)

        val vm = PosViewModel(
            repository = controllable,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )
        val bizJob = launch { vm.businessState.collect {} }
        val roleJob = launch { vm.currentRole.collect {} }
        val permJob = launch { vm.canConfirmMmQr.collect {} }

        withTimeout(3000L) {
            while ((vm.businessState.value as? UiState.Success)?.data == null) delay(15L)
        }

        vm.confirmMmQrPayment(tx, "Confirmed!")
        withTimeout(3000L) {
            while (vm.actionState.value.isBusy) delay(15L)
        }

        // Must NOT trigger offline save dialog or falsely report offline!
        assertNull(vm.pendingOfflineConfirmDialogTx.value)
        assertTrue(vm.isOnline.value)
        assertEquals(FirebaseConnectionState.FIREBASE_CONNECTED, vm.firebaseConnectionState.value)
        assertTrue(vm.actionState.value.isError)
        assertTrue(vm.actionState.value.bannerMessage.orEmpty().contains("PERMISSION_DENIED", ignoreCase = true))
        // Button must NOT remain stuck loading
        assertFalse(vm.actionState.value.isBusy)
        assertNull(vm.confirmingTransactionId.value)

        bizJob.cancel()
        roleJob.cancel()
        permJob.cancel()
    }

    // =========================================================================
    // PART 2 — REAL UI GREEN OWNER CONFIRMATION BUTTON TESTS (TESTS 1 – 6)
    // =========================================================================

    @Test
    fun buttonTest1_onlineOwnerClicksGreenConfirmButton_completesPaymentAndCreatesOneSale(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val initialStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val tx = createPendingTx(repo, biz, "mmqr_ui_online_1", "idem_ui_online_1", qty = 2L)
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val connectivity = StaticConnectivityMonitor(initialOnline = true)

        val vm = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val txsUi by vm.paymentTransactionsState.collectAsStateWithLifecycle()
                    val canConfirm by vm.canConfirmMmQr.collectAsStateWithLifecycle()
                    val actionState by vm.actionState.collectAsStateWithLifecycle()
                    val online by vm.isOnline.collectAsStateWithLifecycle()
                    val fbState by vm.firebaseConnectionState.collectAsStateWithLifecycle()
                    val confirmingId by vm.confirmingTransactionId.collectAsStateWithLifecycle()
                    val bizUi by vm.businessState.collectAsStateWithLifecycle()
                    val activeBiz = (bizUi as? UiState.Success)?.data ?: biz

                    PendingMmQrPaymentsScreen(
                        business = activeBiz,
                        transactions = (txsUi as? UiState.Success)?.data.orEmpty(),
                        canConfirmPayment = canConfirm,
                        isBusy = actionState.isBusy,
                        isOnline = online,
                        firebaseConnectionState = fbState,
                        confirmingTransactionId = confirmingId,
                        onOpenQrDisplay = {},
                        onConfirmPayment = { target ->
                            vm.confirmMmQrPayment(target, MyanmarPosStrings.mmQrConfirmSuccessMsg)
                        },
                        onCancelPayment = {},
                        onSyncOffline = {},
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Tap the actual green Burmese owner confirmation button
        composeRule.onNodeWithTag("pending_confirm_${tx.id}")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        // Confirm in the verification dialog
        composeRule.onNodeWithTag("pending_confirm_dialog_yes")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        withTimeout(4000L) {
            while (repo.observeSales(biz.id).first().isEmpty()) delay(20L)
        }

        val sales = repo.observeSales(biz.id).first()
        assertEquals("Exactly 1 completed sale must be recorded", 1, sales.size)
        val afterStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        assertEquals("Stock must be deducted exactly once", initialStock - 2L, afterStock)
        assertNotNull(vm.actionState.value.completedReceipt)
        assertFalse(vm.actionState.value.isError)
    }

    @Test
    fun buttonTest2_3_4_offlineGreenButtonSavesLocally_survivesRestart_andAutoSyncsOnReconnect(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val initialStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val tx = createPendingTx(repo, biz, "mmqr_ui_offline_1", "idem_ui_offline_1", qty = 3L)

        // File-backed Room DB to prove durability across app close/reopen (Test 3)
        val db1 = Room.databaseBuilder(context, MyPosLocalDatabase::class.java, tempDbName)
            .allowMainThreadQueries()
            .build()
        openDb = db1
        val store1 = RoomOfflineMmQrConfirmationStore(db1.offlineMmQrConfirmationDao())
        val connectivity1 = StaticConnectivityMonitor(initialOnline = false)
        var backgroundWorkScheduled = 0

        val vm1 = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store1,
            connectivityMonitor = connectivity1,
            scheduleBackgroundSync = { backgroundWorkScheduled++ }
        )

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val txsUi by vm1.paymentTransactionsState.collectAsStateWithLifecycle()
                    val canConfirm by vm1.canConfirmMmQr.collectAsStateWithLifecycle()
                    val actionState by vm1.actionState.collectAsStateWithLifecycle()
                    val online by vm1.isOnline.collectAsStateWithLifecycle()
                    val fbState by vm1.firebaseConnectionState.collectAsStateWithLifecycle()
                    val confirmingId by vm1.confirmingTransactionId.collectAsStateWithLifecycle()
                    val pendingOfflineDialog by vm1.pendingOfflineConfirmDialogTx.collectAsStateWithLifecycle()
                    val bizUi by vm1.businessState.collectAsStateWithLifecycle()
                    val activeBiz = (bizUi as? UiState.Success)?.data ?: biz

                    PendingMmQrPaymentsScreen(
                        business = activeBiz,
                        transactions = (txsUi as? UiState.Success)?.data.orEmpty(),
                        canConfirmPayment = canConfirm,
                        isBusy = actionState.isBusy,
                        isOnline = online,
                        firebaseConnectionState = fbState,
                        confirmingTransactionId = confirmingId,
                        onOpenQrDisplay = {},
                        onConfirmPayment = { target ->
                            vm1.confirmMmQrPayment(target, MyanmarPosStrings.mmQrConfirmSuccessMsg)
                        },
                        onCancelPayment = {},
                        onSyncOffline = {},
                        onBack = {}
                    )

                    pendingOfflineDialog?.let { offlineTx ->
                        OfflineMmQrConfirmationDialog(
                            tx = offlineTx,
                            isBusy = actionState.isBusy,
                            isInternetAvailable = online,
                            firebaseConnectionState = fbState,
                            onApproveOfflineSave = {
                                vm1.confirmMmQrPaymentOfflineApproved(
                                    tx = offlineTx,
                                    offlineSavedMsg = MyanmarPosStrings.mmQrOfflineSavedBanner
                                )
                            },
                            onDismiss = { vm1.dismissOfflineConfirmDialog() }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()

        // TEST 2: Even while OFFLINE, the green confirmation button MUST be displayed & enabled!
        composeRule.onNodeWithTag("pending_internet_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("pending_confirm_${tx.id}")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        // Confirm owner payment dialog
        composeRule.onNodeWithTag("pending_confirm_dialog_yes")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // Approve offline local save dialog
        composeRule.onNodeWithTag("offline_confirm_save_btn")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        withTimeout(4000L) {
            while (store1.getByTransactionId(tx.id) == null) delay(20L)
        }

        // Verify exact Burmese success acknowledgement & durable Room state
        assertEquals(
            "ငွေပေးချေမှု အတည်ပြုချက်ကို သိမ်းဆည်းပြီးပါပြီ။ Internet ပြန်ရပါက အလိုအလျောက် Sync လုပ်ပါမည်။",
            vm1.actionState.value.bannerMessage
        )
        assertFalse(vm1.actionState.value.isError)
        assertTrue("Background sync must be scheduled", backgroundWorkScheduled >= 1)
        assertEquals("No official sale before server sync", 0, repo.observeSales(biz.id).first().size)
        assertEquals(
            "No stock deduction before server sync",
            initialStock,
            repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        )

        // TEST 3: Close & reopen app (new Room DB instance + new ViewModel instance)
        db1.close()
        openDb = null

        val db2 = Room.databaseBuilder(context, MyPosLocalDatabase::class.java, tempDbName)
            .allowMainThreadQueries()
            .build()
        openDb = db2
        val store2 = RoomOfflineMmQrConfirmationStore(db2.offlineMmQrConfirmationDao())
        val survived = store2.getByTransactionId(tx.id)
        assertNotNull("Offline confirmation MUST survive app restart", survived)
        assertEquals(PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name, survived!!.syncStatus)
        assertEquals(tx.idempotencyKey, survived.idempotencyKey)
        assertEquals(tx.amountMMK, survived.amountMmk)

        // TEST 4: Reconnect internet -> automatic sync completes exactly 1 sale & 1 stock deduction!
        val connectivity2 = StaticConnectivityMonitor(initialOnline = false)
        val vm2 = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store2,
            connectivityMonitor = connectivity2
        )
        val bizJob = launch { vm2.businessState.collect {} }
        val roleJob = launch { vm2.currentRole.collect {} }
        val permJob = launch { vm2.canConfirmMmQr.collect {} }
        withTimeout(3000L) {
            while ((vm2.businessState.value as? UiState.Success)?.data == null) delay(15L)
        }

        connectivity2.setOnline(true, ActiveNetworkType.WIFI)
        withTimeout(4000L) {
            while (store2.getByTransactionId(tx.id)?.syncStatus != PaymentTransactionStatus.COMPLETED.name) {
                delay(25L)
            }
        }

        assertEquals("Exactly 1 completed sale after auto-sync", 1, repo.observeSales(biz.id).first().size)
        val finalStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        assertEquals("Stock deducted exactly once after auto-sync", initialStock - 3L, finalStock)

        bizJob.cancel()
        roleJob.cancel()
        permJob.cancel()
    }

    @Test
    fun buttonTest5_repeatedConfirmationTaps_neverCreateDuplicateSalesOrDoubleStockDeduction(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val initialStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val tx = createPendingTx(repo, biz, "mmqr_ui_repeat_1", "idem_ui_repeat_1", qty = 2L)
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val connectivity = StaticConnectivityMonitor(initialOnline = true)

        val vm = PosViewModel(
            repository = repo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )
        val bizJob = launch { vm.businessState.collect {} }
        val roleJob = launch { vm.currentRole.collect {} }
        val permJob = launch { vm.canConfirmMmQr.collect {} }

        withTimeout(3000L) {
            while ((vm.businessState.value as? UiState.Success)?.data == null) delay(15L)
        }

        // Fire 5 repeated confirmation calls back-to-back
        repeat(5) {
            vm.confirmMmQrPayment(tx, MyanmarPosStrings.mmQrConfirmSuccessMsg)
        }
        withTimeout(4000L) {
            while (repo.observeSales(biz.id).first().isEmpty() || vm.actionState.value.isBusy) delay(20L)
        }
        // Call once more after completion
        vm.confirmMmQrPayment(tx, MyanmarPosStrings.mmQrConfirmSuccessMsg)
        delay(100L)

        assertEquals("Repeated confirmations MUST create exactly 1 sale", 1, repo.observeSales(biz.id).first().size)
        val afterStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        assertEquals("Repeated confirmations MUST deduct stock exactly once", initialStock - 2L, afterStock)

        bizJob.cancel()
        roleJob.cancel()
        permJob.cancel()
    }

    @Test
    fun buttonTest6_cashierWithoutPermission_isDeniedWithClearPermissionError(): Unit = runBlocking {
        val (repo, biz) = createSeededRepo()
        val initialStock = repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        val tx = createPendingTx(repo, biz, "mmqr_ui_cashier_1", "idem_ui_cashier_1", qty = 1L)
        val db = createInMemoryDb()
        val store = RoomOfflineMmQrConfirmationStore(db.offlineMmQrConfirmationDao())
        val connectivity = StaticConnectivityMonitor(initialOnline = true)

        // Instantiate ViewModel as a non-owner cashier
        val cashierVm = PosViewModel(
            repository = repo,
            currentUserId = "cashier_uid_no_perm",
            currentUserDisplayName = "Cashier Mg Mg",
            currentUserEmail = "cashier@example.com",
            isPreviewMode = true,
            offlineQueue = OfflinePendingPaymentQueue(),
            offlineConfirmationStore = store,
            connectivityMonitor = connectivity
        )

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    PendingMmQrPaymentsScreen(
                        business = biz,
                        transactions = listOf(tx),
                        canConfirmPayment = false,
                        isBusy = false,
                        isOnline = true,
                        onOpenQrDisplay = {},
                        onConfirmPayment = { target ->
                            cashierVm.confirmMmQrPayment(target, MyanmarPosStrings.mmQrConfirmSuccessMsg)
                        },
                        onCancelPayment = {},
                        onSyncOffline = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Cashier sees owner-only restriction notice, NOT the green confirmation button
        composeRule.onNodeWithTag("pending_owner_only_notice_${tx.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("pending_confirm_${tx.id}").assertDoesNotExist()

        // Even if invoked directly at ViewModel/Repository level, permission is strictly denied!
        val directResult = repo.confirmMmQrPaymentTransaction(
            business = biz,
            paymentTransaction = tx,
            confirmerRole = UserRole.EMPLOYEE,
            hasConfirmPermission = false,
            confirmerName = "Cashier Mg Mg"
        )
        assertTrue(directResult.isFailure)
        val denialMsg = directResult.exceptionOrNull()?.message.orEmpty()
        assertTrue(
            "Error must clearly explain owner/manager permission requirement, got: $denialMsg",
            denialMsg.contains("owner", ignoreCase = true) && denialMsg.contains("manager", ignoreCase = true)
        )
        assertEquals("Cashier cannot create completed sales", 0, repo.observeSales(biz.id).first().size)
        assertEquals(
            "Cashier cannot deduct inventory",
            initialStock,
            repo.observeProducts(biz.id).first().first { it.name.contains("Coca-Cola") }.stockQuantity
        )
    }
}
