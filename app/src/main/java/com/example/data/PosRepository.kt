package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class PosRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : PosDataSource {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    override suspend fun ensureFirebaseConnected(businessId: String?): Result<Unit> {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            Log.w(DIAG_TAG, "FirebaseCheck authSignedIn=false result=AUTH_REQUIRED")
            return Result.failure(
                IllegalStateException("Google sign-in session is missing. Please sign in again.")
            )
        }
        return try {
            // Ensure Firestore network is explicitly enabled and never stuck offline
            db.enableNetwork().await()
            val probeRef = if (!businessId.isNullOrBlank()) {
                db.collection("businesses").document(businessId)
            } else {
                db.collection("users").document(currentUser.uid)
            }
            // Source.SERVER guarantees genuine server acknowledgement (never local cache)
            probeRef.get(Source.SERVER).await()
            Log.i(DIAG_TAG, "FirebaseCheck authSignedIn=true firebaseState=FIREBASE_CONNECTED result=OK")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val fsCode = extractFirestoreCode(e)
            Log.w(
                DIAG_TAG,
                "FirebaseCheck authSignedIn=true firestoreCode=${fsCode ?: e.javaClass.simpleName} result=FAILED"
            )
            Result.failure(e)
        }
    }

    private fun extractFirestoreCode(err: Throwable?): String? =
        generateSequence(err) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
            ?.code
            ?.name

    private fun generateSafeId(prefix: String): String {
        val raw = UUID.randomUUID().toString().replace("-", "").take(16)
        return "${prefix}_$raw"
    }

    private fun generateJoinCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars.random() }.joinToString("")
    }

    private fun generateReceiptNumber(): String {
        val datePart = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val suffix = (1000..9999).random()
        return "MP-$datePart-$suffix"
    }

    // --- USER PROFILE ---

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    override suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to (user.email.orEmpty().lowercase(Locale.US)).take(150),
                    "displayName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "Shop Owner").take(100),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveBusinessPaymentSettings(
        business: Business,
        branchId: String,
        mmQrImageUrl: String?,
        mmQrConfigured: Boolean,
        actorRole: UserRole,
        hasPaymentSettingsPermission: Boolean,
        mmQrStoragePath: String?,
        mmQrStorageBackend: String
    ): Result<BusinessPaymentSettings> {
        val safeBranchId = branchId.trim().ifBlank { "default" }.take(128)
        val path = "businesses/${business.id}/businessPaymentSettings/$safeBranchId"
        return try {
            val uid = requireUserId()
            if (actorRole != UserRole.OWNER && !hasPaymentSettingsPermission) {
                throw UnauthorizedPaymentActionException(
                    "Only the business owner or an authorized payment manager can modify MM QR settings."
                )
            }
            val rawUrl = mmQrImageUrl?.trim()?.takeIf { it.isNotBlank() }
            val cleanUrl = if (rawUrl != null) {
                val isHttps = rawUrl.startsWith("https://") && rawUrl.length <= 2_000
                val isInlineQr = (rawUrl.startsWith("data:image/png;base64,") ||
                    rawUrl.startsWith("data:image/jpeg;base64,")) && rawUrl.length <= 800_000
                if (!isHttps && !isInlineQr) {
                    throw IllegalArgumentException(
                        "Invalid MM QR image reference. Only HTTPS Firebase Storage URLs or validated PNG/JPEG data URIs are permitted."
                    )
                }
                rawUrl
            } else {
                null
            }
            val configured = mmQrConfigured && cleanUrl != null
            val cleanStoragePath = if (configured) {
                mmQrStoragePath?.trim()?.takeIf { it.isNotBlank() }?.take(300)
            } else {
                null
            }
            val validBackend = runCatching { QrStorageBackend.valueOf(mmQrStorageBackend) }
                .getOrDefault(QrStorageBackend.FIREBASE_STORAGE).name

            val payload = buildMap<String, Any> {
                put("businessId", business.id)
                put("branchId", safeBranchId)
                put("ownerId", business.ownerId)
                put("memberUids", business.memberUids)
                if (configured) put("mmQrImageUrl", cleanUrl!!)
                if (cleanStoragePath != null) put("mmQrStoragePath", cleanStoragePath)
                put("mmQrStorageBackend", validBackend)
                put("mmQrConfigured", configured)
                put("updatedBy", uid)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            db.collection("businesses").document(business.id)
                .collection("businessPaymentSettings").document(safeBranchId)
                .set(payload)
                .await()

            Result.success(
                BusinessPaymentSettings(
                    id = safeBranchId,
                    businessId = business.id,
                    branchId = safeBranchId,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    mmQrImageUrl = if (configured) cleanUrl else null,
                    mmQrStoragePath = cleanStoragePath,
                    mmQrStorageBackend = validBackend,
                    mmQrConfigured = configured,
                    updatedBy = uid,
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- BUSINESS SETUP & MULTI-BRANCH ---

    override suspend fun createBusinessWithSetup(
        businessName: String,
        businessType: String,
        address: String,
        phone: String,
        mainBranchName: String,
        ownerName: String,
        preloadDemoMart: Boolean
    ): Result<String> {
        val businessId = generateSafeId("biz")
        val path = "businesses/$businessId"
        return try {
            val uid = requireUserId()
            val email = auth.currentUser?.email.orEmpty().lowercase(Locale.US).take(150)
            val cleanName = businessName.trim().take(120)
            val cleanType = businessType.trim().ifBlank { "Mini Mart" }.take(80)
            val cleanAddress = address.trim().take(300)
            val cleanPhone = phone.trim().take(40)
            val cleanBranch = mainBranchName.trim().ifBlank { "Main Branch" }.take(100)
            val cleanOwner = ownerName.trim().ifBlank { "Owner" }.take(100)
            require(cleanName.isNotBlank()) { "Business name is required" }

            val branchId = generateSafeId("br")
            val memberUids = listOf(uid)
            val bizRef = db.collection("businesses").document(businessId)

            val batch = db.batch()
            batch.set(
                bizRef,
                mapOf(
                    "ownerId" to uid,
                    "ownerUid" to uid,
                    "ownerEmail" to email,
                    "status" to "ACTIVE",
                    "memberUids" to memberUids,
                    "name" to cleanName,
                    "businessType" to cleanType,
                    "address" to cleanAddress,
                    "phone" to cleanPhone,
                    "currency" to "MMK",
                    "joinCode" to generateJoinCode(),
                    "ownerName" to cleanOwner,
                    "taxRatePercent" to 0L,
                    "serviceChargePercent" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                bizRef.collection("members").document(uid),
                mapOf(
                    "userId" to uid,
                    "businessId" to businessId,
                    "ownerId" to uid,
                    "memberUids" to memberUids,
                    "displayName" to cleanOwner,
                    "email" to email,
                    "role" to UserRole.OWNER.name,
                    "branchId" to branchId,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                bizRef.collection("branches").document(branchId),
                mapOf(
                    "businessId" to businessId,
                    "ownerId" to uid,
                    "memberUids" to memberUids,
                    "name" to cleanBranch,
                    "address" to cleanAddress,
                    "phone" to cleanPhone,
                    "mainBranch" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            if (preloadDemoMart) {
                data class DemoSpec(
                    val docId: String,
                    val name: String,
                    val sku: String,
                    val barcode: String,
                    val category: String,
                    val unit: String,
                    val variants: List<String>,
                    val imageUri: String,
                    val purchasePrice: Long,
                    val sellingPrice: Long,
                    val stock: Long,
                    val minAlert: Long
                )

                val demos = listOf(
                    DemoSpec(
                        docId = generateSafeId("prd"),
                        name = "Coca-Cola",
                        sku = "BEV-001",
                        barcode = "5449000000996",
                        category = "Beverages",
                        unit = "bottle",
                        variants = listOf("330ml Can", "500ml Bottle"),
                        imageUri = PresetProductImages.COCA_COLA,
                        purchasePrice = 750L,
                        sellingPrice = 1000L,
                        stock = 5L,
                        minAlert = 3L
                    ),
                    DemoSpec(
                        docId = generateSafeId("prd"),
                        name = "Drinking Water",
                        sku = "BEV-002",
                        barcode = "8850999320014",
                        category = "Beverages",
                        unit = "bottle",
                        variants = listOf("1L"),
                        imageUri = PresetProductImages.WATER,
                        purchasePrice = 300L,
                        sellingPrice = 500L,
                        stock = 10L,
                        minAlert = 4L
                    ),
                    DemoSpec(
                        docId = generateSafeId("prd"),
                        name = "Instant Noodles",
                        sku = "FOOD-001",
                        barcode = "8850123456789",
                        category = "Snacks & Food",
                        unit = "pack",
                        variants = listOf("Chicken", "Spicy"),
                        imageUri = PresetProductImages.NOODLES,
                        purchasePrice = 700L,
                        sellingPrice = 1000L,
                        stock = 20L,
                        minAlert = 5L
                    )
                )

                demos.forEach { d ->
                    batch.set(
                        bizRef.collection("products").document(d.docId),
                        mapOf(
                            "businessId" to businessId,
                            "branchId" to branchId,
                            "ownerId" to uid,
                            "memberUids" to memberUids,
                            "name" to d.name,
                            "sku" to d.sku,
                            "barcode" to d.barcode,
                            "category" to d.category,
                            "unit" to d.unit,
                            "variants" to d.variants,
                            "imageUri" to d.imageUri,
                            "purchasePriceMmk" to d.purchasePrice,
                            "sellingPriceMmk" to d.sellingPrice,
                            "stockQuantity" to d.stock,
                            "minStockAlert" to d.minAlert,
                            "active" to true,
                            "archived" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    batch.set(
                        bizRef.collection("stock_movements").document(generateSafeId("mov")),
                        mapOf(
                            "businessId" to businessId,
                            "branchId" to branchId,
                            "ownerId" to uid,
                            "memberUids" to memberUids,
                            "productId" to d.docId,
                            "productName" to d.name,
                            "type" to StockMovementType.INITIAL.name,
                            "quantityDelta" to d.stock,
                            "previousStock" to 0L,
                            "newStock" to d.stock,
                            "note" to "Demo Mart initial inventory",
                            "performedBy" to uid,
                            "performedByName" to cleanOwner,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            val userRef = db.collection("users").document(uid)
            val existingUser = userRef.get().await()
            if (existingUser.exists()) {
                batch.update(
                    userRef,
                    mapOf(
                        "displayName" to cleanOwner,
                        "businessId" to businessId,
                        "branchId" to branchId,
                        "role" to UserRole.OWNER.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    userRef,
                    mapOf(
                        "userId" to uid,
                        "email" to email,
                        "displayName" to cleanOwner,
                        "businessId" to businessId,
                        "branchId" to branchId,
                        "role" to UserRole.OWNER.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(businessId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun joinBusinessAsEmployee(businessIdInput: String, displayName: String): Result<Unit> {
        val businessId = businessIdInput.trim()
        val path = "businesses/$businessId"
        return try {
            val uid = requireUserId()
            val email = auth.currentUser?.email?.lowercase(Locale.US)
                ?: throw IllegalStateException("Google email is required to verify staff invite.")
            require(businessId.isNotBlank()) { "Business ID is required" }

            val bizRef = db.collection("businesses").document(businessId)
            val inviteRef = bizRef.collection("invites").document(email)
            val inviteSnap = inviteRef.get().await()
            if (!inviteSnap.exists()) {
                throw IllegalStateException("No pending staff invitation found for $email in this business.")
            }
            val invite = inviteSnap.toObject(StaffInvite::class.java)
                ?: throw IllegalStateException("Invalid invite record.")
            if (invite.status != "PENDING") {
                throw IllegalStateException("This invitation has already been used.")
            }

            val bizSnap = bizRef.get().await()
            val biz = bizSnap.toObject(Business::class.java)
                ?: throw IllegalStateException("Business not found.")
            val updatedMemberUids = (biz.memberUids + uid).distinct()
            val cleanName = displayName.trim().ifBlank { "Cashier" }.take(100)

            val batch = db.batch()
            batch.update(
                bizRef,
                mapOf(
                    "memberUids" to updatedMemberUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                bizRef.collection("members").document(uid),
                mapOf(
                    "userId" to uid,
                    "businessId" to businessId,
                    "ownerId" to biz.ownerId,
                    "memberUids" to updatedMemberUids,
                    "displayName" to cleanName,
                    "email" to email,
                    "role" to UserRole.EMPLOYEE.name,
                    "branchId" to invite.branchId,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                inviteRef,
                mapOf(
                    "status" to "ACCEPTED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val userRef = db.collection("users").document(uid)
            batch.update(
                userRef,
                mapOf(
                    "displayName" to cleanName,
                    "businessId" to businessId,
                    "branchId" to invite.branchId,
                    "role" to UserRole.EMPLOYEE.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- REALTIME OBSERVERS (STRICTLY ALIGNED WITH firestore.rules) ---

    override fun observeBusiness(businessId: String): Flow<Business?> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId"
        emitAll(
            db.collection("businesses").document(businessId)
                .snapshots()
                .map { it.toObject(Business::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    override fun observeBranches(businessId: String): Flow<List<Branch>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/branches"
        emitAll(
            db.collection("businesses").document(businessId).collection("branches")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Branch::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.mainBranch }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observePaymentSettings(businessId: String): Flow<List<BusinessPaymentSettings>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/businessPaymentSettings"
        emitAll(
            db.collection("businesses").document(businessId).collection("businessPaymentSettings")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BusinessPaymentSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observePaymentTransactions(businessId: String): Flow<List<PaymentTransaction>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/paymentTransactions"
        emitAll(
            db.collection("businesses").document(businessId).collection("paymentTransactions")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        PaymentTransaction::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeMembers(businessId: String): Flow<List<BusinessMember>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/members"
        emitAll(
            db.collection("businesses").document(businessId).collection("members")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(BusinessMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.role }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeInvites(businessId: String): Flow<List<StaffInvite>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/invites"
        emitAll(
            db.collection("businesses").document(businessId).collection("invites")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StaffInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeProducts(businessId: String): Flow<List<Product>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/products"
        emitAll(
            db.collection("businesses").document(businessId).collection("products")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeSales(businessId: String): Flow<List<Sale>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/sales"
        emitAll(
            db.collection("businesses").document(businessId).collection("sales")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Sale::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeStockMovements(businessId: String): Flow<List<StockMovement>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/stock_movements"
        emitAll(
            db.collection("businesses").document(businessId).collection("stock_movements")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(StockMovement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    // --- BUSINESS & BRANCH & STAFF MUTATIONS ---

    override suspend fun updateBusinessProfile(
        businessId: String,
        name: String,
        businessType: String,
        address: String,
        phone: String,
        ownerName: String,
        taxRatePercent: Long,
        serviceChargePercent: Long
    ): Result<Unit> {
        val path = "businesses/$businessId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Business name is required" }
            db.collection("businesses").document(businessId).update(
                mapOf(
                    "name" to cleanName,
                    "businessType" to businessType.trim().ifBlank { "Retail" }.take(80),
                    "address" to address.trim().take(300),
                    "phone" to phone.trim().take(40),
                    "ownerName" to ownerName.trim().ifBlank { "Owner" }.take(100),
                    "taxRatePercent" to taxRatePercent.coerceIn(0L, 50L),
                    "serviceChargePercent" to serviceChargePercent.coerceIn(0L, 50L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun addBranch(
        business: Business,
        name: String,
        address: String,
        phone: String
    ): Result<Unit> {
        val branchId = generateSafeId("br")
        val path = "businesses/${business.id}/branches/$branchId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(100)
            require(cleanName.isNotBlank()) { "Branch name is required" }
            db.collection("businesses").document(business.id)
                .collection("branches").document(branchId)
                .set(
                    mapOf(
                        "businessId" to business.id,
                        "ownerId" to business.ownerId,
                        "memberUids" to business.memberUids,
                        "name" to cleanName,
                        "address" to address.trim().take(300),
                        "phone" to phone.trim().take(40),
                        "mainBranch" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun inviteEmployee(
        business: Business,
        branchId: String,
        emailInput: String
    ): Result<Unit> {
        val normalizedEmail = emailInput.trim().lowercase(Locale.US)
        val path = "businesses/${business.id}/invites/$normalizedEmail"
        return try {
            requireUserId()
            require(normalizedEmail.contains("@") && normalizedEmail.length in 3..150) {
                "Valid employee Google email required"
            }
            db.collection("businesses").document(business.id)
                .collection("invites").document(normalizedEmail)
                .set(
                    mapOf(
                        "businessId" to business.id,
                        "ownerId" to business.ownerId,
                        "memberUids" to business.memberUids,
                        "email" to normalizedEmail,
                        "role" to UserRole.EMPLOYEE.name,
                        "branchId" to branchId,
                        "status" to "PENDING",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- PRODUCT CRUD WITH DUPLICATE BARCODE GUARD & ARCHIVING ---

    override suspend fun saveProduct(
        business: Business,
        branchId: String,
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
        performedByName: String
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = name.trim().take(120)
        val cleanSku = sku.trim().take(64)
        val cleanBarcode = barcode.trim().take(64)
        val cleanCategory = category.trim().ifBlank { "General" }.take(60)
        val cleanUnit = unit.trim().ifBlank { "pcs" }.take(24)
        val cleanVariants = variants.map { it.trim().take(40) }.filter { it.isNotBlank() }.distinct().take(20)
        val safePurchase = purchasePriceMmk.coerceIn(0L, 1_000_000_000L)
        val safeSelling = sellingPriceMmk.coerceIn(0L, 1_000_000_000L)
        val safeStock = stockQuantity.coerceIn(0L, 10_000_000L)
        val safeAlert = minStockAlert.coerceIn(0L, 1_000_000L)
        val cleanImage = imageUri?.trim()?.takeIf { it.isNotBlank() }?.take(500)

        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Product name is required"))
        }

        val bizRef = db.collection("businesses").document(business.id)

        // Authoritative server-side duplicate barcode check within business
        if (cleanBarcode.isNotBlank()) {
            try {
                val dupQuery = bizRef.collection("products")
                    .whereArrayContains("memberUids", uid)
                    .whereEqualTo("barcode", cleanBarcode)
                    .get()
                    .await()
                val conflict = dupQuery.documents.firstOrNull { doc ->
                    doc.id != existingProduct?.id && (doc.getBoolean("archived") != true)
                }
                if (conflict != null) {
                    val conflictName = conflict.getString("name") ?: cleanBarcode
                    return Result.failure(DuplicateBarcodeException(cleanBarcode, conflictName))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // If offline or index warming, local ViewModel guard still enforces uniqueness
            }
        }

        return if (existingProduct == null) {
            val productId = generateSafeId("prd")
            val path = "businesses/${business.id}/products/$productId"
            try {
                val batch = db.batch()
                val productMap = buildMap<String, Any> {
                    put("businessId", business.id)
                    put("branchId", branchId)
                    put("ownerId", business.ownerId)
                    put("memberUids", business.memberUids)
                    put("name", cleanName)
                    put("sku", cleanSku)
                    put("barcode", cleanBarcode)
                    put("category", cleanCategory)
                    put("unit", cleanUnit)
                    put("variants", cleanVariants)
                    if (cleanImage != null) put("imageUri", cleanImage)
                    put("purchasePriceMmk", safePurchase)
                    put("sellingPriceMmk", safeSelling)
                    put("stockQuantity", safeStock)
                    put("minStockAlert", safeAlert)
                    put("active", true)
                    put("archived", false)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.set(bizRef.collection("products").document(productId), productMap)
                if (safeStock > 0L) {
                    batch.set(
                        bizRef.collection("stock_movements").document(generateSafeId("mov")),
                        mapOf(
                            "businessId" to business.id,
                            "branchId" to branchId,
                            "ownerId" to business.ownerId,
                            "memberUids" to business.memberUids,
                            "productId" to productId,
                            "productName" to cleanName,
                            "type" to StockMovementType.INITIAL.name,
                            "quantityDelta" to safeStock,
                            "previousStock" to 0L,
                            "newStock" to safeStock,
                            "note" to "Initial product creation",
                            "performedBy" to uid,
                            "performedByName" to performedByName.take(100),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                Result.failure(e)
            }
        } else {
            val path = "businesses/${business.id}/products/${existingProduct.id}"
            try {
                val prodRef = bizRef.collection("products").document(existingProduct.id)
                db.runTransaction { tx ->
                    val snap = tx.get(prodRef)
                    val currentStock = snap.getLong("stockQuantity") ?: 0L
                    val delta = safeStock - currentStock
                    val updates = buildMap<String, Any> {
                        put("name", cleanName)
                        put("sku", cleanSku)
                        put("barcode", cleanBarcode)
                        put("category", cleanCategory)
                        put("unit", cleanUnit)
                        put("variants", cleanVariants)
                        if (cleanImage != null) put("imageUri", cleanImage)
                        put("purchasePriceMmk", safePurchase)
                        put("sellingPriceMmk", safeSelling)
                        put("stockQuantity", safeStock)
                        put("minStockAlert", safeAlert)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    tx.update(prodRef, updates)
                    if (delta != 0L) {
                        val movRef = bizRef.collection("stock_movements").document(generateSafeId("mov"))
                        tx.set(
                            movRef,
                            mapOf(
                                "businessId" to business.id,
                                "branchId" to existingProduct.branchId,
                                "ownerId" to business.ownerId,
                                "memberUids" to business.memberUids,
                                "productId" to existingProduct.id,
                                "productName" to cleanName,
                                "type" to StockMovementType.ADJUSTMENT.name,
                                "quantityDelta" to delta,
                                "previousStock" to currentStock,
                                "newStock" to safeStock,
                                "note" to "Edited from product details",
                                "performedBy" to uid,
                                "performedByName" to performedByName.take(100),
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }.await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                Result.failure(e)
            }
        }
    }

    override suspend fun setProductArchived(
        businessId: String,
        productId: String,
        archived: Boolean
    ): Result<Unit> {
        val path = "businesses/$businessId/products/$productId"
        return try {
            requireUserId()
            db.collection("businesses").document(businessId)
                .collection("products").document(productId)
                .update(
                    mapOf(
                        "archived" to archived,
                        "active" to !archived,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteProduct(businessId: String, productId: String): Result<Unit> {
        val path = "businesses/$businessId/products/$productId"
        return try {
            requireUserId()
            db.collection("businesses").document(businessId)
                .collection("products").document(productId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- ATOMIC IDEMPOTENT POS CHECKOUT TRANSACTION ---

    override suspend fun completeSaleTransaction(
        business: Business,
        branchId: String,
        saleId: String,
        cartItems: List<CartItem>,
        discountMmk: Long,
        paymentMethod: PaymentMethod,
        cashReceivedMmk: Long,
        splitCashMmk: Long,
        splitBankQrMmk: Long,
        paymentReference: String?,
        cashierName: String
    ): Result<Sale> {
        val path = "businesses/${business.id}/sales/$saleId"
        return try {
            val uid = requireUserId()
            require(cartItems.isNotEmpty()) { "Cart cannot be empty" }
            require(saleId.isNotBlank()) { "Sale ID required for idempotency" }

            val bizRef = db.collection("businesses").document(business.id)
            val saleRef = bizRef.collection("sales").document(saleId)
            val receiptNumber = generateReceiptNumber()
            val cleanCashier = cashierName.trim().ifBlank { "Cashier" }.take(100)
            val cleanRef = paymentReference?.trim()?.takeIf { it.isNotBlank() }?.take(120)

            val completedSale = db.runTransaction { transaction ->
                // 1. Idempotency guard: never double-deduct on retried saleId
                val existingSaleSnap = transaction.get(saleRef)
                if (existingSaleSnap.exists()) {
                    return@runTransaction existingSaleSnap.toObject(
                        Sale::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: throw IllegalStateException("Sale already recorded")
                }

                // 2. Read business tax/service rates and all product docs BEFORE any writes
                val bizSnap = transaction.get(bizRef)
                val authTaxRate = bizSnap.getLong("taxRatePercent") ?: business.taxRatePercent
                val authServiceRate = bizSnap.getLong("serviceChargePercent") ?: business.serviceChargePercent

                data class VerifiedLine(
                    val productId: String,
                    val productName: String,
                    val barcode: String,
                    val quantity: Long,
                    val unitPriceMmk: Long,
                    val lineTotalMmk: Long,
                    val unitCostMmk: Long,
                    val cogsMmk: Long,
                    val previousStock: Long,
                    val newStock: Long
                )

                val verifiedLines = mutableListOf<VerifiedLine>()
                var authoritativeSubtotal = 0L
                var authoritativeTotalCogs = 0L
                var totalItemCount = 0L

                for (cartItem in cartItems) {
                    val prodRef = bizRef.collection("products").document(cartItem.product.id)
                    val prodSnap = transaction.get(prodRef)
                    if (!prodSnap.exists()) {
                        throw IllegalStateException("Product not found: ${cartItem.product.name}")
                    }
                    val currentStock = prodSnap.getLong("stockQuantity") ?: 0L
                    val authPrice = prodSnap.getLong("sellingPriceMmk") ?: 0L
                    val authUnitCost = (prodSnap.getLong("purchasePriceMmk") ?: 0L).coerceAtLeast(0L)
                    val authName = prodSnap.getString("name") ?: cartItem.product.name
                    val authBarcode = prodSnap.getString("barcode") ?: ""
                    val qty = cartItem.quantity

                    if (qty <= 0L) {
                        throw IllegalArgumentException("Invalid quantity for $authName")
                    }
                    if (currentStock < qty) {
                        throw InsufficientStockException(authName, currentStock, qty)
                    }

                    val effectiveUnitPrice = cartItem.product.sellingPriceMmk
                        .takeIf { it in 1L..1_000_000_000L } ?: authPrice
                    val lineTotal = effectiveUnitPrice * qty
                    val lineCogs = authUnitCost * qty
                    authoritativeSubtotal += lineTotal
                    authoritativeTotalCogs += lineCogs
                    totalItemCount += qty

                    verifiedLines.add(
                        VerifiedLine(
                            productId = cartItem.product.id,
                            productName = authName,
                            barcode = authBarcode,
                            quantity = qty,
                            unitPriceMmk = effectiveUnitPrice,
                            lineTotalMmk = lineTotal,
                            unitCostMmk = authUnitCost,
                            cogsMmk = lineCogs,
                            previousStock = currentStock,
                            newStock = currentStock - qty
                        )
                    )
                }

                // 3. Exact integer MMK totals + payment validation
                val totals = PosPricingCalculator.calculateTotals(
                    subtotalMmk = authoritativeSubtotal,
                    discountMmk = discountMmk,
                    taxRatePercent = authTaxRate,
                    serviceChargePercent = authServiceRate
                )
                val settlement = PosPricingCalculator.validatePayment(
                    method = paymentMethod,
                    totalMmk = totals.totalMmk,
                    cashReceivedMmk = cashReceivedMmk,
                    splitCashMmk = splitCashMmk,
                    splitBankQrMmk = splitBankQrMmk
                )

                // 4. Write atomic stock deductions, Sale ledger, and Stock Movements
                for (line in verifiedLines) {
                    val prodRef = bizRef.collection("products").document(line.productId)
                    transaction.update(
                        prodRef,
                        mapOf(
                            "stockQuantity" to line.newStock,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    val movId = "${saleId}_${line.productId}".take(128)
                    val movRef = bizRef.collection("stock_movements").document(movId)
                    transaction.set(
                        movRef,
                        mapOf(
                            "businessId" to business.id,
                            "branchId" to branchId,
                            "ownerId" to business.ownerId,
                            "memberUids" to business.memberUids,
                            "productId" to line.productId,
                            "productName" to line.productName,
                            "type" to StockMovementType.SALE.name,
                            "quantityDelta" to -line.quantity,
                            "previousStock" to line.previousStock,
                            "newStock" to line.newStock,
                            "referenceId" to saleId,
                            "note" to "Sale $receiptNumber",
                            "performedBy" to uid,
                            "performedByName" to cleanCashier,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val itemMaps = verifiedLines.map { line ->
                    mapOf(
                        "productId" to line.productId,
                        "productName" to line.productName,
                        "barcode" to line.barcode,
                        "quantity" to line.quantity,
                        "unitPriceMmk" to line.unitPriceMmk,
                        "lineTotalMmk" to line.lineTotalMmk,
                        "unitCostMmk" to line.unitCostMmk,
                        "cogsMmk" to line.cogsMmk
                    )
                }

                val paymentTxId = "pay_${saleId}".take(128)
                val salePayload = buildMap<String, Any> {
                    put("businessId", business.id)
                    put("branchId", branchId)
                    put("ownerId", business.ownerId)
                    put("memberUids", business.memberUids)
                    put("paymentTransactionId", paymentTxId)
                    put("idempotencyKey", saleId)
                    put("receiptNumber", receiptNumber)
                    put("items", itemMaps)
                    put("itemCount", totalItemCount)
                    put("subtotalMmk", totals.subtotalMmk)
                    put("discountMmk", totals.discountMmk)
                    put("taxMmk", totals.taxMmk)
                    put("serviceChargeMmk", totals.serviceChargeMmk)
                    put("totalMmk", totals.totalMmk)
                    put("totalCogsMmk", authoritativeTotalCogs)
                    put("refundedAmountMmk", 0L)
                    put("paymentMethod", paymentMethod.name)
                    if (cleanRef != null) put("paymentReference", cleanRef)
                    put("cashReceivedMmk", settlement.cashReceivedMmk)
                    put("splitCashMmk", settlement.splitCashMmk)
                    put("splitBankQrMmk", settlement.splitBankQrMmk)
                    put("changeMmk", settlement.changeMmk)
                    put("status", SaleStatus.COMPLETED.name)
                    put("cashierId", uid)
                    put("cashierName", cleanCashier)
                    put("refundedQuantities", emptyMap<String, Long>())
                    put("completedAt", FieldValue.serverTimestamp())
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                transaction.set(saleRef, salePayload)

                // Link completed paymentTransaction ledger record for CASH sales
                if (paymentMethod == PaymentMethod.CASH) {
                    val payRef = bizRef.collection("paymentTransactions").document(paymentTxId)
                    transaction.set(
                        payRef,
                        mapOf(
                            "businessId" to business.id,
                            "branchId" to branchId,
                            "branchName" to branchId,
                            "ownerId" to business.ownerId,
                            "memberUids" to business.memberUids,
                            "saleDraftId" to saleId,
                            "paymentMethod" to PaymentMethod.CASH.name,
                            "items" to itemMaps,
                            "itemCount" to totalItemCount,
                            "subtotalMmk" to totals.subtotalMmk,
                            "discountMmk" to totals.discountMmk,
                            "taxMmk" to totals.taxMmk,
                            "serviceChargeMmk" to totals.serviceChargeMmk,
                            "amountMMK" to totals.totalMmk,
                            "status" to PaymentTransactionStatus.COMPLETED.name,
                            "createdBy" to uid,
                            "createdByName" to cleanCashier,
                            "confirmedBy" to uid,
                            "confirmedByName" to cleanCashier,
                            "completedSaleId" to saleId,
                            "receiptNumber" to receiptNumber,
                            "idempotencyKey" to saleId,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "confirmedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                Sale(
                    id = saleId,
                    businessId = business.id,
                    branchId = branchId,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    paymentTransactionId = paymentTxId,
                    idempotencyKey = saleId,
                    receiptNumber = receiptNumber,
                    items = verifiedLines.map {
                        SaleItem(
                            productId = it.productId,
                            productName = it.productName,
                            barcode = it.barcode,
                            quantity = it.quantity,
                            unitPriceMmk = it.unitPriceMmk,
                            lineTotalMmk = it.lineTotalMmk,
                            unitCostMmk = it.unitCostMmk,
                            cogsMmk = it.cogsMmk
                        )
                    },
                    itemCount = totalItemCount,
                    subtotalMmk = totals.subtotalMmk,
                    discountMmk = totals.discountMmk,
                    taxMmk = totals.taxMmk,
                    serviceChargeMmk = totals.serviceChargeMmk,
                    totalMmk = totals.totalMmk,
                    totalCogsMmk = authoritativeTotalCogs,
                    refundedAmountMmk = 0L,
                    paymentMethod = paymentMethod.name,
                    paymentReference = cleanRef,
                    cashReceivedMmk = settlement.cashReceivedMmk,
                    splitCashMmk = settlement.splitCashMmk,
                    splitBankQrMmk = settlement.splitBankQrMmk,
                    changeMmk = settlement.changeMmk,
                    status = SaleStatus.COMPLETED.name,
                    cashierId = uid,
                    cashierName = cleanCashier,
                    refundedQuantities = emptyMap(),
                    completedAt = Timestamp.now(),
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            }.await()

            Result.success(completedSale)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- MYANMAR MM QR PENDING PAYMENT & ATOMIC OWNER CONFIRMATION ---

    override suspend fun createPendingMmQrPayment(
        business: Business,
        branchId: String,
        branchName: String,
        transactionId: String,
        saleDraftId: String,
        idempotencyKey: String,
        cartItems: List<CartItem>,
        discountMmk: Long,
        cashierName: String
    ): Result<PaymentTransaction> {
        val path = "businesses/${business.id}/paymentTransactions/$transactionId"
        return try {
            val uid = requireUserId()
            require(cartItems.isNotEmpty()) { "Cart cannot be empty" }
            require(transactionId.isNotBlank() && idempotencyKey.isNotBlank()) { "Transaction ID & idempotency key required" }
            runCatching { db.enableNetwork().await() }

            val safeBranchId = branchId.trim().ifBlank { "main" }.take(128)
            val safeSaleDraftId = saleDraftId.trim().ifBlank { "sale_$transactionId" }.take(128)
            val bizRef = db.collection("businesses").document(business.id)
            val txRef = bizRef.collection("paymentTransactions").document(transactionId)
            val branchSettingRef = bizRef.collection("businessPaymentSettings").document(safeBranchId)
            val defaultSettingRef = bizRef.collection("businessPaymentSettings").document("default")
            val cleanCashier = cashierName.trim().ifBlank { "Cashier" }.take(100)
            val cleanBranchName = branchName.trim().ifBlank { "Main Branch" }.take(100)

            val created = db.runTransaction { tx ->
                // Idempotent check: return existing pending/recorded transaction
                val existingSnap = tx.get(txRef)
                if (existingSnap.exists()) {
                    return@runTransaction existingSnap.toObject(
                        PaymentTransaction::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: throw IllegalStateException("Payment transaction already exists")
                }

                // Verify merchant MM QR is configured for this branch or business default
                val branchSettingSnap = tx.get(branchSettingRef)
                val branchConfigured = branchSettingSnap.exists() &&
                    branchSettingSnap.getBoolean("mmQrConfigured") == true &&
                    !branchSettingSnap.getString("mmQrImageUrl").isNullOrBlank()
                val defaultConfigured = if (!branchConfigured && branchId != "default") {
                    val defSnap = tx.get(defaultSettingRef)
                    defSnap.exists() &&
                        defSnap.getBoolean("mmQrConfigured") == true &&
                        !defSnap.getString("mmQrImageUrl").isNullOrBlank()
                } else false

                if (!branchConfigured && !defaultConfigured) {
                    throw MmQrNotConfiguredException()
                }

                val bizSnap = tx.get(bizRef)
                val authTaxRate = bizSnap.getLong("taxRatePercent") ?: business.taxRatePercent
                val authServiceRate = bizSnap.getLong("serviceChargePercent") ?: business.serviceChargePercent

                val verifiedItems = mutableListOf<SaleItem>()
                var subtotal = 0L
                var itemCount = 0L

                // Validate stock availability WITHOUT deducting stock (stock deducts ONLY on owner confirmation)
                for (cartItem in cartItems) {
                    val prodSnap = tx.get(bizRef.collection("products").document(cartItem.product.id))
                    if (!prodSnap.exists()) {
                        throw IllegalStateException("Product not found: ${cartItem.product.name}")
                    }
                    val currentStock = prodSnap.getLong("stockQuantity") ?: 0L
                    val authPrice = prodSnap.getLong("sellingPriceMmk") ?: 0L
                    val authName = prodSnap.getString("name") ?: cartItem.product.name
                    val authBarcode = prodSnap.getString("barcode") ?: ""
                    val qty = cartItem.quantity
                    if (qty <= 0L) throw IllegalArgumentException("Invalid quantity for $authName")
                    if (currentStock < qty) throw InsufficientStockException(authName, currentStock, qty)

                    val effectiveUnitPrice = cartItem.product.sellingPriceMmk
                        .takeIf { it in 1L..1_000_000_000L } ?: authPrice
                    val lineTotal = effectiveUnitPrice * qty
                    subtotal += lineTotal
                    itemCount += qty
                    verifiedItems.add(
                        SaleItem(
                            productId = cartItem.product.id,
                            productName = authName,
                            barcode = authBarcode,
                            quantity = qty,
                            unitPriceMmk = effectiveUnitPrice,
                            lineTotalMmk = lineTotal
                        )
                    )
                }

                val totals = PosPricingCalculator.calculateTotals(
                    subtotalMmk = subtotal,
                    discountMmk = discountMmk,
                    taxRatePercent = authTaxRate,
                    serviceChargePercent = authServiceRate
                )

                val itemMaps = verifiedItems.map { line ->
                    mapOf(
                        "productId" to line.productId,
                        "productName" to line.productName,
                        "barcode" to line.barcode,
                        "quantity" to line.quantity,
                        "unitPriceMmk" to line.unitPriceMmk,
                        "lineTotalMmk" to line.lineTotalMmk
                    )
                }

                tx.set(
                    txRef,
                    mapOf(
                        "businessId" to business.id,
                        "branchId" to safeBranchId,
                        "branchName" to cleanBranchName,
                        "ownerId" to business.ownerId,
                        "memberUids" to business.memberUids,
                        "saleDraftId" to safeSaleDraftId,
                        "paymentMethod" to PaymentMethod.MM_QR.name,
                        "items" to itemMaps,
                        "itemCount" to itemCount,
                        "subtotalMmk" to totals.subtotalMmk,
                        "discountMmk" to totals.discountMmk,
                        "taxMmk" to totals.taxMmk,
                        "serviceChargeMmk" to totals.serviceChargeMmk,
                        "amountMMK" to totals.totalMmk,
                        "status" to PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                        "createdBy" to uid,
                        "createdByName" to cleanCashier,
                        "idempotencyKey" to idempotencyKey,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                PaymentTransaction(
                    id = transactionId,
                    businessId = business.id,
                    branchId = safeBranchId,
                    branchName = cleanBranchName,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    saleDraftId = safeSaleDraftId,
                    paymentMethod = PaymentMethod.MM_QR.name,
                    items = verifiedItems,
                    itemCount = itemCount,
                    subtotalMmk = totals.subtotalMmk,
                    discountMmk = totals.discountMmk,
                    taxMmk = totals.taxMmk,
                    serviceChargeMmk = totals.serviceChargeMmk,
                    amountMMK = totals.totalMmk,
                    status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                    createdBy = uid,
                    createdByName = cleanCashier,
                    idempotencyKey = idempotencyKey,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            }.await()

            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun syncPendingMmQrPayment(
        business: Business,
        pendingTx: PaymentTransaction
    ): Result<PaymentTransaction> {
        val path = "businesses/${business.id}/paymentTransactions/${pendingTx.id}"
        return try {
            val uid = requireUserId()
            runCatching { db.enableNetwork().await() }
            val safeBranchId = pendingTx.branchId.trim().ifBlank { "main" }.take(128)
            val safeSaleDraftId = pendingTx.saleDraftId.trim().ifBlank { "sale_${pendingTx.id}" }.take(128)
            val safeIdempotencyKey = pendingTx.idempotencyKey.trim().ifBlank { pendingTx.id }.take(128)
            val bizRef = db.collection("businesses").document(business.id)
            val txRef = bizRef.collection("paymentTransactions").document(pendingTx.id)

            val synced = db.runTransaction { tx ->
                val existing = tx.get(txRef)
                if (existing.exists()) {
                    return@runTransaction existing.toObject(
                        PaymentTransaction::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: pendingTx.copy(isLocalOfflinePending = false)
                }

                val itemMaps = pendingTx.items.map { line ->
                    mapOf(
                        "productId" to line.productId,
                        "productName" to line.productName,
                        "barcode" to line.barcode,
                        "quantity" to line.quantity,
                        "unitPriceMmk" to line.unitPriceMmk,
                        "lineTotalMmk" to line.lineTotalMmk
                    )
                }

                tx.set(
                    txRef,
                    mapOf(
                        "businessId" to business.id,
                        "branchId" to safeBranchId,
                        "branchName" to pendingTx.branchName.ifBlank { "Main Branch" },
                        "ownerId" to business.ownerId,
                        "memberUids" to business.memberUids,
                        "saleDraftId" to safeSaleDraftId,
                        "paymentMethod" to PaymentMethod.MM_QR.name,
                        "items" to itemMaps,
                        "itemCount" to pendingTx.itemCount,
                        "subtotalMmk" to pendingTx.subtotalMmk,
                        "discountMmk" to pendingTx.discountMmk,
                        "taxMmk" to pendingTx.taxMmk,
                        "serviceChargeMmk" to pendingTx.serviceChargeMmk,
                        "amountMMK" to pendingTx.amountMMK,
                        "status" to PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                        "createdBy" to uid,
                        "createdByName" to pendingTx.createdByName.ifBlank { "Cashier" },
                        "idempotencyKey" to safeIdempotencyKey,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                pendingTx.copy(
                    branchId = safeBranchId,
                    saleDraftId = safeSaleDraftId,
                    idempotencyKey = safeIdempotencyKey,
                    status = PaymentTransactionStatus.PENDING_CONFIRMATION.name,
                    isLocalOfflinePending = false
                )
            }.await()

            Log.i(DIAG_TAG, "SyncPendingMmQr result=OK")
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(DIAG_TAG, "SyncPendingMmQr firestoreCode=${extractFirestoreCode(e) ?: e.javaClass.simpleName} result=FAILED")
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun confirmMmQrPaymentTransaction(
        business: Business,
        paymentTransaction: PaymentTransaction,
        confirmerRole: UserRole,
        hasConfirmPermission: Boolean,
        confirmerName: String
    ): Result<Sale> {
        val path = "businesses/${business.id}/paymentTransactions/${paymentTransaction.id}"
        return try {
            val uid = requireUserId()
            if (!hasConfirmPermission && confirmerRole != UserRole.OWNER && confirmerRole != UserRole.MANAGER && business.ownerId != uid) {
                throw UnauthorizedPaymentActionException(
                    "Only an authorized Business Owner or Manager can confirm MM QR payments."
                )
            }
            runCatching { db.enableNetwork().await() }

            val bizRef = db.collection("businesses").document(business.id)
            val txRef = bizRef.collection("paymentTransactions").document(paymentTransaction.id)
            val cleanConfirmer = confirmerName.trim().ifBlank { "Owner" }.take(100)
            val receiptNumber = generateReceiptNumber()

            val confirmedSale = db.runTransaction { tx ->
                // 1. Read authoritative pending payment transaction
                val txSnap = tx.get(txRef)
                val authTx = txSnap.toObject(
                    PaymentTransaction::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: throw IllegalStateException("Pending MM QR payment transaction not found.")

                val deterministicSaleId = "sale_${authTx.idempotencyKey.ifBlank { authTx.id }}".take(128)
                val saleRef = bizRef.collection("sales").document(deterministicSaleId)

                // 2. Idempotency guard: if already confirmed, return existing completed Sale WITHOUT deducting stock again!
                if (authTx.parsedStatus == PaymentTransactionStatus.COMPLETED) {
                    val existingSaleRef = authTx.completedSaleId?.takeIf { it.isNotBlank() }?.let {
                        bizRef.collection("sales").document(it)
                    } ?: saleRef
                    val existingSaleSnap = tx.get(existingSaleRef)
                    if (existingSaleSnap.exists()) {
                        return@runTransaction existingSaleSnap.toObject(
                            Sale::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: throw IllegalStateException("Payment already confirmed")
                    }
                    throw IllegalStateException("Payment transaction has already been confirmed.")
                }

                if (authTx.parsedStatus != PaymentTransactionStatus.PENDING_CONFIRMATION) {
                    throw IllegalStateException(
                        "Cannot confirm payment because status is ${authTx.parsedStatus.name}."
                    )
                }

                // Secondary sale-level idempotency check
                val existingSaleSnap = tx.get(saleRef)
                if (existingSaleSnap.exists()) {
                    return@runTransaction existingSaleSnap.toObject(
                        Sale::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: throw IllegalStateException("Completed sale already recorded")
                }

                // 3. Read all product stocks & point-in-time costs BEFORE any writes
                data class VerifiedDeduction(
                    val item: SaleItem,
                    val unitCostMmk: Long,
                    val cogsMmk: Long,
                    val prevStock: Long,
                    val newStock: Long
                )
                val deductions = authTx.items.map { item ->
                    val prodRef = bizRef.collection("products").document(item.productId)
                    val prodSnap = tx.get(prodRef)
                    if (!prodSnap.exists()) {
                        throw IllegalStateException("Product not found: ${item.productName}")
                    }
                    val currentStock = prodSnap.getLong("stockQuantity") ?: 0L
                    if (currentStock < item.quantity) {
                        throw InsufficientStockException(item.productName, currentStock, item.quantity)
                    }
                    val unitCost = (prodSnap.getLong("purchasePriceMmk") ?: item.unitCostMmk).coerceAtLeast(0L)
                    VerifiedDeduction(
                        item = item.copy(unitCostMmk = unitCost, cogsMmk = unitCost * item.quantity),
                        unitCostMmk = unitCost,
                        cogsMmk = unitCost * item.quantity,
                        prevStock = currentStock,
                        newStock = currentStock - item.quantity
                    )
                }
                val totalCogsMmk = deductions.sumOf { it.cogsMmk }

                // 4. Write atomic stock deductions + deterministic SALE stock movements
                for (d in deductions) {
                    val prodRef = bizRef.collection("products").document(d.item.productId)
                    tx.update(
                        prodRef,
                        mapOf(
                            "stockQuantity" to d.newStock,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val movId = "${deterministicSaleId}_${d.item.productId}".take(128)
                    tx.set(
                        bizRef.collection("stock_movements").document(movId),
                        mapOf(
                            "businessId" to business.id,
                            "branchId" to authTx.branchId,
                            "ownerId" to business.ownerId,
                            "memberUids" to business.memberUids,
                            "productId" to d.item.productId,
                            "productName" to d.item.productName,
                            "type" to StockMovementType.SALE.name,
                            "quantityDelta" to -d.item.quantity,
                            "previousStock" to d.prevStock,
                            "newStock" to d.newStock,
                            "unitCostMmk" to d.unitCostMmk,
                            "referenceId" to deterministicSaleId,
                            "note" to "MM QR Sale $receiptNumber (Confirmed by $cleanConfirmer)".take(200),
                            "performedBy" to uid,
                            "performedByName" to cleanConfirmer,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // 5. Create completed Sale record with frozen point-in-time COGS
                val enrichedItems = deductions.map { it.item }
                val itemMaps = enrichedItems.map { line ->
                    mapOf(
                        "productId" to line.productId,
                        "productName" to line.productName,
                        "barcode" to line.barcode,
                        "quantity" to line.quantity,
                        "unitPriceMmk" to line.unitPriceMmk,
                        "lineTotalMmk" to line.lineTotalMmk,
                        "unitCostMmk" to line.unitCostMmk,
                        "cogsMmk" to line.cogsMmk
                    )
                }
                tx.set(
                    saleRef,
                    mapOf(
                        "businessId" to business.id,
                        "branchId" to authTx.branchId,
                        "ownerId" to business.ownerId,
                        "memberUids" to business.memberUids,
                        "paymentTransactionId" to authTx.id,
                        "idempotencyKey" to authTx.idempotencyKey,
                        "receiptNumber" to receiptNumber,
                        "items" to itemMaps,
                        "itemCount" to authTx.itemCount,
                        "subtotalMmk" to authTx.subtotalMmk,
                        "discountMmk" to authTx.discountMmk,
                        "taxMmk" to authTx.taxMmk,
                        "serviceChargeMmk" to authTx.serviceChargeMmk,
                        "totalMmk" to authTx.amountMMK,
                        "totalCogsMmk" to totalCogsMmk,
                        "refundedAmountMmk" to 0L,
                        "paymentMethod" to PaymentMethod.MM_QR.name,
                        "paymentReference" to "MM QR • Verified by $cleanConfirmer".take(120),
                        "cashReceivedMmk" to authTx.amountMMK,
                        "splitCashMmk" to 0L,
                        "splitBankQrMmk" to 0L,
                        "changeMmk" to 0L,
                        "status" to SaleStatus.COMPLETED.name,
                        "cashierId" to uid,
                        "cashierName" to authTx.createdByName.ifBlank { cleanConfirmer },
                        "refundedQuantities" to emptyMap<String, Long>(),
                        "completedAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                // 6. Mark PaymentTransaction COMPLETED
                tx.update(
                    txRef,
                    mapOf(
                        "status" to PaymentTransactionStatus.COMPLETED.name,
                        "confirmedBy" to uid,
                        "confirmedByName" to cleanConfirmer,
                        "completedSaleId" to deterministicSaleId,
                        "receiptNumber" to receiptNumber,
                        "confirmedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                Sale(
                    id = deterministicSaleId,
                    businessId = business.id,
                    branchId = authTx.branchId,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    paymentTransactionId = authTx.id,
                    idempotencyKey = authTx.idempotencyKey,
                    receiptNumber = receiptNumber,
                    items = enrichedItems,
                    itemCount = authTx.itemCount,
                    subtotalMmk = authTx.subtotalMmk,
                    discountMmk = authTx.discountMmk,
                    taxMmk = authTx.taxMmk,
                    serviceChargeMmk = authTx.serviceChargeMmk,
                    totalMmk = authTx.amountMMK,
                    totalCogsMmk = totalCogsMmk,
                    refundedAmountMmk = 0L,
                    paymentMethod = PaymentMethod.MM_QR.name,
                    paymentReference = "MM QR • Verified by $cleanConfirmer".take(120),
                    cashReceivedMmk = authTx.amountMMK,
                    changeMmk = 0L,
                    status = SaleStatus.COMPLETED.name,
                    cashierId = uid,
                    cashierName = authTx.createdByName.ifBlank { cleanConfirmer },
                    refundedQuantities = emptyMap(),
                    completedAt = Timestamp.now(),
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            }.await()

            Log.i(DIAG_TAG, "ConfirmMmQrTransaction result=COMPLETED")
            Result.success(confirmedSale)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(DIAG_TAG, "ConfirmMmQrTransaction firestoreCode=${extractFirestoreCode(e) ?: e.javaClass.simpleName} result=FAILED")
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun cancelPendingMmQrPayment(
        business: Business,
        paymentTransactionId: String,
        reason: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/paymentTransactions/$paymentTransactionId"
        return try {
            val uid = requireUserId()
            val txRef = db.collection("businesses").document(business.id)
                .collection("paymentTransactions").document(paymentTransactionId)
            val cleanReason = reason.trim().ifBlank { "Cancelled before confirmation" }.take(200)

            db.runTransaction { tx ->
                val snap = tx.get(txRef)
                val status = snap.getString("status")
                if (status != PaymentTransactionStatus.PENDING_CONFIRMATION.name) {
                    throw IllegalStateException("Only pending payments can be cancelled (current: $status).")
                }
                tx.update(
                    txRef,
                    mapOf(
                        "status" to PaymentTransactionStatus.CANCELLED.name,
                        "cancelledBy" to uid,
                        "cancelReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun expirePendingMmQrPayment(
        business: Business,
        paymentTransactionId: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/paymentTransactions/$paymentTransactionId"
        return try {
            requireUserId()
            val txRef = db.collection("businesses").document(business.id)
                .collection("paymentTransactions").document(paymentTransactionId)
            db.runTransaction { tx ->
                val snap = tx.get(txRef)
                if (snap.getString("status") == PaymentTransactionStatus.PENDING_CONFIRMATION.name) {
                    tx.update(
                        txRef,
                        mapOf(
                            "status" to PaymentTransactionStatus.EXPIRED.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- ATOMIC PARTIAL & FULL REFUND TRANSACTION ---

    override suspend fun refundSaleTransaction(
        business: Business,
        sale: Sale,
        returnedQuantities: Map<String, Long>,
        reason: String,
        performedByName: String
    ): Result<Sale> {
        val path = "businesses/${business.id}/sales/${sale.id}"
        return try {
            val uid = requireUserId()
            val requestedReturns = returnedQuantities.filterValues { it > 0L }
            require(requestedReturns.isNotEmpty()) { "Select at least 1 unit to refund." }

            val bizRef = db.collection("businesses").document(business.id)
            val saleRef = bizRef.collection("sales").document(sale.id)
            val cleanReason = reason.trim().ifBlank { "Customer refund" }.take(200)
            val cleanPerformer = performedByName.trim().ifBlank { "Owner" }.take(100)

            val updatedSale = db.runTransaction { tx ->
                val saleSnap = tx.get(saleRef)
                val authSale = saleSnap.toObject(
                    Sale::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: throw IllegalStateException("Sale record not found.")

                if (authSale.parsedStatus == SaleStatus.REFUNDED) {
                    throw IllegalStateException("Sale has already been fully refunded.")
                }

                val soldByProduct = authSale.items.associateBy { it.productId }
                val updatedRefundMap = authSale.refundedQuantities.toMutableMap()

                for ((productId, returnQty) in requestedReturns) {
                    val soldLine = soldByProduct[productId]
                        ?: throw IllegalArgumentException("Product not part of this sale.")
                    val alreadyRefunded = authSale.alreadyRefundedQty(productId)
                    val remaining = soldLine.quantity - alreadyRefunded
                    if (returnQty > remaining) {
                        throw IllegalArgumentException(
                            "Cannot refund $returnQty of ${soldLine.productName}; only $remaining remaining."
                        )
                    }
                    updatedRefundMap[productId] = alreadyRefunded + returnQty
                }

                // Read all affected products BEFORE any writes
                val restoredProducts = requestedReturns.entries.mapNotNull { (productId, returnQty) ->
                    val prodRef = bizRef.collection("products").document(productId)
                    val prodSnap = tx.get(prodRef)
                    if (prodSnap.exists()) {
                        val prevStock = prodSnap.getLong("stockQuantity") ?: 0L
                        val prodName = prodSnap.getString("name") ?: soldByProduct[productId]?.productName.orEmpty()
                        Triple(prodRef, Triple(productId, prodName, returnQty), prevStock)
                    } else null
                }

                val allReturned = authSale.items.all { item ->
                    (updatedRefundMap[item.productId] ?: 0L) >= item.quantity
                }
                val nextStatus = if (allReturned) SaleStatus.REFUNDED else SaleStatus.PARTIALLY_REFUNDED
                val computedRefundedAmount = if (allReturned) {
                    authSale.totalMmk
                } else {
                    authSale.items.sumOf { item ->
                        val refQty = (updatedRefundMap[item.productId] ?: 0L).coerceIn(0L, item.quantity)
                        refQty * item.unitPriceMmk
                    }.coerceAtMost(authSale.totalMmk)
                }

                tx.update(
                    saleRef,
                    mapOf(
                        "status" to nextStatus.name,
                        "refundedQuantities" to updatedRefundMap,
                        "refundedAmountMmk" to computedRefundedAmount,
                        "refundedBy" to uid,
                        "refundReason" to cleanReason,
                        "refundedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                // Mirror full refund onto linked paymentTransaction when present
                val linkedPayTxId = authSale.paymentTransactionId
                if (nextStatus == SaleStatus.REFUNDED && !linkedPayTxId.isNullOrBlank()) {
                    val linkedPayRef = bizRef.collection("paymentTransactions").document(linkedPayTxId)
                    tx.update(
                        linkedPayRef,
                        mapOf(
                            "status" to PaymentTransactionStatus.REFUNDED.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                for ((prodRef, meta, prevStock) in restoredProducts) {
                    val (productId, prodName, returnQty) = meta
                    val newStock = prevStock + returnQty
                    tx.update(
                        prodRef,
                        mapOf(
                            "stockQuantity" to newStock,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val cumulative = updatedRefundMap[productId] ?: returnQty
                    val movId = "ref_${authSale.id}_${productId}_$cumulative".take(128)
                    tx.set(
                        bizRef.collection("stock_movements").document(movId),
                        mapOf(
                            "businessId" to business.id,
                            "branchId" to authSale.branchId,
                            "ownerId" to business.ownerId,
                            "memberUids" to business.memberUids,
                            "productId" to productId,
                            "productName" to prodName,
                            "type" to StockMovementType.REFUND.name,
                            "quantityDelta" to returnQty,
                            "previousStock" to prevStock,
                            "newStock" to newStock,
                            "referenceId" to authSale.id,
                            "note" to "Refund ${authSale.receiptNumber} (+$returnQty): $cleanReason".take(200),
                            "performedBy" to uid,
                            "performedByName" to cleanPerformer,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                authSale.copy(
                    status = nextStatus.name,
                    refundedQuantities = updatedRefundMap,
                    refundedAmountMmk = computedRefundedAmount,
                    refundedBy = uid,
                    refundReason = cleanReason,
                    refundedAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            }.await()

            Result.success(updatedSale)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- ATOMIC RESTOCK & STOCK ADJUSTMENT TRANSACTION ---

    override suspend fun updateStockTransaction(
        business: Business,
        product: Product,
        type: StockMovementType,
        targetOrDeltaQuantity: Long,
        note: String,
        performedByName: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/products/${product.id}"
        return try {
            val uid = requireUserId()
            val bizRef = db.collection("businesses").document(business.id)
            val prodRef = bizRef.collection("products").document(product.id)
            val cleanPerformer = performedByName.trim().ifBlank { "Owner" }.take(100)
            val cleanNote = note.trim().take(200)

            db.runTransaction { tx ->
                val snap = tx.get(prodRef)
                val prevStock = snap.getLong("stockQuantity") ?: 0L
                val newStock = when (type) {
                    StockMovementType.RESTOCK -> {
                        require(targetOrDeltaQuantity > 0L) { "Restock quantity must be positive" }
                        prevStock + targetOrDeltaQuantity
                    }
                    else -> {
                        require(targetOrDeltaQuantity >= 0L) { "Adjusted stock cannot be negative" }
                        targetOrDeltaQuantity
                    }
                }
                val delta = newStock - prevStock
                if (delta == 0L) return@runTransaction

                tx.update(
                    prodRef,
                    mapOf(
                        "stockQuantity" to newStock,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val movMap = buildMap<String, Any> {
                    put("businessId", business.id)
                    put("branchId", product.branchId)
                    put("ownerId", business.ownerId)
                    put("memberUids", business.memberUids)
                    put("productId", product.id)
                    put("productName", product.name)
                    put("type", type.name)
                    put("quantityDelta", delta)
                    put("previousStock", prevStock)
                    put("newStock", newStock)
                    if (cleanNote.isNotBlank()) put("note", cleanNote)
                    put("performedBy", uid)
                    put("performedByName", cleanPerformer)
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(bizRef.collection("stock_movements").document(generateSafeId("mov")), movMap)
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- BUSINESS INTELLIGENCE: SUPPLIERS, PURCHASES, EXPENSES, CUSTOMERS & AUDIT LOGS ---

    override fun observeSuppliers(businessId: String): Flow<List<Supplier>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/suppliers"
        emitAll(
            db.collection("businesses").document(businessId)
                .collection("suppliers")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(Supplier::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observePurchases(businessId: String): Flow<List<Purchase>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/purchases"
        emitAll(
            db.collection("businesses").document(businessId)
                .collection("purchases")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(Purchase::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeExpenses(businessId: String): Flow<List<OperatingExpense>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/expenses"
        emitAll(
            db.collection("businesses").document(businessId)
                .collection("expenses")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(OperatingExpense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.sortedByDescending { it.effectiveTimestampMs }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeCustomers(businessId: String): Flow<List<CustomerRecord>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/customers"
        emitAll(
            db.collection("businesses").document(businessId)
                .collection("customers")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(CustomerRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.sortedBy { it.name.lowercase(Locale.US) }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override fun observeAuditLogs(businessId: String): Flow<List<AuditLogEntry>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/audit_logs"
        emitAll(
            db.collection("businesses").document(businessId)
                .collection("audit_logs")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(AuditLogEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfAuthenticated(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override suspend fun saveSupplier(
        business: Business,
        existing: Supplier?,
        name: String,
        phone: String,
        email: String,
        address: String,
        note: String
    ): Result<Supplier> {
        val supplierId = existing?.id?.takeIf { it.isNotBlank() } ?: generateSafeId("sup")
        val path = "businesses/${business.id}/suppliers/$supplierId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Supplier name is required" }
            val cleanPhone = phone.trim().take(40)
            val cleanEmail = email.trim().take(150)
            val cleanAddress = address.trim().take(300)
            val cleanNote = note.trim().take(500)

            val payload = mutableMapOf<String, Any>(
                "businessId" to business.id,
                "ownerId" to business.ownerId,
                "memberUids" to business.memberUids,
                "name" to cleanName,
                "phone" to cleanPhone,
                "email" to cleanEmail,
                "address" to cleanAddress,
                "note" to cleanNote,
                "active" to true,
                "createdAt" to (existing?.createdAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("businesses").document(business.id)
                .collection("suppliers").document(supplierId)
                .set(payload).await()
            Result.success(
                Supplier(
                    id = supplierId,
                    businessId = business.id,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    name = cleanName,
                    phone = cleanPhone,
                    email = cleanEmail,
                    address = cleanAddress,
                    note = cleanNote,
                    active = true,
                    createdAt = existing?.createdAt ?: Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteSupplier(businessId: String, supplierId: String): Result<Unit> {
        val path = "businesses/$businessId/suppliers/$supplierId"
        return try {
            requireUserId()
            db.collection("businesses").document(businessId)
                .collection("suppliers").document(supplierId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun recordPurchaseTransaction(
        business: Business,
        branchId: String,
        supplierId: String,
        supplierName: String,
        invoiceNumber: String,
        items: List<PurchaseItem>,
        paidAmountMmk: Long,
        note: String,
        recordedByName: String
    ): Result<Purchase> {
        val safePurchaseId = generateSafeId("pur")
        val path = "businesses/${business.id}/purchases/$safePurchaseId"
        return try {
            val uid = requireUserId()
            require(items.isNotEmpty()) { "Purchase must include at least one product item" }
            val cleanSupplier = supplierName.trim().ifBlank { "Walk-in Supplier" }.take(120)
            val cleanInvoice = invoiceNumber.trim().take(64)
            val cleanNote = note.trim().take(500)
            val cleanPerformer = recordedByName.trim().ifBlank { "Owner" }.take(100)
            val bizRef = db.collection("businesses").document(business.id)
            val purchaseRef = bizRef.collection("purchases").document(safePurchaseId)

            val recorded = db.runTransaction { tx ->
                data class VerifiedPurchaseLine(
                    val item: PurchaseItem,
                    val prevStock: Long,
                    val newStock: Long,
                    val weightedAvgUnitCostMmk: Long
                )

                val verifiedLines = items.map { line ->
                    require(line.quantity > 0L) { "Purchase quantity must be positive for ${line.productName}" }
                    require(line.unitCostMmk >= 0L) { "Purchase unit cost cannot be negative" }
                    val prodRef = bizRef.collection("products").document(line.productId)
                    val prodSnap = tx.get(prodRef)
                    if (!prodSnap.exists()) {
                        throw IllegalStateException("Product not found: ${line.productName}")
                    }
                    val prevStock = prodSnap.getLong("stockQuantity") ?: 0L
                    val prevUnitCost = (prodSnap.getLong("purchasePriceMmk") ?: 0L).coerceAtLeast(0L)
                    val newStock = prevStock + line.quantity
                    val weightedCost = if (prevStock <= 0L || prevUnitCost <= 0L) {
                        line.unitCostMmk
                    } else {
                        ((prevStock * prevUnitCost) + (line.quantity * line.unitCostMmk)) / newStock
                    }
                    val normalizedItem = line.copy(
                        productName = prodSnap.getString("name") ?: line.productName,
                        lineTotalMmk = line.quantity * line.unitCostMmk
                    )
                    VerifiedPurchaseLine(normalizedItem, prevStock, newStock, weightedCost)
                }

                val totalCostMmk = verifiedLines.sumOf { it.item.lineTotalMmk }
                val safePaid = paidAmountMmk.coerceIn(0L, totalCostMmk)
                val outstandingMmk = totalCostMmk - safePaid
                val status = when {
                    safePaid >= totalCostMmk -> PurchasePaymentStatus.PAID
                    safePaid > 0L -> PurchasePaymentStatus.PARTIAL
                    else -> PurchasePaymentStatus.UNPAID
                }

                for (v in verifiedLines) {
                    val prodRef = bizRef.collection("products").document(v.item.productId)
                    tx.update(
                        prodRef,
                        mapOf(
                            "stockQuantity" to v.newStock,
                            "purchasePriceMmk" to v.weightedAvgUnitCostMmk,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val movId = "pur_${safePurchaseId}_${v.item.productId}".take(128)
                    tx.set(
                        bizRef.collection("stock_movements").document(movId),
                        mapOf(
                            "businessId" to business.id,
                            "branchId" to branchId,
                            "ownerId" to business.ownerId,
                            "memberUids" to business.memberUids,
                            "productId" to v.item.productId,
                            "productName" to v.item.productName,
                            "type" to StockMovementType.PURCHASE.name,
                            "quantityDelta" to v.item.quantity,
                            "previousStock" to v.prevStock,
                            "newStock" to v.newStock,
                            "unitCostMmk" to v.item.unitCostMmk,
                            "referenceId" to safePurchaseId,
                            "note" to "Purchase from $cleanSupplier${if (cleanInvoice.isNotBlank()) " ($cleanInvoice)" else ""}".take(200),
                            "performedBy" to uid,
                            "performedByName" to cleanPerformer,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val itemMaps = verifiedLines.map { v ->
                    mapOf(
                        "productId" to v.item.productId,
                        "productName" to v.item.productName,
                        "quantity" to v.item.quantity,
                        "unitCostMmk" to v.item.unitCostMmk,
                        "lineTotalMmk" to v.item.lineTotalMmk
                    )
                }

                val purchasePayload = mapOf(
                    "businessId" to business.id,
                    "branchId" to branchId,
                    "ownerId" to business.ownerId,
                    "memberUids" to business.memberUids,
                    "supplierId" to supplierId,
                    "supplierName" to cleanSupplier,
                    "invoiceNumber" to cleanInvoice,
                    "items" to itemMaps,
                    "totalCostMmk" to totalCostMmk,
                    "paidAmountMmk" to safePaid,
                    "outstandingAmountMmk" to outstandingMmk,
                    "paymentStatus" to status.name,
                    "note" to cleanNote,
                    "recordedBy" to uid,
                    "recordedByName" to cleanPerformer,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.set(purchaseRef, purchasePayload)

                val auditId = "aud_pur_$safePurchaseId".take(128)
                tx.set(
                    bizRef.collection("audit_logs").document(auditId),
                    mapOf(
                        "businessId" to business.id,
                        "branchId" to branchId,
                        "ownerId" to business.ownerId,
                        "memberUids" to business.memberUids,
                        "actorUid" to uid,
                        "actorName" to cleanPerformer,
                        "action" to "RECORD_PURCHASE",
                        "entityType" to "PURCHASE",
                        "entityId" to safePurchaseId,
                        "summary" to "Purchased ${verifiedLines.sumOf { it.item.quantity }} units from $cleanSupplier ($totalCostMmk MMK)".take(350),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                Purchase(
                    id = safePurchaseId,
                    businessId = business.id,
                    branchId = branchId,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    supplierId = supplierId,
                    supplierName = cleanSupplier,
                    invoiceNumber = cleanInvoice,
                    items = verifiedLines.map { it.item },
                    totalCostMmk = totalCostMmk,
                    paidAmountMmk = safePaid,
                    outstandingAmountMmk = outstandingMmk,
                    paymentStatus = status.name,
                    note = cleanNote,
                    recordedBy = uid,
                    recordedByName = cleanPerformer,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            }.await()

            Result.success(recorded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun settlePurchasePayment(
        business: Business,
        purchaseId: String,
        additionalPaymentMmk: Long,
        note: String
    ): Result<Unit> {
        val path = "businesses/${business.id}/purchases/$purchaseId"
        return try {
            requireUserId()
            require(additionalPaymentMmk > 0L) { "Payment amount must be positive" }
            val ref = db.collection("businesses").document(business.id)
                .collection("purchases").document(purchaseId)
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                val current = snap.toObject(Purchase::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Purchase record not found")
                val nextPaid = (current.paidAmountMmk + additionalPaymentMmk).coerceAtMost(current.totalCostMmk)
                val nextOutstanding = current.totalCostMmk - nextPaid
                val nextStatus = when {
                    nextPaid >= current.totalCostMmk -> PurchasePaymentStatus.PAID
                    nextPaid > 0L -> PurchasePaymentStatus.PARTIAL
                    else -> PurchasePaymentStatus.UNPAID
                }
                val mergedNote = if (note.isNotBlank()) note.trim().take(500) else current.note
                tx.update(
                    ref,
                    mapOf(
                        "paidAmountMmk" to nextPaid,
                        "outstandingAmountMmk" to nextOutstanding,
                        "paymentStatus" to nextStatus.name,
                        "note" to mergedNote,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveOperatingExpense(
        business: Business,
        branchId: String,
        existing: OperatingExpense?,
        category: ExpenseCategory,
        title: String,
        amountMmk: Long,
        paymentMethod: PaymentMethod,
        note: String,
        incurredAtMs: Long,
        recordedByName: String
    ): Result<OperatingExpense> {
        val expenseId = existing?.id?.takeIf { it.isNotBlank() } ?: generateSafeId("exp")
        val path = "businesses/${business.id}/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotBlank()) { "Expense title is required" }
            require(amountMmk > 0L) { "Expense amount must be greater than zero" }
            val cleanNote = note.trim().take(500)
            val cleanPerformer = recordedByName.trim().ifBlank { "Owner" }.take(100)
            val safeIncurred = incurredAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()

            val payload = mapOf(
                "businessId" to business.id,
                "branchId" to branchId,
                "ownerId" to business.ownerId,
                "memberUids" to business.memberUids,
                "category" to category.name,
                "title" to cleanTitle,
                "amountMmk" to amountMmk,
                "paymentMethod" to paymentMethod.name,
                "note" to cleanNote,
                "incurredAtMs" to safeIncurred,
                "recordedBy" to uid,
                "recordedByName" to cleanPerformer,
                "createdAt" to (existing?.createdAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("businesses").document(business.id)
                .collection("expenses").document(expenseId)
                .set(payload).await()
            Result.success(
                OperatingExpense(
                    id = expenseId,
                    businessId = business.id,
                    branchId = branchId,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    category = category.name,
                    title = cleanTitle,
                    amountMmk = amountMmk,
                    paymentMethod = paymentMethod.name,
                    note = cleanNote,
                    incurredAtMs = safeIncurred,
                    recordedBy = uid,
                    recordedByName = cleanPerformer,
                    createdAt = existing?.createdAt ?: Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteOperatingExpense(businessId: String, expenseId: String): Result<Unit> {
        val path = "businesses/$businessId/expenses/$expenseId"
        return try {
            requireUserId()
            db.collection("businesses").document(businessId)
                .collection("expenses").document(expenseId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveCustomer(
        business: Business,
        existing: CustomerRecord?,
        name: String,
        phone: String,
        email: String,
        address: String,
        notes: String
    ): Result<CustomerRecord> {
        val customerId = existing?.id?.takeIf { it.isNotBlank() } ?: generateSafeId("cus")
        val path = "businesses/${business.id}/customers/$customerId"
        return try {
            requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotBlank()) { "Customer name is required" }
            val cleanPhone = phone.trim().take(40)
            val cleanEmail = email.trim().take(150)
            val cleanAddress = address.trim().take(300)
            val cleanNotes = notes.trim().take(500)

            val payload = mapOf(
                "businessId" to business.id,
                "ownerId" to business.ownerId,
                "memberUids" to business.memberUids,
                "name" to cleanName,
                "phone" to cleanPhone,
                "email" to cleanEmail,
                "address" to cleanAddress,
                "notes" to cleanNotes,
                "totalSpentMmk" to (existing?.totalSpentMmk ?: 0L),
                "visitCount" to (existing?.visitCount ?: 0L),
                "createdAt" to (existing?.createdAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("businesses").document(business.id)
                .collection("customers").document(customerId)
                .set(payload).await()
            Result.success(
                CustomerRecord(
                    id = customerId,
                    businessId = business.id,
                    ownerId = business.ownerId,
                    memberUids = business.memberUids,
                    name = cleanName,
                    phone = cleanPhone,
                    email = cleanEmail,
                    address = cleanAddress,
                    notes = cleanNotes,
                    totalSpentMmk = existing?.totalSpentMmk ?: 0L,
                    visitCount = existing?.visitCount ?: 0L,
                    createdAt = existing?.createdAt ?: Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteCustomer(businessId: String, customerId: String): Result<Unit> {
        val path = "businesses/$businessId/customers/$customerId"
        return try {
            requireUserId()
            db.collection("businesses").document(businessId)
                .collection("customers").document(customerId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfAuthenticated(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: error
        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(toLog, operationType, path)
        }
    }

    private companion object {
        const val DIAG_TAG = "MyPosFirestore"
    }
}
