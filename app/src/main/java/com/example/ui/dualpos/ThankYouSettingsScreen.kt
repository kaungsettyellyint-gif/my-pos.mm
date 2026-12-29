package com.example.ui.dualpos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.ThankYouAnimationIntensity
import com.example.dualpos.ThankYouAnimationStyle
import com.example.dualpos.ThankYouBackgroundTheme
import com.example.i18n.AppLanguage
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.GoldBright
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class ColorSwatchOption(
    val label: String,
    val hex: String,
    val color: Color
)

private val BORDER_SWATCHES = listOf(
    ColorSwatchOption("Neon Cyan", "#38BDF8", Color(0xFF38BDF8)),
    ColorSwatchOption("Electric Blue", "#3B82F6", Color(0xFF3B82F6)),
    ColorSwatchOption("Ice Aqua", "#22D3EE", Color(0xFF22D3EE)),
    ColorSwatchOption("Emerald Glow", "#34D399", Color(0xFF34D399)),
    ColorSwatchOption("Royal Gold", "#F4C430", Color(0xFFF4C430))
)

private val TEXT_SWATCHES = listOf(
    ColorSwatchOption("Crisp White", "#FFFFFF", Color(0xFFFFFFFF)),
    ColorSwatchOption("Ice Cyan", "#E0F2FE", Color(0xFFE0F2FE)),
    ColorSwatchOption("Soft Gold", "#FEF3C7", Color(0xFFFEF3C7)),
    ColorSwatchOption("Mint White", "#D1FAE5", Color(0xFFD1FAE5))
)

private val QUICK_DURATION_PRESETS = listOf(2, 3, 5, 7, 10)

