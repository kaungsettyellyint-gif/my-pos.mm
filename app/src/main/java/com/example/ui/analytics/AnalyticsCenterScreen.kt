package com.example.ui.analytics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsDatePreset
import com.example.analytics.AnalyticsFilter
import com.example.analytics.BusinessAnalyticsReport
import com.example.analytics.BusinessReportType
import com.example.analytics.ProductAnalyticsRow
import com.example.analytics.ReportExporter
import com.example.data.Branch
import com.example.data.Business
import com.example.data.ExpenseCategory
import com.example.data.OperatingExpense
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.Purchase
import com.example.data.PurchaseItem
import com.example.data.Supplier
import com.example.data.UserRole
import com.example.i18n.AppLanguage
import com.example.i18n.formatMmk
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AnalyticsSubTab(val labelEn: String, val labelMy: String) {
    EXECUTIVE("Executive", "အနှစ်ချုပ်"),
    CHARTS("Charts", "ဂရပ်များ"),
    PROFIT_LOSS("P&L", "အမြတ်/အရှုံး"),
    PRODUCTS("Products", "ကုန်ပစ္စည်း"),
    PURCHASES("Purchases", "ဝယ်ယူမှု"),
    EXPENSES("Expenses", "ကုန်ကျစရိတ်"),
    EXPORTS("Export Center", "ထုတ်ယူရန်")
}

