package com.example.ui.payments

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.Branch
import com.example.data.Business
import com.example.data.BusinessPaymentSettings
import com.example.data.MmQrImageStorage
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatTimestamp
import com.example.ui.theme.AmberLow
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MmQrNeonBlue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MmQrSettingsScreen(
    business: Business,
    branches: List<Branch>,
    activeBranch: Branch?,
    paymentSettings: List<BusinessPaymentSettings>,
    canManagePaymentSettings: Boolean,
    isBusy: Boolean,
    uploadProgress: Float?,
    onUploadQrImage: (branchId: String, uri: Uri, previousUrl: String?, previousStoragePath: String?) -> Unit,
    onRemoveQrImage: (branchId: String, currentUrl: String?, currentStoragePath: String?) -> Unit,
    onBack: () -> Unit
) {
    val s = LocalPosStrings.current
    val context = LocalContext.current

    var selectedScopeId by remember(activeBranch?.id) {
        mutableStateOf(activeBranch?.id ?: "default")
    }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    var cameraErrorMsg by remember { mutableStateOf<String?>(null) }

    val selectedSetting = paymentSettings.firstOrNull { it.branchId == selectedScopeId }
    val isConfigured = selectedSetting?.isUsable == true

    // Zero-permission Android Photo Picker (Google Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            cameraErrorMsg = null
            onUploadQrImage(
                selectedScopeId,
                uri,
                selectedSetting?.mmQrImageUrl,
                selectedSetting?.mmQrStoragePath
            )
        }
    }

    // Built-in Camera capture via FileProvider
    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingCameraUri
        if (success && capturedUri != null) {
            cameraErrorMsg = null
            onUploadQrImage(
                selectedScopeId,
                capturedUri,
                selectedSetting?.mmQrImageUrl,
                selectedSetting?.mmQrStoragePath
            )
        }
        pendingCameraUri = null
    }

    val launchCameraCapture = {
        runCatching {
            val uri = MmQrImageStorage.createCameraCaptureUri(context)
            pendingCameraUri = uri
            cameraCaptureLauncher.launch(uri)
        }.onFailure { err ->
            cameraErrorMsg = err.localizedMessage ?: "Camera unavailable on this device"
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            cameraErrorMsg = s.cameraPermissionDesc
        }
    }

    BackHandler(enabled = !isBusy) {
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(s.mmQrSettingsTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = business.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("mmqr_settings_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = s.cancel
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Permission warning if user is not Owner / authorized payment manager
                if (!canManagePaymentSettings) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mmqr_settings_readonly_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = s.ownerOnlyNotice,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                // Branch Scope Selector (supports different MM QR images per business/branch)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = s.mmQrBranchScopeLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val defaultConfigured = paymentSettings.any { it.branchId == "default" && it.isUsable }
                        FilterChip(
                            selected = selectedScopeId == "default",
                            onClick = { selectedScopeId = "default" },
                            label = { Text(s.mmQrDefaultBranchScope) },
                            leadingIcon = if (defaultConfigured) {
                                {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldOk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("mmqr_scope_default")
                        )
                        branches.forEach { branch ->
                            val branchConfigured = paymentSettings.any { it.branchId == branch.id && it.isUsable }
                            FilterChip(
                                selected = selectedScopeId == branch.id,
                                onClick = { selectedScopeId = branch.id },
                                label = { Text(branch.name) },
                                leadingIcon = if (branchConfigured) {
                                    {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = EmeraldOk,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.testTag("mmqr_scope_${branch.id}")
                            )
                        }
                    }
                }

                // Upload Progress Indicator
                if (uploadProgress != null) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = s.mmQrUploadingMsg,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${(uploadProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { uploadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Camera / validation error banner
                if (!cameraErrorMsg.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = cameraErrorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Merchant MM QR Preview Card
                Card(
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isConfigured) EmeraldOk.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.QrCode2,
                                    contentDescription = null,
                                    tint = if (isConfigured) EmeraldOk else AmberLow
                                )
                                Text(
                                    text = if (isConfigured) s.mmQrConfiguredBadge else s.mmQrNotSetBadge,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isConfigured) EmeraldOk else AmberLow
                                )
                            }
                            val updatedAt = selectedSetting?.updatedAt
                            if (isConfigured && updatedAt != null) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = formatTimestamp(updatedAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val backendLabel = when (selectedSetting.mmQrStorageBackend) {
                                        com.example.data.QrStorageBackend.FIREBASE_STORAGE.name -> "Firebase Storage"
                                        com.example.data.QrStorageBackend.FIRESTORE_VAULT.name -> "Cloud Firestore Sync"
                                        com.example.data.QrStorageBackend.LOCAL_PREVIEW.name -> "Local Preview"
                                        else -> "Cloud Sync"
                                    }
                                    Text(
                                        text = backendLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MmQrNeonBlue
                                    )
                                }
                            }
                        }

                        // Pure white preview container preserving original aspect ratio
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 300.dp)
                                .aspectRatio(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                MerchantQrImage(
                                    qrImageUrl = selectedSetting?.takeIf { it.isUsable }?.mmQrImageUrl,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("mmqr_settings_preview_image")
                                )
                            }
                        }

                        // Upload / Capture / Replace / Remove Controls
                        if (canManagePaymentSettings) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MmQrNeonBlue),
                                    contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("mmqr_upload_gallery_btn")
                                ) {
                                    Icon(
                                        Icons.Default.PhotoLibrary,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isConfigured) s.mmQrReplaceBtn else s.mmQrUploadGalleryBtn,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.CAMERA
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            launchCameraCapture()
                                        } else {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("mmqr_capture_camera_btn")
                                ) {
                                    Icon(
                                        Icons.Default.CameraAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = s.mmQrCaptureCameraBtn,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }

                            if (isConfigured) {
                                OutlinedButton(
                                    onClick = { showRemoveConfirm = true },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, CrimsonOut.copy(alpha = 0.6f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonOut),
                                    contentPadding = PaddingValues(vertical = 12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("mmqr_remove_btn")
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.mmQrRemoveBtn, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Clear info card explaining PNG/JPEG/WebP <= 5MB & manual verification
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = s.mmQrStaticManualNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "PNG, JPEG • Max 5 MB • Original uncropped QR preserved",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Start
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showRemoveConfirm = false },
            title = { Text(s.mmQrRemoveBtn, fontWeight = FontWeight.Bold) },
            text = { Text(s.mmQrRemoveConfirmMsg) },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveConfirm = false
                        onRemoveQrImage(
                            selectedScopeId,
                            selectedSetting?.mmQrImageUrl,
                            selectedSetting?.mmQrStoragePath
                        )
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonOut),
                    modifier = Modifier.testTag("mmqr_remove_confirm_btn")
                ) {
                    Text(s.mmQrRemoveBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }, enabled = !isBusy) {
                    Text(s.cancel)
                }
            }
        )
    }
}
