package com.example

import android.content.Context
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.Business
import com.example.data.LocalPreviewPosRepository
import com.example.data.PaymentMethod
import com.example.data.PreferencesRepository
import com.example.data.UiState
import com.example.dualpos.AlwaysOnDisplayEffect
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.CustomerDisplayState
import com.example.dualpos.CustomerDisplayViewModel
import com.example.dualpos.DeviceRole
import com.example.dualpos.DualPosConnectionEvaluator
import com.example.dualpos.DualPosConnectionStatus
import com.example.dualpos.InMemoryDualPosRepository
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.PairingQrCodec
import com.example.dualpos.PairingQrCodeEncoder
import com.example.dualpos.PairingStatus
import com.example.i18n.LocalPosStrings
import com.example.i18n.MyanmarPosStrings
import com.example.sync.FirebaseConnectionState
import com.example.sync.StaticConnectivityMonitor
import com.example.ui.PosViewModel
import com.example.ui.dualpos.CustomerDisplayScreen
import com.example.ui.dualpos.CustomerIdleWallpaper
import com.example.ui.theme.MyPosTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DualTabletPosTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var bgScope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        bgScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After
    fun tearDown() {
        bgScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Pumps Robolectric's real Android Main Looper without blocking it, keeping Compose,
     * ViewModel viewModelScope, LifecycleRegistry, and Coil AsyncImage strictly on the main thread.
     */
    private fun awaitMainCondition(
        timeoutMs: Long = 6_000L,
        description: String = "condition",
        advanceVirtualClockMs: Long = 0L,
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
            if (advanceVirtualClockMs > 0L) {
                shadowLooper.idleFor(java.time.Duration.ofMillis(advanceVirtualClockMs))
            } else {
                shadowLooper.idle()
            }
            if (predicate()) break
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("Timed out after ${timeoutMs}ms waiting for: $description")
            }
            Thread.sleep(15L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun createPairedPair(
        dualRepo: InMemoryDualPosRepository = InMemoryDualPosRepository(),
        ownerMonitor: StaticConnectivityMonitor = StaticConnectivityMonitor(true),
        customerMonitor: StaticConnectivityMonitor = StaticConnectivityMonitor(true),
        returnToIdleDelaySec: Int = 2
    ): PairedTestHarness {
        val posRepo = LocalPreviewPosRepository.create(context)
        val ownerVm = PosViewModel(
            repository = posRepo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            connectivityMonitor = ownerMonitor,
            dualPosRepository = dualRepo
        )
        // Subscribe to cold/WhileSubscribed StateFlows on a background scope
        val jobs = listOf(
            bgScope.launch { ownerVm.businessState.collect {} },
            bgScope.launch { ownerVm.productsState.collect {} },
            bgScope.launch { ownerVm.cartItems.collect {} },
            bgScope.launch { ownerVm.checkoutTotals.collect {} },
            bgScope.launch { ownerVm.activeBranchMmQrSettings.collect {} },
            bgScope.launch { ownerVm.activeMmQrPayment.collect {} },
            bgScope.launch { ownerVm.salesState.collect {} }
        )

        awaitMainCondition(description = "owner business & products ready") {
            val bizReady = (ownerVm.businessState.value as? UiState.Success)?.data != null
            val prodsReady = (ownerVm.productsState.value as? UiState.Success)?.data?.isNotEmpty() == true
            bizReady && prodsReady
        }
        val biz = (ownerVm.businessState.value as UiState.Success<Business?>).data!!
        ownerVm.setReturnToIdleDelaySec(returnToIdleDelaySec)

        // Owner generates one-time pairing token
        ownerVm.generateCustomerPairingToken()
        awaitMainCondition(description = "pairing token generated") {
            ownerVm.activePairingToken.value != null
        }
        val token = ownerVm.activePairingToken.value!!

        // Customer Display claims token via QR payload
        val customerVm = CustomerDisplayViewModel(
            dualPosRepository = dualRepo,
            preferencesRepository = null,
            connectivityMonitor = customerMonitor,
            initialConfig = LocalDualPosConfig(
                deviceId = "customer_tab_01",
                deviceName = "Front Counter Display",
                deviceRole = DeviceRole.CUSTOMER_DISPLAY,
                alwaysOnEnabled = true
            )
        )
        val customerCollector = bgScope.launch { customerVm.uiState.collect {} }
        val ownerSessionCollector = bgScope.launch { ownerVm.dualPosSession.collect {} }

        val qrPayload = PairingQrCodec.encode(
            code = token.code,
            businessId = token.businessId,
            branchId = token.branchId,
            sessionId = token.sessionId
        )
        customerVm.claimPairingCode(qrPayload, "Front Counter Display")

        awaitMainCondition(description = "both tablets paired") {
            customerVm.uiState.value.session?.isPaired == true &&
                ownerVm.dualPosSession.value?.isPaired == true
        }

        return PairedTestHarness(
            business = biz,
            posRepo = posRepo,
            dualRepo = dualRepo,
            ownerVm = ownerVm,
            customerVm = customerVm,
            ownerMonitor = ownerMonitor,
            customerMonitor = customerMonitor,
            initialTokenCode = token.code,
            collectorJobs = jobs + listOf(customerCollector, ownerSessionCollector)
        )
    }

    // TEST A: Pair Owner POS Tablet and Customer Display Tablet + one-time enforcement + Unpair
    @Test
    fun testA_pairOwnerAndCustomerDisplayOnceAndUnpairRevokes() {
        val harness = createPairedPair()

        val ownerSession = harness.ownerVm.dualPosSession.value!!
        val customerSession = harness.customerVm.uiState.value.session!!

        // Bound strictly by identical businessId, branchId, sessionId
        assertEquals(harness.business.id, ownerSession.businessId)
        assertEquals(ownerSession.businessId, customerSession.businessId)
        assertEquals(ownerSession.branchId, customerSession.branchId)
        assertEquals(ownerSession.sessionId, customerSession.sessionId)
        assertEquals(PairingStatus.PAIRED, customerSession.parsedPairingStatus)

        // One-time token CANNOT be claimed a second time by another device
        val secondAttempt = runBlocking(Dispatchers.IO) {
            harness.dualRepo.claimPairingToken(
                rawCodeOrQr = harness.initialTokenCode,
                customerDeviceId = "rogue_tablet",
                customerDeviceName = "Rogue Device"
            )
        }
        assertTrue("Reusing a claimed pairing code must fail", secondAttempt.isFailure)

        // Unpairing on Owner POS revokes and clears pairing on Customer Display
        harness.ownerVm.unpairCustomerDisplay()
        awaitMainCondition(description = "customer display unpaired") {
            !harness.customerVm.uiState.value.config.hasActivePairing
        }
        assertFalse(harness.customerVm.uiState.value.config.hasActivePairing)
        assertNotNull(harness.customerVm.uiState.value.unpairedNotice)
    }

    // TEST B: Scan/add Coca-Cola (1,000 MMK) -> Customer Display immediately displays Coca-Cola & 1,000 MMK
    @Test
    fun testB_scanCocaCola1000MmkUpdatesCustomerDisplayImmediately() {
        val harness = createPairedPair()

        val products = (harness.ownerVm.productsState.value as UiState.Success).data
        val coke = products.first { it.name.contains("Coca-Cola", ignoreCase = true) }
        harness.ownerVm.addProductToCart(coke)
        harness.ownerVm.updateCartItemPrice(coke, 1_000L)

        awaitMainCondition(description = "Coca-Cola 1,000 MMK synced to Customer Display") {
            val st = harness.customerVm.uiState.value
            st.effectiveDisplayState == CustomerDisplayState.SHOPPING &&
                st.session?.items?.any { it.productName == coke.name && it.unitPriceMmk == 1_000L } == true
        }
        assertEquals(1_000L, harness.customerVm.uiState.value.session!!.grandTotalMmk)

        // Verify actual Customer Display Compose UI renders product name and 1,000 MMK
        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val uiState by harness.customerVm.uiState.collectAsStateWithLifecycle()
                    CustomerDisplayScreen(
                        uiState = uiState,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_shopping_view").assertIsDisplayed()
        composeRule.onNodeWithText(coke.name, substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("customer_display_grand_total")
            .assertIsDisplayed()
            .assertTextContains("1,000 MMK", substring = true)
    }

    // TEST C: Add 3 different products -> Customer Display shows all 3 items & exact grand total
    @Test
    fun testC_threeProductsSyncAllItemsAndExactTotal() {
        val harness = createPairedPair()

        val activeProducts = (harness.ownerVm.productsState.value as UiState.Success).data
            .filter { !it.archived && it.stockQuantity > 0L }
            .take(3)
        assertEquals(3, activeProducts.size)

        activeProducts.forEach { harness.ownerVm.addProductToCart(it) }
        val expectedSubtotal = activeProducts.sumOf { it.sellingPriceMmk }

        awaitMainCondition(description = "3 products synced to Customer Display") {
            val st = harness.customerVm.uiState.value
            st.effectiveDisplayState == CustomerDisplayState.SHOPPING &&
                st.session?.items?.size == 3 &&
                st.session.subtotalMmk == expectedSubtotal
        }
        val synced = harness.customerVm.uiState.value
        val namesOnCustomer = synced.session!!.items.map { it.productName }.toSet()
        activeProducts.forEach { prod ->
            assertTrue("Missing ${prod.name} on Customer Display", prod.name in namesOnCustomer)
        }
        assertEquals(expectedSubtotal, synced.session.subtotalMmk)
    }

    // TEST D: Change product quantity (and unit price) -> Customer Display total updates immediately
    @Test
    fun testD_quantityAndUnitPriceChangesUpdateCustomerDisplayImmediately() {
        val harness = createPairedPair()

        val prod = (harness.ownerVm.productsState.value as UiState.Success).data
            .first { !it.archived && it.stockQuantity >= 5L }
        harness.ownerVm.addProductToCart(prod)
        harness.ownerVm.updateCartItemPrice(prod, 1_500L)

        awaitMainCondition(description = "initial 1,500 MMK synced") {
            harness.customerVm.uiState.value.session?.subtotalMmk == 1_500L
        }

        // Increase quantity from 1 -> 3
        harness.ownerVm.updateCartQuantity(prod, 3L)
        awaitMainCondition(description = "quantity 3 -> 4,500 MMK synced") {
            harness.customerVm.uiState.value.session?.subtotalMmk == 4_500L
        }
        val afterQty = harness.customerVm.uiState.value
        assertEquals(3L, afterQty.session!!.itemCount)
        assertEquals(4_500L, afterQty.session.subtotalMmk)

        // Update unit price to 2,000 MMK -> 3 x 2,000 = 6,000 MMK
        harness.ownerVm.updateCartItemPrice(prod, 2_000L)
        awaitMainCondition(description = "price 2,000 -> 6,000 MMK synced") {
            harness.customerVm.uiState.value.session?.subtotalMmk == 6_000L
        }
        val afterPrice = harness.customerVm.uiState.value
        assertEquals(2_000L, afterPrice.session!!.items.first().unitPriceMmk)
        assertEquals(6_000L, afterPrice.session.subtotalMmk)
    }

    // TEST E: Select MM QR -> Customer Display shows EXACT merchant-uploaded MM QR image & exact amount
    @Test
    fun testE_selectMmQrDisplaysExactMerchantUploadedQrAndAmount() {
        val harness = createPairedPair()

        val exactMerchantQrUrl = "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0610401638/o/merchant_real_mmqr.png?alt=media"
        val branchId = harness.ownerVm.activeBranch.value?.id ?: "default"
        runBlocking(Dispatchers.IO) {
            harness.posRepo.saveBusinessPaymentSettings(
                business = harness.business,
                branchId = branchId,
                mmQrImageUrl = exactMerchantQrUrl,
                mmQrConfigured = true,
                mmQrStoragePath = "businesses/${harness.business.id}/branches/$branchId/payment/mmqr/real.png",
                mmQrStorageBackend = "FIREBASE_STORAGE"
            ).getOrThrow()
        }

        awaitMainCondition(description = "branch MM QR settings loaded") {
            harness.ownerVm.activeBranchMmQrSettings.value?.mmQrImageUrl == exactMerchantQrUrl
        }

        val prod = (harness.ownerVm.productsState.value as UiState.Success).data.first { !it.archived && it.stockQuantity >= 2L }
        harness.ownerVm.addProductToCart(prod)
        harness.ownerVm.updateCartItemPrice(prod, 2_500L)
        awaitMainCondition(description = "cart total 2,500 MMK") {
            harness.ownerVm.checkoutTotals.value.subtotalMmk == 2_500L
        }

        harness.ownerVm.initiateMmQrCheckout()
        awaitMainCondition(description = "MM QR displayed on Customer Display") {
            val st = harness.customerVm.uiState.value
            st.effectiveDisplayState == CustomerDisplayState.MM_QR_PAYMENT &&
                st.session?.mmQrImageUrl == exactMerchantQrUrl
        }
        val syncedQr = harness.customerVm.uiState.value
        assertEquals(exactMerchantQrUrl, syncedQr.session!!.mmQrImageUrl)
        assertTrue(syncedQr.session.grandTotalMmk >= 2_500L)

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val uiState by harness.customerVm.uiState.collectAsStateWithLifecycle()
                    CustomerDisplayScreen(
                        uiState = uiState,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_mmqr_view").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_display_exact_mmqr_image").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_mmqr_waiting_status").assertIsDisplayed()
    }

    // TEST F: Complete payment -> Customer Display shows Thank You & auto-returns to IDLE wallpaper clearing customer data
    @Test
    fun testF_completePaymentShowsThankYouAndAutoReturnsToIdle() {
        val harness = createPairedPair(returnToIdleDelaySec = 2)

        val prod = (harness.ownerVm.productsState.value as UiState.Success).data.first { !it.archived && it.stockQuantity >= 2L }
        harness.ownerVm.addProductToCart(prod)
        awaitMainCondition(description = "checkout total ready") {
            harness.ownerVm.checkoutTotals.value.totalMmk > 0L
        }
        val expectedTotal = harness.ownerVm.checkoutTotals.value.totalMmk

        harness.ownerVm.completeCheckout(
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = expectedTotal,
            paymentReference = null
        )

        awaitMainCondition(description = "Customer Display shows PAYMENT_COMPLETED") {
            harness.customerVm.uiState.value.effectiveDisplayState == CustomerDisplayState.PAYMENT_COMPLETED
        }
        assertTrue(harness.customerVm.uiState.value.session!!.completedReceiptNumber.isNotBlank())

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val uiState by harness.customerVm.uiState.collectAsStateWithLifecycle()
                    CustomerDisplayScreen(
                        uiState = uiState,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_payment_success_my")
            .assertIsDisplayed()
            .assertTextContains("ဝယ်ယူအားပေးမှုအတွက် ကျေးဇူးတင်ရှိပါသည်။")
        composeRule.onNodeWithTag("customer_payment_success_en")
            .assertIsDisplayed()
            .assertTextContains("Thank you for shopping with us!")

        // Wait for automatic return-to-idle transition (> 2s)
        awaitMainCondition(
            timeoutMs = 7_000L,
            description = "Customer Display auto-returned to IDLE",
            advanceVirtualClockMs = 200L
        ) {
            harness.customerVm.uiState.value.effectiveDisplayState == CustomerDisplayState.IDLE
        }
        val returnedIdle = harness.customerVm.uiState.value
        // Privacy verification: ALL customer-specific data cleared when returning to IDLE!
        assertTrue(returnedIdle.session!!.items.isEmpty())
        assertEquals(0L, returnedIdle.session.grandTotalMmk)
        assertEquals("", returnedIdle.session.mmQrImageUrl)
        assertEquals("", returnedIdle.session.completedReceiptNumber)
    }

    // TEST G: Idle wallpaper branding persists & Night/Closed-Store mode works outside operating hours
    @Test
    fun testG_idleWallpaperPersistsAndNightModeActivatesOutsideOperatingHours() {
        val customSettings = CustomerDisplaySettings(
            storeName = "Shwe Myo Mini Mart",
            welcomeTextMy = "မင်္ဂလာပါ။ ဝယ်ယူအားပေးမှုအတွက် ကျေးဇူးတင်ပါတယ်။",
            welcomeTextEn = "Welcome to Shwe Myo Mini Mart!",
            promoBannerText = "Weekend 10% OFF on Beverages!",
            operatingHoursEnabled = true,
            operatingStartHour = 8,
            operatingEndHour = 21
        )
        assertTrue(customSettings.isWithinOperatingHours(10))
        assertFalse(customSettings.isWithinOperatingHours(23))

        var nightMode by mutableStateOf(false)
        composeRule.setContent {
            MyPosTheme {
                CustomerIdleWallpaper(
                    storeName = "Shwe Myo Mini Mart",
                    branchName = "Downtown Branch",
                    settings = customSettings,
                    isNightClosedMode = nightMode
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_idle_wallpaper").assertIsDisplayed()
        composeRule.onNodeWithText("Shwe Myo Mini Mart").assertIsDisplayed()
        composeRule.onNodeWithText("Weekend 10% OFF on Beverages!").assertIsDisplayed()

        // Switch to Night / Closed-Store mode outside business hours
        nightMode = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_night_mode").assertIsDisplayed()
        composeRule.onNodeWithText("NIGHT MODE • STORE CLOSED").assertIsDisplayed()
    }

    // TEST H: Always-On Display Mode sets FLAG_KEEP_SCREEN_ON when active and clears when disabled
    @Test
    fun testH_alwaysOnDisplaySetsAndClearsFlagKeepScreenOn() {
        var keepAwake by mutableStateOf(true)
        composeRule.setContent {
            AlwaysOnDisplayEffect(enabled = keepAwake, brightnessOverride = 0.8f)
        }
        composeRule.waitForIdle()

        val flagsWhenOn = composeRule.activity.window.attributes.flags
        assertTrue(
            "FLAG_KEEP_SCREEN_ON must be set when Always-On Mode is enabled",
            (flagsWhenOn and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        )
        assertEquals(0.8f, composeRule.activity.window.attributes.screenBrightness, 0.01f)

        keepAwake = false
        composeRule.waitForIdle()

        val flagsWhenOff = composeRule.activity.window.attributes.flags
        assertEquals(
            "FLAG_KEEP_SCREEN_ON must be cleared when Always-On Mode is disabled",
            0,
            flagsWhenOff and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
    }

    // TEST I: Disconnect internet -> cart preserved & status distinguishes internet vs Firebase -> reconnect resumes without duplicate sales
    @Test
    fun testI_disconnectPreservesCartAndReconnectResumesWithoutDuplicateSales() {
        val harness = createPairedPair()

        awaitMainCondition(description = "sales list initialized") {
            harness.ownerVm.salesState.value is UiState.Success
        }
        val initialSalesCount = (harness.ownerVm.salesState.value as UiState.Success).data.size

        val prod = (harness.ownerVm.productsState.value as UiState.Success).data.first { !it.archived && it.stockQuantity >= 2L }
        harness.ownerVm.addProductToCart(prod)
        awaitMainCondition(description = "cart total populated") {
            harness.ownerVm.checkoutTotals.value.totalMmk > 0L
        }
        val expectedTotal = harness.ownerVm.checkoutTotals.value.totalMmk
        val sessionIdBeforeDrop = harness.ownerVm.dualPosSession.value!!.sessionId

        // 1. Distinguish Internet AVAILABLE + Firebase stream error -> RECONNECTING (NOT falsely reporting internet offline!)
        harness.dualRepo.setSimulatedFirebaseError("Temporary Firestore transport interruption")
        awaitMainCondition(description = "Customer Display reports RECONNECTING while internet stays available") {
            harness.customerVm.uiState.value.connectionDiagnostics.status == DualPosConnectionStatus.RECONNECTING
        }
        val fbDownDiag = harness.customerVm.uiState.value.connectionDiagnostics
        assertTrue("Device internet must still report available when only Firebase drops", fbDownDiag.internetAvailable)
        assertEquals(DualPosConnectionStatus.RECONNECTING, fbDownDiag.status)

        // 2. Simulate full device internet drop -> DISCONNECTED, local cart MUST remain preserved
        harness.dualRepo.setSimulatedFirebaseError(null)
        harness.ownerMonitor.setOnline(false)
        harness.customerMonitor.setOnline(false)
        val offlineDiag = DualPosConnectionEvaluator.evaluate(
            networkStatus = harness.ownerMonitor.networkStatus.value,
            firebaseState = FirebaseConnectionState.FIREBASE_DISCONNECTED,
            session = harness.ownerVm.dualPosSession.value,
            isOwnerDevice = true,
            hasLocalPairing = true
        )
        assertFalse(offlineDiag.internetAvailable)
        assertEquals(DualPosConnectionStatus.DISCONNECTED, offlineDiag.status)
        assertEquals(1, harness.ownerVm.cartItems.value.size)

        // 3. Reconnect internet -> both devices resume the EXACT same sessionId, complete checkout once -> zero duplicate sales
        harness.ownerMonitor.setOnline(true)
        harness.customerMonitor.setOnline(true)
        harness.customerVm.refreshConnectivity()
        assertEquals(sessionIdBeforeDrop, harness.customerVm.uiState.value.config.pairedSessionId)

        harness.ownerVm.completeCheckout(
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = expectedTotal,
            paymentReference = null
        )
        awaitMainCondition(description = "sale committed exactly once") {
            val ui = harness.ownerVm.salesState.value
            ui is UiState.Success && ui.data.size == initialSalesCount + 1
        }
        val finalSales = (harness.ownerVm.salesState.value as UiState.Success).data
        assertEquals(initialSalesCount + 1, finalSales.size)
    }

    // TEST J: Restart recovery persists device role, pairing sessionId, businessId, branchId & Always-On settings
    @Test
    fun testJ_restartRecoversDeviceRolePairingSessionAndAlwaysOnPreferences() {
        runBlocking(Dispatchers.IO) {
            val prefs1 = PreferencesRepository(context)
            val devId = prefs1.ensureDeviceId()
            prefs1.setDeviceRole(DeviceRole.CUSTOMER_DISPLAY)
            prefs1.setDeviceName("Tablet Counter 2")
            prefs1.setDualTabletEnabled(true)
            prefs1.setAlwaysOnEnabled(true)
            prefs1.setOperatingHours(enabled = true, startHour = 9, endHour = 21)
            prefs1.setScreenBrightness(0.85f)
            prefs1.setReturnToIdleDelaySec(7)
            prefs1.savePairing(
                businessId = "biz_yangon_01",
                businessName = "Golden Lotus Mart",
                branchId = "branch_downtown",
                branchName = "Downtown Branch",
                sessionId = "sess_branch_downtown_abc123",
                partnerDeviceId = "owner_dev_01",
                partnerName = "Owner POS Tablet"
            )

            // Simulate app restart with a brand-new PreferencesRepository instance
            val prefsAfterRestart = PreferencesRepository(context)
            val restored = prefsAfterRestart.preferencesFlow.first().dualPosConfig
            assertEquals(devId, restored.deviceId)
            assertEquals(DeviceRole.CUSTOMER_DISPLAY, restored.deviceRole)
            assertEquals("Tablet Counter 2", restored.deviceName)
            assertTrue(restored.hasActivePairing)
            assertEquals("biz_yangon_01", restored.pairedBusinessId)
            assertEquals("branch_downtown", restored.pairedBranchId)
            assertEquals("sess_branch_downtown_abc123", restored.pairedSessionId)
            assertTrue(restored.alwaysOnEnabled)
            assertTrue(restored.enforceOperatingHours)
            assertEquals(9, restored.operatingStartHour)
            assertEquals(21, restored.operatingEndHour)
            assertEquals(0.85f, restored.screenBrightness, 0.01f)
            assertEquals(7, restored.returnToIdleDelaySec)

            // Cleanup so other tests start clean
            prefsAfterRestart.clearPairing()
            prefsAfterRestart.setDeviceRole(DeviceRole.UNSELECTED)
        }
    }

    // TEST K: Pairing QR code encoder produces valid ISO/IEC 18004 QR matrix & extracts token reliably
    @Test
    fun testK_pairingQrCodecAndMatrixEncoderProduceValidQr() {
        val payload = PairingQrCodec.encode(
            code = "K7M9P2",
            businessId = "biz_123",
            branchId = "main",
            sessionId = "sess_main_001"
        )
        assertEquals("K7M9P2", PairingQrCodec.extractTokenCode(payload))
        assertEquals("K7M9P2", PairingQrCodec.extractTokenCode("  k7m9-p2  "))

        val matrix = PairingQrCodeEncoder.encode(payload)
        assertTrue(matrix.size in listOf(25, 29, 33, 37))
        assertEquals(matrix.size, matrix[0].size)
        // Top-left 7x7 finder outer border must be dark, inner center 3x3 dark
        assertTrue(matrix[0][0])
        assertTrue(matrix[0][6])
        assertTrue(matrix[3][3])
        assertFalse(matrix[1][1])
        // Mandatory ISO dark module at (size - 8, 8)
        assertTrue(matrix[matrix.size - 8][8])
    }

    private data class PairedTestHarness(
        val business: Business,
        val posRepo: LocalPreviewPosRepository,
        val dualRepo: InMemoryDualPosRepository,
        val ownerVm: PosViewModel,
        val customerVm: CustomerDisplayViewModel,
        val ownerMonitor: StaticConnectivityMonitor,
        val customerMonitor: StaticConnectivityMonitor,
        val initialTokenCode: String,
        val collectorJobs: List<Job>
    )
}
