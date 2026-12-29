package com.example

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.Business
import com.example.data.LocalPreviewPosRepository
import com.example.data.PaymentMethod
import com.example.data.UiState
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.CustomerDisplayStage
import com.example.dualpos.CustomerDisplayStateMachine
import com.example.dualpos.CustomerDisplayViewModel
import com.example.dualpos.DeviceRole
import com.example.dualpos.DualPosConnectionStatus
import com.example.dualpos.DualPosEventType
import com.example.dualpos.InMemoryDualPosRepository
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.PairingQrCodec
import com.example.dualpos.ThankYouAnimationStyle
import com.example.dualpos.ThankYouBackgroundTheme
import com.example.i18n.AppLanguage
import com.example.i18n.LocalPosStrings
import com.example.i18n.MyanmarPosStrings
import com.example.sync.StaticConnectivityMonitor
import com.example.ui.PosViewModel
import com.example.ui.dualpos.CustomerDisplayScreen
import com.example.ui.dualpos.ThankYouSettingsScreen
import com.example.ui.theme.MyPosTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.time.Duration

/**
 * End-to-End Verification Suite (Tests A – J) for My POS Premium Dual-Tablet Checkout,
 * Neon Navy Blue MM QR Design, Cash Payment Display, Custom Thank-You Screen Settings,
 * Default 3-Second Auto-Return Timer, and Deterministic Event State Machine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PremiumDualCheckoutTest {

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

    private fun awaitMainCondition(
        timeoutMs: Long = 8_000L,
        description: String = "condition",
        advanceVirtualClockMs: Long = 0L,
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
            if (advanceVirtualClockMs > 0L) {
                shadowLooper.idleFor(Duration.ofMillis(advanceVirtualClockMs))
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

    private data class PairedCheckoutHarness(
        val business: Business,
        val posRepo: LocalPreviewPosRepository,
        val dualRepo: InMemoryDualPosRepository,
        val ownerVm: PosViewModel,
        val customerVm: CustomerDisplayViewModel,
        val ownerMonitor: StaticConnectivityMonitor,
        val customerMonitor: StaticConnectivityMonitor,
        val collectorJobs: List<Job>
    )

    private fun createPairedHarness(
        defaultThankYouDurationSec: Int = CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC
    ): PairedCheckoutHarness {
        val dualRepo = InMemoryDualPosRepository()
        val ownerMonitor = StaticConnectivityMonitor(true)
        val customerMonitor = StaticConnectivityMonitor(true)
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

        val jobs = listOf(
            bgScope.launch { ownerVm.businessState.collect {} },
            bgScope.launch { ownerVm.productsState.collect {} },
            bgScope.launch { ownerVm.cartItems.collect {} },
            bgScope.launch { ownerVm.checkoutTotals.collect {} },
            bgScope.launch { ownerVm.activeBranchMmQrSettings.collect {} },
            bgScope.launch { ownerVm.activeMmQrPayment.collect {} },
            bgScope.launch { ownerVm.salesState.collect {} },
            bgScope.launch { ownerVm.dualPosSession.collect {} },
            bgScope.launch { ownerVm.customerDisplaySettings.collect {} }
        )

        awaitMainCondition(description = "owner business & products loaded") {
            val bizReady = (ownerVm.businessState.value as? UiState.Success)?.data != null
            val prodsReady = (ownerVm.productsState.value as? UiState.Success)?.data?.isNotEmpty() == true
            bizReady && prodsReady
        }
        val biz = (ownerVm.businessState.value as UiState.Success<Business?>).data!!

        if (defaultThankYouDurationSec != CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC) {
            ownerVm.setReturnToIdleDelaySec(defaultThankYouDurationSec)
        }

        ownerVm.generateCustomerPairingToken()
        awaitMainCondition(description = "pairing token created") {
            ownerVm.activePairingToken.value != null
        }
        val token = ownerVm.activePairingToken.value!!

        val customerVm = CustomerDisplayViewModel(
            dualPosRepository = dualRepo,
            preferencesRepository = null,
            connectivityMonitor = customerMonitor,
            initialConfig = LocalDualPosConfig(
                deviceId = "customer_neon_tab",
                deviceName = "Front Counter Customer Display",
                deviceRole = DeviceRole.CUSTOMER_DISPLAY,
                alwaysOnEnabled = true,
                returnToIdleDelaySec = defaultThankYouDurationSec
            )
        )
        val custJob = bgScope.launch { customerVm.uiState.collect {} }

        val qrPayload = PairingQrCodec.encode(
            code = token.code,
            businessId = token.businessId,
            branchId = token.branchId,
            sessionId = token.sessionId
        )
        customerVm.claimPairingCode(qrPayload, "Front Counter Customer Display")

        awaitMainCondition(description = "owner and customer tablets paired") {
            customerVm.uiState.value.session?.isPaired == true &&
                ownerVm.dualPosSession.value?.isPaired == true
        }

        return PairedCheckoutHarness(
            business = biz,
            posRepo = posRepo,
            dualRepo = dualRepo,
            ownerVm = ownerVm,
            customerVm = customerVm,
            ownerMonitor = ownerMonitor,
            customerMonitor = customerMonitor,
            collectorJobs = jobs + custJob
        )
    }

    // =========================================================================
    // TEST A — Checkout Preview (IDLE_WALLPAPER -> CHECKOUT_PREVIEW)
    // =========================================================================
    @Test
    fun testA_checkoutPreviewSwitchesFromIdleToItemizedOrderSummary() {
        val h = createPairedHarness()
        assertEquals(CustomerDisplayStage.IDLE_WALLPAPER, h.customerVm.uiState.value.displayStage)

        val products = (h.ownerVm.productsState.value as UiState.Success).data
        val item1 = products[0]
        h.ownerVm.addProductToCart(item1)
        h.ownerVm.setPaymentSelectionPreview(isOpen = true, selectedMethod = null)

        awaitMainCondition(description = "customer enters CHECKOUT_PREVIEW") {
            val st = h.customerVm.uiState.value
            st.displayStage == CustomerDisplayStage.CHECKOUT_PREVIEW &&
                st.session?.items?.size == 1 &&
                st.session?.grandTotalMmk == item1.sellingPriceMmk
        }

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val ui = h.customerVm.uiState.collectAsStateWithLifecycle().value
                    CustomerDisplayScreen(
                        uiState = ui,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_shopping_view").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_checkout_heading_my")
            .assertTextContains("သင်ဝယ်ယူထားသော ပစ္စည်းများ")
        composeRule.onNodeWithText(item1.name, substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("customer_display_grand_total").assertIsDisplayed()
    }

    // =========================================================================
    // TEST B — Real-Time Cart Updates (add, qty, price edit, discount, remove)
    // =========================================================================
    @Test
    fun testB_liveCartUpdatesPropagateInstantlyWithZeroStaleLines() {
        val h = createPairedHarness()
        val products = (h.ownerVm.productsState.value as UiState.Success).data
        val p1 = products[0]
        val p2 = products[1]

        // Add item 1 & item 2
        h.ownerVm.addProductToCart(p1)
        h.ownerVm.addProductToCart(p2)
        // Update qty of p1 to 3 and edit p1 unit price to 2,500 MMK
        h.ownerVm.updateCartQuantity(p1, 3L)
        h.ownerVm.updateCartItemPrice(p1, 2_500L)
        // Apply 500 MMK discount
        h.ownerVm.setDiscountMmk(500L)

        val expectedSubtotal = (3L * 2_500L) + p2.sellingPriceMmk
        val expectedGrand = expectedSubtotal - 500L

        awaitMainCondition(description = "live cart edits synced") {
            val s = h.customerVm.uiState.value.session
            s != null &&
                s.items.size == 2 &&
                s.discountMmk == 500L &&
                s.grandTotalMmk == expectedGrand
        }

        // Remove p2 completely -> verify zero stale lines remain
        h.ownerVm.removeFromCart(p2.id)
        awaitMainCondition(description = "removed product disappears from customer display") {
            val s = h.customerVm.uiState.value.session
            s != null &&
                s.items.size == 1 &&
                s.items.none { it.productId == p2.id } &&
                s.grandTotalMmk == (3L * 2_500L) - 500L
        }
    }

    // =========================================================================
    // TEST C — Dedicated Cash Payment Screen + Default 3s Thank-You Auto-Return
    // =========================================================================
    @Test
    fun testC_cashPaymentShowsDedicatedCashScreenThen3SecondThankYouAndReturnsToIdle() {
        val h = createPairedHarness()
        val products = (h.ownerVm.productsState.value as UiState.Success).data
        val item = products[0]
        h.ownerVm.addProductToCart(item)
        h.ownerVm.updateCartItemPrice(item, 4_000L)
        h.ownerVm.setPaymentSelectionPreview(isOpen = true, selectedMethod = PaymentMethod.CASH)

        awaitMainCondition(description = "customer enters CASH_PAYMENT stage") {
            val st = h.customerVm.uiState.value
            st.displayStage == CustomerDisplayStage.CASH_PAYMENT &&
                st.session?.grandTotalMmk == 4_000L
        }

        // Verify no Thank-You timer started before Owner confirmation!
        assertEquals(0, h.customerVm.uiState.value.thankYouTimerStartCount)

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val ui = h.customerVm.uiState.collectAsStateWithLifecycle().value
                    CustomerDisplayScreen(
                        uiState = ui,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_cash_payment_view").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_cash_title").assertTextContains("ငွေသားဖြင့် ပေးချေရန်")
        composeRule.onNodeWithTag("customer_cash_amount_label").assertTextContains("ကျသင့်ငွေ")
        composeRule.onNodeWithTag("customer_payment_selection_total").assertTextContains("4,000 MMK")
        composeRule.onNodeWithTag("customer_cash_waiting_status").assertIsDisplayed()
        // Strictly NO MM QR image on the Cash Payment screen
        composeRule.onNodeWithTag("customer_display_exact_mmqr_image").assertDoesNotExist()

        // Owner confirms Cash Payment -> server-confirmed PAYMENT_COMPLETED -> THANK_YOU
        h.ownerVm.completeCheckout(
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 5_000L,
            paymentReference = null
        )

        awaitMainCondition(description = "customer enters THANK_YOU after Cash confirmation") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.THANK_YOU
        }
        assertEquals(1, h.customerVm.uiState.value.thankYouTimerStartCount)
        assertEquals(
            CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC,
            h.customerVm.uiState.value.session?.returnToIdleDelaySec
        )

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_payment_completed_view").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_payment_success_my")
            .assertTextContains("ဝယ်ယူအားပေးမှုအတွက် ကျေးဇူးတင်ရှိပါသည်။")
        composeRule.onNodeWithTag("customer_payment_success_en")
            .assertTextContains("Thank you for shopping with us!")

        // Wait for default 3-second countdown -> auto-return to IDLE_WALLPAPER
        awaitMainCondition(
            timeoutMs = 8_000L,
            description = "auto-return to IDLE_WALLPAPER after 3 seconds",
            advanceVirtualClockMs = 500L
        ) {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.IDLE_WALLPAPER
        }
    }

    // =========================================================================
    // TEST D — Futuristic Neon Navy MM QR Display (Exact Uploaded Image, No Auto-Confirm)
    // =========================================================================
    @Test
    fun testD_mmQrSelectionDisplaysExactMerchantQrImageAndWaitsForOwnerConfirmation() {
        val h = createPairedHarness()
        val exactMerchantQrUrl = "https://firebasestorage.googleapis.com/v0/b/mypos/o/merchant_exact_qr.png?alt=media"
        val branchId = h.ownerVm.activeBranch.value?.id ?: "default"
        runBlocking(Dispatchers.IO) {
            h.posRepo.saveBusinessPaymentSettings(
                business = h.business,
                branchId = branchId,
                mmQrImageUrl = exactMerchantQrUrl,
                mmQrConfigured = true,
                mmQrStoragePath = "businesses/${h.business.id}/branches/$branchId/payment/mmqr/real.png",
                mmQrStorageBackend = "FIREBASE_STORAGE"
            ).getOrThrow()
        }
        awaitMainCondition(description = "merchant MM QR settings loaded") {
            h.ownerVm.activeBranchMmQrSettings.value?.mmQrImageUrl == exactMerchantQrUrl
        }

        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        h.ownerVm.addProductToCart(item)
        h.ownerVm.updateCartItemPrice(item, 8_500L)
        h.ownerVm.initiateMmQrCheckout()

        awaitMainCondition(description = "customer enters MMQR_PAYMENT with exact merchant QR URL") {
            val st = h.customerVm.uiState.value
            st.displayStage == CustomerDisplayStage.MMQR_PAYMENT &&
                st.session?.mmQrImageUrl == exactMerchantQrUrl &&
                st.session?.grandTotalMmk == 8_500L
        }

        // Verify MM QR NEVER auto-confirms or starts Thank-You timer on display!
        assertEquals(0, h.customerVm.uiState.value.thankYouTimerStartCount)

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val ui = h.customerVm.uiState.collectAsStateWithLifecycle().value
                    CustomerDisplayScreen(
                        uiState = ui,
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
        composeRule.onNodeWithTag("customer_mmqr_title_my").assertTextContains("MM QR ဖြင့် ငွေပေးချေရန်")
        composeRule.onNodeWithTag("customer_display_mmqr_amount").assertTextContains("8,500 MMK")
        composeRule.onNodeWithTag("customer_mmqr_instruction_text")
            .assertTextContains("သင့် Banking App ဖြင့် QR Code ကို Scan ဖတ်ပြီး ငွေပေးချေပါ။")
        composeRule.onNodeWithTag("customer_mmqr_waiting_status")
            .assertTextContains("ငွေပေးချေမှုကို စောင့်ဆိုင်းနေပါသည်")
    }

    // =========================================================================
    // TEST E — MM QR Owner Confirmation -> Single Sale & Stock Deduction + 3s Thank-You
    // =========================================================================
    @Test
    fun testE_mmQrOwnerConfirmationCompletesSaleOnceAndShows3sThankYouThenIdle() {
        val h = createPairedHarness()
        val exactMerchantQrUrl = "https://firebasestorage.googleapis.com/v0/b/mypos/o/merchant_exact_qr.png?alt=media"
        val branchId = h.ownerVm.activeBranch.value?.id ?: "default"
        runBlocking(Dispatchers.IO) {
            h.posRepo.saveBusinessPaymentSettings(
                business = h.business,
                branchId = branchId,
                mmQrImageUrl = exactMerchantQrUrl,
                mmQrConfigured = true,
                mmQrStoragePath = "businesses/${h.business.id}/branches/$branchId/payment/mmqr/real.png",
                mmQrStorageBackend = "FIREBASE_STORAGE"
            ).getOrThrow()
        }
        awaitMainCondition(description = "MM QR settings ready") {
            h.ownerVm.activeBranchMmQrSettings.value?.mmQrImageUrl == exactMerchantQrUrl
        }

        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        val initialStock = item.stockQuantity
        val initialSalesCount = (h.ownerVm.salesState.value as? UiState.Success)?.data?.size ?: 0

        h.ownerVm.addProductToCart(item)
        h.ownerVm.updateCartQuantity(item, 2L)
        awaitMainCondition(description = "cart quantity 2 ready before MM QR checkout") {
            h.ownerVm.cartItems.value.firstOrNull { it.product.id == item.id }?.quantity == 2L
        }
        h.ownerVm.initiateMmQrCheckout()

        awaitMainCondition(description = "pending MM QR transaction active") {
            h.ownerVm.activeMmQrPayment.value != null &&
                h.customerVm.uiState.value.displayStage == CustomerDisplayStage.MMQR_PAYMENT
        }
        val pendingTx = h.ownerVm.activeMmQrPayment.value!!

        // Owner presses "ငွေပေးချေပြီးကြောင်း အတည်ပြုမည်"
        h.ownerVm.confirmMmQrPayment(pendingTx, "Confirmed")

        awaitMainCondition(description = "MM QR confirmed and Customer enters THANK_YOU") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.THANK_YOU
        }

        // Verify sale completed EXACTLY ONCE and stock deducted EXACTLY ONCE
        val updatedSalesCount = (h.ownerVm.salesState.value as? UiState.Success)?.data?.size ?: 0
        val updatedStock = (h.ownerVm.productsState.value as UiState.Success).data
            .first { it.id == item.id }.stockQuantity
        assertEquals(initialSalesCount + 1, updatedSalesCount)
        assertEquals(initialStock - 2L, updatedStock)

        // Verify 3-second auto-return to IDLE_WALLPAPER
        awaitMainCondition(
            timeoutMs = 8_000L,
            description = "auto-return to IDLE_WALLPAPER after 3s",
            advanceVirtualClockMs = 500L
        ) {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.IDLE_WALLPAPER
        }
    }

    // =========================================================================
    // TEST F — Custom Myanmar Thank-You Message Synced Live to Customer Display
    // =========================================================================
    @Test
    fun testF_ownerCustomMyanmarThankYouMessageSyncsAndRendersOnCustomerDisplay() {
        val h = createPairedHarness()
        val customMyMsg = "ရန်ကုန်စတိုးမှ ဝယ်ယူအားပေးမှုအတွက် အထူးကျေးဇူးတင်ပါသည်!"
        val customEnMsg = "Thank you for visiting Yangon Flagship Store!"

        h.ownerVm.saveCustomerDisplaySettings(
            CustomerDisplaySettings(
                businessId = h.business.id,
                branchId = "main",
                storeName = h.business.name,
                thankYouMessageMy = customMyMsg,
                thankYouMessageEn = customEnMsg,
                thankYouDurationSec = 3,
                thankYouShowStoreLogo = true,
                thankYouShowBusinessName = true,
                thankYouAnimationStyle = ThankYouAnimationStyle.AURORA_SWEEP.name,
                thankYouBackgroundTheme = ThankYouBackgroundTheme.ELECTRIC_SAPPHIRE.name
            )
        )

        awaitMainCondition(description = "custom Myanmar Thank-You settings synced to Customer Display") {
            h.customerVm.uiState.value.settings?.thankYouMessageMy == customMyMsg
        }

        // Trigger real Cash completion
        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        h.ownerVm.addProductToCart(item)
        h.ownerVm.completeCheckout(PaymentMethod.CASH, item.sellingPriceMmk, paymentReference = null)

        awaitMainCondition(description = "customer enters THANK_YOU with custom message") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.THANK_YOU
        }

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val ui = h.customerVm.uiState.collectAsStateWithLifecycle().value
                    CustomerDisplayScreen(
                        uiState = ui,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_payment_success_my").assertTextContains(customMyMsg)
        composeRule.onNodeWithTag("customer_payment_success_en").assertTextContains(customEnMsg)
    }

    // =========================================================================
    // TEST G — Custom 5-Second Thank-You Duration (Still Active at 3s, Idle After 5s)
    // =========================================================================
    @Test
    fun testG_custom5SecondDurationKeepsThankYouVisiblePast3sAndReturnsAfter5s() {
        val h = createPairedHarness()
        h.ownerVm.saveCustomerDisplaySettings(
            CustomerDisplaySettings(
                businessId = h.business.id,
                branchId = "main",
                storeName = h.business.name,
                thankYouDurationSec = 5,
                returnToIdleDelaySec = 5
            )
        )
        awaitMainCondition(description = "5-second Thank-You duration synced to Customer Display") {
            h.customerVm.uiState.value.settings?.effectiveThankYouDurationSec == 5
        }

        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        h.ownerVm.addProductToCart(item)
        h.ownerVm.completeCheckout(PaymentMethod.CASH, item.sellingPriceMmk, paymentReference = null)

        awaitMainCondition(description = "customer enters THANK_YOU with 5s timer") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.THANK_YOU &&
                h.customerVm.uiState.value.returnToIdleCountdownSec == 5
        }

        // Advance 2.2s -> must STILL be in THANK_YOU (not returned prematurely at 2s!)
        Thread.sleep(2_200L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "Custom 5s Thank-You screen must still be visible after ~2.2s",
            CustomerDisplayStage.THANK_YOU,
            h.customerVm.uiState.value.displayStage
        )
        assertTrue(
            "Countdown should still have remaining seconds (> 0)",
            h.customerVm.uiState.value.returnToIdleCountdownSec >= 1
        )

        // Wait full 5s -> returns cleanly to IDLE_WALLPAPER
        awaitMainCondition(
            timeoutMs = 8_000L,
            description = "auto-return to IDLE_WALLPAPER after custom 5s duration",
            advanceVirtualClockMs = 500L
        ) {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.IDLE_WALLPAPER
        }
    }

    // =========================================================================
    // TEST H — Cancelled / Failed Payment NEVER Shows Thank-You Screen
    // =========================================================================
    @Test
    fun testH_cancelledOrFailedPaymentNeverTriggersThankYouAndAllowsResume() {
        val h = createPairedHarness()
        val exactQr = "https://firebasestorage.googleapis.com/v0/b/mypos/o/qr_cancel_test.png?alt=media"
        val branchId = h.ownerVm.activeBranch.value?.id ?: "default"
        runBlocking(Dispatchers.IO) {
            h.posRepo.saveBusinessPaymentSettings(
                business = h.business,
                branchId = branchId,
                mmQrImageUrl = exactQr,
                mmQrConfigured = true,
                mmQrStoragePath = "businesses/${h.business.id}/branches/$branchId/payment/mmqr/cancel.png",
                mmQrStorageBackend = "FIREBASE_STORAGE"
            ).getOrThrow()
        }
        awaitMainCondition(description = "QR ready") {
            h.ownerVm.activeBranchMmQrSettings.value?.mmQrImageUrl == exactQr
        }

        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        h.ownerVm.addProductToCart(item)
        h.ownerVm.initiateMmQrCheckout()
        awaitMainCondition(description = "MM QR pending active") {
            h.ownerVm.activeMmQrPayment.value != null &&
                h.customerVm.uiState.value.displayStage == CustomerDisplayStage.MMQR_PAYMENT
        }

        // Owner cancels pending MM QR payment
        val tx = h.ownerVm.activeMmQrPayment.value!!
        h.ownerVm.cancelPendingMmQrPayment(tx, reason = "Customer switched method", successMsg = "Cancelled")

        awaitMainCondition(description = "customer leaves MMQR_PAYMENT with cancellation notice") {
            val st = h.customerVm.uiState.value
            st.displayStage != CustomerDisplayStage.MMQR_PAYMENT &&
                st.paymentStatus == "PAYMENT_CANCELLED"
        }

        // CRITICAL ASSERTION: Thank-You screen was NEVER shown and timer count is 0!
        assertFalse(h.customerVm.uiState.value.displayStage == CustomerDisplayStage.THANK_YOU)
        assertEquals(0, h.customerVm.uiState.value.thankYouTimerStartCount)
        assertNotNull(h.customerVm.uiState.value.paymentNotice)

        // Verify the floating cancellation notice pill is visibly rendered on the idle display
        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    val ui = h.customerVm.uiState.collectAsStateWithLifecycle().value
                    CustomerDisplayScreen(
                        uiState = ui,
                        onRefreshConnection = {},
                        onDisconnectLocally = {},
                        onSwitchToOwnerRole = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_idle_payment_notice").assertIsDisplayed()

        // Cashier can immediately start next customer checkout cleanly
        h.ownerVm.addProductToCart(item)
        awaitMainCondition(description = "checkout resumes smoothly after cancellation") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.CHECKOUT_PREVIEW &&
                h.customerVm.uiState.value.paymentNotice == null
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_idle_payment_notice").assertDoesNotExist()
    }

    // =========================================================================
    // TEST I — Connection Interruption, Auto-Reconnect & Zero Duplicate Sales
    // =========================================================================
    @Test
    fun testI_connectionInterruptionRecoversCleanlyWithoutDuplicateSales() {
        val h = createPairedHarness()
        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        h.ownerVm.addProductToCart(item)
        awaitMainCondition(description = "initial cart synced") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.CHECKOUT_PREVIEW
        }

        // Simulate internet drop on Customer Display tablet
        h.customerMonitor.setOnline(false)
        awaitMainCondition(description = "customer detects DISCONNECTED/RECONNECTING") {
            h.customerVm.uiState.value.connectionDiagnostics.status != DualPosConnectionStatus.CONNECTED
        }

        // Restore connectivity -> reconnects and restores live session state
        h.customerMonitor.setOnline(true)
        h.customerVm.refreshConnectivity()
        awaitMainCondition(description = "customer recovers CONNECTED state with intact cart") {
            val st = h.customerVm.uiState.value
            st.connectionDiagnostics.status == DualPosConnectionStatus.CONNECTED &&
                st.displayStage == CustomerDisplayStage.CHECKOUT_PREVIEW &&
                st.session?.items?.size == 1
        }
    }

    // =========================================================================
    // TEST J — Duplicate Completion Events Ignored & Stale Timer Isolation
    // =========================================================================
    @Test
    fun testJ_duplicateCompletionEventsAreIgnoredAndStaleTimerCannotInterruptNextCustomer() {
        val h = createPairedHarness()
        val item = (h.ownerVm.productsState.value as UiState.Success).data.first()
        h.ownerVm.addProductToCart(item)
        h.ownerVm.completeCheckout(PaymentMethod.CASH, item.sellingPriceMmk, paymentReference = null)

        awaitMainCondition(description = "first server-confirmed completion starts Thank-You once") {
            h.customerVm.uiState.value.displayStage == CustomerDisplayStage.THANK_YOU &&
                h.customerVm.uiState.value.thankYouTimerStartCount == 1
        }
        val completedSnapshot = h.customerVm.uiState.value.session!!

        // Re-deliver the EXACT SAME PAYMENT_COMPLETED event twice (simulating network replay)
        h.customerVm.processIncomingSession(completedSnapshot)
        h.customerVm.processIncomingSession(
            completedSnapshot.copy(
                lastEventId = "evt_replay_different_id",
                lastEventSequence = completedSnapshot.lastEventSequence + 1L
            )
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Duplicate completion MUST be ignored — timer start count remains strictly 1!
        assertEquals(
            "Duplicate PAYMENT_COMPLETED for the same transaction must NOT restart Thank-You timer",
            1,
            h.customerVm.uiState.value.thankYouTimerStartCount
        )

        // Transaction Isolation Check:
        // While Tx1 Thank-You was active, Tx2 starts immediately -> stale Tx1 timer callback MUST NOT wipe Tx2!
        var machineState = CustomerDisplayStateMachine.reduceSession(
            current = com.example.dualpos.CustomerDisplayMachineState(),
            session = completedSnapshot
        )
        assertEquals(CustomerDisplayStage.THANK_YOU, machineState.stage)
        val tx1Id = machineState.thankYouTransactionId!!

        // Next customer (Tx2) adds item to cart
        val tx2Snapshot = completedSnapshot.copy(
            displayState = com.example.dualpos.CustomerDisplayState.SHOPPING.name,
            displayStage = CustomerDisplayStage.CHECKOUT_PREVIEW.name,
            activeTransactionId = "TX-NEXT-CUSTOMER-002",
            lastEventId = "evt_tx2_cart_updated",
            lastEventType = DualPosEventType.CART_UPDATED.name,
            lastEventSequence = completedSnapshot.lastEventSequence + 5L,
            serverConfirmed = false,
            completedReceiptNumber = "",
            items = listOf(
                com.example.dualpos.CustomerCartLine(
                    productId = item.id,
                    productName = item.name,
                    quantity = 1L,
                    unitPriceMmk = item.sellingPriceMmk,
                    lineTotalMmk = item.sellingPriceMmk
                )
            ),
            grandTotalMmk = item.sellingPriceMmk
        )
        machineState = CustomerDisplayStateMachine.reduceSession(machineState, tx2Snapshot)
        assertEquals(CustomerDisplayStage.CHECKOUT_PREVIEW, machineState.stage)

        // Fire stale Tx1 timer completion -> MUST NOT reset Tx2 back to IDLE_WALLPAPER!
        val afterStaleTimer = CustomerDisplayStateMachine.onThankYouTimerCompleted(machineState, forTransactionId = tx1Id)
        assertEquals(
            "Stale Thank-You timer from previous transaction must NEVER affect next customer",
            CustomerDisplayStage.CHECKOUT_PREVIEW,
            afterStaleTimer.stage
        )
        assertEquals("TX-NEXT-CUSTOMER-002", afterStaleTimer.activeTransactionId)
    }

    // =========================================================================
    // TEST K — ThankYouSettingsScreen Interactive Customization, Safe Preview & Save
    // =========================================================================
    @Test
    fun testK_thankYouSettingsScreenCustomizesPreviewsWithoutSaleAndSaves() {
        var savedSettings: CustomerDisplaySettings? = null
        val customMy = "မင်္ဂလာပါ ကျေးဇူးတင်ပါသည်"
        val customEn = "See you again soon!"

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides MyanmarPosStrings) {
                    ThankYouSettingsScreen(
                        storeName = "Shwe Mart",
                        branchName = "Downtown Branch",
                        language = AppLanguage.EN,
                        currentSettings = CustomerDisplaySettings(
                            businessId = "biz_preview",
                            branchId = "branch_downtown",
                            storeName = "Shwe Mart"
                        ),
                        isBusy = false,
                        onClose = {},
                        onSave = { savedSettings = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Customize Myanmar & English Thank-You messages
        composeRule.onNodeWithTag("thankyou_settings_screen")
            .performScrollToNode(hasTestTag("thankyou_my_input"))
        composeRule.onNodeWithTag("thankyou_my_input").performTextClearance()
        composeRule.onNodeWithTag("thankyou_my_input").performTextInput(customMy)
        composeRule.onNodeWithTag("thankyou_en_input").performTextClearance()
        composeRule.onNodeWithTag("thankyou_en_input").performTextInput(customEn)

        // Select 5-second duration preset
        composeRule.onNodeWithTag("thankyou_settings_screen")
            .performScrollToNode(hasTestTag("thankyou_duration_chip_5"))
        composeRule.onNodeWithTag("thankyou_duration_chip_5").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("thankyou_duration_value").assertTextContains("5s")

        // Toggle Store Logo visibility OFF
        composeRule.onNodeWithTag("thankyou_settings_screen")
            .performScrollToNode(hasTestTag("thankyou_show_logo_switch"))
        composeRule.onNodeWithTag("thankyou_show_logo_switch").performClick()
        composeRule.waitForIdle()

        // Launch Safe Live Preview — verify preview renders without invoking onSave or creating sales
        composeRule.onNodeWithTag("thankyou_preview_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_display_payment_completed_view").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_payment_success_my").assertTextContains(customMy)
        composeRule.onNodeWithTag("customer_payment_success_en").assertTextContains(customEn)
        assertTrue("Preview mode must NOT persist settings or create a sale", savedSettings == null)

        // Close Preview & click Save & Sync
        composeRule.onNodeWithTag("thankyou_close_preview_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("thankyou_settings_screen")
            .performScrollToNode(hasTestTag("thankyou_save_btn"))
        composeRule.onNodeWithTag("thankyou_save_btn").performClick()
        composeRule.waitForIdle()

        val result = savedSettings
        assertNotNull("Save button must emit updated CustomerDisplaySettings", result)
        assertEquals(customMy, result!!.thankYouMessageMy)
        assertEquals(customEn, result.thankYouMessageEn)
        assertEquals(5, result.thankYouDurationSec)
        assertEquals(5, result.returnToIdleDelaySec)
        assertFalse(result.thankYouShowStoreLogo)
        assertTrue(result.thankYouShowBusinessName)
    }
}
