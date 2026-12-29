package com.example.dualpos

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.sync.FirebaseConnectionState
import com.example.sync.NetworkStatusSnapshot
import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Safe Always-On Display effect using strictly [WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON].
 *
 * SAFETY GUARANTEES:
 * - NEVER disables Android navigation (Home, Back, Recents remain fully accessible).
 * - NEVER forces immersive fullscreen or kiosk mode.
 * - NEVER enables Device Owner Lock Task Mode or Android Screen Pinning automatically.
 * - Immediately restores normal Android screen timeout when disabled, paused, backgrounded, or disposed.
 */
@Composable
fun AlwaysOnDisplayEffect(
    enabled: Boolean,
    brightnessOverride: Float = -1f
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }

    DisposableEffect(activity, lifecycleOwner, enabled, brightnessOverride) {
        fun applyKeepAwake(keepAwake: Boolean) {
            val window = activity?.window ?: return
            if (keepAwake) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val attrs = window.attributes
            val desiredBrightness = if (keepAwake && brightnessOverride in 0.15f..1.0f) {
                brightnessOverride
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            if (attrs.screenBrightness != desiredBrightness) {
                attrs.screenBrightness = desiredBrightness
                window.attributes = attrs
            }
        }

        // Apply immediately only if lifecycle is currently active (RESUMED or STARTED)
        val isActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        applyKeepAwake(enabled && isActive)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> applyKeepAwake(enabled)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> applyKeepAwake(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            applyKeepAwake(false)
        }
    }
}

/**
 * Subtle periodic pixel-shift offset (±6.dp) to help prevent OLED/LCD static burn-in
 * when the Customer Display tablet remains on for long retail shifts.
 */
@Composable
fun rememberBurnInProtectionOffset(
    enabled: Boolean = true,
    intervalMs: Long = 45_000L
): DpOffset {
    var stepIndex by remember { mutableStateOf(0) }
    val pattern = remember {
        listOf(
            DpOffset(0.dp, 0.dp),
            DpOffset(4.dp, 2.dp),
            DpOffset(6.dp, -3.dp),
            DpOffset(2.dp, -5.dp),
            DpOffset(-4.dp, -2.dp),
            DpOffset(-6.dp, 3.dp),
            DpOffset(-2.dp, 5.dp)
        )
    }

    LaunchedEffect(enabled, intervalMs) {
        if (!enabled) {
            stepIndex = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(intervalMs)
            stepIndex = (stepIndex + 1) % pattern.size
        }
    }

    return if (enabled) pattern[stepIndex] else DpOffset(0.dp, 0.dp)
}

enum class AndroidNavMode {
    GESTURE,
    THREE_BUTTON,
    UNKNOWN
}

enum class AppPinRuntimeState {
    NOT_PINNED,
    SCREEN_PINNED,
    LOCK_TASK_MANAGED
}

/**
 * Safe helper for Android's optional, user-approved Screen Pinning (App Pinning).
 *
 * IMPORTANT SECURITY & USABILITY RULES:
 * - NEVER called automatically or silently on startup or Always-On toggle.
 * - Must ONLY be invoked after explicit owner explanation and confirmation.
 * - NEVER activates Device Owner Lock Task Mode.
 * - Honestly reflects Android OS security: if Android system screen pinning is configured to require
 *   device lock screen credentials, the user must unpin via Android's native gesture/buttons.
 */
object ScreenPinningHelper {

    fun getPinState(context: Context?): AppPinRuntimeState {
        if (context == null) return AppPinRuntimeState.NOT_PINNED
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return AppPinRuntimeState.NOT_PINNED
        return runCatching {
            when (am.lockTaskModeState) {
                ActivityManager.LOCK_TASK_MODE_PINNED -> AppPinRuntimeState.SCREEN_PINNED
                ActivityManager.LOCK_TASK_MODE_LOCKED -> AppPinRuntimeState.LOCK_TASK_MANAGED
                else -> AppPinRuntimeState.NOT_PINNED
            }
        }.getOrDefault(AppPinRuntimeState.NOT_PINNED)
    }

    fun isCurrentlyPinned(context: Context?): Boolean =
        getPinState(context) != AppPinRuntimeState.NOT_PINNED

