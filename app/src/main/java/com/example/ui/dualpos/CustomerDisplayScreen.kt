package com.example.ui.dualpos

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.example.dualpos.AlwaysOnDisplayEffect
import com.example.dualpos.CustomerDisplayStage
import com.example.dualpos.CustomerDisplayState
import com.example.dualpos.CustomerDisplayUiState
import com.example.dualpos.DualPosConnectionDiagnostics
import com.example.dualpos.DualPosConnectionStatus
import com.example.dualpos.findActivity
import com.example.dualpos.rememberBurnInProtectionOffset
import com.example.ui.settings.CustomerDisplayPinUnpinDialog
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.GoldBright
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep

/**
 * Dedicated Customer-Facing Display Tablet UI.
 *
 * SECURITY & PRIVACY GUARANTEES:
 * - Zero owner dashboard, inventory editing, staff management, reports, or checkout buttons.
 * - Driven by [CustomerDisplayStateMachine] across exact stages:
 *   IDLE_WALLPAPER -> CHECKOUT_PREVIEW -> (CASH_PAYMENT | MMQR_PAYMENT) ->
 *   WAITING_FOR_CONFIRMATION -> PAYMENT_COMPLETED -> THANK_YOU -> RETURN_TO_IDLE -> IDLE_WALLPAPER.
 * - Displays the EXACT merchant-uploaded MM QR image untouched (never generates a fake QR).
 * - Keeps screen awake strictly via FLAG_KEEP_SCREEN_ON when Always-On is ON; never traps Back navigation.
 */
