package com.example.ui.payments

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.Business
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatMmk
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MmQrCardNavy
import com.example.ui.theme.MmQrCyanGlow
import com.example.ui.theme.MmQrDeepNavy
import com.example.ui.theme.MmQrElectricBlue
import com.example.ui.theme.MmQrGlassBorder
import com.example.ui.theme.MmQrGlassSurface
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MmQrMidNavy
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MmQrTextPrimary
import com.example.ui.theme.MmQrTextSecondary
import kotlinx.coroutines.delay

@Composable
fun MmQrPaymentScreen(
    business: Business,
    transaction: PaymentTransaction,
    qrImageUrl: String?,
    canConfirmPayment: Boolean,
    isBusy: Boolean,
    isOnline: Boolean = true,
    isSyncing: Boolean = false,
    onConfirmPayment: (PaymentTransaction) -> Unit,
    onCancelPayment: (PaymentTransaction) -> Unit,
    onRetrySync: () -> Unit = {},
    onReturnToCheckout: () -> Unit
) {
    val s = LocalPosStrings.current
    var showEnlargedQr by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    // Live pending duration counter
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(transaction.id, transaction.status) {
        while (transaction.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val createdMillis = transaction.createdAt?.toDate()?.time ?: nowMillis
    val elapsedSeconds = ((nowMillis - createdMillis) / 1000L).coerceAtLeast(0L)
    val elapsedText = formatElapsedDuration(elapsedSeconds)

    // Subtle futuristic animated cyan/electric-blue pulse
    val infiniteTransition = rememberInfiniteTransition(label = "mmqr_glow")
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    BackHandler(enabled = !isBusy) {
        onReturnToCheckout()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(MmQrDeepNavy, MmQrMidNavy, MmQrDeepNavy)
                )
            )
    ) {
        // Futuristic ambient radial glow & subtle tech grid
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Top-right electric cyan halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MmQrCyanGlow.copy(alpha = 0.22f * glowPulse),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.85f, h * 0.14f),
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.85f, h * 0.14f)
            )
            // Bottom-left neon blue halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MmQrNeonBlue.copy(alpha = 0.28f * glowPulse),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.15f, h * 0.82f),
                    radius = w * 0.7f
                ),
                radius = w * 0.7f,
                center = Offset(w * 0.15f, h * 0.82f)
            )
            // Subtle futuristic geometric grid lines
            val step = 56.dp.toPx()
            val gridColor = MmQrLightCyan.copy(alpha = 0.045f)
            var x = 0f
            while (x < w) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < h) {
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val isWide = maxWidth >= 720.dp

            Column(modifier = Modifier.fillMaxSize()) {
                // --- TOP BAR ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onReturnToCheckout,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("mmqr_top_back_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = s.mmQrReturnCheckoutBtn,
                                tint = MmQrTextPrimary
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MmQrNeonBlue.copy(alpha = 0.35f),
                                    border = BorderStroke(1.dp, MmQrLightCyan.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = s.appName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MmQrLightCyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = s.mmQrHeaderSubtitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MmQrTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${business.name} • ${transaction.branchName.ifBlank { "Main Branch" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MmQrTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Live pending / offline / waiting-for-sync badge
                    val showOfflineBadge = !isOnline || transaction.isLocalOfflinePending || transaction.isWaitingForConfirmationSync
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = when {
                            transaction.parsedStatus == PaymentTransactionStatus.SYNC_FAILED -> Color(0x33EF4444)
                            showOfflineBadge -> Color(0x33F59E0B)
                            else -> MmQrCyanGlow.copy(alpha = 0.2f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                transaction.parsedStatus == PaymentTransactionStatus.SYNC_FAILED -> CrimsonOut
                                showOfflineBadge -> Color(0xFFF59E0B)
                                else -> MmQrLightCyan
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                when {
                                    transaction.parsedStatus == PaymentTransactionStatus.SYNC_FAILED -> Icons.Default.ErrorOutline
                                    showOfflineBadge -> Icons.Default.CloudOff
                                    else -> Icons.Default.Schedule
                                },
                                contentDescription = null,
                                tint = when {
                                    transaction.parsedStatus == PaymentTransactionStatus.SYNC_FAILED -> Color(0xFFFCA5A5)
                                    showOfflineBadge -> Color(0xFFFBBF24)
                                    else -> MmQrLightCyan
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = when {
                                    transaction.parsedStatus == PaymentTransactionStatus.SYNC_FAILED -> s.statusSyncFailed
                                    transaction.parsedStatus == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC -> s.waitingForSyncSectionTitle
                                    !isOnline -> s.offlineStatusBadge
                                    transaction.isLocalOfflinePending -> s.mmQrOfflineQueuedBadge
                                    else -> elapsedText
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MmQrTextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // --- MAIN CONTENT (RESPONSIVE PHONE VS TABLET) ---
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Crisp Pure-White Merchant QR Display
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            MerchantQrShowcaseCard(
                                qrImageUrl = qrImageUrl,
                                glowPulse = glowPulse,
                                onEnlarge = { showEnlargedQr = true }
                            )
                        }
                        // Right: Amount, Instructions & Manual Owner Verification Controls
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            PaymentAmountAndDetailsGlassCard(
                                transaction = transaction,
                                elapsedText = elapsedText
                            )
                            MmQrActionControlsPanel(
                                transaction = transaction,
                                canConfirmPayment = canConfirmPayment,
                                isBusy = isBusy,
                                isSyncing = isSyncing,
                                onEnlarge = { showEnlargedQr = true },
                                onConfirmTap = { showConfirmDialog = true },
                                onCancelTap = { showCancelDialog = true },
                                onRetrySync = onRetrySync,
                                onReturnToCheckout = onReturnToCheckout
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        PaymentAmountAndDetailsGlassCard(
                            transaction = transaction,
                            elapsedText = elapsedText,
                            modifier = Modifier.widthIn(max = 520.dp)
                        )
                        MerchantQrShowcaseCard(
                            qrImageUrl = qrImageUrl,
                            glowPulse = glowPulse,
                            onEnlarge = { showEnlargedQr = true },
                            modifier = Modifier.widthIn(max = 380.dp)
                        )
                        MmQrActionControlsPanel(
                            transaction = transaction,
                            canConfirmPayment = canConfirmPayment,
                            isBusy = isBusy,
                            isSyncing = isSyncing,
                            onEnlarge = { showEnlargedQr = true },
                            onConfirmTap = { showConfirmDialog = true },
                            onCancelTap = { showCancelDialog = true },
                            onRetrySync = onRetrySync,
                            onReturnToCheckout = onReturnToCheckout,
                            modifier = Modifier.widthIn(max = 520.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    // --- FULL-SCREEN ENLARGED QR DIALOG ---
    if (showEnlargedQr) {
        Dialog(
            onDismissRequest = { showEnlargedQr = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MmQrDeepNavy.copy(alpha = 0.96f))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = business.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MmQrTextPrimary
                            )
                            Text(
                                text = formatMmk(transaction.amountMMK),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MmQrLightCyan
                            )
                        }
                        IconButton(
                            onClick = { showEnlargedQr = false },
                            modifier = Modifier.testTag("mmqr_enlarge_close_btn")
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = s.done,
                                tint = MmQrTextPrimary
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.White,
                        shadowElevation = 16.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .aspectRatio(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MerchantQrImage(
                                qrImageUrl = qrImageUrl,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = s.mmQrScanInstruction,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MmQrTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    // --- OWNER / MANAGER MANUAL PAYMENT CONFIRMATION DIALOG (EXACT BURMESE PROMPT) ---
    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showConfirmDialog = false },
            icon = {
                Icon(
                    Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = EmeraldOk,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = s.mmQrConfirmDialogTitle,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = s.mmQrConfirmDialogMessage,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${business.name} • ${transaction.branchName.ifBlank { "Main Branch" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMmk(transaction.amountMMK),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${transaction.itemCount} ${s.itemsUnit} • ID: ${transaction.id.takeLast(10)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        onConfirmPayment(transaction)
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk),
                    modifier = Modifier.testTag("mmqr_confirm_dialog_yes")
                ) {
                    Text(s.confirm, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmDialog = false },
                    enabled = !isBusy
                ) {
                    Text(s.cancel)
                }
            }
        )
    }

    // --- CANCEL PENDING PAYMENT DIALOG ---
    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showCancelDialog = false },
            title = { Text(s.pendingMmQrCancelBtn, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "${formatMmk(transaction.amountMMK)} — ${s.mmQrPendingBadge}",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelDialog = false
                        onCancelPayment(transaction)
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonOut),
                    modifier = Modifier.testTag("mmqr_cancel_dialog_confirm")
                ) {
                    Text(s.pendingMmQrCancelBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCancelDialog = false },
                    enabled = !isBusy
                ) {
                    Text(s.cancel)
                }
            }
        )
    }
}

@Composable
private fun PaymentAmountAndDetailsGlassCard(
    transaction: PaymentTransaction,
    elapsedText: String,
    modifier: Modifier = Modifier
) {
    val s = LocalPosStrings.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MmQrGlassSurface,
        border = BorderStroke(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                listOf(MmQrLightCyan.copy(alpha = 0.75f), MmQrNeonBlue.copy(alpha = 0.35f))
            )
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = when (transaction.parsedStatus) {
                    PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC -> s.statusLocalConfirmationPendingSync
                    PaymentTransactionStatus.SYNC_FAILED -> s.statusSyncFailed
                    PaymentTransactionStatus.COMPLETED -> s.statusCompleted
                    PaymentTransactionStatus.CANCELLED -> s.statusCancelled
                    PaymentTransactionStatus.EXPIRED -> s.statusExpired
                    else -> s.mmQrPendingBadge
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = when (transaction.parsedStatus) {
                    PaymentTransactionStatus.SYNC_FAILED -> Color(0xFFFCA5A5)
                    PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC -> Color(0xFFFBBF24)
                    PaymentTransactionStatus.COMPLETED -> EmeraldOk
                    else -> MmQrLightCyan
                },
                textAlign = TextAlign.Center
            )
            Text(
                text = formatMmk(transaction.amountMMK),
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                fontWeight = FontWeight.ExtraBold,
                color = MmQrTextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("mmqr_total_amount")
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${transaction.itemCount} ${s.itemsUnit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MmQrTextSecondary
                )
                Text("•", color = MmQrLightCyan)
                Text(
                    text = "${s.pendingDurationLabel}: $elapsedText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MmQrTextSecondary
                )
                Text("•", color = MmQrLightCyan)
                Text(
                    text = "#${transaction.id.takeLast(8)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MmQrTextSecondary
                )
            }
        }
    }
}

@Composable
private fun MerchantQrShowcaseCard(
    qrImageUrl: String?,
    glowPulse: Float,
    onEnlarge: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalPosStrings.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MmQrCardNavy.copy(alpha = 0.86f),
        border = BorderStroke(
            width = 2.dp,
            brush = Brush.linearGradient(
                listOf(
                    MmQrLightCyan.copy(alpha = glowPulse),
                    MmQrElectricBlue.copy(alpha = 0.6f),
                    MmQrCyanGlow.copy(alpha = glowPulse)
                )
            )
        ),
        shadowElevation = 18.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Pure white quiet-zone container for guaranteed reliable scanning
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MerchantQrImage(
                        qrImageUrl = qrImageUrl,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("mmqr_merchant_qr_image")
                    )
                }
            }

            // Exact customer scanning instruction
            Text(
                text = s.mmQrScanInstruction,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MmQrTextPrimary,
                textAlign = TextAlign.Center
            )

            OutlinedButton(
                onClick = onEnlarge,
                border = BorderStroke(1.dp, MmQrLightCyan.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MmQrLightCyan),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier = Modifier.testTag("mmqr_enlarge_btn")
            ) {
                Icon(Icons.Default.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(s.mmQrEnlargeBtn, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MmQrActionControlsPanel(
    transaction: PaymentTransaction,
    canConfirmPayment: Boolean,
    isBusy: Boolean,
    isSyncing: Boolean,
    onEnlarge: () -> Unit,
    onConfirmTap: () -> Unit,
    onCancelTap: () -> Unit,
    onRetrySync: () -> Unit,
    onReturnToCheckout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalPosStrings.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Honest static-QR manual verification reminder
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MmQrGlassSurface,
            border = BorderStroke(1.dp, MmQrGlassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MmQrLightCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = s.mmQrStaticManualNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MmQrTextSecondary
                )
            }
        }

        // Local confirmation queued / sync failed banner with manual Retry Sync button
        if (transaction.isWaitingForConfirmationSync) {
            val isFailed = transaction.parsedStatus == PaymentTransactionStatus.SYNC_FAILED
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isFailed) Color(0x33EF4444) else Color(0x280EA5E9),
                border = BorderStroke(
                    1.dp,
                    if (isFailed) CrimsonOut else MmQrLightCyan
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mmqr_waiting_sync_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (isFailed) Icons.Default.ErrorOutline else Icons.Default.CloudSync,
                            contentDescription = null,
                            tint = if (isFailed) Color(0xFFFCA5A5) else MmQrLightCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isFailed) s.statusSyncFailed else s.statusLocalConfirmationPendingSync,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MmQrTextPrimary
                        )
                    }
                    Text(
                        text = transaction.localSyncError?.takeIf { it.isNotBlank() }
                            ?: s.waitingForSyncDisclaimer,
                        style = MaterialTheme.typography.bodySmall,
                        color = MmQrTextSecondary
                    )
                    Button(
                        onClick = onRetrySync,
                        enabled = !isBusy && !isSyncing,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MmQrNeonBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mmqr_retry_sync_btn")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(s.syncingInProgressLabel, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.retrySyncBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Primary Owner/Manager Manual Confirmation Button (NEVER silently disabled when offline)
        if (transaction.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION) {
            if (canConfirmPayment) {
                Button(
                    onClick = onConfirmTap,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldOk,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(vertical = 16.dp, horizontal = 20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mmqr_confirm_received_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s.mmQrConfirmReceivedBtn,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else {
                // Non-authorized Cashier RBAC Notice
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0x28F59E0B),
                    border = BorderStroke(1.dp, Color(0x88F59E0B)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mmqr_owner_only_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0x33F59E0B)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = s.mmQrOwnerOnlyConfirmNote,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MmQrTextPrimary
                        )
                    }
                }
            }
        }

        // Secondary Row: Return to Checkout + Cancel Pending
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onReturnToCheckout,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MmQrGlassBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MmQrTextPrimary),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("mmqr_return_checkout_btn")
            ) {
                Text(
                    text = s.mmQrReturnCheckoutBtn,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (transaction.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION) {
                OutlinedButton(
                    onClick = onCancelTap,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonOut.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                    contentPadding = PaddingValues(vertical = 14.dp, horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mmqr_cancel_btn")
                ) {
                    Text(
                        text = s.pendingMmQrCancelBtn,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun MerchantQrImage(
    qrImageUrl: String?,
    modifier: Modifier = Modifier
) {
    val s = LocalPosStrings.current
    val context = LocalContext.current
    if (qrImageUrl.isNullOrBlank()) {
        Column(
            modifier = modifier
                .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Default.QrCode2,
                contentDescription = null,
                tint = Color(0xFF94A3B8),
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = s.mmQrNotConfiguredMsg,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF475569),
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val coilModel = remember(qrImageUrl) {
        com.example.data.MmQrImageStorage.resolveCoilModel(qrImageUrl)
    }

    SubcomposeAsyncImage(
        model = ImageRequest.Builder(context)
            .data(coilModel)
            .crossfade(true)
            .build(),
        contentDescription = s.mmQrHeaderSubtitle,
        // CRITICAL: Never crop or distort merchant QR image; Fit guarantees 100% scannability
        contentScale = ContentScale.Fit,
        modifier = modifier,
        loading = {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MmQrNeonBlue)
            }
        },
        error = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.QrCode2,
                    contentDescription = null,
                    tint = CrimsonOut,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Unable to load QR image",
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonOut,
                    textAlign = TextAlign.Center
                )
            }
        }
    )
}

fun formatElapsedDuration(totalSeconds: Long): String {
    val secs = totalSeconds.coerceAtLeast(0L)
    val hours = secs / 3600L
    val mins = (secs % 3600L) / 60L
    val remSecs = secs % 60L
    return if (hours > 0L) {
        "${hours}h ${mins}m"
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", mins, remSecs)
    }
}
