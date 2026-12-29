package com.example.dualpos

import android.net.Uri
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class DeviceRole {
    UNSELECTED,
    OWNER_POS,
    CUSTOMER_DISPLAY;

    companion object {
        fun fromRaw(raw: String?): DeviceRole =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: UNSELECTED
    }
}

/**
 * Legacy coarse display state kept for 100% Firestore backwards compatibility with existing paired devices.
 */
enum class CustomerDisplayState {
    IDLE,
    SHOPPING,
    PAYMENT_SELECTION,
    MM_QR_PAYMENT,
    PAYMENT_COMPLETED,
    CLOSED_NIGHT;

    companion object {
        fun fromRaw(raw: String?): CustomerDisplayState =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: IDLE
    }
}

/**
 * Granular Customer Display state machine stages:
 * IDLE_WALLPAPER -> CHECKOUT_PREVIEW -> (CASH_PAYMENT | MMQR_PAYMENT) ->
 * WAITING_FOR_CONFIRMATION -> PAYMENT_COMPLETED -> THANK_YOU -> RETURN_TO_IDLE -> IDLE_WALLPAPER
 */
enum class CustomerDisplayStage {
    IDLE_WALLPAPER,
    CHECKOUT_PREVIEW,
    CASH_PAYMENT,
    MMQR_PAYMENT,
    WAITING_FOR_CONFIRMATION,
    PAYMENT_COMPLETED,
    THANK_YOU,
    RETURN_TO_IDLE;

