package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

enum class InternetConnectionState {
    INTERNET_AVAILABLE,
    INTERNET_UNAVAILABLE
}

enum class FirebaseConnectionState {
    FIREBASE_CONNECTED,
    FIREBASE_DISCONNECTED,
    SYNCING,
    SYNC_FAILED
}

enum class ActiveNetworkType {
    WIFI,
    CELLULAR,
    ETHERNET,
    VPN,
    OTHER,
    NONE
}

data class NetworkStatusSnapshot(
    val internetState: InternetConnectionState = InternetConnectionState.INTERNET_UNAVAILABLE,
    val activeNetworkType: ActiveNetworkType = ActiveNetworkType.NONE,
    val hasInternetCapability: Boolean = false,
    val hasValidatedCapability: Boolean = false
) {
    val isInternetAvailable: Boolean
        get() = internetState == InternetConnectionState.INTERNET_AVAILABLE
}

interface ConnectivityMonitor {
    val networkStatus: StateFlow<NetworkStatusSnapshot>
    val isOnline: StateFlow<Boolean>
    fun isCurrentlyOnline(): Boolean
    fun refresh(): NetworkStatusSnapshot
    fun stop() {}
}

class StaticConnectivityMonitor(initialOnline: Boolean = true) : ConnectivityMonitor {
    private val _networkStatus = MutableStateFlow(snapshotForBoolean(initialOnline))
    override val networkStatus: StateFlow<NetworkStatusSnapshot> = _networkStatus.asStateFlow()

    private val _isOnline = MutableStateFlow(initialOnline)
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    override fun isCurrentlyOnline(): Boolean = _isOnline.value

    override fun refresh(): NetworkStatusSnapshot = _networkStatus.value

    fun setOnline(online: Boolean, networkType: ActiveNetworkType = if (online) ActiveNetworkType.WIFI else ActiveNetworkType.NONE) {
        setNetworkStatus(
            NetworkStatusSnapshot(
                internetState = if (online) InternetConnectionState.INTERNET_AVAILABLE else InternetConnectionState.INTERNET_UNAVAILABLE,
                activeNetworkType = networkType,
                hasInternetCapability = online,
                hasValidatedCapability = online
            )
        )
    }

    fun setNetworkStatus(snapshot: NetworkStatusSnapshot) {
        _networkStatus.value = snapshot
        _isOnline.value = snapshot.isInternetAvailable
    }

    private companion object {
        fun snapshotForBoolean(online: Boolean): NetworkStatusSnapshot = NetworkStatusSnapshot(
            internetState = if (online) InternetConnectionState.INTERNET_AVAILABLE else InternetConnectionState.INTERNET_UNAVAILABLE,
            activeNetworkType = if (online) ActiveNetworkType.WIFI else ActiveNetworkType.NONE,
            hasInternetCapability = online,
            hasValidatedCapability = online
        )
    }
}

/**
 * Real-time Android connectivity monitor using [ConnectivityManager.registerDefaultNetworkCallback].
 *
 * Strictly requires BOTH [NetworkCapabilities.NET_CAPABILITY_INTERNET] AND
 * [NetworkCapabilities.NET_CAPABILITY_VALIDATED] before reporting [InternetConnectionState.INTERNET_AVAILABLE].
 * Wi-Fi connected without validated internet (e.g., captive portal or dead router) is reported as
 * [InternetConnectionState.INTERNET_UNAVAILABLE].
 */
class AndroidConnectivityMonitor(context: Context) : ConnectivityMonitor {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val isRegistered = AtomicBoolean(false)

    private val initialSnapshot = computeCurrentSnapshot()
    private val _networkStatus = MutableStateFlow(initialSnapshot)
    override val networkStatus: StateFlow<NetworkStatusSnapshot> = _networkStatus.asStateFlow()

