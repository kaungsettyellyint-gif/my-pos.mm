package com.example.analytics

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.Business
import com.example.data.StockMovement
import com.example.i18n.AppLanguage
import com.example.i18n.formatMmk
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

enum class BusinessReportType(val labelEn: String, val labelMy: String, val fileSlug: String) {
    DAILY_SALES("Daily Sales Report", "နေ့စဉ်အရောင်းအစီရင်ခံစာ", "daily_sales"),
    MONTHLY_SALES("Monthly Sales Report", "လစဉ်အရောင်းအစီရင်ခံစာ", "monthly_sales"),
    ANNUAL_SALES("Annual Sales Report", "နှစ်စဉ်အရောင်းအစီရင်ခံစာ", "annual_sales"),
    PURCHASE_REPORT("Purchase Report", "ဝယ်ယူမှုအစီရင်ခံစာ", "purchases"),
    PROFIT_AND_LOSS("Profit & Loss Statement", "အမြတ်အရှုံးစာရင်း (P&L)", "profit_loss"),
    PRODUCT_PERFORMANCE("Product Performance Report", "ကုန်ပစ္စည်းအလိုက်စွမ်းဆောင်ရည်", "product_performance"),
    INVENTORY_VALUATION("Inventory Valuation Report", "ကုန်ပစ္စည်းလက်ကျန်တန်ဖိုး", "inventory_valuation"),
    STOCK_MOVEMENT("Stock Movement Report", "ကုန်ပစ္စည်းအဝင်အထွက်", "stock_movement"),
    SUPPLIER_REPORT("Supplier Report", "ကုန်သွင်းသူများအစီရင်ခံစာ", "suppliers"),
    PAYMENT_METHOD("Payment Method Report", "ငွေပေးချေမှုနည်းလမ်းအစီရင်ခံစာ", "payment_methods"),
    SHOP_COMPARISON("Shop & Branch Comparison", "ဆိုင်ခွဲနှိုင်းယှဉ်ချက်", "branch_comparison"),
    COMPLETE_BUSINESS_SUMMARY("Complete Business Summary", "လုပ်ငန်းအကျဉ်းချုပ်အပြည့်အစုံ", "complete_summary")
}

/**
 * Production Android Report Export Engine.
 * Supports PDF (printable layout + chart), Excel XLSX (multi-sheet OpenXML workbook),
 * UTF-8 BOM CSV (Myanmar Unicode Excel-safe), and High-Res Chart PNG.
 * Zero broad storage permissions required — shares via FileProvider.
 */
object ReportExporter {

    private fun reportsDir(context: Context): File =
        File(context.cacheDir, "reports").apply { mkdirs() }

    private fun fileStamp(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(nowMs))

