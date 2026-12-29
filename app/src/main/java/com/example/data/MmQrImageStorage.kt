package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.core.content.FileProvider
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

private const val TAG = "MmQrImageStorage"

enum class QrStorageBackend {
    FIREBASE_STORAGE,
    FIRESTORE_VAULT,
    LOCAL_PREVIEW
}

enum class MmQrErrorCode(val diagnosticCode: String) {
    OBJECT_NOT_FOUND("storage/object-not-found"),
    BUCKET_NOT_FOUND("storage/bucket-not-found"),
    UNAUTHORIZED("storage/unauthorized"),
    UNAUTHENTICATED("storage/unauthenticated"),
    NETWORK_ERROR("storage/network-error"),
    QUOTA_EXCEEDED("storage/quota-exceeded"),
    INVALID_REFERENCE("storage/invalid-reference"),
    INVALID_IMAGE("mmqr/invalid-image"),
    CANCELED("storage/canceled"),
    UNKNOWN("storage/unknown")
}

class MmQrUploadException(
    val errorCode: MmQrErrorCode,
    val httpResultCode: Int? = null,
    val bucket: String? = null,
    val storagePath: String? = null,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Validated original bytes of a merchant-uploaded MM QR code image.
 * Supports PNG and JPEG strictly. Bytes are preserved without cropping so QR scannability stays 100% intact.
 */
data class ValidatedQrImage(
    val bytes: ByteArray,
    val mimeType: String,
    val extension: String,
    val widthPx: Int,
    val heightPx: Int
)

data class UploadedQrResult(
    val imageUrl: String,
    val storagePath: String?,
    val backend: QrStorageBackend,
    val mimeType: String,
    val widthPx: Int,
    val heightPx: Int,
    val sizeBytes: Int,
    val fallbackNote: String? = null
)

/**
 * Pluggable transport abstraction for Firebase Storage operations so both live Android SDK
 * uploads and deterministic unit/Robolectric failure simulations (404, 403, network, unknown)
 * run through the exact same validation, path-building, diagnostics, and fallback logic.
 */
fun interface CloudQrUploader {
    suspend fun upload(
        bucket: String,
        storagePath: String,
        businessId: String,
        branchId: String,
        ownerUid: String,
        image: ValidatedQrImage,
        onProgress: (Float) -> Unit
    ): String
}

object MmQrImageStorage {
    const val MAX_QR_IMAGE_BYTES: Long = 5L * 1024L * 1024L // 5 MB
    const val MAX_FIRESTORE_INLINE_RAW_BYTES: Int = 550 * 1024 // ~733 KB Base64, safely inside 1 MiB Firestore doc limit
    const val MIN_QR_DIMENSION_PX: Int = 100
    private val ALLOWED_MIME_TYPES = setOf("image/png", "image/jpeg", "image/jpg")
    private val SAFE_SEGMENT_REGEX = Regex("^[a-zA-Z0-9_-]{1,128}$")
    private val SAFE_BUCKET_REGEX = Regex("^[a-z0-9][a-z0-9._-]{2,220}[a-z0-9]$")

    /**
     * Default live Firebase Storage uploader initialized explicitly with the configured gs:// bucket.
     */
    val defaultCloudUploader: CloudQrUploader = CloudQrUploader { bucket, storagePath, businessId, branchId, ownerUid, image, onProgress ->
        val storageInstance = FirebaseStorage.getInstance("gs://$bucket")
        val ref = storageInstance.reference.child(storagePath)
        val metadata = storageMetadata {
            contentType = image.mimeType
            setCustomMetadata("businessId", businessId)
            setCustomMetadata("branchId", branchId)
            setCustomMetadata("ownerUid", ownerUid)
        }

        val uploadTask = ref.putBytes(image.bytes, metadata)
        uploadTask.addOnProgressListener { snap ->
            val total = snap.totalByteCount
            if (total > 0L) {
                val fraction = (snap.bytesTransferred.toFloat() / total.toFloat()).coerceIn(0.15f, 0.90f)
                onProgress(fraction)
            }
        }
        // Strictly await upload completion BEFORE requesting download URL
        uploadTask.await()
        onProgress(0.95f)
        val downloadUrl = ref.downloadUrl.await().toString()
        if (!downloadUrl.startsWith("https://")) {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_REFERENCE,
                bucket = bucket,
                storagePath = storagePath,
                message = "Firebase Storage returned an invalid download URL."
            )
        }
        onProgress(1f)
        downloadUrl
    }

    /**
     * Reads the exact configured Firebase Storage bucket from FirebaseApp options or generated
     * google-services resources. NEVER guesses .appspot.com vs .firebasestorage.app.
     */
    fun resolveConfiguredBucket(context: Context): String? {
        val fromOptions = runCatching {
            FirebaseApp.getInstance().options.storageBucket
        }.getOrNull()?.trim()

        val fromRes = runCatching {
            val resId = context.resources.getIdentifier("google_storage_bucket", "string", context.packageName)
            if (resId != 0) context.getString(resId).trim() else null
        }.getOrNull()

        val raw = fromOptions?.takeIf { it.isNotBlank() } ?: fromRes?.takeIf { it.isNotBlank() } ?: return null
        val cleaned = raw.removePrefix("gs://").trim().trimEnd('/')
        return cleaned.takeIf { SAFE_BUCKET_REGEX.matches(it) }
    }

    /**
     * Builds the validated business- and branch-specific Firebase Storage path:
     * businesses/{businessId}/branches/{branchId}/payment/mmqr/{uniqueFileName}
     */
    fun buildStoragePath(
        businessId: String,
        branchId: String,
        extension: String,
        nowMillis: Long = System.currentTimeMillis(),
        uniqueSuffix: String = UUID.randomUUID().toString().replace("-", "").take(8)
    ): String {
        val safeBiz = businessId.trim()
        val safeBranch = branchId.trim().ifBlank { "default" }
        val safeExt = extension.lowercase().trim()

        if (!SAFE_SEGMENT_REGEX.matches(safeBiz)) {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_REFERENCE,
                message = "Invalid business identifier for MM QR storage path."
            )
        }
        if (!SAFE_SEGMENT_REGEX.matches(safeBranch)) {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_REFERENCE,
                message = "Invalid branch identifier for MM QR storage path."
            )
        }
        if (safeExt != "png" && safeExt != "jpg" && safeExt != "jpeg") {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_IMAGE,
                message = "Unsupported file extension '$extension'. Only PNG and JPEG are allowed."
            )
        }
        return "businesses/$safeBiz/branches/$safeBranch/payment/mmqr/mmqr_${nowMillis}_$uniqueSuffix.$safeExt"
    }

    /**
     * Creates a secure FileProvider URI in app cache for camera QR capture without storage permissions.
     */
    fun createCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "mmqr_captures").apply { mkdirs() }
        val file = File(dir, "mmqr_capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /**
     * Reads and validates format (PNG/JPEG), size (<= 5 MB), and dimensions (>= 100x100) without altering pixels.
     */
    suspend fun validateImageUri(context: Context, uri: Uri): Result<ValidatedQrImage> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw MmQrUploadException(
                        errorCode = MmQrErrorCode.INVALID_IMAGE,
                        message = "Unable to read the selected image file."
                    )
                validateImageBytes(bytes, resolver.getType(uri))
            }
        }

    fun validateImageBytes(bytes: ByteArray, declaredMime: String? = null): ValidatedQrImage {
        if (bytes.isEmpty()) {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_IMAGE,
                message = "Selected image file is empty."
            )
        }
        if (bytes.size.toLong() > MAX_QR_IMAGE_BYTES) {
            val mb = String.format(java.util.Locale.US, "%.1f", bytes.size / (1024.0 * 1024.0))
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_IMAGE,
                message = "Image is too large ($mb MB). Maximum allowed size is 5 MB."
            )
        }

        val detectedMime = detectStrictPngOrJpegMime(bytes)
            ?: throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_IMAGE,
                message = "Unsupported image format (${declaredMime ?: "unknown"}). Please select a valid PNG or JPEG QR image."
            )

        // Structural integrity guard: reject truncated/corrupt PNG or JPEG files
        if (detectedMime == "image/png") {
            val hasIhdr = bytes.size >= 33 &&
                bytes[12] == 0x49.toByte() && // 'I'
                bytes[13] == 0x48.toByte() && // 'H'
                bytes[14] == 0x44.toByte() && // 'D'
                bytes[15] == 0x52.toByte()    // 'R'
            if (!hasIhdr) {
                throw MmQrUploadException(
                    errorCode = MmQrErrorCode.INVALID_IMAGE,
                    message = "Selected PNG file is truncated or corrupted."
                )
            }
        } else if (detectedMime == "image/jpeg") {
            val hasSos = bytes.size >= 32 && (0 until bytes.size - 1).any { idx ->
                bytes[idx] == 0xFF.toByte() && bytes[idx + 1] == 0xDA.toByte()
            }
            if (!hasSos) {
                throw MmQrUploadException(
                    errorCode = MmQrErrorCode.INVALID_IMAGE,
                    message = "Selected JPEG file is truncated or corrupted."
                )
            }
        }

        // Decode bounds only to confirm valid image header & sufficient scannable resolution
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_IMAGE,
                message = "Selected file is not a valid readable PNG or JPEG image."
            )
        }
        if (opts.outWidth < MIN_QR_DIMENSION_PX || opts.outHeight < MIN_QR_DIMENSION_PX) {
            throw MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_IMAGE,
                message = "QR image resolution is too small (${opts.outWidth}x${opts.outHeight}). Use a clearer image (>= ${MIN_QR_DIMENSION_PX}px)."
            )
        }

        val ext = if (detectedMime == "image/png") "png" else "jpg"
        return ValidatedQrImage(
            bytes = bytes,
            mimeType = detectedMime,
            extension = ext,
            widthPx = opts.outWidth,
            heightPx = opts.outHeight
        )
    }

    /**
     * Uploads a validated merchant QR image.
     * - Does NOT delete the previous image during upload so failed replacements never destroy the previous QR.
     * - In Debug Preview mode, persists to app-private filesDir so it survives restarts.
     * - In Cloud mode, initializes Firebase Storage with the exact configured bucket and uploads to
     *   businesses/{businessId}/branches/{branchId}/payment/mmqr/{uniqueFileName}.
     * - Distinguishes every StorageException / network / invalid-reference error and logs structured diagnostics.
     * - If Firebase Storage returns HTTP 404 because the default Storage bucket has not been enabled yet
     *   in Firebase Console (ERROR_BUCKET_NOT_FOUND / ERROR_OBJECT_NOT_FOUND on upload), optionally encodes
     *   the uncropped QR image for storage in the live RBAC-protected Cloud Firestore document so business
     *   owners are not blocked while preserving strict security rules. Never falls back on unauthorized,
     *   network, or invalid-image errors.
     */
    suspend fun uploadMerchantQrImage(
        context: Context,
        businessId: String,
        branchId: String,
        ownerUid: String,
        uri: Uri,
        isPreviewMode: Boolean,
        onProgress: (Float) -> Unit,
        cloudUploader: CloudQrUploader = defaultCloudUploader,
        bucketOverride: String? = null,
        allowFirestoreVaultWhenBucketMissing: Boolean = true
    ): Result<UploadedQrResult> {
        val validated = validateImageUri(context, uri).getOrElse { err ->
            Log.e(TAG, "MM QR validation failed: ${err.message}", err)
            return Result.failure(err)
        }
        return uploadValidatedQrImage(
            context = context,
            businessId = businessId,
            branchId = branchId,
            ownerUid = ownerUid,
            validated = validated,
            isPreviewMode = isPreviewMode,
            onProgress = onProgress,
            cloudUploader = cloudUploader,
            bucketOverride = bucketOverride,
            allowFirestoreVaultWhenBucketMissing = allowFirestoreVaultWhenBucketMissing
        )
    }

    suspend fun uploadValidatedQrImage(
        context: Context,
        businessId: String,
        branchId: String,
        ownerUid: String,
        validated: ValidatedQrImage,
        isPreviewMode: Boolean,
        onProgress: (Float) -> Unit,
        cloudUploader: CloudQrUploader = defaultCloudUploader,
        bucketOverride: String? = null,
        allowFirestoreVaultWhenBucketMissing: Boolean = true
    ): Result<UploadedQrResult> {
        onProgress(0.15f)

        val storagePath = try {
            buildStoragePath(businessId, branchId, validated.extension)
        } catch (e: MmQrUploadException) {
            Log.e(TAG, "Invalid MM QR storage path: code=${e.errorCode.diagnosticCode}, msg=${e.message}", e)
            return Result.failure(e)
        }

        if (isPreviewMode) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.applicationContext.filesDir, "preview_mmqr").apply { mkdirs() }
                    val fileName = storagePath.substringAfterLast('/')
                    val outFile = File(dir, "${businessId}_${branchId}_$fileName")
                    FileOutputStream(outFile).use { it.write(validated.bytes) }
                    onProgress(1f)
                    UploadedQrResult(
                        imageUrl = Uri.fromFile(outFile).toString(),
                        storagePath = outFile.absolutePath,
                        backend = QrStorageBackend.LOCAL_PREVIEW,
                        mimeType = validated.mimeType,
                        widthPx = validated.widthPx,
                        heightPx = validated.heightPx,
                        sizeBytes = validated.bytes.size
                    )
                }
            }
        }

        val bucket = bucketOverride?.trim()?.removePrefix("gs://")?.trimEnd('/')?.takeIf { SAFE_BUCKET_REGEX.matches(it) }
            ?: resolveConfiguredBucket(context)
        if (bucket.isNullOrBlank()) {
            val err = MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_REFERENCE,
                storagePath = storagePath,
                message = "Firebase Storage bucket is not configured in google-services.json."
            )
            Log.e(TAG, "Storage init failed: code=${err.errorCode.diagnosticCode}, msg=${err.message}")
            return Result.failure(err)
        }

        return try {
            val downloadUrl = cloudUploader.upload(
                bucket = bucket,
                storagePath = storagePath,
                businessId = businessId,
                branchId = branchId,
                ownerUid = ownerUid,
                image = validated,
                onProgress = onProgress
            )
            Log.i(TAG, "MM QR uploaded to Firebase Storage: gs://$bucket/$storagePath (${validated.bytes.size} bytes)")
            Result.success(
                UploadedQrResult(
                    imageUrl = downloadUrl,
                    storagePath = storagePath,
                    backend = QrStorageBackend.FIREBASE_STORAGE,
                    mimeType = validated.mimeType,
                    widthPx = validated.widthPx,
                    heightPx = validated.heightPx,
                    sizeBytes = validated.bytes.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = classifyStorageError(e, bucket, storagePath)
            Log.e(
                TAG,
                "Firebase Storage MM QR upload failed: code=${classified.errorCode.diagnosticCode}, " +
                    "http=${classified.httpResultCode}, bucket=$bucket, path=$storagePath, msg=${classified.message}",
                e
            )

            // ONLY fall back to RBAC-secured Cloud Firestore storage when the Firebase Storage bucket itself
            // does not exist yet (HTTP 404 / bucket-not-found / object-not-found during putBytes).
            // NEVER fall back for unauthorized (403), unauthenticated (401), network errors, or invalid references!
            val isUnprovisionedBucket =
                classified.errorCode == MmQrErrorCode.BUCKET_NOT_FOUND ||
                    (classified.errorCode == MmQrErrorCode.OBJECT_NOT_FOUND &&
                        (classified.httpResultCode == 404 || classified.httpResultCode == null))

            if (allowFirestoreVaultWhenBucketMissing && isUnprovisionedBucket) {
                Log.w(
                    TAG,
                    "Bucket gs://$bucket returned HTTP 404 (Firebase Storage not enabled in Firebase Console). " +
                        "Persisting validated merchant QR securely via RBAC-enforced Cloud Firestore."
                )
                return encodeForFirestoreSecureVault(validated, onProgress).map { dataUri ->
                    UploadedQrResult(
                        imageUrl = dataUri,
                        storagePath = null,
                        backend = QrStorageBackend.FIRESTORE_VAULT,
                        mimeType = validated.mimeType,
                        widthPx = validated.widthPx,
                        heightPx = validated.heightPx,
                        sizeBytes = dataUri.length,
                        fallbackNote = "Saved via Cloud Firestore sync (Firebase Storage bucket $bucket is not enabled in Firebase Console yet)."
                    )
                }
            }

            Result.failure(classified)
        }
    }

    /**
     * Classifies any Firebase Storage or network exception into an exact diagnostic error code
     * and actionable user-facing message (never masking every failure as "Object does not exist").
     */
    fun classifyStorageError(
        error: Throwable,
        bucket: String?,
        storagePath: String?
    ): MmQrUploadException {
        if (error is MmQrUploadException) return error

        val storageEx = generateSequence(error) { it.cause }
            .filterIsInstance<StorageException>()
            .firstOrNull()

        if (storageEx != null) {
            val http = storageEx.httpResultCode.takeIf { it > 0 }
            val rawMsg = storageEx.localizedMessage ?: "Firebase Storage error"
            return when (storageEx.errorCode) {
                StorageException.ERROR_BUCKET_NOT_FOUND -> MmQrUploadException(
                    errorCode = MmQrErrorCode.BUCKET_NOT_FOUND,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "Firebase Storage bucket '${bucket.orEmpty()}' was not found (storage/bucket-not-found). Enable Firebase Storage in Firebase Console.",
                    cause = storageEx
                )
                StorageException.ERROR_OBJECT_NOT_FOUND -> MmQrUploadException(
                    errorCode = MmQrErrorCode.OBJECT_NOT_FOUND,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = if (http == 404) {
                        "Firebase Storage returned HTTP 404 (storage/object-not-found) for bucket '${bucket.orEmpty()}'. " +
                            "This typically means Firebase Storage has not been enabled yet in Firebase Console."
                    } else {
                        "Storage object not found at '${storagePath.orEmpty()}' (storage/object-not-found): $rawMsg"
                    },
                    cause = storageEx
                )
                StorageException.ERROR_NOT_AUTHORIZED -> MmQrUploadException(
                    errorCode = MmQrErrorCode.UNAUTHORIZED,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "Permission denied by Firebase Storage Security Rules (storage/unauthorized, HTTP ${http ?: 403}). Only the business owner or authorized payment manager can upload MM QR images.",
                    cause = storageEx
                )
                StorageException.ERROR_NOT_AUTHENTICATED -> MmQrUploadException(
                    errorCode = MmQrErrorCode.UNAUTHENTICATED,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "You must be signed in with Google to upload MM QR images (storage/unauthenticated).",
                    cause = storageEx
                )
                StorageException.ERROR_RETRY_LIMIT_EXCEEDED -> MmQrUploadException(
                    errorCode = MmQrErrorCode.NETWORK_ERROR,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "Network interruption while uploading MM QR image (storage/retry-limit-exceeded). Please check your internet connection and retry.",
                    cause = storageEx
                )
                StorageException.ERROR_QUOTA_EXCEEDED -> MmQrUploadException(
                    errorCode = MmQrErrorCode.QUOTA_EXCEEDED,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "Firebase Storage quota exceeded (storage/quota-exceeded).",
                    cause = storageEx
                )
                StorageException.ERROR_CANCELED -> MmQrUploadException(
                    errorCode = MmQrErrorCode.CANCELED,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "MM QR upload was cancelled (storage/canceled).",
                    cause = storageEx
                )
                else -> MmQrUploadException(
                    errorCode = MmQrErrorCode.UNKNOWN,
                    httpResultCode = http,
                    bucket = bucket,
                    storagePath = storagePath,
                    message = "Firebase Storage upload failed (storage/unknown, code=${storageEx.errorCode}, HTTP=${http ?: "N/A"}): $rawMsg",
                    cause = storageEx
                )
            }
        }

        val ioEx = generateSequence(error) { it.cause }
            .filterIsInstance<IOException>()
            .firstOrNull()
        if (ioEx != null) {
            return MmQrUploadException(
                errorCode = MmQrErrorCode.NETWORK_ERROR,
                bucket = bucket,
                storagePath = storagePath,
                message = "Network error during MM QR upload: ${ioEx.localizedMessage ?: "connection lost"}. Previous QR image was preserved.",
                cause = ioEx
            )
        }

        if (error is IllegalArgumentException) {
            return MmQrUploadException(
                errorCode = MmQrErrorCode.INVALID_REFERENCE,
                bucket = bucket,
                storagePath = storagePath,
                message = "Invalid storage reference: ${error.localizedMessage ?: "invalid bucket or path"}",
                cause = error
            )
        }

        return MmQrUploadException(
            errorCode = MmQrErrorCode.UNKNOWN,
            bucket = bucket,
            storagePath = storagePath,
            message = "Unexpected MM QR upload error (storage/unknown): ${error.localizedMessage ?: error.javaClass.simpleName}",
            cause = error
        )
    }

    /**
     * Encodes a validated PNG/JPEG QR image into a data URI safely under Firestore's 1 MiB document limit,
     * preserving full aspect ratio and crisp scannability (NEVER cropping).
     */
    suspend fun encodeForFirestoreSecureVault(
        validated: ValidatedQrImage,
        onProgress: (Float) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress(0.65f)
            val (finalBytes, finalMime) = if (validated.bytes.size <= MAX_FIRESTORE_INLINE_RAW_BYTES) {
                validated.bytes to validated.mimeType
            } else {
                // High-clarity aspect-preserving downscale ONLY when raw camera photo > 550 KB
                val decoded = BitmapFactory.decodeByteArray(validated.bytes, 0, validated.bytes.size)
                    ?: throw MmQrUploadException(
                        errorCode = MmQrErrorCode.INVALID_IMAGE,
                        message = "Unable to decode selected QR image."
                    )
                try {
                    val maxEdge = 1024
                    val scaled = if (decoded.width > maxEdge || decoded.height > maxEdge) {
                        val scale = minOf(maxEdge.toFloat() / decoded.width, maxEdge.toFloat() / decoded.height)
                        val w = (decoded.width * scale).toInt().coerceAtLeast(MIN_QR_DIMENSION_PX)
                        val h = (decoded.height * scale).toInt().coerceAtLeast(MIN_QR_DIMENSION_PX)
                        Bitmap.createScaledBitmap(decoded, w, h, true)
                    } else {
                        decoded
                    }
                    try {
                        // Try PNG first if source was PNG; fall back to high-quality JPEG if still > 550 KB
                        val out = ByteArrayOutputStream()
                        var mime = validated.mimeType
                        if (validated.mimeType == "image/png") {
                            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        if (out.size() == 0 || out.size() > MAX_FIRESTORE_INLINE_RAW_BYTES) {
                            out.reset()
                            mime = "image/jpeg"
                            var quality = 92
                            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                            while (out.size() > MAX_FIRESTORE_INLINE_RAW_BYTES && quality > 60) {
                                out.reset()
                                quality -= 8
                                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                            }
                        }
                        if (out.size() > MAX_FIRESTORE_INLINE_RAW_BYTES) {
                            throw MmQrUploadException(
                                errorCode = MmQrErrorCode.INVALID_IMAGE,
                                message = "QR image is too complex to sync without Firebase Storage enabled. Please use a cleaner QR screenshot."
                            )
                        }
                        out.toByteArray() to mime
                    } finally {
                        if (scaled !== decoded) scaled.recycle()
                    }
                } finally {
                    decoded.recycle()
                }
            }

            onProgress(0.95f)
            val b64 = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
            onProgress(1f)
            "data:$finalMime;base64,$b64"
        }
    }

    /**
     * Converts any stored QR reference (Firebase Storage HTTPS URL, local file:// URI, or
     * Firestore Vault data:image/(png|jpeg);base64,... URI) into a Coil-compatible image model.
     */
    fun resolveCoilModel(qrImageUrl: String?): Any? {
        if (qrImageUrl.isNullOrBlank()) return null
        val trimmed = qrImageUrl.trim()
        if (trimmed.startsWith("data:image/") && trimmed.contains(";base64,")) {
            val base64Part = trimmed.substringAfter(";base64,")
            return runCatching {
                Base64.decode(base64Part, Base64.DEFAULT)
            }.getOrNull()
        }
        return trimmed
    }

    /**
     * Deletes a previously stored QR asset ONLY AFTER the new settings save or removal succeeds.
     */
    suspend fun removeStoredQrImageBestEffort(
        context: Context,
        imageUrl: String?,
        storagePath: String?,
        isPreviewMode: Boolean
    ) {
        if (imageUrl.isNullOrBlank() && storagePath.isNullOrBlank()) return
        if (imageUrl?.startsWith("data:image/") == true) {
            // Inline Firestore Vault payload is overwritten/removed directly in Firestore document
            return
        }
        if (isPreviewMode || imageUrl?.startsWith("file://") == true) {
            withContext(Dispatchers.IO) { deletePreviousFileIfLocal(imageUrl) }
            return
        }
        deletePreviousStorageBestEffort(context, imageUrl, storagePath)
    }

    private fun deletePreviousFileIfLocal(imageUrl: String?) {
        if (imageUrl.isNullOrBlank() || !imageUrl.startsWith("file://")) return
        runCatching {
            val path = Uri.parse(imageUrl).path ?: return
            File(path).delete()
        }
    }

    private suspend fun deletePreviousStorageBestEffort(
        context: Context,
        imageUrl: String?,
        storagePath: String?
    ) {
        runCatching {
            val bucket = resolveConfiguredBucket(context)
            when {
                !storagePath.isNullOrBlank() && !bucket.isNullOrBlank() -> {
                    FirebaseStorage.getInstance("gs://$bucket").reference.child(storagePath).delete().await()
                }
                !imageUrl.isNullOrBlank() && imageUrl.startsWith("https://") && !bucket.isNullOrBlank() -> {
                    FirebaseStorage.getInstance("gs://$bucket").getReferenceFromUrl(imageUrl).delete().await()
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Best-effort cleanup of old MM QR object skipped: ${err.localizedMessage}")
        }
    }

    /**
     * Strictly verifies PNG or JPEG magic header bytes (rejects GIF, WebP, SVG, PDF, text, etc.).
     */
    fun detectStrictPngOrJpegMime(bytes: ByteArray): String? {
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return "image/jpeg"
        }
        return null
    }
}
