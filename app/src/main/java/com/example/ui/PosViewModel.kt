package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.analytics.AnalyticsDatePreset
import com.example.analytics.AnalyticsFilter
import com.example.analytics.BusinessAnalyticsEngine
import com.example.analytics.BusinessAnalyticsReport
import com.example.data.AuditLogEntry
import com.example.data.Branch
import com.example.data.Business
import com.example.data.BusinessBackupExporter
import com.example.data.BusinessMember
import com.example.data.BusinessPaymentSettings
import com.example.data.CartItem
import com.example.data.CheckoutTotals
import com.example.data.CustomerRecord
import com.example.data.DailySalesPoint
import com.example.data.DuplicateBarcodeException
import com.example.data.ExpenseCategory
import com.example.data.InsufficientStockException
import com.example.data.MmQrImageStorage
import com.example.data.MmQrNotConfiguredException
import com.example.data.OfflinePendingPaymentQueue
import com.example.data.OperatingExpense
import com.example.data.PaymentMethod
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.data.PosDataSource
import com.example.data.PosPricingCalculator
import com.example.data.Product
import com.example.data.Purchase
import com.example.data.PurchaseItem
import com.example.data.Sale
import com.example.data.SaleItem
import com.example.data.SaleStatus
import com.example.data.StaffInvite
import com.example.data.StockMovement
import com.example.data.StockMovementType
import com.example.data.Supplier
import com.example.data.UiState
import com.example.data.UnauthorizedPaymentActionException
import com.example.data.UserProfile
import com.example.data.UserRole
import com.example.data.local.InMemoryOfflineMmQrConfirmationStore
import com.example.data.local.OfflineMmQrConfirmationStore
import com.example.data.local.PaymentTransactionSnapshotCodec
import com.example.data.PreferencesRepository
import com.example.dualpos.CustomerCartLine
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.CustomerDisplayStage
import com.example.dualpos.CustomerDisplayState
import com.example.dualpos.DisplayBrandAssetType
import com.example.dualpos.DualPosConnectionDiagnostics
import com.example.dualpos.DualPosConnectionEvaluator
import com.example.dualpos.DualPosDataSource
import com.example.dualpos.DualPosEventType
import com.example.dualpos.DualPosImageUploader
import com.example.dualpos.DualPosRealtimeEvent
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.PairingCodeGenerator
import com.example.dualpos.PairingStatus
import com.example.dualpos.PairingTokenRecord
import com.example.dualpos.PosDisplaySession
import com.example.sync.ConnectivityMonitor
import com.example.sync.FirebaseConnectionState
import com.example.sync.InternetConnectionState
import com.example.sync.LiveAuthorizationCheck
import com.example.sync.NetworkStatusSnapshot
import com.example.sync.OfflineMmQrConfirmationSyncEngine
import com.example.sync.StaticConnectivityMonitor
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class DashboardMetrics(
    val todaySalesMmk: Long = 0L,
    val todayTransactions: Int = 0,
    val todayCashSalesMmk: Long = 0L,
    val todayCashCount: Int = 0,
    val todayMmQrSalesMmk: Long = 0L,
    val todayMmQrCount: Int = 0,
    val pendingMmQrCount: Int = 0,
    val pendingMmQrMmk: Long = 0L,
    val waitingForSyncCount: Int = 0,
    val waitingForSyncMmk: Long = 0L,
    val cancelledPaymentsCount: Int = 0,
    val cancelledPaymentsMmk: Long = 0L,
    val todayRefundsCount: Int = 0,
    val todayRefundsMmk: Long = 0L,
    val totalUnitsInStock: Long = 0L,
    val totalProductsCount: Int = 0,
    val lowStockCount: Int = 0,
    val outOfStockCount: Int = 0,
    val dailySummary: List<DailySalesPoint> = emptyList()
)

