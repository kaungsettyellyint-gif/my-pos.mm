package com.example.dualpos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.PreferencesRepository
import com.example.sync.ConnectivityMonitor
import com.example.sync.FirebaseConnectionState
import com.example.sync.StaticConnectivityMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

data class CustomerDisplayUiState(
    val config: LocalDualPosConfig = LocalDualPosConfig(),
    val session: PosDisplaySession? = null,
    val settings: CustomerDisplaySettings? = null,
    val effectiveDisplayState: CustomerDisplayState = CustomerDisplayState.IDLE,
    val displayStage: CustomerDisplayStage = CustomerDisplayStage.IDLE_WALLPAPER,
    val paymentStatus: String = "",
    val paymentNotice: String? = null,
    val isPaymentNoticeError: Boolean = false,
    val connectionDiagnostics: DualPosConnectionDiagnostics = DualPosConnectionDiagnostics(
        status = DualPosConnectionStatus.DISCONNECTED,
        internetAvailable = true,
        firebaseState = FirebaseConnectionState.FIREBASE_CONNECTED,
        pairingStatus = PairingStatus.UNPAIRED,
        partnerName = "Owner POS",
        detailMessageEn = "Ready to pair with Owner POS tablet.",
        detailMessageMy = "Owner POS တက်ဘလက်နှင့် ချိတ်ဆက်ရန် အသင့်ဖြစ်ပါသည်။"
    ),
    val isClaimingToken: Boolean = false,
    val pairingError: String? = null,
    val unpairedNotice: String? = null,
    val returnToIdleCountdownSec: Int = 0,
    val thankYouTimerStartCount: Int = 0
)

/**
 * Dedicated ViewModel for the Customer-Facing Display tablet.
 * Strictly read-only on retail checkout data: observes the paired [PosDisplaySession] and
 * [CustomerDisplaySettings] in real time, runs [CustomerDisplayStateMachine] for strict
 * transition validation, duplicate-event deduplication, transaction isolation, and exact
 * server-confirmed Thank-You timer handling (default 3 seconds, customizable 1–15 seconds).
 */
