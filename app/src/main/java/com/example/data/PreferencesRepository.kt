package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.DeviceRole
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.OwnerPinSecurity
import com.example.i18n.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.UUID

private val Context.posDataStore: DataStore<Preferences> by preferencesDataStore(name = "my_pos_prefs")

data class SavedDraftCart(
    val uid: String,
    val businessId: String,
    val quantities: Map<String, Long>,
    val priceOverrides: Map<String, Long>,
    val discountMmk: Long,
    val savedAtMs: Long
)

data class AppPreferences(
    val language: AppLanguage = AppLanguage.MY,
    val darkTheme: Boolean = false,
    // Strictly disabled in release/production builds; defaults to true only in debug preview builds
    val previewSessionActive: Boolean = BuildConfig.DEBUG,
    val dualPosConfig: LocalDualPosConfig = LocalDualPosConfig()
)

class PreferencesRepository(private val context: Context) {
    private val keyLanguage = stringPreferencesKey("language_code")
    private val keyDarkTheme = booleanPreferencesKey("dark_theme")
    private val keyPreviewSessionActive = booleanPreferencesKey("debug_preview_session_active")

    // Durable Dual-Tablet POS & Always-On configuration keys
    private val keyDeviceId = stringPreferencesKey("dualpos_device_id")
    private val keyDeviceName = stringPreferencesKey("dualpos_device_name")
    private val keyDeviceRole = stringPreferencesKey("dualpos_device_role")
    private val keyDualTabletEnabled = booleanPreferencesKey("dualpos_enabled")
    private val keyPairedBusinessId = stringPreferencesKey("dualpos_paired_business_id")
    private val keyPairedBusinessName = stringPreferencesKey("dualpos_paired_business_name")
    private val keyPairedBranchId = stringPreferencesKey("dualpos_paired_branch_id")
    private val keyPairedBranchName = stringPreferencesKey("dualpos_paired_branch_name")
    private val keyPairedSessionId = stringPreferencesKey("dualpos_paired_session_id")
    private val keyPairedPartnerDeviceId = stringPreferencesKey("dualpos_paired_partner_device_id")
    private val keyPairedPartnerName = stringPreferencesKey("dualpos_paired_partner_name")
    private val keyAlwaysOnEnabled = booleanPreferencesKey("dualpos_always_on_enabled")
    private val keyEnforceOperatingHours = booleanPreferencesKey("dualpos_enforce_operating_hours")
    private val keyOperatingStartHour = intPreferencesKey("dualpos_operating_start_hour")
    private val keyOperatingEndHour = intPreferencesKey("dualpos_operating_end_hour")
    private val keyScreenBrightness = floatPreferencesKey("dualpos_screen_brightness")
    private val keyReturnToIdleDelaySec = intPreferencesKey("dualpos_return_to_idle_delay_sec")
    private val keyCustomerIdleTimeoutSec = intPreferencesKey("dualpos_customer_idle_timeout_sec")

    // Account-scoped security & safe-exit recovery keys (cleared on Google account switch/sign-out)
    private val keyOwnerPinHash = stringPreferencesKey("security_owner_pin_hash")
    private val keyOwnerPinSalt = stringPreferencesKey("security_owner_pin_salt")
    private val keyLastSignedInUid = stringPreferencesKey("auth_last_signed_in_uid")
    private val keySavedDraftCartJson = stringPreferencesKey("pos_saved_draft_cart_json")

    val preferencesFlow: Flow<AppPreferences> = context.applicationContext.posDataStore.data.map { prefs ->
        val langCode = prefs[keyLanguage] ?: AppLanguage.MY.code
        val lang = AppLanguage.entries.firstOrNull { it.code == langCode } ?: AppLanguage.MY
        val dark = prefs[keyDarkTheme] ?: false
        val previewActive = if (BuildConfig.DEBUG) {
            prefs[keyPreviewSessionActive] ?: true
        } else {
            false
        }
        val dualConfig = LocalDualPosConfig(
            deviceId = prefs[keyDeviceId].orEmpty(),
            deviceName = prefs[keyDeviceName]?.takeIf { it.isNotBlank() } ?: defaultHardwareDeviceName(),
            deviceRole = DeviceRole.fromRaw(prefs[keyDeviceRole]),
            dualTabletEnabled = prefs[keyDualTabletEnabled] ?: false,
            pairedBusinessId = prefs[keyPairedBusinessId].orEmpty(),
            pairedBusinessName = prefs[keyPairedBusinessName].orEmpty(),
            pairedBranchId = prefs[keyPairedBranchId].orEmpty(),
            pairedBranchName = prefs[keyPairedBranchName].orEmpty(),
            pairedSessionId = prefs[keyPairedSessionId].orEmpty(),
            pairedPartnerDeviceId = prefs[keyPairedPartnerDeviceId].orEmpty(),
            pairedPartnerName = prefs[keyPairedPartnerName].orEmpty(),
            alwaysOnEnabled = prefs[keyAlwaysOnEnabled] ?: false,
            enforceOperatingHours = prefs[keyEnforceOperatingHours] ?: false,
            operatingStartHour = (prefs[keyOperatingStartHour] ?: 8).coerceIn(0, 23),
            operatingEndHour = (prefs[keyOperatingEndHour] ?: 22).coerceIn(0, 23),
            screenBrightness = prefs[keyScreenBrightness] ?: -1f,
            returnToIdleDelaySec = (prefs[keyReturnToIdleDelaySec] ?: CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC).coerceIn(1, 30),
            customerIdleTimeoutSec = (prefs[keyCustomerIdleTimeoutSec] ?: 60).coerceIn(15, 600),
            ownerPinHash = prefs[keyOwnerPinHash].orEmpty(),
            ownerPinSalt = prefs[keyOwnerPinSalt].orEmpty()
        )
        AppPreferences(
            language = lang,
            darkTheme = dark,
            previewSessionActive = previewActive,
            dualPosConfig = dualConfig
        )
    }