    private fun readableTimestamp(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(Date(nowMs))

    fun exportCsv(
        context: Context,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        stockMovements: List<StockMovement> = emptyList(),
        language: AppLanguage = AppLanguage.EN,
        nowMs: Long = System.currentTimeMillis()
    ): Result<File> = runCatching {
        val file = File(reportsDir(context), "MyPOS_${reportType.fileSlug}_${fileStamp(nowMs)}.csv")
        val sheets = buildSheetsForReport(business, reportType, report, stockMovements, language, nowMs)
        val sb = StringBuilder()
        // UTF-8 BOM for clean Burmese Unicode rendering in Microsoft Excel
        sb.append('\uFEFF')
        sheets.forEachIndexed { idx, sheet ->
            if (idx > 0) sb.append("\r\n")
            if (sheets.size > 1) {
                sb.append(csvEscape("=== ${sheet.name} ===")).append("\r\n")
            }
            sheet.rows.forEach { row ->
                sb.append(row.joinToString(",") { csvEscape(it) }).append("\r\n")
            }
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        file
    }

    /**
     * Generates a genuine OpenXML (.xlsx) workbook with multiple worksheets and numeric cells.
     */
    fun exportXlsx(
        context: Context,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        stockMovements: List<StockMovement> = emptyList(),
        language: AppLanguage = AppLanguage.EN,
        nowMs: Long = System.currentTimeMillis()
    ): Result<File> = runCatching {
        val file = File(reportsDir(context), "MyPOS_${reportType.fileSlug}_${fileStamp(nowMs)}.xlsx")
        val sheets = buildSheetsForReport(business, reportType, report, stockMovements, language, nowMs)
        writeOpenXmlWorkbook(file, sheets)
        file
    }

    /**
     * Generates a printable A4-proportioned PDF report with Navy/Gold header, P&L KPIs,
     * embedded trend bar chart, structured data table, and timestamp footer.
     */
    fun exportPdf(
        context: Context,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        stockMovements: List<StockMovement> = emptyList(),
        language: AppLanguage = AppLanguage.EN,
        nowMs: Long = System.currentTimeMillis()
    ): Result<File> = runCatching {
        val file = File(reportsDir(context), "MyPOS_${reportType.fileSlug}_${fileStamp(nowMs)}.pdf")
        val pageWidth = 595
        val pageHeight = 842
        var renderedNatively = false
        try {
            val pdfDoc = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                drawPdfPage(canvas, pageWidth.toFloat(), pageHeight.toFloat(), business, reportType, report, stockMovements, language, nowMs)
                pdfDoc.finishPage(page)

                FileOutputStream(file).use { out -> pdfDoc.writeTo(out) }
                renderedNatively = file.exists() && file.length() > 64L
            } finally {
                runCatching { pdfDoc.close() }
            }
        } catch (_: Throwable) {
            renderedNatively = false
        }
        if (!renderedNatively) {
            writeStandardsCompliantPdfFallback(file, business, reportType, report, stockMovements, language, nowMs)
        }
        file
    }

    private fun writeStandardsCompliantPdfFallback(
        file: File,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        stockMovements: List<StockMovement>,
        language: AppLanguage,
        nowMs: Long
    ) {
        val s = report.summary
        val title = reportType.labelEn
        val bizName = business?.name?.ifBlank { "My POS" } ?: "My POS"
        val currency = business?.currency?.ifBlank { "MMK" } ?: "MMK"
        val sheets = buildSheetsForReport(business, reportType, report, stockMovements, language, nowMs)
        val grossPct = String.format(Locale.US, "%.1f%%", s.grossMarginPercent)
        val netPct = String.format(Locale.US, "%.1f%%", s.netMarginPercent)
        val lines = buildList {
            add("My POS Business Report - $title")
            add("Business: $bizName | Period: ${report.filter.datePreset.labelEn} | Generated: ${readableTimestamp(nowMs)}")
            add("----------------------------------------------------------------------")
            add("Gross Revenue: ${s.grossRevenueMmk} $currency | Net Sales: ${s.netSalesMmk} $currency")
            add("COGS: ${s.cogsMmk} $currency | Gross Profit: ${s.grossProfitMmk} $currency ($grossPct)")
            add("Operating Expenses: ${s.operatingExpensesMmk} $currency | Net Profit/Loss: ${s.netProfitMmk} $currency ($netPct)")
            add("Purchases: ${s.totalPurchasesMmk} $currency | Payables: ${s.outstandingSupplierPayablesMmk} $currency | Inventory Value: ${s.inventoryValuationMmk} $currency")
            add("----------------------------------------------------------------------")
            val primarySheet = sheets.lastOrNull()
            if (primarySheet != null) {
                primarySheet.rows.take(28).forEach { row ->
                    add(row.joinToString(" | ").take(96))
                }
            }
        }
        val escapedStream = buildString {
            append("BT\n/F1 10 Tf\n40 800 Td\n14 TL\n")
            lines.forEachIndexed { idx, raw ->
                val safe = raw.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
                    .map { ch -> if (ch.code in 32..126) ch else '?' }.joinToString("")
                if (idx == 0) append("($safe) Tj\n") else append("T* ($safe) Tj\n")
            }
            append("ET\n")
        }
        val streamBytes = escapedStream.toByteArray(Charsets.US_ASCII)
        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
            "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
            "5 0 obj\n<< /Length ${streamBytes.size} >>\nstream\n${escapedStream}endstream\nendobj\n"
        )
        val out = StringBuilder("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        for (obj in objects) {
            offsets += out.length
            out.append(obj)
        }
        val xrefOffset = out.length
        out.append("xref\n0 ${objects.size + 1}\n")
        out.append("0000000000 65535 f \n")
        for (off in offsets) {
            out.append(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        file.writeBytes(out.toString().toByteArray(Charsets.US_ASCII))
    }

    /**
     * Generates a high-resolution PNG chart image of Sales vs Profit & Purchases trends.
     */
    fun exportChartPng(
        context: Context,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        language: AppLanguage = AppLanguage.EN,
        nowMs: Long = System.currentTimeMillis()
    ): Result<File> = runCatching {
        val file = File(reportsDir(context), "MyPOS_${reportType.fileSlug}_chart_${fileStamp(nowMs)}.png")
        val width = 1200
        val height = 720
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawChartBitmap(canvas, width.toFloat(), height.toFloat(), business, reportType, report, language, nowMs)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        file
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    // --- SHEET DATA BUILDER ---

    internal data class WorksheetData(
        val name: String,
        val rows: List<List<String>>
    )

    private fun buildSheetsForReport(
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        stockMovements: List<StockMovement>,
        language: AppLanguage,
        nowMs: Long
    ): List<WorksheetData> {
        val bizName = business?.name?.ifBlank { "My POS" } ?: "My POS"
        val currency = business?.currency?.ifBlank { "MMK" } ?: "MMK"
        val title = if (language == AppLanguage.MY) "${reportType.labelMy} (${reportType.labelEn})" else reportType.labelEn
        val headerMeta = listOf(
            listOf("Business", bizName, "Report", title),
            listOf("Period", report.filter.datePreset.labelEn, "Generated", readableTimestamp(nowMs)),
            listOf("Currency", currency, "Timezone", report.filter.timezoneId),
            emptyList()
        )
        val s = report.summary

        val pnlSheet = WorksheetData(
            name = "Profit_and_Loss",
            rows = headerMeta + listOf(
                listOf("Metric", "Amount ($currency)", "Notes"),
                listOf("Gross Revenue", s.grossRevenueMmk.toString(), "Completed sales before discounts & refunds"),
                listOf("Discounts", s.discountsMmk.toString(), "Total sale discounts"),
                listOf("Tax", s.taxMmk.toString(), "Collected tax"),
                listOf("Service Charge", s.serviceChargeMmk.toString(), "Collected service charges"),
                listOf("Refunds", s.refundsMmk.toString(), "${s.refundedTransactionCount} refunded transactions"),
                listOf("Net Sales", s.netSalesMmk.toString(), "Gross Revenue - Discounts + Tax/Service - Refunds"),
                listOf("Cost of Goods Sold (COGS)", s.cogsMmk.toString(), "Point-in-time cost of net sold units"),
                listOf("Gross Profit", s.grossProfitMmk.toString(), String.format(Locale.US, "%.2f%% margin", s.grossMarginPercent)),
                listOf("Operating Expenses", s.operatingExpensesMmk.toString(), "Excludes stock purchases (no double counting)"),
                listOf("Net Profit", s.netProfitMmk.toString(), String.format(Locale.US, "%.2f%% net margin", s.netMarginPercent)),
                listOf("Net Loss", s.netLossMmk.toString(), if (s.netLossMmk > 0L) "Expenses exceeded gross profit" else "Profitable"),
                listOf("Total Stock Purchases", s.totalPurchasesMmk.toString(), "${s.totalPurchaseUnits} units purchased"),
                listOf("Outstanding Supplier Payables", s.outstandingSupplierPayablesMmk.toString(), "Unpaid supplier balance"),
                listOf("Inventory Valuation (Cost)", s.inventoryValuationMmk.toString(), "${s.totalUnitsInStock} units on hand"),
                listOf("Excluded Pending MM QR", s.excludedPendingMmQrMmk.toString(), "${s.excludedPendingMmQrCount} unconfirmed payments excluded")
            )
        )

        val salesSheet = WorksheetData(
            name = "Sales",
            rows = headerMeta + listOf(
                listOf("Receipt", "Status", "Payment Method", "Cashier", "Items", "Subtotal ($currency)", "Discount", "Total ($currency)", "COGS ($currency)")
            ) + report.filteredSales.map { sale ->
                listOf(
                    sale.receiptNumber,
                    sale.status,
                    sale.paymentMethod,
                    sale.cashierName,
                    sale.itemCount.toString(),
                    sale.subtotalMmk.toString(),
                    sale.discountMmk.toString(),
                    sale.totalMmk.toString(),
                    (sale.totalCogsMmk ?: 0L).toString()
                )
            }
        )

        val productsSheet = WorksheetData(
            name = "Products",
            rows = headerMeta + listOf(
                listOf("Product", "SKU", "Barcode", "Category", "Purchased", "Sold", "Returned", "Damaged", "Avg Cost", "Sell Price", "Revenue ($currency)", "COGS ($currency)", "Gross Profit", "Margin %", "Stock", "Stock Value")
            ) + report.productRows.map { p ->
                listOf(
                    p.productName,
                    p.sku,
                    p.barcode,
                    p.category,
                    p.quantityPurchased.toString(),
                    p.quantitySold.toString(),
                    p.returnedQuantity.toString(),
                    p.damagedOrAdjustedQuantity.toString(),
                    p.averageCostMmk.toString(),
                    p.sellingPriceMmk.toString(),
                    p.totalSalesRevenueMmk.toString(),
                    p.totalCogsMmk.toString(),
                    p.grossProfitMmk.toString(),
                    String.format(Locale.US, "%.1f", p.profitMarginPercent),
                    p.remainingStock.toString(),
                    p.stockValuationMmk.toString()
                )
            }
        )

        val purchasesSheet = WorksheetData(
            name = "Purchases",
            rows = headerMeta + listOf(
                listOf("Invoice", "Supplier", "Status", "Units", "Total Cost ($currency)", "Paid ($currency)", "Outstanding ($currency)", "Recorded By")
            ) + report.filteredPurchases.map { pur ->
                listOf(
                    pur.invoiceNumber.ifBlank { pur.id },
                    pur.supplierName,
                    pur.paymentStatus,
                    pur.items.sumOf { it.quantity }.toString(),
                    pur.totalCostMmk.toString(),
                    pur.paidAmountMmk.toString(),
                    pur.outstandingAmountMmk.toString(),
                    pur.recordedByName
                )
            }
        )

        val expensesSheet = WorksheetData(
            name = "Expenses",
            rows = headerMeta + listOf(
                listOf("Category", "Title", "Amount ($currency)", "Payment Method", "Note", "Recorded By")
            ) + report.filteredExpenses.map { exp ->
                listOf(exp.category, exp.title, exp.amountMmk.toString(), exp.paymentMethod, exp.note, exp.recordedByName)
            }
        )

        val suppliersSheet = WorksheetData(
            name = "Suppliers",
            rows = headerMeta + listOf(
                listOf("Supplier", "Orders", "Units", "Total Purchased ($currency)", "Paid ($currency)", "Outstanding ($currency)")
            ) + report.supplierRows.map { sup ->
                listOf(
                    sup.supplierName,
                    sup.purchaseCount.toString(),
                    sup.totalUnitsPurchased.toString(),
                    sup.totalPurchasedMmk.toString(),
                    sup.totalPaidMmk.toString(),
                    sup.outstandingBalanceMmk.toString()
                )
            }
        )

        val stockMovSheet = WorksheetData(
            name = "Stock_Movements",
            rows = headerMeta + listOf(
                listOf("Product", "Type", "Delta", "Previous", "New Stock", "By", "Note")
            ) + stockMovements.take(300).map { mv ->
                listOf(
                    mv.productName,
                    mv.type,
                    mv.quantityDelta.toString(),
                    mv.previousStock.toString(),
                    mv.newStock.toString(),
                    mv.performedByName,
                    mv.note.orEmpty()
                )
            }
        )

        val paymentSheet = WorksheetData(
            name = "Payment_Methods",
            rows = headerMeta + listOf(
                listOf("Payment Method", "Transactions", "Net Sales ($currency)", "Share %")
            ) + report.paymentMethodBreakdown.map { b ->
                listOf(b.label, b.count.toString(), b.amountMmk.toString(), String.format(Locale.US, "%.1f", b.sharePercent))
            }
        )

        val branchSheet = WorksheetData(
            name = "Shop_Comparison",
            rows = headerMeta + listOf(
                listOf("Branch / Shop", "Transactions", "Net Sales ($currency)", "Gross Profit ($currency)", "Share %")
            ) + report.branchBreakdown.map { b ->
                listOf(b.label, b.count.toString(), b.amountMmk.toString(), b.secondaryAmountMmk.toString(), String.format(Locale.US, "%.1f", b.sharePercent))
            }
        )

        return when (reportType) {
            BusinessReportType.DAILY_SALES,
            BusinessReportType.MONTHLY_SALES,
            BusinessReportType.ANNUAL_SALES -> listOf(salesSheet, pnlSheet)
            BusinessReportType.PURCHASE_REPORT -> listOf(purchasesSheet, suppliersSheet)
            BusinessReportType.PROFIT_AND_LOSS -> listOf(pnlSheet, expensesSheet)
            BusinessReportType.PRODUCT_PERFORMANCE,
            BusinessReportType.INVENTORY_VALUATION -> listOf(productsSheet)
            BusinessReportType.STOCK_MOVEMENT -> listOf(stockMovSheet)
            BusinessReportType.SUPPLIER_REPORT -> listOf(suppliersSheet, purchasesSheet)
            BusinessReportType.PAYMENT_METHOD -> listOf(paymentSheet)
            BusinessReportType.SHOP_COMPARISON -> listOf(branchSheet)
            BusinessReportType.COMPLETE_BUSINESS_SUMMARY -> listOf(
                pnlSheet,
                salesSheet,
                productsSheet,
                purchasesSheet,
                expensesSheet,
                suppliersSheet
            )
        }
    }

    // --- PDF RENDERING ---

    private fun drawPdfPage(
        canvas: Canvas,
        width: Float,
        height: Float,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        stockMovements: List<StockMovement>,
        language: AppLanguage,
        nowMs: Long
    ) {
        val bg = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, width, height, bg)

        // Header Navy + Gold trim
        val navyPaint = Paint().apply { color = Color.parseColor("#0F1B2D") }
        val goldPaint = Paint().apply { color = Color.parseColor("#C89328") }
        canvas.drawRect(0f, 0f, width, 88f, navyPaint)
        canvas.drawRect(0f, 84f, width, 88f, goldPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E5B853")
            textSize = 10.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F1B2D")
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 9.5f
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F1B2D")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 8.5f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }

        val pad = 32f
        val bizName = business?.name?.ifBlank { "My POS" } ?: "My POS"
        val reportHeading = if (language == AppLanguage.MY) "${reportType.labelEn} • ${reportType.labelMy}" else reportType.labelEn
        canvas.drawText(bizName, pad, 36f, titlePaint)
        canvas.drawText(reportHeading, pad, 56f, subPaint)
        canvas.drawText(
            "Period: ${report.filter.datePreset.labelEn}  |  Generated: ${readableTimestamp(nowMs)}",
            pad,
            72f,
            Paint(subPaint).apply { color = Color.parseColor("#CBD5E1"); textSize = 9f }
        )

        val s = report.summary
        var y = 112f

        // Executive KPI Strip (4 boxes)
        val kpis = listOf(
            "Net Sales" to formatMmk(s.netSalesMmk),
            "COGS" to formatMmk(s.cogsMmk),
            "Gross Profit" to formatMmk(s.grossProfitMmk),
            (if (s.isProfitable) "Net Profit" else "Net Loss") to formatMmk(if (s.isProfitable) s.netProfitMmk else s.netLossMmk)
        )
        val boxGap = 10f
        val boxW = (width - pad * 2f - boxGap * 3f) / 4f
        val cardFill = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val cardStroke = Paint().apply {
            color = Color.parseColor("#DCE2EC")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        kpis.forEachIndexed { idx, (label, value) ->
            val left = pad + idx * (boxW + boxGap)
            val rect = RectF(left, y, left + boxW, y + 54f)
            canvas.drawRoundRect(rect, 8f, 8f, cardFill)
            canvas.drawRoundRect(rect, 8f, 8f, cardStroke)
            canvas.drawText(label, left + 10f, y + 18f, mutedPaint)
            val valPaint = Paint(sectionPaint).apply {
                textSize = 11f
                color = if (idx == 3 && !s.isProfitable) Color.parseColor("#B91C1C")
                else if (idx == 3) Color.parseColor("#15803D")
                else Color.parseColor("#0F1B2D")
            }
            canvas.drawText(value, left + 10f, y + 39f, valPaint)
        }
        y += 74f

        // Embedded Mini Sales vs Profit Chart
        if (report.trendBuckets.isNotEmpty()) {
            canvas.drawText("Sales & Profit Trend", pad, y, sectionPaint)
            y += 10f
            val chartRect = RectF(pad, y, width - pad, y + 115f)
            canvas.drawRoundRect(chartRect, 8f, 8f, cardFill)
            canvas.drawRoundRect(chartRect, 8f, 8f, cardStroke)
            val buckets = report.trendBuckets.takeLast(12)
            val maxVal = buckets.maxOfOrNull { maxOf(it.netSalesMmk, it.purchasesMmk, abs(it.netProfitMmk)) }?.coerceAtLeast(1000L) ?: 1000L
            val innerL = chartRect.left + 16f
            val innerR = chartRect.right - 16f
            val innerB = chartRect.bottom - 22f
            val innerH = 74f
            val slotW = (innerR - innerL) / buckets.size.coerceAtLeast(1)
            val barW = (slotW * 0.34f).coerceIn(6f, 20f)
            val salesBarPaint = Paint().apply { color = Color.parseColor("#0F1B2D") }
            val profitBarPaint = Paint().apply { color = Color.parseColor("#C89328") }
            buckets.forEachIndexed { i, b ->
                val cx = innerL + i * slotW + slotW / 2f
                val sh = ((b.netSalesMmk.toFloat() / maxVal) * innerH).coerceIn(0f, innerH)
                val ph = ((b.grossProfitMmk.coerceAtLeast(0L).toFloat() / maxVal) * innerH).coerceIn(0f, innerH)
                if (sh > 0f) canvas.drawRect(cx - barW - 1f, innerB - sh, cx - 1f, innerB, salesBarPaint)
                if (ph > 0f) canvas.drawRect(cx + 1f, innerB - ph, cx + barW + 1f, innerB, profitBarPaint)
                if (i % 2 == 0 || buckets.size <= 7) {
                    canvas.drawText(b.label.take(6), cx - 12f, chartRect.bottom - 7f, Paint(mutedPaint).apply { textSize = 7.5f })
                }
            }
            y += 135f
        }

        // Profit & Loss Statement Breakdown
        canvas.drawText("Financial Statement Summary", pad, y, sectionPaint)
        y += 14f
        val pnlRows = listOf(
            "Gross Revenue" to formatMmk(s.grossRevenueMmk),
            "Less: Discounts" to "-${formatMmk(s.discountsMmk)}",
            "Less: Refunds (${s.refundedTransactionCount})" to "-${formatMmk(s.refundsMmk)}",
            "Net Sales" to formatMmk(s.netSalesMmk),
            "Less: Cost of Goods Sold (COGS)" to "-${formatMmk(s.cogsMmk)}",
            "Gross Profit (${String.format(Locale.US, "%.1f%%", s.grossMarginPercent)})" to formatMmk(s.grossProfitMmk),
            "Less: Operating Expenses" to "-${formatMmk(s.operatingExpensesMmk)}",
            (if (s.isProfitable) "NET PROFIT" else "NET LOSS") to formatMmk(if (s.isProfitable) s.netProfitMmk else s.netLossMmk),
            "Stock Purchases (Asset / Cash Flow, Not OpEx)" to formatMmk(s.totalPurchasesMmk),
            "Inventory Valuation (${s.totalUnitsInStock} units)" to formatMmk(s.inventoryValuationMmk)
        )
        pnlRows.forEachIndexed { idx, (label, value) ->
            canvas.drawText(label, pad, y + 11f, if (idx == 7) sectionPaint else bodyPaint)
            canvas.drawText(value, width - pad, y + 11f, rightBoldPaint)
            y += 16f
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 3f
        }

        // Product / Primary Detail Table (fits cleanly within remaining A4 height)
        y += 12f
        val primarySheet = buildSheetsForReport(business, reportType, report, stockMovements, language, nowMs).firstOrNull()
        if (primarySheet != null && y < height - 110f) {
            canvas.drawText("Top Product Performance", pad, y, sectionPaint)
            y += 14f
            canvas.drawText("Product", pad, y, mutedPaint)
            canvas.drawText("Sold", pad + 210f, y, mutedPaint)
            canvas.drawText("Revenue", pad + 280f, y, mutedPaint)
            canvas.drawText("COGS", pad + 375f, y, mutedPaint)
            canvas.drawText("Profit", width - pad, y, Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT })
            y += 6f
            canvas.drawLine(pad, y, width - pad, y, linePaint)
            y += 12f
            report.productRows.take(10).forEach { prod ->
                if (y > height - 48f) return@forEach
                canvas.drawText(prod.productName.take(28), pad, y, bodyPaint)
                canvas.drawText("${prod.quantitySold}", pad + 210f, y, bodyPaint)
                canvas.drawText(formatMmk(prod.totalSalesRevenueMmk), pad + 280f, y, bodyPaint)
                canvas.drawText(formatMmk(prod.totalCogsMmk), pad + 375f, y, bodyPaint)
                canvas.drawText(formatMmk(prod.grossProfitMmk), width - pad, y, rightBoldPaint)
                y += 16f
            }
        }

        // Footer
        canvas.drawLine(pad, height - 34f, width - pad, height - 34f, linePaint)
        canvas.drawText("My POS Financial Intelligence • Official Generated Report • Page 1", pad, height - 18f, mutedPaint)
    }

    // --- CHART PNG RENDERING ---

    private fun drawChartBitmap(
        canvas: Canvas,
        width: Float,
        height: Float,
        business: Business?,
        reportType: BusinessReportType,
        report: BusinessAnalyticsReport,
        language: AppLanguage,
        nowMs: Long
    ) {
        canvas.drawColor(Color.parseColor("#0F1B2D"))
        val cardBg = Paint().apply { color = Color.parseColor("#16243B") }
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5B853") }
        val cyanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8") }
        val emeraldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4ADE80") }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 18f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 16f
        }

        val bizName = business?.name?.ifBlank { "My POS" } ?: "My POS"
        val heading = if (language == AppLanguage.MY) "${reportType.labelEn} • ${reportType.labelMy}" else reportType.labelEn
        canvas.drawText("$bizName — $heading", 48f, 64f, titlePaint)
        canvas.drawText(
            "Net Sales: ${formatMmk(report.summary.netSalesMmk)}   |   Gross Profit: ${formatMmk(report.summary.grossProfitMmk)}   |   Net Profit: ${formatMmk(report.summary.netProfitMmk)}",
            48f,
            100f,
            Paint(subPaint).apply { color = Color.parseColor("#E5B853") }
        )

        val chartRect = RectF(48f, 136f, width - 48f, height - 104f)
        canvas.drawRoundRect(chartRect, 20f, 20f, cardBg)

        val buckets = report.trendBuckets.takeLast(14)
        if (buckets.isNotEmpty()) {
            val maxVal = buckets.maxOfOrNull { maxOf(it.netSalesMmk, it.purchasesMmk, it.grossProfitMmk.coerceAtLeast(0L)) }
                ?.coerceAtLeast(1000L) ?: 1000L
            val innerL = chartRect.left + 44f
            val innerR = chartRect.right - 36f
            val innerT = chartRect.top + 36f
            val innerB = chartRect.bottom - 52f
            val innerH = innerB - innerT
            val slotW = (innerR - innerL) / buckets.size
            val barW = (slotW * 0.25f).coerceIn(10f, 28f)

            val gridPaint = Paint().apply { color = Color.parseColor("#263956"); strokeWidth = 1.5f }
            for (g in 0..4) {
                val gy = innerT + (innerH * g / 4f)
                canvas.drawLine(innerL, gy, innerR, gy, gridPaint)
            }

            buckets.forEachIndexed { idx, b ->
                val cx = innerL + idx * slotW + slotW / 2f
                val sh = (b.netSalesMmk.toFloat() / maxVal * innerH).coerceIn(0f, innerH)
                val ph = (b.grossProfitMmk.coerceAtLeast(0L).toFloat() / maxVal * innerH).coerceIn(0f, innerH)
                val purH = (b.purchasesMmk.toFloat() / maxVal * innerH).coerceIn(0f, innerH)

                if (sh > 0f) canvas.drawRoundRect(RectF(cx - barW * 1.5f - 2f, innerB - sh, cx - barW * 0.5f - 2f, innerB), 6f, 6f, goldPaint)
                if (ph > 0f) canvas.drawRoundRect(RectF(cx - barW * 0.5f, innerB - ph, cx + barW * 0.5f, innerB), 6f, 6f, emeraldPaint)
                if (purH > 0f) canvas.drawRoundRect(RectF(cx + barW * 0.5f + 2f, innerB - purH, cx + barW * 1.5f + 2f, innerB), 6f, 6f, cyanPaint)

                canvas.drawText(b.label.take(6), cx - 24f, chartRect.bottom - 18f, labelPaint)
            }
        }

        // Legend + Timestamp
        canvas.drawCircle(64f, height - 52f, 8f, goldPaint)
        canvas.drawText("Net Sales", 82f, height - 46f, subPaint)
        canvas.drawCircle(214f, height - 52f, 8f, emeraldPaint)
        canvas.drawText("Gross Profit", 232f, height - 46f, subPaint)
        canvas.drawCircle(384f, height - 52f, 8f, cyanPaint)
        canvas.drawText("Purchases", 402f, height - 46f, subPaint)
        canvas.drawText(
            "Generated ${readableTimestamp(nowMs)} • My POS",
            width - 420f,
            height - 46f,
            labelPaint
        )
    }

    // --- MINIMAL STANDARDS-COMPLIANT OPENXML (.XLSX) WRITER ---

    private fun writeOpenXmlWorkbook(file: File, sheets: List<WorksheetData>) {
        val safeSheets = sheets.mapIndexed { idx, s ->
            val cleanName = s.name.replace(Regex("[\\\\/*?:\\[\\]]"), "_").take(31).ifBlank { "Sheet${idx + 1}" }
            s.copy(name = cleanName)
        }

        ZipOutputStream(BufferedOutputStream(FileOutputStream(file))).use { zip ->
            // 1. [Content_Types].xml
            val sheetOverrides = safeSheets.indices.joinToString("") { i ->
                """<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            zip.writeEntry(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  $sheetOverrides
</Types>"""
            )

            // 2. _rels/.rels
            zip.writeEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )

            // 3. xl/workbook.xml
            val sheetTags = safeSheets.mapIndexed { i, sh ->
                """<sheet name="${xmlEscape(sh.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
            }.joinToString("")
            zip.writeEntry(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>$sheetTags</sheets>
</workbook>"""
            )

            // 4. xl/_rels/workbook.xml.rels
            val sheetRels = safeSheets.indices.joinToString("") { i ->
                """<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>"""
            }
            zip.writeEntry(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  $sheetRels
  <Relationship Id="rId${safeSheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )

            // 5. xl/styles.xml
            zip.writeEntry(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/></font>
  </fonts>
  <fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
  </cellXfs>
</styleSheet>"""
            )

            // 6. Worksheets
            safeSheets.forEachIndexed { idx, sheet ->
                val rowsXml = StringBuilder()
                sheet.rows.forEachIndexed { rIdx, row ->
                    val rNum = rIdx + 1
                    rowsXml.append("""<row r="$rNum">""")
                    row.forEachIndexed { cIdx, cellVal ->
                        val colRef = "${excelColLetter(cIdx)}$rNum"
                        val isNum = cellVal.matches(Regex("^-?\\d+(\\.\\d+)?$"))
                        val styleAttr = if (rIdx == 4) """ s="1"""" else ""
                        if (isNum) {
                            rowsXml.append("""<c r="$colRef"$styleAttr><v>$cellVal</v></c>""")
                        } else {
                            rowsXml.append("""<c r="$colRef" t="inlineStr"$styleAttr><is><t>${xmlEscape(cellVal)}</t></is></c>""")
                        }
                    }
                    rowsXml.append("</row>")
                }
                zip.writeEntry(
                    "xl/worksheets/sheet${idx + 1}.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>$rowsXml</sheetData>
</worksheet>"""
                )
            }
        }
    }

    private fun ZipOutputStream.writeEntry(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun excelColLetter(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    private fun csvEscape(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')
        val escaped = raw.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    private fun xmlEscape(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
