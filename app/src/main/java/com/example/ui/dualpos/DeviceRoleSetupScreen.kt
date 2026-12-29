package com.example.ui.dualpos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.dualpos.DeviceRole
import com.example.i18n.AppLanguage
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.NavyContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurface

/**
 * First-launch Device Role configuration screen for Dual-Tablet My POS.
 * Clearly separates:
 * - Device 1: Owner POS Device (Full checkout, products, barcode scanner, payments, inventory, reports)
 * - Device 2: Customer Display Device (Always-On customer-facing display, wallpaper, live cart, MM QR)
 */
@Composable
fun DeviceRoleSetupScreen(
    language: AppLanguage,
    onToggleLanguage: () -> Unit,
    onSelectRole: (DeviceRole) -> Unit
) {
    val isMy = language == AppLanguage.MY

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NavyDeep, NavySurface, Color(0xFF0A1424))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            val isWideTablet = maxWidth >= 720.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 1040.dp)
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header with language switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFFFD100),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_launcher_pos_clean),
                                contentDescription = "My POS",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column {
                            Text(
                                text = "My POS",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = CrispWhite
                            )
                            Text(
                                text = if (isMy) "Dual-Tablet Retail POS စနစ်" else "Dual-Tablet Retail POS System",
                                style = MaterialTheme.typography.labelMedium,
                                color = GoldBright
                            )
                        }
                    }

                    Surface(
                        onClick = onToggleLanguage,
                        shape = RoundedCornerShape(999.dp),
                        color = NavyContainer,
                        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("role_setup_language_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = "Switch Language",
                                tint = GoldBright,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isMy) "English" else "မြန်မာ",
                                style = MaterialTheme.typography.labelLarge,
                                color = CrispWhite
                            )
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                Text(
                    text = if (isMy) {
                        "ဤစက်၏ အသုံးပြုမည့်အခန်းကဏ္ဍကို ရွေးချယ်ပါ"
                    } else {
                        "Select This Device's Role"
                    },
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = CrispWhite,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isMy) {
                        "ဆိုင်တစ်ဆိုင်တည်းတွင် Owner POS တက်ဘလက် နှင့် Customer Display တက်ဘလက် ၂ လုံးကို တိုက်ရိုက်ချိတ်ဆက်အသုံးပြုနိုင်ပါသည်။"
                    } else {
                        "Run two synchronized tablets at your counter — an Owner POS terminal and a dedicated Always-On Customer Display."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = CrispWhite.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 680.dp)
                )

                Spacer(Modifier.height(28.dp))

                if (isWideTablet) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        RoleOptionCard(
                            title = if (isMy) "Owner POS Device" else "Owner POS Device",
                            subtitle = if (isMy) "ဆိုင်ရှင် / ငွေကိုင် စက် (အဓိက POS)" else "Cashier & Owner Retail Terminal",
                            icon = Icons.Rounded.PointOfSale,
                            accentColor = GoldBright,
                            highlights = if (isMy) listOf(
                                "ကုန်ပစ္စည်း ဘားကုဒ်စကန်ဖတ်ခြင်း နှင့် စျေးဝယ်ခြင်းစီမံခြင်း",
                                "ငွေသား (Cash) နှင့် Myanmar MM QR ငွေပေးချေမှု အတည်ပြုခြင်း",
                                "ကုန်လက်ကျန်၊ အရောင်းမှတ်တမ်း နှင့် Customer Display ချိတ်ဆက်ခြင်း"
                            ) else listOf(
                                "Full barcode scanning, cart pricing & discount control",
                                "Cash & Myanmar MM QR payment verification",
                                "Inventory, sales reports & Customer Display pairing"
                            ),
                            buttonLabel = if (isMy) "Owner POS အဖြစ် စတင်မည်" else "Continue as Owner POS",
                            testTag = "role_select_owner_pos",
                            onClick = { onSelectRole(DeviceRole.OWNER_POS) },
                            modifier = Modifier.weight(1f)
                        )

                        RoleOptionCard(
                            title = "Customer Display Device",
                            subtitle = if (isMy) "ဝယ်ယူသူဘက် မျက်နှာပြင် (အမြဲဖွင့်ထားမည့် Display)" else "Always-On Customer-Facing Display",
                            icon = Icons.Rounded.TabletMac,
                            accentColor = MmQrLightCyan,
                            highlights = if (isMy) listOf(
                                "အားလပ်ချိန်တွင် ဆိုင်လိုဂို၊ Wallpaper နှင့် ကြိုဆိုစာ ပြသခြင်း",
                                "ကုန်ပစ္စည်းစာရင်း နှင့် စုစုပေါင်းကျသင့်ငွေကို တိုက်ရိုက်ပြသခြင်း",
                                "MM QR ပေးချေမှုတွင် ဆိုင်၏ QR ပုံအစစ်ကို ရှင်းလင်းစွာ ပြသခြင်း"
                            ) else listOf(
                                "Store-branded idle wallpaper, logo, welcome banner & live clock",
                                "Live cart items, prices & MMK total synced in real time",
                                "Displays exact merchant MM QR image — zero admin access"
                            ),
                            buttonLabel = if (isMy) "Customer Display အဖြစ် စတင်မည်" else "Continue as Customer Display",
                            testTag = "role_select_customer_display",
                            onClick = { onSelectRole(DeviceRole.CUSTOMER_DISPLAY) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RoleOptionCard(
                            title = "Owner POS Device",
                            subtitle = if (isMy) "ဆိုင်ရှင် / ငွေကိုင် စက် (အဓိက POS)" else "Cashier & Owner Retail Terminal",
                            icon = Icons.Rounded.PointOfSale,
                            accentColor = GoldBright,
                            highlights = if (isMy) listOf(
                                "ကုန်ပစ္စည်း ဘားကုဒ်စကန်ဖတ်ခြင်း နှင့် စျေးဝယ်ခြင်းစီမံခြင်း",
                                "ငွေသား (Cash) နှင့် Myanmar MM QR ငွေပေးချေမှု အတည်ပြုခြင်း",
                                "ကုန်လက်ကျန်၊ အရောင်းမှတ်တမ်း နှင့် Customer Display ချိတ်ဆက်ခြင်း"
                            ) else listOf(
                                "Full barcode scanning, cart pricing & discount control",
                                "Cash & Myanmar MM QR payment verification",
                                "Inventory, sales reports & Customer Display pairing"
                            ),
                            buttonLabel = if (isMy) "Owner POS အဖြစ် စတင်မည်" else "Continue as Owner POS",
                            testTag = "role_select_owner_pos",
                            onClick = { onSelectRole(DeviceRole.OWNER_POS) },
                            modifier = Modifier.fillMaxWidth()
                        )

                        RoleOptionCard(
                            title = "Customer Display Device",
                            subtitle = if (isMy) "ဝယ်ယူသူဘက် မျက်နှာပြင် (အမြဲဖွင့်ထားမည့် Display)" else "Always-On Customer-Facing Display",
                            icon = Icons.Rounded.TabletMac,
                            accentColor = MmQrLightCyan,
                            highlights = if (isMy) listOf(
                                "အားလပ်ချိန်တွင် ဆိုင်လိုဂို၊ Wallpaper နှင့် ကြိုဆိုစာ ပြသခြင်း",
                                "ကုန်ပစ္စည်းစာရင်း နှင့် စုစုပေါင်းကျသင့်ငွေကို တိုက်ရိုက်ပြသခြင်း",
                                "MM QR ပေးချေမှုတွင် ဆိုင်၏ QR ပုံအစစ်ကို ရှင်းလင်းစွာ ပြသခြင်း"
                            ) else listOf(
                                "Store-branded idle wallpaper, logo, welcome banner & live clock",
                                "Live cart items, prices & MMK total synced in real time",
                                "Displays exact merchant MM QR image — zero admin access"
                            ),
                            buttonLabel = if (isMy) "Customer Display အဖြစ် စတင်မည်" else "Continue as Customer Display",
                            testTag = "role_select_customer_display",
                            onClick = { onSelectRole(DeviceRole.CUSTOMER_DISPLAY) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    text = if (isMy) {
                        "စက်အခန်းကဏ္ဍကို Settings > Dual Tablet POS မှတစ်ဆင့် အချိန်မရွေး ပြန်လည်ပြောင်းလဲနိုင်ပါသည်။"
                    } else {
                        "You can change this device role anytime inside Settings > Dual Tablet POS."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = CrispWhite.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun RoleOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    highlights: List<String>,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = NavyContainer.copy(alpha = 0.92f)),
        border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = CrispWhite
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = accentColor
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                highlights.forEach { bullet ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldOk,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CrispWhite.copy(alpha = 0.88f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = NavyDeep
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag(testTag)
            ) {
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