    fun detectNavigationMode(context: Context?): AndroidNavMode {
        if (context == null) return AndroidNavMode.UNKNOWN
        return runCatching {
            // Android standard Settings.Secure "navigation_mode": 0 = 3-button, 1 = 2-button, 2 = gestures
            val mode = Settings.Secure.getInt(context.contentResolver, "navigation_mode", -1)
            when (mode) {
                2 -> AndroidNavMode.GESTURE
                0, 1 -> AndroidNavMode.THREE_BUTTON
                else -> AndroidNavMode.UNKNOWN
            }
        }.getOrDefault(AndroidNavMode.UNKNOWN)
    }

    fun isSamsungDevice(): Boolean =
        Build.MANUFACTURER.equals("samsung", ignoreCase = true) ||
            Build.BRAND.equals("samsung", ignoreCase = true)

    /**
     * Requests standard Android Screen Pinning ONLY after explicit owner approval.
     * Android itself displays its system confirmation dialog before pinning.
     */
    fun requestUserApprovedScreenPinning(activity: Activity?): Boolean {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return false
        return runCatching {
            activity.startLockTask()
            true
        }.getOrDefault(false)
    }

    /**
     * Requests exit from standard lock task if permitted by Android OS.
     * Note: Android OS may still require the user's native unpin gesture / lock screen PIN.
     */
    fun requestUnpin(activity: Activity?): Boolean {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return false
        return runCatching {
            activity.stopLockTask()
            true
        }.getOrDefault(false)
    }

    /**
     * Opens Android system Security settings so the owner can enable/disable Android's built-in
     * "Pin app" / "App pinning" toggle safely.
     */
    fun openAndroidPinningSettings(context: Context?): Boolean {
        if (context == null) return false
        val intents = listOf(
            Intent(Settings.ACTION_SECURITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }
}

/**
 * Salted SHA-256 hashing for My POS's own optional 4–6 digit Owner PIN protecting app settings
 * (such as App Pin/Unpin controls and switching tablet roles). Never stores plaintext PINs.
 */
object OwnerPinSecurity {
    private val random = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in 4..6 && pin.all { it.isDigit() }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$salt:mypos_owner_pin_v1:$pin".toByteArray(Charsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, expectedHash: String, salt: String): Boolean {
        if (expectedHash.isBlank() || salt.isBlank() || pin.isBlank()) return false
        val actual = hashPin(pin, salt)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8)
        )
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Detailed dual-tablet connection summary that cleanly separates:
 * 1. Device Internet availability (Android ConnectivityManager + NET_CAPABILITY_VALIDATED)
 * 2. Cloud Firestore real-time stream health
 * 3. Paired partner device presence & heartbeat freshness
 */
data class DualPosConnectionDiagnostics(
    val status: DualPosConnectionStatus,
    val internetAvailable: Boolean,
    val firebaseState: FirebaseConnectionState,
    val pairingStatus: PairingStatus,
    val partnerName: String,
    val detailMessageEn: String,
    val detailMessageMy: String
)

object DualPosConnectionEvaluator {
    private const val HEARTBEAT_STALE_MS = 65_000L

