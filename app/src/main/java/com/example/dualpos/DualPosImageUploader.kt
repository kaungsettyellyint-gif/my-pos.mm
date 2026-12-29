package com.example.dualpos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.data.MmQrImageStorage
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class DisplayBrandAssetType(
    val folderName: String,
    val maxDimensionPx: Int,
    val maxVaultBytes: Int
) {
    WALLPAPER("wallpaper", 1280, 520 * 1024),
    LOGO("logo", 512, 220 * 1024)
}

data class UploadedDisplayAssetResult(
    val imageUrl: String,
    val storagePath: String
)

/**
 * Uploads Customer Display store wallpapers and logos selected via Android's zero-permission
 * Photo Picker (PickVisualMedia). Tries Firebase Storage first and falls back transparently to
 * RBAC-protected Firestore Base64 data URI when the Storage bucket is not yet enabled in Firebase Console.
 */
object DualPosImageUploader {
    private const val TAG = "DualPosImageUploader"

    suspend fun uploadBrandAsset(
        context: Context,
        businessId: String,
        branchId: String,
        ownerUid: String,
        uri: Uri,
        assetType: DisplayBrandAssetType,
        isPreviewMode: Boolean
    ): Result<UploadedDisplayAssetResult> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read the selected image."))
            if (rawBytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Selected image file is empty."))
            }

            val preparedBytes = downscaleAndCompress(
                rawBytes = rawBytes,
                maxDimensionPx = assetType.maxDimensionPx,
                targetMaxBytes = assetType.maxVaultBytes,
                preferPng = assetType == DisplayBrandAssetType.LOGO
            )
            val isPng = assetType == DisplayBrandAssetType.LOGO &&
                preparedBytes.size >= 8 &&
                preparedBytes[0] == 0x89.toByte() &&
                preparedBytes[1] == 0x50.toByte()
            val mimeType = if (isPng) "image/png" else "image/jpeg"
            val ext = if (isPng) "png" else "jpg"
            val safeBranch = branchId.ifBlank { "default" }.replace(Regex("[^a-zA-Z0-9_-]"), "")
            val suffix = UUID.randomUUID().toString().replace("-", "").take(8)
            val storagePath = "businesses/$businessId/branches/$safeBranch/display/${assetType.folderName}/${assetType.folderName}_${System.currentTimeMillis()}_$suffix.$ext"

            if (isPreviewMode) {
                val dir = File(context.applicationContext.filesDir, "preview_display_assets").apply { mkdirs() }
                val outFile = File(dir, "${businessId}_${safeBranch}_${assetType.folderName}_$suffix.$ext")
                FileOutputStream(outFile).use { it.write(preparedBytes) }
                return@withContext Result.success(
                    UploadedDisplayAssetResult(
                        imageUrl = Uri.fromFile(outFile).toString(),
                        storagePath = outFile.absolutePath
                    )
                )
            }

            val bucket = MmQrImageStorage.resolveConfiguredBucket(context)
            if (!bucket.isNullOrBlank()) {
                try {
                    val storage = FirebaseStorage.getInstance("gs://$bucket")
                    val ref = storage.reference.child(storagePath)
                    val meta = storageMetadata {
                        contentType = mimeType
                        setCustomMetadata("businessId", businessId)
                        setCustomMetadata("branchId", safeBranch)
                        setCustomMetadata("ownerUid", ownerUid)
                    }
                    ref.putBytes(preparedBytes, meta).await()
                    val downloadUrl = ref.downloadUrl.await().toString()
                    if (downloadUrl.startsWith("https://")) {
                        return@withContext Result.success(
                            UploadedDisplayAssetResult(
                                imageUrl = downloadUrl,
                                storagePath = storagePath
                            )
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Firebase Storage upload unavailable for ${assetType.folderName}; using Firestore sync vault: ${e.message}")
                }
            }

            // Fallback to Firestore data URI (strictly validated against firestore.rules <= 800KB limit)
            val base64 = Base64.encodeToString(preparedBytes, Base64.NO_WRAP)
            val dataUri = "data:$mimeType;base64,$base64"
            if (dataUri.length > 780_000) {
                return@withContext Result.failure(
                    IllegalArgumentException("Image is still too large after compression. Please pick a smaller image.")
                )
            }
            Result.success(
                UploadedDisplayAssetResult(
                    imageUrl = dataUri,
                    storagePath = ""
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun downscaleAndCompress(
        rawBytes: ByteArray,
        maxDimensionPx: Int,
        targetMaxBytes: Int,
        preferPng: Boolean
    ): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) {
            throw IllegalArgumentException("Selected file is not a valid image.")
        }

        var sampleSize = 1
        while (srcW / (sampleSize * 2) >= maxDimensionPx || srcH / (sampleSize * 2) >= maxDimensionPx) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        ) ?: throw IllegalArgumentException("Could not decode the selected image.")

        val scale = minOf(
            1f,
            maxDimensionPx.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
        )
        val bitmap = if (scale < 0.99f) {
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        try {
            if (preferPng) {
                val pngOut = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
                val pngBytes = pngOut.toByteArray()
                if (pngBytes.size <= targetMaxBytes) {
                    return pngBytes
                }
            }
            var quality = 86
            var resultBytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                resultBytes = out.toByteArray()
                quality -= 10
            } while (resultBytes.size > targetMaxBytes && quality >= 40)
            return resultBytes
        } finally {
            bitmap.recycle()
        }
    }
}