class CustomerDisplayViewModel(
    private val dualPosRepository: DualPosDataSource,
    private val preferencesRepository: PreferencesRepository? = null,
    private val connectivityMonitor: ConnectivityMonitor = StaticConnectivityMonitor(true),
    initialConfig: LocalDualPosConfig = LocalDualPosConfig(deviceRole = DeviceRole.CUSTOMER_DISPLAY)
) : ViewModel() {

    private val _config = MutableStateFlow(initialConfig)
    val config: StateFlow<LocalDualPosConfig> = _config.asStateFlow()

    private val _session = MutableStateFlow<PosDisplaySession?>(null)
    val session: StateFlow<PosDisplaySession?> = _session.asStateFlow()

    private val _settings = MutableStateFlow<CustomerDisplaySettings?>(null)
    val settings: StateFlow<CustomerDisplaySettings?> = _settings.asStateFlow()

    private val _machineState = MutableStateFlow(CustomerDisplayMachineState())
    private val _firebaseState = MutableStateFlow(FirebaseConnectionState.FIREBASE_CONNECTED)
    private val _isClaimingToken = MutableStateFlow(false)
    private val _pairingError = MutableStateFlow<String?>(null)
    private val _unpairedNotice = MutableStateFlow<String?>(null)
    private val _returnToIdleCountdownSec = MutableStateFlow(0)
    private val _thankYouTimerStartCount = MutableStateFlow(0)
    private val _clockHourTick = MutableStateFlow(currentHourOfDay())

    private var sessionJob: Job? = null
    private var settingsJob: Job? = null
    private var heartbeatJob: Job? = null
    private var thankYouTimerJob: Job? = null
    private var observedSessionKey: String? = null
    private var observedSettingsKey: String? = null

    val uiState: StateFlow<CustomerDisplayUiState> = combine(
        combine(_config, _session, _settings, _firebaseState, connectivityMonitor.networkStatus) { cfg, sess, set, fb, net ->
            Tuple5(cfg, sess, set, fb, net)
        },
        combine(_isClaimingToken, _pairingError, _unpairedNotice, _returnToIdleCountdownSec, _thankYouTimerStartCount) { claiming, err, notice, countdown, startCount ->
            Tuple5(claiming, err, notice, countdown, startCount)
        },
        _machineState,
        _clockHourTick
    ) { core, flags, machine, hourOfDay ->
        val (cfg, sess, set, fb, net) = core
        val (claiming, err, notice, countdown, startCount) = flags

        val stage = machine.stage
        val isReturnedIdle = stage == CustomerDisplayStage.IDLE_WALLPAPER || stage == CustomerDisplayStage.RETURN_TO_IDLE

        val resolvedLegacyState = when (stage) {
            CustomerDisplayStage.IDLE_WALLPAPER, CustomerDisplayStage.RETURN_TO_IDLE -> {
                val enforceHours = set?.operatingHoursEnabled == true || cfg.enforceOperatingHours
                val inHours = if (set != null && set.operatingHoursEnabled) {
                    set.isWithinOperatingHours(hourOfDay)
                } else if (cfg.enforceOperatingHours) {
                    CustomerDisplaySettings(
                        operatingHoursEnabled = true,
                        operatingStartHour = cfg.operatingStartHour,
                        operatingEndHour = cfg.operatingEndHour
                    ).isWithinOperatingHours(hourOfDay)
                } else {
                    true
                }
                if (enforceHours && !inHours) CustomerDisplayState.CLOSED_NIGHT else CustomerDisplayState.IDLE
            }
            CustomerDisplayStage.CHECKOUT_PREVIEW -> CustomerDisplayState.SHOPPING
            CustomerDisplayStage.CASH_PAYMENT -> CustomerDisplayState.PAYMENT_SELECTION
            CustomerDisplayStage.MMQR_PAYMENT -> CustomerDisplayState.MM_QR_PAYMENT
            CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> {
                if (machine.activePaymentMethod.equals("CASH", ignoreCase = true)) {
                    CustomerDisplayState.PAYMENT_SELECTION
                } else {
                    CustomerDisplayState.MM_QR_PAYMENT
                }
            }
            CustomerDisplayStage.PAYMENT_COMPLETED,
            CustomerDisplayStage.THANK_YOU -> CustomerDisplayState.PAYMENT_COMPLETED
        }

        val diagnostics = DualPosConnectionEvaluator.evaluate(
            networkStatus = net,
            firebaseState = fb,
            session = sess,
            isOwnerDevice = false,
            hasLocalPairing = cfg.hasActivePairing,
            isSyncingNow = claiming
        )

        CustomerDisplayUiState(
            config = cfg,
            session = if (isReturnedIdle) {
                sess?.copy(
                    displayState = CustomerDisplayState.IDLE.name,
                    displayStage = CustomerDisplayStage.IDLE_WALLPAPER.name,
                    items = emptyList(),
                    itemCount = 0L,
                    subtotalMmk = 0L,
                    discountMmk = 0L,
                    taxMmk = 0L,
                    serviceChargeMmk = 0L,
                    grandTotalMmk = 0L,
                    selectedPaymentMethod = "",
                    mmQrImageUrl = "",
                    mmQrStatus = "",
                    completedReceiptNumber = "",
                    completedAmountMmk = 0L
                )
            } else {
                sess
            },
            settings = set,
            effectiveDisplayState = resolvedLegacyState,
            displayStage = stage,
            paymentStatus = machine.paymentStatus,
            paymentNotice = machine.noticeMessage,
            isPaymentNoticeError = machine.isNoticeError,
            connectionDiagnostics = diagnostics,
            isClaimingToken = claiming,
            pairingError = err,
            unpairedNotice = notice,
            returnToIdleCountdownSec = countdown,
            thankYouTimerStartCount = startCount
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CustomerDisplayUiState(config = initialConfig)
    )

    init {
        if (preferencesRepository != null) {
            viewModelScope.launch {
                preferencesRepository.preferencesFlow.collect { prefs ->
                    applyLocalConfig(prefs.dualPosConfig)
                }
            }
        } else {
            applyLocalConfig(initialConfig)
        }

        // Minute clock tick so Night / Closed-Store operating hours transition automatically
        viewModelScope.launch {
            while (isActive) {
                _clockHourTick.value = currentHourOfDay()
                delay(30_000L)
            }
        }
    }

    fun applyLocalConfig(newConfig: LocalDualPosConfig) {
        _config.value = newConfig
        if (newConfig.hasActivePairing) {
            startObservingSession(
                businessId = newConfig.pairedBusinessId,
                branchId = newConfig.pairedBranchId.ifBlank { "default" },
                sessionId = newConfig.pairedSessionId
            )
        } else {
            stopObserving()
            _session.value = null
            _settings.value = null
            _machineState.value = CustomerDisplayMachineState()
        }
    }

    fun updateDeviceName(name: String) {
        val cleaned = name.trim().take(60)
        _config.value = _config.value.copy(deviceName = cleaned)
        viewModelScope.launch {
            preferencesRepository?.setDeviceName(cleaned)
        }
    }

    fun clearPairingError() {
        _pairingError.value = null
        _unpairedNotice.value = null
    }

    fun claimPairingCode(rawCodeOrQr: String, deviceNameOverride: String? = null) {
        if (_isClaimingToken.value) return
        viewModelScope.launch {
            _isClaimingToken.value = true
            _pairingError.value = null
            _unpairedNotice.value = null

            val deviceId = _config.value.deviceId.ifBlank {
                preferencesRepository?.ensureDeviceId()
                    ?: "customer_${System.currentTimeMillis()}"
            }
            val deviceName = (deviceNameOverride?.trim()?.takeIf { it.isNotBlank() }
                ?: _config.value.deviceName.ifBlank { "Customer Display Tablet" })
                .take(60)

            val result = dualPosRepository.claimPairingToken(
                rawCodeOrQr = rawCodeOrQr,
                customerDeviceId = deviceId,
                customerDeviceName = deviceName
            )
            result.onSuccess { pairedSession ->
                val updatedConfig = _config.value.copy(
                    deviceId = deviceId,
                    deviceName = deviceName,
                    deviceRole = DeviceRole.CUSTOMER_DISPLAY,
                    dualTabletEnabled = true,
                    pairedBusinessId = pairedSession.businessId,
                    pairedBusinessName = pairedSession.businessName,
                    pairedBranchId = pairedSession.branchId,
                    pairedBranchName = pairedSession.branchName,
                    pairedSessionId = pairedSession.sessionId,
                    pairedPartnerDeviceId = pairedSession.ownerDeviceId,
                    pairedPartnerName = pairedSession.ownerDeviceName
                )
                _config.value = updatedConfig
                _session.value = pairedSession
                _machineState.value = CustomerDisplayStateMachine.reduceSession(
                    CustomerDisplayMachineState(),
                    pairedSession
                )
                preferencesRepository?.savePairing(
                    businessId = pairedSession.businessId,
                    businessName = pairedSession.businessName,
                    branchId = pairedSession.branchId,
                    branchName = pairedSession.branchName,
                    sessionId = pairedSession.sessionId,
                    partnerDeviceId = pairedSession.ownerDeviceId,
                    partnerName = pairedSession.ownerDeviceName
                )
                startObservingSession(
                    businessId = pairedSession.businessId,
                    branchId = pairedSession.branchId,
                    sessionId = pairedSession.sessionId
                )
            }.onFailure { err ->
                _pairingError.value = err.message ?: "Unable to pair with Owner POS. Check the code and try again."
            }
            _isClaimingToken.value = false
        }
    }

    fun disconnectLocally() {
        stopObserving()
        _session.value = null
        _settings.value = null
        _machineState.value = CustomerDisplayMachineState()
        _returnToIdleCountdownSec.value = 0
        _config.value = _config.value.copy(
            pairedBusinessId = "",
            pairedBusinessName = "",
            pairedBranchId = "",
            pairedBranchName = "",
            pairedSessionId = "",
            pairedPartnerDeviceId = "",
            pairedPartnerName = ""
        )
        viewModelScope.launch {
            preferencesRepository?.clearPairing()
        }
    }

    fun switchRoleToOwnerPos() {
        disconnectLocally()
        viewModelScope.launch {
            preferencesRepository?.setDeviceRole(DeviceRole.OWNER_POS)
        }
    }

    fun refreshConnectivity() {
        connectivityMonitor.refresh()
        val cfg = _config.value
        if (cfg.hasActivePairing) {
            viewModelScope.launch {
                dualPosRepository.sendCustomerHeartbeat(cfg.pairedBusinessId, cfg.pairedSessionId)
            }
        }
    }

    /**
     * Explicitly processes an incoming [PosDisplaySession] snapshot through the state machine.
     * Used by the live Firestore listener and directly testable for duplicate event delivery.
     */
    fun processIncomingSession(incoming: PosDisplaySession) {
        val myDeviceId = _config.value.deviceId
        val revokedByOwner = incoming.parsedPairingStatus == PairingStatus.REVOKED ||
            (incoming.parsedPairingStatus == PairingStatus.UNPAIRED && incoming.customerDeviceId.isBlank()) ||
            (myDeviceId.isNotBlank() && incoming.customerDeviceId.isNotBlank() && incoming.customerDeviceId != myDeviceId)

        if (revokedByOwner) {
            _unpairedNotice.value = "This Customer Display was unpaired by the Owner POS. Pair again with a new code."
            disconnectLocally()
            return
        }

        val prevMachine = _machineState.value
        val nextMachine = CustomerDisplayStateMachine.reduceSession(prevMachine, incoming)
        _session.value = incoming
        _machineState.value = nextMachine

        if (nextMachine.shouldCancelThankYouTimer) {
            thankYouTimerJob?.cancel()
            thankYouTimerJob = null
            _returnToIdleCountdownSec.value = 0
        }

        if (nextMachine.shouldStartThankYouTimer && !nextMachine.duplicateEventIgnored) {
            val txKey = nextMachine.thankYouTransactionId
                ?: incoming.activeTransactionId.ifBlank { incoming.completedReceiptNumber }
            if (txKey.isNotBlank()) {
                val configuredDurationSec = (
                    _settings.value?.effectiveThankYouDurationSec
                        ?: incoming.returnToIdleDelaySec
                    ).coerceIn(
                    CustomerDisplaySettings.MIN_THANK_YOU_DURATION_SEC,
                    CustomerDisplaySettings.MAX_THANK_YOU_DURATION_SEC
                )
                startThankYouTimer(txKey, configuredDurationSec)
            }
        }
    }

    private fun startObservingSession(businessId: String, branchId: String, sessionId: String) {
        val nextSessionKey = "$businessId::$sessionId"
        if (observedSessionKey != nextSessionKey) {
            observedSessionKey = nextSessionKey
            sessionJob?.cancel()
            heartbeatJob?.cancel()

            sessionJob = viewModelScope.launch {
                dualPosRepository.observeSessionWithStatus(businessId, sessionId).collect { event ->
                    if (event.errorMessage != null) {
                        _firebaseState.value = FirebaseConnectionState.SYNC_FAILED
                        return@collect
                    }
                    _firebaseState.value = if (event.isFromCache && !connectivityMonitor.isCurrentlyOnline()) {
                        FirebaseConnectionState.FIREBASE_DISCONNECTED
                    } else {
                        FirebaseConnectionState.FIREBASE_CONNECTED
                    }

                    val incoming = event.session ?: return@collect
                    processIncomingSession(incoming)
                }
            }

            heartbeatJob = viewModelScope.launch {
                while (isActive) {
                    if (connectivityMonitor.isCurrentlyOnline()) {
                        dualPosRepository.sendCustomerHeartbeat(businessId, sessionId)
                    }
                    delay(HEARTBEAT_INTERVAL_MS)
                }
            }
        }

        val nextSettingsKey = "$businessId::${branchId.ifBlank { "default" }}"
        if (observedSettingsKey != nextSettingsKey) {
            observedSettingsKey = nextSettingsKey
            settingsJob?.cancel()
            settingsJob = viewModelScope.launch {
                dualPosRepository.observeCustomerDisplaySettings(businessId, branchId).collect { loaded ->
                    _settings.value = loaded
                }
            }
        }
    }

    private fun startThankYouTimer(txKey: String, durationSec: Int) {
        thankYouTimerJob?.cancel()
        val safeSec = durationSec.coerceIn(
            CustomerDisplaySettings.MIN_THANK_YOU_DURATION_SEC,
            CustomerDisplaySettings.MAX_THANK_YOU_DURATION_SEC
        )
        _thankYouTimerStartCount.value = _thankYouTimerStartCount.value + 1
        thankYouTimerJob = viewModelScope.launch {
            for (remaining in safeSec downTo 1) {
                _returnToIdleCountdownSec.value = remaining
                delay(1_000L)
            }
            _returnToIdleCountdownSec.value = 0
            _machineState.value = CustomerDisplayStateMachine.onThankYouTimerCompleted(
                current = _machineState.value,
                forTransactionId = txKey
            )
        }
    }

    private fun stopObserving() {
        observedSessionKey = null
        observedSettingsKey = null
        sessionJob?.cancel()
        settingsJob?.cancel()
        heartbeatJob?.cancel()
        thankYouTimerJob?.cancel()
    }

    override fun onCleared() {
        stopObserving()
        super.onCleared()
    }

    private fun currentHourOfDay(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    private data class Tuple5<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    class Factory(
        private val dualPosRepository: DualPosDataSource,
        private val preferencesRepository: PreferencesRepository,
        private val connectivityMonitor: ConnectivityMonitor
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CustomerDisplayViewModel(
                dualPosRepository = dualPosRepository,
                preferencesRepository = preferencesRepository,
                connectivityMonitor = connectivityMonitor
            ) as T
        }
    }

    companion object {
        private const val HEARTBEAT_INTERVAL_MS = 15_000L
    }
}
