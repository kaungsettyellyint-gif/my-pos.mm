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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.Branch
import com.example.data.Business
import com.example.data.BusinessBackupExporter
import com.example.data.LocalPreviewPosRepository
import com.example.data.PaymentMethod
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.PreferencesRepository
import com.example.data.Product
import com.example.data.Sale
import com.example.data.SaleItem
import com.example.data.StockMovement
import com.example.data.UiState
import com.example.dualpos.AlwaysOnDisplayEffect
import com.example.dualpos.CustomerDisplayState
import com.example.dualpos.CustomerDisplayViewModel
import com.example.dualpos.DeviceRole
import com.example.dualpos.InMemoryDualPosRepository
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.OwnerPinSecurity
import com.example.dualpos.PairingQrCodec
import com.example.i18n.AppLanguage
import com.example.i18n.EnglishPosStrings
import com.example.i18n.LocalPosStrings
import com.example.sync.StaticConnectivityMonitor
import com.example.ui.PosViewModel
import com.example.ui.settings.DeviceDisplayPinScreen
import com.example.ui.theme.MyPosTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class SafetyOwnershipAndSyncTest {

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

    @Test
    fun alwaysOnDisplay_defaultsOff_setsFlagWhenOn_andClearsWhenOffOrPaused() {
        assertFalse(
            "Always-On Display must default to OFF for safe normal tablet usage",
            LocalDualPosConfig().alwaysOnEnabled
        )

        var alwaysOn by mutableStateOf(false)
        composeRule.setContent {
            AlwaysOnDisplayEffect(enabled = alwaysOn, brightnessOverride = -1f)
        }
        composeRule.waitForIdle()

        val initialFlags = composeRule.activity.window.attributes.flags
        assertEquals(0, initialFlags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Toggle Always-On ON while resumed -> FLAG_KEEP_SCREEN_ON is applied
        alwaysOn = true
        composeRule.waitForIdle()
        val enabledFlags = composeRule.activity.window.attributes.flags
        assertTrue(
            "Always-On Display must set FLAG_KEEP_SCREEN_ON while app is active",
            (enabledFlags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        )

        // Toggle Always-On OFF -> FLAG_KEEP_SCREEN_ON is immediately cleared & brightness reset
        alwaysOn = false
        composeRule.waitForIdle()
        val disabledFlags = composeRule.activity.window.attributes.flags
        assertEquals(0, disabledFlags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        assertEquals(
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
            composeRule.activity.window.attributes.screenBrightness,
            0.001f
        )

        // Re-enable Always-On then pause activity -> FLAG_KEEP_SCREEN_ON is cleared on ON_PAUSE
        alwaysOn = true
        composeRule.waitForIdle()
        assertTrue((composeRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "FLAG_KEEP_SCREEN_ON must be cleared when activity pauses",
            0,
            composeRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
    }

    @Test
    fun ownerPinSecurity_enforces4To6DigitsAndSaltedSha256Verification() {
        assertFalse(OwnerPinSecurity.isValidPinFormat("123"))
        assertFalse(OwnerPinSecurity.isValidPinFormat("1234567"))
        assertFalse(OwnerPinSecurity.isValidPinFormat("12ab"))
        assertTrue(OwnerPinSecurity.isValidPinFormat("1234"))
        assertTrue(OwnerPinSecurity.isValidPinFormat("908172"))

        val salt1 = OwnerPinSecurity.generateSalt()
        val salt2 = OwnerPinSecurity.generateSalt()
        val hash1 = OwnerPinSecurity.hashPin("4589", salt1)
        val hash2 = OwnerPinSecurity.hashPin("4589", salt2)
        assertNotEquals("Each PIN save must generate a unique random salt", salt1, salt2)
        assertNotEquals("Salted hashes must differ for different salts", hash1, hash2)
        assertTrue(OwnerPinSecurity.verifyPin("4589", hash1, salt1))
        assertFalse(OwnerPinSecurity.verifyPin("0000", hash1, salt1))
        assertFalse(OwnerPinSecurity.verifyPin("", hash1, salt1))
    }

    @Test
    fun deviceDisplayPinScreen_rendersIndependentSectionsOfflineSamsungGuideAndApprovalDialog() {
        var config by mutableStateOf(LocalDualPosConfig(alwaysOnEnabled = false))
        var exitRequested = false

        composeRule.setContent {
            MyPosTheme {
                CompositionLocalProvider(LocalPosStrings provides EnglishPosStrings) {
                    DeviceDisplayPinScreen(
                        language = AppLanguage.EN,
                        localConfig = config,
                        canManageOwnerSecurity = true,
                        onSetAlwaysOnEnabled = { enabled -> config = config.copy(alwaysOnEnabled = enabled) },
                        onSaveOwnerPin = { pin ->
                            val salt = OwnerPinSecurity.generateSalt()
                            config = config.copy(
                                ownerPinSalt = salt,
                                ownerPinHash = OwnerPinSecurity.hashPin(pin, salt)
                            )
                        },
                        onClearOwnerPin = {
                            config = config.copy(ownerPinHash = "", ownerPinSalt = "")
                        },
                        onRequestSafeExit = { exitRequested = true },
                        onClose = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Section A: Independent Always-On Display toggle
        composeRule.onNodeWithTag("always_on_display_switch")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertTrue("Always-On switch must toggle independently", config.alwaysOnEnabled)

        // Section C: Highly visible App Unpin section + offline Samsung Gesture & 3-Button guides
        composeRule.onNodeWithTag("device_display_pin_screen")
            .performScrollToNode(hasTestTag("unpin_app_btn"))
        composeRule.onNodeWithTag("unpin_app_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("device_display_pin_screen")
            .performScrollToNode(hasTestTag("emergency_recovery_guide"))
        composeRule.onNodeWithTag("emergency_recovery_guide").assertIsDisplayed()

        // Section B: Optional App Pin opens Owner Approval Dialog BEFORE activating
        composeRule.onNodeWithTag("device_display_pin_screen")
            .performScrollToNode(hasTestTag("activate_app_pin_btn"))
        composeRule.onNodeWithTag("open_android_pin_settings_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("activate_app_pin_btn")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_pin_approval_dialog").assertIsDisplayed()

        // Dismiss approval dialog so screen stays unpinned
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Section D: Safe Exit button
        composeRule.onNodeWithTag("device_display_pin_screen")
            .performScrollToNode(hasTestTag("device_display_safe_exit_btn"))
        composeRule.onNodeWithTag("device_display_safe_exit_btn")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertTrue("Exit button must invoke safe exit callback", exitRequested)
    }

    @Test
    fun safeExit_preservesUnfinishedCartForSameAccountAndIsolatesOtherAccounts() {
        val prefs = PreferencesRepository(context)
        runBlocking(Dispatchers.IO) { prefs.clearDraftCart() }

        val posRepo = LocalPreviewPosRepository.create(context)
        val ownerVm = PosViewModel(
            repository = posRepo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            connectivityMonitor = StaticConnectivityMonitor(true),
            preferencesRepository = prefs
        )
        val jobs = listOf(
            bgScope.launch { ownerVm.businessState.collect {} },
            bgScope.launch { ownerVm.productsState.collect {} },
            bgScope.launch { ownerVm.cartItems.collect {} },
            bgScope.launch { ownerVm.checkoutTotals.collect {} }
        )

        awaitMainCondition(description = "products loaded") {
            (ownerVm.businessState.value as? UiState.Success)?.data != null &&
                (ownerVm.productsState.value as? UiState.Success)?.data?.isNotEmpty() == true
        }
        val business = (ownerVm.businessState.value as UiState.Success).data!!
        val product = (ownerVm.productsState.value as UiState.Success).data.first()
        ownerVm.addProductToCart(product)
        ownerVm.addProductToCart(product)
        ownerVm.updateCartItemPrice(product, 1_500L)
        ownerVm.setDiscountMmk(200L)

        awaitMainCondition(description = "cart populated") {
            ownerVm.cartItems.value.size == 1 &&
                ownerVm.cartItems.value.first().quantity == 2L &&
                ownerVm.checkoutTotals.value.discountMmk == 200L
        }

        // Simulate Safe Exit persistence
        runBlocking(Dispatchers.IO) { ownerVm.persistDraftCartNow() }
        awaitMainCondition(description = "draft cart saved to DataStore") {
            runBlocking(Dispatchers.IO) {
                prefs.loadDraftCart(LocalPreviewPosRepository.PREVIEW_UID, business.id)
            } != null
        }

        // Recreating PosViewModel for SAME owner restores exact unfinished cart & discount
        val restoredVm = PosViewModel(
            repository = posRepo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            connectivityMonitor = StaticConnectivityMonitor(true),
            preferencesRepository = prefs
        )
        val restoredJobs = listOf(
            bgScope.launch { restoredVm.businessState.collect {} },
            bgScope.launch { restoredVm.productsState.collect {} },
            bgScope.launch { restoredVm.cartItems.collect {} },
            bgScope.launch { restoredVm.checkoutTotals.collect {} }
        )
        awaitMainCondition(description = "unfinished cart automatically restored") {
            restoredVm.cartItems.value.size == 1 &&
                restoredVm.cartItems.value.first().quantity == 2L &&
                restoredVm.cartItems.value.first().product.sellingPriceMmk == 1_500L &&
                restoredVm.checkoutTotals.value.discountMmk == 200L
        }

        // A DIFFERENT Google Account UID must NEVER receive Owner A's unfinished cart
        val otherAccountVm = PosViewModel(
            repository = posRepo,
            currentUserId = "different_google_owner_uid",
            currentUserDisplayName = "Owner B",
            currentUserEmail = "ownerb@example.com",
            isPreviewMode = true,
            connectivityMonitor = StaticConnectivityMonitor(true),
            preferencesRepository = prefs
        )
        val otherJobs = listOf(
            bgScope.launch { otherAccountVm.businessState.collect {} },
            bgScope.launch { otherAccountVm.productsState.collect {} },
            bgScope.launch { otherAccountVm.cartItems.collect {} }
        )
        awaitMainCondition(description = "other account loaded") {
            (otherAccountVm.productsState.value as? UiState.Success)?.data?.isNotEmpty() == true
        }
        assertTrue(
            "Other Google accounts must never inherit another account's saved draft cart",
            otherAccountVm.cartItems.value.isEmpty()
        )

        // Clearing cart clears saved draft without deleting sales
        restoredVm.clearCart()
        awaitMainCondition(description = "draft cart cleared") {
            runBlocking(Dispatchers.IO) {
                prefs.loadDraftCart(LocalPreviewPosRepository.PREVIEW_UID, business.id)
            } == null
        }

        (jobs + restoredJobs + otherJobs).forEach { it.cancel() }
    }

    @Test
    fun accountSwitching_clearsAccountSensitiveDataWhilePreservingDevicePreferences() = runBlocking(Dispatchers.IO) {
        val prefs = PreferencesRepository(context)
        prefs.setLanguage(AppLanguage.EN)
        prefs.setDarkTheme(true)
        prefs.setLastSignedInUid("google_owner_a")
        assertTrue(prefs.setOwnerPin("2468"))
        assertTrue(prefs.verifyOwnerPin("2468"))
        prefs.savePairing(
            businessId = "biz_owner_a",
            businessName = "Owner A Shop",
            branchId = "branch_main",
            branchName = "Main Branch",
            sessionId = "session_main",
            partnerDeviceId = "partner_1",
            partnerName = "Counter Display"
        )
        prefs.saveDraftCart(
            uid = "google_owner_a",
            businessId = "biz_owner_a",
            quantities = mapOf("p1" to 2L),
            priceOverrides = mapOf("p1" to 1000L),
            discountMmk = 500L
        )

        val beforePrefs = prefs.preferencesFlow.first()
        assertTrue(beforePrefs.dualPosConfig.hasActivePairing)
        assertTrue(beforePrefs.dualPosConfig.hasOwnerPin)
        assertEquals("google_owner_a", prefs.getLastSignedInUid())
        assertNotNull(prefs.loadDraftCart("google_owner_a", "biz_owner_a"))

        // Sign out / switch account cleanup
        prefs.clearAccountSensitiveData()

        val afterPrefs = prefs.preferencesFlow.first()
        assertFalse("Pairing must be cleared on account switch", afterPrefs.dualPosConfig.hasActivePairing)
        assertFalse("Owner PIN must be cleared on account switch", afterPrefs.dualPosConfig.hasOwnerPin)
        assertEquals("", afterPrefs.dualPosConfig.pairedBusinessId)
        assertEquals("", afterPrefs.dualPosConfig.pairedSessionId)
        assertEquals("", prefs.getLastSignedInUid())
        assertNull("Draft cart must be cleared on account switch", prefs.loadDraftCart("google_owner_a", "biz_owner_a"))
        assertEquals(AppLanguage.EN, afterPrefs.language)
        assertTrue(afterPrefs.darkTheme)
        assertTrue("Device hardware ID should remain intact", afterPrefs.dualPosConfig.deviceId.isNotBlank())
    }

    @Test
    fun businessBackupExporter_generatesValidPortableJsonAndSanitizedFileName() {
        val business = Business(
            id = "biz_owner_a",
            ownerId = "google_uid_a",
            ownerUid = "google_uid_a",
            ownerEmail = "ownera@example.com",
            status = "ACTIVE",
            memberUids = listOf("google_uid_a"),
            name = "Shwe Myo Mini Mart / Yangon",
            businessType = "Mini Mart",
            address = "Yangon",
            phone = "09-123456789",
            currency = "MMK",
            joinCode = "SHWE88",
            ownerName = "U Aung",
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )
        assertEquals("google_uid_a", business.resolvedOwnerUid)

        val fileName = BusinessBackupExporter.buildBackupFileName(business.name, 1_700_000_000_000L)
        assertTrue(fileName.startsWith("MyPOS_Backup_"))
        assertTrue(fileName.endsWith(".json"))
        assertFalse("Filename must sanitize slashes", fileName.contains("/"))

        val jsonStr = BusinessBackupExporter.buildBackupJson(
            ownerUid = "google_uid_a",
            ownerEmail = "ownera@example.com",
            ownerDisplayName = "U Aung",
            business = business,
            branches = listOf(Branch(id = "br_1", businessId = business.id, name = "Main Branch", mainBranch = true)),
            products = listOf(
                Product(
                    id = "p_1",
                    businessId = business.id,
                    branchId = "br_1",
                    name = "Coca-Cola",
                    sellingPriceMmk = 1000L,
                    stockQuantity = 12L
                )
            ),
            sales = listOf(
                Sale(
                    id = "s_1",
                    businessId = business.id,
                    branchId = "br_1",
                    receiptNumber = "MP-001",
                    items = listOf(
                        SaleItem(
                            productId = "p_1",
                            productName = "Coca-Cola",
                            quantity = 2L,
                            unitPriceMmk = 1000L,
                            lineTotalMmk = 2000L
                        )
                    ),
                    itemCount = 2L,
                    subtotalMmk = 2000L,
                    totalMmk = 2000L,
                    paymentMethod = PaymentMethod.CASH.name,
                    cashReceivedMmk = 2000L,
                    changeMmk = 0L
                )
            ),
            stockMovements = listOf(
                StockMovement(
                    id = "m_1",
                    businessId = business.id,
                    branchId = "br_1",
                    productId = "p_1",
                    productName = "Coca-Cola",
                    type = "SALE",
                    quantityDelta = -2L,
                    previousStock = 14L,
                    newStock = 12L
                )
            ),
            paymentTransactions = listOf(
                PaymentTransaction(
                    id = "tx_1",
                    businessId = business.id,
                    branchId = "br_1",
                    paymentMethod = PaymentMethod.CASH.name,
                    amountMMK = 2000L,
                    status = PaymentTransactionStatus.COMPLETED.name
                )
            )
        )

        val root = JSONObject(jsonStr)
        assertEquals(1, root.getInt("backupVersion"))
        assertEquals("google_uid_a", root.getJSONObject("ownerAccount").getString("ownerUid"))
        assertEquals("ownera@example.com", root.getJSONObject("ownerAccount").getString("ownerEmail"))
        assertEquals("ACTIVE", root.getJSONObject("business").getString("status"))
        assertEquals(1, root.getJSONArray("branches").length())
        assertEquals(1, root.getJSONArray("products").length())
        assertEquals(1, root.getJSONArray("sales").length())
        assertEquals(1, root.getJSONArray("stockMovements").length())
        assertEquals(1, root.getJSONArray("paymentTransactions").length())
    }

    @Test
    fun dualTablet_discountAndCashPaymentSelectionAndCompletionSyncRealtime() {
        val dualRepo = InMemoryDualPosRepository()
        val posRepo = LocalPreviewPosRepository.create(context)
        val ownerVm = PosViewModel(
            repository = posRepo,
            currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
            currentUserDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
            currentUserEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
            isPreviewMode = true,
            connectivityMonitor = StaticConnectivityMonitor(true),
            dualPosRepository = dualRepo
        )
        val customerVm = CustomerDisplayViewModel(
            dualPosRepository = dualRepo,
            preferencesRepository = null,
            connectivityMonitor = StaticConnectivityMonitor(true),
            initialConfig = LocalDualPosConfig(
                deviceId = "customer_tab_sync",
                deviceName = "Counter Display",
                deviceRole = DeviceRole.CUSTOMER_DISPLAY,
                alwaysOnEnabled = false
            )
        )
        val jobs = listOf(
            bgScope.launch { ownerVm.businessState.collect {} },
            bgScope.launch { ownerVm.productsState.collect {} },
            bgScope.launch { ownerVm.cartItems.collect {} },
            bgScope.launch { ownerVm.checkoutTotals.collect {} },
            bgScope.launch { ownerVm.dualPosSession.collect {} },
            bgScope.launch { customerVm.uiState.collect {} }
        )

        awaitMainCondition(description = "owner ready") {
            (ownerVm.businessState.value as? UiState.Success)?.data != null &&
                (ownerVm.productsState.value as? UiState.Success)?.data?.isNotEmpty() == true
        }
        ownerVm.setReturnToIdleDelaySec(2)
        ownerVm.generateCustomerPairingToken()
        awaitMainCondition(description = "token generated") { ownerVm.activePairingToken.value != null }
        val token = ownerVm.activePairingToken.value!!
        assertEquals(DeviceRole.OWNER_POS.name, token.ownerDeviceRole)

        val qrPayload = PairingQrCodec.encode(token.code, token.businessId, token.branchId, token.sessionId)
        customerVm.claimPairingCode(qrPayload, "Counter Display")
        awaitMainCondition(description = "paired") {
            customerVm.uiState.value.session?.isPaired == true
        }

        // Add product + discount -> Customer Display shows discounted grand total immediately
        val prod = (ownerVm.productsState.value as UiState.Success).data.first()
        ownerVm.addProductToCart(prod)
        ownerVm.updateCartItemPrice(prod, 5_000L)
        ownerVm.setDiscountMmk(500L)
        awaitMainCondition(description = "discount synced to customer display") {
            val s = customerVm.uiState.value.session
            s != null && s.discountMmk == 500L && s.grandTotalMmk == 4_500L &&
                customerVm.uiState.value.effectiveDisplayState == CustomerDisplayState.SHOPPING
        }

        // Open Cash payment selection -> Customer Display switches to PAYMENT_SELECTION (CASH)
        ownerVm.setPaymentSelectionPreview(isOpen = true, selectedMethod = PaymentMethod.CASH)
        awaitMainCondition(description = "CASH payment selection synced") {
            val st = customerVm.uiState.value
            st.effectiveDisplayState == CustomerDisplayState.PAYMENT_SELECTION &&
                st.session?.selectedPaymentMethod == PaymentMethod.CASH.name
        }

        // Complete Cash checkout -> Customer Display shows PAYMENT_COMPLETED then clears to IDLE
        ownerVm.completeCheckout(
            paymentMethod = PaymentMethod.CASH,
            cashReceivedMmk = 5_000L,
            paymentReference = null
        )
        awaitMainCondition(description = "Cash payment completed on Customer Display") {
            val st = customerVm.uiState.value
            st.effectiveDisplayState == CustomerDisplayState.PAYMENT_COMPLETED &&
                st.session?.completedAmountMmk == 4_500L
        }

        // Advance virtual clock past 2s return-to-idle delay -> previous customer data wiped cleanly
        awaitMainCondition(
            description = "Customer Display returns to IDLE",
            advanceVirtualClockMs = 600L
        ) {
            val st = customerVm.uiState.value
            st.effectiveDisplayState == CustomerDisplayState.IDLE &&
                st.session?.items?.isEmpty() == true &&
                st.session?.grandTotalMmk == 0L
        }

        jobs.forEach { it.cancel() }
    }
}