data class PosActionState(
    val isBusy: Boolean = false,
    val bannerMessage: String? = null,
    val isError: Boolean = false,
    val completedReceipt: Sale? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class PosViewModel(
    private val repository: PosDataSource,
    val currentUserId: String,
    val currentUserDisplayName: String,
    val currentUserEmail: String,
    val isPreviewMode: Boolean = false,
    private val offlineQueue: OfflinePendingPaymentQueue = OfflinePendingPaymentQueue(),
    private val offlineConfirmationStore: OfflineMmQrConfirmationStore = InMemoryOfflineMmQrConfirmationStore(),
    private val connectivityMonitor: ConnectivityMonitor = StaticConnectivityMonitor(true),
    private val scheduleBackgroundSync: () -> Unit = {},
    private val dualPosRepository: DualPosDataSource? = null,
    private val preferencesRepository: PreferencesRepository? = null
) : ViewModel() {

    private val confirmationSyncEngine = OfflineMmQrConfirmationSyncEngine(
        repository = repository,
        store = offlineConfirmationStore,
        offlinePendingQueue = offlineQueue
    )

    val networkStatus: StateFlow<NetworkStatusSnapshot> = connectivityMonitor.networkStatus
    val isOnline: StateFlow<Boolean> = connectivityMonitor.isOnline

    private val _firebaseConnectionState = MutableStateFlow(FirebaseConnectionState.FIREBASE_CONNECTED)
    val firebaseConnectionState: StateFlow<FirebaseConnectionState> = _firebaseConnectionState.asStateFlow()

    private val _confirmingTransactionId = MutableStateFlow<String?>(null)
    val confirmingTransactionId: StateFlow<String?> = _confirmingTransactionId.asStateFlow()

    private val _isSyncingOfflineConfirmations = MutableStateFlow(false)
    val isSyncingOfflineConfirmations: StateFlow<Boolean> = _isSyncingOfflineConfirmations.asStateFlow()

    private val _pendingOfflineConfirmDialogTx = MutableStateFlow<PaymentTransaction?>(null)
    val pendingOfflineConfirmDialogTx: StateFlow<PaymentTransaction?> = _pendingOfflineConfirmDialogTx.asStateFlow()

    // --- DUAL-TABLET OWNER POS & CUSTOMER DISPLAY SYNC STATE ---
    private val _localDualPosConfig = MutableStateFlow(LocalDualPosConfig())
    val localDualPosConfig: StateFlow<LocalDualPosConfig> = _localDualPosConfig.asStateFlow()

    private val _dualPosSession = MutableStateFlow<PosDisplaySession?>(null)
    val dualPosSession: StateFlow<PosDisplaySession?> = _dualPosSession.asStateFlow()

    private val _activePairingToken = MutableStateFlow<PairingTokenRecord?>(null)
    val activePairingToken: StateFlow<PairingTokenRecord?> = _activePairingToken.asStateFlow()

    private val _customerDisplaySettings = MutableStateFlow<CustomerDisplaySettings?>(null)
    val customerDisplaySettings: StateFlow<CustomerDisplaySettings?> = _customerDisplaySettings.asStateFlow()

    private val _isUploadingBrandAsset = MutableStateFlow(false)
    val isUploadingBrandAsset: StateFlow<Boolean> = _isUploadingBrandAsset.asStateFlow()

    private val _dualPosStreamError = MutableStateFlow<String?>(null)
    private val _isPaymentDialogOpen = MutableStateFlow(false)
    private val _previewPaymentMethod = MutableStateFlow<PaymentMethod?>(null)
    private val _displayCompletedBanner = MutableStateFlow<Pair<String, Long>?>(null)
    private val _dualPosTransientEvent = MutableStateFlow<Pair<DualPosEventType, String>?>(null)

    private var dualPosEventSeq: Long = 0L
    private var dualPosSessionObserverJob: Job? = null
    private var dualPosSettingsObserverJob: Job? = null
    private var dualPosHeartbeatJob: Job? = null
    private var dualPosIdleResetJob: Job? = null
    private var observedOwnerSessionKey: String? = null
    private var observedOwnerSettingsKey: String? = null

    init {
        if (!isPreviewMode) {
            viewModelScope.launch {
                Firebase.auth.currentUser?.let { user ->
                    repository.ensureUserProfile(user)
                }
            }
        }
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.preferencesFlow.collect { prefs ->
                    _localDualPosConfig.value = prefs.dualPosConfig
                }
            }
        }
    }

    private var draftCartRestoredForBizId: String? = null

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .toUiStateFlow("Failed to load user profile")

    private val activeBusinessIdFlow: Flow<String?> = userProfileState
        .map { state -> (state as? UiState.Success)?.data?.businessId?.takeIf { it.isNotBlank() } }
        .distinctUntilChanged()

    val businessState: StateFlow<UiState<Business?>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(null) else repository.observeBusiness(bizId)
        }
        .toUiStateFlow("Failed to load business")

    val branchesState: StateFlow<UiState<List<Branch>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeBranches(bizId)
        }
        .toUiStateFlow("Failed to load branches")

    val membersState: StateFlow<UiState<List<BusinessMember>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeMembers(bizId)
        }
        .toUiStateFlow("Failed to load staff")

    val invitesState: StateFlow<UiState<List<StaffInvite>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeInvites(bizId)
        }
        .toUiStateFlow("Failed to load invites")

    val productsState: StateFlow<UiState<List<Product>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeProducts(bizId)
        }
        .toUiStateFlow("Failed to load products")

    val salesState: StateFlow<UiState<List<Sale>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeSales(bizId)
        }
        .toUiStateFlow("Failed to load sales")

    val stockMovementsState: StateFlow<UiState<List<StockMovement>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeStockMovements(bizId)
        }
        .toUiStateFlow("Failed to load stock movements")

    val paymentSettingsState: StateFlow<UiState<List<BusinessPaymentSettings>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observePaymentSettings(bizId)
        }
        .toUiStateFlow("Failed to load payment settings")

    val suppliersState: StateFlow<UiState<List<Supplier>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeSuppliers(bizId)
        }
        .toUiStateFlow("Failed to load suppliers")

    val purchasesState: StateFlow<UiState<List<Purchase>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observePurchases(bizId)
        }
        .toUiStateFlow("Failed to load purchases")

    val expensesState: StateFlow<UiState<List<OperatingExpense>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeExpenses(bizId)
        }
        .toUiStateFlow("Failed to load expenses")

    val customersState: StateFlow<UiState<List<CustomerRecord>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeCustomers(bizId)
        }
        .toUiStateFlow("Failed to load customers")

    val auditLogsState: StateFlow<UiState<List<AuditLogEntry>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) flowOf(emptyList()) else repository.observeAuditLogs(bizId)
        }
        .toUiStateFlow("Failed to load audit logs")

    val paymentTransactionsState: StateFlow<UiState<List<PaymentTransaction>>> = activeBusinessIdFlow
        .flatMapLatest { bizId ->
            if (bizId == null) {
                flowOf(emptyList())
            } else {
                combine(
                    repository.observePaymentTransactions(bizId),
                    offlineQueue.observeQueuedForBusiness(bizId),
                    offlineConfirmationStore.observeForBusiness(bizId)
                ) { remoteList, offlineList, localConfirmations ->
                    val remoteKeys = remoteList.flatMap { listOf(it.id, it.idempotencyKey) }.toSet()
                    val unsyncedOffline = offlineList.filterNot {
                        it.id in remoteKeys || it.idempotencyKey in remoteKeys
                    }

                    val activeLocalConfirmByTxId = localConfirmations
                        .filter {
                            it.syncStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC.name ||
                                it.syncStatus == PaymentTransactionStatus.SYNC_FAILED.name
                        }
                        .associateBy { it.transactionId }

                    val mergedBase = (remoteList + unsyncedOffline).map { tx ->
                        val localConfirm = activeLocalConfirmByTxId[tx.id]
                        // Overlay local confirmation state ONLY while remote tx is still pending confirmation.
                        // Once the server marks COMPLETED/CANCELLED/EXPIRED, server truth wins!
                        if (localConfirm != null && tx.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION) {
                            tx.copy(
                                status = localConfirm.syncStatus,
                                confirmedBy = localConfirm.confirmingUserId,
                                confirmedByName = localConfirm.confirmingUserName,
                                localSyncError = localConfirm.lastError,
                                localConfirmedAtMillis = localConfirm.confirmedAtMillis,
                                localRetryCount = localConfirm.retryCount
                            )
                        } else {
                            tx
                        }
                    }

                    val mergedIds = mergedBase.map { it.id }.toSet()
                    val roomOnlyTransactions = activeLocalConfirmByTxId.values
                        .filter { it.transactionId !in mergedIds }
                        .mapNotNull { record ->
                            val decoded = PaymentTransactionSnapshotCodec.decode(record.pendingTransactionJson)
                            val base = decoded ?: PaymentTransaction(
                                id = record.transactionId,
                                businessId = record.businessId,
                                branchId = record.branchId,
                                branchName = record.branchName,
                                paymentMethod = PaymentMethod.MM_QR.name,
                                amountMMK = record.amountMmk,
                                idempotencyKey = record.idempotencyKey,
                                createdAt = Timestamp(Date(record.confirmedAtMillis)),
                                updatedAt = Timestamp(Date(record.confirmedAtMillis)),
                                isLocalOfflinePending = true
                            )
                            base.copy(
                                status = record.syncStatus,
                                confirmedBy = record.confirmingUserId,
                                confirmedByName = record.confirmingUserName,
                                localSyncError = record.lastError,
                                localConfirmedAtMillis = record.confirmedAtMillis,
                                localRetryCount = record.retryCount
                            )
                        }

                    (mergedBase + roomOnlyTransactions).sortedByDescending {
                        it.createdAt?.toDate()?.time ?: 0L
                    }
                }
            }
        }
        .toUiStateFlow("Failed to load payment transactions")

    private data class AnalyticsDataBundle(
        val sales: List<Sale>,
        val purchases: List<Purchase>,
        val expenses: List<OperatingExpense>,
        val products: List<Product>,
        val movements: List<StockMovement>
    )

    private val _analyticsFilter = MutableStateFlow(AnalyticsFilter(datePreset = AnalyticsDatePreset.LAST_30_DAYS))
    val analyticsFilter: StateFlow<AnalyticsFilter> = _analyticsFilter.asStateFlow()

    val analyticsReport: StateFlow<BusinessAnalyticsReport> = combine(
        combine(salesState, purchasesState, expensesState, productsState, stockMovementsState) { s, p, e, pr, mv ->
            AnalyticsDataBundle(
                sales = (s as? UiState.Success)?.data.orEmpty(),
                purchases = (p as? UiState.Success)?.data.orEmpty(),
                expenses = (e as? UiState.Success)?.data.orEmpty(),
                products = (pr as? UiState.Success)?.data.orEmpty(),
                movements = (mv as? UiState.Success)?.data.orEmpty()
            )
        },
        paymentTransactionsState,
        branchesState,
        suppliersState,
        _analyticsFilter
    ) { bundle, payTxUi, branchesUi, suppliersUi, filter ->
        BusinessAnalyticsEngine.compute(
            products = bundle.products,
            sales = bundle.sales,
            purchases = bundle.purchases,
            expenses = bundle.expenses,
            stockMovements = bundle.movements,
            paymentTransactions = (payTxUi as? UiState.Success)?.data.orEmpty(),
            branches = (branchesUi as? UiState.Success)?.data.orEmpty(),
            suppliers = (suppliersUi as? UiState.Success)?.data.orEmpty(),
            filter = filter
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = BusinessAnalyticsEngine.compute(
            products = emptyList(),
            sales = emptyList(),
            purchases = emptyList(),
            expenses = emptyList(),
            stockMovements = emptyList(),
            paymentTransactions = emptyList(),
            branches = emptyList(),
            suppliers = emptyList(),
            filter = AnalyticsFilter(datePreset = AnalyticsDatePreset.LAST_30_DAYS)
        )
    )

    private val _selectedBranchId = MutableStateFlow<String?>(null)
    val activeBranch: StateFlow<Branch?> = combine(
        branchesState,
        _selectedBranchId,
        userProfileState
    ) { branchesUi, manualId, profileUi ->
        val list = (branchesUi as? UiState.Success)?.data.orEmpty()
        val preferredId = manualId ?: (profileUi as? UiState.Success)?.data?.branchId
        list.firstOrNull { it.id == preferredId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val currentMember: StateFlow<BusinessMember?> = membersState
        .map { state ->
            (state as? UiState.Success)?.data?.firstOrNull { it.userId == currentUserId }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val currentRole: StateFlow<UserRole> = combine(
        currentMember,
        userProfileState,
        businessState
    ) { member, profileUi, bizUi ->
        val biz = (bizUi as? UiState.Success)?.data
        when {
            biz != null && biz.ownerId == currentUserId -> UserRole.OWNER
            member != null -> member.parsedRole
            else -> (profileUi as? UiState.Success)?.data?.parsedRole ?: UserRole.EMPLOYEE
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserRole.EMPLOYEE)

    val canConfirmMmQr: StateFlow<Boolean> = combine(
        currentMember,
        currentRole,
        businessState
    ) { member, role, bizUi ->
        val biz = (bizUi as? UiState.Success)?.data
        (biz != null && biz.ownerId == currentUserId) ||
            (member?.hasMmQrConfirmPermission ?: (role == UserRole.OWNER || role == UserRole.MANAGER))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val canManagePaymentSettings: StateFlow<Boolean> = combine(
        currentMember,
        currentRole,
        businessState
    ) { member, role, bizUi ->
        val biz = (bizUi as? UiState.Success)?.data
        (biz != null && biz.ownerId == currentUserId) ||
            (member?.hasPaymentSettingsPermission ?: (role == UserRole.OWNER))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val activeBranchMmQrSettings: StateFlow<BusinessPaymentSettings?> = combine(
        paymentSettingsState,
        activeBranch
    ) { settingsUi, branch ->
        val list = (settingsUi as? UiState.Success)?.data.orEmpty()
        val branchId = branch?.id
        list.firstOrNull { branchId != null && it.branchId == branchId && it.isUsable }
            ?: list.firstOrNull { it.branchId == "default" && it.isUsable }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val pendingMmQrTransactions: StateFlow<List<PaymentTransaction>> = paymentTransactionsState
        .map { ui ->
            (ui as? UiState.Success)?.data.orEmpty().filter {
                it.parsedPaymentMethod.isMmQr &&
                    it.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val waitingForSyncTransactions: StateFlow<List<PaymentTransaction>> = paymentTransactionsState
        .map { ui ->
            (ui as? UiState.Success)?.data.orEmpty().filter {
                it.parsedPaymentMethod.isMmQr && it.isWaitingForConfirmationSync
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val dashboardMetrics: StateFlow<DashboardMetrics> = combine(
        productsState,
        salesState,
        paymentTransactionsState
    ) { productsUi, salesUi, paymentTxUi ->
        val activeProducts = (productsUi as? UiState.Success)?.data.orEmpty().filterNot { it.archived }
        val sales = (salesUi as? UiState.Success)?.data.orEmpty()
        val paymentTxs = (paymentTxUi as? UiState.Success)?.data.orEmpty()
        computeDashboardMetrics(activeProducts, sales, paymentTxs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DashboardMetrics())

    init {
        // Automatic synchronization & Firebase reconnection whenever validated internet returns
        viewModelScope.launch {
            combine(businessState, isOnline) { bizUi, online ->
                val biz = (bizUi as? UiState.Success)?.data
                if (biz != null && online) biz else null
            }.distinctUntilChanged().collect { biz ->
                if (biz != null) {
                    val connCheck = repository.ensureFirebaseConnected(biz.id)
                    if (connCheck.isSuccess) {
                        _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED
                        offlineQueue.syncWith(biz.id) { pendingTx ->
                            repository.syncPendingMmQrPayment(biz, pendingTx)
                        }
                        val waiting = offlineConfirmationStore.getWaitingForBusiness(biz.id)
                        if (waiting.any { !it.isPermanentFailure }) {
                            syncQueuedOfflineConfirmations(
                                business = biz,
                                includeManualRetry = false,
                                syncSuccessMsg = null,
                                syncFailedMsg = null
                            )
                        }
                    } else if (OfflineMmQrConfirmationSyncEngine.isLikelyNetworkError(connCheck.exceptionOrNull())) {
                        _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_DISCONNECTED
                    }
                }
            }
        }
    }

    /**
     * Re-evaluates real Android ConnectivityManager state on foreground resume so stale offline
     * banners clear immediately and any waiting confirmations sync automatically.
     */
    fun onAppResumed() {
        val snapshot = connectivityMonitor.refresh()
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        if (!snapshot.isInternetAvailable) return

        viewModelScope.launch {
            val connCheck = repository.ensureFirebaseConnected(biz.id)
            if (connCheck.isSuccess) {
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED
                offlineQueue.syncWith(biz.id) { pendingTx ->
                    repository.syncPendingMmQrPayment(biz, pendingTx)
                }
                val waiting = offlineConfirmationStore.getWaitingForBusiness(biz.id)
                if (waiting.any { !it.isPermanentFailure }) {
                    syncQueuedOfflineConfirmations(
                        business = biz,
                        includeManualRetry = false,
                        syncSuccessMsg = null,
                        syncFailedMsg = null
                    )
                }
            } else if (OfflineMmQrConfirmationSyncEngine.isLikelyNetworkError(connCheck.exceptionOrNull())) {
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_DISCONNECTED
            }
        }
    }

    fun reconnectFirebase(successMsg: String? = null) {
        val snapshot = connectivityMonitor.refresh()
        if (!snapshot.isInternetAvailable) {
            postMessage("No active validated internet connection detected on this device.", isError = true)
            return
        }
        val biz = (businessState.value as? UiState.Success)?.data
        viewModelScope.launch {
            _firebaseConnectionState.value = FirebaseConnectionState.SYNCING
            val check = repository.ensureFirebaseConnected(biz?.id)
            if (check.isSuccess) {
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED
                if (biz != null) {
                    offlineQueue.syncWith(biz.id) { pendingTx ->
                        repository.syncPendingMmQrPayment(biz, pendingTx)
                    }
                    val waiting = offlineConfirmationStore.getWaitingForBusiness(biz.id)
                    if (waiting.isNotEmpty()) {
                        syncQueuedOfflineConfirmations(
                            business = biz,
                            includeManualRetry = true,
                            syncSuccessMsg = successMsg,
                            syncFailedMsg = null
                        )
                    } else if (!successMsg.isNullOrBlank()) {
                        postMessage(successMsg, isError = false)
                    }
                } else if (!successMsg.isNullOrBlank()) {
                    postMessage(successMsg, isError = false)
                }
            } else {
                val err = check.exceptionOrNull()
                _firebaseConnectionState.value = if (OfflineMmQrConfirmationSyncEngine.isLikelyNetworkError(err)) {
                    FirebaseConnectionState.FIREBASE_DISCONNECTED
                } else {
                    FirebaseConnectionState.SYNC_FAILED
                }
                postMessage(formatActualError(err, "Unable to reach Firebase server"), isError = true)
            }
        }
    }

    // --- ACTIVE MM QR PAYMENT SCREEN & UPLOAD STATE ---
    private val _activeMmQrTransactionId = MutableStateFlow<String?>(null)
    private val _activeMmQrFallback = MutableStateFlow<PaymentTransaction?>(null)

    val activeMmQrPayment: StateFlow<PaymentTransaction?> = combine(
        _activeMmQrTransactionId,
        _activeMmQrFallback,
        paymentTransactionsState
    ) { activeId, fallback, txUi ->
        if (activeId == null) return@combine null
        val list = (txUi as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == activeId } ?: fallback
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    private val _qrUploadProgress = MutableStateFlow<Float?>(null)
    val qrUploadProgress: StateFlow<Float?> = _qrUploadProgress.asStateFlow()

    // --- SHOPPING CART & IDEMPOTENT CHECKOUT STATE ---
    private val _cartQuantities = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _cartPriceOverrides = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _discountMmk = MutableStateFlow(0L)
    val discountMmk: StateFlow<Long> = _discountMmk.asStateFlow()

    init {
        // Restore any unfinished cart preserved during a prior Safe Exit for this exact Google Account & Business
        if (preferencesRepository != null) {
            viewModelScope.launch {
                businessState.collect { bizUi ->
                    val biz = (bizUi as? UiState.Success)?.data ?: return@collect
                    if (draftCartRestoredForBizId == biz.id) return@collect
                    draftCartRestoredForBizId = biz.id
                    if (_cartQuantities.value.isEmpty()) {
                        val saved = preferencesRepository.loadDraftCart(currentUserId, biz.id)
                        if (saved != null && saved.quantities.isNotEmpty()) {
                            _cartQuantities.value = saved.quantities
                            _cartPriceOverrides.value = saved.priceOverrides
                            _discountMmk.value = saved.discountMmk
                        }
                    }
                }
            }
        }
    }

    // Stable per-checkout attempt ID prevents duplicate stock deductions on retry!
    private var pendingCheckoutSaleId: String = newSaleId()

    val cartItems: StateFlow<List<CartItem>> = combine(
        _cartQuantities,
        _cartPriceOverrides,
        productsState
    ) { qtyMap, priceOverrides, productsUi ->
        val products = (productsUi as? UiState.Success)?.data.orEmpty().associateBy { it.id }
        qtyMap.entries.mapNotNull { (productId, qty) ->
            val prod = products[productId] ?: return@mapNotNull null
            if (qty <= 0L || prod.archived || prod.stockQuantity <= 0L) {
                null
            } else {
                val effectiveProduct = priceOverrides[productId]?.let { overridePrice ->
                    prod.copy(sellingPriceMmk = overridePrice)
                } ?: prod
                CartItem(product = effectiveProduct, quantity = qty.coerceAtMost(prod.stockQuantity))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val checkoutTotals: StateFlow<CheckoutTotals> = combine(
        cartItems,
        _discountMmk,
        businessState
    ) { items, disc, bizUi ->
        val biz = (bizUi as? UiState.Success)?.data
        val subtotal = items.sumOf { it.lineTotalMmk }
        PosPricingCalculator.calculateTotals(
            subtotalMmk = subtotal,
            discountMmk = disc,
            taxRatePercent = biz?.taxRatePercent ?: 0L,
            serviceChargePercent = biz?.serviceChargePercent ?: 0L
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000L),
        CheckoutTotals(0L, 0L, 0L, 0L, 0L, 0L)
    )

    private val _actionState = MutableStateFlow(PosActionState())
    val actionState: StateFlow<PosActionState> = _actionState.asStateFlow()

    fun selectBranch(branchId: String) {
        _selectedBranchId.value = branchId
    }

    fun clearBanner() {
        _actionState.update { it.copy(bannerMessage = null, isError = false) }
    }

    fun dismissCompletedReceipt() {
        _actionState.update { it.copy(completedReceipt = null) }
        // Immediately return Customer Display to Idle Wallpaper when cashier dismisses receipt
        if (_displayCompletedBanner.value != null) {
            dualPosIdleResetJob?.cancel()
            _displayCompletedBanner.value = null
            publishCurrentDisplaySnapshot()
        }
    }

    fun openPendingMmQrScreen(tx: PaymentTransaction) {
        _activeMmQrFallback.value = tx
        _activeMmQrTransactionId.value = tx.id
        publishCurrentDisplaySnapshot()
    }

    fun dismissMmQrScreen() {
        _activeMmQrTransactionId.value = null
        _activeMmQrFallback.value = null
        publishCurrentDisplaySnapshot()
    }

    // --- CART OPERATIONS ---

    fun addProductToCart(product: Product): Boolean {
        if (product.archived) {
            postMessage("${product.name} — Archived", isError = true)
            return false
        }
        if (product.stockQuantity <= 0L) {
            postMessage("${product.name} — Out of stock (0)", isError = true)
            return false
        }
        val currentQty = _cartQuantities.value[product.id] ?: 0L
        if (currentQty + 1L > product.stockQuantity) {
            postMessage("${product.name} — Max available stock: ${product.stockQuantity}", isError = true)
            return false
        }
        if (_displayCompletedBanner.value != null) {
            dualPosIdleResetJob?.cancel()
            _displayCompletedBanner.value = null
        }
        _cartQuantities.update { map ->
            map + (product.id to (currentQty + 1L))
        }
        pendingCheckoutSaleId = newSaleId()
        return true
    }

    fun updateCartQuantity(product: Product, newQuantity: Long) {
        if (newQuantity <= 0L) {
            removeFromCart(product.id)
            return
        }
        if (newQuantity > product.stockQuantity) {
            postMessage("${product.name} — Max available stock: ${product.stockQuantity}", isError = true)
            return
        }
        _cartQuantities.update { it + (product.id to newQuantity) }
        pendingCheckoutSaleId = newSaleId()
    }

    fun updateCartItemPrice(product: Product, newUnitPriceMmk: Long) {
        if (newUnitPriceMmk < 0L || newUnitPriceMmk > 1_000_000_000L) {
            postMessage("Unit price must be between 0 and 1,000,000,000 MMK.", isError = true)
            return
        }
        if (_cartQuantities.value[product.id] == null) return
        _cartPriceOverrides.update { it + (product.id to newUnitPriceMmk) }
        pendingCheckoutSaleId = newSaleId()
    }

    fun removeFromCart(productId: String) {
        _cartQuantities.update { it - productId }
        _cartPriceOverrides.update { it - productId }
        pendingCheckoutSaleId = newSaleId()
    }

    fun setDiscountMmk(amount: Long) {
        _discountMmk.value = amount.coerceAtLeast(0L)
        pendingCheckoutSaleId = newSaleId()
    }

    fun clearCart() {
        _cartQuantities.value = emptyMap()
        _cartPriceOverrides.value = emptyMap()
        _discountMmk.value = 0L
        _isPaymentDialogOpen.value = false
        _previewPaymentMethod.value = null
        pendingCheckoutSaleId = newSaleId()
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.clearDraftCart()
            }
        }
    }

    /**
     * Persists any unfinished cart locally (scoped strictly to currentUserId + businessId) before
     * a Safe Exit so the cashier never loses an active sale or pending records.
     */
    suspend fun persistDraftCartNow() {
        val prefs = preferencesRepository ?: return
        val bizId = (businessState.value as? UiState.Success)?.data?.id.orEmpty()
        if (bizId.isBlank()) return
        val quantities = _cartQuantities.value
        if (quantities.isEmpty()) {
            prefs.clearDraftCart()
        } else {
            prefs.saveDraftCart(
                uid = currentUserId,
                businessId = bizId,
                quantities = quantities,
                priceOverrides = _cartPriceOverrides.value,
                discountMmk = _discountMmk.value
            )
        }
    }

    fun saveOwnerPin(pin: String) {
        viewModelScope.launch {
            val ok = preferencesRepository?.setOwnerPin(pin) ?: false
            if (ok) {
                postMessage("Owner PIN configured securely.", isError = false)
            } else {
                postMessage("Owner PIN must be 4 to 6 numeric digits.", isError = true)
            }
        }
    }

    fun clearOwnerPin() {
        viewModelScope.launch {
            preferencesRepository?.clearOwnerPin()
            postMessage("Owner PIN removed.", isError = false)
        }
    }

    fun buildBusinessBackupFileName(): String {
        val bizName = (businessState.value as? UiState.Success)?.data?.name.orEmpty()
        return BusinessBackupExporter.buildBackupFileName(bizName)
    }

    fun exportBusinessBackupToUri(context: Context, uri: Uri) {
        val biz = (businessState.value as? UiState.Success)?.data
        if (biz == null) {
            postMessage("Business data is still loading. Please try again.", isError = true)
            return
        }
        val branches = (branchesState.value as? UiState.Success)?.data.orEmpty()
        val products = (productsState.value as? UiState.Success)?.data.orEmpty()
        val sales = (salesState.value as? UiState.Success)?.data.orEmpty()
        val movements = (stockMovementsState.value as? UiState.Success)?.data.orEmpty()
        val paymentTxs = (paymentTransactionsState.value as? UiState.Success)?.data.orEmpty()

        viewModelScope.launch {
            setBusy(true)
            val json = BusinessBackupExporter.buildBackupJson(
                ownerUid = currentUserId,
                ownerEmail = currentUserEmail,
                ownerDisplayName = currentUserDisplayName,
                business = biz,
                branches = branches,
                products = products,
                sales = sales,
                stockMovements = movements,
                paymentTransactions = paymentTxs
            )
            BusinessBackupExporter.writeBackupToUri(context, uri, json)
                .onSuccess { byteCount ->
                    val kb = ((byteCount + 1023) / 1024).coerceAtLeast(1)
                    postMessage(
                        "Business backup exported (${products.size} products, ${sales.size} sales, ${kb} KB).",
                        isError = false
                    )
                }
                .onFailure { err ->
                    postMessage(err.localizedMessage ?: "Failed to export business backup.", isError = true)
                }
            setBusy(false)
        }
    }

    fun findProductByBarcode(barcode: String): Product? {
        val normalized = barcode.trim()
        if (normalized.isBlank()) return null
        val products = (productsState.value as? UiState.Success)?.data.orEmpty().filterNot { it.archived }
        return products.firstOrNull {
            it.barcode.equals(normalized, ignoreCase = true) ||
                it.sku.equals(normalized, ignoreCase = true)
        }
    }

    // --- BUSINESS SETUP & SETTINGS ACTIONS ---

    fun createBusiness(
        name: String,
        businessType: String,
        address: String,
        phone: String,
        mainBranchName: String,
        ownerName: String,
        preloadDemoMart: Boolean
    ) {
        viewModelScope.launch {
            setBusy(true)
            val result = repository.createBusinessWithSetup(
                businessName = name,
                businessType = businessType,
                address = address,
                phone = phone,
                mainBranchName = mainBranchName,
                ownerName = ownerName,
                preloadDemoMart = preloadDemoMart
            )
            result.onSuccess {
                postMessage(null, isError = false)
            }.onFailure { err ->
                postMessage(err.localizedMessage ?: "Failed to create business", isError = true)
            }
            setBusy(false)
        }
    }

    fun joinBusiness(businessId: String, displayName: String) {
        viewModelScope.launch {
            setBusy(true)
            val result = repository.joinBusinessAsEmployee(businessId, displayName)
            result.onSuccess {
                postMessage(null, isError = false)
            }.onFailure { err ->
                postMessage(err.localizedMessage ?: "Failed to join business", isError = true)
            }
            setBusy(false)
        }
    }

    fun updateBusinessProfile(
        name: String,
        businessType: String,
        address: String,
        phone: String,
        ownerName: String,
        taxRatePercent: Long,
        serviceChargePercent: Long,
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.updateBusinessProfile(
                businessId = biz.id,
                name = name,
                businessType = businessType,
                address = address,
                phone = phone,
                ownerName = ownerName,
                taxRatePercent = taxRatePercent,
                serviceChargePercent = serviceChargePercent
            )
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Update failed", isError = true) }
            setBusy(false)
        }
    }

    fun addBranch(name: String, address: String, phone: String, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.addBranch(biz, name, address, phone)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to add branch", isError = true) }
            setBusy(false)
        }
    }

    fun inviteEmployee(email: String, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.inviteEmployee(biz, branchId, email)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Invite failed", isError = true) }
            setBusy(false)
        }
    }

    // --- MERCHANT MM QR IMAGE SETTINGS ACTIONS ---

    fun uploadMerchantMmQr(
        context: Context,
        branchId: String,
        imageUri: Uri,
        previousUrl: String?,
        previousStoragePath: String? = null,
        successMsg: String,
        onDone: () -> Unit = {}
    ) {
        if (_actionState.value.isBusy) return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val role = currentRole.value
        val hasPerm = canManagePaymentSettings.value
        if (role != UserRole.OWNER && !hasPerm) {
            postMessage(
                "Only business owners or authorized managers can update MM QR settings.",
                isError = true
            )
            return
        }

        viewModelScope.launch {
            setBusy(true)
            _qrUploadProgress.value = 0.05f
            val uploaded = MmQrImageStorage.uploadMerchantQrImage(
                context = context,
                businessId = biz.id,
                branchId = branchId,
                ownerUid = currentUserId,
                uri = imageUri,
                isPreviewMode = isPreviewMode,
                onProgress = { pct -> _qrUploadProgress.value = pct }
            )

            uploaded.onFailure { err ->
                _qrUploadProgress.value = null
                setBusy(false)
                // Previous QR image in Firestore and Storage remains untouched on upload failure.
                postMessage(err.localizedMessage ?: "Failed to upload MM QR image", isError = true)
                return@launch
            }

            val uploadResult = uploaded.getOrThrow()
            repository.saveBusinessPaymentSettings(
                business = biz,
                branchId = branchId,
                mmQrImageUrl = uploadResult.imageUrl,
                mmQrConfigured = true,
                actorRole = role,
                hasPaymentSettingsPermission = hasPerm,
                mmQrStoragePath = uploadResult.storagePath,
                mmQrStorageBackend = uploadResult.backend.name
            ).onSuccess {
                // Only remove the previous QR asset AFTER the new QR reference is durably saved.
                if (previousUrl != uploadResult.imageUrl || previousStoragePath != uploadResult.storagePath) {
                    MmQrImageStorage.removeStoredQrImageBestEffort(
                        context = context,
                        imageUrl = previousUrl,
                        storagePath = previousStoragePath,
                        isPreviewMode = isPreviewMode
                    )
                }
                _qrUploadProgress.value = null
                setBusy(false)
                val banner = if (uploadResult.fallbackNote != null) {
                    "$successMsg (${uploadResult.fallbackNote})"
                } else {
                    successMsg
                }
                postMessage(banner, isError = false)
                onDone()
            }.onFailure { err ->
                // Clean up newly uploaded orphan object so previous QR remains active and storage stays tidy.
                MmQrImageStorage.removeStoredQrImageBestEffort(
                    context = context,
                    imageUrl = uploadResult.imageUrl,
                    storagePath = uploadResult.storagePath,
                    isPreviewMode = isPreviewMode
                )
                _qrUploadProgress.value = null
                setBusy(false)
                postMessage(err.localizedMessage ?: "Failed to save MM QR settings", isError = true)
            }
        }
    }

    fun removeMerchantMmQr(
        context: Context,
        branchId: String,
        currentUrl: String?,
        currentStoragePath: String? = null,
        successMsg: String
    ) {
        if (_actionState.value.isBusy) return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val role = currentRole.value
        val hasPerm = canManagePaymentSettings.value
        if (role != UserRole.OWNER && !hasPerm) {
            postMessage(
                "Only business owners or authorized managers can remove MM QR settings.",
                isError = true
            )
            return
        }
        viewModelScope.launch {
            setBusy(true)
            repository.saveBusinessPaymentSettings(
                business = biz,
                branchId = branchId,
                mmQrImageUrl = null,
                mmQrConfigured = false,
                actorRole = role,
                hasPaymentSettingsPermission = hasPerm,
                mmQrStoragePath = null
            ).onSuccess {
                MmQrImageStorage.removeStoredQrImageBestEffort(
                    context = context,
                    imageUrl = currentUrl,
                    storagePath = currentStoragePath,
                    isPreviewMode = isPreviewMode
                )
                postMessage(successMsg, isError = false)
            }.onFailure { err ->
                postMessage(err.localizedMessage ?: "Failed to remove MM QR image", isError = true)
            }
            setBusy(false)
        }
    }

    // --- PRODUCT & INVENTORY ACTIONS ---

    fun saveProduct(
        existingProduct: Product?,
        name: String,
        sku: String,
        barcode: String,
        category: String,
        unit: String,
        variants: List<String>,
        imageUri: String?,
        purchasePriceMmk: Long,
        sellingPriceMmk: Long,
        stockQuantity: Long,
        minStockAlert: Long,
        successMsg: String,
        onDone: () -> Unit
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id ?: "main"
        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName

        // Immediate local duplicate barcode guard
        val normalizedBarcode = barcode.trim()
        if (normalizedBarcode.isNotBlank()) {
            val existingList = (productsState.value as? UiState.Success)?.data.orEmpty()
            val duplicate = existingList.firstOrNull { p ->
                p.id != existingProduct?.id &&
                    !p.archived &&
                    p.barcode.equals(normalizedBarcode, ignoreCase = true)
            }
            if (duplicate != null) {
                postMessage(
                    "Duplicate barcode '$normalizedBarcode' is already used by ${duplicate.name}",
                    isError = true
                )
                return
            }
        }

        viewModelScope.launch {
            setBusy(true)
            repository.saveProduct(
                business = biz,
                branchId = branchId,
                existingProduct = existingProduct,
                name = name,
                sku = sku,
                barcode = normalizedBarcode,
                category = category,
                unit = unit,
                variants = variants,
                imageUri = imageUri,
                purchasePriceMmk = purchasePriceMmk,
                sellingPriceMmk = sellingPriceMmk,
                stockQuantity = stockQuantity,
                minStockAlert = minStockAlert,
                performedByName = actor
            ).onSuccess {
                postMessage(successMsg, isError = false)
                onDone()
            }.onFailure { err ->
                val message = when (err) {
                    is DuplicateBarcodeException ->
                        "Duplicate barcode '${err.barcode}' is already assigned to ${err.existingProductName}"
                    else -> err.localizedMessage ?: "Failed to save product"
                }
                postMessage(message, isError = true)
            }
            setBusy(false)
        }
    }

    fun setProductArchived(product: Product, archived: Boolean, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.setProductArchived(biz.id, product.id, archived)
                .onSuccess {
                    if (archived) removeFromCart(product.id)
                    postMessage(successMsg, isError = false)
                }
                .onFailure { postMessage(it.localizedMessage ?: "Archive update failed", isError = true) }
            setBusy(false)
        }
    }

    fun deleteProduct(product: Product, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.deleteProduct(biz.id, product.id)
                .onSuccess {
                    removeFromCart(product.id)
                    postMessage(successMsg, isError = false)
                }
                .onFailure { postMessage(it.localizedMessage ?: "Delete failed", isError = true) }
            setBusy(false)
        }
    }

    fun restockOrAdjustStock(
        product: Product,
        type: StockMovementType,
        quantityValue: Long,
        note: String,
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        viewModelScope.launch {
            setBusy(true)
            repository.updateStockTransaction(
                business = biz,
                product = product,
                type = type,
                targetOrDeltaQuantity = quantityValue,
                note = note,
                performedByName = actor
            ).onSuccess {
                postMessage(successMsg, isError = false)
            }.onFailure {
                postMessage(it.localizedMessage ?: "Stock update failed", isError = true)
            }
            setBusy(false)
        }
    }

    // --- BUSINESS INTELLIGENCE: ANALYTICS FILTER, PURCHASES, SUPPLIERS, EXPENSES, CUSTOMERS ---

    fun updateAnalyticsFilter(transform: (AnalyticsFilter) -> AnalyticsFilter) {
        _analyticsFilter.update(transform)
    }

    fun saveSupplier(
        existing: Supplier?,
        name: String,
        contactName: String,
        phone: String,
        email: String,
        address: String,
        notes: String,
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val combinedNote = listOfNotNull(
            contactName.trim().takeIf { it.isNotBlank() }?.let { "Contact: $it" },
            notes.trim().takeIf { it.isNotBlank() }
        ).joinToString(" • ")
        viewModelScope.launch {
            setBusy(true)
            repository.saveSupplier(biz, existing, name, phone, email, address, combinedNote)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to save supplier", isError = true) }
            setBusy(false)
        }
    }

    fun deleteSupplier(supplierId: String, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.deleteSupplier(biz.id, supplierId)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to delete supplier", isError = true) }
            setBusy(false)
        }
    }

    fun recordPurchase(
        supplierId: String?,
        supplierName: String,
        invoiceNumber: String,
        items: List<PurchaseItem>,
        paidAmountMmk: Long,
        notes: String,
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id ?: "main"
        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        viewModelScope.launch {
            setBusy(true)
            repository.recordPurchaseTransaction(
                business = biz,
                branchId = branchId,
                supplierId = supplierId.orEmpty(),
                supplierName = supplierName,
                invoiceNumber = invoiceNumber,
                items = items,
                paidAmountMmk = paidAmountMmk,
                note = notes,
                recordedByName = actor
            ).onSuccess {
                postMessage(successMsg, isError = false)
            }.onFailure {
                postMessage(it.localizedMessage ?: "Failed to record purchase", isError = true)
            }
            setBusy(false)
        }
    }

    fun settlePurchasePayment(purchaseId: String, additionalPaymentMmk: Long, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.settlePurchasePayment(biz, purchaseId, additionalPaymentMmk, "")
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to update supplier payment", isError = true) }
            setBusy(false)
        }
    }

    fun saveOperatingExpense(
        existing: OperatingExpense?,
        category: ExpenseCategory,
        title: String,
        amountMmk: Long,
        paymentMethod: PaymentMethod,
        notes: String,
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id ?: "main"
        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        viewModelScope.launch {
            setBusy(true)
            repository.saveOperatingExpense(
                business = biz,
                branchId = branchId,
                existing = existing,
                category = category,
                title = title,
                amountMmk = amountMmk,
                paymentMethod = paymentMethod,
                note = notes,
                incurredAtMs = existing?.incurredAtMs ?: System.currentTimeMillis(),
                recordedByName = actor
            ).onSuccess {
                postMessage(successMsg, isError = false)
            }.onFailure {
                postMessage(it.localizedMessage ?: "Failed to save expense", isError = true)
            }
            setBusy(false)
        }
    }

    fun deleteOperatingExpense(expenseId: String, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.deleteOperatingExpense(biz.id, expenseId)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to delete expense", isError = true) }
            setBusy(false)
        }
    }

    fun saveCustomer(
        existing: CustomerRecord?,
        name: String,
        phone: String,
        email: String,
        address: String = "",
        notes: String = "",
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.saveCustomer(biz, existing, name, phone, email, address, notes)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to save customer", isError = true) }
            setBusy(false)
        }
    }

    fun deleteCustomer(customerId: String, successMsg: String) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            repository.deleteCustomer(biz.id, customerId)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Failed to delete customer", isError = true) }
            setBusy(false)
        }
    }

    // --- ATOMIC CASH CHECKOUT ---

    fun completeCheckout(
        paymentMethod: PaymentMethod,
        cashReceivedMmk: Long,
        splitCashMmk: Long = 0L,
        splitBankQrMmk: Long = 0L,
        paymentReference: String?
    ) {
        if (_actionState.value.isBusy) return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id ?: "main"
        val items = cartItems.value
        if (items.isEmpty()) return

        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        val saleIdForThisAttempt = pendingCheckoutSaleId

        viewModelScope.launch {
            setBusy(true)
            val result = repository.completeSaleTransaction(
                business = biz,
                branchId = branchId,
                saleId = saleIdForThisAttempt,
                cartItems = items,
                discountMmk = _discountMmk.value,
                paymentMethod = paymentMethod,
                cashReceivedMmk = cashReceivedMmk,
                splitCashMmk = splitCashMmk,
                splitBankQrMmk = splitBankQrMmk,
                paymentReference = paymentReference,
                cashierName = actor
            )
            result.onSuccess { sale ->
                clearCart()
                triggerCustomerPaymentCompleted(sale.receiptNumber, sale.totalMmk)
                _actionState.update {
                    it.copy(
                        isBusy = false,
                        completedReceipt = sale,
                        bannerMessage = null,
                        isError = false
                    )
                }
            }.onFailure { err ->
                val message = when (err) {
                    is InsufficientStockException ->
                        "${err.productName}: only ${err.available} left in stock"
                    else -> err.localizedMessage ?: "Checkout failed"
                }
                emitDualPosTransientNotice(
                    eventType = DualPosEventType.PAYMENT_FAILED,
                    notice = "ငွေပေးချေမှု မအောင်မြင်ပါ • $message"
                )
                _actionState.update {
                    it.copy(isBusy = false, bannerMessage = message, isError = true)
                }
            }
        }
    }

    // --- MYANMAR MM QR PAYMENT WORKFLOW ---

    fun initiateMmQrCheckout(offlineQueuedMsg: String? = null) {
        if (_actionState.value.isBusy) return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branch = activeBranch.value
        val branchId = branch?.id ?: "main"
        val branchName = branch?.name ?: "Main Branch"
        val items = cartItems.value
        if (items.isEmpty()) return

        val qrSetting = activeBranchMmQrSettings.value
        if (qrSetting == null || !qrSetting.isUsable) {
            postMessage("MM QR has not been configured by the business owner.", isError = true)
            return
        }

        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        val idempotencyKey = pendingCheckoutSaleId
        val transactionId = "mmqr_$idempotencyKey".take(128)
        val saleDraftId = "sale_$idempotencyKey".take(128)
        val discount = _discountMmk.value

        viewModelScope.launch {
            setBusy(true)
            val net = connectivityMonitor.refresh()
            if (!net.isInternetAvailable) {
                enqueueOfflinePendingMmQr(
                    biz = biz,
                    branchId = branchId,
                    branchName = branchName,
                    transactionId = transactionId,
                    saleDraftId = saleDraftId,
                    idempotencyKey = idempotencyKey,
                    items = items,
                    discount = discount,
                    actor = actor,
                    bannerMsg = offlineQueuedMsg
                        ?: "Saved offline as Pending Confirmation. Sync and verify before completing."
                )
                return@launch
            }

            val result = repository.createPendingMmQrPayment(
                business = biz,
                branchId = branchId,
                branchName = branchName,
                transactionId = transactionId,
                saleDraftId = saleDraftId,
                idempotencyKey = idempotencyKey,
                cartItems = items,
                discountMmk = discount,
                cashierName = actor
            )
            result.onSuccess { pendingTx ->
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED
                clearCart()
                _activeMmQrFallback.value = pendingTx
                _activeMmQrTransactionId.value = pendingTx.id
                _actionState.update {
                    it.copy(isBusy = false, bannerMessage = null, isError = false)
                }
            }.onFailure { err ->
                val liveNet = connectivityMonitor.refresh()
                val isNetworkOrFirebaseUnreachable = !liveNet.isInternetAvailable ||
                    OfflineMmQrConfirmationSyncEngine.isLikelyNetworkError(err)

                logConfirmationDiagnostics(
                    action = "createPendingMmQr",
                    net = liveNet,
                    error = err,
                    result = if (isNetworkOrFirebaseUnreachable) "QUEUED_LOCAL_PENDING" else "REJECTED"
                )

                if (!isNetworkOrFirebaseUnreachable) {
                    // Online + server/business rejection: surface ACTUAL error (never mislabel offline!)
                    val message = when (err) {
                        is InsufficientStockException ->
                            "${err.productName}: only ${err.available} left in stock"
                        else -> formatActualError(err, "Unable to start MM QR payment")
                    }
                    _actionState.update {
                        it.copy(isBusy = false, bannerMessage = message, isError = true)
                    }
                } else {
                    if (liveNet.isInternetAvailable) {
                        _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_DISCONNECTED
                    }
                    enqueueOfflinePendingMmQr(
                        biz = biz,
                        branchId = branchId,
                        branchName = branchName,
                        transactionId = transactionId,
                        saleDraftId = saleDraftId,
                        idempotencyKey = idempotencyKey,
                        items = items,
                        discount = discount,
                        actor = actor,
                        bannerMsg = if (liveNet.isInternetAvailable) {
                            "Firebase temporarily unreachable — saved locally as Pending Confirmation."
                        } else {
                            offlineQueuedMsg
                                ?: "Saved offline as Pending Confirmation. Sync and verify before completing."
                        }
                    )
                }
            }
        }
    }

    private suspend fun enqueueOfflinePendingMmQr(
        biz: Business,
        branchId: String,
        branchName: String,
        transactionId: String,
        saleDraftId: String,
        idempotencyKey: String,
        items: List<CartItem>,
        discount: Long,
        actor: String,
        bannerMsg: String
    ) {
        // Save strictly as PENDING_CONFIRMATION in local queue.
        // NEVER mark as COMPLETED offline and NEVER deduct stock offline.
        val saleItems = items.map { ci ->
            SaleItem(
                productId = ci.product.id,
                productName = ci.product.name,
                barcode = ci.product.barcode,
                quantity = ci.quantity,
                unitPriceMmk = ci.product.sellingPriceMmk,
                lineTotalMmk = ci.lineTotalMmk
            )
        }
        val totals = PosPricingCalculator.calculateTotals(
            subtotalMmk = saleItems.sumOf { it.lineTotalMmk },
            discountMmk = discount,
            taxRatePercent = biz.taxRatePercent,
            serviceChargePercent = biz.serviceChargePercent
        )
        val now = Timestamp.now()
        val offlinePending = PaymentTransaction(
            id = transactionId,
            businessId = biz.id,
            branchId = branchId,
            branchName = branchName,
            ownerId = biz.ownerId,
            memberUids = biz.memberUids,
            saleDraftId = saleDraftId,
            paymentMethod = PaymentMethod.MM_QR.name,
            items = saleItems,
            itemCount = items.sumOf { it.quantity },
            subtotalMmk = totals.subtotalMmk,
            discountMmk = totals.discountMmk,
            taxMmk = totals.taxMmk,
            serviceChargeMmk = totals.serviceChargeMmk,
            amountMMK = totals.totalMmk,
            status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
            createdBy = currentUserId,
            createdByName = actor,
            idempotencyKey = idempotencyKey,
            createdAt = now,
            updatedAt = now,
            isLocalOfflinePending = true
        )
        offlineQueue.enqueuePending(offlinePending)
        clearCart()
        _activeMmQrFallback.value = offlinePending
        _activeMmQrTransactionId.value = offlinePending.id
        _actionState.update {
            it.copy(
                isBusy = false,
                bannerMessage = bannerMsg,
                isError = false
            )
        }
    }

    fun confirmMmQrPayment(
        tx: PaymentTransaction,
        successMsg: String
    ) {
        if (_actionState.value.isBusy || _confirmingTransactionId.value != null) return
        if (currentUserId.isBlank()) {
            postMessage("Please sign in before confirming MM QR payments.", isError = true)
            return
        }
        val biz = (businessState.value as? UiState.Success)?.data
        if (biz == null) {
            postMessage("Business profile is still loading. Please try again.", isError = true)
            return
        }
        val isBusinessOwner = biz.ownerId == currentUserId
        val role = if (isBusinessOwner) UserRole.OWNER else currentRole.value
        val hasPerm = isBusinessOwner || canConfirmMmQr.value
        if (role != UserRole.OWNER && role != UserRole.MANAGER && !hasPerm) {
            postMessage(
                "Only the business owner or an authorized manager can confirm MM QR payments.",
                isError = true
            )
            return
        }

        if (tx.parsedStatus == PaymentTransactionStatus.CANCELLED ||
            tx.parsedStatus == PaymentTransactionStatus.EXPIRED ||
            tx.parsedStatus == PaymentTransactionStatus.COMPLETED ||
            tx.parsedStatus == PaymentTransactionStatus.REFUNDED
        ) {
            postMessage(
                "Cannot confirm payment because status is ${tx.parsedStatus.name}.",
                isError = true
            )
            return
        }

        // Always re-read live Android ConnectivityManager capabilities (never stale cached state)
        val liveNet = connectivityMonitor.refresh()
        if (!liveNet.isInternetAvailable) {
            logConfirmationDiagnostics(
                action = "confirmMmQr_preflight",
                net = liveNet,
                error = null,
                result = "PROMPT_LOCAL_OFFLINE_SAVE"
            )
            _pendingOfflineConfirmDialogTx.value = tx
            return
        }

        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        viewModelScope.launch {
            _confirmingTransactionId.value = tx.id
            setBusy(true)
            try {
                // Ensure Firestore network is enabled & server is reachable before confirming
                val connCheck = repository.ensureFirebaseConnected(biz.id)
                if (connCheck.isFailure) {
                    val err = connCheck.exceptionOrNull()
                    handleOnlineConfirmationFailure(tx, err, action = "confirmMmQr_firebaseCheck")
                    return@launch
                }
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED

                var targetTx = tx
                if (tx.isLocalOfflinePending) {
                    val syncResult = repository.syncPendingMmQrPayment(biz, tx)
                    if (syncResult.isFailure) {
                        val err = syncResult.exceptionOrNull()
                        handleOnlineConfirmationFailure(tx, err, action = "confirmMmQr_syncPending")
                        return@launch
                    }
                    targetTx = syncResult.getOrThrow()
                    offlineQueue.markSynced(tx.id)
                }

                repository.confirmMmQrPaymentTransaction(
                    business = biz,
                    paymentTransaction = targetTx,
                    confirmerRole = role,
                    hasConfirmPermission = hasPerm,
                    confirmerName = actor
                ).onSuccess { sale ->
                    _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED
                    offlineQueue.markSynced(targetTx.id)
                    offlineConfirmationStore.markSyncedCompleted(
                        transactionId = targetTx.id,
                        completedSaleId = sale.id,
                        receiptNumber = sale.receiptNumber
                    )
                    if (_activeMmQrTransactionId.value == targetTx.id) {
                        dismissMmQrScreen()
                    }
                    triggerCustomerPaymentCompleted(sale.receiptNumber, sale.totalMmk)
                    logConfirmationDiagnostics(
                        action = "confirmMmQr",
                        net = connectivityMonitor.networkStatus.value,
                        error = null,
                        result = "COMPLETED_ONLINE"
                    )
                    _actionState.update {
                        it.copy(
                            isBusy = false,
                            completedReceipt = sale,
                            bannerMessage = successMsg,
                            isError = false
                        )
                    }
                }.onFailure { err ->
                    handleOnlineConfirmationFailure(tx, err, action = "confirmMmQr_commit")
                }
            } finally {
                _confirmingTransactionId.value = null
                setBusy(false)
            }
        }
    }

    private fun handleOnlineConfirmationFailure(
        tx: PaymentTransaction,
        err: Throwable?,
        action: String
    ) {
        val liveNet = connectivityMonitor.refresh()
        val isNetworkError = OfflineMmQrConfirmationSyncEngine.isLikelyNetworkError(err)
        logConfirmationDiagnostics(
            action = action,
            net = liveNet,
            error = err,
            result = when {
                !liveNet.isInternetAvailable -> "INTERNET_LOST_PROMPT_OFFLINE"
                isNetworkError -> "FIREBASE_DISCONNECTED"
                else -> "SERVER_REJECTED"
            }
        )

        when {
            !liveNet.isInternetAvailable -> {
                // Device genuinely lost validated internet -> offer local offline save
                _pendingOfflineConfirmDialogTx.value = tx
            }
            isNetworkError -> {
                // Internet IS available, but Firebase server is temporarily unreachable.
                // NEVER falsely claim the device is offline! Report Firebase disconnection clearly
                // and still allow the owner to save locally & auto-sync if desired.
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_DISCONNECTED
                postMessage(
                    formatActualError(err, "Internet is available, but Firebase could not be reached"),
                    isError = true
                )
                _pendingOfflineConfirmDialogTx.value = tx
            }
            else -> {
                // Actual Firestore / business rule rejection (e.g. PERMISSION_DENIED, stock, state).
                // Keep Internet & Firebase status honest and display the real error reason.
                _firebaseConnectionState.value = FirebaseConnectionState.FIREBASE_CONNECTED
                val message = when (err) {
                    is InsufficientStockException ->
                        "${err.productName}: only ${err.available} left in stock"
                    else -> formatActualError(err, "Failed to confirm MM QR payment")
                }
                emitDualPosTransientNotice(
                    eventType = DualPosEventType.PAYMENT_FAILED,
                    notice = "ငွေပေးချေမှု မအောင်မြင်ပါ • $message"
                )
                postMessage(message, isError = true)
            }
        }
    }

    fun dismissOfflineConfirmDialog() {
        _pendingOfflineConfirmDialogTx.value = null
    }

    fun confirmMmQrPaymentOfflineApproved(
        tx: PaymentTransaction,
        offlineSavedMsg: String
    ) {
        if (_actionState.value.isBusy || _confirmingTransactionId.value != null) return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val isBusinessOwner = biz.ownerId == currentUserId
        val role = if (isBusinessOwner) UserRole.OWNER else currentRole.value
        val hasPerm = isBusinessOwner || canConfirmMmQr.value
        if (role != UserRole.OWNER && role != UserRole.MANAGER && !hasPerm) {
            _pendingOfflineConfirmDialogTx.value = null
            postMessage(
                "Only the business owner or an authorized manager can confirm MM QR payments.",
                isError = true
            )
            return
        }

        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        viewModelScope.launch {
            _confirmingTransactionId.value = tx.id
            setBusy(true)
            try {
                runCatching {
                    offlineConfirmationStore.enqueueLocalConfirmation(
                        transaction = tx.copy(businessId = biz.id),
                        confirmingUserId = currentUserId,
                        confirmingUserName = actor,
                        confirmingRole = role,
                        hasConfirmPermission = hasPerm
                    )
                }.onSuccess {
                    scheduleBackgroundSync()
                    _pendingOfflineConfirmDialogTx.value = null
                    if (_activeMmQrTransactionId.value == tx.id) {
                        dismissMmQrScreen()
                    }
                    logConfirmationDiagnostics(
                        action = "confirmMmQr_offlineSave",
                        net = connectivityMonitor.networkStatus.value,
                        error = null,
                        result = "LOCAL_CONFIRMATION_PENDING_SYNC"
                    )
                    _actionState.update {
                        it.copy(
                            isBusy = false,
                            bannerMessage = offlineSavedMsg,
                            isError = false
                        )
                    }
                }.onFailure { err ->
                    _pendingOfflineConfirmDialogTx.value = null
                    logConfirmationDiagnostics(
                        action = "confirmMmQr_offlineSave",
                        net = connectivityMonitor.networkStatus.value,
                        error = err,
                        result = "LOCAL_SAVE_FAILED"
                    )
                    _actionState.update {
                        it.copy(
                            isBusy = false,
                            bannerMessage = err.localizedMessage ?: "Unable to save offline confirmation",
                            isError = true
                        )
                    }
                }
            } finally {
                _confirmingTransactionId.value = null
                setBusy(false)
            }
        }
    }

    fun cancelPendingMmQrPayment(
        tx: PaymentTransaction,
        reason: String,
        successMsg: String
    ) {
        if (_actionState.value.isBusy) return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            offlineConfirmationStore.removeConfirmation(tx.id)
            if (tx.isLocalOfflinePending) {
                offlineQueue.cancelQueued(tx.id, currentUserId, reason)
                if (_activeMmQrTransactionId.value == tx.id) dismissMmQrScreen()
                emitDualPosTransientNotice(
                    eventType = DualPosEventType.PAYMENT_CANCELLED,
                    notice = "ငွေပေးချေမှု ပယ်ဖျက်လိုက်ပါသည် • Payment Cancelled"
                )
                _actionState.update {
                    it.copy(isBusy = false, bannerMessage = successMsg, isError = false)
                }
                return@launch
            }
            repository.cancelPendingMmQrPayment(biz, tx.id, reason)
                .onSuccess {
                    if (_activeMmQrTransactionId.value == tx.id) dismissMmQrScreen()
                    emitDualPosTransientNotice(
                        eventType = DualPosEventType.PAYMENT_CANCELLED,
                        notice = "ငွေပေးချေမှု ပယ်ဖျက်လိုက်ပါသည် • Payment Cancelled"
                    )
                    postMessage(successMsg, isError = false)
                }
                .onFailure { err ->
                    postMessage(err.localizedMessage ?: "Failed to cancel pending payment", isError = true)
                }
            setBusy(false)
        }
    }

    fun syncOfflinePendingPayments(
        successMsg: String,
        failedMsg: String = "Sync failed — retry scheduled"
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            setBusy(true)
            val syncedPendingCount = offlineQueue.syncWith(biz.id) { pendingTx ->
                repository.syncPendingMmQrPayment(biz, pendingTx)
            }
            val batch = syncQueuedOfflineConfirmations(
                business = biz,
                includeManualRetry = true,
                syncSuccessMsg = successMsg,
                syncFailedMsg = failedMsg
            )
            setBusy(false)
            if (syncedPendingCount > 0 && batch.syncedSales.isEmpty() && batch.failedCount == 0) {
                postMessage("$successMsg ($syncedPendingCount)", isError = false)
            }
        }
    }

    fun retryOfflineConfirmationSync(
        successMsg: String,
        failedMsg: String
    ) {
        syncOfflinePendingPayments(successMsg = successMsg, failedMsg = failedMsg)
    }

    private suspend fun syncQueuedOfflineConfirmations(
        business: Business,
        includeManualRetry: Boolean,
        syncSuccessMsg: String?,
        syncFailedMsg: String?
    ): com.example.sync.SyncBatchResult {
        if (_isSyncingOfflineConfirmations.value) return com.example.sync.SyncBatchResult()
        _isSyncingOfflineConfirmations.value = true
        _firebaseConnectionState.value = FirebaseConnectionState.SYNCING
        return try {
            val isBusinessOwner = business.ownerId == currentUserId
            val currentRoleNow = if (isBusinessOwner) UserRole.OWNER else currentRole.value
            val canConfirmNow = isBusinessOwner || canConfirmMmQr.value
            val result = confirmationSyncEngine.syncForBusiness(
                business = business,
                includeFailedManualRetry = includeManualRetry,
                authorizeRecord = { record ->
                    val role = UserRole.fromRaw(record.confirmingRole)
                    val recordAllowed = role == UserRole.OWNER ||
                        role == UserRole.MANAGER ||
                        record.hasConfirmPermission ||
                        record.confirmingUserId == business.ownerId
                    val currentAllowed = currentRoleNow == UserRole.OWNER ||
                        currentRoleNow == UserRole.MANAGER ||
                        canConfirmNow
                    val authorized = recordAllowed && (record.confirmingUserId != currentUserId || currentAllowed)
                    LiveAuthorizationCheck(
                        authorized = authorized,
                        effectiveRole = role,
                        hasConfirmPermission = record.hasConfirmPermission || record.confirmingUserId == business.ownerId,
                        reason = if (authorized) null else "Only the business owner or an authorized manager can confirm MM QR payments."
                    )
                }
            )
            if (result.retryNeeded) {
                scheduleBackgroundSync()
            }
            _firebaseConnectionState.value = when {
                result.failedCount == 0 -> FirebaseConnectionState.FIREBASE_CONNECTED
                result.retryNeeded && connectivityMonitor.isCurrentlyOnline() -> FirebaseConnectionState.FIREBASE_DISCONNECTED
                else -> FirebaseConnectionState.SYNC_FAILED
            }
            when {
                result.syncedSales.isNotEmpty() -> {
                    val label = syncSuccessMsg ?: "Synced & confirmed MM QR payment"
                    postMessage("$label (${result.syncedSales.size})", isError = false)
                }
                result.failedCount > 0 && syncFailedMsg != null -> {
                    postMessage(result.lastError ?: syncFailedMsg, isError = true)
                }
            }
            result
        } finally {
            _isSyncingOfflineConfirmations.value = false
        }
    }

    private fun extractFirestoreCode(err: Throwable?): String? =
        generateSequence(err) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
            ?.code
            ?.name

    private fun formatActualError(err: Throwable?, fallback: String): String {
        val code = extractFirestoreCode(err)
        val detail = err?.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        return if (code != null && !detail.contains(code, ignoreCase = true)) {
            "$detail ($code)"
        } else {
            detail
        }
    }

    private fun logConfirmationDiagnostics(
        action: String,
        net: NetworkStatusSnapshot,
        error: Throwable?,
        result: String
    ) {
        val authSignedIn = isPreviewMode || currentUserId.isNotBlank()
        val fsCode = extractFirestoreCode(error) ?: error?.javaClass?.simpleName ?: "NONE"
        Log.i(
            TAG,
            "Diagnostics[$action] networkType=${net.activeNetworkType} " +
                "NET_CAPABILITY_INTERNET=${net.hasInternetCapability} " +
                "NET_CAPABILITY_VALIDATED=${net.hasValidatedCapability} " +
                "internetState=${net.internetState} " +
                "firebaseState=${_firebaseConnectionState.value} " +
                "authSignedIn=$authSignedIn " +
                "firestoreError=$fsCode " +
                "result=$result"
        )
    }

    override fun onCleared() {
        super.onCleared()
        connectivityMonitor.stop()
    }

    fun resolveMmQrImageUrlForBranch(branchId: String): String? {
        val list = (paymentSettingsState.value as? UiState.Success)?.data.orEmpty()
        return list.firstOrNull { it.branchId == branchId && it.isUsable }?.mmQrImageUrl
            ?: list.firstOrNull { it.branchId == "default" && it.isUsable }?.mmQrImageUrl
    }

    fun refundSale(
        sale: Sale,
        returnedQuantities: Map<String, Long>,
        reason: String,
        successMsg: String
    ) {
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val actor = (userProfileState.value as? UiState.Success)?.data?.displayName ?: currentUserDisplayName
        viewModelScope.launch {
            setBusy(true)
            repository.refundSaleTransaction(biz, sale, returnedQuantities, reason, actor)
                .onSuccess { postMessage(successMsg, isError = false) }
                .onFailure { postMessage(it.localizedMessage ?: "Refund failed", isError = true) }
            setBusy(false)
        }
    }

    // --- HELPERS ---

    private fun setBusy(busy: Boolean) {
        _actionState.update { it.copy(isBusy = busy) }
    }

    private fun postMessage(msg: String?, isError: Boolean) {
        _actionState.update { it.copy(bannerMessage = msg, isError = isError) }
    }

    private fun newSaleId(): String =
        "txn_${UUID.randomUUID().toString().replace("-", "").take(18)}"

    private fun <T> Flow<T>.toUiStateFlow(fallbackError: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, fallbackError, root)
                emit(UiState.Error(root.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private fun netSaleRevenueMmk(sale: Sale): Long {
        return when (sale.parsedStatus) {
            SaleStatus.REFUNDED -> 0L
            SaleStatus.COMPLETED -> sale.totalMmk
            SaleStatus.PARTIALLY_REFUNDED -> {
                val refundedLineTotal = sale.items.sumOf { item ->
                    val retQty = sale.alreadyRefundedQty(item.productId).coerceAtMost(item.quantity)
                    retQty * item.unitPriceMmk
                }
                (sale.totalMmk - refundedLineTotal).coerceAtLeast(0L)
            }
        }
    }

    private fun refundedAmountMmk(sale: Sale): Long {
        return when (sale.parsedStatus) {
            SaleStatus.COMPLETED -> 0L
            SaleStatus.REFUNDED -> sale.totalMmk
            SaleStatus.PARTIALLY_REFUNDED -> (sale.totalMmk - netSaleRevenueMmk(sale)).coerceAtLeast(0L)
        }
    }

    private fun computeDashboardMetrics(
        products: List<Product>,
        sales: List<Sale>,
        paymentTransactions: List<PaymentTransaction>
    ): DashboardMetrics {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis

        val activeSales = sales.filter { it.parsedStatus != SaleStatus.REFUNDED }
        val todayAllSales = sales.filter { (it.createdAt?.toDate()?.time ?: 0L) >= startOfToday }
        val todayActiveSales = activeSales.filter { (it.createdAt?.toDate()?.time ?: 0L) >= startOfToday }

        var todayCashMmk = 0L
        var todayCashCount = 0
        var todayMmQrMmk = 0L
        var todayMmQrCount = 0

        for (sale in todayActiveSales) {
            val net = netSaleRevenueMmk(sale)
            when (sale.parsedPaymentMethod) {
                PaymentMethod.CASH -> {
                    todayCashMmk += net
                    todayCashCount++
                }
                PaymentMethod.MM_QR, PaymentMethod.BANK_QR -> {
                    todayMmQrMmk += net
                    todayMmQrCount++
                }
                PaymentMethod.SPLIT -> {
                    val ratio = if (sale.totalMmk > 0L) net.toDouble() / sale.totalMmk.toDouble() else 0.0
                    val cashPart = (sale.splitCashMmk * ratio).toLong()
                    val qrPart = (net - cashPart).coerceAtLeast(0L)
                    todayCashMmk += cashPart
                    todayMmQrMmk += qrPart
                    if (sale.splitCashMmk > 0L) todayCashCount++
                    if (sale.splitBankQrMmk > 0L) todayMmQrCount++
                }
            }
        }

        val todayRefundedSales = todayAllSales.filter {
            it.parsedStatus == SaleStatus.REFUNDED || it.parsedStatus == SaleStatus.PARTIALLY_REFUNDED
        }
        val todayRefundsMmk = todayRefundedSales.sumOf { refundedAmountMmk(it) }

        // Pending, Waiting-for-Sync & Cancelled MM QR metrics NEVER count toward completed revenue!
        val pendingMmQr = paymentTransactions.filter {
            it.parsedPaymentMethod.isMmQr &&
                it.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION
        }
        val waitingForSyncMmQr = paymentTransactions.filter {
            it.parsedPaymentMethod.isMmQr && it.isWaitingForConfirmationSync
        }
        val cancelledToday = paymentTransactions.filter {
            (it.createdAt?.toDate()?.time ?: 0L) >= startOfToday &&
                (it.parsedStatus == PaymentTransactionStatus.CANCELLED ||
                    it.parsedStatus == PaymentTransactionStatus.EXPIRED)
        }

        val dayFormat = SimpleDateFormat("EEE", Locale.US)
        val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val salesByDayKey = activeSales.groupBy { sale ->
            keyFormat.format(sale.createdAt?.toDate() ?: Date())
        }

        val last7Days = (6 downTo 0).map { daysAgo ->
            val dayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
            val key = keyFormat.format(dayCal.time)
            val label = dayFormat.format(dayCal.time)
            val dayList = salesByDayKey[key].orEmpty()
            DailySalesPoint(
                dayLabel = label,
                totalMmk = dayList.sumOf { netSaleRevenueMmk(it) },
                transactionCount = dayList.size
            )
        }

        return DashboardMetrics(
            todaySalesMmk = todayActiveSales.sumOf { netSaleRevenueMmk(it) },
            todayTransactions = todayActiveSales.size,
            todayCashSalesMmk = todayCashMmk,
            todayCashCount = todayCashCount,
            todayMmQrSalesMmk = todayMmQrMmk,
            todayMmQrCount = todayMmQrCount,
            pendingMmQrCount = pendingMmQr.size,
            pendingMmQrMmk = pendingMmQr.sumOf { it.amountMMK },
            waitingForSyncCount = waitingForSyncMmQr.size,
            waitingForSyncMmk = waitingForSyncMmQr.sumOf { it.amountMMK },
            cancelledPaymentsCount = cancelledToday.size,
            cancelledPaymentsMmk = cancelledToday.sumOf { it.amountMMK },
            todayRefundsCount = todayRefundedSales.size,
            todayRefundsMmk = todayRefundsMmk,
            totalUnitsInStock = products.sumOf { it.stockQuantity },
            totalProductsCount = products.size,
            lowStockCount = products.count { it.isLowStock },
            outOfStockCount = products.count { it.isOutOfStock },
            dailySummary = last7Days
        )
    }

    // =========================================================================
    // DUAL-TABLET OWNER POS -> CUSTOMER DISPLAY REAL-TIME SYNC & SETTINGS
    // =========================================================================

    val dualPosConnectionDiagnostics: StateFlow<DualPosConnectionDiagnostics> = combine(
        networkStatus,
        firebaseConnectionState,
        _dualPosStreamError,
        _dualPosSession,
        _localDualPosConfig
    ) { net, fbState, streamErr, session, cfg ->
        val effectiveFb = if (streamErr != null) FirebaseConnectionState.SYNC_FAILED else fbState
        DualPosConnectionEvaluator.evaluate(
            networkStatus = net,
            firebaseState = effectiveFb,
            session = session,
            isOwnerDevice = true,
            hasLocalPairing = cfg.hasActivePairing,
            isSyncingNow = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DualPosConnectionDiagnostics(
            status = com.example.dualpos.DualPosConnectionStatus.DISCONNECTED,
            internetAvailable = true,
            firebaseState = FirebaseConnectionState.FIREBASE_CONNECTED,
            pairingStatus = PairingStatus.UNPAIRED,
            partnerName = "Customer Display",
            detailMessageEn = "Customer Display not paired yet.",
            detailMessageMy = "Customer Display ချိတ်ဆက်ထားခြင်း မရှိသေးပါ။"
        )
    )

    init {
        if (dualPosRepository != null) {
            // Observe active session & per-branch customer display settings whenever business/branch/config updates
            viewModelScope.launch {
                combine(businessState, activeBranch, _localDualPosConfig) { bizUi, branch, cfg ->
                    Triple((bizUi as? UiState.Success)?.data, branch, cfg)
                }.collect { (biz, branch, cfg) ->
                    if (biz == null) return@collect
                    val branchId = branch?.id?.ifBlank { "default" } ?: "default"
                    ensureOwnerSettingsObserved(biz.id, branchId)
                    if (cfg.hasActivePairing && cfg.pairedBusinessId == biz.id) {
                        ensureOwnerSessionObserved(biz.id, cfg.pairedSessionId)
                        // Re-sync live cart state automatically on reconnect/resume
                        publishCurrentDisplaySnapshot()
                    }
                }
            }

            // Real-time cart, payment selection, MM QR, and completion publisher
            viewModelScope.launch {
                combine(
                    combine(cartItems, checkoutTotals, _isPaymentDialogOpen, _previewPaymentMethod) { items, totals, dlgOpen, method ->
                        listOf(items, totals, dlgOpen, method)
                    },
                    combine(activeMmQrPayment, activeBranchMmQrSettings, _displayCompletedBanner, _localDualPosConfig) { mmQr, qrSet, completed, cfg ->
                        listOf(mmQr, qrSet, completed, cfg)
                    },
                    isOnline
                ) { _, _, _ -> Unit }.collect {
                    publishCurrentDisplaySnapshot()
                }
            }
        }
    }

    fun applyDualPosConfigForTest(config: LocalDualPosConfig) {
        _localDualPosConfig.value = config
    }

    fun setPaymentSelectionPreview(isOpen: Boolean, selectedMethod: PaymentMethod?) {
        _dualPosTransientEvent.value = null
        _isPaymentDialogOpen.value = isOpen
        _previewPaymentMethod.value = selectedMethod
        val eventType = when {
            isOpen && selectedMethod == PaymentMethod.CASH -> DualPosEventType.CASH_SELECTED
            isOpen && selectedMethod == PaymentMethod.MM_QR -> DualPosEventType.MMQR_SELECTED
            isOpen -> DualPosEventType.CHECKOUT_OPENED
            else -> DualPosEventType.CART_UPDATED
        }
        publishCurrentDisplaySnapshot(explicitEventType = eventType)
    }

    fun setDualTabletEnabled(enabled: Boolean) {
        _localDualPosConfig.update { it.copy(dualTabletEnabled = enabled) }
        viewModelScope.launch {
            preferencesRepository?.setDualTabletEnabled(enabled)
            if (enabled) {
                ensureOwnerSessionExists()
            }
        }
    }

    fun setLocalDeviceName(name: String) {
        val cleaned = name.trim().take(60)
        _localDualPosConfig.update { it.copy(deviceName = cleaned) }
        viewModelScope.launch {
            preferencesRepository?.setDeviceName(cleaned)
            postMessage("Device name updated.", isError = false)
        }
    }

    fun setAlwaysOnEnabled(enabled: Boolean) {
        _localDualPosConfig.update { it.copy(alwaysOnEnabled = enabled) }
        viewModelScope.launch {
            preferencesRepository?.setAlwaysOnEnabled(enabled)
        }
    }

    fun setOperatingHours(enabled: Boolean, startHour: Int, endHour: Int) {
        _localDualPosConfig.update {
            it.copy(
                enforceOperatingHours = enabled,
                operatingStartHour = startHour.coerceIn(0, 23),
                operatingEndHour = endHour.coerceIn(0, 23)
            )
        }
        viewModelScope.launch {
            preferencesRepository?.setOperatingHours(enabled, startHour, endHour)
        }
    }

    fun setScreenBrightness(brightness: Float) {
        _localDualPosConfig.update { it.copy(screenBrightness = brightness) }
        viewModelScope.launch {
            preferencesRepository?.setScreenBrightness(brightness)
        }
    }

    fun setReturnToIdleDelaySec(seconds: Int) {
        val safe = seconds.coerceIn(1, 60)
        _localDualPosConfig.update { it.copy(returnToIdleDelaySec = safe) }
        viewModelScope.launch {
            preferencesRepository?.setReturnToIdleDelaySec(safe)
            publishCurrentDisplaySnapshot()
        }
    }

    fun setCustomerIdleTimeoutSec(seconds: Int) {
        val safe = seconds.coerceIn(15, 600)
        _localDualPosConfig.update { it.copy(customerIdleTimeoutSec = safe) }
        viewModelScope.launch {
            preferencesRepository?.setCustomerIdleTimeoutSec(safe)
        }
    }

    fun generateCustomerPairingToken() {
        val repo = dualPosRepository ?: return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branch = activeBranch.value
        val branchId = branch?.id?.ifBlank { "default" } ?: "default"
        val branchName = branch?.name?.ifBlank { "Main Branch" } ?: "Main Branch"

        viewModelScope.launch {
            setBusy(true)
            val deviceId = _localDualPosConfig.value.deviceId.ifBlank {
                preferencesRepository?.ensureDeviceId() ?: "owner_${currentUserId.take(12)}"
            }
            val deviceName = _localDualPosConfig.value.deviceName.ifBlank { "Owner POS Tablet" }
            val sessionId = _localDualPosConfig.value.pairedSessionId
                .takeIf { it.isNotBlank() && _localDualPosConfig.value.pairedBusinessId == biz.id }
                ?: PairingCodeGenerator.generateSessionId(branchId)

            val result = repo.generatePairingToken(
                business = biz,
                branchId = branchId,
                branchName = branchName,
                sessionId = sessionId,
                ownerDeviceId = deviceId,
                ownerDeviceName = deviceName
            )
            result.onSuccess { token ->
                _activePairingToken.value = token
                _localDualPosConfig.update {
                    it.copy(
                        deviceId = deviceId,
                        deviceName = deviceName,
                        dualTabletEnabled = true,
                        pairedBusinessId = biz.id,
                        pairedBusinessName = biz.name,
                        pairedBranchId = branchId,
                        pairedBranchName = branchName,
                        pairedSessionId = sessionId
                    )
                }
                preferencesRepository?.setDualTabletEnabled(true)
                preferencesRepository?.savePairing(
                    businessId = biz.id,
                    businessName = biz.name,
                    branchId = branchId,
                    branchName = branchName,
                    sessionId = sessionId,
                    partnerDeviceId = _dualPosSession.value?.customerDeviceId.orEmpty(),
                    partnerName = _dualPosSession.value?.customerDeviceName.orEmpty()
                )
                ensureOwnerSessionObserved(biz.id, sessionId)
                postMessage("Pairing code ${token.code} generated (expires in 10 minutes).", isError = false)
            }.onFailure { err ->
                postMessage(formatActualError(err, "Unable to generate pairing code"), isError = true)
            }
            setBusy(false)
        }
    }

    fun unpairCustomerDisplay() {
        val repo = dualPosRepository ?: return
        val cfg = _localDualPosConfig.value
        val bizId = cfg.pairedBusinessId.ifBlank { (businessState.value as? UiState.Success)?.data?.id.orEmpty() }
        val sessionId = cfg.pairedSessionId
        if (bizId.isBlank() || sessionId.isBlank()) return

        viewModelScope.launch {
            setBusy(true)
            val result = repo.unpairSession(
                businessId = bizId,
                sessionId = sessionId,
                activePairingCode = _activePairingToken.value?.code ?: _dualPosSession.value?.activePairingCode
            )
            result.onSuccess {
                _activePairingToken.value = null
                _dualPosSession.value = null
                _localDualPosConfig.update {
                    it.copy(
                        pairedBusinessId = "",
                        pairedBusinessName = "",
                        pairedBranchId = "",
                        pairedBranchName = "",
                        pairedSessionId = "",
                        pairedPartnerDeviceId = "",
                        pairedPartnerName = ""
                    )
                }
                preferencesRepository?.clearPairing()
                dualPosSessionObserverJob?.cancel()
                dualPosHeartbeatJob?.cancel()
                observedOwnerSessionKey = null
                postMessage("Customer Display unpaired successfully.", isError = false)
            }.onFailure { err ->
                postMessage(formatActualError(err, "Unable to unpair Customer Display"), isError = true)
            }
            setBusy(false)
        }
    }

    fun saveCustomerDisplaySettings(settings: CustomerDisplaySettings) {
        val repo = dualPosRepository ?: return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id?.ifBlank { "default" } ?: "default"

        viewModelScope.launch {
            setBusy(true)
            val withAuthorized = settings.copy(
                authorizedCustomerUids = (_dualPosSession.value?.authorizedCustomerUids.orEmpty() +
                    settings.authorizedCustomerUids).distinct()
            )
            repo.saveCustomerDisplaySettings(biz, branchId, withAuthorized)
                .onSuccess { saved ->
                    _customerDisplaySettings.value = saved
                    val syncedDuration = saved.effectiveThankYouDurationSec
                    _localDualPosConfig.update { it.copy(returnToIdleDelaySec = syncedDuration) }
                    preferencesRepository?.setReturnToIdleDelaySec(syncedDuration)
                    postMessage("Customer Display settings synced.", isError = false)
                }
                .onFailure { err ->
                    postMessage(formatActualError(err, "Failed to save Customer Display settings"), isError = true)
                }
            setBusy(false)
        }
    }

    fun uploadCustomerDisplayAsset(
        context: Context,
        uri: Uri,
        assetType: DisplayBrandAssetType
    ) {
        val repo = dualPosRepository ?: return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val branchId = activeBranch.value?.id?.ifBlank { "default" } ?: "default"

        viewModelScope.launch {
            _isUploadingBrandAsset.value = true
            val uploadRes = DualPosImageUploader.uploadBrandAsset(
                context = context,
                businessId = biz.id,
                branchId = branchId,
                ownerUid = currentUserId,
                uri = uri,
                assetType = assetType,
                isPreviewMode = isPreviewMode
            )
            uploadRes.onSuccess { uploaded ->
                val current = _customerDisplaySettings.value ?: CustomerDisplaySettings(
                    businessId = biz.id,
                    branchId = branchId,
                    storeName = biz.name
                )
                val updated = when (assetType) {
                    DisplayBrandAssetType.WALLPAPER -> current.copy(
                        wallpaperImageUrl = uploaded.imageUrl,
                        wallpaperStoragePath = uploaded.storagePath
                    )
                    DisplayBrandAssetType.LOGO -> current.copy(
                        logoImageUrl = uploaded.imageUrl,
                        logoStoragePath = uploaded.storagePath
                    )
                }.copy(
                    authorizedCustomerUids = (_dualPosSession.value?.authorizedCustomerUids.orEmpty() +
                        current.authorizedCustomerUids).distinct()
                )
                repo.saveCustomerDisplaySettings(biz, branchId, updated)
                    .onSuccess { saved ->
                        _customerDisplaySettings.value = saved
                        postMessage(
                            if (assetType == DisplayBrandAssetType.WALLPAPER) {
                                "Customer Display wallpaper updated!"
                            } else {
                                "Store logo updated!"
                            },
                            isError = false
                        )
                    }
                    .onFailure { err ->
                        postMessage(formatActualError(err, "Failed to sync brand image"), isError = true)
                    }
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to upload image.", isError = true)
            }
            _isUploadingBrandAsset.value = false
        }
    }

    fun removeCustomerDisplayAsset(assetType: DisplayBrandAssetType) {
        val current = _customerDisplaySettings.value ?: return
        val updated = when (assetType) {
            DisplayBrandAssetType.WALLPAPER -> current.copy(wallpaperImageUrl = "", wallpaperStoragePath = "")
            DisplayBrandAssetType.LOGO -> current.copy(logoImageUrl = "", logoStoragePath = "")
        }
        saveCustomerDisplaySettings(updated)
    }

    private suspend fun ensureOwnerSessionExists() {
        val repo = dualPosRepository ?: return
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        val cfg = _localDualPosConfig.value
        val branch = activeBranch.value
        val branchId = branch?.id?.ifBlank { "default" } ?: "default"
        val branchName = branch?.name?.ifBlank { "Main Branch" } ?: "Main Branch"
        val deviceId = cfg.deviceId.ifBlank {
            preferencesRepository?.ensureDeviceId() ?: "owner_${currentUserId.take(12)}"
        }
        val deviceName = cfg.deviceName.ifBlank { "Owner POS Tablet" }
        val sessionId = cfg.pairedSessionId
            .takeIf { it.isNotBlank() && cfg.pairedBusinessId == biz.id }
            ?: PairingCodeGenerator.generateSessionId(branchId)

        repo.createOrResumeOwnerSession(
            business = biz,
            branchId = branchId,
            branchName = branchName,
            sessionId = sessionId,
            ownerDeviceId = deviceId,
            ownerDeviceName = deviceName,
            returnToIdleDelaySec = cfg.returnToIdleDelaySec
        ).onSuccess { created ->
            _dualPosSession.value = created
            _localDualPosConfig.update {
                it.copy(
                    deviceId = deviceId,
                    deviceName = deviceName,
                    pairedBusinessId = biz.id,
                    pairedBusinessName = biz.name,
                    pairedBranchId = branchId,
                    pairedBranchName = branchName,
                    pairedSessionId = sessionId
                )
            }
            preferencesRepository?.savePairing(
                businessId = biz.id,
                businessName = biz.name,
                branchId = branchId,
                branchName = branchName,
                sessionId = sessionId,
                partnerDeviceId = created.customerDeviceId,
                partnerName = created.customerDeviceName
            )
            ensureOwnerSessionObserved(biz.id, sessionId)
        }
    }

    private fun ensureOwnerSessionObserved(businessId: String, sessionId: String) {
        val repo = dualPosRepository ?: return
        val key = "$businessId::$sessionId"
        if (observedOwnerSessionKey == key) return
        observedOwnerSessionKey = key

        dualPosSessionObserverJob?.cancel()
        dualPosHeartbeatJob?.cancel()

        dualPosSessionObserverJob = viewModelScope.launch {
            repo.observeSessionWithStatus(businessId, sessionId).collect { event ->
                _dualPosStreamError.value = event.errorMessage
                if (event.session != null) {
                    _dualPosSession.value = event.session
                    if (event.session.isPaired && _activePairingToken.value?.status == "ACTIVE") {
                        _activePairingToken.value = null
                    }
                }
            }
        }

        dualPosHeartbeatJob = viewModelScope.launch {
            while (isActive) {
                if (connectivityMonitor.isCurrentlyOnline()) {
                    repo.sendOwnerHeartbeat(businessId, sessionId)
                }
                delay(15_000L)
            }
        }
    }

    private fun ensureOwnerSettingsObserved(businessId: String, branchId: String) {
        val repo = dualPosRepository ?: return
        val key = "$businessId::$branchId"
        if (observedOwnerSettingsKey == key) return
        observedOwnerSettingsKey = key

        dualPosSettingsObserverJob?.cancel()
        dualPosSettingsObserverJob = viewModelScope.launch {
            repo.observeCustomerDisplaySettings(businessId, branchId).collect { settings ->
                _customerDisplaySettings.value = settings
            }
        }
    }

    private fun emitDualPosTransientNotice(
        eventType: DualPosEventType,
        notice: String
    ) {
        if (dualPosRepository == null) return
        _dualPosTransientEvent.value = eventType to notice
        publishCurrentDisplaySnapshot(
            explicitEventType = eventType,
            explicitNotice = notice,
            serverConfirmed = false
        )
    }

    private fun triggerCustomerPaymentCompleted(receiptNumber: String, amountMmk: Long) {
        if (dualPosRepository == null) return
        _dualPosTransientEvent.value = null
        _displayCompletedBanner.value = receiptNumber to amountMmk
        publishCurrentDisplaySnapshot(
            explicitEventType = DualPosEventType.PAYMENT_COMPLETED,
            serverConfirmed = true
        )

        dualPosIdleResetJob?.cancel()
        val configuredSec = _customerDisplaySettings.value?.effectiveThankYouDurationSec
            ?: _localDualPosConfig.value.returnToIdleDelaySec
        val delaySec = configuredSec.coerceIn(1, 60)
        dualPosIdleResetJob = viewModelScope.launch {
            delay(delaySec * 1_000L)
            _displayCompletedBanner.value = null
            publishCurrentDisplaySnapshot(
                explicitEventType = DualPosEventType.RETURN_TO_IDLE,
                serverConfirmed = false
            )
        }
    }

    private fun publishCurrentDisplaySnapshot(
        explicitEventType: DualPosEventType? = null,
        explicitNotice: String? = null,
        serverConfirmed: Boolean = false
    ) {
        val repo = dualPosRepository ?: return
        val cfg = _localDualPosConfig.value
        val biz = (businessState.value as? UiState.Success)?.data ?: return
        if (!cfg.hasActivePairing || cfg.pairedBusinessId != biz.id) return
        if (!cfg.dualTabletEnabled && _dualPosSession.value?.isPaired != true) return

        val items = cartItems.value
        val totals = checkoutTotals.value
        val activeMmQr = activeMmQrPayment.value
        val completedBanner = _displayCompletedBanner.value
        val mmQrUrl = activeBranchMmQrSettings.value?.mmQrImageUrl.orEmpty()
        val activeTransient = _dualPosTransientEvent.value
        val effectiveExplicitEvent = explicitEventType ?: if (
            activeTransient != null &&
            items.isEmpty() &&
            activeMmQr == null &&
            completedBanner == null
        ) {
            activeTransient.first
        } else {
            null
        }
        val isCancelOrFail = effectiveExplicitEvent == DualPosEventType.PAYMENT_CANCELLED ||
            effectiveExplicitEvent == DualPosEventType.PAYMENT_FAILED

        if (!isCancelOrFail && (items.isNotEmpty() || activeMmQr != null || completedBanner != null)) {
            _dualPosTransientEvent.value = null
        }

        val targetState = when {
            completedBanner != null && !isCancelOrFail -> CustomerDisplayState.PAYMENT_COMPLETED
            activeMmQr != null && !isCancelOrFail -> CustomerDisplayState.MM_QR_PAYMENT
            items.isNotEmpty() && _isPaymentDialogOpen.value -> CustomerDisplayState.PAYMENT_SELECTION
            items.isNotEmpty() -> CustomerDisplayState.SHOPPING
            else -> CustomerDisplayState.IDLE
        }

        val targetStage = when {
            targetState == CustomerDisplayState.PAYMENT_COMPLETED -> CustomerDisplayStage.PAYMENT_COMPLETED
            targetState == CustomerDisplayState.MM_QR_PAYMENT -> CustomerDisplayStage.MMQR_PAYMENT
            targetState == CustomerDisplayState.PAYMENT_SELECTION && _previewPaymentMethod.value == PaymentMethod.CASH ->
                CustomerDisplayStage.CASH_PAYMENT
            targetState == CustomerDisplayState.PAYMENT_SELECTION || targetState == CustomerDisplayState.SHOPPING ->
                CustomerDisplayStage.CHECKOUT_PREVIEW
            else -> CustomerDisplayStage.IDLE_WALLPAPER
        }

        val resolvedEventType = effectiveExplicitEvent ?: when (targetStage) {
            CustomerDisplayStage.PAYMENT_COMPLETED -> DualPosEventType.PAYMENT_COMPLETED
            CustomerDisplayStage.MMQR_PAYMENT -> DualPosEventType.PAYMENT_PENDING
            CustomerDisplayStage.CASH_PAYMENT -> DualPosEventType.CASH_SELECTED
            CustomerDisplayStage.CHECKOUT_PREVIEW ->
                if (_isPaymentDialogOpen.value) DualPosEventType.CHECKOUT_OPENED else DualPosEventType.CART_UPDATED
            CustomerDisplayStage.IDLE_WALLPAPER, CustomerDisplayStage.RETURN_TO_IDLE ->
                DualPosEventType.RETURN_TO_IDLE
            CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> DualPosEventType.PAYMENT_PENDING
            CustomerDisplayStage.THANK_YOU -> DualPosEventType.THANK_YOU_STARTED
        }

        val resolvedServerConfirmed = serverConfirmed ||
            (targetStage == CustomerDisplayStage.PAYMENT_COMPLETED && completedBanner != null && !isCancelOrFail)

        val resolvedPaymentStatus = when {
            resolvedEventType == DualPosEventType.PAYMENT_CANCELLED -> "CANCELLED"
            resolvedEventType == DualPosEventType.PAYMENT_FAILED -> "FAILED"
            targetStage == CustomerDisplayStage.PAYMENT_COMPLETED -> "CONFIRMED"
            targetStage == CustomerDisplayStage.MMQR_PAYMENT ->
                activeMmQr?.status?.ifBlank { PaymentTransactionStatus.PENDING_CONFIRMATION.name }
                    ?: PaymentTransactionStatus.PENDING_CONFIRMATION.name
            targetStage == CustomerDisplayStage.CASH_PAYMENT -> "WAITING_FOR_CASHIER_CONFIRMATION"
            targetStage == CustomerDisplayStage.CHECKOUT_PREVIEW && _isPaymentDialogOpen.value -> "SELECTING_PAYMENT"
            else -> ""
        }

        val resolvedNotice = explicitNotice
            ?: _dualPosTransientEvent.value?.second.orEmpty()

        val customerLines = when (targetState) {
            CustomerDisplayState.MM_QR_PAYMENT -> activeMmQr?.items.orEmpty().map { saleItem ->
                CustomerCartLine(
                    productId = saleItem.productId,
                    productName = saleItem.productName,
                    imageUri = "",
                    quantity = saleItem.quantity,
                    unitPriceMmk = saleItem.unitPriceMmk,
                    lineTotalMmk = saleItem.lineTotalMmk
                )
            }
            CustomerDisplayState.SHOPPING, CustomerDisplayState.PAYMENT_SELECTION -> items.map { ci ->
                CustomerCartLine(
                    productId = ci.product.id,
                    productName = ci.product.name,
                    imageUri = ci.product.imageUri.orEmpty(),
                    quantity = ci.quantity,
                    unitPriceMmk = ci.product.sellingPriceMmk,
                    lineTotalMmk = ci.lineTotalMmk
                )
            }
            else -> emptyList()
        }

        val txId = when (targetState) {
            CustomerDisplayState.MM_QR_PAYMENT -> activeMmQr?.id.orEmpty()
            CustomerDisplayState.PAYMENT_COMPLETED -> completedBanner?.first.orEmpty()
            CustomerDisplayState.SHOPPING, CustomerDisplayState.PAYMENT_SELECTION -> pendingCheckoutSaleId
            else -> ""
        }

        val nextSeq = ++dualPosEventSeq
        val eventId = "evt_${nextSeq}_${resolvedEventType.name}_${java.util.UUID.randomUUID().toString().take(8)}"
        val nowMs = System.currentTimeMillis()
        val effectiveDelaySec = (_customerDisplaySettings.value?.effectiveThankYouDurationSec
            ?: cfg.returnToIdleDelaySec).coerceIn(1, 60)

        viewModelScope.launch {
            repo.publishSessionDisplay(
                businessId = biz.id,
                sessionId = cfg.pairedSessionId,
                displayState = targetState,
                displayStage = targetStage,
                activeTransactionId = txId,
                items = customerLines,
                subtotalMmk = if (targetState == CustomerDisplayState.MM_QR_PAYMENT) (activeMmQr?.subtotalMmk ?: 0L) else totals.subtotalMmk,
                discountMmk = if (targetState == CustomerDisplayState.MM_QR_PAYMENT) (activeMmQr?.discountMmk ?: 0L) else totals.discountMmk,
                taxMmk = if (targetState == CustomerDisplayState.MM_QR_PAYMENT) (activeMmQr?.taxMmk ?: 0L) else totals.taxMmk,
                serviceChargeMmk = if (targetState == CustomerDisplayState.MM_QR_PAYMENT) (activeMmQr?.serviceChargeMmk ?: 0L) else totals.serviceChargeMmk,
                grandTotalMmk = when (targetState) {
                    CustomerDisplayState.MM_QR_PAYMENT -> activeMmQr?.amountMMK ?: 0L
                    CustomerDisplayState.PAYMENT_COMPLETED -> completedBanner?.second ?: 0L
                    else -> totals.totalMmk
                },
                selectedPaymentMethod = when (targetState) {
                    CustomerDisplayState.MM_QR_PAYMENT -> PaymentMethod.MM_QR.name
                    CustomerDisplayState.PAYMENT_SELECTION -> _previewPaymentMethod.value?.name ?: ""
                    else -> ""
                },
                mmQrImageUrl = if (targetState == CustomerDisplayState.MM_QR_PAYMENT) mmQrUrl else "",
                mmQrStatus = if (targetState == CustomerDisplayState.MM_QR_PAYMENT) {
                    activeMmQr?.status ?: PaymentTransactionStatus.PENDING_CONFIRMATION.name
                } else {
                    ""
                },
                completedReceiptNumber = if (targetState == CustomerDisplayState.PAYMENT_COMPLETED) completedBanner?.first.orEmpty() else "",
                completedAmountMmk = if (targetState == CustomerDisplayState.PAYMENT_COMPLETED) (completedBanner?.second ?: 0L) else 0L,
                returnToIdleDelaySec = effectiveDelaySec,
                eventId = eventId,
                eventType = resolvedEventType,
                eventSequence = nextSeq,
                paymentStatus = resolvedPaymentStatus,
                paymentNotice = resolvedNotice,
                serverConfirmed = resolvedServerConfirmed
            )
        }
    }

    private companion object {
        const val TAG = "PosViewModel"
    }
}