    fun evaluate(
        networkStatus: NetworkStatusSnapshot,
        firebaseState: FirebaseConnectionState,
        session: PosDisplaySession?,
        isOwnerDevice: Boolean,
        hasLocalPairing: Boolean,
        isSyncingNow: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): DualPosConnectionDiagnostics {
        val internetOk = networkStatus.isInternetAvailable
        val pairingStatus = session?.parsedPairingStatus ?: if (hasLocalPairing) PairingStatus.PAIRED else PairingStatus.UNPAIRED
        val partnerName = if (isOwnerDevice) {
            session?.customerDeviceName.orEmpty().ifBlank { "Customer Display" }
        } else {
            session?.ownerDeviceName.orEmpty().ifBlank { "Owner POS" }
        }

        if (!internetOk) {
            return DualPosConnectionDiagnostics(
                status = DualPosConnectionStatus.DISCONNECTED,
                internetAvailable = false,
                firebaseState = FirebaseConnectionState.FIREBASE_DISCONNECTED,
                pairingStatus = pairingStatus,
                partnerName = partnerName,
                detailMessageEn = "Device internet is offline. Local cart is preserved and will resync automatically.",
                detailMessageMy = "အင်တာနက် ပြတ်တောက်နေပါသည်။ စျေးဝယ်စာရင်းကို သိမ်းဆည်းထားပြီး ပြန်လည်ချိတ်ဆက်ပေးပါမည်။"
            )
        }

        if (firebaseState == FirebaseConnectionState.SYNC_FAILED || firebaseState == FirebaseConnectionState.FIREBASE_DISCONNECTED) {
            return DualPosConnectionDiagnostics(
                status = DualPosConnectionStatus.RECONNECTING,
                internetAvailable = true,
                firebaseState = firebaseState,
                pairingStatus = pairingStatus,
                partnerName = partnerName,
                detailMessageEn = "Internet is available, but Firebase real-time sync is reconnecting.",
                detailMessageMy = "အင်တာနက်ရှိသော်လည်း Firebase Real-Time ချိတ်ဆက်မှု ပြန်လည်ချိတ်ဆက်နေပါသည်။"
            )
        }

        if (pairingStatus == PairingStatus.REVOKED || pairingStatus == PairingStatus.UNPAIRED) {
            return DualPosConnectionDiagnostics(
                status = DualPosConnectionStatus.DISCONNECTED,
                internetAvailable = true,
                firebaseState = firebaseState,
                pairingStatus = pairingStatus,
                partnerName = partnerName,
                detailMessageEn = "Not paired with a partner tablet.",
                detailMessageMy = "တက်ဘလက် ချိတ်ဆက်ထားခြင်း မရှိသေးပါ။"
            )
        }

        if (pairingStatus == PairingStatus.PAIRING_PENDING) {
            return DualPosConnectionDiagnostics(
                status = DualPosConnectionStatus.RECONNECTING,
                internetAvailable = true,
                firebaseState = firebaseState,
                pairingStatus = pairingStatus,
                partnerName = partnerName,
                detailMessageEn = "Waiting for Customer Display tablet to claim pairing code.",
                detailMessageMy = "Customer Display တက်ဘလက် ချိတ်ဆက်မှုကို စောင့်ဆိုင်းနေပါသည်။"
            )
        }

        if (isSyncingNow || firebaseState == FirebaseConnectionState.SYNCING) {
            return DualPosConnectionDiagnostics(
                status = DualPosConnectionStatus.SYNCING,
                internetAvailable = true,
                firebaseState = FirebaseConnectionState.SYNCING,
                pairingStatus = pairingStatus,
                partnerName = partnerName,
                detailMessageEn = "Syncing live checkout state with $partnerName...",
                detailMessageMy = "$partnerName နှင့် တိုက်ရိုက် Sync လုပ်နေပါသည်..."
            )
        }

        val partnerHeartbeat = if (isOwnerDevice) {
            session?.customerLastHeartbeatMs ?: 0L
        } else {
            session?.ownerLastHeartbeatMs ?: 0L
        }
        val heartbeatRecent = partnerHeartbeat == 0L || (nowMs - partnerHeartbeat) <= HEARTBEAT_STALE_MS
        if (!heartbeatRecent) {
            return DualPosConnectionDiagnostics(
                status = DualPosConnectionStatus.RECONNECTING,
                internetAvailable = true,
                firebaseState = firebaseState,
                pairingStatus = pairingStatus,
                partnerName = partnerName,
                detailMessageEn = "Connected to Firebase; waiting for $partnerName heartbeat.",
                detailMessageMy = "Firebase ချိတ်ဆက်ပြီးပါပြီ — $partnerName မှ တုံ့ပြန်မှု စောင့်နေပါသည်။"
            )
        }

        return DualPosConnectionDiagnostics(
            status = DualPosConnectionStatus.CONNECTED,
            internetAvailable = true,
            firebaseState = FirebaseConnectionState.FIREBASE_CONNECTED,
            pairingStatus = pairingStatus,
            partnerName = partnerName,
            detailMessageEn = "Connected in real time with $partnerName.",
            detailMessageMy = "$partnerName နှင့် တိုက်ရိုက်ချိတ်ဆက်ထားပါသည်။"
        )
    }
}
