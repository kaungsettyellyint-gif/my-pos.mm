package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.auth.verifyActiveSession
import com.example.data.AppPreferences
import com.example.data.LocalPreviewPosRepository
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.PaymentTransaction
import com.example.data.PosRepository
import com.example.data.PreferencesRepository
import com.example.data.Product
import com.example.data.UiState
import com.example.data.UserRole
import com.example.data.local.RoomOfflineMmQrConfirmationStore
import com.example.dualpos.AlwaysOnDisplayEffect
import com.example.dualpos.CustomerDisplayViewModel
import com.example.dualpos.DeviceRole
import com.example.dualpos.DisplayBrandAssetType
import com.example.dualpos.DualPosSessionSyncWorker
import com.example.dualpos.FirestoreDualPosRepository
import com.example.dualpos.InMemoryDualPosRepository
import com.example.dualpos.findActivity
import com.example.i18n.AppLanguage
import com.example.i18n.LocalPosStrings
import com.example.ui.analytics.AnalyticsCenterScreen
import com.example.i18n.formatMmk
import com.example.i18n.stringsFor
import com.example.sync.AndroidConnectivityMonitor
import com.example.sync.FirebaseConnectionState
import com.example.sync.OfflineMmQrSyncWorker
import com.example.sync.StaticConnectivityMonitor
import com.example.ui.PosViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.StockStatusBadge
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.dualpos.CustomerDisplayScreen
import com.example.ui.dualpos.CustomerPairingScreen
import com.example.ui.dualpos.DeviceRoleSetupScreen
import com.example.ui.dualpos.DualTabletSettingsScreen
import com.example.ui.inventory.InventoryScreen
import com.example.ui.payments.MmQrPaymentScreen
import com.example.ui.payments.MmQrSettingsScreen
import com.example.ui.payments.PendingMmQrPaymentsScreen
import com.example.ui.pos.DigitalReceiptDialog
import com.example.ui.pos.PosCheckoutScreen
import com.example.ui.products.ProductsScreen
import com.example.ui.sales.SalesHistoryScreen
import com.example.ui.scanner.BarcodeScannerScreen
import com.example.ui.scanner.ScannerMode
import com.example.ui.settings.BusinessSettingsScreen
import com.example.ui.settings.DeviceDisplayPinScreen
import com.example.ui.setup.BusinessSetupScreen
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MyPosTheme
import com.example.updates.AppUpdateUiState
import com.example.updates.PlayAppUpdateController
import com.google.android.play.core.install.model.AppUpdateType
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PosTab {
    DASHBOARD,
    POS,
    PRODUCTS,
    INVENTORY,
    SALES,
    SETTINGS
}

class MainActivity : ComponentActivity() {
    private lateinit var playUpdateController: PlayAppUpdateController
    private lateinit var appUpdateLauncher: ActivityResultLauncher<IntentSenderRequest>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        playUpdateController = PlayAppUpdateController(applicationContext)
        appUpdateLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            playUpdateController.handleActivityResult(result.resultCode)
        }
        playUpdateController.startObserving()
        playUpdateController.checkForUpdate(
            userInitiated = false,
            onImmediateReady = { info ->
                playUpdateController.launchUpdateFlow(info, AppUpdateType.IMMEDIATE, appUpdateLauncher)
            }
        )

        // Ensure any durable offline MM QR confirmations & dual-tablet pairing heartbeats recover after restart
        OfflineMmQrSyncWorker.enqueue(applicationContext)
        DualPosSessionSyncWorker.enqueue(applicationContext)

        setContent {
            val updateUiState by playUpdateController.uiState.collectAsStateWithLifecycle()
            MyPosApplicationRoot(
                updateUiState = updateUiState,
                onStartAppUpdate = { playUpdateController.startSelectedUpdate(appUpdateLauncher) },
                onCompleteFlexibleUpdate = { playUpdateController.completeFlexibleUpdate() },
                onDismissAppUpdate = { playUpdateController.dismissPrompt() },
                onCheckForAppUpdates = { upToDateMsg ->
                    playUpdateController.checkForUpdate(
                        userInitiated = true,
                        upToDateMessage = upToDateMsg,
                        onImmediateReady = { info ->
                            playUpdateController.launchUpdateFlow(info, AppUpdateType.IMMEDIATE, appUpdateLauncher)
                        }
                    )
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::playUpdateController.isInitialized && ::appUpdateLauncher.isInitialized) {
            playUpdateController.resumeIfNeeded(appUpdateLauncher)
        }
    }

    override fun onDestroy() {
        if (::playUpdateController.isInitialized) {
            playUpdateController.stopObserving()
        }
        super.onDestroy()
    }
}