    companion object {
        fun fromRaw(raw: String?): CustomerDisplayStage? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

/**
 * Structured real-time event types synchronized between Owner POS and Customer Display tablets.
 */
enum class DualPosEventType {
    CART_UPDATED,
    CHECKOUT_OPENED,
    PAYMENT_METHOD_SELECTED,
    CASH_SELECTED,
    MMQR_SELECTED,
    PAYMENT_PENDING,
    PAYMENT_COMPLETED,
    PAYMENT_FAILED,
    PAYMENT_CANCELLED,
    THANK_YOU_STARTED,
    RETURN_TO_IDLE;

    companion object {
        fun fromRaw(raw: String?): DualPosEventType? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

/**
 * Strongly typed real-time event envelope carried on every session sync update.
 */
data class DualPosRealtimeEvent(
    val businessId: String,
    val branchId: String,
    val devicePairId: String,
    val sessionId: String,
    val transactionId: String,
    val eventId: String,
    val eventType: DualPosEventType,
    val timestamp: Long,
    val payloadVersion: Int = CURRENT_PAYLOAD_VERSION,
    val eventSequence: Long = 0L,
    val serverConfirmed: Boolean = false,
    val statusMessage: String = ""
) {
    companion object {
        const val CURRENT_PAYLOAD_VERSION = 2
    }
}

enum class PairingStatus {
    UNPAIRED,
    PAIRING_PENDING,
    PAIRED,
    REVOKED;

    companion object {
        fun fromRaw(raw: String?): PairingStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: UNPAIRED
    }
}

enum class DualPosConnectionStatus {
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
    SYNCING
}

enum class WallpaperThemeStyle(
    val displayLabelEn: String,
    val displayLabelMy: String,
    val defaultPrimaryHex: String,
    val defaultSecondaryHex: String
) {
    MIDNIGHT_GOLD("Midnight Navy & Gold", "ညဉ့်နက်ရွှေရောင်", "#0B1528", "#F4C430"),
    EMERALD_LUXE("Emerald Pavilion", "မြစိမ်းရောင်", "#082C26", "#10B981"),
    ROYAL_NAVY("Royal Sapphire", "နီလာပြာရောင်", "#0B2447", "#38BDF8"),
    WARM_CREAM("Warm Retail Ivory", "နွေးထွေးဆင်စွယ်ရောင်", "#FBF7EF", "#1D4ED8");

    companion object {
        fun fromRaw(raw: String?): WallpaperThemeStyle =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MIDNIGHT_GOLD
    }
}

enum class ThankYouAnimationStyle(
    val labelEn: String,
    val labelMy: String
) {
    NEON_RING_CHECK("Neon Cyan Ring & Check", "နီယွန်အပြာ စက်ဝိုင်းအမှန်ခြစ်"),
    AURORA_SWEEP("Aurora Light Sweep", "အလင်းတန်းဖြတ်ပြေး အမှန်ခြစ်"),
    PULSE_GLOW("Electric Pulse Glow", "လျှပ်စစ်ပြာ အလင်းခုန်နှုန်း"),
    MINIMAL_FADE("Minimal Glass Fade", "ရိုးရှင်းမှန်ကြည် Fade");

    companion object {
        fun fromRaw(raw: String?): ThankYouAnimationStyle =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NEON_RING_CHECK
    }
}

enum class ThankYouBackgroundTheme(
    val labelEn: String,
    val labelMy: String,
    val topHex: String,
    val midHex: String,
    val bottomHex: String
) {
    DEEP_NAVY_NEON("Deep Navy Neon", "နက်ပြာ နီယွန်", "#050E1E", "#0A1E3D", "#040A16"),
    ELECTRIC_SAPPHIRE("Electric Sapphire", "လျှပ်စစ်နီလာပြာ", "#061530", "#0C2D5E", "#051024"),
    MIDNIGHT_AURORA("Midnight Cyan Aurora", "သန်းခေါင်စိမ်းပြာ", "#041422", "#092B42", "#040E1A"),
    ROYAL_GLASS("Royal Glass Navy", "တော်ဝင်နက်ပြာ", "#09122B", "#14244C", "#060C1D");

    companion object {
        fun fromRaw(raw: String?): ThankYouBackgroundTheme =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: DEEP_NAVY_NEON
    }
}

enum class ThankYouAnimationIntensity(
    val labelEn: String,
    val labelMy: String,
    val factor: Float
) {
    SUBTLE("Subtle", "ညင်သာ", 0.55f),
    BALANCED("Balanced", "မျှတ", 1.0f),
    VIBRANT("Vibrant", "တောက်ပ", 1.35f);

    companion object {
        fun fromRaw(raw: String?): ThankYouAnimationIntensity =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: BALANCED
    }
}

enum class CustomerDisplayLanguage {
    BILINGUAL,
    MY,
    EN;

    companion object {
        fun fromRaw(raw: String?): CustomerDisplayLanguage =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: BILINGUAL
    }
}

/**
 * Customer-safe cart line synced to the Customer Display tablet.
 * STRICT PRIVACY: Never includes purchase cost, profit margins, stock counts, or internal SKU costs.
 */
@Keep
@IgnoreExtraProperties
data class CustomerCartLine(
    val productId: String = "",
    val productName: String = "",
    val imageUri: String = "",
    val quantity: Long = 0L,
    val unitPriceMmk: Long = 0L,
    val lineTotalMmk: Long = 0L
)

/**
 * Real-time checkout session shared strictly between one paired Owner POS tablet and one Customer Display tablet.
 * Scoped to a single (businessId, branchId, sessionId).
 */
@Keep
@IgnoreExtraProperties
data class PosDisplaySession(
    @DocumentId val id: String = "",
    val sessionId: String = "",
    val businessId: String = "",
    val branchId: String = "",
    val branchName: String = "",
    val businessName: String = "",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val authorizedCustomerUids: List<String> = emptyList(),
    val ownerDeviceId: String = "",
    val ownerDeviceName: String = "",
    val customerDeviceId: String = "",
    val customerDeviceName: String = "",
    val devicePairId: String = "",
    val pairingStatus: String = PairingStatus.UNPAIRED.name,
    val activePairingCode: String = "",
    val displayState: String = CustomerDisplayState.IDLE.name,
    val displayStage: String = CustomerDisplayStage.IDLE_WALLPAPER.name,
    val activeTransactionId: String = "",
    val lastEventId: String = "",
    val lastEventType: String = "",
    val lastEventTimestampMs: Long = 0L,
    val lastEventSequence: Long = 0L,
    val payloadVersion: Int = DualPosRealtimeEvent.CURRENT_PAYLOAD_VERSION,
    val paymentStatus: String = "",
    val paymentNotice: String = "",
    val serverConfirmed: Boolean = false,
    val sessionExpiresAtMs: Long = 0L,
    val items: List<CustomerCartLine> = emptyList(),
    val itemCount: Long = 0L,
    val subtotalMmk: Long = 0L,
    val discountMmk: Long = 0L,
    val taxMmk: Long = 0L,
    val serviceChargeMmk: Long = 0L,
    val grandTotalMmk: Long = 0L,
    val selectedPaymentMethod: String = "",
    val mmQrImageUrl: String = "",
    val mmQrStatus: String = "",
    val completedReceiptNumber: String = "",
    val completedAmountMmk: Long = 0L,
    val returnToIdleDelaySec: Int = CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC,
    val ownerLastHeartbeatMs: Long = 0L,
    val customerLastHeartbeatMs: Long = 0L,
    val updatedAt: Timestamp? = null
) {
    val parsedPairingStatus: PairingStatus
        get() = PairingStatus.fromRaw(pairingStatus)

    val parsedDisplayState: CustomerDisplayState
        get() = CustomerDisplayState.fromRaw(displayState)

    val parsedDisplayStage: CustomerDisplayStage
        get() = CustomerDisplayStage.fromRaw(displayStage) ?: when (parsedDisplayState) {
            CustomerDisplayState.IDLE, CustomerDisplayState.CLOSED_NIGHT -> CustomerDisplayStage.IDLE_WALLPAPER
            CustomerDisplayState.SHOPPING -> CustomerDisplayStage.CHECKOUT_PREVIEW
            CustomerDisplayState.PAYMENT_SELECTION -> {
                when {
                    selectedPaymentMethod.equals("CASH", ignoreCase = true) -> CustomerDisplayStage.CASH_PAYMENT
                    selectedPaymentMethod.equals("MM_QR", ignoreCase = true) ||
                        selectedPaymentMethod.equals("BANK_QR", ignoreCase = true) -> CustomerDisplayStage.MMQR_PAYMENT
                    else -> CustomerDisplayStage.CHECKOUT_PREVIEW
                }
            }
            CustomerDisplayState.MM_QR_PAYMENT -> CustomerDisplayStage.MMQR_PAYMENT
            CustomerDisplayState.PAYMENT_COMPLETED -> CustomerDisplayStage.PAYMENT_COMPLETED
        }

    val parsedLastEventType: DualPosEventType?
        get() = DualPosEventType.fromRaw(lastEventType)

    val resolvedDevicePairId: String
        get() = devicePairId.ifBlank {
            if (ownerDeviceId.isNotBlank() && customerDeviceId.isNotBlank()) {
                "${ownerDeviceId}_${customerDeviceId}"
            } else {
                sessionId
            }
        }

    val isPaired: Boolean
        get() = parsedPairingStatus == PairingStatus.PAIRED && customerDeviceId.isNotBlank()

    fun isSessionExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        sessionExpiresAtMs > 0L && nowMs > sessionExpiresAtMs

    fun toRealtimeEvent(): DualPosRealtimeEvent? {
        val evType = parsedLastEventType ?: return null
        val evId = lastEventId.ifBlank { "${sessionId}_${lastEventSequence}_${evType.name}" }
        return DualPosRealtimeEvent(
            businessId = businessId,
            branchId = branchId,
            devicePairId = resolvedDevicePairId,
            sessionId = sessionId,
            transactionId = activeTransactionId.ifBlank { completedReceiptNumber },
            eventId = evId,
            eventType = evType,
            timestamp = if (lastEventTimestampMs > 0L) lastEventTimestampMs else (updatedAt?.toDate()?.time ?: ownerLastHeartbeatMs),
            payloadVersion = if (payloadVersion > 0) payloadVersion else DualPosRealtimeEvent.CURRENT_PAYLOAD_VERSION,
            eventSequence = lastEventSequence,
            serverConfirmed = serverConfirmed,
            statusMessage = paymentNotice
        )
    }
}

/**
 * One-time backend-verified pairing token created by the Owner POS tablet and claimed once by a Customer Display tablet.
 */
@Keep
@IgnoreExtraProperties
data class PairingTokenRecord(
    @DocumentId val id: String = "",
    val code: String = "",
    val businessId: String = "",
    val businessName: String = "",
    val branchId: String = "",
    val branchName: String = "",
    val sessionId: String = "",
    val ownerId: String = "",
    val ownerDeviceId: String = "",
    val ownerDeviceName: String = "",
    val ownerDeviceRole: String = DeviceRole.OWNER_POS.name,
    val status: String = "ACTIVE", // ACTIVE, CLAIMED, REVOKED
    val claimedByUid: String = "",
    val claimedByDeviceId: String = "",
    val claimedByDeviceName: String = "",
    val claimedDeviceRole: String = "",
    val expiresAtMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtMs > 0L && nowMs > expiresAtMs
}

/**
 * Per-business, per-branch Customer Display branding, idle wallpaper, welcome copy,
 * Thank-You screen customization, and operating hours settings.
 */
@Keep
@IgnoreExtraProperties
data class CustomerDisplaySettings(
    @DocumentId val id: String = "",
    val businessId: String = "",
    val branchId: String = "default",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val authorizedCustomerUids: List<String> = emptyList(),
    val storeName: String = "",
    val logoImageUrl: String = "",
    val logoStoragePath: String = "",
    val wallpaperImageUrl: String = "",
    val wallpaperStoragePath: String = "",
    val welcomeTextMy: String = DEFAULT_WELCOME_MY,
    val welcomeTextEn: String = DEFAULT_WELCOME_EN,
    val promoBannerText: String = "",
    val themeStyle: String = WallpaperThemeStyle.MIDNIGHT_GOLD.name,
    val primaryColorHex: String = WallpaperThemeStyle.MIDNIGHT_GOLD.defaultPrimaryHex,
    val accentColorHex: String = WallpaperThemeStyle.MIDNIGHT_GOLD.defaultSecondaryHex,
    val displayLanguage: String = CustomerDisplayLanguage.BILINGUAL.name,
    val returnToIdleDelaySec: Int = DEFAULT_THANK_YOU_DURATION_SEC,
    val operatingHoursEnabled: Boolean = false,
    val operatingStartHour: Int = 8,
    val operatingEndHour: Int = 22,
    val closedStoreMessage: String = DEFAULT_CLOSED_MSG,
    // --- Owner Custom Thank-You Screen Settings (Part 7) ---
    val thankYouMessageMy: String = DEFAULT_THANK_YOU_MY,
    val thankYouMessageEn: String = DEFAULT_THANK_YOU_EN,
    val thankYouDurationSec: Int = DEFAULT_THANK_YOU_DURATION_SEC,
    val thankYouShowStoreLogo: Boolean = true,
    val thankYouShowBusinessName: Boolean = true,
    val thankYouAnimationStyle: String = ThankYouAnimationStyle.NEON_RING_CHECK.name,
    val thankYouBackgroundTheme: String = ThankYouBackgroundTheme.DEEP_NAVY_NEON.name,
    val thankYouBorderColorHex: String = DEFAULT_THANK_YOU_BORDER_HEX,
    val thankYouTextColorHex: String = DEFAULT_THANK_YOU_TEXT_HEX,
    val thankYouAnimationIntensity: String = ThankYouAnimationIntensity.BALANCED.name,
    val updatedAt: Timestamp? = null
) {
    val parsedThemeStyle: WallpaperThemeStyle
        get() = WallpaperThemeStyle.fromRaw(themeStyle)

    val parsedDisplayLanguage: CustomerDisplayLanguage
        get() = CustomerDisplayLanguage.fromRaw(displayLanguage)

    val parsedThankYouAnimationStyle: ThankYouAnimationStyle
        get() = ThankYouAnimationStyle.fromRaw(thankYouAnimationStyle)

    val parsedThankYouBackgroundTheme: ThankYouBackgroundTheme
        get() = ThankYouBackgroundTheme.fromRaw(thankYouBackgroundTheme)

    val parsedThankYouAnimationIntensity: ThankYouAnimationIntensity
        get() = ThankYouAnimationIntensity.fromRaw(thankYouAnimationIntensity)

    val effectiveThankYouDurationSec: Int
        get() = thankYouDurationSec.coerceIn(MIN_THANK_YOU_DURATION_SEC, MAX_THANK_YOU_DURATION_SEC)

    val resolvedThankYouMy: String
        get() = thankYouMessageMy.trim().ifBlank { DEFAULT_THANK_YOU_MY }

    val resolvedThankYouEn: String
        get() = thankYouMessageEn.trim().ifBlank { DEFAULT_THANK_YOU_EN }

    fun isWithinOperatingHours(currentHourOfDay: Int): Boolean {
        if (!operatingHoursEnabled) return true
        val start = operatingStartHour.coerceIn(0, 23)
        val end = operatingEndHour.coerceIn(0, 23)
        return if (start <= end) {
            currentHourOfDay in start until end
        } else {
            // Overnight business hours (e.g., 18:00 to 04:00)
            currentHourOfDay >= start || currentHourOfDay < end
        }
    }

    companion object {
        const val DEFAULT_WELCOME_MY = "မင်္ဂလာပါ။ ဝယ်ယူအားပေးမှုအတွက် ကျေးဇူးတင်ပါတယ်။"
        const val DEFAULT_WELCOME_EN = "Welcome! Thank you for shopping with us."
        const val DEFAULT_CLOSED_MSG = "ဆိုင်ပိတ်ချိန်ဖြစ်ပါသည်။ မနက်ဖြန်တွင် ပြန်လည်ကြိုဆိုပါမည်။ • Store Closed"
        const val DEFAULT_THANK_YOU_MY = "ဝယ်ယူအားပေးမှုအတွက် ကျေးဇူးတင်ရှိပါသည်။"
        const val DEFAULT_THANK_YOU_EN = "Thank you for shopping with us!"
        const val DEFAULT_THANK_YOU_DURATION_SEC = 3
        const val MIN_THANK_YOU_DURATION_SEC = 1
        const val MAX_THANK_YOU_DURATION_SEC = 15
        const val DEFAULT_THANK_YOU_BORDER_HEX = "#38BDF8"
        const val DEFAULT_THANK_YOU_TEXT_HEX = "#FFFFFF"
    }
}

/**
 * Durable on-device configuration persisted in DataStore so both tablets recover their role,
 * active pairing, session ID, Always-On preference, and brightness immediately after restart.
 */
data class LocalDualPosConfig(
    val deviceId: String = "",
    val deviceName: String = "",
    val deviceRole: DeviceRole = DeviceRole.UNSELECTED,
    val dualTabletEnabled: Boolean = false,
    val pairedBusinessId: String = "",
    val pairedBusinessName: String = "",
    val pairedBranchId: String = "",
    val pairedBranchName: String = "",
    val pairedSessionId: String = "",
    val pairedPartnerDeviceId: String = "",
    val pairedPartnerName: String = "",
    val alwaysOnEnabled: Boolean = false,
    val enforceOperatingHours: Boolean = false,
    val operatingStartHour: Int = 8,
    val operatingEndHour: Int = 22,
    val screenBrightness: Float = -1f, // -1f = system brightness, 0.2f..1.0f = manual
    val returnToIdleDelaySec: Int = CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC,
    val customerIdleTimeoutSec: Int = 60,
    val ownerPinHash: String = "",
    val ownerPinSalt: String = ""
) {
    val hasActivePairing: Boolean
        get() = pairedBusinessId.isNotBlank() && pairedSessionId.isNotBlank()

    val hasOwnerPin: Boolean
        get() = ownerPinHash.isNotBlank() && ownerPinSalt.isNotBlank()
}

/**
 * Encodes & parses secure pairing QR payloads (`mypos://pair?code=XXXXXX&biz=...&branch=...&session=...`).
 * Note: Scanning the QR extracts the one-time token code, which MUST still be validated against Firestore backend!
 */
object PairingQrCodec {
    private const val PREFIX = "mypos://pair"

    fun encode(code: String, businessId: String, branchId: String, sessionId: String): String {
        val safeCode = Uri.encode(code.trim().uppercase())
        val safeBiz = Uri.encode(businessId.trim())
        val safeBranch = Uri.encode(branchId.trim())
        val safeSession = Uri.encode(sessionId.trim())
        return "$PREFIX?code=$safeCode&biz=$safeBiz&branch=$safeBranch&session=$safeSession"
    }

    fun extractTokenCode(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.startsWith(PREFIX, ignoreCase = true)) {
            val query = trimmed.substringAfter("?", "")
            val pairs = query.split("&")
            for (pair in pairs) {
                val key = pair.substringBefore("=", "")
                if (key.equals("code", ignoreCase = true)) {
                    return Uri.decode(pair.substringAfter("=", ""))
                        .trim()
                        .uppercase()
                        .filter { it.isLetterOrDigit() }
                }
            }
        }
        return trimmed.uppercase().filter { it.isLetterOrDigit() }
    }
}
