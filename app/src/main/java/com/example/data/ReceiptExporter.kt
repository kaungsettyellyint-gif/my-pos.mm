package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.i18n.formatMmk
import com.example.i18n.formatTimestamp
import java.io.File
import java.io.FileOutputStream

object ReceiptExporter {

    fun generateReceiptPdfFile(context: Context, business: Business?, branch: Branch?, sale: Sale): Result<File> =
        runCatching {
            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val file = File(dir, "receipt_${sale.receiptNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.pdf")

            val width = 420
            val extraRows = (if (sale.taxMmk > 0L) 1 else 0) +
                (if (sale.serviceChargeMmk > 0L) 1 else 0) +
                (if (sale.parsedPaymentMethod == PaymentMethod.SPLIT) 2 else 0)
            val height = 480 + (sale.items.size * 44) + (extraRows * 20)
            val pdfDoc = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(width, height, 1).create()
                val page = pdfDoc.startPage(pageInfo)
                drawReceiptOnCanvas(page.canvas, width.toFloat(), height.toFloat(), business, branch, sale)
                pdfDoc.finishPage(page)

                FileOutputStream(file).use { out ->
                    pdfDoc.writeTo(out)
                }
            } finally {
                pdfDoc.close()
            }
            file
        }

    fun generateReceiptImageFile(context: Context, business: Business?, branch: Branch?, sale: Sale): Result<File> =
        runCatching {
            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val file = File(dir, "receipt_${sale.receiptNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.png")

            val width = 720
            val extraRows = (if (sale.taxMmk > 0L) 1 else 0) +
                (if (sale.serviceChargeMmk > 0L) 1 else 0) +
                (if (sale.parsedPaymentMethod == PaymentMethod.SPLIT) 2 else 0)
            val height = 820 + (sale.items.size * 70) + (extraRows * 34)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(width / 420f, width / 420f)
            drawReceiptOnCanvas(canvas, 420f, height / (width / 420f), business, branch, sale)

            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            file
        }

    fun shareReceiptAsPdf(context: Context, business: Business?, branch: Branch?, sale: Sale): Result<Unit> =
        generateReceiptPdfFile(context, business, branch, sale).mapCatching { file ->
            launchShareIntent(context, file, "application/pdf", "Receipt ${sale.receiptNumber}")
        }

    fun shareReceiptAsImage(context: Context, business: Business?, branch: Branch?, sale: Sale): Result<Unit> =
        generateReceiptImageFile(context, business, branch, sale).mapCatching { file ->
            launchShareIntent(context, file, "image/png", "Receipt ${sale.receiptNumber}")
        }

    private fun launchShareIntent(context: Context, file: File, mimeType: String, subject: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, subject).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun drawReceiptOnCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        business: Business?,
        branch: Branch?,
        sale: Sale
    ) {
        val bgPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, width, height, bgPaint)

        // Header dark navy band with gold bottom trim
        val headerPaint = Paint().apply { color = Color.parseColor("#0F1B2D") }
        canvas.drawRect(0f, 0f, width, 96f, headerPaint)
        val goldPaint = Paint().apply { color = Color.parseColor("#D4A23E") }
        canvas.drawRect(0f, 92f, width, 96f, goldPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E5B853")
            textSize = 11f
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F1B2D")
            textSize = 12f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#52627A")
            textSize = 10.5f
        }
        val boldRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F1B2D")
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#DCE2EC")
            strokeWidth = 1f
        }

        val shopName = business?.name?.ifBlank { "My POS" } ?: "My POS"
        canvas.drawText(shopName, width / 2f, 36f, titlePaint)
        val branchLine = listOfNotNull(
            branch?.name?.takeIf { it.isNotBlank() },
            business?.phone?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
        canvas.drawText(branchLine.ifBlank { "Myanmar Retail POS" }, width / 2f, 58f, subHeaderPaint)
        val address = business?.address.orEmpty()
        if (address.isNotBlank()) {
            canvas.drawText(address.take(48), width / 2f, 76f, subHeaderPaint)
        }

        val pad = 24f
        var y = 122f
        canvas.drawText("Receipt: ${sale.receiptNumber}", pad, y, bodyPaint)
        val statusPaint = Paint(boldRightPaint).apply {
            color = when (sale.parsedStatus) {
                SaleStatus.REFUNDED -> Color.parseColor("#B91C1C")
                SaleStatus.PARTIALLY_REFUNDED -> Color.parseColor("#B45309")
                SaleStatus.COMPLETED -> Color.parseColor("#15803D")
            }
        }
        canvas.drawText(sale.status, width - pad, y, statusPaint)
        y += 18f
        canvas.drawText("Date: ${formatTimestamp(sale.createdAt)}", pad, y, mutedPaint)
        y += 16f
        val paymentLabel = when (sale.parsedPaymentMethod) {
            PaymentMethod.CASH -> "CASH"
            PaymentMethod.MM_QR -> "Myanmar MM QR"
            PaymentMethod.BANK_QR -> "Bank / QR"
            PaymentMethod.SPLIT -> "Split"
        }
        canvas.drawText("Cashier: ${sale.cashierName}   |   Payment: $paymentLabel", pad, y, mutedPaint)
        if (!sale.paymentReference.isNullOrBlank()) {
            y += 16f
            canvas.drawText("Ref: ${sale.paymentReference}", pad, y, mutedPaint)
        }

        y += 14f
        canvas.drawLine(pad, y, width - pad, y, dividerPaint)
        y += 22f

        sale.items.forEach { item ->
            canvas.drawText(item.productName.take(28), pad, y, bodyPaint)
            canvas.drawText(formatMmk(item.lineTotalMmk), width - pad, y, boldRightPaint)
            y += 16f
            val refundedQty = sale.alreadyRefundedQty(item.productId)
            val qtyLine = if (refundedQty > 0L) {
                "${item.quantity} x ${formatMmk(item.unitPriceMmk)} (Returned: $refundedQty)"
            } else {
                "${item.quantity} x ${formatMmk(item.unitPriceMmk)}"
            }
            canvas.drawText(qtyLine, pad, y, mutedPaint)
            y += 22f
        }

        canvas.drawLine(pad, y, width - pad, y, dividerPaint)
        y += 22f

        canvas.drawText("Subtotal", pad, y, mutedPaint)
        canvas.drawText(formatMmk(sale.subtotalMmk), width - pad, y, boldRightPaint)
        y += 18f

        if (sale.discountMmk > 0L) {
            canvas.drawText("Discount", pad, y, mutedPaint)
            canvas.drawText("-${formatMmk(sale.discountMmk)}", width - pad, y, boldRightPaint)
            y += 18f
        }
        if (sale.taxMmk > 0L) {
            canvas.drawText("Tax", pad, y, mutedPaint)
            canvas.drawText("+${formatMmk(sale.taxMmk)}", width - pad, y, boldRightPaint)
            y += 18f
        }
        if (sale.serviceChargeMmk > 0L) {
            canvas.drawText("Service Charge", pad, y, mutedPaint)
            canvas.drawText("+${formatMmk(sale.serviceChargeMmk)}", width - pad, y, boldRightPaint)
            y += 18f
        }

        val totalLabelPaint = Paint(bodyPaint).apply {
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val totalValPaint = Paint(boldRightPaint).apply {
            textSize = 15f
            color = Color.parseColor("#C89328")
        }
        y += 4f
        canvas.drawText("TOTAL", pad, y, totalLabelPaint)
        canvas.drawText(formatMmk(sale.totalMmk), width - pad, y, totalValPaint)
        y += 22f

        if (sale.parsedPaymentMethod == PaymentMethod.SPLIT) {
            canvas.drawText("Cash Portion", pad, y, mutedPaint)
            canvas.drawText(formatMmk(sale.splitCashMmk), width - pad, y, boldRightPaint)
            y += 18f
            canvas.drawText("Bank / QR Portion", pad, y, mutedPaint)
            canvas.drawText(formatMmk(sale.splitBankQrMmk), width - pad, y, boldRightPaint)
            y += 18f
        }

        canvas.drawText("Tendered", pad, y, mutedPaint)
        canvas.drawText(formatMmk(sale.cashReceivedMmk), width - pad, y, boldRightPaint)
        y += 18f

        canvas.drawText("Change", pad, y, mutedPaint)
        canvas.drawText(formatMmk(sale.changeMmk), width - pad, y, boldRightPaint)
        y += 32f

        val footerPaint = Paint(mutedPaint).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("Thank you for shopping with us! • My POS", width / 2f, y, footerPaint)
    }
}
