package com.example.ui.settings

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.dualpos.AndroidNavMode
import com.example.dualpos.AppPinRuntimeState
import com.example.dualpos.LocalDualPosConfig
import com.example.dualpos.OwnerPinSecurity
import com.example.dualpos.ScreenPinningHelper
import com.example.dualpos.findActivity
import com.example.i18n.AppLanguage
import com.example.ui.theme.CrimsonOut
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MonoFontFamily

/**
 * Settings -> Device & Display -> App Pin / Unpin
 *
 * Implements THREE strictly independent features + Safe Exit:
 * A. Always-On Display (FLAG_KEEP_SCREEN_ON only; never disables Android navigation)
 * B. Optional App Pin (explicit explanation + owner approval + optional Owner PIN)
 * C. Highly Visible App Unpin & Offline Samsung / Android Recovery Guide (works 100% offline)
 * D. Safe Exit Application
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDisplayPinScreen(
    language: AppLanguage,
    localConfig: LocalDualPosConfig,
    canManageOwnerSecurity: Boolean,
    onSetAlwaysOnEnabled: (Boolean) -> Unit,
    onSaveOwnerPin: (String) -> Unit,
    onClearOwnerPin: () -> Unit,
    onRequestSafeExit: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val isMy = language == AppLanguage.MY

    var stateRefreshNonce by remember { mutableIntStateOf(0) }
    val pinState = remember(stateRefreshNonce) { ScreenPinningHelper.getPinState(context) }
    val navMode = remember(context) { ScreenPinningHelper.detectNavigationMode(context) }
    val isSamsung = remember { ScreenPinningHelper.isSamsungDevice() }

    var showOwnerPinSetupDialog by remember { mutableStateOf(false) }
    var showPinApprovalDialog by remember { mutableStateOf(false) }
    var showUnpinVerifyDialog by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isMy) "စက် နှင့် မျက်နှာပြင် • App Pin / Unpin" else "Device & Display • App Pin / Unpin",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (isMy) "Always-On, App Pin, Unpin နှင့် Safe Exit" else "Always-On, Optional Pin, Offline Unpin & Safe Exit",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("device_display_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("device_display_pin_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!statusBanner.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = statusBanner!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { statusBanner = null }) {
                                Text("OK")
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // FEATURE A — ALWAYS-ON DISPLAY (INDEPENDENT FROM APP PIN)
            // =========================================================================
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = null,
                                    tint = Color(0xFFD97706),
                                    modifier = Modifier.size(26.dp)
                                )
                                Column {
                                    Text(
                                        text = if (isMy) "A. Always-On Display (မျက်နှာပြင် ဖွင့်ထားမည်)" else "A. Always-On Display",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = if (localConfig.alwaysOnEnabled) {
                                            "ON — Screen stays awake during active POS use"
                                        } else {
                                            "OFF — Normal Android screen timeout active"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (localConfig.alwaysOnEnabled) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = localConfig.alwaysOnEnabled,
                                onCheckedChange = { enabled ->
                                    onSetAlwaysOnEnabled(enabled)
                                    statusBanner = if (enabled) {
                                        "Always-On Display is ON. Android Home, Back, and Recents remain completely normal."
                                    } else {
                                        "Always-On Display is OFF. Normal Android screen timeout restored."
                                    }
                                },
                                modifier = Modifier.testTag("always_on_display_switch")
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isMy) {
                                    "• Android FLAG_KEEP_SCREEN_ON ကိုသာ အသုံးပြုပြီး အခြား App သို့ပြောင်းလျှင် အလိုအလျောက် ပြန်ပိတ်ပေးပါသည်။\n" +
                                        "• Home / Back / Recents ခလုတ်များကို လုံးဝမပိတ်ပါ။ App Pin ကို အလိုအလျောက် မဖွင့်ပါ။"
                                } else {
                                    "• Uses Android FLAG_KEEP_SCREEN_ON only while My POS is in the foreground.\n" +
                                        "• Restores normal screen timeout immediately when OFF or minimized.\n" +
                                        "• Never disables Home, Back, or Recents navigation, and never enables App Pin automatically."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            // =========================================================================
            // FEATURE C — HIGHLY VISIBLE APP UNPIN & OFFLINE RECOVERY (TOP PRIORITY)
            // =========================================================================
            item {
                val isPinned = pinState != AppPinRuntimeState.NOT_PINNED
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (isPinned) 2.dp else 1.5.dp,
                        color = if (isPinned) CrimsonOut else MmQrNeonBlue.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app_unpin_section")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (isPinned) CrimsonOut else MmQrNeonBlue,
                                modifier = Modifier.size(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMy) "C. App Unpin နှင့် အရေးပေါ်ပြန်ထွက်နည်း (Offline)" else "C. App Unpin & Offline Recovery Guide",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = when (pinState) {
                                        AppPinRuntimeState.NOT_PINNED -> "Status: NOT PINNED — Normal Android navigation active"
                                        AppPinRuntimeState.SCREEN_PINNED -> "Status: SCREEN PINNED — Follow Unpin steps below"
                                        AppPinRuntimeState.LOCK_TASK_MANAGED -> "Status: LOCK TASK ACTIVE — Tap Unpin or use system gesture"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isPinned) CrimsonOut else EmeraldOk,
                                    modifier = Modifier.testTag("app_pin_runtime_status")
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (localConfig.hasOwnerPin) {
                                    showUnpinVerifyDialog = true
                                } else {
                                    val ok = ScreenPinningHelper.requestUnpin(activity)
                                    stateRefreshNonce++
                                    val stillPinned = ScreenPinningHelper.isCurrentlyPinned(context)
                                    statusBanner = when {
                                        !stillPinned && ok ->
                                            "Unpin requested successfully. Normal Android navigation is active."
                                        stillPinned ->
                                            "Android System Screen Pinning requires your native tablet unpin gesture (see Samsung / Android instructions below) and device PIN if enabled."
                                        else ->
                                            "App is not currently pinned. You can exit normally with Back or Home."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isPinned) CrimsonOut else MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("unpin_app_btn")
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isMy) "App Unpin ပြုလုပ်မည်" else "Unpin App",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Honest Android security note
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Android OS Security Note: Works 100% offline. In-app buttons cannot bypass Android's system Screen Pinning security if 'Ask for PIN before unpinning' is enabled in Android Settings — use the native Android/Samsung gesture below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        HorizontalDivider()

                        // Complete Offline Samsung Galaxy (One UI) + Standard Android Unpin Instructions
                        OfflineUnpinInstructionsContent(
                            navMode = navMode,
                            isSamsung = isSamsung,
                            isMy = isMy
                        )
                    }
                }
            }

            // =========================================================================
            // FEATURE B — OPTIONAL APP PIN (OWNER-APPROVED + OWNER PIN)
            // =========================================================================
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMy) "B. App Pin (ဆိုင်ရှင်ခွင့်ပြုချက်ဖြင့်သာ)" else "B. Optional App Pin (Owner-Approved)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = if (isMy) {
                                        "Optional — Customer Display သို့မဟုတ် ငွေကိုင်စက်ကို အခြား App မပြောင်းရန် ယာယီ Pin ထားနိုင်သည်"
                                    } else {
                                        "Optional — Temporarily keep tablet on My POS using standard Android Screen Pinning"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Owner PIN Configuration Row
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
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
                                        imageVector = Icons.Rounded.Pin,
                                        contentDescription = null,
                                        tint = if (localConfig.hasOwnerPin) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (localConfig.hasOwnerPin) "Owner PIN Configured (4–6 digits)" else "Owner PIN Not Set (Optional)",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = "Protects My POS App Pin / Unpin controls offline on this tablet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { showOwnerPinSetupDialog = true },
                                        enabled = canManageOwnerSecurity,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("owner_pin_setup_btn")
                                    ) {
                                        Text(if (localConfig.hasOwnerPin) "Change Owner PIN" else "Set Owner PIN")
                                    }
                                    if (localConfig.hasOwnerPin && canManageOwnerSecurity) {
                                        OutlinedButton(
                                            onClick = {
                                                onClearOwnerPin()
                                                statusBanner = "Owner PIN removed."
                                            },
                                            modifier = Modifier.testTag("owner_pin_remove_btn")
                                        ) {
                                            Text("Remove", color = CrimsonOut)
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = "How App Pin works:\n" +
                                "1. Enable 'Pin app' / 'App pinning' in Android Security Settings (one-time setup).\n" +
                                "2. Tap 'Activate App Pin' below and confirm the explanation dialog.\n" +
                                "3. Android shows its own system confirmation before pinning — My POS never pins silently and never activates Device Owner Lock Task Mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val opened = ScreenPinningHelper.openAndroidPinningSettings(context)
                                    statusBanner = if (opened) {
                                        "Opened Android Security Settings. Look for 'Pin app' or 'Other security settings -> Pin windows'."
                                    } else {
                                        "Open Android Settings -> Security and privacy -> More security settings -> Pin app."
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("open_android_pin_settings_btn")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Android Settings")
                            }

                            Button(
                                onClick = { showPinApprovalDialog = true },
                                enabled = canManageOwnerSecurity,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("activate_app_pin_btn")
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Activate App Pin")
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // FEATURE D — SAFE EXIT APPLICATION
            // =========================================================================
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isMy) "D. App မှ ဘေးကင်းစွာ ထွက်မည် (Safe Exit)" else "D. Safe Exit Application",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Saves any unfinished cart automatically, preserves all pending MM QR payments and sales records, restores normal screen timeout, and exits cleanly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onRequestSafeExit,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonOut),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("device_display_safe_exit_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isMy) "My POS မှ ဘေးကင်းစွာ ထွက်မည်" else "Exit My POS Safely")
                        }
                    }
                }
            }
        }
    }

    // Owner PIN Setup Dialog (4–6 digits)
    if (showOwnerPinSetupDialog) {
        var pinInput by remember { mutableStateOf("") }
        var confirmPinInput by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showOwnerPinSetupDialog = false },
            title = { Text("Set Owner PIN (4–6 Digits)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This offline PIN protects App Pin / Unpin controls inside My POS. It is stored securely as a salted SHA-256 hash.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter { c -> c.isDigit() }.take(6); pinError = null },
                        label = { Text("Enter 4–6 digit PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_pin_new_input")
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { confirmPinInput = it.filter { c -> c.isDigit() }.take(6); pinError = null },
                        label = { Text("Confirm PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_pin_confirm_input")
                    )
                    if (pinError != null) {
                        Text(pinError!!, color = CrimsonOut, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            !OwnerPinSecurity.isValidPinFormat(pinInput) ->
                                pinError = "PIN must be 4 to 6 digits."
                            pinInput != confirmPinInput ->
                                pinError = "PINs do not match."
                            else -> {
                                onSaveOwnerPin(pinInput)
                                showOwnerPinSetupDialog = false
                                statusBanner = "Owner PIN saved securely."
                            }
                        }
                    },
                    modifier = Modifier.testTag("owner_pin_save_confirm_btn")
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOwnerPinSetupDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Explicit Owner Approval Dialog BEFORE activating App Pin
    if (showPinApprovalDialog) {
        var pinVerifyInput by remember { mutableStateOf("") }
        var pinVerifyError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showPinApprovalDialog = false },
            icon = { Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Owner Approval Required — Activate App Pin?") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .testTag("app_pin_approval_dialog")
                ) {
                    Text(
                        text = "What App Pin does:\n" +
                            "• Keeps My POS in view using Android's built-in Screen Pinning until you unpin.\n" +
                            "• Does NOT lock the tablet permanently or install Device Owner mode.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "How to Unpin anytime (even offline):\n" +
                                "• Samsung / Android Gesture Navigation: Swipe up from the bottom edge and hold.\n" +
                                "• Samsung / Android 3-Button Navigation: Touch and hold Back + Recents ( ||| ) together.\n" +
                                "• Then enter your tablet lock screen PIN if prompted.",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    if (localConfig.hasOwnerPin) {
                        OutlinedTextField(
                            value = pinVerifyInput,
                            onValueChange = { pinVerifyInput = it.filter { c -> c.isDigit() }.take(6); pinVerifyError = null },
                            label = { Text("Enter Owner PIN to Approve") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_pin_approval_pin_input")
                        )
                        if (pinVerifyError != null) {
                            Text(pinVerifyError!!, color = CrimsonOut, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (localConfig.hasOwnerPin &&
                            !OwnerPinSecurity.verifyPin(pinVerifyInput, localConfig.ownerPinHash, localConfig.ownerPinSalt)
                        ) {
                            pinVerifyError = "Incorrect Owner PIN."
                            return@Button
                        }
                        showPinApprovalDialog = false
                        val started = ScreenPinningHelper.requestUserApprovedScreenPinning(activity)
                        stateRefreshNonce++
                        statusBanner = if (started) {
                            "Android Screen Pinning requested. Confirm Android's system dialog to pin, or use Swipe Up & Hold / Back + Recents to unpin anytime."
                        } else {
                            "Could not start Screen Pinning. First enable 'Pin app' in Android Security Settings."
                        }
                    },
                    modifier = Modifier.testTag("app_pin_confirm_activate_btn")
                ) {
                    Text("I Understand — Pin App")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinApprovalDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Owner PIN Verification Dialog for Unpin (when Owner PIN is set)
    if (showUnpinVerifyDialog) {
        var pinVerifyInput by remember { mutableStateOf("") }
        var pinVerifyError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showUnpinVerifyDialog = false },
            title = { Text("Verify Owner PIN to Unpin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your My POS Owner PIN to request App Unpin (works offline).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pinVerifyInput,
                        onValueChange = { pinVerifyInput = it.filter { c -> c.isDigit() }.take(6); pinVerifyError = null },
                        label = { Text("Owner PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unpin_verify_pin_input")
                    )
                    if (pinVerifyError != null) {
                        Text(pinVerifyError!!, color = CrimsonOut, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!OwnerPinSecurity.verifyPin(pinVerifyInput, localConfig.ownerPinHash, localConfig.ownerPinSalt)) {
                            pinVerifyError = "Incorrect Owner PIN."
                            return@Button
                        }
                        showUnpinVerifyDialog = false
                        ScreenPinningHelper.requestUnpin(activity)
                        stateRefreshNonce++
                        val stillPinned = ScreenPinningHelper.isCurrentlyPinned(context)
                        statusBanner = if (stillPinned) {
                            "Owner verified. Complete Android unpin using Swipe Up & Hold or Back + Recents and enter your tablet lock PIN."
                        } else {
                            "App unpinned. Normal Android navigation is active."
                        }
                    },
                    modifier = Modifier.testTag("unpin_verify_confirm_btn")
                ) {
                    Text("Verify & Unpin")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnpinVerifyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Offline-first Samsung Galaxy (One UI) + Standard Android Unpin & Emergency Recovery Guide.
 * Embedded inside both [DeviceDisplayPinScreen] and [AppPinUnpinHelpDialog] (for Customer Display).
 */