private enum class ExportFormatOption(val mimeType: String) {
    PDF("application/pdf"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    CSV("text/csv"),
    PNG("image/png")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsCenterScreen(
    business: Business,
    branches: List<Branch>,
    products: List<Product>,
    suppliers: List<Supplier>,
    purchases: List<Purchase>,
    expenses: List<OperatingExpense>,
    role: UserRole,
    language: AppLanguage,
    filter: AnalyticsFilter,
    report: BusinessAnalyticsReport,
    onUpdateFilter: ((AnalyticsFilter) -> AnalyticsFilter) -> Unit,
    onRecordPurchase: (
        supplierId: String?,
        supplierName: String,
        invoiceNumber: String,
        items: List<PurchaseItem>,
        paidAmountMmk: Long,
        notes: String
    ) -> Unit,
    onSettlePurchasePayment: (purchaseId: String, additionalPaymentMmk: Long) -> Unit,
    onAddSupplier: (name: String, contactName: String, phone: String, email: String, address: String, notes: String) -> Unit,
    onAddExpense: (category: ExpenseCategory, title: String, amountMmk: Long, paymentMethod: PaymentMethod, notes: String) -> Unit,
    onDeleteExpense: (expenseId: String) -> Unit,
    onStatusMessage: (String, Boolean) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isMy = language == AppLanguage.MY

    var selectedTab by remember { mutableStateOf(AnalyticsSubTab.EXECUTIVE) }
    var selectedProductBucket by remember { mutableStateOf("BEST") }
    var selectedReportType by remember { mutableStateOf(BusinessReportType.COMPLETE_BUSINESS_SUMMARY) }
    var showPurchaseDialog by remember { mutableStateOf(false) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var showSupplierDialog by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    val canEditFinance = role == UserRole.OWNER || role == UserRole.MANAGER
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }

    fun triggerExport(format: ExportFormatOption) {
        if (isExporting) return
        scope.launch {
            isExporting = true
            val result = withContext(Dispatchers.IO) {
                when (format) {
                    ExportFormatOption.PDF -> ReportExporter.exportPdf(
                        context = context,
                        business = business,
                        reportType = selectedReportType,
                        report = report,
                        language = language
                    )
                    ExportFormatOption.XLSX -> ReportExporter.exportXlsx(
                        context = context,
                        business = business,
                        reportType = selectedReportType,
                        report = report,
                        language = language
                    )
                    ExportFormatOption.CSV -> ReportExporter.exportCsv(
                        context = context,
                        business = business,
                        reportType = selectedReportType,
                        report = report,
                        language = language
                    )
                    ExportFormatOption.PNG -> ReportExporter.exportChartPng(
                        context = context,
                        business = business,
                        reportType = selectedReportType,
                        report = report,
                        language = language
                    )
                }
            }
            isExporting = false
            result.onSuccess { file ->
                ReportExporter.shareFile(
                    context = context,
                    file = file,
                    mimeType = format.mimeType,
                    title = "Share ${selectedReportType.labelEn} (${format.name})"
                )
                onStatusMessage("Exported ${file.name}", false)
            }.onFailure { err ->
                onStatusMessage("Export failed: ${err.localizedMessage ?: "Unknown error"}", true)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isMy) "စီးပွားရေး ခွဲခြမ်းစိတ်ဖြာမှု စင်တာ" else "Business Intelligence Center",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${business.name} • ${dateFmt.format(Date(report.window.startMs))} – ${dateFmt.format(Date(report.window.endMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldBright,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("bi_center_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (canEditFinance) {
                        IconButton(
                            onClick = { showPurchaseDialog = true },
                            modifier = Modifier.testTag("bi_quick_add_purchase_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Record Purchase")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NavyDeep,
                    titleContentColor = Color.White,
                    navigationIconContentColor = GoldBright,
                    actionIconContentColor = GoldBright
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 720.dp

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnalyticsDatePreset.entries.filter { it != AnalyticsDatePreset.CUSTOM }.forEach { preset ->
                        FilterChip(
                            selected = filter.datePreset == preset,
                            onClick = { onUpdateFilter { it.copy(datePreset = preset) } },
                            label = { Text(if (isMy) preset.labelMy else preset.labelEn) },
                            modifier = Modifier.testTag("bi_preset_${preset.name.lowercase(Locale.US)}")
                        )
                    }
                }

                if (branches.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filter.branchId == null,
                            onClick = { onUpdateFilter { it.copy(branchId = null) } },
                            label = { Text("All Branches") }
                        )
                        branches.forEach { branch ->
                            FilterChip(
                                selected = filter.branchId == branch.id,
                                onClick = { onUpdateFilter { it.copy(branchId = branch.id) } },
                                label = { Text(branch.name) }
                            )
                        }
                    }
                }

                ScrollableTabRow(
                    selectedTabIndex = selectedTab.ordinal,
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    AnalyticsSubTab.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            text = { Text(if (isMy) tab.labelMy else tab.labelEn, fontWeight = FontWeight.SemiBold) },
                            modifier = Modifier.testTag("bi_tab_${tab.name.lowercase(Locale.US)}")
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("bi_content_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (selectedTab) {
                        AnalyticsSubTab.EXECUTIVE -> {
                            item { FinancialHeroBanner(report = report, isMy = isMy) }
                            item { ExecutiveKpiGrid(report = report, isWide = isWide) }
                            item {
                                if (isWide) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        SalesProfitTrendChartCard(
                                            title = "Sales, Gross Profit & Purchases",
                                            subtitle = "Completed sales only (Pending MM QR excluded)",
                                            points = report.trendBuckets,
                                            modifier = Modifier.weight(1.4f)
                                        )
                                        PaymentMixDonutCard(
                                            title = "Payment Method Mix",
                                            breakdowns = report.paymentMethodBreakdown,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        SalesProfitTrendChartCard(
                                            title = "Sales, Gross Profit & Purchases",
                                            subtitle = "Completed sales only (Pending MM QR excluded)",
                                            points = report.trendBuckets
                                        )
                                        PaymentMixDonutCard(
                                            title = "Payment Method Mix",
                                            breakdowns = report.paymentMethodBreakdown
                                        )
                                    }
                                }
                            }
                            item {
                                ProductRankingBarsCard(
                                    title = "Top Profit Generators",
                                    rows = report.highestProfitProducts
                                )
                            }
                        }

                        AnalyticsSubTab.CHARTS -> {
                            item {
                                SalesProfitTrendChartCard(
                                    title = "Revenue vs Gross Profit vs Stock Purchases",
                                    subtitle = "Period comparison: ${"%.1f".format(report.summary.salesChangePercent)}% Net Sales",
                                    points = report.trendBuckets
                                )
                            }
                            item {
                                PaymentMixDonutCard(
                                    title = "Completed Sales by Payment Method",
                                    breakdowns = report.paymentMethodBreakdown
                                )
                            }
                            item {
                                ProductRankingBarsCard(
                                    title = "Best Selling Products (Revenue)",
                                    rows = report.bestSellingProducts,
                                    metricLabel = "Net Revenue",
                                    useRevenue = true
                                )
                            }
                            item {
                                ProductRankingBarsCard(
                                    title = "Highest Profit Products",
                                    rows = report.highestProfitProducts,
                                    metricLabel = "Gross Profit",
                                    useRevenue = false
                                )
                            }
                        }

                        AnalyticsSubTab.PROFIT_LOSS -> {
                            item { ProfitLossStatementCard(report = report, isMy = isMy) }
                            if (report.expenseCategoryBreakdown.isNotEmpty()) {
                                item {
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                "Operating Expense Breakdown",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                            report.expenseCategoryBreakdown.forEach { exp ->
                                                StatementLineRow(
                                                    label = "${exp.label} (${exp.count})",
                                                    amountMmk = exp.amountMmk,
                                                    suffix = "${"%.0f".format(exp.sharePercent)}%"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (report.branchBreakdown.isNotEmpty()) {
                                item {
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                "Branch Performance",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                            report.branchBreakdown.forEach { br ->
                                                StatementLineRow(
                                                    label = "${br.label} (${br.count} tx)",
                                                    amountMmk = br.amountMmk,
                                                    suffix = "Profit: ${formatMmk(br.secondaryAmountMmk)}"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnalyticsSubTab.PRODUCTS -> {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        "BEST" to "Best Sellers (${report.bestSellingProducts.size})",
                                        "HIGH_PROFIT" to "Top Profit (${report.highestProfitProducts.size})",
                                        "LOW_PROFIT" to "Low Margin (${report.lowestProfitProducts.size})",
                                        "SLOW" to "Slow Moving (${report.slowMovingProducts.size})",
                                        "UNSOLD" to "Unsold (${report.unsoldProducts.size})",
                                        "LOW_STOCK" to "Low Stock (${report.lowStockProducts.size})",
                                        "OUT" to "Out of Stock (${report.outOfStockProducts.size})"
                                    ).forEach { (key, label) ->
                                        FilterChip(
                                            selected = selectedProductBucket == key,
                                            onClick = { selectedProductBucket = key },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }
                            val rows: List<ProductAnalyticsRow> = when (selectedProductBucket) {
                                "HIGH_PROFIT" -> report.highestProfitProducts
                                "LOW_PROFIT" -> report.lowestProfitProducts
                                "SLOW" -> report.slowMovingProducts
                                "UNSOLD" -> report.unsoldProducts
                                "LOW_STOCK" -> report.lowStockProducts
                                "OUT" -> report.outOfStockProducts
                                else -> report.bestSellingProducts
                            }
                            if (rows.isEmpty()) {
                                item { EmptySectionCard("No products in this analytics category for the selected period.") }
                            } else {
                                items(rows, key = { it.productId }) { row ->
                                    ProductPerformanceCard(row = row)
                                }
                            }
                        }

                        AnalyticsSubTab.PURCHASES -> {
                            if (canEditFinance) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { showPurchaseDialog = true },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("bi_record_purchase_btn")
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Record Purchase")
                                        }
                                        OutlinedButton(
                                            onClick = { showSupplierDialog = true },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("bi_add_supplier_btn")
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("Add Supplier")
                                        }
                                    }
                                }
                            }
                            item {
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            "Purchase & Payable Summary",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                        StatementLineRow("Total Stock Purchases", report.summary.totalPurchasesMmk)
                                        StatementLineRow("Supplier Paid", report.summary.totalPurchasesPaidMmk)
                                        StatementLineRow(
                                            "Outstanding Supplier Payables",
                                            report.summary.outstandingSupplierPayablesMmk,
                                            highlightColor = if (report.summary.outstandingSupplierPayablesMmk > 0L) Color(0xFFF59E0B) else Color(0xFF22C55E)
                                        )
                                        StatementLineRow("Current Inventory Cost Value", report.summary.inventoryValuationMmk)
                                    }
                                }
                            }
                            if (purchases.isEmpty()) {
                                item { EmptySectionCard("No stock purchases recorded yet. Tap 'Record Purchase' to restock from a supplier.") }
                            } else {
                                items(purchases, key = { it.id }) { p ->
                                    PurchaseRowCard(
                                        purchase = p,
                                        canSettle = canEditFinance && p.outstandingAmountMmk > 0L,
                                        onSettleFull = { onSettlePurchasePayment(p.id, p.outstandingAmountMmk) }
                                    )
                                }
                            }
                        }

                        AnalyticsSubTab.EXPENSES -> {
                            if (canEditFinance) {
                                item {
                                    Button(
                                        onClick = { showExpenseDialog = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("bi_add_expense_btn")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Record Operating Expense")
                                    }
                                }
                            }
                            if (expenses.isEmpty()) {
                                item {
                                    EmptySectionCard("No operating expenses recorded yet. Track rent, utilities, staff wages, delivery, and packaging here.")
                                }
                            } else {
                                items(expenses, key = { it.id }) { exp ->
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(exp.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                                Text(
                                                    "${exp.category.replace('_', ' ')} • ${exp.paymentMethod.replace('_', ' ')}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = formatMmk(exp.amountMmk),
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontFamily = MonoFontFamily,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = Color(0xFFF43F5E)
                                                )
                                                if (canEditFinance) {
                                                    IconButton(onClick = { onDeleteExpense(exp.id) }) {
                                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete expense")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        AnalyticsSubTab.EXPORTS -> {
                            item {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = if (isMy) "အစီရင်ခံစာ အမျိုးအစား ရွေးချယ်ပါ (၁၂ မျိုး)" else "Select Report Type (All 12 Reports)",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                        BusinessReportType.entries.chunked(2).forEach { pair ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                pair.forEach { rType ->
                                                    val selected = selectedReportType == rType
                                                    Surface(
                                                        onClick = { selectedReportType = rType },
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = if (selected) GoldPrimary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (selected) GoldPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("export_type_${rType.name.lowercase(Locale.US)}")
                                                    ) {
                                                        Column(modifier = Modifier.padding(12.dp)) {
                                                            Text(
                                                                text = if (isMy) rType.labelMy else rType.labelEn,
                                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }

                                        HorizontalDivider()

                                        Text(
                                            text = "Export Format",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = { triggerExport(ExportFormatOption.PDF) },
                                                enabled = !isExporting,
                                                colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = GoldBright),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("bi_export_pdf_btn")
                                            ) {
                                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("PDF")
                                            }
                                            Button(
                                                onClick = { triggerExport(ExportFormatOption.XLSX) },
                                                enabled = !isExporting,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("bi_export_xlsx_btn")
                                            ) {
                                                Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Excel")
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { triggerExport(ExportFormatOption.CSV) },
                                                enabled = !isExporting,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("bi_export_csv_btn")
                                            ) {
                                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("CSV")
                                            }
                                            OutlinedButton(
                                                onClick = { triggerExport(ExportFormatOption.PNG) },
                                                enabled = !isExporting,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("bi_export_png_btn")
                                            ) {
                                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Chart PNG")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPurchaseDialog) {
        RecordPurchaseDialog(
            products = products,
            suppliers = suppliers,
            onDismiss = { showPurchaseDialog = false },
            onConfirm = { supId, supName, inv, items, paid, notes ->
                showPurchaseDialog = false
                onRecordPurchase(supId, supName, inv, items, paid, notes)
            }
        )
    }

    if (showExpenseDialog) {
        AddOperatingExpenseDialog(
            onDismiss = { showExpenseDialog = false },
            onConfirm = { cat, title, amt, method, notes ->
                showExpenseDialog = false
                onAddExpense(cat, title, amt, method, notes)
            }
        )
    }

    if (showSupplierDialog) {
        AddSupplierDialog(
            onDismiss = { showSupplierDialog = false },
            onConfirm = { name, contact, phone, email, addr, notes ->
                showSupplierDialog = false
                onAddSupplier(name, contact, phone, email, addr, notes)
            }
        )
    }
}

@Composable
private fun FinancialHeroBanner(report: BusinessAnalyticsReport, isMy: Boolean) {
    val s = report.summary
    val isLoss = !s.isProfitable
    val statusColor = if (isLoss) Color(0xFFF43F5E) else Color(0xFF22C55E)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = NavyDeep),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bi_executive_hero")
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
                Column {
                    Text(
                        text = if (isLoss) {
                            if (isMy) "အသားတင် အရှုံး (Net Loss)" else "NET LOSS"
                        } else {
                            if (isMy) "အသားတင် အမြတ် (Net Profit)" else "NET PROFIT"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = statusColor
                    )
                    Text(
                        text = formatMmk(if (isLoss) s.netLossMmk else s.netProfitMmk),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        modifier = Modifier.testTag("bi_hero_net_profit")
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.2f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isLoss) Icons.Rounded.TrendingDown else Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${"%.1f".format(s.netMarginPercent)}% Margin",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = statusColor
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MiniHeroMetric("Net Sales", formatMmk(s.netSalesMmk), GoldBright)
                MiniHeroMetric("COGS", formatMmk(s.cogsMmk), Color(0xFF94A3B8))
                MiniHeroMetric("Gross Profit", formatMmk(s.grossProfitMmk), Color(0xFF22C55E))
                MiniHeroMetric("OpEx", formatMmk(s.operatingExpensesMmk), Color(0xFFF59E0B))
            }
        }
    }
}

@Composable
private fun MiniHeroMetric(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))
        Text(
            value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
            color = color
        )
    }
}

@Composable
private fun ExecutiveKpiGrid(report: BusinessAnalyticsReport, isWide: Boolean) {
    val s = report.summary
    val cards = listOf(
        Triple("Transactions", "${s.completedTransactionCount} sales", "AOV ${formatMmk(s.averageOrderValueMmk)}"),
        Triple("Gross Margin", "${"%.1f".format(s.grossMarginPercent)}%", "Gross ${formatMmk(s.grossProfitMmk)}"),
        Triple("Stock Purchases", formatMmk(s.totalPurchasesMmk), "Payables ${formatMmk(s.outstandingSupplierPayablesMmk)}"),
        Triple("Inventory Value", formatMmk(s.inventoryValuationMmk), "Retail ${formatMmk(s.inventoryRetailValueMmk)}"),
        Triple("Refunds & Discounts", formatMmk(s.refundsMmk), "Discounts ${formatMmk(s.discountsMmk)}"),
        Triple("Pending MM QR", "${s.excludedPendingMmQrCount} awaiting", "${formatMmk(s.excludedPendingMmQrMmk)} excluded")
    )
    val columns = if (isWide) 3 else 2
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cards.chunked(columns).forEach { rowCards ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowCards.forEach { (title, main, sub) ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                main,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                repeat(columns - rowCards.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ProfitLossStatementCard(report: BusinessAnalyticsReport, isMy: Boolean) {
    val s = report.summary
    val isLoss = !s.isProfitable
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bi_pnl_statement_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isMy) "အမြတ်အရှုံး စာရင်းရှင်းတမ်း (P&L Statement)" else "Auditable Profit & Loss Statement",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            StatementLineRow("Gross Sales Revenue", s.grossRevenueMmk)
            StatementLineRow("Less: Discounts", -s.discountsMmk)
            StatementLineRow("Less: Refunds", -s.refundsMmk)
            HorizontalDivider()
            StatementLineRow("Net Sales Revenue", s.netSalesMmk, bold = true)
            StatementLineRow("Less: Cost of Goods Sold (COGS)", -s.cogsMmk)
            HorizontalDivider()
            StatementLineRow(
                "Gross Profit (${"%.1f".format(s.grossMarginPercent)}%)",
                s.grossProfitMmk,
                bold = true,
                highlightColor = if (s.grossProfitMmk >= 0L) Color(0xFF22C55E) else Color(0xFFF43F5E)
            )
            StatementLineRow("Less: Operating Expenses (excl. stock purchases)", -s.operatingExpensesMmk)
            if (s.damagedInventoryCostMmk > 0L) {
                StatementLineRow("Damaged / Written-Off Stock Cost (Memo)", -s.damagedInventoryCostMmk)
            }
            HorizontalDivider()
            StatementLineRow(
                label = if (isLoss) "NET LOSS" else "NET PROFIT (${"%.1f".format(s.netMarginPercent)}%)",
                amountMmk = s.netProfitMmk,
                bold = true,
                highlightColor = if (isLoss) Color(0xFFF43F5E) else Color(0xFF22C55E)
            )
        }
    }
}

@Composable
private fun StatementLineRow(
    label: String,
    amountMmk: Long,
    bold: Boolean = false,
    suffix: String? = null,
    highlightColor: Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatMmk(amountMmk),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
                ),
                color = highlightColor ?: MaterialTheme.colorScheme.onSurface
            )
            if (suffix != null) {
                Text(suffix, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ProductPerformanceCard(row: ProductAnalyticsRow) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(row.productName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        "${row.category} • Stock: ${row.remainingStock} • Sold: ${row.quantitySold}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatMmk(row.grossProfitMmk),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (row.grossProfitMmk >= 0L) Color(0xFF22C55E) else Color(0xFFF43F5E)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Rev: ${formatMmk(row.totalSalesRevenueMmk)}", style = MaterialTheme.typography.labelSmall)
                Text("COGS: ${formatMmk(row.totalCogsMmk)}", style = MaterialTheme.typography.labelSmall)
                Text("Margin: ${"%.1f".format(row.profitMarginPercent)}%", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun PurchaseRowCard(
    purchase: Purchase,
    canSettle: Boolean,
    onSettleFull: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(purchase.supplierName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        "${purchase.items.sumOf { it.quantity }} units • ${purchase.paymentStatus}${if (purchase.invoiceNumber.isNotBlank()) " • #${purchase.invoiceNumber}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatMmk(purchase.totalCostMmk),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                )
            }
            if (purchase.outstandingAmountMmk > 0L) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Balance Due: ${formatMmk(purchase.outstandingAmountMmk)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFF59E0B)
                    )
                    if (canSettle) {
                        OutlinedButton(onClick = onSettleFull) {
                            Text("Mark Paid")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySectionCard(message: String) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
