package com.example.ui.dualpos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.Branch
import com.example.data.Business
import com.example.data.MmQrImageStorage
import com.example.dualpos.CustomerDisplayLanguage
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.DualPosConnectionDiagnostics
import com.example.dualpos.DualPosConnectionStatus
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.PairingQrCodec
import com.example.dualpos.PairingQrCodeCanvas
import com.example.dualpos.PairingTokenRecord
import com.example.dualpos.PosDisplaySession
import com.example.dualpos.WallpaperThemeStyle
import com.example.i18n.AppLanguage
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.GoldBright
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep
import kotlin.math.roundToInt

/**
 * Owner POS -> Settings -> Dual Tablet POS & Customer Display Settings screen.
 * Manages tablet pairing, live connection diagnostics, store wallpaper/logo uploads,
 * welcome/promo copy, idle preview, Always-On & operating hours, brightness, delays, and screen pinning.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualTabletSettingsScreen(
    business: Business?,
    branches: List<Branch>,
    activeBranch: Branch?,
    language: AppLanguage,
    localConfig: LocalDualPosConfig,
    liveSession: PosDisplaySession?,
    activePairingToken: PairingTokenRecord?,
    displaySettings: CustomerDisplaySettings?,
    connectionDiagnostics: DualPosConnectionDiagnostics,
    isBusy: Boolean,
    isUploadingBrandAsset: Boolean,
    onClose: () -> Unit,
    onSelectBranch: (String) -> Unit,
    onSetDualTabletEnabled: (Boolean) -> Unit,
    onSetDeviceName: (String) -> Unit,
    onGeneratePairingCode: () -> Unit,
    onUnpairCustomerDisplay: () -> Unit,
    onRefreshConnection: () -> Unit,
    onUploadWallpaper: (Uri) -> Unit,
    onRemoveWallpaper: () -> Unit,
    onUploadLogo: (Uri) -> Unit,
    onRemoveLogo: () -> Unit,
    onSaveDisplaySettings: (CustomerDisplaySettings) -> Unit,
    onSetAlwaysOnEnabled: (Boolean) -> Unit,
    onSetOperatingHours: (enabled: Boolean, startHour: Int, endHour: Int) -> Unit,
    onSetScreenBrightness: (Float) -> Unit,
    onSetReturnToIdleDelay: (Int) -> Unit,
    onSetCustomerIdleTimeout: (Int) -> Unit,
    onOpenDeviceDisplayPinSettings: () -> Unit = {},
    onSwitchToCustomerDisplayRole: () -> Unit
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val isMy = language == AppLanguage.MY

    var deviceNameInput by remember(localConfig.deviceName) { mutableStateOf(localConfig.deviceName) }
    var storeNameInput by remember(displaySettings?.storeName, business?.name) {
        mutableStateOf(displaySettings?.storeName?.takeIf { it.isNotBlank() } ?: business?.name.orEmpty())
    }
    var welcomeMyInput by remember(displaySettings?.welcomeTextMy) {
        mutableStateOf(displaySettings?.welcomeTextMy ?: CustomerDisplaySettings.DEFAULT_WELCOME_MY)
    }
    var welcomeEnInput by remember(displaySettings?.welcomeTextEn) {
        mutableStateOf(displaySettings?.welcomeTextEn ?: CustomerDisplaySettings.DEFAULT_WELCOME_EN)
    }
    var promoBannerInput by remember(displaySettings?.promoBannerText) {
        mutableStateOf(displaySettings?.promoBannerText.orEmpty())
    }
    var closedMessageInput by remember(displaySettings?.closedStoreMessage) {
        mutableStateOf(displaySettings?.closedStoreMessage ?: CustomerDisplaySettings.DEFAULT_CLOSED_MSG)
    }
    var selectedTheme by remember(displaySettings?.themeStyle) {
        mutableStateOf(displaySettings?.parsedThemeStyle ?: WallpaperThemeStyle.MIDNIGHT_GOLD)
    }
    var selectedDisplayLang by remember(displaySettings?.displayLanguage) {
        mutableStateOf(displaySettings?.parsedDisplayLanguage ?: CustomerDisplayLanguage.BILINGUAL)
    }
    var opHoursEnabled by remember(displaySettings?.operatingHoursEnabled, localConfig.enforceOperatingHours) {
        mutableStateOf(displaySettings?.operatingHoursEnabled ?: localConfig.enforceOperatingHours)
    }
    var startHour by remember(displaySettings?.operatingStartHour, localConfig.operatingStartHour) {
        mutableIntStateOf(displaySettings?.operatingStartHour ?: localConfig.operatingStartHour)
    }
    var endHour by remember(displaySettings?.operatingEndHour, localConfig.operatingEndHour) {
        mutableIntStateOf(displaySettings?.operatingEndHour ?: localConfig.operatingEndHour)
    }
    var brightnessSlider by remember(localConfig.screenBrightness) {
        mutableFloatStateOf(if (localConfig.screenBrightness < 0f) 0f else localConfig.screenBrightness)
    }

    var showIdlePreviewDialog by remember { mutableStateOf(false) }
    var previewNightMode by remember { mutableStateOf(false) }
    var showThankYouSettings by remember { mutableStateOf(false) }
    var showSwitchRoleDialog by remember { mutableStateOf(false) }
    var copiedCode by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Pickers for Wallpaper & Store Logo
    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onUploadWallpaper(uri) }

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) onUploadLogo(uri) }

    val draftSettings = (displaySettings ?: CustomerDisplaySettings()).copy(
        storeName = storeNameInput.trim().ifBlank { business?.name.orEmpty() },
        welcomeTextMy = welcomeMyInput.trim(),
        welcomeTextEn = welcomeEnInput.trim(),
        promoBannerText = promoBannerInput.trim(),
        themeStyle = selectedTheme.name,
        primaryColorHex = selectedTheme.defaultPrimaryHex,
        accentColorHex = selectedTheme.defaultSecondaryHex,
        displayLanguage = selectedDisplayLang.name,
        returnToIdleDelaySec = displaySettings?.effectiveThankYouDurationSec ?: localConfig.returnToIdleDelaySec,
        operatingHoursEnabled = opHoursEnabled,
        operatingStartHour = startHour,
        operatingEndHour = endHour,
        closedStoreMessage = closedMessageInput.trim()
    )

    if (showThankYouSettings) {
        ThankYouSettingsScreen(
            storeName = storeNameInput.ifBlank { business?.name ?: "My POS" },
            branchName = activeBranch?.name ?: "Main Branch",
            language = language,
            currentSettings = displaySettings ?: draftSettings,
            isBusy = isBusy,
            onClose = { showThankYouSettings = false },
            onSave = { updated ->
                onSetReturnToIdleDelay(updated.effectiveThankYouDurationSec)
                onSaveDisplaySettings(updated)
                showThankYouSettings = false
            }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isMy) "Dual Tablet POS နှင့် Customer Display" else "Dual Tablet POS & Customer Display",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = activeBranch?.name ?: "Main Branch",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("dualpos_settings_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Master Dual Tablet Enable & Live Connection Status Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TabletMac,
                                    contentDescription = null,
                                    tint = MmQrNeonBlue,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column {
                                    Text(
                                        text = if (isMy) "Dual Tablet POS စနစ် ဖွင့်မည်" else "Enable Dual Tablet Mode",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = if (isMy) {
                                            "စျေးဝယ်စာရင်း နှင့် MM QR ကို Customer Display တက်ဘလက်သို့ တိုက်ရိုက် Sync လုပ်မည်"
                                        } else {
                                            "Real-time cart, pricing & MM QR sync to Customer Display"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = localConfig.dualTabletEnabled,
                                onCheckedChange = onSetDualTabletEnabled,
                                modifier = Modifier.testTag("dualpos_enable_switch")
                            )
                        }

                        // Live Connection Status Strip
                        val (statusColor, statusIcon) = when (connectionDiagnostics.status) {
                            DualPosConnectionStatus.CONNECTED -> EmeraldOk to Icons.Rounded.CloudDone
                            DualPosConnectionStatus.SYNCING -> MmQrNeonBlue to Icons.Rounded.Sync
                            DualPosConnectionStatus.RECONNECTING -> Color(0xFFD97706) to Icons.Rounded.Sync
                            DualPosConnectionStatus.DISCONNECTED -> CrimsonOut to Icons.Rounded.CloudOff
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = statusColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(statusIcon, contentDescription = null, tint = statusColor)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${connectionDiagnostics.status.name} • ${
                                            if (connectionDiagnostics.internetAvailable) "Internet OK" else "Internet Offline"
                                        } • ${connectionDiagnostics.firebaseState.name}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = statusColor
                                    )
                                    Text(
                                        text = if (isMy) connectionDiagnostics.detailMessageMy else connectionDiagnostics.detailMessageEn,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                IconButton(onClick = onRefreshConnection) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh connection")
                                }
                            }
                        }

                        // Branch assignment chips
                        if (branches.size > 1) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (isMy) "ဆိုင်ခွဲရွေးချယ်ရန် (Branch Assignment)" else "Branch Assignment",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(branches, key = { it.id }) { branch ->
                                        FilterChip(
                                            selected = branch.id == activeBranch?.id,
                                            onClick = { onSelectBranch(branch.id) },
                                            label = { Text(branch.name) }
                                        )
                                    }
                                }
                            }
                        }

                        // Owner Device Name
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = deviceNameInput,
                                onValueChange = { deviceNameInput = it.take(60) },
                                label = { Text(if (isMy) "ဤ Owner POS စက်အမည်" else "Owner POS Device Name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = { onSetDeviceName(deviceNameInput) },
                                modifier = Modifier.height(54.dp)
                            ) {
                                Text(if (isMy) "သိမ်းမည်" else "Save")
                            }
                        }
                    }
                }
            }

            // 2. Secure Pairing & Unpair Card (QR + 6-Char One-Time Code)
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.5.dp, MmQrNeonBlue.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = if (isMy) "Customer Display တက်ဘလက် ချိတ်ဆက်ရန်" else "Customer Display Pairing",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )

                        if (liveSession?.isPaired == true) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmeraldOk.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldOk)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Paired: ${liveSession.customerDeviceName.ifBlank { "Customer Display Tablet" }}",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = EmeraldOk
                                        )
                                        Text(
                                            text = "Session: ${liveSession.sessionId}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (activePairingToken != null && activePairingToken.status == "ACTIVE") {
                            val qrPayload = remember(activePairingToken) {
                                PairingQrCodec.encode(
                                    code = activePairingToken.code,
                                    businessId = activePairingToken.businessId,
                                    branchId = activePairingToken.branchId,
                                    sessionId = activePairingToken.sessionId
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = NavyDeep,
                                border = BorderStroke(1.5.dp, MmQrLightCyan.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = if (isMy) {
                                            "Customer Display တက်ဘလက်ဖြင့် ဤ QR ကို စကန်ဖတ်ပါ"
                                        } else {
                                            "Scan this QR Code on the Customer Display tablet"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MmQrLightCyan,
                                        textAlign = TextAlign.Center
                                    )
                                    PairingQrCodeCanvas(
                                        payload = qrPayload,
                                        modifier = Modifier
                                            .size(210.dp)
                                            .testTag("owner_pairing_qr_canvas")
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = activePairingToken.code,
                                            style = MaterialTheme.typography.headlineMedium.copy(
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.ExtraBold
                                            ),
                                            color = GoldBright,
                                            modifier = Modifier.testTag("owner_pairing_code_text")
                                        )
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Pairing Code", activePairingToken.code))
                                                copiedCode = true
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy Pairing Code",
                                                tint = CrispWhite
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (copiedCode) {
                                            "Copied! One-time code expires in 10 minutes."
                                        } else {
                                            "One-time secure code (expires in 10 min) • Branch: ${activePairingToken.branchName}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CrispWhite.copy(alpha = 0.78f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    copiedCode = false
                                    onGeneratePairingCode()
                                },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("dualpos_pair_btn")
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isMy) "Pair Code / QR ထုတ်မည်" else "Pair Customer Display")
                            }

                            if (liveSession?.isPaired == true || localConfig.hasActivePairing) {
                                OutlinedButton(
                                    onClick = onUnpairCustomerDisplay,
                                    enabled = !isBusy,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonOut),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("dualpos_unpair_btn")
                                ) {
                                    Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isMy) "ဖြုတ်မည်" else "Unpair")
                                }
                            }
                        }
                    }
                }
            }

            // 3. Customer Idle Wallpaper & Store Branding Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMy) "Customer Display Wallpaper နှင့် ဆိုင်အမှတ်တံဆိပ်" else "Idle Wallpaper & Store Branding",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = if (isMy) {
                                        "အားလပ်ချိန်တွင် Customer Display ၌ ပြသမည့် ပုံနှင့် ကြိုဆိုစာ"
                                    } else {
                                        "Shown on the Customer Display whenever checkout is idle"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    previewNightMode = false
                                    showIdlePreviewDialog = true
                                },
                                modifier = Modifier.testTag("dualpos_preview_idle_btn")
                            ) {
                                Icon(Icons.Rounded.Preview, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isMy) "အစမ်းကြည့်မည်" else "Preview")
                            }
                        }

                        // Wallpaper & Logo Upload Pickers
                        if (isUploadingBrandAsset) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Uploading brand image...", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Wallpaper tile
                            BrandImageUploadTile(
                                title = if (isMy) "နောက်ခံ Wallpaper" else "Store Wallpaper",
                                imageUrl = displaySettings?.wallpaperImageUrl.orEmpty(),
                                onPick = {
                                    wallpaperPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onRemove = onRemoveWallpaper,
                                testTag = "dualpos_upload_wallpaper_btn",
                                modifier = Modifier.weight(1f)
                            )
                            // Logo tile
                            BrandImageUploadTile(
                                title = if (isMy) "ဆိုင်လိုဂို (Logo)" else "Store Logo",
                                imageUrl = displaySettings?.logoImageUrl.orEmpty(),
                                onPick = {
                                    logoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onRemove = onRemoveLogo,
                                testTag = "dualpos_upload_logo_btn",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Theme Style Chips
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isMy) "အရောင် Theme ရွေးချယ်ရန်" else "Wallpaper Theme & Brand Colors",
                                style = MaterialTheme.typography.labelLarge
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(WallpaperThemeStyle.entries) { style ->
                                    FilterChip(
                                        selected = selectedTheme == style,
                                        onClick = { selectedTheme = style },
                                        label = {
                                            Text(if (isMy) style.displayLabelMy else style.displayLabelEn)
                                        }
                                    )
                                }
                            }
                        }

                        // Display Language Chips
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isMy) "Display ဘာသာစကား" else "Customer Display Language",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CustomerDisplayLanguage.entries.forEach { langOpt ->
                                    FilterChip(
                                        selected = selectedDisplayLang == langOpt,
                                        onClick = { selectedDisplayLang = langOpt },
                                        label = {
                                            Text(
                                                when (langOpt) {
                                                    CustomerDisplayLanguage.BILINGUAL -> "MY + EN"
                                                    CustomerDisplayLanguage.MY -> "မြန်မာ"
                                                    CustomerDisplayLanguage.EN -> "English"
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = storeNameInput,
                            onValueChange = { storeNameInput = it.take(120) },
                            label = { Text(if (isMy) "ပြသမည့် ဆိုင်အမည်" else "Display Store Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = welcomeMyInput,
                            onValueChange = { welcomeMyInput = it.take(300) },
                            label = { Text("Myanmar Welcome Message") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = welcomeEnInput,
                            onValueChange = { welcomeEnInput = it.take(300) },
                            label = { Text("English Welcome Message") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = promoBannerInput,
                            onValueChange = { promoBannerInput = it.take(240) },
                            label = { Text(if (isMy) "ပရိုမိုးရှင်းစာသား (Optional)" else "Promotional Banner Text (Optional)") },
                            placeholder = { Text("e.g. Member 10% OFF today!") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                onSetOperatingHours(opHoursEnabled, startHour, endHour)
                                onSaveDisplaySettings(draftSettings)
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("dualpos_save_branding_btn")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isMy) "Wallpaper နှင့် Branding သိမ်းဆည်းမည်" else "Save Display Branding & Sync")
                        }
                    }
                }
            }

            // 3B. Dedicated Thank You Screen Customization Entry (Settings -> Customer Display -> Thank You Screen)
            item {
                Card(
                    onClick = { showThankYouSettings = true },
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyDeep),
                    border = BorderStroke(1.5.dp, MmQrLightCyan.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dualpos_open_thankyou_settings_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MmQrNeonBlue.copy(alpha = 0.24f),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MmQrLightCyan,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = if (isMy) "ကျေးဇူးတင်ကြောင်း စာမျက်နှာ (Thank You Screen)" else "Thank You Screen Customization",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = CrispWhite
                            )
                            Text(
                                text = "${(displaySettings ?: draftSettings).resolvedThankYouMy} • ${(displaySettings ?: draftSettings).effectiveThankYouDurationSec}s",
                                style = MaterialTheme.typography.bodySmall,
                                color = MmQrLightCyan,
                                maxLines = 1
                            )
                            Text(
                                text = if (isMy) {
                                    "မြန်မာ/အင်္ဂလိပ်စာသား၊ ကြာချိန် (1–15s)၊ Animation နှင့် Preview ပြင်ဆင်ရန်"
                                } else {
                                    "Customize Myanmar/English message, duration (1–15s), Neon theme & Live Preview"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = CrispWhite.copy(alpha = 0.72f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open Thank You Screen Settings",
                            tint = MmQrLightCyan
                        )
                    }
                }
            }

            // 4. Always-On Display, Operating Hours, Brightness & Idle Delays Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = if (isMy) "Always-On Display နှင့် ဆိုင်ဖွင့်ချိန်" else "Always-On Display & Operating Hours",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )

                        // Always-On Mode Switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = Color(0xFFD97706))
                                Column {
                                    Text(
                                        text = if (isMy) "မျက်နှာပြင် အမြဲဖွင့်ထားမည် (Always-On)" else "Always-On Mode (Keep Screen Awake)",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "Uses Android FLAG_KEEP_SCREEN_ON with subtle burn-in pixel shift",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = localConfig.alwaysOnEnabled,
                                onCheckedChange = onSetAlwaysOnEnabled,
                                modifier = Modifier.testTag("dualpos_always_on_switch")
                            )
                        }

                        HorizontalDivider()

                        // Business Operating Hours / Night Mode
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.NightsStay, contentDescription = null, tint = MmQrNeonBlue)
                                Column {
                                    Text(
                                        text = if (isMy) "ဆိုင်ပိတ်ချိန် Night Mode ပြသမည်" else "Business Operating Hours (Night Mode)",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        text = "Automatically dims to Closed-Store screen outside operating hours",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = opHoursEnabled,
                                onCheckedChange = { enabled ->
                                    opHoursEnabled = enabled
                                    onSetOperatingHours(enabled, startHour, endHour)
                                }
                            )
                        }

                        if (opHoursEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HourStepperControl(
                                    label = "Open Hour",
                                    hour = startHour,
                                    onChange = { next ->
                                        startHour = next
                                        onSetOperatingHours(opHoursEnabled, next, endHour)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                HourStepperControl(
                                    label = "Close Hour",
                                    hour = endHour,
                                    onChange = { next ->
                                        endHour = next
                                        onSetOperatingHours(opHoursEnabled, startHour, next)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = closedMessageInput,
                                onValueChange = { closedMessageInput = it.take(300) },
                                label = { Text("Closed-Store / Night Message") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            TextButton(
                                onClick = {
                                    previewNightMode = true
                                    showIdlePreviewDialog = true
                                }
                            ) {
                                Text("Preview Night / Closed-Store Screen")
                            }
                        }

                        HorizontalDivider()

                        // Screen Brightness Preference
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.Brightness6, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Text(
                                        text = if (isMy) "မျက်နှာပြင် အလင်းအမှောင်" else "Screen Brightness",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                Text(
                                    text = if (brightnessSlider < 0.15f) "System Auto" else "${(brightnessSlider * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                                )
                            }
                            Slider(
                                value = brightnessSlider,
                                onValueChange = { brightnessSlider = it },
                                onValueChangeFinished = {
                                    val saved = if (brightnessSlider < 0.15f) -1f else brightnessSlider.coerceIn(0.2f, 1.0f)
                                    onSetScreenBrightness(saved)
                                },
                                valueRange = 0f..1f
                            )
                        }

                        // Return-to-Idle Delay after Payment Completed
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isMy) "ငွေချေပြီး Wallpaper ပြန်ပြမည့် အချိန်" else "Return-to-Idle Delay After Payment",
                                style = MaterialTheme.typography.labelLarge
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(2, 3, 5, 7, 10, 15)) { sec ->
                                    FilterChip(
                                        selected = (displaySettings?.effectiveThankYouDurationSec ?: localConfig.returnToIdleDelaySec) == sec,
                                        onClick = {
                                            onSetReturnToIdleDelay(sec)
                                            onSaveDisplaySettings(
                                                draftSettings.copy(
                                                    thankYouDurationSec = sec,
                                                    returnToIdleDelaySec = sec
                                                )
                                            )
                                        },
                                        label = { Text(if (sec == 3) "3s (Default)" else "${sec}s") }
                                    )
                                }
                            }
                        }

                        // Customer Display Idle Timeout
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isMy) "Customer Display Idle Timeout" else "Customer Display Idle Timeout",
                                style = MaterialTheme.typography.labelLarge
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(30, 60, 120, 300)) { sec ->
                                    FilterChip(
                                        selected = localConfig.customerIdleTimeoutSec == sec,
                                        onClick = { onSetCustomerIdleTimeout(sec) },
                                        label = { Text(if (sec >= 60) "${sec / 60}m" else "${sec}s") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Screen Pinning & Device Role Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (isMy) "Screen Pinning နှင့် စက်အခန်းကဏ္ဍ" else "Android Screen Pinning & Device Role",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Always-On Display, Optional App Pin (with owner approval & offline Samsung/Android Unpin guide), and Safe Exit are managed independently in Device & Display settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenDeviceDisplayPinSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("dualpos_open_pin_unpin_btn")
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("App Pin / Unpin")
                            }
                            OutlinedButton(
                                onClick = { showSwitchRoleDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("dualpos_switch_to_customer_btn")
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Switch Role")
                            }
                        }
                    }
                }
            }
        }
    }

    // Live Idle Display Preview Modal
    if (showIdlePreviewDialog) {
        Dialog(
            onDismissRequest = { showIdlePreviewDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                CustomerIdleWallpaper(
                    storeName = storeNameInput.ifBlank { business?.name ?: "My POS" },
                    branchName = activeBranch?.name ?: "Main Branch",
                    settings = draftSettings,
                    isNightClosedMode = previewNightMode,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    onClick = { showIdlePreviewDialog = false },
                    shape = RoundedCornerShape(999.dp),
                    color = NavyDeep.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, GoldBright),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp)
                        .testTag("dualpos_close_preview_btn")
                ) {
                    Text(
                        text = "Close Preview • ပိတ်မည်",
                        style = MaterialTheme.typography.labelLarge,
                        color = CrispWhite,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }

    if (showSwitchRoleDialog) {
        AlertDialog(
            onDismissRequest = { showSwitchRoleDialog = false },
            title = { Text("Switch Tablet to Customer Display Mode?") },
            text = {
                Text("This tablet will switch to Customer-Facing Display mode (read-only customer view). You can switch back anytime from the Display Status menu.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSwitchRoleDialog = false
                        onSwitchToCustomerDisplayRole()
                    }
                ) {
                    Text("Switch to Customer Display")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSwitchRoleDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BrandImageUploadTile(
    title: String,
    imageUrl: String,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val model = remember(imageUrl) { imageUrl.takeIf { it.isNotBlank() }?.let { MmQrImageStorage.resolveCoilModel(it) } }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NavyDeep.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                if (model != null) {
                    AsyncImage(
                        model = model,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = onPick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag(testTag)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Upload", style = MaterialTheme.typography.labelMedium)
                }
                if (model != null) {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove $title", tint = CrimsonOut)
                    }
                }
            }
        }
    }
}

@Composable
private fun HourStepperControl(
    label: String,
    hour: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onChange((hour + 23) % 24) },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Text("-")
                }
                Text(
                    text = String.format(java.util.Locale.US, "%02d:00", hour),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                )
                OutlinedButton(
                    onClick = { onChange((hour + 1) % 24) },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Text("+")
                }
            }
        }
    }
}