@Composable
fun OfflineUnpinInstructionsContent(
    navMode: AndroidNavMode,
    isSamsung: Boolean,
    isMy: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (isMy) {
                "Samsung Galaxy (One UI) နှင့် Android Unpin နည်းလမ်းများ"
            } else {
                "Samsung Galaxy (One UI) & Android Unpin Instructions"
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
        )

        val detectedBadge = when (navMode) {
            AndroidNavMode.GESTURE -> "Detected on this tablet: Swipe Gesture Navigation"
            AndroidNavMode.THREE_BUTTON -> "Detected on this tablet: 3-Button Navigation"
            AndroidNavMode.UNKNOWN -> if (isSamsung) "Samsung Galaxy device detected" else "Standard Android navigation"
        }
        Surface(
            color = MmQrNeonBlue.copy(alpha = 0.12f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = detectedBadge,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MmQrNeonBlue,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        // 1. Samsung Galaxy Swipe Gesture Navigation
        InstructionStepCard(
            title = "1. Samsung Galaxy (One UI) — Swipe Gesture Navigation",
            highlighted = navMode == AndroidNavMode.GESTURE,
            body = "• Swipe up from the bottom edge of the screen and HOLD for 1–2 seconds.\n" +
                "• Release when Android shows 'App unpinned'.\n" +
                "• If Samsung 'Ask for PIN before unpinning' is turned on, unlock with your tablet PIN / pattern / fingerprint.",
            testTag = "unpin_guide_samsung_gesture"
        )

        // 2. Samsung Galaxy 3-Button Navigation
        InstructionStepCard(
            title = "2. Samsung Galaxy (One UI) — 3-Button Navigation",
            highlighted = navMode == AndroidNavMode.THREE_BUTTON,
            body = "• Touch and HOLD both the Recents ( ||| ) and Back ( < ) buttons at the same time for 2 seconds.\n" +
                "• Release when 'App unpinned' appears.\n" +
                "• Unlock the tablet with your device PIN / pattern if prompted.",
            testTag = "unpin_guide_samsung_3button"
        )

        // 3. Standard Android Tablets
        InstructionStepCard(
            title = "3. Standard Android Tablets (Pixel / Lenovo / Xiaomi)",
            highlighted = false,
            body = "• Gesture Navigation: Swipe up from bottom and hold.\n" +
                "• 3-Button Navigation: Touch and hold Back + Overview (square) simultaneously.",
            testTag = "unpin_guide_standard_android"
        )

        // 4. Emergency Exit & Recovery Guide
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("emergency_recovery_guide")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Emergency Exit & Recovery (Offline Safe)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Text(
                    text = "• To disable Screen Pinning permanently on Samsung: Android Settings -> Security and privacy -> More security settings -> Pin app -> OFF.\n" +
                        "• If a tablet ever becomes unresponsive while pinned, hold Power + Volume Down for 10 seconds to restart cleanly. All synced sales, pending MM QR payments, and saved carts remain safe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun InstructionStepCard(
    title: String,
    highlighted: Boolean,
    body: String,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) {
            EmeraldOk.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) EmeraldOk.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (highlighted) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = EmeraldOk,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Lightweight, offline-ready App Pin / Unpin & Safe Exit modal for the Customer Display tablet.
 * Guarantees the Customer Display user ALWAYS has offline access to Samsung/Android Unpin guides,
 * owner-approved Pinning, and clean Safe Exit.
 */
@Composable
fun CustomerDisplayPinUnpinDialog(
    activity: Activity?,
    hasOwnerPin: Boolean,
    ownerPinHash: String,
    ownerPinSalt: String,
    onDismiss: () -> Unit,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val navMode = remember(context) { ScreenPinningHelper.detectNavigationMode(context) }
    val isSamsung = remember { ScreenPinningHelper.isSamsungDevice() }
    var feedback by remember { mutableStateOf<String?>(null) }
    var showPinConfirm by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App Pin / Unpin & Safe Exit (Offline)") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("customer_pin_unpin_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val pinState = ScreenPinningHelper.getPinState(context)
                Text(
                    text = "Current Pin State: ${pinState.name}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                )

                if (!feedback.isNullOrBlank()) {
                    Text(
                        text = feedback!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (showPinConfirm) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Confirm App Pin: You can unpin anytime using Swipe Up & Hold (Gesture) or Back + Recents (3-Button).",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (hasOwnerPin) {
                                OutlinedTextField(
                                    value = pinInput,
                                    onValueChange = { pinInput = it.filter { c -> c.isDigit() }.take(6) },
                                    label = { Text("Owner PIN") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Button(
                                onClick = {
                                    if (hasOwnerPin && !OwnerPinSecurity.verifyPin(pinInput, ownerPinHash, ownerPinSalt)) {
                                        feedback = "Incorrect Owner PIN."
                                        return@Button
                                    }
                                    val started = ScreenPinningHelper.requestUserApprovedScreenPinning(activity)
                                    showPinConfirm = false
                                    feedback = if (started) {
                                        "Android Screen Pinning requested."
                                    } else {
                                        "Enable 'Pin app' in Android Security Settings first."
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Confirm & Pin Display")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                ScreenPinningHelper.requestUnpin(activity)
                                feedback = if (ScreenPinningHelper.isCurrentlyPinned(context)) {
                                    "Use the Samsung / Android native unpin gesture below."
                                } else {
                                    "Display is unpinned. Normal Android navigation is active."
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("customer_unpin_btn")
                        ) {
                            Text("Unpin")
                        }
                        OutlinedButton(
                            onClick = { showPinConfirm = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("customer_request_pin_btn")
                        ) {
                            Text("Pin App")
                        }
                    }
                }

                HorizontalDivider()

                OfflineUnpinInstructionsContent(
                    navMode = navMode,
                    isSamsung = isSamsung,
                    isMy = false
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onExitApp,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonOut),
                modifier = Modifier.testTag("customer_safe_exit_btn")
            ) {
                Text("Exit My POS")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
