package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.CloudQrUploader
import com.example.data.LocalPreviewPosRepository
import com.example.data.MmQrErrorCode
import com.example.data.MmQrImageStorage
import com.example.data.MmQrUploadException
import com.example.data.QrStorageBackend
import com.example.data.UnauthorizedPaymentActionException
import com.example.data.UserRole
import com.google.firebase.storage.StorageException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Comprehensive verification suite covering Tests A–I for MM QR image upload,
 * storage initialization, validation, replacement preservation, persistence across restart,
 * RBAC enforcement, and structured Firebase Storage error diagnostics.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MmQrStorageUploadTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun generateQrBitmap(width: Int = 240, height: Int = 240, accentColor: Int = Color.BLACK): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val block = minOf(60, width / 3, height / 3).coerceAtLeast(4)
        val margin = minOf(20, width / 10, height / 10).coerceAtLeast(1)
        for (x in margin until (margin + block)) {
            for (y in margin until (margin + block)) {
                bmp.setPixel(x, y, accentColor)
            }
        }
        for (x in (width - margin - block) until (width - margin)) {
            for (y in margin until (margin + block)) {
                bmp.setPixel(x, y, accentColor)
            }
        }
        return bmp
    }

    private fun createTempImageUri(format: Bitmap.CompressFormat, ext: String, accentColor: Int = Color.BLACK): Uri {
        val bmp = generateQrBitmap(accentColor = accentColor)
        val outFile = File.createTempFile("mmqr_test_", ".$ext", context.cacheDir)
        outFile.outputStream().use { fos ->
            bmp.compress(format, 95, fos)
        }
        bmp.recycle()
        return Uri.fromFile(outFile)
    }

    // -------------------------------------------------------------------------
    // TEST A: Upload valid QR PNG
    // -------------------------------------------------------------------------
    @Test
    fun testA_uploadValidQrPng_buildsScopedPathAndSaves(): Unit = runBlocking {
        val pngUri = createTempImageUri(Bitmap.CompressFormat.PNG, "png")
        var capturedBucket = ""
        var capturedPath = ""
        var capturedMime = ""
        val progressEvents = mutableListOf<Float>()

        val mockStorageUploader = CloudQrUploader { bucket, storagePath, _, _, _, image, onProgress ->
            capturedBucket = bucket
            capturedPath = storagePath
            capturedMime = image.mimeType
            onProgress(0.5f)
            onProgress(1f)
            "https://firebasestorage.googleapis.com/v0/b/$bucket/o/${Uri.encode(storagePath)}?alt=media&token=png-ok"
        }

        val result = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = "biz_yangon_01",
            branchId = "branch_main",
            ownerUid = "owner_uid_1",
            uri = pngUri,
            isPreviewMode = false,
            onProgress = { progressEvents.add(it) },
            cloudUploader = mockStorageUploader,
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app"
        )

        assertTrue("PNG upload must succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val uploaded = result.getOrThrow()
        assertEquals("gen-lang-client-0610401638.firebasestorage.app", capturedBucket)
        assertTrue(
            "Storage path must match businesses/{biz}/branches/{branch}/payment/mmqr/*.png, got: $capturedPath",
            capturedPath.matches(Regex("^businesses/biz_yangon_01/branches/branch_main/payment/mmqr/mmqr_\\d+_[a-f0-9]{8}\\.png$"))
        )
        assertEquals("image/png", capturedMime)
        assertEquals(QrStorageBackend.FIREBASE_STORAGE, uploaded.backend)
        assertTrue(uploaded.imageUrl.startsWith("https://"))
        assertEquals(240, uploaded.widthPx)
        assertEquals(240, uploaded.heightPx)
        assertTrue("Progress callbacks should be reported", progressEvents.isNotEmpty())

        // Also verify HTTP 404 (Storage not yet enabled in Firebase Console) gracefully uses RBAC Firestore Vault
        val unprovisioned404Uploader = CloudQrUploader { _, _, _, _, _, _, _ ->
            throw StorageException.fromExceptionAndHttpCode(
                RuntimeException("Object does not exist at location."),
                404
            )!!
        }
        val vaultResult = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = "biz_yangon_01",
            branchId = "branch_main",
            ownerUid = "owner_uid_1",
            uri = pngUri,
            isPreviewMode = false,
            onProgress = {},
            cloudUploader = unprovisioned404Uploader,
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app"
        )
        assertTrue("HTTP 404 unprovisioned bucket should fall back cleanly to Firestore Vault", vaultResult.isSuccess)
        val vaultUploaded = vaultResult.getOrThrow()
        assertEquals(QrStorageBackend.FIRESTORE_VAULT, vaultUploaded.backend)
        assertTrue(vaultUploaded.imageUrl.startsWith("data:image/png;base64,"))
        assertNotNull(vaultUploaded.fallbackNote)
    }

    // -------------------------------------------------------------------------
    // TEST B: Upload valid QR JPEG
    // -------------------------------------------------------------------------
    @Test
    fun testB_uploadValidQrJpeg_buildsScopedPathAndSaves(): Unit = runBlocking {
        val jpegUri = createTempImageUri(Bitmap.CompressFormat.JPEG, "jpg")
        var capturedPath = ""
        var capturedMime = ""

        val mockStorageUploader = CloudQrUploader { bucket, storagePath, _, _, _, image, onProgress ->
            capturedPath = storagePath
            capturedMime = image.mimeType
            onProgress(1f)
            "https://firebasestorage.googleapis.com/v0/b/$bucket/o/${Uri.encode(storagePath)}?alt=media&token=jpg-ok"
        }

        val result = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = "biz_yangon_01",
            branchId = "branch_mandalay",
            ownerUid = "owner_uid_1",
            uri = jpegUri,
            isPreviewMode = false,
            onProgress = {},
            cloudUploader = mockStorageUploader,
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app"
        )

        assertTrue("JPEG upload must succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val uploaded = result.getOrThrow()
        assertTrue(
            "Storage path must match businesses/{biz}/branches/{branch}/payment/mmqr/*.jpg, got: $capturedPath",
            capturedPath.matches(Regex("^businesses/biz_yangon_01/branches/branch_mandalay/payment/mmqr/mmqr_\\d+_[a-f0-9]{8}\\.jpg$"))
        )
        assertEquals("image/jpeg", capturedMime)
        assertEquals(QrStorageBackend.FIREBASE_STORAGE, uploaded.backend)

        // Also verify HTTP 404 JPEG fallback produces valid data:image/jpeg;base64,...
        val unprovisioned404Uploader = CloudQrUploader { _, _, _, _, _, _, _ ->
            throw StorageException.fromExceptionAndHttpCode(RuntimeException("Not Found"), 404)!!
        }
        val vaultResult = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = "biz_yangon_01",
            branchId = "branch_mandalay",
            ownerUid = "owner_uid_1",
            uri = jpegUri,
            isPreviewMode = false,
            onProgress = {},
            cloudUploader = unprovisioned404Uploader,
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app"
        )
        assertTrue(vaultResult.isSuccess)
        assertTrue(vaultResult.getOrThrow().imageUrl.startsWith("data:image/jpeg;base64,"))
    }

    // -------------------------------------------------------------------------
    // TEST C: Display / decode uploaded QR image (Settings & Checkout Coil model)
    // -------------------------------------------------------------------------
    @Test
    fun testC_displayAndDecodeUploadedQrImage_pngJpegAndUrls(): Unit = runBlocking {
        val pngUri = createTempImageUri(Bitmap.CompressFormat.PNG, "png")
        val jpegUri = createTempImageUri(Bitmap.CompressFormat.JPEG, "jpg")

        val validatedPng = MmQrImageStorage.validateImageUri(context, pngUri).getOrThrow()
        val pngDataUri = MmQrImageStorage.encodeForFirestoreSecureVault(validatedPng) {}.getOrThrow()
        val pngModel = MmQrImageStorage.resolveCoilModel(pngDataUri)
        assertTrue("PNG data URI must decode to ByteArray for Coil 2", pngModel is ByteArray)
        val decodedPng = BitmapFactory.decodeByteArray(pngModel as ByteArray, 0, pngModel.size)
        assertNotNull("Decoded PNG bitmap must be non-null", decodedPng)
        assertEquals(240, decodedPng.width)
        assertEquals(240, decodedPng.height)
        decodedPng.recycle()

        val validatedJpeg = MmQrImageStorage.validateImageUri(context, jpegUri).getOrThrow()
        val jpegDataUri = MmQrImageStorage.encodeForFirestoreSecureVault(validatedJpeg) {}.getOrThrow()
        val jpegModel = MmQrImageStorage.resolveCoilModel(jpegDataUri)
        assertTrue("JPEG data URI must decode to ByteArray for Coil 2", jpegModel is ByteArray)
        val decodedJpeg = BitmapFactory.decodeByteArray(jpegModel as ByteArray, 0, jpegModel.size)
        assertNotNull("Decoded JPEG bitmap must be non-null", decodedJpeg)
        assertEquals(240, decodedJpeg.width)
        assertEquals(240, decodedJpeg.height)
        decodedJpeg.recycle()

        // HTTPS URL passes through untouched for Coil network loader
        val httpsUrl = "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0610401638.firebasestorage.app/o/qr.png"
        assertEquals(httpsUrl, MmQrImageStorage.resolveCoilModel(httpsUrl))
        assertNull(MmQrImageStorage.resolveCoilModel(null))
        assertNull(MmQrImageStorage.resolveCoilModel("   "))
    }

    // -------------------------------------------------------------------------
    // TEST D: Restart app and verify uploaded QR image still loads
    // -------------------------------------------------------------------------
    @Test
    fun testD_appRestartReloadsSavedQrImageIntact(): Unit = runBlocking {
        val stateFile = File.createTempFile("mypos_qr_restart_", ".json", context.cacheDir)
        stateFile.delete() // Start clean

        val pngUri = createTempImageUri(Bitmap.CompressFormat.PNG, "png")
        val validatedPng = MmQrImageStorage.validateImageUri(context, pngUri).getOrThrow()
        val vaultDataUri = MmQrImageStorage.encodeForFirestoreSecureVault(validatedPng) {}.getOrThrow()

        // Session 1: Save uploaded QR into persisted repository
        val repoSession1 = LocalPreviewPosRepository(stateFile)
        val business = repoSession1.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!
        val saveRes = repoSession1.saveBusinessPaymentSettings(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            mmQrImageUrl = vaultDataUri,
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true,
            mmQrStoragePath = null,
            mmQrStorageBackend = QrStorageBackend.FIRESTORE_VAULT.name
        )
        assertTrue("Session 1 save must succeed", saveRes.isSuccess)

        // Session 2: Simulate full app process restart with fresh repository reading from disk
        val repoSession2 = LocalPreviewPosRepository(stateFile)
        val reloadedList = repoSession2.observePaymentSettings(business.id).first()
        val reloaded = reloadedList.firstOrNull { it.branchId == LocalPreviewPosRepository.PREVIEW_BRANCH_ID }
        assertNotNull("Payment settings must reload after restart", reloaded)
        assertTrue(reloaded!!.isUsable)
        assertEquals(vaultDataUri, reloaded.mmQrImageUrl)
        assertEquals(QrStorageBackend.FIRESTORE_VAULT.name, reloaded.mmQrStorageBackend)

        // Verify reloaded image still decodes cleanly to full 240x240 bitmap
        val bytes = MmQrImageStorage.resolveCoilModel(reloaded.mmQrImageUrl) as ByteArray
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull(bmp)
        assertEquals(240, bmp.width)
        bmp.recycle()
        stateFile.delete()
    }

    // -------------------------------------------------------------------------
    // TEST E: Replace QR image updates active QR & cleans up old asset post-save
    // -------------------------------------------------------------------------
    @Test
    fun testE_replaceQrImage_updatesActiveAndCleansOldAfterSave(): Unit = runBlocking {
        val stateFile = File.createTempFile("mypos_qr_replace_", ".json", context.cacheDir)
        stateFile.delete()
        val repo = LocalPreviewPosRepository(stateFile)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!

        // Upload QR #1 (PNG) in local preview mode
        val qr1Uri = createTempImageUri(Bitmap.CompressFormat.PNG, "png", accentColor = Color.BLACK)
        val upload1 = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = business.id,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            ownerUid = business.ownerId,
            uri = qr1Uri,
            isPreviewMode = true,
            onProgress = {}
        ).getOrThrow()
        repo.saveBusinessPaymentSettings(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            mmQrImageUrl = upload1.imageUrl,
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true,
            mmQrStoragePath = upload1.storagePath,
            mmQrStorageBackend = upload1.backend.name
        ).getOrThrow()
        val file1 = File(Uri.parse(upload1.imageUrl).path!!)
        assertTrue("QR #1 file must exist after initial upload", file1.exists())

        // Replace with QR #2 (JPEG)
        val qr2Uri = createTempImageUri(Bitmap.CompressFormat.JPEG, "jpg", accentColor = Color.BLUE)
        val upload2 = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = business.id,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            ownerUid = business.ownerId,
            uri = qr2Uri,
            isPreviewMode = true,
            onProgress = {}
        ).getOrThrow()

        // Before save completes, QR #1 MUST still exist on disk
        assertTrue("QR #1 must NOT be deleted before QR #2 save succeeds", file1.exists())

        repo.saveBusinessPaymentSettings(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            mmQrImageUrl = upload2.imageUrl,
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true,
            mmQrStoragePath = upload2.storagePath,
            mmQrStorageBackend = upload2.backend.name
        ).getOrThrow()

        // Cleanup old QR ONLY AFTER save succeeds
        MmQrImageStorage.removeStoredQrImageBestEffort(
            context = context,
            imageUrl = upload1.imageUrl,
            storagePath = upload1.storagePath,
            isPreviewMode = true
        )

        val active = repo.observePaymentSettings(business.id).first()
            .first { it.branchId == LocalPreviewPosRepository.PREVIEW_BRANCH_ID }
        assertEquals(upload2.imageUrl, active.mmQrImageUrl)
        assertFalse("Old QR #1 file should be cleaned up after replacement save", file1.exists())
        assertTrue("New QR #2 file must exist", File(Uri.parse(upload2.imageUrl).path!!).exists())

        // Clean up test files
        File(Uri.parse(upload2.imageUrl).path!!).delete()
        stateFile.delete()
    }

    // -------------------------------------------------------------------------
    // TEST F: Unauthorized user upload blocked (RBAC + Storage 403, NO fallback)
    // -------------------------------------------------------------------------
    @Test
    fun testF_unauthorizedUserBlocked_noFallbackOn403(): Unit = runBlocking {
        val stateFile = File.createTempFile("mypos_qr_unauth_", ".json", context.cacheDir)
        stateFile.delete()
        val repo = LocalPreviewPosRepository(stateFile)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!

        // 1. Cashier without permission cannot save payment settings
        val cashierSave = repo.saveBusinessPaymentSettings(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            mmQrImageUrl = "https://firebasestorage.googleapis.com/v0/b/test/o/qr.png",
            mmQrConfigured = true,
            actorRole = UserRole.EMPLOYEE,
            hasPaymentSettingsPermission = false
        )
        assertTrue(cashierSave.isFailure)
        assertTrue(cashierSave.exceptionOrNull() is UnauthorizedPaymentActionException)

        // 2. Firebase Storage HTTP 403 (storage/unauthorized) MUST FAIL and NEVER fall back to Firestore Vault!
        val pngUri = createTempImageUri(Bitmap.CompressFormat.PNG, "png")
        val forbidden403Uploader = CloudQrUploader { _, _, _, _, _, _, _ ->
            throw StorageException.fromExceptionAndHttpCode(
                RuntimeException("User does not have permission to access this object."),
                403
            )!!
        }
        val uploadRes = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = business.id,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            ownerUid = "cashier_uid",
            uri = pngUri,
            isPreviewMode = false,
            onProgress = {},
            cloudUploader = forbidden403Uploader,
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app",
            allowFirestoreVaultWhenBucketMissing = true
        )
        assertTrue("HTTP 403 unauthorized MUST fail without fallback", uploadRes.isFailure)
        val ex = uploadRes.exceptionOrNull() as MmQrUploadException
        assertEquals(MmQrErrorCode.UNAUTHORIZED, ex.errorCode)
        assertEquals("storage/unauthorized", ex.errorCode.diagnosticCode)
        assertEquals(403, ex.httpResultCode)
        stateFile.delete()
    }

    // -------------------------------------------------------------------------
    // TEST G: Invalid image format rejected (GIF, text, corrupt, tiny, > 5 MB)
    // -------------------------------------------------------------------------
    @Test
    fun testG_invalidImageFormatsAndSizesRejected() {
        // 1. Plain text disguised as image
        assertInvalidImage("Hello not an image".toByteArray(), "text/plain")

        // 2. GIF89a header rejected (only PNG and JPEG permitted)
        assertInvalidImage("GIF89a\u0001\u0000\u0001\u0000\u0000\u0000\u0000;".toByteArray(), "image/gif")

        // 3. WebP RIFF header rejected
        assertInvalidImage("RIFF\u0010\u0000\u0000\u0000WEBPVP8 ".toByteArray(), "image/webp")

        // 4. Empty byte array rejected
        assertInvalidImage(ByteArray(0), "image/png")

        // 5. Truncated/corrupt JPEG header rejected
        assertInvalidImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()), "image/jpeg")

        // 6. Tiny 40x40 PNG rejected (below 100px scannability threshold)
        val tinyBmp = generateQrBitmap(width = 40, height = 40)
        val tinyOut = ByteArrayOutputStream()
        tinyBmp.compress(Bitmap.CompressFormat.PNG, 100, tinyOut)
        tinyBmp.recycle()
        assertInvalidImage(tinyOut.toByteArray(), "image/png")

        // 7. Oversized > 5 MB buffer rejected
        val oversized = ByteArray((MmQrImageStorage.MAX_QR_IMAGE_BYTES + 1024).toInt())
        oversized[0] = 0x89.toByte()
        oversized[1] = 0x50.toByte()
        oversized[2] = 0x4E.toByte()
        oversized[3] = 0x47.toByte()
        assertInvalidImage(oversized, "image/png")
    }

    private fun assertInvalidImage(bytes: ByteArray, mime: String) {
        try {
            MmQrImageStorage.validateImageBytes(bytes, mime)
            throw AssertionError("Expected MmQrUploadException(INVALID_IMAGE) for $mime")
        } catch (e: MmQrUploadException) {
            assertEquals(MmQrErrorCode.INVALID_IMAGE, e.errorCode)
        }
    }

    // -------------------------------------------------------------------------
    // TEST H: Network interruption handled cleanly (NO fallback, exact error code)
    // -------------------------------------------------------------------------
    @Test
    fun testH_networkInterruptionClassifiedCleanlyWithoutMasking(): Unit = runBlocking {
        val pngUri = createTempImageUri(Bitmap.CompressFormat.PNG, "png")
        val networkDropUploader = CloudQrUploader { _, _, _, _, _, _, _ ->
            throw IOException("Network unreachable: socket closed")
        }

        val res = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = "biz_yangon_01",
            branchId = "branch_main",
            ownerUid = "owner_uid_1",
            uri = pngUri,
            isPreviewMode = false,
            onProgress = {},
            cloudUploader = networkDropUploader,
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app",
            allowFirestoreVaultWhenBucketMissing = true
        )

        assertTrue("Network failure must fail without masking", res.isFailure)
        val err = res.exceptionOrNull() as MmQrUploadException
        assertEquals(MmQrErrorCode.NETWORK_ERROR, err.errorCode)
        assertEquals("storage/network-error", err.errorCode.diagnosticCode)
        assertFalse(
            "Network error must never be misreported as object-not-found",
            err.message.contains("Object does not exist", ignoreCase = true)
        )
    }

    // -------------------------------------------------------------------------
    // TEST I: Failed replacement preserves previously saved QR image intact
    // -------------------------------------------------------------------------
    @Test
    fun testI_failedReplacementPreservesPreviousQrImage(): Unit = runBlocking {
        val stateFile = File.createTempFile("mypos_qr_preserve_", ".json", context.cacheDir)
        stateFile.delete()
        val repo = LocalPreviewPosRepository(stateFile)
        val business = repo.observeBusiness(LocalPreviewPosRepository.PREVIEW_BUSINESS_ID).first()!!

        // 1. Save valid initial QR #1
        val qr1Uri = createTempImageUri(Bitmap.CompressFormat.PNG, "png", accentColor = Color.BLACK)
        val initialUpload = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = business.id,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            ownerUid = business.ownerId,
            uri = qr1Uri,
            isPreviewMode = true,
            onProgress = {}
        ).getOrThrow()

        repo.saveBusinessPaymentSettings(
            business = business,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            mmQrImageUrl = initialUpload.imageUrl,
            mmQrConfigured = true,
            actorRole = UserRole.OWNER,
            hasPaymentSettingsPermission = true,
            mmQrStoragePath = initialUpload.storagePath,
            mmQrStorageBackend = initialUpload.backend.name
        ).getOrThrow()

        val originalFile = File(Uri.parse(initialUpload.imageUrl).path!!)
        assertTrue(originalFile.exists())

        // 2. Attempt replacement that fails due to network error
        val qr2Uri = createTempImageUri(Bitmap.CompressFormat.JPEG, "jpg", accentColor = Color.RED)
        val failingReplace = MmQrImageStorage.uploadMerchantQrImage(
            context = context,
            businessId = business.id,
            branchId = LocalPreviewPosRepository.PREVIEW_BRANCH_ID,
            ownerUid = business.ownerId,
            uri = qr2Uri,
            isPreviewMode = false,
            onProgress = {},
            cloudUploader = { _, _, _, _, _, _, _ -> throw IOException("Timeout during replacement") },
            bucketOverride = "gen-lang-client-0610401638.firebasestorage.app"
        )
        assertTrue(failingReplace.isFailure)

        // 3. Verify original QR #1 is STILL active in repository and untouched on disk!
        val currentSetting = repo.observePaymentSettings(business.id).first()
            .first { it.branchId == LocalPreviewPosRepository.PREVIEW_BRANCH_ID }
        assertTrue(currentSetting.isUsable)
        assertEquals(initialUpload.imageUrl, currentSetting.mmQrImageUrl)
        assertTrue("Original QR file must remain intact after failed replacement", originalFile.exists())

        originalFile.delete()
        stateFile.delete()
    }

    // -------------------------------------------------------------------------
    // DIAGNOSTICS & BUCKET CONFIG VERIFICATION
    // -------------------------------------------------------------------------
    @Test
    fun diagnostics_bucketResolutionAndErrorCodesAreDistinct(): Unit = runBlocking {
        // Bucket resolution reads actual google-services resource without guessing
        val resolvedBucket = MmQrImageStorage.resolveConfiguredBucket(context)
        assertEquals("gen-lang-client-0610401638.firebasestorage.app", resolvedBucket)

        // Invalid businessId path rejected cleanly as INVALID_REFERENCE
        val invalidPathEx = try {
            MmQrImageStorage.buildStoragePath("../bad/path", "branch_1", "png")
            null
        } catch (e: MmQrUploadException) {
            e
        }
        assertNotNull(invalidPathEx)
        assertEquals(MmQrErrorCode.INVALID_REFERENCE, invalidPathEx!!.errorCode)

        // Distinct StorageException classifications
        val ex404 = MmQrImageStorage.classifyStorageError(
            StorageException.fromExceptionAndHttpCode(RuntimeException("Not Found"), 404)!!,
            resolvedBucket,
            "businesses/b1/branches/br1/payment/mmqr/mmqr_1_abcd1234.png"
        )
        assertEquals(MmQrErrorCode.OBJECT_NOT_FOUND, ex404.errorCode)
        assertEquals(404, ex404.httpResultCode)

        val ex401 = MmQrImageStorage.classifyStorageError(
            StorageException.fromExceptionAndHttpCode(RuntimeException("Unauthenticated"), 401)!!,
            resolvedBucket,
            "businesses/b1/branches/br1/payment/mmqr/mmqr_1_abcd1234.png"
        )
        assertEquals(MmQrErrorCode.UNAUTHENTICATED, ex401.errorCode)

        val ex500 = MmQrImageStorage.classifyStorageError(
            StorageException.fromExceptionAndHttpCode(RuntimeException("Server Error"), 500)!!,
            resolvedBucket,
            "businesses/b1/branches/br1/payment/mmqr/mmqr_1_abcd1234.png"
        )
        assertEquals(MmQrErrorCode.UNKNOWN, ex500.errorCode)
    }
}
