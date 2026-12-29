package com.example.ui.dualpos

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.dualpos.CustomerDisplayUiState
import com.example.i18n.AppLanguage
import com.example.ui.scanner.BarcodeScannerScreen
import com.example.ui.scanner.ScannerMode
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.GoldBright
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurface

/**
 * Secure pairing setup screen for the Customer Display tablet.
 * Allows scanning the Owner POS tablet's pairing QR code OR entering the 6-character one-time code.
 * Never exposes Owner POS dashboard, inventory, staff, or checkout controls.
 */
@Composable
fun CustomerPairingScreen(
    uiState: CustomerDisplayUiState,
    language: AppLanguage,
    onClaimCode: (String, String) -> Unit,
    onDismissError: () -> Unit,
    onSwitchToOwnerRole: () -> Unit,
    onSignOut: (() -> Unit)? = null
) {
    val isMy = language == AppLanguage.MY
    var pairingCode by remember { mutableStateOf("") }
    var deviceName by remember(uiState.config.deviceName) {
        mutableStateOf(uiState.config.deviceName.ifBlank { "Counter Customer Display" })
    }
    var showQrScanner by remember { mutableStateOf(false) }
    var showSwitchRoleConfirm by remember { mutableStateOf(false) }

    if (showQrScanner) {
        BarcodeScannerScreen(
            mode = ScannerMode.PAIRING_QR,
            cartItemCount = 0,
            lastScanFeedback = null,
            onBarcodeScanned = { scannedPayload ->
                showQrScanner = false
                onClaimCode(scannedPayload, deviceName)
            },
            onClose = { showQrScanner = false }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NavyDeep, NavySurface, Color(0xFF071323))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = NavyContainer.copy(alpha = 0.94f)),
                border = BorderStroke(1.5.dp, MmQrLightCyan.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MmQrLightCyan.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TabletMac,
                            contentDescription = "Customer Display",
                            tint = MmQrLightCyan,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Text(
                        text = if (isMy) "Customer Display ချိတ်ဆက်ရန်" else "Pair Customer Display",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = CrispWhite,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = if (isMy) {
                            "Owner POS တက်ဘလက်မှ Settings > Dual Tablet POS ကိုဖွင့်ပြီး ၆ လုံးတွဲ Pairing Code ရိုက်ထည့်ပါ သို့မဟုတ် Pairing QR ကို စကန်ဖတ်ပါ။"
                        } else {
                            "On your Owner POS tablet, open Settings > Dual Tablet POS, tap Pair Customer Display, then scan the QR code or enter the 6-character one-time code."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrispWhite.copy(alpha = 0.8f),
                        textAlign = TextAlign.Center
                    )

                    val bannerMsg = uiState.pairingError ?: uiState.unpairedNotice
                    if (!bannerMsg.isNullOrBlank()) {
                        Surface(
                            color = CrimsonOut.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, CrimsonOut.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFFCA5A5)
                                )
                                Text(
                                    text = bannerMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CrispWhite,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Primary Action: Scan Pairing QR
                    Button(
                        onClick = {
                            onDismissError()
                            showQrScanner = true
                        },
                        enabled = !uiState.isClaimingToken,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MmQrLightCyan,
                            contentColor = NavyDeep
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("customer_scan_pairing_qr_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isMy) "Owner POS Pairing QR စကန်ဖတ်မည်" else "Scan Owner POS Pairing QR",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    Text(
                        text = if (isMy) "သို့မဟုတ် ၆ လုံးတွဲ Pairing Code ရိုက်ထည့်ပါ" else "OR ENTER 6-CHARACTER PAIRING CODE",
                        style = MaterialTheme.typography.labelMedium,
                        color = CrispWhite.copy(alpha = 0.6f)
                    )

                    OutlinedTextField(
                        value = pairingCode,
                        onValueChange = { raw ->
                            onDismissError()
                            pairingCode = raw.uppercase().filter { it.isLetterOrDigit() }.take(8)
                        },
                        label = {
                            Text(if (isMy) "Pairing Code (၆ လုံး)" else "One-Time Pairing Code")
                        },
                        placeholder = { Text("K7M9P2") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = GoldBright,
                            unfocusedBorderColor = CrispWhite.copy(alpha = 0.35f),
                            focusedTextColor = CrispWhite,
                            unfocusedTextColor = CrispWhite,
                            focusedLabelColor = GoldBright,
                            unfocusedLabelColor = CrispWhite.copy(alpha = 0.7f),
                            cursorColor = GoldBright
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_pairing_code_input")
                    )

                    OutlinedTextField(
                        value = deviceName,
                        onValueChange = { deviceName = it.take(60) },
                        label = {
                            Text(if (isMy) "တက်ဘလက်အမည်" else "Display Device Name")
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MmQrLightCyan,
                            unfocusedBorderColor = CrispWhite.copy(alpha = 0.3f),
                            focusedTextColor = CrispWhite,
                            unfocusedTextColor = CrispWhite,
                            focusedLabelColor = MmQrLightCyan,
                            unfocusedLabelColor = CrispWhite.copy(alpha = 0.7f),
                            cursorColor = MmQrLightCyan
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_device_name_input")
                    )

                    FilledTonalButton(
                        onClick = { onClaimCode(pairingCode, deviceName) },
                        enabled = pairingCode.length >= 6 && !uiState.isClaimingToken,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = GoldBright,
                            contentColor = NavyDeep
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("customer_pair_submit_btn")
                    ) {
                        if (uiState.isClaimingToken) {
                            CircularProgressIndicator(
                                color = NavyDeep,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (isMy) "ချိတ်ဆက်နေသည်..." else "Pairing...",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Link,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isMy) "ကုဒ်ဖြင့် ချိတ်ဆက်မည်" else "Pair with Owner POS",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { showSwitchRoleConfirm = true },
                            modifier = Modifier.testTag("customer_switch_role_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = CrispWhite.copy(alpha = 0.75f),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isMy) "Owner POS သို့ပြောင်းမည်" else "Switch to Owner POS",
                                color = CrispWhite.copy(alpha = 0.78f)
                            )
                        }

                        if (onSignOut != null) {
                            TextButton(onClick = onSignOut) {
                                Text(
                                    text = if (isMy) "ထွက်မည်" else "Sign Out",
                                    color = CrispWhite.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSwitchRoleConfirm) {
        AlertDialog(
            onDismissRequest = { showSwitchRoleConfirm = false },
            title = {
                Text(if (isMy) "Owner POS သို့ ပြောင်းလဲမလား?" else "Switch to Owner POS Device?")
            },
            text = {
                Text(
                    if (isMy) {
                        "ဤစက်ကို Owner POS စက်အဖြစ် ပြောင်းလဲပါက ဆိုင်ရှင်အကောင့်ဖြင့် ပုံမှန် POS စနစ်ကို အသုံးပြုနိုင်ပါမည်။"
                    } else {
                        "Switching to Owner POS Device mode opens the cashier/owner retail terminal on this tablet."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSwitchRoleConfirm = false
                        onSwitchToOwnerRole()
                    }
                ) {
                    Text(if (isMy) "ပြောင်းမည်" else "Switch")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSwitchRoleConfirm = false }) {
                    Text(if (isMy) "မလုပ်တော့ပါ" else "Cancel")
                }
            }
        )
    }
}
