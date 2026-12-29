package com.example.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.i18n.LocalPosStrings
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

enum class ScannerMode {
    POS_CART,
    CATALOG_LOOKUP,
    FILL_PRODUCT_BARCODE,
    PAIRING_QR
}

@Composable
fun BarcodeScannerScreen(
    mode: ScannerMode,
    cartItemCount: Int,
    lastScanFeedback: String?,
    onBarcodeScanned: (String) -> Unit,
    onClose: () -> Unit
) {
    val strings = LocalPosStrings.current
    val context = LocalContext.current

    BackHandler(onBack = onClose)

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var cameraErrorMsg by remember { mutableStateOf<String?>(null) }
    var manualBarcode by remember { mutableStateOf("") }
    var lastScannedCode by remember { mutableStateOf("") }
    var lastScanTimestampMs by remember { mutableLongStateOf(0L) }

    fun emitBarcodeWithDebounce(rawCode: String, forceImmediate: Boolean = false) {
        val code = rawCode.trim()
        if (code.isBlank()) return
        val now = System.currentTimeMillis()
        // Allow repeated scanning of the same barcode every 1.4 seconds
        if (!forceImmediate && code == lastScannedCode && (now - lastScanTimestampMs) < 1400L) {
            return
        }
        lastScannedCode = code
        lastScanTimestampMs = now
        onBarcodeScanned(code)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeep)
    ) {
        if (hasCameraPermission) {
            CameraMlKitPreview(
                onCameraReady = { cam ->
                    cameraErrorMsg = null
                    boundCamera = cam
                    cam.cameraControl.enableTorch(torchEnabled)
                },
                onCameraError = { err ->
                    cameraErrorMsg = err
                },
                onCodeDetected = { code -> emitBarcodeWithDebounce(code, forceImmediate = false) },
                modifier = Modifier.fillMaxSize()
            )

            // Gold Targeting Reticle Overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frameW = (size.width * 0.76f).coerceAtMost(420.dp.toPx())
                val frameH = (frameW * 0.56f).coerceAtLeast(180.dp.toPx())
                val left = (size.width - frameW) / 2f
                val top = (size.height - frameH) / 2.6f

                drawRoundRect(
                    color = GoldBright,
                    topLeft = Offset(left, top),
                    size = Size(frameW, frameH),
                    cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                    style = Stroke(width = 3.dp.toPx())
                )
                drawLine(
                    color = GoldPrimary.copy(alpha = 0.85f),
                    start = Offset(left + 16.dp.toPx(), top + frameH / 2f),
                    end = Offset(left + frameW - 16.dp.toPx(), top + frameH / 2f),
                    strokeWidth = 2.dp.toPx()
                )
            }

            if (cameraErrorMsg != null) {
                Surface(
                    color = NavyDeep.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = GoldBright
                        )
                        Text(
                            text = strings.cameraUnavailableMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrispWhite
                        )
                    }
                }
            }
        } else {
            // Permission Request Card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = strings.cameraPermissionTitle,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = strings.cameraPermissionTitle,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = strings.cameraPermissionDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("grant_camera_permission_btn")
                        ) {
                            Text(strings.grantCameraPermission)
                        }
                    }
                }
            }
        }

        // Top Bar Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = NavyDeep.copy(alpha = 0.78f),
                shape = CircleShape
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("scanner_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.cancel,
                        tint = CrispWhite
                    )
                }
            }

            Surface(
                color = NavyDeep.copy(alpha = 0.78f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        tint = GoldBright,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (mode == ScannerMode.PAIRING_QR) "Scan Pairing QR • ချိတ်ဆက်ရန် QR" else strings.scannerTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = CrispWhite
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == ScannerMode.POS_CART && cartItemCount > 0) {
                    Surface(
                        color = GoldBright,
                        shape = RoundedCornerShape(999.dp),
                        onClick = onClose
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ShoppingCart,
                                contentDescription = strings.cartTitle,
                                tint = NavyDeep,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "$cartItemCount",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = NavyDeep
                            )
                        }
                    }
                }
                if (hasCameraPermission && boundCamera != null) {
                    Surface(
                        color = NavyDeep.copy(alpha = 0.78f),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = {
                                torchEnabled = !torchEnabled
                                boundCamera?.cameraControl?.enableTorch(torchEnabled)
                            },
                            modifier = Modifier.testTag("scanner_torch_btn")
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = "Toggle Flashlight",
                                tint = if (torchEnabled) GoldBright else CrispWhite
                            )
                        }
                    }
                }
            }
        }

        // Bottom Controls Sheet (Live feedback + Manual barcode entry + Demo Coca-Cola barcode shortcut)
        Surface(
            color = NavyDeep.copy(alpha = 0.94f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.35f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (mode == ScannerMode.PAIRING_QR) {
                        lastScanFeedback ?: "Point camera at Owner POS Pairing QR Code"
                    } else {
                        lastScanFeedback ?: strings.continuousScanActive
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (lastScanFeedback != null) GoldBright else CrispWhite.copy(alpha = 0.85f)
                )
                Text(
                    text = if (mode == ScannerMode.PAIRING_QR) {
                        "Owner POS Settings > Dual Tablet POS မှ QR ကုဒ် သို့မဟုတ် ၆ လုံးကုဒ်ကို စကန်ဖတ်ပါ"
                    } else {
                        strings.scannerSubtitle
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = CrispWhite.copy(alpha = 0.65f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualBarcode,
                        onValueChange = { manualBarcode = it },
                        label = {
                            Text(
                                if (mode == ScannerMode.PAIRING_QR) "6-Char Pairing Code" else strings.manualBarcodeLabel
                            )
                        },
                        placeholder = {
                            Text(
                                if (mode == ScannerMode.PAIRING_QR) "e.g. K7M9P2" else strings.manualBarcodeHint
                            )
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = GoldBright,
                            unfocusedBorderColor = CrispWhite.copy(alpha = 0.35f),
                            focusedTextColor = CrispWhite,
                            unfocusedTextColor = CrispWhite,
                            focusedLabelColor = GoldBright,
                            unfocusedLabelColor = CrispWhite.copy(alpha = 0.7f),
                            cursorColor = GoldBright
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("scanner_manual_input")
                    )
                    Button(
                        onClick = {
                            if (manualBarcode.isNotBlank()) {
                                emitBarcodeWithDebounce(manualBarcode, forceImmediate = true)
                                manualBarcode = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldBright,
                            contentColor = NavyDeep
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("scanner_manual_lookup_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = strings.lookupBarcodeBtn
                        )
                    }
                }

                if (mode != ScannerMode.PAIRING_QR) {
                    // Helpful 1-tap Demo Barcode shortcut for rapid testing
                    FilledTonalButton(
                        onClick = { emitBarcodeWithDebounce("5449000000996", forceImmediate = true) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White.copy(alpha = 0.1f),
                            contentColor = GoldBright
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scanner_demo_coke_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.quickTestCokeScan, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraMlKitPreview(
    onCameraReady: (Camera) -> Unit,
    onCameraError: (String) -> Unit,
    onCodeDetected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val cameraProviderRef = remember { AtomicReference<ProcessCameraProvider?>(null) }

    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_QR_CODE
            )
            .build()
        BarcodeScanning.getClient(options)
    }

    // Properly unbind camera use cases and close ML Kit client on dispose
    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraProviderRef.getAndSet(null)?.unbindAll()
            } catch (e: Exception) {
                Log.w("BarcodeScanner", "Error unbinding CameraProvider: ${e.message}")
            }
            try {
                barcodeScanner.close()
            } catch (_: Exception) {
            }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener(
                {
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        cameraProviderRef.set(cameraProvider)
                        val preview = Preview.Builder().build().apply {
                            surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()

                        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (mediaImage != null) {
                                val inputImage = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees
                                )
                                barcodeScanner.process(inputImage)
                                    .addOnSuccessListener { barcodes ->
                                        val firstRaw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                        if (!firstRaw.isNullOrBlank()) {
                                            ContextCompat.getMainExecutor(ctx).execute {
                                                onCodeDetected(firstRaw)
                                            }
                                        }
                                    }
                                    .addOnCompleteListener {
                                        imageProxy.close()
                                    }
                            } else {
                                imageProxy.close()
                            }
                        }

                        cameraProvider.unbindAll()
                        val camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                        onCameraReady(camera)
                    } catch (e: Exception) {
                        Log.w("BarcodeScanner", "CameraX bind unavailable on device/emulator: ${e.message}")
                        onCameraError(e.localizedMessage ?: "Camera unavailable")
                    }
                },
                ContextCompat.getMainExecutor(ctx)
            )
            previewView
        }
    )
}
