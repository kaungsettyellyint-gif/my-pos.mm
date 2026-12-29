package com.example.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import com.example.R
import com.example.analytics.FinancialSummary
import com.example.data.Branch
import com.example.data.Business
import com.example.data.DailySalesPoint
import com.example.data.Product
import com.example.data.UserRole
import com.example.i18n.AppLanguage
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatMmk
import com.example.ui.DashboardMetrics
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.RolePillBadge
import com.example.ui.components.StockStatusBadge
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.LocalPosColors
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep

@Composable
fun DashboardScreen(
    business: Business?,
    branches: List<Branch>,
    activeBranch: Branch?,
    role: UserRole,
    metrics: DashboardMetrics,
    alertProducts: List<Product>,
    language: AppLanguage,
    darkTheme: Boolean,
    onSelectBranch: (String) -> Unit,
    onToggleLanguage: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenPos: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAddProduct: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenPendingMmQr: () -> Unit = {},
    analyticsSummary: FinancialSummary? = null,
    onOpenAnalyticsCenter: () -> Unit = {}
) {
    val strings = LocalPosStrings.current
    val posColors = LocalPosColors.current
    var showBranchMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Executive Navy & Gold Business Header
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = NavyDeep),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(NavyDeep, NavyDeep.copy(alpha = 0.92f), GoldPrimary.copy(alpha = 0.25f))
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_launcher_pos_clean),
                                    contentDescription = strings.appName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .testTag("dashboard_brand_logo")
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = business?.name?.ifBlank { strings.appName } ?: strings.appName,
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Box {
                                        Text(
                                            text = "${activeBranch?.name ?: "Main Branch"} ▾",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = GoldBright,
                                            modifier = Modifier.clickable(enabled = branches.size > 1) {
                                                showBranchMenu = true
                                            }
                                        )
                                        DropdownMenu(
                                            expanded = showBranchMenu,
                                            onDismissRequest = { showBranchMenu = false }
                                        ) {
                                            branches.forEach { branch ->
                                                DropdownMenuItem(
                                                    text = { Text(branch.name) },
                                                    onClick = {
                                                        onSelectBranch(branch.id)
                                                        showBranchMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    onClick = onToggleLanguage,
                                    color = GoldPrimary.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("dashboard_lang_toggle")
                                ) {
                                    Text(
                                        text = if (language == AppLanguage.MY) "EN" else "မြန်မာ",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = GoldBright,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("dashboard_theme_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                        contentDescription = strings.darkModeLabel,
                                        tint = GoldBright
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = strings.todaySales,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
                                )
                                Text(
                                    text = formatMmk(metrics.todaySalesMmk),
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = GoldBright,
                                    modifier = Modifier.testTag("dashboard_today_sales")
                                )
                            }
                            RolePillBadge(role = role)
                        }
                    }
                }
            }
        }

        // Executive Business Intelligence & Profit/Loss Entry Card
        item {
            val netProfit = analyticsSummary?.netProfitMmk ?: 0L
            val grossProfit = analyticsSummary?.grossProfitMmk ?: 0L
            val invCost = analyticsSummary?.inventoryValuationMmk ?: 0L
            val isLoss = analyticsSummary != null && !analyticsSummary.isProfitable
            val profitTint = if (isLoss) androidx.compose.ui.graphics.Color(0xFFF43F5E) else androidx.compose.ui.graphics.Color(0xFF16A34A)

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_bi_health_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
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
                            Icon(
                                imageVector = Icons.Rounded.Analytics,
                                contentDescription = null,
                                tint = GoldPrimary
                            )
                            Column {
                                Text(
                                    text = if (language == AppLanguage.MY) "စီးပွားရေး ခွဲခြမ်းစိတ်ဖြာမှု & P&L" else "Business Intelligence & P&L",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = if (language == AppLanguage.MY) "၃၀ ရက် အနှစ်ချုပ် • PDF / Excel / CSV / PNG" else "30-Day Snapshot • PDF / Excel / CSV / PNG",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = if (isLoss) Icons.Rounded.TrendingDown else Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = profitTint
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (isLoss) "Net Loss" else "Net Profit",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMmk(if (isLoss) analyticsSummary?.netLossMmk ?: 0L else netProfit),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = profitTint
                            )
                        }
                        Column {
                            Text("Gross Profit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = formatMmk(grossProfit),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Inventory Value", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = formatMmk(invCost),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    Button(
                        onClick = onOpenAnalyticsCenter,
                        colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = GoldBright),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_open_bi_center_btn")
                    ) {
                        Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (language == AppLanguage.MY) "အစီရင်ခံစာများ & Export စင်တာ ဖွင့်ရန်" else "Open Analytics, Purchases, Expenses & Exports",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Separated Daily Payment Report (Cash vs MM QR vs Pending vs Cancelled vs Refunds)
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_payment_breakdown_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.dailyCompletedSalesLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Surface(
                            onClick = onOpenPendingMmQr,
                            color = if (metrics.pendingMmQrCount > 0) posColors.lowBg else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("dashboard_pending_mmqr_chip")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PendingActions,
                                    contentDescription = strings.dailyPendingMmQrLabel,
                                    tint = if (metrics.pendingMmQrCount > 0) posColors.lowText else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${strings.dailyPendingMmQrLabel}: ${metrics.pendingMmQrCount}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (metrics.pendingMmQrCount > 0) posColors.lowText else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Daily Cash Sales
                        Surface(
                            color = posColors.okBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_cash_sales_tile")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Payments,
                                        contentDescription = strings.dailyCashSalesLabel,
                                        tint = posColors.okText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = strings.dailyCashSalesLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = posColors.okText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formatMmk(metrics.todayCashSalesMmk),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = posColors.okText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${metrics.todayCashCount} ${strings.totalTransactions}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = posColors.okText.copy(alpha = 0.8f)
                                )
                            }
                        }

                        // Daily MM QR Sales
                        Surface(
                            color = com.example.ui.theme.MmQrNeonBlue.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_mmqr_sales_tile")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCode2,
                                        contentDescription = strings.dailyMmQrSalesLabel,
                                        tint = com.example.ui.theme.MmQrNeonBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = strings.dailyMmQrSalesLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = com.example.ui.theme.MmQrNeonBlue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formatMmk(metrics.todayMmQrSalesMmk),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = com.example.ui.theme.MmQrNeonBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${metrics.todayMmQrCount} ${strings.totalTransactions}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = com.example.ui.theme.MmQrNeonBlue.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    // Dedicated Waiting-for-Sync indicator (strictly excluded from official completed sales totals)
                    if (metrics.waitingForSyncCount > 0) {
                        Surface(
                            onClick = onOpenPendingMmQr,
                            color = com.example.ui.theme.MmQrNeonBlue.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, com.example.ui.theme.MmQrNeonBlue.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_waiting_sync_strip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${strings.waitingForSyncSectionTitle}: ${metrics.waitingForSyncCount} (${formatMmk(metrics.waitingForSyncMmk)})",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = com.example.ui.theme.MmQrNeonBlue
                                    )
                                    Text(
                                        text = strings.waitingForSyncDisclaimer,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Non-completed summary strip (Pending MM QR, Cancelled, Refunds — excluded from completed revenue)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = onOpenPendingMmQr,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = strings.dailyPendingMmQrLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${metrics.pendingMmQrCount} • ${formatMmk(metrics.pendingMmQrMmk)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = posColors.lowText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = strings.dailyCancelledLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${metrics.cancelledPaymentsCount} • ${formatMmk(metrics.cancelledPaymentsMmk)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = strings.dailyRefundsLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${metrics.todayRefundsCount} • ${formatMmk(metrics.todayRefundsMmk)}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = posColors.outText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // KPI Grid (4-across on tablet/foldable, 2x2 on phone)
        item {
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 720.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiMetricCard(
                            title = strings.totalTransactions,
                            value = "${metrics.todayTransactions}",
                            icon = Icons.Rounded.ReceiptLong,
                            accentColor = posColors.goldAccent,
                            accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = strings.productsInStock,
                            value = "${metrics.totalUnitsInStock}",
                            subtitle = "${metrics.totalProductsCount} SKUs",
                            icon = Icons.Rounded.Inventory2,
                            accentColor = posColors.okText,
                            accentContainer = posColors.okBg,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = strings.lowStockProducts,
                            value = "${metrics.lowStockCount}",
                            icon = Icons.Rounded.WarningAmber,
                            accentColor = posColors.lowText,
                            accentContainer = posColors.lowBg,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = strings.outOfStockProducts,
                            value = "${metrics.outOfStockCount}",
                            icon = Icons.Rounded.ErrorOutline,
                            accentColor = posColors.outText,
                            accentContainer = posColors.outBg,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KpiMetricCard(
                                title = strings.totalTransactions,
                                value = "${metrics.todayTransactions}",
                                icon = Icons.Rounded.ReceiptLong,
                                accentColor = posColors.goldAccent,
                                accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = strings.productsInStock,
                                value = "${metrics.totalUnitsInStock}",
                                subtitle = "${metrics.totalProductsCount} SKUs",
                                icon = Icons.Rounded.Inventory2,
                                accentColor = posColors.okText,
                                accentContainer = posColors.okBg,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KpiMetricCard(
                                title = strings.lowStockProducts,
                                value = "${metrics.lowStockCount}",
                                icon = Icons.Rounded.WarningAmber,
                                accentColor = posColors.lowText,
                                accentContainer = posColors.lowBg,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = strings.outOfStockProducts,
                                value = "${metrics.outOfStockCount}",
                                icon = Icons.Rounded.ErrorOutline,
                                accentColor = posColors.outText,
                                accentContainer = posColors.outBg,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.quickActions,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        label = strings.openPos,
                        icon = Icons.Rounded.PointOfSale,
                        highlighted = true,
                        onClick = onOpenPos,
                        modifier = Modifier.weight(1f).testTag("quick_action_pos")
                    )
                    QuickActionTile(
                        label = strings.scanBarcode,
                        icon = Icons.Rounded.QrCodeScanner,
                        highlighted = false,
                        onClick = onOpenScanner,
                        modifier = Modifier.weight(1f).testTag("quick_action_scan")
                    )
                    if (role == UserRole.OWNER) {
                        QuickActionTile(
                            label = strings.addProduct,
                            icon = Icons.Rounded.AddBox,
                            highlighted = false,
                            onClick = onOpenAddProduct,
                            modifier = Modifier.weight(1f).testTag("quick_action_add_product")
                        )
                    } else {
                        QuickActionTile(
                            label = strings.navInventory,
                            icon = Icons.Rounded.Inventory2,
                            highlighted = false,
                            onClick = onOpenInventory,
                            modifier = Modifier.weight(1f).testTag("quick_action_inventory")
                        )
                    }
                }
            }
        }

        // Interactive Coca-Cola Demo Test Card (when 0 sales yet)
        if (metrics.todayTransactions == 0) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Payments,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = strings.demoWalkthroughTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(
                            text = strings.demoWalkthroughDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Button(
                            onClick = onOpenPos,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NavyDeep,
                                contentColor = GoldBright
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("dashboard_demo_checkout_btn")
                        ) {
                            Text(strings.startDemoCheckout)
                        }
                    }
                }
            }
        }

        // Daily Sales Summary Chart (Last 7 Days)
        item {
            DailySalesChartCard(
                title = strings.dailySalesSummary,
                subtitle = strings.last7Days,
                points = metrics.dailySummary
            )
        }

        // Low Stock & Out of Stock Alerts Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.stockAlerts,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (alertProducts.isNotEmpty()) {
                    Text(
                        text = strings.navInventory,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.clickable(onClick = onOpenInventory)
                    )
                }
            }
        }

        if (alertProducts.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(posColors.okBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = null,
                                tint = posColors.okText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = strings.allStockHealthy,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        } else {
            items(alertProducts.take(5), key = { it.id }) { prod ->
                Card(
                    onClick = onOpenInventory,
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductThumbnail(prod.imageUri, prod.name, size = 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = prod.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatMmk(prod.sellingPriceMmk),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StockStatusBadge(product = prod)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (highlighted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface
    val fg = if (highlighted) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        border = if (highlighted) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.height(84.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DailySalesChartCard(
    title: String,
    subtitle: String,
    points: List<DailySalesPoint>
) {
    val maxVal = (points.maxOfOrNull { it.totalMmk } ?: 0L).coerceAtLeast(1000L)
    val barColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
            ) {
                if (points.isEmpty()) return@Canvas
                val count = points.size
                val slotW = size.width / count
                val barW = (slotW * 0.48f).coerceAtMost(32.dp.toPx())

                points.forEachIndexed { idx, pt ->
                    val x = idx * slotW + (slotW - barW) / 2f
                    // Track background
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(x, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )
                    // Value bar
                    val ratio = (pt.totalMmk.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                    val h = if (pt.totalMmk > 0L) (size.height * ratio).coerceAtLeast(10.dp.toPx()) else 0f
                    if (h > 0f) {
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, size.height - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                points.forEach { pt ->
                    Text(
                        text = pt.dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