    private val _isOnline = MutableStateFlow(initialSnapshot.isInternetAvailable)
    override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val snapshot = computeSnapshotForNetwork(network) ?: computeCurrentSnapshot()
            publishSnapshot(snapshot, trigger = "onAvailable")
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val active = connectivityManager?.activeNetwork
            // Track the default/active network capabilities directly so we never read stale cache
            if (active == null || active == network) {
                publishSnapshot(evaluateCapabilities(networkCapabilities), trigger = "onCapabilitiesChanged")
            } else {
                publishSnapshot(computeCurrentSnapshot(), trigger = "onCapabilitiesChanged_nonDefault")
            }
        }

        override fun onLost(network: Network) {
            val cm = connectivityManager
            val active = cm?.activeNetwork
            val snapshot = if (active == null || active == network) {
                // Default network was just lost; report unavailable unless another active network already replaced it
                OFFLINE_SNAPSHOT
            } else {
                // Another default network (e.g., Cellular after Wi-Fi drop) is already active
                computeSnapshotForNetwork(active) ?: OFFLINE_SNAPSHOT
            }
            publishSnapshot(snapshot, trigger = "onLost")
        }

        override fun onUnavailable() {
            publishSnapshot(OFFLINE_SNAPSHOT, trigger = "onUnavailable")
        }
    }

    init {
        registerCallbackIfNeeded()
        logDiagnostics(initialSnapshot, trigger = "init")
    }

    private fun registerCallbackIfNeeded() {
        val cm = connectivityManager ?: return
        if (isRegistered.compareAndSet(false, true)) {
            runCatching {
                // minSdk is 24, so registerDefaultNetworkCallback is always available and tracks
                // the system default route cleanly across Wi-Fi <-> Cellular handoffs.
                cm.registerDefaultNetworkCallback(callback)
            }.onFailure { err ->
                isRegistered.set(false)
                Log.w(TAG, "Failed to register default NetworkCallback: ${err.javaClass.simpleName}")
            }
        }
    }

    override fun isCurrentlyOnline(): Boolean = refresh().isInternetAvailable

    override fun refresh(): NetworkStatusSnapshot {
        // Re-register if system previously failed during init
        registerCallbackIfNeeded()
        val liveSnapshot = computeCurrentSnapshot()
        publishSnapshot(liveSnapshot, trigger = "refresh")
        return liveSnapshot
    }

    override fun stop() {
        if (isRegistered.compareAndSet(true, false)) {
            runCatching {
                connectivityManager?.unregisterNetworkCallback(callback)
            }.onFailure { err ->
                Log.w(TAG, "Failed to unregister NetworkCallback: ${err.javaClass.simpleName}")
            }
        }
    }

    private fun publishSnapshot(snapshot: NetworkStatusSnapshot, trigger: String) {
        val previous = _networkStatus.value
        _networkStatus.value = snapshot
        _isOnline.value = snapshot.isInternetAvailable
        if (previous != snapshot || trigger == "refresh") {
            logDiagnostics(snapshot, trigger)
        }
    }

    private fun computeCurrentSnapshot(): NetworkStatusSnapshot {
        val cm = connectivityManager ?: return OFFLINE_SNAPSHOT
        return runCatching {
            val activeNetwork = cm.activeNetwork ?: return OFFLINE_SNAPSHOT
            val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return OFFLINE_SNAPSHOT
            evaluateCapabilities(capabilities)
        }.getOrDefault(OFFLINE_SNAPSHOT)
    }

    private fun computeSnapshotForNetwork(network: Network): NetworkStatusSnapshot? {
        val cm = connectivityManager ?: return null
        return runCatching {
            val capabilities = cm.getNetworkCapabilities(network) ?: return null
            evaluateCapabilities(capabilities)
        }.getOrNull()
    }

    private fun evaluateCapabilities(capabilities: NetworkCapabilities): NetworkStatusSnapshot {
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val hasValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val networkType = resolveNetworkType(capabilities)
        val isUsableInternet = hasInternet && hasValidated && networkType != ActiveNetworkType.NONE
        return NetworkStatusSnapshot(
            internetState = if (isUsableInternet) {
                InternetConnectionState.INTERNET_AVAILABLE
            } else {
                InternetConnectionState.INTERNET_UNAVAILABLE
            },
            activeNetworkType = networkType,
            hasInternetCapability = hasInternet,
            hasValidatedCapability = hasValidated
        )
    }

    private fun resolveNetworkType(capabilities: NetworkCapabilities): ActiveNetworkType = when {
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> ActiveNetworkType.WIFI
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> ActiveNetworkType.CELLULAR
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> ActiveNetworkType.ETHERNET
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> ActiveNetworkType.VPN
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> ActiveNetworkType.OTHER
        else -> ActiveNetworkType.NONE
    }

    private fun logDiagnostics(snapshot: NetworkStatusSnapshot, trigger: String) {
        Log.i(
            TAG,
            "Network[$trigger] type=${snapshot.activeNetworkType} " +
                "NET_CAPABILITY_INTERNET=${snapshot.hasInternetCapability} " +
                "NET_CAPABILITY_VALIDATED=${snapshot.hasValidatedCapability} " +
                "state=${snapshot.internetState}"
        )
    }

    companion object {
        private const val TAG = "MyPosConnectivity"
        val OFFLINE_SNAPSHOT = NetworkStatusSnapshot(
            internetState = InternetConnectionState.INTERNET_UNAVAILABLE,
            activeNetworkType = ActiveNetworkType.NONE,
            hasInternetCapability = false,
            hasValidatedCapability = false
        )
    }
}
