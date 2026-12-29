package com.example.dualpos

import android.util.Log
import com.example.data.Business
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.UUID

/**
 * Snapshot update emitted by [DualPosDataSource.observeSessionWithStatus] so UI & ViewModels can
 * distinguish real-time Firebase connectivity from device-level internet availability.
 */
data class DualPosSessionStreamEvent(
    val session: PosDisplaySession?,
    val isFromCache: Boolean = false,
    val errorMessage: String? = null
)

interface DualPosDataSource {
    suspend fun createOrResumeOwnerSession(
        business: Business,
        branchId: String,
        branchName: String,
        sessionId: String,
        ownerDeviceId: String,
        ownerDeviceName: String,
        returnToIdleDelaySec: Int
    ): Result<PosDisplaySession>

    suspend fun generatePairingToken(
        business: Business,
        branchId: String,
        branchName: String,
        sessionId: String,
        ownerDeviceId: String,
        ownerDeviceName: String
    ): Result<PairingTokenRecord>

    suspend fun claimPairingToken(
        rawCodeOrQr: String,
        customerDeviceId: String,
        customerDeviceName: String
    ): Result<PosDisplaySession>

    suspend fun unpairSession(
        businessId: String,
        sessionId: String,
        activePairingCode: String? = null
    ): Result<Unit>

    suspend fun publishSessionDisplay(
        businessId: String,
        sessionId: String,
        displayState: CustomerDisplayState,
        activeTransactionId: String,
        items: List<CustomerCartLine>,
        subtotalMmk: Long,
        discountMmk: Long,
        taxMmk: Long,
        serviceChargeMmk: Long,
        grandTotalMmk: Long,
        selectedPaymentMethod: String,
        mmQrImageUrl: String,
        mmQrStatus: String,
        completedReceiptNumber: String,
        completedAmountMmk: Long,
        returnToIdleDelaySec: Int,
        displayStage: CustomerDisplayStage? = null,
        eventType: DualPosEventType? = null,
        eventId: String = "",
        eventSequence: Long = 0L,
        paymentStatus: String = "",
        paymentNotice: String = "",
        serverConfirmed: Boolean = false
    ): Result<Unit>

    suspend fun sendOwnerHeartbeat(
        businessId: String,
        sessionId: String
    ): Result<Unit>

    suspend fun sendCustomerHeartbeat(
        businessId: String,
        sessionId: String
    ): Result<Unit>

    fun observeSessionWithStatus(
        businessId: String,
        sessionId: String
    ): Flow<DualPosSessionStreamEvent>

    fun observeCustomerDisplaySettings(
        businessId: String,
        branchId: String
    ): Flow<CustomerDisplaySettings?>

    suspend fun saveCustomerDisplaySettings(
        business: Business,
        branchId: String,
        settings: CustomerDisplaySettings
    ): Result<CustomerDisplaySettings>
}

object PairingCodeGenerator {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // Excludes confusing 0/O/1/I
    private val random = SecureRandom()

    fun generateSixCharCode(): String = buildString(6) {
        repeat(6) {
            append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
    }

    fun generateSessionId(branchId: String): String {
        val cleanBranch = branchId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "default" }.take(24)
        val suffix = UUID.randomUUID().toString().replace("-", "").take(10)
        return "sess_${cleanBranch}_$suffix"
    }
}

/**
 * Production Cloud Firestore implementation using the app's named Firestore database instance.
 * Enforces one-time pairing token claiming via Firestore transactions and strict customer-safe payloads.
 */