@Composable
fun CustomerDisplayScreen(
    uiState: CustomerDisplayUiState,
    onRefreshConnection: () -> Unit,
    onDisconnectLocally: () -> Unit,
    onSwitchToOwnerRole: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var showDisplayMenuDialog by remember { mutableStateOf(false) }
    var showPinUnpinDialog by remember { mutableStateOf(false) }

    AlwaysOnDisplayEffect(
        enabled = uiState.config.alwaysOnEnabled,
        brightnessOverride = uiState.config.screenBrightness
    )

    val burnInOffset = rememberBurnInProtectionOffset(
        enabled = uiState.displayStage == CustomerDisplayStage.IDLE_WALLPAPER ||
            uiState.effectiveDisplayState == CustomerDisplayState.CLOSED_NIGHT
    )

    val storeName = uiState.settings?.storeName?.takeIf { it.isNotBlank() }
        ?: uiState.session?.businessName?.takeIf { it.isNotBlank() }
        ?: uiState.config.pairedBusinessName.ifBlank { "My POS" }
    val branchName = uiState.session?.branchName?.takeIf { it.isNotBlank() }
        ?: uiState.config.pairedBranchName.ifBlank { "Main Branch" }
    val logoUrl = uiState.settings?.logoImageUrl

    // Combine coarse night-mode + granular 8-stage state machine target
    val renderKey = Pair(uiState.displayStage, uiState.effectiveDisplayState == CustomerDisplayState.CLOSED_NIGHT)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyDeep)
            .testTag("customer_display_root")
    ) {
        AnimatedContent(
            targetState = renderKey,
            transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(220)) },
            label = "customerDisplayStageTransition",
            modifier = Modifier.fillMaxSize()
        ) { (stage, isNightClosed) ->
            val safeModifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()

            when (stage) {
                CustomerDisplayStage.IDLE_WALLPAPER,
                CustomerDisplayStage.RETURN_TO_IDLE -> {
                    CustomerIdleWallpaper(
                        storeName = storeName,
                        branchName = branchName,
                        settings = uiState.settings,
                        isNightClosedMode = isNightClosed,
                        burnInOffset = burnInOffset,
                        modifier = safeModifier
                    )
                }

                CustomerDisplayStage.CHECKOUT_PREVIEW -> {
                    CustomerCheckoutPreviewView(
                        storeName = storeName,
                        logoUrl = logoUrl,
                        session = uiState.session,
                        paymentNotice = uiState.paymentNotice,
                        isNoticeError = uiState.isPaymentNoticeError,
                        modifier = safeModifier
                    )
                }

                CustomerDisplayStage.CASH_PAYMENT -> {
                    CustomerCashPaymentView(
                        storeName = storeName,
                        logoUrl = logoUrl,
                        session = uiState.session,
                        modifier = safeModifier
                    )
                }

                CustomerDisplayStage.MMQR_PAYMENT -> {
                    CustomerMmQrPaymentView(
                        storeName = storeName,
                        logoUrl = logoUrl,
                        session = uiState.session,
                        modifier = safeModifier
                    )
                }

                CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> {
                    val isCash = uiState.session?.selectedPaymentMethod.equals("CASH", ignoreCase = true)
                    if (isCash) {
                        CustomerCashPaymentView(
                            storeName = storeName,
                            logoUrl = logoUrl,
                            session = uiState.session,
                            modifier = safeModifier
                        )
                    } else {
                        CustomerMmQrPaymentView(
                            storeName = storeName,
                            logoUrl = logoUrl,
                            session = uiState.session,
                            modifier = safeModifier
                        )
                    }
                }

                CustomerDisplayStage.PAYMENT_COMPLETED,
                CustomerDisplayStage.THANK_YOU -> {
                    val paidAmount = uiState.session?.completedAmountMmk?.takeIf { it > 0L }
                        ?: uiState.session?.grandTotalMmk ?: 0L
                    val receiptNo = uiState.session?.completedReceiptNumber.orEmpty()
                    CustomerThankYouView(
                        storeName = storeName,
                        settings = uiState.settings,
                        paidAmountMmk = paidAmount,
                        receiptNumber = receiptNo,
                        countdownSec = uiState.returnToIdleCountdownSec,
                        isPreviewMode = false,
                        modifier = safeModifier
                    )
                }
            }
        }

        // Floating Cancellation / Failure Notice Pill when returned to Idle Wallpaper
        val showIdleNotice = uiState.paymentNotice != null &&
            (uiState.displayStage == CustomerDisplayStage.IDLE_WALLPAPER ||
                uiState.displayStage == CustomerDisplayStage.RETURN_TO_IDLE)
        if (showIdleNotice) {
            val isError = uiState.isPaymentNoticeError
            val accentColor = if (isError) Color(0xFFFCA5A5) else GoldBright
            val containerBg = if (isError) Color(0xE6451215) else Color(0xE6102344)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = containerBg,
                border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.7f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp)
                    .testTag("customer_idle_payment_notice")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Info,
                        contentDescription = if (isError) "Payment Alert" else "Payment Notice",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = uiState.paymentNotice.orEmpty(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = CrispWhite
                    )
                }
            }
        }

        // Discreet Floating Connection Status + Display Menu Pill (Bottom-End)
        CustomerConnectionStatusPill(
            diagnostics = uiState.connectionDiagnostics,
            onClick = { showDisplayMenuDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }

    if (showDisplayMenuDialog) {
        val diag = uiState.connectionDiagnostics
        AlertDialog(
            onDismissRequest = { showDisplayMenuDialog = false },
            title = {
                Text("Customer Display Status • ချိတ်ဆက်မှုအခြေအနေ")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Store: $storeName ($branchName)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Stage: ${uiState.displayStage.name} • Status: ${diag.status.name}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Internet: ${if (diag.internetAvailable) "Available" else "Offline"} • Firebase: ${diag.firebaseState.name}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = diag.detailMessageEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Session: ${uiState.config.pairedSessionId}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onRefreshConnection()
                                showDisplayMenuDialog = false
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reconnect")
                        }
                        OutlinedButton(
                            onClick = {
                                showDisplayMenuDialog = false
                                showPinUnpinDialog = true
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("customer_open_pin_unpin_btn")
                        ) {
                            Text("Pin / Unpin")
                        }
                    }

                    TextButton(
                        onClick = {
                            showDisplayMenuDialog = false
                            onDisconnectLocally()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unpair This Display", color = CrimsonOut)
                    }
                    TextButton(
                        onClick = {
                            showDisplayMenuDialog = false
                            onSwitchToOwnerRole()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Switch Tablet to Owner POS Mode")
                    }
                    TextButton(
                        onClick = {
                            showDisplayMenuDialog = false
                            activity?.finish()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_menu_exit_app_btn")
                    ) {
                        Text("Exit My POS", color = CrimsonOut)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showDisplayMenuDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showPinUnpinDialog) {
        CustomerDisplayPinUnpinDialog(
            activity = activity,
            hasOwnerPin = uiState.config.hasOwnerPin,
            ownerPinHash = uiState.config.ownerPinHash,
            ownerPinSalt = uiState.config.ownerPinSalt,
            onDismiss = { showPinUnpinDialog = false },
            onExitApp = {
                showPinUnpinDialog = false
                activity?.finish()
            }
        )
    }
}

@Composable
private fun CustomerConnectionStatusPill(
    diagnostics: DualPosConnectionDiagnostics,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bg, tint, icon, label) = when (diagnostics.status) {
        DualPosConnectionStatus.CONNECTED -> Quad(
            Color(0xCC0C2B1E),
            Color(0xFF4ADE80),
            Icons.Rounded.CloudDone,
            "CONNECTED"
        )
        DualPosConnectionStatus.SYNCING -> Quad(
            Color(0xCC0D233D),
            MmQrLightCyan,
            Icons.Rounded.Sync,
            "SYNCING"
        )
        DualPosConnectionStatus.RECONNECTING -> Quad(
            Color(0xCC3B2507),
            GoldBright,
            Icons.Rounded.Sync,
            "RECONNECTING"
        )
        DualPosConnectionStatus.DISCONNECTED -> Quad(
            Color(0xCC451215),
            Color(0xFFFCA5A5),
            Icons.Rounded.CloudOff,
            if (!diagnostics.internetAvailable) "INTERNET OFFLINE" else "DISCONNECTED"
        )
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
        modifier = modifier.testTag("customer_connection_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = tint
            )
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = "Display Options",
                tint = CrispWhite.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
