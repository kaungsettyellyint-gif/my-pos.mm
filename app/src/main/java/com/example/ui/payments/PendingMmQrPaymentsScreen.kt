package com.example.ui.payments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Business
import com.example.data.PaymentTransaction
import com.example.data.PaymentTransactionStatus
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatMmk
import com.example.i18n.formatTimestamp
import com.example.sync.FirebaseConnectionState
import com.example.ui.theme.AmberLow
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MmQrNeonBlue
import kotlinx.coroutines.delay

private enum class PendingFilterTab { PENDING, WAITING_SYNC, ALL, COMPLETED, CANCELLED, EXPIRED, REFUNDED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingMmQrPaymentsScreen(
    business: Business,
    transactions: List<PaymentTransaction>,
    canConfirmPayment: Boolean,
    isBusy: Boolean,
    isOnline: Boolean = true,
    isSyncing: Boolean = false,
    firebaseConnectionState: FirebaseConnectionState = FirebaseConnectionState.FIREBASE_CONNECTED,
    confirmingTransactionId: String? = null,
    onOpenQrDisplay: (PaymentTransaction) -> Unit,
    onConfirmPayment: (PaymentTransaction) -> Unit,
    onCancelPayment: (PaymentTransaction) -> Unit,
    onSyncOffline: () -> Unit,
    onReconnectFirebase: () -> Unit = onSyncOffline,
    onBack: () -> Unit
) {
    val s = LocalPosStrings.current
    var selectedTab by remember { mutableStateOf(PendingFilterTab.PENDING) }
    var txToConfirm by remember { mutableStateOf<PaymentTransaction?>(null) }
    var txToCancel by remember { mutableStateOf<PaymentTransaction?>(null) }

    // Tick every 5 seconds to keep pending durations live
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(5000L)
        }
    }

    val mmQrTxs = remember(transactions) {
        transactions.filter { it.parsedPaymentMethod.isMmQr }
    }
    val pendingCount = mmQrTxs.count { it.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION }
    val waitingSyncTxs = remember(mmQrTxs) {
        mmQrTxs.filter { it.isWaitingForConfirmationSync }
    }
    val waitingSyncCount = waitingSyncTxs.size
    val waitingSyncTotalMmk = remember(waitingSyncTxs) { waitingSyncTxs.sumOf { it.amountMMK } }
    val offlineCount = mmQrTxs.count { it.isLocalOfflinePending }

    val filtered = remember(mmQrTxs, selectedTab) {
        when (selectedTab) {
            PendingFilterTab.PENDING -> mmQrTxs.filter {
                it.parsedStatus == PaymentTransactionStatus.PENDING_CONFIRMATION
            }
            PendingFilterTab.WAITING_SYNC -> mmQrTxs.filter { it.isWaitingForConfirmationSync }
            PendingFilterTab.ALL -> mmQrTxs
            PendingFilterTab.COMPLETED -> mmQrTxs.filter { it.parsedStatus == PaymentTransactionStatus.COMPLETED }
            PendingFilterTab.CANCELLED -> mmQrTxs.filter { it.parsedStatus == PaymentTransactionStatus.CANCELLED }
            PendingFilterTab.EXPIRED -> mmQrTxs.filter { it.parsedStatus == PaymentTransactionStatus.EXPIRED }
            PendingFilterTab.REFUNDED -> mmQrTxs.filter { it.parsedStatus == PaymentTransactionStatus.REFUNDED }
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
                        Text(s.pendingMmQrTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${business.name} • $pendingCount ${s.statusPendingConfirmation}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("pending_mmqr_back_btn")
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
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
            ) {
                // Real-time connection status banner: strictly distinguishes Internet Unavailable vs Firebase Disconnected
                if (!isOnline) {
                    Surface(
                        color = AmberLow.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AmberLow.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("pending_internet_offline_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.WifiOff,
                                contentDescription = s.offlineStatusBadge,
                                tint = AmberLow,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = s.internetUnavailableBanner,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else if (firebaseConnectionState == FirebaseConnectionState.FIREBASE_DISCONNECTED) {
                    Surface(
                        color = CrimsonOut.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, CrimsonOut.copy(alpha = 0.50f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("pending_firebase_disconnected_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = CrimsonOut,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = s.firebaseDisconnectedBanner,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CrimsonOut
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onReconnectFirebase,
                                enabled = !isBusy && !isSyncing,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("pending_mmqr_reconnect_firebase_btn")
                            ) {
                                Text(s.firebaseReconnectBtn, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // Dedicated "Waiting for Sync" section for locally confirmed offline payments
                if (waitingSyncCount > 0) {
                    val hasFailedSync = waitingSyncTxs.any { it.parsedStatus == PaymentTransactionStatus.SYNC_FAILED }
                    Surface(
                        color = if (hasFailedSync) {
                            CrimsonOut.copy(alpha = 0.10f)
                        } else {
                            MmQrNeonBlue.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (hasFailedSync) CrimsonOut.copy(alpha = 0.55f) else MmQrNeonBlue.copy(alpha = 0.45f)
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("waiting_for_sync_section_banner")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        if (hasFailedSync) Icons.Default.ErrorOutline else Icons.Default.CloudSync,
                                        contentDescription = null,
                                        tint = if (hasFailedSync) CrimsonOut else MmQrNeonBlue
                                    )
                                    Column {
                                        Text(
                                            text = "${s.waitingForSyncSectionTitle} ($waitingSyncCount) • ${formatMmk(waitingSyncTotalMmk)}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (hasFailedSync) CrimsonOut else MmQrNeonBlue
                                        )
                                        Text(
                                            text = if (isSyncing) s.syncingInProgressLabel else s.waitingForSyncDisclaimer,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = onSyncOffline,
                                    enabled = !isBusy && !isSyncing,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("pending_mmqr_retry_sync_btn")
                                ) {
                                    if (isSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.retrySyncBtn, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            if (!isOnline) {
                                Text(
                                    text = "${s.offlineStatusBadge} — ${s.mmQrOfflineSavedBanner}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberLow,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                } else if (offlineCount > 0) {
                    // Offline queued pending payment banner (not yet owner-confirmed)
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "$offlineCount ${s.mmQrOfflineQueuedBadge}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Button(
                                onClick = onSyncOffline,
                                enabled = !isBusy && !isSyncing,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("pending_mmqr_sync_btn")
                            ) {
                                Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.pendingMmQrSyncOfflineBtn, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // Filter Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.PENDING,
                        onClick = { selectedTab = PendingFilterTab.PENDING },
                        label = { Text("${s.statusPendingConfirmation} ($pendingCount)") },
                        modifier = Modifier.testTag("pending_tab_pending")
                    )
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.WAITING_SYNC,
                        onClick = { selectedTab = PendingFilterTab.WAITING_SYNC },
                        label = { Text("${s.waitingForSyncSectionTitle} ($waitingSyncCount)") },
                        modifier = Modifier.testTag("pending_tab_waiting_sync")
                    )
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.ALL,
                        onClick = { selectedTab = PendingFilterTab.ALL },
                        label = { Text("${s.allFilter} (${mmQrTxs.size})") },
                        modifier = Modifier.testTag("pending_tab_all")
                    )
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.COMPLETED,
                        onClick = { selectedTab = PendingFilterTab.COMPLETED },
                        label = { Text(s.statusCompleted) }
                    )
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.CANCELLED,
                        onClick = { selectedTab = PendingFilterTab.CANCELLED },
                        label = { Text(s.statusCancelled) }
                    )
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.EXPIRED,
                        onClick = { selectedTab = PendingFilterTab.EXPIRED },
                        label = { Text(s.statusExpired) }
                    )
                    FilterChip(
                        selected = selectedTab == PendingFilterTab.REFUNDED,
                        onClick = { selectedTab = PendingFilterTab.REFUNDED },
                        label = { Text(s.statusRefunded) }
                    )
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.QrCode2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = s.pendingMmQrEmpty,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filtered, key = { it.id }) { tx ->
                            PendingMmQrTransactionCard(
                                businessName = business.name,
                                tx = tx,
                                nowMillis = nowMillis,
                                canConfirmPayment = canConfirmPayment,
                                isBusy = isBusy,
                                isConfirmingThis = confirmingTransactionId == tx.id,
                                isSyncing = isSyncing,
                                onOpenQr = { onOpenQrDisplay(tx) },
                                onConfirmTap = { txToConfirm = tx },
                                onCancelTap = { txToCancel = tx },
                                onRetrySync = onSyncOffline
                            )
                        }
                    }
                }
            }
        }
    }

    // Exact Burmese Owner Confirmation Dialog
    txToConfirm?.let { tx ->
        AlertDialog(
            onDismissRequest = { if (!isBusy) txToConfirm = null },
            icon = {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = EmeraldOk)
            },
            title = { Text(s.mmQrConfirmDialogTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = s.mmQrConfirmDialogMessage,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${formatMmk(tx.amountMMK)} • ${tx.branchName.ifBlank { "Main Branch" }} • ${tx.createdByName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = tx
                        txToConfirm = null
                        onConfirmPayment(target)
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk),
                    modifier = Modifier.testTag("pending_confirm_dialog_yes")
                ) {
                    Text(s.confirm, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { txToConfirm = null }, enabled = !isBusy) {
                    Text(s.cancel)
                }
            }
        )
    }

    // Cancel Confirmation Dialog
    txToCancel?.let { tx ->
        AlertDialog(
            onDismissRequest = { if (!isBusy) txToCancel = null },
            title = { Text(s.pendingMmQrCancelBtn, fontWeight = FontWeight.Bold) },
            text = { Text("${formatMmk(tx.amountMMK)} • #${tx.id.takeLast(10)}") },
            confirmButton = {
                Button(
                    onClick = {
                        val target = tx
                        txToCancel = null
                        onCancelPayment(target)
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonOut),
                    modifier = Modifier.testTag("pending_cancel_dialog_yes")
                ) {
                    Text(s.pendingMmQrCancelBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { txToCancel = null }, enabled = !isBusy) {
                    Text(s.cancel)
                }
            }
        )
    }
}

@Composable
private fun PendingMmQrTransactionCard(
    businessName: String,
    tx: PaymentTransaction,
    nowMillis: Long,
    canConfirmPayment: Boolean,
    isBusy: Boolean,
    isConfirmingThis: Boolean,
    isSyncing: Boolean,
    onOpenQr: () -> Unit,
    onConfirmTap: () -> Unit,
    onCancelTap: () -> Unit,
    onRetrySync: () -> Unit
) {
    val s = LocalPosStrings.current
    val status = tx.parsedStatus
    val statusColor = when (status) {
        PaymentTransactionStatus.PENDING_CONFIRMATION -> AmberLow
        PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC -> MmQrNeonBlue
        PaymentTransactionStatus.SYNC_FAILED -> CrimsonOut
        PaymentTransactionStatus.COMPLETED -> EmeraldOk
        PaymentTransactionStatus.CANCELLED -> CrimsonOut
        PaymentTransactionStatus.EXPIRED -> MaterialTheme.colorScheme.outline
        PaymentTransactionStatus.REFUNDED -> MaterialTheme.colorScheme.tertiary
    }
    val statusLabel = when (status) {
        PaymentTransactionStatus.PENDING_CONFIRMATION -> s.statusPendingConfirmation
        PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC -> s.statusLocalConfirmationPendingSync
        PaymentTransactionStatus.SYNC_FAILED -> s.statusSyncFailed
        PaymentTransactionStatus.COMPLETED -> s.statusCompleted
        PaymentTransactionStatus.CANCELLED -> s.statusCancelled
        PaymentTransactionStatus.EXPIRED -> s.statusExpired
        PaymentTransactionStatus.REFUNDED -> s.statusRefunded
    }
    val createdMs = tx.createdAt?.toDate()?.time ?: nowMillis
    val elapsedSecs = ((nowMillis - createdMs) / 1000L).coerceAtLeast(0L)

    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (status == PaymentTransactionStatus.PENDING_CONFIRMATION) 1.5.dp else 1.dp,
            color = statusColor.copy(alpha = 0.45f)
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_tx_card_${tx.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Amount + Status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatMmk(tx.amountMMK),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$businessName • ${tx.branchName.ifBlank { "Main Branch" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = statusColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (tx.isLocalOfflinePending) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = AmberLow.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = s.mmQrOfflineQueuedBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AmberLow,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            // Metadata Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${s.cashierLabel}: ${tx.createdByName} • #${tx.id.takeLast(8)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (status == PaymentTransactionStatus.PENDING_CONFIRMATION) {
                            "${s.pendingDurationLabel} ${formatElapsedDuration(elapsedSecs)}"
                        } else {
                            formatTimestamp(tx.createdAt)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Cart Details
            HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tx.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${item.productName} × ${item.quantity}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatMmk(item.lineTotalMmk),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (!tx.receiptNumber.isNullOrBlank()) {
                    Text(
                        text = "${s.receiptNumberLabel}: ${tx.receiptNumber} (${tx.confirmedByName.orEmpty()})",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldOk,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Action Buttons for PENDING_CONFIRMATION
            if (status == PaymentTransactionStatus.PENDING_CONFIRMATION) {
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenQr,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pending_open_qr_${tx.id}")
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.pendingMmQrOpenQrBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = onCancelTap,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CrimsonOut.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonOut),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pending_cancel_${tx.id}")
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.pendingMmQrCancelBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                if (canConfirmPayment) {
                    Button(
                        onClick = onConfirmTap,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldOk,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pending_confirm_${tx.id}")
                    ) {
                        if (isConfirmingThis) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = s.mmQrConfirmReceivedBtn,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AmberLow.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, AmberLow.copy(alpha = 0.40f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pending_owner_only_notice_${tx.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = AmberLow,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = s.mmQrOwnerOnlyConfirmNote,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Local confirmation waiting for sync / failed sync panel with Retry Sync
            if (status == PaymentTransactionStatus.LOCAL_CONFIRMATION_PENDING_SYNC ||
                status == PaymentTransactionStatus.SYNC_FAILED
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (status == PaymentTransactionStatus.SYNC_FAILED) {
                                tx.localSyncError?.takeIf { it.isNotBlank() } ?: s.syncFailedBanner
                            } else {
                                s.waitingForSyncDisclaimer
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (status == PaymentTransactionStatus.SYNC_FAILED) CrimsonOut else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onRetrySync,
                            enabled = !isBusy && !isSyncing,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pending_retry_sync_${tx.id}")
                        ) {
                            Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isSyncing) s.syncingInProgressLabel else s.retrySyncBtn,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