class FirestoreDualPosRepository(
    private val db: FirebaseFirestore,
    private val authProvider: () -> String? = { FirebaseAuth.getInstance().currentUser?.uid }
) : DualPosDataSource {

    private fun sessionsCol(businessId: String) =
        db.collection("businesses").document(businessId).collection("pos_sessions")

    private fun settingsCol(businessId: String) =
        db.collection("businesses").document(businessId).collection("customer_display_settings")

    private fun tokensCol() = db.collection("pos_pairing_tokens")

    private suspend fun ensureNetworkBestEffort() {
        runCatching { db.enableNetwork().await() }
    }

    override suspend fun createOrResumeOwnerSession(
        business: Business,
        branchId: String,
        branchName: String,
        sessionId: String,
        ownerDeviceId: String,
        ownerDeviceName: String,
        returnToIdleDelaySec: Int
    ): Result<PosDisplaySession> = runCatching {
        ensureNetworkBestEffort()
        val nowMs = System.currentTimeMillis()
        val safeBranchId = branchId.ifBlank { "default" }
        val safeDelay = returnToIdleDelaySec.coerceIn(1, 60)
        val docRef = sessionsCol(business.id).document(sessionId)
        val existingSnap = docRef.get().await()
        if (existingSnap.exists()) {
            val existing = existingSnap.toObject(
                PosDisplaySession::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            if (existing != null) {
                val updates = mapOf(
                    "branchId" to safeBranchId,
                    "branchName" to branchName.take(120),
                    "businessName" to business.name.take(120),
                    "memberUids" to business.memberUids.distinct(),
                    "ownerDeviceId" to ownerDeviceId.take(128),
                    "ownerDeviceName" to ownerDeviceName.take(100),
                    "returnToIdleDelaySec" to safeDelay,
                    "ownerLastHeartbeatMs" to nowMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
                return@runCatching existing.copy(
                    branchId = safeBranchId,
                    branchName = branchName.take(120),
                    businessName = business.name.take(120),
                    ownerDeviceId = ownerDeviceId.take(128),
                    ownerDeviceName = ownerDeviceName.take(100),
                    returnToIdleDelaySec = safeDelay,
                    ownerLastHeartbeatMs = nowMs
                )
            }
        }

        val initial = PosDisplaySession(
            id = sessionId,
            sessionId = sessionId,
            businessId = business.id,
            branchId = safeBranchId,
            branchName = branchName.take(120),
            businessName = business.name.take(120),
            ownerId = business.ownerId,
            memberUids = business.memberUids.distinct(),
            authorizedCustomerUids = emptyList(),
            ownerDeviceId = ownerDeviceId.take(128),
            ownerDeviceName = ownerDeviceName.take(100),
            customerDeviceId = "",
            customerDeviceName = "",
            pairingStatus = PairingStatus.UNPAIRED.name,
            activePairingCode = "",
            displayState = CustomerDisplayState.IDLE.name,
            activeTransactionId = "",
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
            completedAmountMmk = 0L,
            returnToIdleDelaySec = safeDelay,
            ownerLastHeartbeatMs = nowMs,
            customerLastHeartbeatMs = 0L,
            updatedAt = Timestamp.now()
        )
        docRef.set(sessionToWriteMap(initial)).await()
        initial
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "businesses/${business.id}/pos_sessions/$sessionId")
    }

    override suspend fun generatePairingToken(
        business: Business,
        branchId: String,
        branchName: String,
        sessionId: String,
        ownerDeviceId: String,
        ownerDeviceName: String
    ): Result<PairingTokenRecord> = runCatching {
        ensureNetworkBestEffort()
        val nowMs = System.currentTimeMillis()
        val expiresAtMs = nowMs + PAIRING_TOKEN_TTL_MS
        val code = PairingCodeGenerator.generateSixCharCode()
        val safeBranchId = branchId.ifBlank { "default" }

        // Ensure the session document exists before binding the pairing code
        createOrResumeOwnerSession(
            business = business,
            branchId = safeBranchId,
            branchName = branchName,
            sessionId = sessionId,
            ownerDeviceId = ownerDeviceId,
            ownerDeviceName = ownerDeviceName,
            returnToIdleDelaySec = CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC
        ).getOrThrow()

        val tokenRecord = PairingTokenRecord(
            id = code,
            code = code,
            businessId = business.id,
            businessName = business.name.take(120),
            branchId = safeBranchId,
            branchName = branchName.take(120),
            sessionId = sessionId,
            ownerId = business.ownerId,
            ownerDeviceId = ownerDeviceId.take(128),
            ownerDeviceName = ownerDeviceName.take(100),
            status = "ACTIVE",
            claimedByUid = "",
            claimedByDeviceId = "",
            claimedByDeviceName = "",
            expiresAtMs = expiresAtMs,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )

        val tokenPayload = mapOf(
            "code" to tokenRecord.code,
            "businessId" to tokenRecord.businessId,
            "businessName" to tokenRecord.businessName,
            "branchId" to tokenRecord.branchId,
            "branchName" to tokenRecord.branchName,
            "sessionId" to tokenRecord.sessionId,
            "ownerId" to tokenRecord.ownerId,
            "ownerDeviceId" to tokenRecord.ownerDeviceId,
            "ownerDeviceName" to tokenRecord.ownerDeviceName,
            "ownerDeviceRole" to DeviceRole.OWNER_POS.name,
            "status" to "ACTIVE",
            "claimedByUid" to "",
            "claimedByDeviceId" to "",
            "claimedByDeviceName" to "",
            "claimedDeviceRole" to "",
            "expiresAtMs" to tokenRecord.expiresAtMs,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val batch = db.batch()
        batch.set(tokensCol().document(code), tokenPayload)
        batch.update(
            sessionsCol(business.id).document(sessionId),
            mapOf(
                "activePairingCode" to code,
                "pairingStatus" to PairingStatus.PAIRING_PENDING.name,
                "ownerLastHeartbeatMs" to nowMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        tokenRecord
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "pos_pairing_tokens")
    }

    override suspend fun claimPairingToken(
        rawCodeOrQr: String,
        customerDeviceId: String,
        customerDeviceName: String
    ): Result<PosDisplaySession> = runCatching {
        ensureNetworkBestEffort()
        val uid = authProvider()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google before pairing this Customer Display.")
        val code = PairingQrCodec.extractTokenCode(rawCodeOrQr)
        if (code.length < 6) {
            throw IllegalArgumentException("Please enter a valid 6-character pairing code or scan the Owner POS QR code.")
        }

        val nowMs = System.currentTimeMillis()
        val tokenRef = tokensCol().document(code)

        // Read token first to resolve target business/session refs for atomic transaction
        val preTokenSnap = tokenRef.get().await()
        if (!preTokenSnap.exists()) {
            throw IllegalArgumentException("Pairing code '$code' was not found. Ask the Owner POS to generate a new code.")
        }
        val preToken = preTokenSnap.toObject(
            PairingTokenRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        ) ?: throw IllegalStateException("Pairing token data is invalid.")

        val sessionRef = sessionsCol(preToken.businessId).document(preToken.sessionId)
        val settingsRef = settingsCol(preToken.businessId).document(preToken.branchId.ifBlank { "default" })
        val defaultSettingsRef = settingsCol(preToken.businessId).document("default")

        val claimedSession = db.runTransaction { tx ->
            val tokenSnap = tx.get(tokenRef)
            val token = tokenSnap.toObject(PairingTokenRecord::class.java)
                ?: throw IllegalArgumentException("Pairing code is no longer valid.")
            if (token.status != "ACTIVE") {
                throw IllegalStateException("This pairing code has already been used or revoked. Generate a new code on the Owner POS.")
            }
            if (token.isExpired(nowMs)) {
                throw IllegalStateException("This pairing code has expired. Generate a new code on the Owner POS.")
            }

            val sessionSnap = tx.get(sessionRef)
            val session = sessionSnap.toObject(PosDisplaySession::class.java)
                ?: throw IllegalStateException("Owner POS session is not available. Re-open Dual Tablet Pairing on the Owner POS.")

            val settingsSnap = tx.get(settingsRef)
            val fallbackSettingsSnap = if (settingsRef.path != defaultSettingsRef.path) tx.get(defaultSettingsRef) else null

            val updatedUids = (session.authorizedCustomerUids + uid).distinct().takeLast(20)

            tx.update(
                tokenRef,
                mapOf(
                    "status" to "CLAIMED",
                    "claimedByUid" to uid,
                    "claimedByDeviceId" to customerDeviceId.take(128),
                    "claimedByDeviceName" to customerDeviceName.take(100),
                    "claimedDeviceRole" to DeviceRole.CUSTOMER_DISPLAY.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            tx.update(
                sessionRef,
                mapOf(
                    "authorizedCustomerUids" to updatedUids,
                    "customerDeviceId" to customerDeviceId.take(128),
                    "customerDeviceName" to customerDeviceName.take(100),
                    "pairingStatus" to PairingStatus.PAIRED.name,
                    "customerLastHeartbeatMs" to nowMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (settingsSnap.exists()) {
                val existingSettings = settingsSnap.toObject(CustomerDisplaySettings::class.java)
                if (existingSettings != null && uid !in existingSettings.authorizedCustomerUids) {
                    val nextSettingsUids = (existingSettings.authorizedCustomerUids + uid).distinct().takeLast(20)
                    tx.update(
                        settingsRef,
                        mapOf(
                            "authorizedCustomerUids" to nextSettingsUids,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            if (fallbackSettingsSnap != null && fallbackSettingsSnap.exists()) {
                val existingDefault = fallbackSettingsSnap.toObject(CustomerDisplaySettings::class.java)
                if (existingDefault != null && uid !in existingDefault.authorizedCustomerUids) {
                    val nextDefaultUids = (existingDefault.authorizedCustomerUids + uid).distinct().takeLast(20)
                    tx.update(
                        defaultSettingsRef,
                        mapOf(
                            "authorizedCustomerUids" to nextDefaultUids,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            session.copy(
                authorizedCustomerUids = updatedUids,
                customerDeviceId = customerDeviceId.take(128),
                customerDeviceName = customerDeviceName.take(100),
                pairingStatus = PairingStatus.PAIRED.name,
                customerLastHeartbeatMs = nowMs
            )
        }.await()

        claimedSession
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "pos_pairing_tokens/claim")
    }

    override suspend fun unpairSession(
        businessId: String,
        sessionId: String,
        activePairingCode: String?
    ): Result<Unit> = runCatching {
        ensureNetworkBestEffort()
        val nowMs = System.currentTimeMillis()
        val batch = db.batch()
        batch.update(
            sessionsCol(businessId).document(sessionId),
            mapOf(
                "pairingStatus" to PairingStatus.REVOKED.name,
                "customerDeviceId" to "",
                "customerDeviceName" to "",
                "authorizedCustomerUids" to emptyList<String>(),
                "activePairingCode" to "",
                "displayState" to CustomerDisplayState.IDLE.name,
                "activeTransactionId" to "",
                "items" to emptyList<Map<String, Any>>(),
                "itemCount" to 0L,
                "subtotalMmk" to 0L,
                "discountMmk" to 0L,
                "taxMmk" to 0L,
                "serviceChargeMmk" to 0L,
                "grandTotalMmk" to 0L,
                "selectedPaymentMethod" to "",
                "mmQrImageUrl" to "",
                "mmQrStatus" to "",
                "completedReceiptNumber" to "",
                "completedAmountMmk" to 0L,
                "ownerLastHeartbeatMs" to nowMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        if (!activePairingCode.isNullOrBlank()) {
            val tokenRef = tokensCol().document(activePairingCode.trim().uppercase())
            runCatching {
                val snap = tokenRef.get().await()
                if (snap.exists() && snap.getString("status") == "ACTIVE") {
                    batch.update(
                        tokenRef,
                        mapOf(
                            "status" to "REVOKED",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
        }
        batch.commit().await()
        Unit
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.UPDATE, "businesses/$businessId/pos_sessions/$sessionId")
    }

    override suspend fun publishSessionDisplay(
        businessId: String,
        sessionId: String,
        displayState: CustomerDisplayState,
        activeTransactionId: String,
        items: List<CustomerCartLine>,
        subtotalMmk: Long,
        discountMmk: Long,
        taxMmk: Long,
        serviceChargeMmk: Long,
        grandTotalMmk: Long,
        selectedPaymentMethod: String,
        mmQrImageUrl: String,
        mmQrStatus: String,
        completedReceiptNumber: String,
        completedAmountMmk: Long,
        returnToIdleDelaySec: Int,
        displayStage: CustomerDisplayStage?,
        eventType: DualPosEventType?,
        eventId: String,
        eventSequence: Long,
        paymentStatus: String,
        paymentNotice: String,
        serverConfirmed: Boolean
    ): Result<Unit> = runCatching {
        val nowMs = System.currentTimeMillis()
        val isIdleReset = displayState == CustomerDisplayState.IDLE || displayState == CustomerDisplayState.CLOSED_NIGHT
        val resolvedStage = displayStage ?: when (displayState) {
            CustomerDisplayState.IDLE, CustomerDisplayState.CLOSED_NIGHT -> CustomerDisplayStage.IDLE_WALLPAPER
            CustomerDisplayState.SHOPPING -> CustomerDisplayStage.CHECKOUT_PREVIEW
            CustomerDisplayState.PAYMENT_SELECTION -> {
                if (selectedPaymentMethod.equals("CASH", ignoreCase = true)) {
                    CustomerDisplayStage.CASH_PAYMENT
                } else {
                    CustomerDisplayStage.CHECKOUT_PREVIEW
                }
            }
            CustomerDisplayState.MM_QR_PAYMENT -> CustomerDisplayStage.MMQR_PAYMENT
            CustomerDisplayState.PAYMENT_COMPLETED -> CustomerDisplayStage.PAYMENT_COMPLETED
        }
        val resolvedEventType = eventType ?: when (resolvedStage) {
            CustomerDisplayStage.IDLE_WALLPAPER, CustomerDisplayStage.RETURN_TO_IDLE -> DualPosEventType.RETURN_TO_IDLE
            CustomerDisplayStage.CHECKOUT_PREVIEW -> DualPosEventType.CART_UPDATED
            CustomerDisplayStage.CASH_PAYMENT -> DualPosEventType.CASH_SELECTED
            CustomerDisplayStage.MMQR_PAYMENT -> DualPosEventType.MMQR_SELECTED
            CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> DualPosEventType.PAYMENT_PENDING
            CustomerDisplayStage.PAYMENT_COMPLETED -> DualPosEventType.PAYMENT_COMPLETED
            CustomerDisplayStage.THANK_YOU -> DualPosEventType.THANK_YOU_STARTED
        }
        val resolvedEventId = eventId.ifBlank { "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
        val sanitizedItems = if (isIdleReset) {
            emptyList()
        } else {
            items.take(100).map { line ->
                mapOf(
                    "productId" to line.productId.take(128),
                    "productName" to line.productName.take(120),
                    "imageUri" to line.imageUri.take(2000),
                    "quantity" to line.quantity.coerceAtLeast(0L),
                    "unitPriceMmk" to line.unitPriceMmk.coerceAtLeast(0L),
                    "lineTotalMmk" to line.lineTotalMmk.coerceAtLeast(0L)
                )
            }
        }
        val payload = mapOf(
            "displayState" to displayState.name,
            "displayStage" to resolvedStage.name,
            "activeTransactionId" to if (isIdleReset) "" else activeTransactionId.take(128),
            "lastEventId" to resolvedEventId.take(128),
            "lastEventType" to resolvedEventType.name,
            "lastEventTimestampMs" to nowMs,
            "lastEventSequence" to eventSequence.coerceAtLeast(0L),
            "payloadVersion" to DualPosRealtimeEvent.CURRENT_PAYLOAD_VERSION,
            "paymentStatus" to if (isIdleReset) "" else paymentStatus.take(48),
            "paymentNotice" to paymentNotice.take(240),
            "serverConfirmed" to (serverConfirmed && displayState == CustomerDisplayState.PAYMENT_COMPLETED),
            "sessionExpiresAtMs" to (nowMs + SESSION_EXPIRY_TTL_MS),
            "items" to sanitizedItems,
            "itemCount" to if (isIdleReset) 0L else items.sumOf { it.quantity.coerceAtLeast(0L) },
            "subtotalMmk" to if (isIdleReset) 0L else subtotalMmk.coerceAtLeast(0L),
            "discountMmk" to if (isIdleReset) 0L else discountMmk.coerceAtLeast(0L),
            "taxMmk" to if (isIdleReset) 0L else taxMmk.coerceAtLeast(0L),
            "serviceChargeMmk" to if (isIdleReset) 0L else serviceChargeMmk.coerceAtLeast(0L),
            "grandTotalMmk" to if (isIdleReset) 0L else grandTotalMmk.coerceAtLeast(0L),
            "selectedPaymentMethod" to if (isIdleReset) "" else selectedPaymentMethod.take(32),
            "mmQrImageUrl" to if (displayState == CustomerDisplayState.MM_QR_PAYMENT) mmQrImageUrl else "",
            "mmQrStatus" to if (displayState == CustomerDisplayState.MM_QR_PAYMENT) mmQrStatus.take(40) else "",
            "completedReceiptNumber" to if (displayState == CustomerDisplayState.PAYMENT_COMPLETED) completedReceiptNumber.take(64) else "",
            "completedAmountMmk" to if (displayState == CustomerDisplayState.PAYMENT_COMPLETED) completedAmountMmk.coerceAtLeast(0L) else 0L,
            "returnToIdleDelaySec" to returnToIdleDelaySec.coerceIn(1, 60),
            "ownerLastHeartbeatMs" to nowMs,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        sessionsCol(businessId).document(sessionId).update(payload).await()
        Unit
    }.onFailure { err ->
        Log.w(TAG, "publishSessionDisplay failed for session=$sessionId: ${err.message}")
    }

    override suspend fun sendOwnerHeartbeat(businessId: String, sessionId: String): Result<Unit> = runCatching {
        sessionsCol(businessId).document(sessionId).update(
            mapOf(
                "ownerLastHeartbeatMs" to System.currentTimeMillis(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Unit
    }

    override suspend fun sendCustomerHeartbeat(businessId: String, sessionId: String): Result<Unit> = runCatching {
        sessionsCol(businessId).document(sessionId).update(
            mapOf(
                "customerLastHeartbeatMs" to System.currentTimeMillis(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Unit
    }

    override fun observeSessionWithStatus(
        businessId: String,
        sessionId: String
    ): Flow<DualPosSessionStreamEvent> = callbackFlow {
        val listener = sessionsCol(businessId).document(sessionId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(
                        DualPosSessionStreamEvent(
                            session = null,
                            isFromCache = false,
                            errorMessage = error.message ?: "Firebase session sync interrupted"
                        )
                    )
                    return@addSnapshotListener
                }
                val parsed = snapshot?.takeIf { it.exists() }?.toObject(
                    PosDisplaySession::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                trySend(
                    DualPosSessionStreamEvent(
                        session = parsed,
                        isFromCache = snapshot?.metadata?.isFromCache == true,
                        errorMessage = null
                    )
                )
            }
        awaitClose { listener.remove() }
    }

    override fun observeCustomerDisplaySettings(
        businessId: String,
        branchId: String
    ): Flow<CustomerDisplaySettings?> = callbackFlow {
        val safeBranchId = branchId.ifBlank { "default" }
        var branchDoc: CustomerDisplaySettings? = null
        var defaultDoc: CustomerDisplaySettings? = null

        fun emitBest() {
            trySend(branchDoc ?: defaultDoc)
        }

        val branchListener = settingsCol(businessId).document(safeBranchId)
            .addSnapshotListener { snap, _ ->
                branchDoc = snap?.takeIf { it.exists() }?.toObject(
                    CustomerDisplaySettings::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                emitBest()
            }

        val defaultListener = if (safeBranchId != "default") {
            settingsCol(businessId).document("default")
                .addSnapshotListener { snap, _ ->
                    defaultDoc = snap?.takeIf { it.exists() }?.toObject(
                        CustomerDisplaySettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    emitBest()
                }
        } else {
            null
        }

        awaitClose {
            branchListener.remove()
            defaultListener?.remove()
        }
    }

    override suspend fun saveCustomerDisplaySettings(
        business: Business,
        branchId: String,
        settings: CustomerDisplaySettings
    ): Result<CustomerDisplaySettings> = runCatching {
        ensureNetworkBestEffort()
        val safeBranchId = branchId.ifBlank { "default" }
        val docRef = settingsCol(business.id).document(safeBranchId)
        val existingUids = runCatching {
            docRef.get().await().toObject(CustomerDisplaySettings::class.java)?.authorizedCustomerUids
        }.getOrNull().orEmpty()
        val mergedUids = (existingUids + settings.authorizedCustomerUids).distinct().takeLast(20)

        val safeThankYouSec = settings.thankYouDurationSec.coerceIn(
            CustomerDisplaySettings.MIN_THANK_YOU_DURATION_SEC,
            CustomerDisplaySettings.MAX_THANK_YOU_DURATION_SEC
        )
        val cleaned = settings.copy(
            id = safeBranchId,
            businessId = business.id,
            branchId = safeBranchId,
            ownerId = business.ownerId,
            memberUids = business.memberUids.distinct(),
            authorizedCustomerUids = mergedUids,
            storeName = settings.storeName.trim().ifBlank { business.name }.take(120),
            welcomeTextMy = settings.welcomeTextMy.trim().take(300),
            welcomeTextEn = settings.welcomeTextEn.trim().take(300),
            promoBannerText = settings.promoBannerText.trim().take(240),
            returnToIdleDelaySec = safeThankYouSec,
            operatingStartHour = settings.operatingStartHour.coerceIn(0, 23),
            operatingEndHour = settings.operatingEndHour.coerceIn(0, 23),
            closedStoreMessage = settings.closedStoreMessage.trim().take(300),
            thankYouMessageMy = settings.thankYouMessageMy.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_MY }.take(300),
            thankYouMessageEn = settings.thankYouMessageEn.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_EN }.take(300),
            thankYouDurationSec = safeThankYouSec,
            thankYouAnimationStyle = settings.parsedThankYouAnimationStyle.name,
            thankYouBackgroundTheme = settings.parsedThankYouBackgroundTheme.name,
            thankYouBorderColorHex = settings.thankYouBorderColorHex.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_BORDER_HEX }.take(16),
            thankYouTextColorHex = settings.thankYouTextColorHex.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_TEXT_HEX }.take(16),
            thankYouAnimationIntensity = settings.parsedThankYouAnimationIntensity.name,
            updatedAt = Timestamp.now()
        )
        val payload = mapOf(
            "businessId" to cleaned.businessId,
            "branchId" to cleaned.branchId,
            "ownerId" to cleaned.ownerId,
            "memberUids" to cleaned.memberUids,
            "authorizedCustomerUids" to cleaned.authorizedCustomerUids,
            "storeName" to cleaned.storeName,
            "logoImageUrl" to cleaned.logoImageUrl,
            "logoStoragePath" to cleaned.logoStoragePath.take(300),
            "wallpaperImageUrl" to cleaned.wallpaperImageUrl,
            "wallpaperStoragePath" to cleaned.wallpaperStoragePath.take(300),
            "welcomeTextMy" to cleaned.welcomeTextMy,
            "welcomeTextEn" to cleaned.welcomeTextEn,
            "promoBannerText" to cleaned.promoBannerText,
            "themeStyle" to cleaned.parsedThemeStyle.name,
            "primaryColorHex" to cleaned.primaryColorHex.take(16),
            "accentColorHex" to cleaned.accentColorHex.take(16),
            "displayLanguage" to cleaned.parsedDisplayLanguage.name,
            "returnToIdleDelaySec" to cleaned.returnToIdleDelaySec,
            "operatingHoursEnabled" to cleaned.operatingHoursEnabled,
            "operatingStartHour" to cleaned.operatingStartHour,
            "operatingEndHour" to cleaned.operatingEndHour,
            "closedStoreMessage" to cleaned.closedStoreMessage,
            "thankYouMessageMy" to cleaned.thankYouMessageMy,
            "thankYouMessageEn" to cleaned.thankYouMessageEn,
            "thankYouDurationSec" to cleaned.thankYouDurationSec,
            "thankYouShowStoreLogo" to cleaned.thankYouShowStoreLogo,
            "thankYouShowBusinessName" to cleaned.thankYouShowBusinessName,
            "thankYouAnimationStyle" to cleaned.thankYouAnimationStyle,
            "thankYouBackgroundTheme" to cleaned.thankYouBackgroundTheme,
            "thankYouBorderColorHex" to cleaned.thankYouBorderColorHex,
            "thankYouTextColorHex" to cleaned.thankYouTextColorHex,
            "thankYouAnimationIntensity" to cleaned.thankYouAnimationIntensity,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        docRef.set(payload, SetOptions.merge()).await()
        cleaned
    }.onFailure { err ->
        handleFirestoreError(err, OperationType.WRITE, "businesses/${business.id}/customer_display_settings/$branchId")
    }

    private fun sessionToWriteMap(session: PosDisplaySession): Map<String, Any> = mapOf(
        "sessionId" to session.sessionId,
        "businessId" to session.businessId,
        "branchId" to session.branchId,
        "branchName" to session.branchName,
        "businessName" to session.businessName,
        "ownerId" to session.ownerId,
        "memberUids" to session.memberUids,
        "authorizedCustomerUids" to session.authorizedCustomerUids,
        "ownerDeviceId" to session.ownerDeviceId,
        "ownerDeviceName" to session.ownerDeviceName,
        "customerDeviceId" to session.customerDeviceId,
        "customerDeviceName" to session.customerDeviceName,
        "pairingStatus" to session.pairingStatus,
        "activePairingCode" to session.activePairingCode,
        "displayState" to session.displayState,
        "displayStage" to session.displayStage,
        "devicePairId" to session.resolvedDevicePairId,
        "activeTransactionId" to session.activeTransactionId,
        "lastEventId" to session.lastEventId,
        "lastEventType" to session.lastEventType,
        "lastEventTimestampMs" to session.lastEventTimestampMs,
        "lastEventSequence" to session.lastEventSequence,
        "payloadVersion" to DualPosRealtimeEvent.CURRENT_PAYLOAD_VERSION,
        "paymentStatus" to session.paymentStatus,
        "paymentNotice" to session.paymentNotice,
        "serverConfirmed" to session.serverConfirmed,
        "sessionExpiresAtMs" to session.sessionExpiresAtMs,
        "items" to emptyList<Map<String, Any>>(),
        "itemCount" to session.itemCount,
        "subtotalMmk" to session.subtotalMmk,
        "discountMmk" to session.discountMmk,
        "taxMmk" to session.taxMmk,
        "serviceChargeMmk" to session.serviceChargeMmk,
        "grandTotalMmk" to session.grandTotalMmk,
        "selectedPaymentMethod" to session.selectedPaymentMethod,
        "mmQrImageUrl" to session.mmQrImageUrl,
        "mmQrStatus" to session.mmQrStatus,
        "completedReceiptNumber" to session.completedReceiptNumber,
        "completedAmountMmk" to session.completedAmountMmk,
        "returnToIdleDelaySec" to session.returnToIdleDelaySec.coerceIn(1, 60),
        "ownerLastHeartbeatMs" to session.ownerLastHeartbeatMs,
        "customerLastHeartbeatMs" to session.customerLastHeartbeatMs,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        private const val TAG = "FirestoreDualPosRepo"
        const val PAIRING_TOKEN_TTL_MS = 10L * 60L * 1000L // 10 minutes
        const val SESSION_EXPIRY_TTL_MS = 12L * 60L * 60L * 1000L // 12 hours operating shift
    }
}

/**
 * In-memory real-time repository used for Debug Preview mode and deterministic two-tablet
 * Robolectric / Compose UI integration tests. Supports simulated Firebase stream errors.
 */
class InMemoryDualPosRepository(
    private val currentUidProvider: () -> String = { "customer_tablet_uid" }
) : DualPosDataSource {
    private val sessionsFlow = MutableStateFlow<Map<String, PosDisplaySession>>(emptyMap())
    private val tokensFlow = MutableStateFlow<Map<String, PairingTokenRecord>>(emptyMap())
    private val settingsFlow = MutableStateFlow<Map<String, CustomerDisplaySettings>>(emptyMap())
    private val simulatedStreamError = MutableStateFlow<String?>(null)

    private fun sessionKey(businessId: String, sessionId: String) = "$businessId::$sessionId"
    private fun settingsKey(businessId: String, branchId: String) = "$businessId::${branchId.ifBlank { "default" }}"

    fun setSimulatedFirebaseError(errorMessage: String?) {
        simulatedStreamError.value = errorMessage
    }

    fun getTokenSnapshot(code: String): PairingTokenRecord? = tokensFlow.value[code.uppercase()]

    override suspend fun createOrResumeOwnerSession(
        business: Business,
        branchId: String,
        branchName: String,
        sessionId: String,
        ownerDeviceId: String,
        ownerDeviceName: String,
        returnToIdleDelaySec: Int
    ): Result<PosDisplaySession> = runCatching {
        val nowMs = System.currentTimeMillis()
        val key = sessionKey(business.id, sessionId)
        val existing = sessionsFlow.value[key]
        val next = existing?.copy(
            branchId = branchId.ifBlank { "default" },
            branchName = branchName,
            businessName = business.name,
            ownerDeviceId = ownerDeviceId,
            ownerDeviceName = ownerDeviceName,
            returnToIdleDelaySec = returnToIdleDelaySec.coerceIn(1, 60),
            ownerLastHeartbeatMs = nowMs,
            updatedAt = Timestamp.now()
        ) ?: PosDisplaySession(
            id = sessionId,
            sessionId = sessionId,
            businessId = business.id,
            branchId = branchId.ifBlank { "default" },
            branchName = branchName,
            businessName = business.name,
            ownerId = business.ownerId,
            memberUids = business.memberUids.ifEmpty { listOf(business.ownerId) },
            ownerDeviceId = ownerDeviceId,
            ownerDeviceName = ownerDeviceName,
            pairingStatus = PairingStatus.UNPAIRED.name,
            displayState = CustomerDisplayState.IDLE.name,
            displayStage = CustomerDisplayStage.IDLE_WALLPAPER.name,
            returnToIdleDelaySec = returnToIdleDelaySec.coerceIn(1, 60),
            ownerLastHeartbeatMs = nowMs,
            updatedAt = Timestamp.now()
        )
        sessionsFlow.value = sessionsFlow.value + (key to next)
        next
    }

    override suspend fun generatePairingToken(
        business: Business,
        branchId: String,
        branchName: String,
        sessionId: String,
        ownerDeviceId: String,
        ownerDeviceName: String
    ): Result<PairingTokenRecord> = runCatching {
        val nowMs = System.currentTimeMillis()
        val session = createOrResumeOwnerSession(
            business, branchId, branchName, sessionId, ownerDeviceId, ownerDeviceName, 5
        ).getOrThrow()
        val code = PairingCodeGenerator.generateSixCharCode()
        val token = PairingTokenRecord(
            id = code,
            code = code,
            businessId = business.id,
            businessName = business.name,
            branchId = branchId.ifBlank { "default" },
            branchName = branchName,
            sessionId = sessionId,
            ownerId = business.ownerId,
            ownerDeviceId = ownerDeviceId,
            ownerDeviceName = ownerDeviceName,
            status = "ACTIVE",
            expiresAtMs = nowMs + FirestoreDualPosRepository.PAIRING_TOKEN_TTL_MS,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now()
        )
        tokensFlow.value = tokensFlow.value + (code to token)
        sessionsFlow.value = sessionsFlow.value + (
            sessionKey(business.id, sessionId) to session.copy(
                activePairingCode = code,
                pairingStatus = PairingStatus.PAIRING_PENDING.name,
                ownerLastHeartbeatMs = nowMs,
                updatedAt = Timestamp.now()
            )
            )
        token
    }

    override suspend fun claimPairingToken(
        rawCodeOrQr: String,
        customerDeviceId: String,
        customerDeviceName: String
    ): Result<PosDisplaySession> = runCatching {
        val code = PairingQrCodec.extractTokenCode(rawCodeOrQr)
        val token = tokensFlow.value[code]
            ?: throw IllegalArgumentException("Pairing code '$code' not found.")
        val nowMs = System.currentTimeMillis()
        if (token.status != "ACTIVE") {
            throw IllegalStateException("This pairing code has already been used or revoked.")
        }
        if (token.isExpired(nowMs)) {
            throw IllegalStateException("This pairing code has expired.")
        }
        val uid = currentUidProvider()
        val key = sessionKey(token.businessId, token.sessionId)
        val session = sessionsFlow.value[key]
            ?: throw IllegalStateException("Owner POS session not found.")

        tokensFlow.value = tokensFlow.value + (
            code to token.copy(
                status = "CLAIMED",
                claimedByUid = uid,
                claimedByDeviceId = customerDeviceId,
                claimedByDeviceName = customerDeviceName,
                claimedDeviceRole = DeviceRole.CUSTOMER_DISPLAY.name,
                updatedAt = Timestamp.now()
            )
            )
        val updatedSession = session.copy(
            authorizedCustomerUids = (session.authorizedCustomerUids + uid).distinct(),
            customerDeviceId = customerDeviceId,
            customerDeviceName = customerDeviceName,
            pairingStatus = PairingStatus.PAIRED.name,
            customerLastHeartbeatMs = nowMs,
            updatedAt = Timestamp.now()
        )
        sessionsFlow.value = sessionsFlow.value + (key to updatedSession)
        updatedSession
    }

    override suspend fun unpairSession(
        businessId: String,
        sessionId: String,
        activePairingCode: String?
    ): Result<Unit> = runCatching {
        val key = sessionKey(businessId, sessionId)
        val current = sessionsFlow.value[key] ?: return@runCatching
        sessionsFlow.value = sessionsFlow.value + (
            key to current.copy(
                pairingStatus = PairingStatus.REVOKED.name,
                customerDeviceId = "",
                customerDeviceName = "",
                authorizedCustomerUids = emptyList(),
                activePairingCode = "",
                displayState = CustomerDisplayState.IDLE.name,
                activeTransactionId = "",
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
                completedAmountMmk = 0L,
                updatedAt = Timestamp.now()
            )
            )
        if (!activePairingCode.isNullOrBlank()) {
            val upper = activePairingCode.trim().uppercase()
            tokensFlow.value[upper]?.let { token ->
                if (token.status == "ACTIVE") {
                    tokensFlow.value = tokensFlow.value + (upper to token.copy(status = "REVOKED"))
                }
            }
        }
    }

    override suspend fun publishSessionDisplay(
        businessId: String,
        sessionId: String,
        displayState: CustomerDisplayState,
        activeTransactionId: String,
        items: List<CustomerCartLine>,
        subtotalMmk: Long,
        discountMmk: Long,
        taxMmk: Long,
        serviceChargeMmk: Long,
        grandTotalMmk: Long,
        selectedPaymentMethod: String,
        mmQrImageUrl: String,
        mmQrStatus: String,
        completedReceiptNumber: String,
        completedAmountMmk: Long,
        returnToIdleDelaySec: Int,
        displayStage: CustomerDisplayStage?,
        eventType: DualPosEventType?,
        eventId: String,
        eventSequence: Long,
        paymentStatus: String,
        paymentNotice: String,
        serverConfirmed: Boolean
    ): Result<Unit> = runCatching {
        simulatedStreamError.value?.let { throw IllegalStateException(it) }
        val nowMs = System.currentTimeMillis()
        val key = sessionKey(businessId, sessionId)
        val current = sessionsFlow.value[key] ?: return@runCatching
        val isIdleReset = displayState == CustomerDisplayState.IDLE || displayState == CustomerDisplayState.CLOSED_NIGHT
        val resolvedStage = displayStage ?: when (displayState) {
            CustomerDisplayState.IDLE, CustomerDisplayState.CLOSED_NIGHT -> CustomerDisplayStage.IDLE_WALLPAPER
            CustomerDisplayState.SHOPPING -> CustomerDisplayStage.CHECKOUT_PREVIEW
            CustomerDisplayState.PAYMENT_SELECTION -> {
                if (selectedPaymentMethod.equals("CASH", ignoreCase = true)) {
                    CustomerDisplayStage.CASH_PAYMENT
                } else {
                    CustomerDisplayStage.CHECKOUT_PREVIEW
                }
            }
            CustomerDisplayState.MM_QR_PAYMENT -> CustomerDisplayStage.MMQR_PAYMENT
            CustomerDisplayState.PAYMENT_COMPLETED -> CustomerDisplayStage.PAYMENT_COMPLETED
        }
        val resolvedEventType = eventType ?: when (resolvedStage) {
            CustomerDisplayStage.IDLE_WALLPAPER, CustomerDisplayStage.RETURN_TO_IDLE -> DualPosEventType.RETURN_TO_IDLE
            CustomerDisplayStage.CHECKOUT_PREVIEW -> DualPosEventType.CART_UPDATED
            CustomerDisplayStage.CASH_PAYMENT -> DualPosEventType.CASH_SELECTED
            CustomerDisplayStage.MMQR_PAYMENT -> DualPosEventType.MMQR_SELECTED
            CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> DualPosEventType.PAYMENT_PENDING
            CustomerDisplayStage.PAYMENT_COMPLETED -> DualPosEventType.PAYMENT_COMPLETED
            CustomerDisplayStage.THANK_YOU -> DualPosEventType.THANK_YOU_STARTED
        }
        val resolvedEventId = eventId.ifBlank { "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
        val updated = current.copy(
            displayState = displayState.name,
            displayStage = resolvedStage.name,
            devicePairId = current.resolvedDevicePairId,
            activeTransactionId = if (isIdleReset) "" else activeTransactionId,
            lastEventId = resolvedEventId,
            lastEventType = resolvedEventType.name,
            lastEventTimestampMs = nowMs,
            lastEventSequence = eventSequence.coerceAtLeast(0L),
            payloadVersion = DualPosRealtimeEvent.CURRENT_PAYLOAD_VERSION,
            paymentStatus = if (isIdleReset) "" else paymentStatus,
            paymentNotice = paymentNotice,
            serverConfirmed = serverConfirmed && displayState == CustomerDisplayState.PAYMENT_COMPLETED,
            sessionExpiresAtMs = nowMs + FirestoreDualPosRepository.SESSION_EXPIRY_TTL_MS,
            items = if (isIdleReset) emptyList() else items,
            itemCount = if (isIdleReset) 0L else items.sumOf { it.quantity.coerceAtLeast(0L) },
            subtotalMmk = if (isIdleReset) 0L else subtotalMmk,
            discountMmk = if (isIdleReset) 0L else discountMmk,
            taxMmk = if (isIdleReset) 0L else taxMmk,
            serviceChargeMmk = if (isIdleReset) 0L else serviceChargeMmk,
            grandTotalMmk = if (isIdleReset) 0L else grandTotalMmk,
            selectedPaymentMethod = if (isIdleReset) "" else selectedPaymentMethod,
            mmQrImageUrl = if (displayState == CustomerDisplayState.MM_QR_PAYMENT) mmQrImageUrl else "",
            mmQrStatus = if (displayState == CustomerDisplayState.MM_QR_PAYMENT) mmQrStatus else "",
            completedReceiptNumber = if (displayState == CustomerDisplayState.PAYMENT_COMPLETED) completedReceiptNumber else "",
            completedAmountMmk = if (displayState == CustomerDisplayState.PAYMENT_COMPLETED) completedAmountMmk else 0L,
            returnToIdleDelaySec = returnToIdleDelaySec.coerceIn(1, 60),
            ownerLastHeartbeatMs = nowMs,
            updatedAt = Timestamp.now()
        )
        sessionsFlow.value = sessionsFlow.value + (key to updated)
    }

    fun getCurrentSessionSnapshot(businessId: String, sessionId: String): PosDisplaySession? =
        sessionsFlow.value[sessionKey(businessId, sessionId)]

    fun reemitSessionSnapshotForTest(businessId: String, sessionId: String, mutate: (PosDisplaySession) -> PosDisplaySession = { it }) {
        val key = sessionKey(businessId, sessionId)
        val current = sessionsFlow.value[key] ?: return
        sessionsFlow.value = sessionsFlow.value + (key to mutate(current))
    }

    override suspend fun sendOwnerHeartbeat(businessId: String, sessionId: String): Result<Unit> = runCatching {
        simulatedStreamError.value?.let { throw IllegalStateException(it) }
        val key = sessionKey(businessId, sessionId)
        val current = sessionsFlow.value[key] ?: return@runCatching
        sessionsFlow.value = sessionsFlow.value + (key to current.copy(ownerLastHeartbeatMs = System.currentTimeMillis()))
    }

    override suspend fun sendCustomerHeartbeat(businessId: String, sessionId: String): Result<Unit> = runCatching {
        simulatedStreamError.value?.let { throw IllegalStateException(it) }
        val key = sessionKey(businessId, sessionId)
        val current = sessionsFlow.value[key] ?: return@runCatching
        sessionsFlow.value = sessionsFlow.value + (key to current.copy(customerLastHeartbeatMs = System.currentTimeMillis()))
    }

    override fun observeSessionWithStatus(
        businessId: String,
        sessionId: String
    ): Flow<DualPosSessionStreamEvent> {
        val key = sessionKey(businessId, sessionId)
        return kotlinx.coroutines.flow.combine(sessionsFlow, simulatedStreamError) { map, err ->
            DualPosSessionStreamEvent(
                session = map[key],
                isFromCache = false,
                errorMessage = err
            )
        }
    }

    override fun observeCustomerDisplaySettings(
        businessId: String,
        branchId: String
    ): Flow<CustomerDisplaySettings?> {
        val primaryKey = settingsKey(businessId, branchId)
        val fallbackKey = settingsKey(businessId, "default")
        return settingsFlow.map { map -> map[primaryKey] ?: map[fallbackKey] }
    }

    override suspend fun saveCustomerDisplaySettings(
        business: Business,
        branchId: String,
        settings: CustomerDisplaySettings
    ): Result<CustomerDisplaySettings> = runCatching {
        val safeBranch = branchId.ifBlank { "default" }
        val safeThankYouSec = settings.thankYouDurationSec.coerceIn(
            CustomerDisplaySettings.MIN_THANK_YOU_DURATION_SEC,
            CustomerDisplaySettings.MAX_THANK_YOU_DURATION_SEC
        )
        val saved = settings.copy(
            id = safeBranch,
            businessId = business.id,
            branchId = safeBranch,
            ownerId = business.ownerId,
            memberUids = business.memberUids,
            storeName = settings.storeName.ifBlank { business.name },
            returnToIdleDelaySec = safeThankYouSec,
            thankYouDurationSec = safeThankYouSec,
            thankYouMessageMy = settings.thankYouMessageMy.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_MY },
            thankYouMessageEn = settings.thankYouMessageEn.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_EN },
            updatedAt = Timestamp.now()
        )
        settingsFlow.value = settingsFlow.value + (settingsKey(business.id, safeBranch) to saved)
        saved
    }

    companion object {
        val sharedPreviewInstance: InMemoryDualPosRepository by lazy { InMemoryDualPosRepository() }
    }
}
