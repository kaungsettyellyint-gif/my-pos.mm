package com.example.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.Branch
import com.example.data.Business
import com.example.data.BusinessMember
import com.example.data.StaffInvite
import com.example.data.UserRole
import com.example.dualpos.DualPosConnectionStatus
import com.example.i18n.AppLanguage
import com.example.i18n.LocalPosStrings
import com.example.ui.components.RolePillBadge
import com.example.ui.theme.MonoFontFamily

@Composable
fun BusinessSettingsScreen(
    business: Business?,
    branches: List<Branch>,
    members: List<BusinessMember>,
    invites: List<StaffInvite>,
    role: UserRole,
    language: AppLanguage,
    darkTheme: Boolean,
    isBusy: Boolean,
    isPreviewMode: Boolean = false,
    userEmail: String = "",
    currentUserUid: String = "",
    alwaysOnEnabled: Boolean = false,
    hasOwnerPin: Boolean = false,
    onLanguageSelected: (AppLanguage) -> Unit,
    onDarkThemeChanged: (Boolean) -> Unit,
    onUpdateBusiness: (
        name: String,
        type: String,
        address: String,
        phone: String,
        ownerName: String,
        taxRatePercent: Long,
        serviceChargePercent: Long
    ) -> Unit,
    onAddBranch: (name: String, address: String, phone: String) -> Unit,
    onInviteEmployee: (email: String) -> Unit,
    mmQrConfiguredCount: Int = 0,
    activeBranchMmQrConfigured: Boolean = false,
    onOpenMmQrSettings: () -> Unit = {},
    dualTabletEnabled: Boolean = false,
    dualTabletPairedName: String = "",
    dualPosConnectionStatus: DualPosConnectionStatus? = null,
    onOpenDualTabletSettings: () -> Unit = {},
    onOpenDeviceDisplayPinSettings: () -> Unit = {},
    onExportBusinessBackup: () -> Unit = {},
    onRequestSafeExit: () -> Unit = {},
    onCheckForAppUpdates: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val strings = LocalPosStrings.current
    val context = LocalContext.current
    val isOwner = role == UserRole.OWNER

    var bizName by remember(business) { mutableStateOf(business?.name.orEmpty()) }
    var bizType by remember(business) { mutableStateOf(business?.businessType.orEmpty()) }
    var bizAddress by remember(business) { mutableStateOf(business?.address.orEmpty()) }
    var bizPhone by remember(business) { mutableStateOf(business?.phone.orEmpty()) }
    var ownerName by remember(business) { mutableStateOf(business?.ownerName.orEmpty()) }
    var taxRateInput by remember(business) { mutableStateOf((business?.taxRatePercent ?: 0L).toString()) }
    var serviceRateInput by remember(business) { mutableStateOf((business?.serviceChargePercent ?: 0L).toString()) }

    var showAddBranchDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.settingsTitle,
                    style = MaterialTheme.typography.headlineSmall
                )
                RolePillBadge(role = role)
            }
        }

        if (isPreviewMode) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Preview,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${strings.previewModeBanner} • $userEmail",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = strings.previewModeHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Settings -> Device & Display -> App Pin / Unpin (Always Highly Visible & Works Offline)
        item {
            Card(
                onClick = onOpenDeviceDisplayPinSettings,
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, com.example.ui.theme.MmQrNeonBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_device_display_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = com.example.ui.theme.MmQrNeonBlue.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = "Device & Display App Pin / Unpin",
                                tint = com.example.ui.theme.MmQrNeonBlue,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (language == AppLanguage.MY) {
                                "Device & Display • App Pin / Unpin"
                            } else {
                                "Device & Display • App Pin / Unpin"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Always-On: ${if (alwaysOnEnabled) "ON" else "OFF"} • Owner PIN: ${if (hasOwnerPin) "Set" else "Off"} • Offline Unpin & Recovery Guide",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Google Account Ownership & Business Data Backup Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_google_account_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (language == AppLanguage.MY) {
                                    "Google Account ပိုင်ဆိုင်မှု နှင့် Backup"
                                } else {
                                    "Google Account Ownership & Backup"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = userEmail.ifBlank { business?.ownerEmail.orEmpty().ifBlank { "Google Account" } },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (business != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Owner UID: ${business.resolvedOwnerUid.ifBlank { currentUserUid }}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Business Status: ${business.status.ifBlank { "ACTIVE" }} • Cloud Synced to Your Google Account",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Your products, inventory, sales, and receipts belong exclusively to this Google Account and restore automatically after reinstall or on a new tablet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportBusinessBackup,
                            enabled = !isBusy && business != null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_export_backup_btn")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Backup")
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            enabled = !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_switch_account_btn")
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Switch Account")
                        }
                    }
                }
            }
        }

        // Dual Tablet POS & Customer Display Settings Card
        item {
            val isConnected = dualPosConnectionStatus == DualPosConnectionStatus.CONNECTED
            Card(
                onClick = onOpenDualTabletSettings,
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (isConnected) {
                        com.example.ui.theme.EmeraldOk
                    } else if (dualTabletEnabled) {
                        com.example.ui.theme.MmQrNeonBlue
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_dualpos_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = com.example.ui.theme.GoldPrimary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TabletMac,
                                contentDescription = "Dual Tablet POS",
                                tint = com.example.ui.theme.GoldPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (language == AppLanguage.MY) {
                                "Dual Tablet POS နှင့် Customer Display"
                            } else {
                                "Dual Tablet POS & Customer Display"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = when {
                                dualTabletPairedName.isNotBlank() ->
                                    "Paired: $dualTabletPairedName • ${dualPosConnectionStatus?.name ?: "READY"} • Thank You & Wallpaper"
                                dualTabletEnabled ->
                                    "Dual Tablet Mode ON • Pair Display & Thank You Screen"
                                else ->
                                    "Pair Customer Display, Idle Wallpaper & Thank You Screen"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Merchant MM QR Payment Settings Card
        item {
            Card(
                onClick = onOpenMmQrSettings,
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (activeBranchMmQrConfigured) {
                        com.example.ui.theme.MmQrNeonBlue
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_mmqr_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = com.example.ui.theme.MmQrNeonBlue.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = strings.mmQrSettingsTitle,
                                tint = com.example.ui.theme.MmQrNeonBlue,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = strings.mmQrSettingsTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = strings.mmQrSettingsSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        val posColors = com.example.ui.theme.LocalPosColors.current
                        Surface(
                            color = if (activeBranchMmQrConfigured) posColors.okBg else posColors.lowBg,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (activeBranchMmQrConfigured) {
                                    "${strings.mmQrConfiguredBadge} ($mmQrConfiguredCount)"
                                } else {
                                    strings.mmQrNotSetBadge
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (activeBranchMmQrConfigured) posColors.okText else posColors.lowText,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = strings.mmQrSettingsTitle,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Language & Dark Mode Preferences
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(strings.preferencesSection, style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.languageLabel, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = language == lang,
                                    onClick = { onLanguageSelected(lang) },
                                    label = { Text(lang.label) },
                                    modifier = Modifier.testTag("settings_lang_${lang.code}")
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.darkModeLabel, style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = darkTheme,
                            onCheckedChange = onDarkThemeChanged,
                            modifier = Modifier.testTag("settings_dark_mode_switch")
                        )
                    }
                }
            }
        }

        // Business Profile Card (including Tax & Service Charge rates)
        if (business != null) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(strings.businessProfileSection, style = MaterialTheme.typography.titleMedium)

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = strings.shareBusinessIdNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = business.id,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("Business ID", business.id))
                                        copiedFeedback = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Business ID")
                                }
                            }
                        }
                        if (copiedFeedback) {
                            Text(
                                text = "Copied Business ID",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        OutlinedTextField(
                            value = bizName,
                            onValueChange = { bizName = it },
                            label = { Text(strings.businessName) },
                            enabled = isOwner,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bizType,
                            onValueChange = { bizType = it },
                            label = { Text(strings.businessType) },
                            enabled = isOwner,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bizAddress,
                            onValueChange = { bizAddress = it },
                            label = { Text(strings.businessAddress) },
                            enabled = isOwner,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bizPhone,
                            onValueChange = { bizPhone = it },
                            label = { Text(strings.phoneNumber) },
                            enabled = isOwner,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ownerName,
                            onValueChange = { ownerName = it },
                            label = { Text(strings.ownerName) },
                            enabled = isOwner,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = taxRateInput,
                                onValueChange = { taxRateInput = it.filter { ch -> ch.isDigit() }.take(2) },
                                label = { Text(strings.taxRatePercentLabel) },
                                enabled = isOwner,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("settings_tax_rate_input")
                            )
                            OutlinedTextField(
                                value = serviceRateInput,
                                onValueChange = { serviceRateInput = it.filter { ch -> ch.isDigit() }.take(2) },
                                label = { Text(strings.serviceChargePercentLabel) },
                                enabled = isOwner,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("settings_service_rate_input")
                            )
                        }

                        if (isOwner) {
                            Button(
                                onClick = {
                                    onUpdateBusiness(
                                        bizName,
                                        bizType,
                                        bizAddress,
                                        bizPhone,
                                        ownerName,
                                        (taxRateInput.toLongOrNull() ?: 0L).coerceIn(0L, 50L),
                                        (serviceRateInput.toLongOrNull() ?: 0L).coerceIn(0L, 50L)
                                    )
                                },
                                enabled = !isBusy && bizName.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_save_business_btn")
                            ) {
                                Text(strings.saveChanges)
                            }
                        }
                    }
                }
            }
        }

        // Branches Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.branchesSection, style = MaterialTheme.typography.titleMedium)
                        if (isOwner) {
                            OutlinedButton(
                                onClick = { showAddBranchDialog = true },
                                modifier = Modifier.testTag("settings_add_branch_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.addBranch)
                            }
                        }
                    }
                    branches.forEach { branch ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(branch.name, style = MaterialTheme.typography.titleSmall)
                                if (branch.address.isNotBlank()) {
                                    Text(
                                        branch.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (branch.mainBranch) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        strings.mainBranchTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Staff & Invites Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.staffSection, style = MaterialTheme.typography.titleMedium)
                        if (isOwner) {
                            OutlinedButton(
                                onClick = { showInviteDialog = true },
                                modifier = Modifier.testTag("settings_invite_employee_btn")
                            ) {
                                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.inviteEmployee)
                            }
                        }
                    }
                    members.forEach { member ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    member.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            RolePillBadge(role = member.parsedRole)
                        }
                    }
                    if (invites.isNotEmpty()) {
                        HorizontalDivider()
                        invites.forEach { invite ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(invite.email, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    invite.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // App Version & Google Play In-App Updates Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.appUpdateCheckSection, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${strings.appName} v${com.example.BuildConfig.VERSION_NAME} (${com.example.BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = onCheckForAppUpdates,
                        modifier = Modifier.testTag("settings_check_updates_btn")
                    ) {
                        Icon(
                            Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.appUpdateCheckBtn)
                    }
                }
            }
        }

        // Safe Exit Application + Sign Out Buttons
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onRequestSafeExit,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("settings_exit_app_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (language == AppLanguage.MY) "My POS မှ ဘေးကင်းစွာ ထွက်မည် (Exit App)" else "Exit Application Safely",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("settings_sign_out_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isPreviewMode) strings.exitPreviewSession else strings.signOut,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showAddBranchDialog) {
        var bName by remember { mutableStateOf("") }
        var bAddress by remember { mutableStateOf("") }
        var bPhone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBranchDialog = false },
            title = { Text(strings.addBranch) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bName,
                        onValueChange = { bName = it },
                        label = { Text(strings.branchName) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bAddress,
                        onValueChange = { bAddress = it },
                        label = { Text(strings.businessAddress) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bPhone,
                        onValueChange = { bPhone = it },
                        label = { Text(strings.phoneNumber) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddBranch(bName, bAddress, bPhone)
                        showAddBranchDialog = false
                    },
                    enabled = bName.isNotBlank()
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddBranchDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showInviteDialog) {
        var email by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            title = { Text(strings.inviteEmployee) },
            text = {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(strings.employeeEmailLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("invite_employee_email_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onInviteEmployee(email)
                        showInviteDialog = false
                    },
                    enabled = email.contains("@")
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showInviteDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}
