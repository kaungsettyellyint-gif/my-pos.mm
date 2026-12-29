package com.example.updates

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data class UpdateAvailable(
        val isImmediate: Boolean,
        val availableVersionCode: Int,
        val updatePriority: Int,
        val stalenessDays: Int?
    ) : AppUpdateUiState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytesToDownload: Long
    ) : AppUpdateUiState {
        val progress: Float
            get() = if (totalBytesToDownload > 0L) {
                (bytesDownloaded.toFloat() / totalBytesToDownload.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }
    data object ReadyToInstall : AppUpdateUiState
    data class InfoMessage(val message: String, val isError: Boolean = false) : AppUpdateUiState
}

/**
 * Pure policy helper for choosing between official Google Play Flexible and Immediate update flows.
 */
object PlayUpdatePolicy {
    const val CRITICAL_PRIORITY_THRESHOLD = 4
    const val IMMEDIATE_STALENESS_DAYS_THRESHOLD = 7

    /**
     * Returns [AppUpdateType.IMMEDIATE] for critical/high-priority or stale updates,
     * [AppUpdateType.FLEXIBLE] for standard updates, or null if neither is permitted.
     */
    fun selectUpdateType(
        updatePriority: Int,
        stalenessDays: Int?,
        isImmediateAllowed: Boolean,
        isFlexibleAllowed: Boolean
    ): Int? {
        val requiresImmediate = updatePriority >= CRITICAL_PRIORITY_THRESHOLD ||
            (stalenessDays != null && stalenessDays >= IMMEDIATE_STALENESS_DAYS_THRESHOLD)
        return when {
            requiresImmediate && isImmediateAllowed -> AppUpdateType.IMMEDIATE
            isFlexibleAllowed -> AppUpdateType.FLEXIBLE
            isImmediateAllowed -> AppUpdateType.IMMEDIATE
            else -> null
        }
    }
}

/**
 * Official Google Play In-App Updates API controller for My POS.
 *
 * Strictly uses Google Play's [AppUpdateManager] — never downloads external APKs
 * or bypasses Android installation security.
 */
class PlayAppUpdateController(
    context: Context,
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(context.applicationContext)
) {
    private val _uiState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var latestAppUpdateInfo: AppUpdateInfo? = null
    private var selectedUpdateType: Int? = null
    private var listenerRegistered = false

    private val installStateListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.DOWNLOADING -> {
                _uiState.value = AppUpdateUiState.Downloading(
                    bytesDownloaded = state.bytesDownloaded(),
                    totalBytesToDownload = state.totalBytesToDownload()
                )
            }
            InstallStatus.DOWNLOADED -> {
                _uiState.value = AppUpdateUiState.ReadyToInstall
            }
            InstallStatus.INSTALLED -> {
                _uiState.value = AppUpdateUiState.Idle
            }
            InstallStatus.CANCELED -> {
                _uiState.value = AppUpdateUiState.Idle
            }
            InstallStatus.FAILED -> {
                _uiState.value = AppUpdateUiState.InfoMessage(
                    message = "Update download failed (code ${state.installErrorCode()}). Please try again later.",
                    isError = true
                )
            }
            else -> Unit
        }
    }

    fun startObserving() {
        if (!listenerRegistered) {
            runCatching {
                appUpdateManager.registerListener(installStateListener)
                listenerRegistered = true
            }.onFailure { err ->
                Log.w(TAG, "Unable to register Play AppUpdate listener", err)
            }
        }
    }

    fun stopObserving() {
        if (listenerRegistered) {
            runCatching {
                appUpdateManager.unregisterListener(installStateListener)
            }
            listenerRegistered = false
        }
    }

    fun checkForUpdate(
        userInitiated: Boolean = false,
        upToDateMessage: String = "You are on the latest version",
        onImmediateReady: ((AppUpdateInfo) -> Unit)? = null
    ) {
        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    handleAppUpdateInfo(
                        info = info,
                        userInitiated = userInitiated,
                        upToDateMessage = upToDateMessage,
                        onImmediateReady = onImmediateReady
                    )
                }
                .addOnFailureListener { err ->
                    Log.i(TAG, "Play In-App Update check unavailable on this install: ${err.localizedMessage}")
                    if (userInitiated) {
                        _uiState.value = AppUpdateUiState.InfoMessage(
                            message = upToDateMessage,
                            isError = false
                        )
                    }
                }
        }.onFailure { err ->
            Log.w(TAG, "Play In-App Update check failed", err)
            if (userInitiated) {
                _uiState.value = AppUpdateUiState.InfoMessage(
                    message = upToDateMessage,
                    isError = false
                )
            }
        }
    }

    fun resumeIfNeeded(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        runCatching {
            appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
                when {
                    info.installStatus() == InstallStatus.DOWNLOADED -> {
                        _uiState.value = AppUpdateUiState.ReadyToInstall
                    }
                    info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> {
                        launchUpdateFlow(info, AppUpdateType.IMMEDIATE, launcher)
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Play In-App Update resume check skipped", err)
        }
    }

    private fun handleAppUpdateInfo(
        info: AppUpdateInfo,
        userInitiated: Boolean,
        upToDateMessage: String,
        onImmediateReady: ((AppUpdateInfo) -> Unit)?
    ) {
        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            latestAppUpdateInfo = info
            _uiState.value = AppUpdateUiState.ReadyToInstall
            return
        }

        if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
            val priority = info.updatePriority()
            val staleness = info.clientVersionStalenessDays()
            val type = PlayUpdatePolicy.selectUpdateType(
                updatePriority = priority,
                stalenessDays = staleness,
                isImmediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
                isFlexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            )
            if (type != null) {
                latestAppUpdateInfo = info
                selectedUpdateType = type
                if (type == AppUpdateType.IMMEDIATE && onImmediateReady != null) {
                    onImmediateReady(info)
                }
                _uiState.value = AppUpdateUiState.UpdateAvailable(
                    isImmediate = type == AppUpdateType.IMMEDIATE,
                    availableVersionCode = info.availableVersionCode(),
                    updatePriority = priority,
                    stalenessDays = staleness
                )
                return
            }
        }

        if (userInitiated) {
            _uiState.value = AppUpdateUiState.InfoMessage(
                message = upToDateMessage,
                isError = false
            )
        }
    }

    fun startSelectedUpdate(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val info = latestAppUpdateInfo ?: return
        val type = selectedUpdateType ?: AppUpdateType.FLEXIBLE
        launchUpdateFlow(info, type, launcher)
    }

    fun launchUpdateFlow(
        info: AppUpdateInfo,
        updateType: Int,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        runCatching {
            val options = AppUpdateOptions.newBuilder(updateType).build()
            appUpdateManager.startUpdateFlowForResult(info, launcher, options)
        }.onFailure { err ->
            Log.w(TAG, "Unable to start Google Play update flow", err)
            _uiState.value = AppUpdateUiState.InfoMessage(
                message = "Unable to launch Google Play update flow. Please try again from Play Store.",
                isError = true
            )
        }
    }

    fun handleActivityResult(resultCode: Int) {
        when (resultCode) {
            Activity.RESULT_OK -> {
                // Play Core handles installation/download progress via InstallStateUpdatedListener
            }
            Activity.RESULT_CANCELED -> {
                if (selectedUpdateType == AppUpdateType.IMMEDIATE) {
                    _uiState.value = AppUpdateUiState.InfoMessage(
                        message = "Critical update was postponed. Please update My POS to stay up to date.",
                        isError = false
                    )
                } else {
                    _uiState.value = AppUpdateUiState.Idle
                }
            }
            else -> {
                _uiState.value = AppUpdateUiState.InfoMessage(
                    message = "Update could not be completed. Please retry later.",
                    isError = true
                )
            }
        }
    }

    fun completeFlexibleUpdate() {
        runCatching {
            appUpdateManager.completeUpdate()
        }.onFailure { err ->
            Log.w(TAG, "Unable to complete downloaded flexible update", err)
        }
    }

    fun dismissPrompt() {
        _uiState.value = AppUpdateUiState.Idle
    }

    companion object {
        private const val TAG = "PlayAppUpdateController"
    }
}