/**
 * PART 7 — Owner Settings → Customer Display → Thank You Screen.
 *
 * Allows the business owner to customize:
 * - Myanmar Thank-You Message
 * - English Thank-You Message
 * - Display Duration (presets: 2s, 3s, 5s, 7s, 10s + custom 1–15 seconds; default 3s)
 * - Store Logo & Business Name visibility
 * - Success Animation Style, Background Theme, Neon Border Color, Text Color, Animation Intensity
 * - Safe Full-Screen Live Preview (creates ZERO real sales or payments)
 * - Persist per (businessId, branchId) and sync in real time to paired Customer Display tablets
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThankYouSettingsScreen(
    storeName: String,
    branchName: String,
    language: AppLanguage,
    currentSettings: CustomerDisplaySettings?,
    isBusy: Boolean,
    onClose: () -> Unit,
    onSave: (CustomerDisplaySettings) -> Unit
) {
    BackHandler(onBack = onClose)

    val isMy = language == AppLanguage.MY
    val base = currentSettings ?: CustomerDisplaySettings()

    var myanmarMessage by remember(base.thankYouMessageMy) {
        mutableStateOf(base.resolvedThankYouMy)
    }
    var englishMessage by remember(base.thankYouMessageEn) {
        mutableStateOf(base.resolvedThankYouEn)
    }
    var durationSec by remember(base.thankYouDurationSec) {
        mutableIntStateOf(base.effectiveThankYouDurationSec)
    }
    var showStoreLogo by remember(base.thankYouShowStoreLogo) {
        mutableStateOf(base.thankYouShowStoreLogo)
    }
    var showBusinessName by remember(base.thankYouShowBusinessName) {
        mutableStateOf(base.thankYouShowBusinessName)
    }
    var animStyle by remember(base.thankYouAnimationStyle) {
        mutableStateOf(base.parsedThankYouAnimationStyle)
    }
    var bgTheme by remember(base.thankYouBackgroundTheme) {
        mutableStateOf(base.parsedThankYouBackgroundTheme)
    }
    var borderColorHex by remember(base.thankYouBorderColorHex) {
        mutableStateOf(base.thankYouBorderColorHex.ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_BORDER_HEX })
    }
    var textColorHex by remember(base.thankYouTextColorHex) {
        mutableStateOf(base.thankYouTextColorHex.ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_TEXT_HEX })
    }
    var animIntensity by remember(base.thankYouAnimationIntensity) {
        mutableStateOf(base.parsedThankYouAnimationIntensity)
    }

    var showPreviewDialog by remember { mutableStateOf(false) }

    val draftSettings = base.copy(
        storeName = base.storeName.ifBlank { storeName },
        thankYouMessageMy = myanmarMessage.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_MY },
        thankYouMessageEn = englishMessage.trim().ifBlank { CustomerDisplaySettings.DEFAULT_THANK_YOU_EN },
        thankYouDurationSec = durationSec.coerceIn(
            CustomerDisplaySettings.MIN_THANK_YOU_DURATION_SEC,
            CustomerDisplaySettings.MAX_THANK_YOU_DURATION_SEC
        ),
        returnToIdleDelaySec = durationSec.coerceIn(
            CustomerDisplaySettings.MIN_THANK_YOU_DURATION_SEC,
            CustomerDisplaySettings.MAX_THANK_YOU_DURATION_SEC
        ),
        thankYouShowStoreLogo = showStoreLogo,
        thankYouShowBusinessName = showBusinessName,
        thankYouAnimationStyle = animStyle.name,
        thankYouBackgroundTheme = bgTheme.name,
        thankYouBorderColorHex = borderColorHex,
        thankYouTextColorHex = textColorHex,
        thankYouAnimationIntensity = animIntensity.name
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isMy) "ကျေးဇူးတင်ကြောင်း စာမျက်နှာ ဆက်တင်" else "Thank You Screen Settings",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Customer Display • $branchName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("thankyou_settings_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = { showPreviewDialog = true },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("thankyou_preview_btn")
                    ) {
                        Icon(Icons.Rounded.Preview, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isMy) "အစမ်းကြည့်" else "Preview")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("thankyou_settings_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Live Mini Preview Banner
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyDeep),
                    border = BorderStroke(1.5.dp, MmQrLightCyan.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isMy) "ငွေပေးချေပြီး ကျေးဇူးတင်စာ (Real-Time Sync)" else "Post-Payment Thank You Display",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MmQrLightCyan
                            )
                            Text(
                                text = draftSettings.resolvedThankYouMy,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = CrispWhite
                            )
                            Text(
                                text = "${draftSettings.resolvedThankYouEn} • ${draftSettings.effectiveThankYouDurationSec}s",
                                style = MaterialTheme.typography.bodySmall,
                                color = CrispWhite.copy(alpha = 0.78f)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(
                            onClick = { showPreviewDialog = true },
                            border = BorderStroke(1.dp, MmQrLightCyan),
                            modifier = Modifier.testTag("thankyou_card_preview_btn")
                        ) {
                            Text(
                                text = if (isMy) "အပြည့်ကြည့်" else "Full Preview",
                                color = MmQrLightCyan
                            )
                        }
                    }
                }
            }

            // 2. Custom Myanmar & English Thank-You Messages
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
                            text = if (isMy) "ကျေးဇူးတင်စကား စာသားများ" else "Thank You Messages",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        OutlinedTextField(
                            value = myanmarMessage,
                            onValueChange = { myanmarMessage = it.take(240) },
                            label = { Text("Myanmar Thank-You Message (မြန်မာ)") },
                            placeholder = { Text(CustomerDisplaySettings.DEFAULT_THANK_YOU_MY) },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("thankyou_my_input")
                        )
                        OutlinedTextField(
                            value = englishMessage,
                            onValueChange = { englishMessage = it.take(240) },
                            label = { Text("English Thank-You Message") },
                            placeholder = { Text(CustomerDisplaySettings.DEFAULT_THANK_YOU_EN) },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("thankyou_en_input")
                        )
                    }
                }
            }

            // 3. Display Duration (Default 3s, Presets 2/3/5/7/10s + Custom 1–15s)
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Timer, contentDescription = null, tint = MmQrNeonBlue)
                                Text(
                                    text = if (isMy) "ပြသမည့် အချိန်ကြာမြင့်ချိန်" else "Display Duration (Auto-Return to Idle)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MmQrNeonBlue.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "${durationSec}s",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.ExtraBold
                                    ),
                                    color = MmQrNeonBlue,
                                    modifier = Modifier
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("thankyou_duration_value")
                                )
                            }
                        }

                        Text(
                            text = if (isMy) {
                                "ငွေပေးချေမှု အတည်ပြုပြီးမှသာ ဤအချိန်အတိုင်း ပြသပြီး Idle Wallpaper သို့ အလိုအလျောက် ပြန်သွားပါမည်။ (မူလ 3 စက္ကန့်)"
                            } else {
                                "Starts ONLY after server-confirmed payment completion, then returns automatically to Idle Wallpaper. Default: 3 seconds."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(QUICK_DURATION_PRESETS) { sec ->
                                FilterChip(
                                    selected = durationSec == sec,
                                    onClick = { durationSec = sec },
                                    label = {
                                        Text(if (sec == 3) "3s (Default)" else "${sec}s")
                                    },
                                    modifier = Modifier.testTag("thankyou_duration_chip_$sec")
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isMy) {
                                    "စိတ်ကြိုက်အချိန် (1 – 15 စက္ကန့်): $durationSec စက္ကန့်"
                                } else {
                                    "Custom Duration (1 – 15 seconds): ${durationSec}s"
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = durationSec.toFloat(),
                                onValueChange = { durationSec = it.roundToInt().coerceIn(1, 15) },
                                valueRange = 1f..15f,
                                steps = 13,
                                modifier = Modifier.testTag("thankyou_custom_duration_slider")
                            )
                        }
                    }
                }
            }

            // 4. Branding Visibility Toggles (Store Logo & Business Name)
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Visibility, contentDescription = null, tint = MmQrNeonBlue)
                            Text(
                                text = if (isMy) "ဆိုင်အမှတ်တံဆိပ် ပြသမှု" else "Store Branding Visibility",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMy) "ဆိုင်လိုဂို ပြသမည်" else "Show Store Logo",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Display your uploaded store logo on the Thank-You screen",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = showStoreLogo,
                                onCheckedChange = { showStoreLogo = it },
                                modifier = Modifier.testTag("thankyou_show_logo_switch")
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMy) "ဆိုင်အမည် ပြသမည်" else "Show Business Name",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Display \"$storeName\" on the Thank-You confirmation card",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = showBusinessName,
                                onCheckedChange = { showBusinessName = it },
                                modifier = Modifier.testTag("thankyou_show_business_name_switch")
                            )
                        }
                    }
                }
            }

            // 5. Visual Styling: Background Theme, Animation Style, Intensity & Neon Colors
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MmQrNeonBlue)
                            Text(
                                text = if (isMy) "Animation နှင့် Neon Navy ဒီဇိုင်း" else "Animation & Neon Navy Theme",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        // Background Theme Selector
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (isMy) "နောက်ခံ Theme" else "Background Theme",
                                style = MaterialTheme.typography.labelLarge
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(ThankYouBackgroundTheme.entries) { theme ->
                                    val selected = bgTheme == theme
                                    val top = Color(android.graphics.Color.parseColor(theme.topHex))
                                    val mid = Color(android.graphics.Color.parseColor(theme.midHex))
                                    Surface(
                                        onClick = { bgTheme = theme },
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MmQrLightCyan else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.testTag("thankyou_bg_theme_${theme.name}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .background(Brush.horizontalGradient(listOf(top, mid)))
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MmQrLightCyan,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Text(
                                                text = if (isMy) theme.labelMy else theme.labelEn,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = CrispWhite
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Success Animation Style
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isMy) "အမှန်ခြစ် Animation ပုံစံ" else "Success Animation Style",
                                style = MaterialTheme.typography.labelLarge
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ThankYouAnimationStyle.entries) { style ->
                                    FilterChip(
                                        selected = animStyle == style,
                                        onClick = { animStyle = style },
                                        label = { Text(if (isMy) style.labelMy else style.labelEn) },
                                        modifier = Modifier.testTag("thankyou_anim_style_${style.name}")
                                    )
                                }
                            }
                        }

                        // Animation Intensity
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isMy) "Animation ပြင်းအား" else "Animation Intensity",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThankYouAnimationIntensity.entries.forEach { level ->
                                    FilterChip(
                                        selected = animIntensity == level,
                                        onClick = { animIntensity = level },
                                        label = { Text(if (isMy) level.labelMy else level.labelEn) },
                                        modifier = Modifier.testTag("thankyou_intensity_${level.name}")
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        // Neon Border Color Swatches
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.ColorLens, contentDescription = null, tint = MmQrNeonBlue, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (isMy) "Neon ဘောင်အရောင်" else "Neon Border Accent Color",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(BORDER_SWATCHES) { swatch ->
                                ColorSwatchChip(
                                    swatch = swatch,
                                    selected = borderColorHex.equals(swatch.hex, ignoreCase = true),
                                    onClick = { borderColorHex = swatch.hex },
                                    testTag = "thankyou_border_${swatch.hex.removePrefix("#")}"
                                )
                            }
                        }

                        // Text Color Swatches
                        Text(
                            text = if (isMy) "စာသားအရောင်" else "Message Text Color",
                            style = MaterialTheme.typography.labelLarge
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(TEXT_SWATCHES) { swatch ->
                                ColorSwatchChip(
                                    swatch = swatch,
                                    selected = textColorHex.equals(swatch.hex, ignoreCase = true),
                                    onClick = { textColorHex = swatch.hex },
                                    testTag = "thankyou_text_${swatch.hex.removePrefix("#")}"
                                )
                            }
                        }
                    }
                }
            }

            // 6. Save & Reset Actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            myanmarMessage = CustomerDisplaySettings.DEFAULT_THANK_YOU_MY
                            englishMessage = CustomerDisplaySettings.DEFAULT_THANK_YOU_EN
                            durationSec = CustomerDisplaySettings.DEFAULT_THANK_YOU_DURATION_SEC
                            showStoreLogo = true
                            showBusinessName = true
                            animStyle = ThankYouAnimationStyle.NEON_RING_CHECK
                            bgTheme = ThankYouBackgroundTheme.DEEP_NAVY_NEON
                            borderColorHex = CustomerDisplaySettings.DEFAULT_THANK_YOU_BORDER_HEX
                            textColorHex = CustomerDisplaySettings.DEFAULT_THANK_YOU_TEXT_HEX
                            animIntensity = ThankYouAnimationIntensity.BALANCED
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("thankyou_reset_btn")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isMy) "မူလအတိုင်း" else "Reset")
                    }

                    Button(
                        onClick = { onSave(draftSettings) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("thankyou_save_btn")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isMy) "သိမ်းဆည်းပြီး Display သို့ Sync မည်" else "Save & Sync to Display")
                    }
                }
            }
        }
    }

    // Safe Full-Screen Live Preview Dialog (never creates a real sale or payment!)
    if (showPreviewDialog) {
        var previewCountdown by remember(durationSec) { mutableIntStateOf(durationSec) }
        LaunchedEffect(showPreviewDialog, durationSec) {
            previewCountdown = durationSec
            while (previewCountdown > 0) {
                delay(1_000L)
                previewCountdown -= 1
            }
            showPreviewDialog = false
        }

        Dialog(
            onDismissRequest = { showPreviewDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                CustomerThankYouView(
                    storeName = storeName.ifBlank { "My POS" },
                    settings = draftSettings,
                    paidAmountMmk = 25_000L,
                    receiptNumber = "PREVIEW-DEMO",
                    countdownSec = previewCountdown,
                    isPreviewMode = true,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    onClick = { showPreviewDialog = false },
                    shape = RoundedCornerShape(999.dp),
                    color = NavyDeep.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, GoldBright),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp)
                        .testTag("thankyou_close_preview_btn")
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
}

@Composable
private fun ColorSwatchChip(
    swatch: ColorSwatchOption,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MmQrNeonBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MmQrNeonBlue else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(swatch.color)
            )
            Text(
                text = swatch.label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            )
        }
    }
}