@Composable
private fun MyPosApplicationRoot(
    updateUiState: AppUpdateUiState = AppUpdateUiState.Idle,
    onStartAppUpdate: () -> Unit = {},
    onCompleteFlexibleUpdate: () -> Unit = {},
    onDismissAppUpdate: () -> Unit = {},
    onCheckForAppUpdates: (upToDateMessage: String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsRepo = remember(context) { PreferencesRepository(context) }
    val appPrefs by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(initialValue = AppPreferences())

    val strings = remember(appPrefs.language) { stringsFor(appPrefs.language) }
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    // Preview Auto-Login is STRICTLY gated to debug builds only and disabled in release builds.
    val isPreviewSession = BuildConfig.DEBUG && currentUser == null && appPrefs.previewSessionActive
    var sessionAlertMessage by remember { mutableStateOf<String?>(null) }

    // Enforce clean account isolation on Google Account switch and verify active Firebase token
    LaunchedEffect(currentUser?.uid) {
        val activeUser = currentUser ?: return@LaunchedEffect
        val lastUid = prefsRepo.getLastSignedInUid()
        if (lastUid.isNotBlank() && lastUid != activeUser.uid) {
            prefsRepo.clearAccountSensitiveData()
        }
        prefsRepo.setLastSignedInUid(activeUser.uid)
        val cm = CredentialManager.create(context)
        verifyActiveSession(
            user = activeUser,
            credentialManager = cm,
            scope = scope,
            onSessionInvalidated = { msg -> sessionAlertMessage = msg }
        )
    }

    MyPosTheme(
        darkTheme = appPrefs.darkTheme,
        isMyanmar = appPrefs.language == AppLanguage.MY
    ) {
        CompositionLocalProvider(LocalPosStrings provides strings) {
            Box(modifier = Modifier.fillMaxSize()) {
                val user = currentUser
                val deviceRole = appPrefs.dualPosConfig.deviceRole
                when {
                    // First-launch Device Role configuration on tablet/device
                    deviceRole == DeviceRole.UNSELECTED -> {
                        DeviceRoleSetupScreen(
                            language = appPrefs.language,
                            onToggleLanguage = {
                                val next = if (appPrefs.language == AppLanguage.MY) AppLanguage.EN else AppLanguage.MY
                                scope.launch { prefsRepo.setLanguage(next) }
                            },
                            onSelectRole = { chosenRole ->
                                scope.launch {
                                    prefsRepo.ensureDeviceId()
                                    prefsRepo.setDeviceRole(chosenRole)
                                }
                            }
                        )
                    }

                    // Device 2: Dedicated Customer Display Tablet (zero Owner POS/Inventory/Staff/Checkout access)
                    deviceRole == DeviceRole.CUSTOMER_DISPLAY && (user != null || isPreviewSession) -> {
                        val effectiveUid = user?.uid ?: LocalPreviewPosRepository.PREVIEW_UID
                        key("customer_display_${effectiveUid}_${isPreviewSession}") {
                            CustomerDisplayHost(
                                isPreviewMode = isPreviewSession && user == null,
                                language = appPrefs.language,
                                prefsRepo = prefsRepo,
                                onSignOut = {
                                    if (isPreviewSession && user == null) {
                                        scope.launch {
                                            withContext(NonCancellable) {
                                                prefsRepo.clearAccountSensitiveData()
                                                prefsRepo.setPreviewSessionActive(false)
                                            }
                                        }
                                    } else {
                                        val cm = CredentialManager.create(context)
                                        scope.launch {
                                            withContext(NonCancellable) {
                                                prefsRepo.clearAccountSensitiveData()
                                            }
                                            signOutUser(credentialManager = cm, scope = scope)
                                        }
                                    }
                                }
                            )
                        }
                    }

                    // Device 1: Owner POS Tablet (full retail POS + real-time Customer Display sync)
                    user != null -> {
                        // Scope UI composition and ViewModel strictly by authenticated Google UID
                        key(user.uid) {
                            AuthenticatedPosHost(
                                currentUserId = user.uid,
                                userDisplayName = user.displayName.orEmpty(),
                                userEmail = user.email.orEmpty(),
                                isPreviewMode = false,
                                language = appPrefs.language,
                                darkTheme = appPrefs.darkTheme,
                                prefsRepo = prefsRepo,
                                onLanguageSelected = { lang -> scope.launch { prefsRepo.setLanguage(lang) } },
                                onDarkThemeChanged = { dark -> scope.launch { prefsRepo.setDarkTheme(dark) } },
                                onSwitchToCustomerDisplayRole = {
                                    scope.launch { prefsRepo.setDeviceRole(DeviceRole.CUSTOMER_DISPLAY) }
                                },
                                onCheckForAppUpdates = { onCheckForAppUpdates(strings.appUpdateUpToDateMsg) },
                                onExitPreview = {}
                            )
                        }
                    }
                    isPreviewSession -> {
                        key(LocalPreviewPosRepository.PREVIEW_UID) {
                            AuthenticatedPosHost(
                                currentUserId = LocalPreviewPosRepository.PREVIEW_UID,
                                userDisplayName = LocalPreviewPosRepository.PREVIEW_DISPLAY_NAME,
                                userEmail = LocalPreviewPosRepository.PREVIEW_EMAIL,
                                isPreviewMode = true,
                                language = appPrefs.language,
                                darkTheme = appPrefs.darkTheme,
                                prefsRepo = prefsRepo,
                                onLanguageSelected = { lang -> scope.launch { prefsRepo.setLanguage(lang) } },
                                onDarkThemeChanged = { dark -> scope.launch { prefsRepo.setDarkTheme(dark) } },
                                onSwitchToCustomerDisplayRole = {
                                    scope.launch { prefsRepo.setDeviceRole(DeviceRole.CUSTOMER_DISPLAY) }
                                },
                                onCheckForAppUpdates = { onCheckForAppUpdates(strings.appUpdateUpToDateMsg) },
                                onExitPreview = { scope.launch { prefsRepo.setPreviewSessionActive(false) } }
                            )
                        }
                    }
                    else -> {
                        AuthScreen(
                            language = appPrefs.language,
                            onLanguageSelected = { lang -> scope.launch { prefsRepo.setLanguage(lang) } },
                            onAuthSuccess = { /* AuthStateListener reactively updates currentUser */ },
                            onEnterPreviewMode = if (BuildConfig.DEBUG) {
                                { scope.launch { prefsRepo.setPreviewSessionActive(true) } }
                            } else {
                                null
                            }
                        )
                    }
                }

                // Official Google Play In-App Updates UI overlays
                PlayAppUpdateOverlay(
                    updateUiState = updateUiState,
                    onStartUpdate = onStartAppUpdate,
                    onCompleteFlexibleUpdate = onCompleteFlexibleUpdate,
                    onDismiss = onDismissAppUpdate
                )

                if (!sessionAlertMessage.isNullOrBlank()) {
                    AlertDialog(
                        onDismissRequest = { sessionAlertMessage = null },
                        title = { Text("Google Session Expired") },
                        text = { Text(sessionAlertMessage!!) },
                        confirmButton = {
                            Button(onClick = { sessionAlertMessage = null }) {
                                Text("OK")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayAppUpdateOverlay(
    updateUiState: AppUpdateUiState,
    onStartUpdate: () -> Unit,
    onCompleteFlexibleUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalPosStrings.current
    when (updateUiState) {
        AppUpdateUiState.Idle -> Unit
        is AppUpdateUiState.UpdateAvailable -> {
            AlertDialog(
                onDismissRequest = { if (!updateUiState.isImmediate) onDismiss() },
                icon = {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text(strings.appUpdateAvailableTitle, fontWeight = FontWeight.Bold) },
                text = { Text(strings.appUpdateAvailableBody) },
                confirmButton = {
                    Button(
                        onClick = onStartUpdate,
                        modifier = Modifier.testTag("play_update_now_btn")
                    ) {
                        Text(strings.appUpdateNowBtn)
                    }
                },
                dismissButton = {
                    if (!updateUiState.isImmediate) {
                        TextButton(onClick = onDismiss) {
                            Text(strings.appUpdateLaterBtn)
                        }
                    }
                }
            )
        }
        is AppUpdateUiState.Downloading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(16.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("play_update_downloading_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.appUpdateDownloading,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        LinearProgressIndicator(
                            progress = { updateUiState.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        AppUpdateUiState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text(strings.appUpdateReadyTitle, fontWeight = FontWeight.Bold) },
                confirmButton = {
                    Button(
                        onClick = onCompleteFlexibleUpdate,
                        modifier = Modifier.testTag("play_update_restart_btn")
                    ) {
                        Text(strings.appUpdateRestartBtn)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(strings.appUpdateLaterBtn)
                    }
                }
            )
        }
        is AppUpdateUiState.InfoMessage -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(strings.appUpdateCheckSection, fontWeight = FontWeight.Bold) },
                text = { Text(updateUiState.message) },
                confirmButton = {
                    Button(onClick = onDismiss) {
                        Text(strings.done)
                    }
                }
            )
        }
    }
}

@Composable
private fun CustomerDisplayHost(
    isPreviewMode: Boolean,
    language: AppLanguage,
    prefsRepo: PreferencesRepository,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val customerViewModel: CustomerDisplayViewModel = viewModel(
        key = "customer_display_vm_$isPreviewMode",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val dualRepo = if (isPreviewMode && BuildConfig.DEBUG) {
                    InMemoryDualPosRepository.sharedPreviewInstance
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    FirestoreDualPosRepository(FirebaseFirestore.getInstance(databaseId))
                }
                val monitor = if (isPreviewMode && BuildConfig.DEBUG) {
                    StaticConnectivityMonitor(true)
                } else {
                    AndroidConnectivityMonitor(app)
                }
                CustomerDisplayViewModel(
                    dualPosRepository = dualRepo,
                    preferencesRepository = prefsRepo,
                    connectivityMonitor = monitor
                )
            }
        }
    )

    val uiState by customerViewModel.uiState.collectAsStateWithLifecycle()

    if (!uiState.config.hasActivePairing) {
        CustomerPairingScreen(
            uiState = uiState,
            language = language,
            onClaimCode = { code, deviceName ->
                customerViewModel.claimPairingCode(code, deviceName)
            },
            onDismissError = { customerViewModel.clearPairingError() },
            onSwitchToOwnerRole = { customerViewModel.switchRoleToOwnerPos() },
            onSignOut = onSignOut
        )
    } else {
        CustomerDisplayScreen(
            uiState = uiState,
            onRefreshConnection = { customerViewModel.refreshConnectivity() },
            onDisconnectLocally = { customerViewModel.disconnectLocally() },
            onSwitchToOwnerRole = { customerViewModel.switchRoleToOwnerPos() }
        )
    }
}

@Composable
private fun AuthenticatedPosHost(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    isPreviewMode: Boolean,
    language: AppLanguage,
    darkTheme: Boolean,
    prefsRepo: PreferencesRepository,
    onLanguageSelected: (AppLanguage) -> Unit,
    onDarkThemeChanged: (Boolean) -> Unit,
    onSwitchToCustomerDisplayRole: () -> Unit,
    onCheckForAppUpdates: () -> Unit,
    onExitPreview: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalPosStrings.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    // Keyed ViewModel factory: real Cloud Firestore for authenticated users, local persistent
    // preview repository ONLY when BuildConfig.DEBUG && isPreviewMode.
    val viewModel: PosViewModel = viewModel(
        key = "${currentUserId}_${isPreviewMode}",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val dataSource = if (isPreviewMode && BuildConfig.DEBUG) {
                    LocalPreviewPosRepository.create(app)
                } else {
                    PosRepository(FirebaseFirestore.getInstance(databaseId))
                }
                val dualPosRepo = if (isPreviewMode && BuildConfig.DEBUG) {
                    InMemoryDualPosRepository.sharedPreviewInstance
                } else {
                    FirestoreDualPosRepository(FirebaseFirestore.getInstance(databaseId))
                }
                val connectivityMonitor = if (isPreviewMode && BuildConfig.DEBUG) {
                    StaticConnectivityMonitor(true)
                } else {
                    AndroidConnectivityMonitor(app)
                }
                PosViewModel(
                    repository = dataSource,
                    currentUserId = currentUserId,
                    currentUserDisplayName = userDisplayName,
                    currentUserEmail = userEmail,
                    isPreviewMode = isPreviewMode && BuildConfig.DEBUG,
                    offlineQueue = OfflinePendingPaymentQueue.create(app),
                    offlineConfirmationStore = RoomOfflineMmQrConfirmationStore.create(app),
                    connectivityMonitor = connectivityMonitor,
                    scheduleBackgroundSync = {
                        if (!isPreviewMode) {
                            OfflineMmQrSyncWorker.enqueue(app)
                            DualPosSessionSyncWorker.enqueue(app)
                        }
                    },
                    dualPosRepository = dualPosRepo,
                    preferencesRepository = prefsRepo
                )
            }
        }
    )

    val profileUi by viewModel.userProfileState.collectAsStateWithLifecycle()
    val businessUi by viewModel.businessState.collectAsStateWithLifecycle()
    val branchesUi by viewModel.branchesState.collectAsStateWithLifecycle()
    val membersUi by viewModel.membersState.collectAsStateWithLifecycle()
    val invitesUi by viewModel.invitesState.collectAsStateWithLifecycle()
    val productsUi by viewModel.productsState.collectAsStateWithLifecycle()
    val salesUi by viewModel.salesState.collectAsStateWithLifecycle()
    val movementsUi by viewModel.stockMovementsState.collectAsStateWithLifecycle()
    val paymentSettingsUi by viewModel.paymentSettingsState.collectAsStateWithLifecycle()
    val paymentTransactionsUi by viewModel.paymentTransactionsState.collectAsStateWithLifecycle()
    val suppliersUi by viewModel.suppliersState.collectAsStateWithLifecycle()
    val purchasesUi by viewModel.purchasesState.collectAsStateWithLifecycle()
    val expensesUi by viewModel.expensesState.collectAsStateWithLifecycle()
    val analyticsFilter by viewModel.analyticsFilter.collectAsStateWithLifecycle()
    val analyticsReport by viewModel.analyticsReport.collectAsStateWithLifecycle()
    val activeBranch by viewModel.activeBranch.collectAsStateWithLifecycle()
    val role by viewModel.currentRole.collectAsStateWithLifecycle()
    val canConfirmMmQr by viewModel.canConfirmMmQr.collectAsStateWithLifecycle()
    val canManagePaymentSettings by viewModel.canManagePaymentSettings.collectAsStateWithLifecycle()
    val activeBranchMmQrSettings by viewModel.activeBranchMmQrSettings.collectAsStateWithLifecycle()
    val pendingMmQrTransactions by viewModel.pendingMmQrTransactions.collectAsStateWithLifecycle()
    val activeMmQrPayment by viewModel.activeMmQrPayment.collectAsStateWithLifecycle()
    val qrUploadProgress by viewModel.qrUploadProgress.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val firebaseConnectionState by viewModel.firebaseConnectionState.collectAsStateWithLifecycle()
    val confirmingTransactionId by viewModel.confirmingTransactionId.collectAsStateWithLifecycle()
    val isSyncingOfflineConfirmations by viewModel.isSyncingOfflineConfirmations.collectAsStateWithLifecycle()
    val pendingOfflineConfirmDialogTx by viewModel.pendingOfflineConfirmDialogTx.collectAsStateWithLifecycle()
    val metrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val checkoutTotals by viewModel.checkoutTotals.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()
    val localDualPosConfig by viewModel.localDualPosConfig.collectAsStateWithLifecycle()
    val dualPosSession by viewModel.dualPosSession.collectAsStateWithLifecycle()
    val activePairingToken by viewModel.activePairingToken.collectAsStateWithLifecycle()
    val customerDisplaySettings by viewModel.customerDisplaySettings.collectAsStateWithLifecycle()
    val dualPosDiagnostics by viewModel.dualPosConnectionDiagnostics.collectAsStateWithLifecycle()
    val isUploadingBrandAsset by viewModel.isUploadingBrandAsset.collectAsStateWithLifecycle()

    // Keep Owner POS tablet awake during business shifts when Always-On Mode is enabled
    AlwaysOnDisplayEffect(
        enabled = localDualPosConfig.alwaysOnEnabled,
        brightnessOverride = localDualPosConfig.screenBrightness
    )

    // Refresh live ConnectivityManager & Firebase states whenever app returns from background
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val onSignOut: () -> Unit = {
        if (isPreviewMode) {
            scope.launch {
                withContext(NonCancellable) {
                    viewModel.clearCart()
                    prefsRepo.clearAccountSensitiveData()
                }
                onExitPreview()
            }
        } else {
            scope.launch {
                withContext(NonCancellable) {
                    viewModel.clearCart()
                    prefsRepo.clearAccountSensitiveData()
                }
                signOutUser(credentialManager = credentialManager, scope = scope)
            }
        }
    }

    when (val pState = profileUi) {
        UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return
        }
        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = pState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onSignOut) {
                        Text(if (isPreviewMode) strings.exitPreviewSession else strings.signOut)
                    }
                }
            }
            return
        }
        is UiState.Success -> {
            val profile = pState.data
            if (profile?.businessId.isNullOrBlank()) {
                BusinessSetupScreen(
                    defaultOwnerName = userDisplayName,
                    userEmail = userEmail,
                    isBusy = actionState.isBusy,
                    errorMessage = actionState.bannerMessage,
                    onCreateBusiness = { name, type, addr, phone, branch, owner, demo ->
                        viewModel.createBusiness(name, type, addr, phone, branch, owner, demo)
                    },
                    onJoinBusiness = { bizId, display ->
                        viewModel.joinBusiness(bizId, display)
                    },
                    onSignOut = onSignOut
                )
                return
            }
        }
    }

    // Authenticated (or debug preview) user WITH active business -> Main Responsive POS Shell
    val business = (businessUi as? UiState.Success)?.data
    val branches = (branchesUi as? UiState.Success)?.data.orEmpty()
    val members = (membersUi as? UiState.Success)?.data.orEmpty()
    val invites = (invitesUi as? UiState.Success)?.data.orEmpty()
    val products = (productsUi as? UiState.Success)?.data.orEmpty()
    val sales = (salesUi as? UiState.Success)?.data.orEmpty()
    val movements = (movementsUi as? UiState.Success)?.data.orEmpty()
    val paymentSettings = (paymentSettingsUi as? UiState.Success)?.data.orEmpty()
    val paymentTransactions = (paymentTransactionsUi as? UiState.Success)?.data.orEmpty()
    val suppliers = (suppliersUi as? UiState.Success)?.data.orEmpty()
    val purchases = (purchasesUi as? UiState.Success)?.data.orEmpty()
    val expenses = (expensesUi as? UiState.Success)?.data.orEmpty()
    val mmQrConfiguredCount = remember(paymentSettings) { paymentSettings.count { it.isUsable } }

    var currentTab by remember { mutableStateOf(PosTab.DASHBOARD) }
    var scannerMode by remember { mutableStateOf<ScannerMode?>(null) }
    var showMmQrSettingsScreen by remember { mutableStateOf(false) }
    var showDualTabletSettingsScreen by remember { mutableStateOf(false) }
    var showDeviceDisplayPinScreen by remember { mutableStateOf(false) }
    var showPendingMmQrScreen by remember { mutableStateOf(false) }
    var showAnalyticsCenterScreen by remember { mutableStateOf(false) }
    var showSafeExitDialog by remember { mutableStateOf(false) }
    var lastScanFeedback by remember { mutableStateOf<String?>(null) }
    var scannedMatchedProduct by remember { mutableStateOf<Product?>(null) }
    var scannedUnknownBarcode by remember { mutableStateOf<String?>(null) }
    var prefillNewProductBarcode by remember { mutableStateOf<String?>(null) }
    var formCapturedBarcode by remember { mutableStateOf<String?>(null) }
    var openAddProductDialogTrigger by remember { mutableStateOf(false) }

    // Zero-permission Android Storage Access Framework JSON Backup export launcher
    val backupDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBusinessBackupToUri(context, uri)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionState.bannerMessage) {
        val msg = actionState.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val noOverlayOpen = scannerMode == null &&
        activeMmQrPayment == null &&
        !showMmQrSettingsScreen &&
        !showDualTabletSettingsScreen &&
        !showDeviceDisplayPinScreen &&
        !showPendingMmQrScreen &&
        !showAnalyticsCenterScreen

    // BackHandler returns secondary tabs to Dashboard cleanly
    BackHandler(enabled = noOverlayOpen && currentTab != PosTab.DASHBOARD) {
        currentTab = PosTab.DASHBOARD
    }

    // Safe Exit protection ONLY when an active sale cart has items; when cart is empty,
    // Android Back exits normally without ever trapping the user.
    BackHandler(enabled = noOverlayOpen && currentTab == PosTab.DASHBOARD && cartItems.isNotEmpty()) {
        showSafeExitDialog = true
    }

    // Full-screen CameraX + ML Kit Barcode Scanner overlay
    if (scannerMode != null) {
        val activeMode = scannerMode!!
        BarcodeScannerScreen(
            mode = activeMode,
            cartItemCount = cartItems.sumOf { it.quantity }.toInt(),
            lastScanFeedback = lastScanFeedback,
            onBarcodeScanned = { code ->
                when (activeMode) {
                    ScannerMode.FILL_PRODUCT_BARCODE -> {
                        formCapturedBarcode = code
                        scannerMode = null
                    }
                    ScannerMode.POS_CART -> {
                        val matched = viewModel.findProductByBarcode(code)
                        if (matched != null) {
                            val added = viewModel.addProductToCart(matched)
                            lastScanFeedback = if (added) {
                                "${matched.name} (${formatMmk(matched.sellingPriceMmk)}) — ${strings.scannedAddedToCart}"
                            } else {
                                "${matched.name} — ${strings.insufficientStockMsg}"
                            }
                        } else {
                            scannerMode = null
                            scannedUnknownBarcode = code
                        }
                    }
                    ScannerMode.CATALOG_LOOKUP -> {
                        val matched = viewModel.findProductByBarcode(code)
                        scannerMode = null
                        if (matched != null) {
                            scannedMatchedProduct = matched
                        } else {
                            scannedUnknownBarcode = code
                        }
                    }
                    ScannerMode.PAIRING_QR -> {
                        scannerMode = null
                    }
                }
            },
            onClose = {
                scannerMode = null
                lastScanFeedback = null
            }
        )
        return
    }

    // Full-screen Futuristic Myanmar MM QR Payment Overlay
    if (activeMmQrPayment != null && business != null) {
        val tx = activeMmQrPayment!!
        Box(modifier = Modifier.fillMaxSize()) {
            MmQrPaymentScreen(
                business = business,
                transaction = tx,
                qrImageUrl = viewModel.resolveMmQrImageUrlForBranch(tx.branchId),
                canConfirmPayment = canConfirmMmQr,
                isBusy = actionState.isBusy,
                isOnline = isOnline,
                isSyncing = isSyncingOfflineConfirmations,
                onConfirmPayment = { target ->
                    viewModel.confirmMmQrPayment(target, strings.mmQrConfirmSuccessMsg)
                },
                onCancelPayment = { target ->
                    viewModel.cancelPendingMmQrPayment(
                        tx = target,
                        reason = "Cancelled at MM QR payment screen",
                        successMsg = strings.pendingMmQrCancelSuccessMsg
                    )
                },
                onRetrySync = {
                    viewModel.retryOfflineConfirmationSync(
                        successMsg = strings.syncSuccessBanner,
                        failedMsg = strings.syncFailedBanner
                    )
                },
                onReturnToCheckout = { viewModel.dismissMmQrScreen() }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
            pendingOfflineConfirmDialogTx?.let { offlineTx ->
                OfflineMmQrConfirmationDialog(
                    tx = offlineTx,
                    isBusy = actionState.isBusy,
                    isInternetAvailable = isOnline,
                    firebaseConnectionState = firebaseConnectionState,
                    onApproveOfflineSave = {
                        viewModel.confirmMmQrPaymentOfflineApproved(
                            tx = offlineTx,
                            offlineSavedMsg = strings.mmQrOfflineSavedBanner
                        )
                    },
                    onDismiss = { viewModel.dismissOfflineConfirmDialog() }
                )
            }
        }
        return
    }

    // Full-screen Dual Tablet POS & Customer Display Settings Overlay
    if (showDualTabletSettingsScreen && business != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            DualTabletSettingsScreen(
                business = business,
                branches = branches,
                activeBranch = activeBranch,
                language = language,
                localConfig = localDualPosConfig,
                liveSession = dualPosSession,
                activePairingToken = activePairingToken,
                displaySettings = customerDisplaySettings,
                connectionDiagnostics = dualPosDiagnostics,
                isBusy = actionState.isBusy,
                isUploadingBrandAsset = isUploadingBrandAsset,
                onClose = { showDualTabletSettingsScreen = false },
                onSelectBranch = { viewModel.selectBranch(it) },
                onSetDualTabletEnabled = { viewModel.setDualTabletEnabled(it) },
                onSetDeviceName = { viewModel.setLocalDeviceName(it) },
                onGeneratePairingCode = { viewModel.generateCustomerPairingToken() },
                onUnpairCustomerDisplay = { viewModel.unpairCustomerDisplay() },
                onRefreshConnection = { viewModel.reconnectFirebase(successMsg = "Connection refreshed.") },
                onUploadWallpaper = { uri ->
                    viewModel.uploadCustomerDisplayAsset(context, uri, DisplayBrandAssetType.WALLPAPER)
                },
                onRemoveWallpaper = { viewModel.removeCustomerDisplayAsset(DisplayBrandAssetType.WALLPAPER) },
                onUploadLogo = { uri ->
                    viewModel.uploadCustomerDisplayAsset(context, uri, DisplayBrandAssetType.LOGO)
                },
                onRemoveLogo = { viewModel.removeCustomerDisplayAsset(DisplayBrandAssetType.LOGO) },
                onSaveDisplaySettings = { settings -> viewModel.saveCustomerDisplaySettings(settings) },
                onSetAlwaysOnEnabled = { viewModel.setAlwaysOnEnabled(it) },
                onSetOperatingHours = { enabled, startH, endH -> viewModel.setOperatingHours(enabled, startH, endH) },
                onSetScreenBrightness = { viewModel.setScreenBrightness(it) },
                onSetReturnToIdleDelay = { viewModel.setReturnToIdleDelaySec(it) },
                onSetCustomerIdleTimeout = { viewModel.setCustomerIdleTimeoutSec(it) },
                onOpenDeviceDisplayPinSettings = {
                    showDualTabletSettingsScreen = false
                    showDeviceDisplayPinScreen = true
                },
                onSwitchToCustomerDisplayRole = {
                    showDualTabletSettingsScreen = false
                    onSwitchToCustomerDisplayRole()
                }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        return
    }

    // Full-screen Settings -> Device & Display -> App Pin / Unpin Overlay (Works 100% Offline)
    if (showDeviceDisplayPinScreen) {
        Box(modifier = Modifier.fillMaxSize()) {
            DeviceDisplayPinScreen(
                language = language,
                localConfig = localDualPosConfig,
                canManageOwnerSecurity = role == UserRole.OWNER || role == UserRole.MANAGER,
                onSetAlwaysOnEnabled = { viewModel.setAlwaysOnEnabled(it) },
                onSaveOwnerPin = { viewModel.saveOwnerPin(it) },
                onClearOwnerPin = { viewModel.clearOwnerPin() },
                onRequestSafeExit = {
                    showDeviceDisplayPinScreen = false
                    showSafeExitDialog = true
                },
                onClose = { showDeviceDisplayPinScreen = false }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        return
    }

    // Full-screen Merchant MM QR Image Settings Overlay
    if (showMmQrSettingsScreen && business != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            MmQrSettingsScreen(
                business = business,
                branches = branches,
                activeBranch = activeBranch,
                paymentSettings = paymentSettings,
                canManagePaymentSettings = canManagePaymentSettings,
                isBusy = actionState.isBusy,
                uploadProgress = qrUploadProgress,
                onUploadQrImage = { branchId, uri, prevUrl, prevStoragePath ->
                    viewModel.uploadMerchantMmQr(
                        context = context,
                        branchId = branchId,
                        imageUri = uri,
                        previousUrl = prevUrl,
                        previousStoragePath = prevStoragePath,
                        successMsg = strings.mmQrUploadSuccessMsg
                    )
                },
                onRemoveQrImage = { branchId, currentUrl, currentStoragePath ->
                    viewModel.removeMerchantMmQr(
                        context = context,
                        branchId = branchId,
                        currentUrl = currentUrl,
                        currentStoragePath = currentStoragePath,
                        successMsg = strings.mmQrRemovedSuccessMsg
                    )
                },
                onBack = { showMmQrSettingsScreen = false }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        return
    }

    // Full-screen Business Intelligence, Purchases, Expenses & Report Export Center
    if (showAnalyticsCenterScreen && business != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnalyticsCenterScreen(
                business = business,
                branches = branches,
                products = products,
                suppliers = suppliers,
                purchases = purchases,
                expenses = expenses,
                role = role,
                language = language,
                filter = analyticsFilter,
                report = analyticsReport,
                onUpdateFilter = { transform -> viewModel.updateAnalyticsFilter(transform) },
                onRecordPurchase = { supId, supName, inv, items, paid, notes ->
                    viewModel.recordPurchase(
                        supplierId = supId,
                        supplierName = supName,
                        invoiceNumber = inv,
                        items = items,
                        paidAmountMmk = paid,
                        notes = notes,
                        successMsg = strings.savedSuccess
                    )
                },
                onSettlePurchasePayment = { purchaseId, amount ->
                    viewModel.settlePurchasePayment(purchaseId, amount, strings.savedSuccess)
                },
                onAddSupplier = { name, contact, phone, email, addr, notes ->
                    viewModel.saveSupplier(null, name, contact, phone, email, addr, notes, strings.savedSuccess)
                },
                onAddExpense = { cat, title, amount, method, notes ->
                    viewModel.saveOperatingExpense(null, cat, title, amount, method, notes, strings.savedSuccess)
                },
                onDeleteExpense = { expenseId ->
                    viewModel.deleteOperatingExpense(expenseId, strings.savedSuccess)
                },
                onStatusMessage = { msg, _ ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
                onClose = { showAnalyticsCenterScreen = false }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        return
    }

    // Full-screen Pending MM QR Payments Overlay
    if (showPendingMmQrScreen && business != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            PendingMmQrPaymentsScreen(
                business = business,
                transactions = paymentTransactions,
                canConfirmPayment = canConfirmMmQr,
                isBusy = actionState.isBusy,
                isOnline = isOnline,
                isSyncing = isSyncingOfflineConfirmations,
                firebaseConnectionState = firebaseConnectionState,
                confirmingTransactionId = confirmingTransactionId,
                onOpenQrDisplay = { tx ->
                    viewModel.openPendingMmQrScreen(tx)
                },
                onConfirmPayment = { tx ->
                    viewModel.confirmMmQrPayment(tx, strings.mmQrConfirmSuccessMsg)
                },
                onCancelPayment = { tx ->
                    viewModel.cancelPendingMmQrPayment(
                        tx = tx,
                        reason = "Cancelled from Pending MM QR list",
                        successMsg = strings.pendingMmQrCancelSuccessMsg
                    )
                },
                onSyncOffline = {
                    viewModel.retryOfflineConfirmationSync(
                        successMsg = strings.syncSuccessBanner,
                        failedMsg = strings.syncFailedBanner
                    )
                },
                onReconnectFirebase = {
                    viewModel.reconnectFirebase(successMsg = strings.syncSuccessBanner)
                },
                onBack = { showPendingMmQrScreen = false }
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
            pendingOfflineConfirmDialogTx?.let { offlineTx ->
                OfflineMmQrConfirmationDialog(
                    tx = offlineTx,
                    isBusy = actionState.isBusy,
                    isInternetAvailable = isOnline,
                    firebaseConnectionState = firebaseConnectionState,
                    onApproveOfflineSave = {
                        viewModel.confirmMmQrPaymentOfflineApproved(
                            tx = offlineTx,
                            offlineSavedMsg = strings.mmQrOfflineSavedBanner
                        )
                    },
                    onDismiss = { viewModel.dismissOfflineConfirmDialog() }
                )
            }
        }
        if (actionState.completedReceipt != null) {
            DigitalReceiptDialog(
                business = business,
                branch = activeBranch,
                sale = actionState.completedReceipt!!,
                onDismiss = { viewModel.dismissCompletedReceipt() }
            )
        }
        return
    }

    data class NavDestination(
        val tab: PosTab,
        val label: String,
        val selectedIcon: ImageVector,
        val unselectedIcon: ImageVector
    )

    val destinations = listOf(
        NavDestination(PosTab.DASHBOARD, strings.navDashboard, Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
        NavDestination(PosTab.POS, strings.navPos, Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale),
        NavDestination(PosTab.PRODUCTS, strings.navProducts, Icons.Filled.ShoppingBag, Icons.Outlined.ShoppingBag),
        NavDestination(PosTab.INVENTORY, strings.navInventory, Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
        NavDestination(PosTab.SALES, strings.navHistory, Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
        NavDestination(PosTab.SETTINGS, strings.navSettings, Icons.Filled.Settings, Icons.Outlined.Settings)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 840.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                if (isPreviewMode && BuildConfig.DEBUG) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preview_mode_top_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Preview,
                                    contentDescription = strings.previewModeBanner,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${strings.previewModeBanner} • $userEmail",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = onExitPreview,
                                modifier = Modifier.testTag("exit_preview_banner_btn")
                            ) {
                                Text(
                                    text = strings.exitPreviewSession,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        destinations.forEach { dest ->
                            val selected = currentTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = dest.tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            Image(
                                painter = painterResource(id = R.drawable.img_launcher_pos_clean),
                                contentDescription = strings.appName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .padding(top = 12.dp, bottom = 8.dp)
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .testTag("rail_brand_logo")
                            )
                        }
                    ) {
                        Spacer(Modifier.height(4.dp))
                        destinations.forEach { dest ->
                            val selected = currentTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = dest.tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${dest.tab.name.lowercase()}")
                            )
                        }
                        NavigationRailItem(
                            selected = showAnalyticsCenterScreen,
                            onClick = { showAnalyticsCenterScreen = true },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Analytics,
                                    contentDescription = "Analytics"
                                )
                            },
                            label = { Text("BI", maxLines = 1) },
                            modifier = Modifier.testTag("rail_analytics")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        PosTab.DASHBOARD -> {
                            val alertProducts = remember(products) {
                                products
                                    .filterNot { it.archived }
                                    .filter { it.isOutOfStock || it.isLowStock }
                                    .sortedBy { it.stockQuantity }
                            }
                            DashboardScreen(
                                business = business,
                                branches = branches,
                                activeBranch = activeBranch,
                                role = role,
                                metrics = metrics,
                                alertProducts = alertProducts,
                                language = language,
                                darkTheme = darkTheme,
                                onSelectBranch = { viewModel.selectBranch(it) },
                                onToggleLanguage = {
                                    val next = if (language == AppLanguage.MY) AppLanguage.EN else AppLanguage.MY
                                    onLanguageSelected(next)
                                },
                                onToggleTheme = { onDarkThemeChanged(!darkTheme) },
                                onOpenPos = { currentTab = PosTab.POS },
                                onOpenScanner = {
                                    lastScanFeedback = null
                                    scannerMode = ScannerMode.POS_CART
                                    currentTab = PosTab.POS
                                },
                                onOpenAddProduct = {
                                    openAddProductDialogTrigger = true
                                    currentTab = PosTab.PRODUCTS
                                },
                                onOpenInventory = { currentTab = PosTab.INVENTORY },
                                onOpenPendingMmQr = { showPendingMmQrScreen = true },
                                analyticsSummary = analyticsReport.summary,
                                onOpenAnalyticsCenter = { showAnalyticsCenterScreen = true }
                            )
                        }

                        PosTab.POS -> {
                            PosCheckoutScreen(
                                business = business,
                                activeBranch = activeBranch,
                                products = products,
                                cartItems = cartItems,
                                checkoutTotals = checkoutTotals,
                                isBusy = actionState.isBusy,
                                completedReceipt = null,
                                mmQrConfigured = activeBranchMmQrSettings?.isUsable == true,
                                pendingMmQrCount = pendingMmQrTransactions.size,
                                isDualTabletEnabled = localDualPosConfig.dualTabletEnabled || dualPosSession?.isPaired == true,
                                dualPosConnectionStatus = dualPosDiagnostics.status,
                                dualPosDisplayStage = dualPosSession?.parsedDisplayStage,
                                dualPosActiveTransactionId = dualPosSession?.activeTransactionId.orEmpty(),
                                onAddProduct = { viewModel.addProductToCart(it) },
                                onUpdateQuantity = { p, q -> viewModel.updateCartQuantity(p, q) },
                                onUpdateItemPrice = { p, price -> viewModel.updateCartItemPrice(p, price) },
                                onRemoveFromCart = { viewModel.removeFromCart(it) },
                                onDiscountChanged = { viewModel.setDiscountMmk(it) },
                                onClearCart = { viewModel.clearCart() },
                                onOpenScanner = {
                                    lastScanFeedback = null
                                    scannerMode = ScannerMode.POS_CART
                                },
                                onInitiateMmQrPayment = {
                                    viewModel.initiateMmQrCheckout(offlineQueuedMsg = strings.mmQrOfflineQueuedMsg)
                                },
                                onOpenPendingMmQr = { showPendingMmQrScreen = true },
                                onOpenDualTabletSettings = { showDualTabletSettingsScreen = true },
                                onPaymentSelectionPreviewChanged = { isOpen, method ->
                                    viewModel.setPaymentSelectionPreview(isOpen, method)
                                },
                                onCompleteSale = { method, tendered, splitCash, splitBank, ref ->
                                    viewModel.completeCheckout(
                                        paymentMethod = method,
                                        cashReceivedMmk = tendered,
                                        splitCashMmk = splitCash,
                                        splitBankQrMmk = splitBank,
                                        paymentReference = ref
                                    )
                                },
                                onDismissReceipt = { viewModel.dismissCompletedReceipt() }
                            )
                        }

                        PosTab.PRODUCTS -> {
                            ProductsScreen(
                                products = products,
                                role = role,
                                isBusy = actionState.isBusy,
                                prefillBarcodeForNewProduct = prefillNewProductBarcode,
                                externalScannedBarcodeForForm = formCapturedBarcode,
                                openAddImmediately = openAddProductDialogTrigger,
                                onConsumePrefill = {
                                    prefillNewProductBarcode = null
                                    openAddProductDialogTrigger = false
                                },
                                onConsumeFormBarcode = {
                                    formCapturedBarcode = null
                                },
                                onOpenCatalogScanner = {
                                    lastScanFeedback = null
                                    scannerMode = ScannerMode.CATALOG_LOOKUP
                                },
                                onOpenBarcodeCaptureForForm = {
                                    lastScanFeedback = null
                                    scannerMode = ScannerMode.FILL_PRODUCT_BARCODE
                                },
                                onSaveProduct = { existing, name, sku, barcode, cat, unit, variants, imgUri, buy, sell, stock, minAlert, onDone ->
                                    viewModel.saveProduct(
                                        existingProduct = existing,
                                        name = name,
                                        sku = sku,
                                        barcode = barcode,
                                        category = cat,
                                        unit = unit,
                                        variants = variants,
                                        imageUri = imgUri,
                                        purchasePriceMmk = buy,
                                        sellingPriceMmk = sell,
                                        stockQuantity = stock,
                                        minStockAlert = minAlert,
                                        successMsg = strings.savedSuccess,
                                        onDone = onDone
                                    )
                                },
                                onArchiveProduct = { prod, arch ->
                                    viewModel.setProductArchived(prod, arch, strings.savedSuccess)
                                },
                                onDeleteProduct = { prod ->
                                    viewModel.deleteProduct(prod, strings.savedSuccess)
                                }
                            )
                        }

                        PosTab.INVENTORY -> {
                            InventoryScreen(
                                products = products,
                                movements = movements,
                                role = role,
                                isBusy = actionState.isBusy,
                                onRestockOrAdjust = { prod, type, qty, note ->
                                    viewModel.restockOrAdjustStock(prod, type, qty, note, strings.savedSuccess)
                                }
                            )
                        }

                        PosTab.SALES -> {
                            SalesHistoryScreen(
                                business = business,
                                activeBranch = activeBranch,
                                sales = sales,
                                role = role,
                                isBusy = actionState.isBusy,
                                metrics = metrics,
                                onOpenPendingMmQr = { showPendingMmQrScreen = true },
                                onRefundSale = { sale, returnedMap, reason ->
                                    viewModel.refundSale(sale, returnedMap, reason, strings.savedSuccess)
                                }
                            )
                        }

                        PosTab.SETTINGS -> {
                            BusinessSettingsScreen(
                                business = business,
                                branches = branches,
                                members = members,
                                invites = invites,
                                role = role,
                                language = language,
                                darkTheme = darkTheme,
                                isBusy = actionState.isBusy,
                                isPreviewMode = isPreviewMode && BuildConfig.DEBUG,
                                userEmail = userEmail,
                                currentUserUid = currentUserId,
                                alwaysOnEnabled = localDualPosConfig.alwaysOnEnabled,
                                hasOwnerPin = localDualPosConfig.hasOwnerPin,
                                onLanguageSelected = onLanguageSelected,
                                onDarkThemeChanged = onDarkThemeChanged,
                                onUpdateBusiness = { name, type, addr, phone, owner, taxPct, svcPct ->
                                    viewModel.updateBusinessProfile(
                                        name = name,
                                        businessType = type,
                                        address = addr,
                                        phone = phone,
                                        ownerName = owner,
                                        taxRatePercent = taxPct,
                                        serviceChargePercent = svcPct,
                                        successMsg = strings.savedSuccess
                                    )
                                },
                                onAddBranch = { name, addr, phone ->
                                    viewModel.addBranch(name, addr, phone, strings.savedSuccess)
                                },
                                onInviteEmployee = { email ->
                                    viewModel.inviteEmployee(email, strings.savedSuccess)
                                },
                                mmQrConfiguredCount = mmQrConfiguredCount,
                                activeBranchMmQrConfigured = activeBranchMmQrSettings?.isUsable == true,
                                onOpenMmQrSettings = { showMmQrSettingsScreen = true },
                                dualTabletEnabled = localDualPosConfig.dualTabletEnabled,
                                dualTabletPairedName = dualPosSession?.customerDeviceName.orEmpty(),
                                dualPosConnectionStatus = dualPosDiagnostics.status,
                                onOpenDualTabletSettings = { showDualTabletSettingsScreen = true },
                                onOpenDeviceDisplayPinSettings = { showDeviceDisplayPinScreen = true },
                                onExportBusinessBackup = {
                                    backupDocumentLauncher.launch(viewModel.buildBusinessBackupFileName())
                                },
                                onRequestSafeExit = { showSafeExitDialog = true },
                                onCheckForAppUpdates = onCheckForAppUpdates,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }

    // Barcode Lookup: Product Matched Dialog
    if (scannedMatchedProduct != null) {
        val prod = scannedMatchedProduct!!
        AlertDialog(
            onDismissRequest = { scannedMatchedProduct = null },
            title = { Text(strings.productFoundTitle) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProductThumbnail(prod.imageUri, prod.name, size = 60.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(prod.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = formatMmk(prod.sellingPriceMmk),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.secondary
                        )
                        StockStatusBadge(product = prod)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addProductToCart(prod)
                        scannedMatchedProduct = null
                        currentTab = PosTab.POS
                    },
                    enabled = !prod.isOutOfStock && !prod.archived
                ) {
                    Text(strings.addToCart)
                }
            },
            dismissButton = {
                TextButton(onClick = { scannedMatchedProduct = null }) {
                    Text(strings.done)
                }
            }
        )
    }

    // Barcode Lookup: Product Not Found -> Open Add Product with barcode auto-filled
    if (scannedUnknownBarcode != null) {
        val code = scannedUnknownBarcode!!
        AlertDialog(
            onDismissRequest = { scannedUnknownBarcode = null },
            title = { Text(strings.barcodeNotFoundPrompt) },
            text = {
                Text(
                    text = "${strings.barcodeLabel}: $code",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily)
                )
            },
            confirmButton = {
                if (role == UserRole.OWNER) {
                    Button(
                        onClick = {
                            prefillNewProductBarcode = code
                            scannedUnknownBarcode = null
                            currentTab = PosTab.PRODUCTS
                        },
                        modifier = Modifier.testTag("unknown_barcode_add_product_btn")
                    ) {
                        Text(strings.addNewWithBarcode)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { scannedUnknownBarcode = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Offline owner confirmation dialog fallback if triggered from main shell
    pendingOfflineConfirmDialogTx?.let { offlineTx ->
        OfflineMmQrConfirmationDialog(
            tx = offlineTx,
            isBusy = actionState.isBusy,
            isInternetAvailable = isOnline,
            firebaseConnectionState = firebaseConnectionState,
            onApproveOfflineSave = {
                viewModel.confirmMmQrPaymentOfflineApproved(
                    tx = offlineTx,
                    offlineSavedMsg = strings.mmQrOfflineSavedBanner
                )
            },
            onDismiss = { viewModel.dismissOfflineConfirmDialog() }
        )
    }

    // Completed Sale Digital Receipt Dialog (applies to both Cash & confirmed MM QR payments)
    if (actionState.completedReceipt != null) {
        DigitalReceiptDialog(
            business = business,
            branch = activeBranch,
            sale = actionState.completedReceipt!!,
            onDismiss = { viewModel.dismissCompletedReceipt() }
        )
    }

    // Safe Exit Confirmation Dialog — preserves unfinished cart and never deletes pending sales/payments
    if (showSafeExitDialog) {
        val activeCartCount = cartItems.sumOf { it.quantity }
        AlertDialog(
            onDismissRequest = { showSafeExitDialog = false },
            title = {
                Text(
                    text = if (activeCartCount > 0L) {
                        "Exit My POS? (Active Sale Saved)"
                    } else {
                        "Exit My POS?"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (activeCartCount > 0L) {
                        "You have $activeCartCount item(s) in your active cart. Exiting will save your unfinished cart automatically and preserve all pending MM QR payments and sales history."
                    } else {
                        "All synced sales, pending MM QR payments, and store settings remain safely saved. Normal Android screen timeout will be restored."
                    },
                    modifier = Modifier.testTag("safe_exit_confirm_dialog")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            withContext(NonCancellable) {
                                viewModel.persistDraftCartNow()
                            }
                            showSafeExitDialog = false
                            context.findActivity()?.finish()
                        }
                    },
                    modifier = Modifier.testTag("safe_exit_confirm_btn")
                ) {
                    Text(if (activeCartCount > 0L) "Save Cart & Exit" else "Exit My POS")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSafeExitDialog = false },
                    modifier = Modifier.testTag("safe_exit_cancel_btn")
                ) {
                    Text("Keep Working")
                }
            }
        )
    }
}

@Composable
internal fun OfflineMmQrConfirmationDialog(
    tx: PaymentTransaction,
    isBusy: Boolean,
    isInternetAvailable: Boolean = false,
    firebaseConnectionState: FirebaseConnectionState = FirebaseConnectionState.FIREBASE_CONNECTED,
    onApproveOfflineSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalPosStrings.current
    val dialogBody = if (isInternetAvailable && firebaseConnectionState == FirebaseConnectionState.FIREBASE_DISCONNECTED) {
        strings.mmQrFirebaseOfflineDialogMessage
    } else {
        strings.mmQrOfflineConfirmDialogMessage
    }
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = strings.mmQrOfflineConfirmDialogTitle,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = dialogBody,
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = formatMmk(tx.amountMMK),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${tx.branchName.ifBlank { "Main Branch" }} • #${tx.id.takeLast(8)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = strings.waitingForSyncDisclaimer,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onApproveOfflineSave,
                enabled = !isBusy,
                modifier = Modifier.testTag("offline_confirm_save_btn")
            ) {
                Text(strings.mmQrOfflineConfirmSaveBtn, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
                modifier = Modifier.testTag("offline_confirm_cancel_btn")
            ) {
                Text(strings.cancel)
            }
        }
    )
}