    /**
     * Ensures a stable per-device installation ID exists in DataStore and returns it.
     */
    suspend fun ensureDeviceId(): String {
        val current = context.applicationContext.posDataStore.data.first()[keyDeviceId]
        if (!current.isNullOrBlank()) return current
        val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        context.applicationContext.posDataStore.edit { prefs ->
            if (prefs[keyDeviceId].isNullOrBlank()) {
                prefs[keyDeviceId] = generated
            }
            if (prefs[keyDeviceName].isNullOrBlank()) {
                prefs[keyDeviceName] = defaultHardwareDeviceName()
            }
        }
        return context.applicationContext.posDataStore.data.first()[keyDeviceId] ?: generated
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyLanguage] = language.code
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyDarkTheme] = enabled
        }
    }

    suspend fun setPreviewSessionActive(active: Boolean) {
        if (!BuildConfig.DEBUG) return
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyPreviewSessionActive] = active
        }
    }

    suspend fun setDeviceRole(role: DeviceRole) {
        ensureDeviceId()
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyDeviceRole] = role.name
            if (role == DeviceRole.CUSTOMER_DISPLAY) {
                prefs[keyDualTabletEnabled] = true
            }
        }
    }

    suspend fun setDeviceName(name: String) {
        val clean = name.trim().ifBlank { defaultHardwareDeviceName() }.take(60)
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyDeviceName] = clean
        }
    }

    suspend fun setDualTabletEnabled(enabled: Boolean) {
        ensureDeviceId()
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyDualTabletEnabled] = enabled
        }
    }

    suspend fun savePairing(
        businessId: String,
        businessName: String,
        branchId: String,
        branchName: String,
        sessionId: String,
        partnerDeviceId: String,
        partnerName: String
    ) {
        ensureDeviceId()
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyDualTabletEnabled] = true
            prefs[keyPairedBusinessId] = businessId.trim()
            prefs[keyPairedBusinessName] = businessName.trim()
            prefs[keyPairedBranchId] = branchId.trim()
            prefs[keyPairedBranchName] = branchName.trim()
            prefs[keyPairedSessionId] = sessionId.trim()
            prefs[keyPairedPartnerDeviceId] = partnerDeviceId.trim()
            prefs[keyPairedPartnerName] = partnerName.trim()
        }
    }

    suspend fun clearPairing() {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs.remove(keyPairedBusinessId)
            prefs.remove(keyPairedBusinessName)
            prefs.remove(keyPairedBranchId)
            prefs.remove(keyPairedBranchName)
            prefs.remove(keyPairedSessionId)
            prefs.remove(keyPairedPartnerDeviceId)
            prefs.remove(keyPairedPartnerName)
        }
    }

    suspend fun setAlwaysOnEnabled(enabled: Boolean) {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyAlwaysOnEnabled] = enabled
        }
    }

    suspend fun setOperatingHours(enabled: Boolean, startHour: Int, endHour: Int) {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyEnforceOperatingHours] = enabled
            prefs[keyOperatingStartHour] = startHour.coerceIn(0, 23)
            prefs[keyOperatingEndHour] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun setScreenBrightness(brightness: Float) {
        val clamped = if (brightness < 0f) -1f else brightness.coerceIn(0.2f, 1.0f)
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyScreenBrightness] = clamped
        }
    }

    suspend fun setReturnToIdleDelaySec(seconds: Int) {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyReturnToIdleDelaySec] = seconds.coerceIn(1, 30)
        }
    }

    suspend fun setCustomerIdleTimeoutSec(seconds: Int) {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyCustomerIdleTimeoutSec] = seconds.coerceIn(15, 600)
        }
    }

    suspend fun setOwnerPin(pin: String): Boolean {
        val clean = pin.trim()
        if (!OwnerPinSecurity.isValidPinFormat(clean)) return false
        val salt = OwnerPinSecurity.generateSalt()
        val hash = OwnerPinSecurity.hashPin(clean, salt)
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keyOwnerPinSalt] = salt
            prefs[keyOwnerPinHash] = hash
        }
        return true
    }

    suspend fun clearOwnerPin() {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs.remove(keyOwnerPinSalt)
            prefs.remove(keyOwnerPinHash)
        }
    }

    suspend fun verifyOwnerPin(pin: String): Boolean {
        val data = context.applicationContext.posDataStore.data.first()
        val hash = data[keyOwnerPinHash].orEmpty()
        val salt = data[keyOwnerPinSalt].orEmpty()
        return OwnerPinSecurity.verifyPin(pin.trim(), hash, salt)
    }

    suspend fun getLastSignedInUid(): String =
        context.applicationContext.posDataStore.data.first()[keyLastSignedInUid].orEmpty()

    suspend fun setLastSignedInUid(uid: String) {
        context.applicationContext.posDataStore.edit { prefs ->
            if (uid.isBlank()) {
                prefs.remove(keyLastSignedInUid)
            } else {
                prefs[keyLastSignedInUid] = uid.trim()
            }
        }
    }

    suspend fun saveDraftCart(
        uid: String,
        businessId: String,
        quantities: Map<String, Long>,
        priceOverrides: Map<String, Long>,
        discountMmk: Long
    ) {
        if (uid.isBlank() || businessId.isBlank() || quantities.isEmpty()) {
            clearDraftCart()
            return
        }
        val root = JSONObject().apply {
            put("uid", uid)
            put("businessId", businessId)
            put("discountMmk", discountMmk.coerceAtLeast(0L))
            put("savedAtMs", System.currentTimeMillis())
            put("quantities", JSONObject().apply {
                quantities.forEach { (pid, qty) ->
                    if (qty > 0L) put(pid, qty)
                }
            })
            put("priceOverrides", JSONObject().apply {
                priceOverrides.forEach { (pid, price) ->
                    if (price >= 0L) put(pid, price)
                }
            })
        }
        context.applicationContext.posDataStore.edit { prefs ->
            prefs[keySavedDraftCartJson] = root.toString()
        }
    }

    suspend fun loadDraftCart(uid: String, businessId: String): SavedDraftCart? {
        if (uid.isBlank() || businessId.isBlank()) return null
        val raw = context.applicationContext.posDataStore.data.first()[keySavedDraftCartJson]
            ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val savedUid = root.optString("uid")
            val savedBiz = root.optString("businessId")
            if (savedUid != uid || savedBiz != businessId) return null
            val qtyObj = root.optJSONObject("quantities") ?: return null
            val quantities = buildMap {
                val keys = qtyObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = qtyObj.optLong(key, 0L)
                    if (v > 0L) put(key, v)
                }
            }
            if (quantities.isEmpty()) return null
            val overrideObj = root.optJSONObject("priceOverrides")
            val overrides = buildMap {
                if (overrideObj != null) {
                    val keys = overrideObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val v = overrideObj.optLong(key, -1L)
                        if (v >= 0L) put(key, v)
                    }
                }
            }
            SavedDraftCart(
                uid = savedUid,
                businessId = savedBiz,
                quantities = quantities,
                priceOverrides = overrides,
                discountMmk = root.optLong("discountMmk", 0L).coerceAtLeast(0L),
                savedAtMs = root.optLong("savedAtMs", 0L)
            )
        }.getOrNull()
    }

    suspend fun clearDraftCart() {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs.remove(keySavedDraftCartJson)
        }
    }

    /**
     * Clears sensitive account-specific local state on Google Sign-Out or Account Switch so
     * Owner A's pairing tokens, draft cart, or local Owner PIN never leak to Owner B.
     * Preserves device-level preferences (language, dark theme, hardware device ID/name, Always-On).
     * Never modifies or deletes any server-side Firestore business records.
     */
    suspend fun clearAccountSensitiveData() {
        context.applicationContext.posDataStore.edit { prefs ->
            prefs.remove(keyPairedBusinessId)
            prefs.remove(keyPairedBusinessName)
            prefs.remove(keyPairedBranchId)
            prefs.remove(keyPairedBranchName)
            prefs.remove(keyPairedSessionId)
            prefs.remove(keyPairedPartnerDeviceId)
            prefs.remove(keyPairedPartnerName)
            prefs.remove(keyOwnerPinHash)
            prefs.remove(keyOwnerPinSalt)
            prefs.remove(keySavedDraftCartJson)
            prefs.remove(keyLastSignedInUid)
        }
    }

    companion object {
        fun defaultHardwareDeviceName(): String {
            val model = runCatching { Build.MODEL }.getOrNull().orEmpty().trim()
            return if (model.isNotBlank()) model.take(50) else "My POS Tablet"
        }
    }
}
