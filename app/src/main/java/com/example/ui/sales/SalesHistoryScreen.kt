package com.example.ui.sales

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Branch
import com.example.data.Business
import com.example.data.PaymentMethod
import com.example.data.ReceiptExporter
import com.example.data.Sale
import com.example.data.SaleStatus
import com.example.data.UserRole
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatMmk
import com.example.i18n.formatTimestamp
import com.example.ui.DashboardMetrics
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.LocalPosColors
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MonoFontFamily

@Composable
fun SalesHistoryScreen(
    business: Business?,
    activeBranch: Branch?,
    sales: List<Sale>,
    role: UserRole,
    isBusy: Boolean,
    metrics: DashboardMetrics? = null,
    onOpenPendingMmQr: () -> Unit = {},
    onRefundSale: (Sale, Map<String, Long>, String) -> Unit
) {
    val strings = LocalPosStrings.current
    val posColors = LocalPosColors.current
    val isOwner = role == UserRole.OWNER

    var selectedSale by remember { mutableStateOf<Sale?>(null) }
    var refundTarget by remember { mutableStateOf<Sale?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = strings.salesHistoryTitle,
                style = MaterialTheme.typography.headlineSmall
            )
            OutlinedButton(
                onClick = onOpenPendingMmQr,
                modifier = Modifier.testTag("sales_open_pending_mmqr_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PendingActions,
                    contentDescription = strings.pendingMmQrTitle,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                val pendingCount = metrics?.pendingMmQrCount ?: 0
                Text(
                    text = "${strings.dailyPendingMmQrLabel} ($pendingCount)",
                    maxLines = 1
                )
            }
        }
        if (metrics != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = posColors.okBg,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "${strings.dailyCashSalesLabel} (${metrics.todayCashCount})",
                            style = MaterialTheme.typography.labelSmall,
                            color = posColors.okText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatMmk(metrics.todayCashSalesMmk),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = posColors.okText
                        )
                    }
                }
                Surface(
                    color = MmQrNeonBlue.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "${strings.dailyMmQrSalesLabel} (${metrics.todayMmQrCount})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MmQrNeonBlue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatMmk(metrics.todayMmQrSalesMmk),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MmQrNeonBlue
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (sales.isEmpty()) {
            EmptyStatePanel(
                title = strings.noSalesYet,
                subtitle = strings.emptyCartDesc,
                icon = Icons.Rounded.ReceiptLong
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = if (maxWidth >= 680.dp) 2 else 1
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(sales, key = { it.id }) { sale ->
                        val (statusLabel, statusBg, statusFg) = when (sale.parsedStatus) {
                            SaleStatus.REFUNDED -> Triple(strings.statusRefunded, posColors.outBg, posColors.outText)
                            SaleStatus.PARTIALLY_REFUNDED -> Triple(strings.statusPartiallyRefunded, posColors.lowBg, posColors.lowText)
                            SaleStatus.COMPLETED -> Triple(strings.statusCompleted, posColors.okBg, posColors.okText)
                        }
                        Card(
                            onClick = { selectedSale = sale },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sale_card_${sale.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sale.receiptNumber,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Surface(
                                        color = statusBg,
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = statusLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = statusFg,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = sale.items.joinToString(", ") { item ->
                                        val ret = sale.alreadyRefundedQty(item.productId)
                                        if (ret > 0L) "${item.productName} x${item.quantity} (-$ret)" else "${item.productName} x${item.quantity}"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = when (sale.parsedPaymentMethod) {
                                                PaymentMethod.CASH -> Icons.Rounded.Payments
                                                PaymentMethod.MM_QR -> Icons.Rounded.QrCode2
                                                PaymentMethod.BANK_QR -> Icons.Rounded.AccountBalance
                                                PaymentMethod.SPLIT -> Icons.Rounded.CallSplit
                                            },
                                            contentDescription = sale.paymentMethod,
                                            tint = if (sale.parsedPaymentMethod == PaymentMethod.MM_QR) {
                                                MmQrNeonBlue
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${sale.itemCount} ${strings.itemsUnit} • ${formatTimestamp(sale.createdAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = formatMmk(sale.totalMmk),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Sale Detail & Receipt Share / Partial Refund Trigger Dialog
    if (selectedSale != null) {
        val sale = selectedSale!!
        val context = LocalContext.current
        val canRefundMore = sale.hasRemainingRefundableItems

        AlertDialog(
            onDismissRequest = { selectedSale = null },
            title = {
                Column {
                    Text(
                        text = sale.receiptNumber,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "${formatTimestamp(sale.createdAt)} • ${strings.cashierLabel}: ${sale.cashierName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sale.items.forEach { item ->
                        val retQty = sale.alreadyRefundedQty(item.productId)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (retQty > 0L) {
                                    "${item.productName} x${item.quantity} (Returned: $retQty)"
                                } else {
                                    "${item.productName} x${item.quantity}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatMmk(item.lineTotalMmk),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                            )
                        }
                    }
                    HorizontalDivider()
                    if (sale.taxMmk > 0L) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(strings.taxLabel, style = MaterialTheme.typography.labelSmall)
                            Text("+${formatMmk(sale.taxMmk)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
                        }
                    }
                    if (sale.serviceChargeMmk > 0L) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(strings.serviceChargeLabel, style = MaterialTheme.typography.labelSmall)
                            Text("+${formatMmk(sale.serviceChargeMmk)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.total, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = formatMmk(sale.totalMmk),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (sale.parsedPaymentMethod == PaymentMethod.SPLIT) {
                        Text(
                            text = "${strings.cashPayment}: ${formatMmk(sale.splitCashMmk)} • ${strings.bankQrPayment}: ${formatMmk(sale.splitBankQrMmk)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!sale.paymentReference.isNullOrBlank()) {
                        Text(
                            text = "Ref: ${sale.paymentReference}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!sale.refundReason.isNullOrBlank()) {
                        Text(
                            text = "${strings.statusRefunded}: ${sale.refundReason}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { ReceiptExporter.shareReceiptAsPdf(context, business, activeBranch, sale) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.sharePdf, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { ReceiptExporter.shareReceiptAsImage(context, business, activeBranch, sale) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.shareImage, maxLines = 1)
                        }
                    }

                    if (isOwner && canRefundMore) {
                        Button(
                            onClick = {
                                selectedSale = null
                                refundTarget = sale
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_refund_dialog_btn")
                        ) {
                            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.processRefund)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedSale = null }) {
                    Text(strings.done)
                }
            }
        )
    }

    // Partial / Full Refund Dialog with per-item quantity steppers
    if (refundTarget != null) {
        val target = refundTarget!!
        var reason by remember(target.id) { mutableStateOf("") }
        val selectedQtyMap = remember(target.id) {
            mutableStateMapOf<String, Long>().apply {
                target.items.forEach { item ->
                    val rem = target.remainingRefundableQty(item.productId)
                    if (rem > 0L) {
                        put(item.productId, rem)
                    }
                }
            }
        }
        val totalSelectedToReturn = selectedQtyMap.values.sum()

        AlertDialog(
            onDismissRequest = { refundTarget = null },
            title = { Text(strings.refundConfirmTitle) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(strings.refundConfirmDesc, style = MaterialTheme.typography.bodySmall)
                    target.items.forEach { item ->
                        val maxRem = target.remainingRefundableQty(item.productId)
                        if (maxRem > 0L) {
                            val chosen = selectedQtyMap[item.productId] ?: 0L
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.productName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${strings.refundQtyRemaining}: $maxRem",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            selectedQtyMap[item.productId] = (chosen - 1L).coerceAtLeast(0L)
                                        },
                                        enabled = chosen > 0L,
                                        modifier = Modifier.testTag("refund_minus_${item.productId}")
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease return qty", modifier = Modifier.size(18.dp))
                                    }
                                    Text(
                                        text = "$chosen",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    IconButton(
                                        onClick = {
                                            selectedQtyMap[item.productId] = (chosen + 1L).coerceAtMost(maxRem)
                                        },
                                        enabled = chosen < maxRem,
                                        modifier = Modifier.testTag("refund_plus_${item.productId}")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Increase return qty", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (totalSelectedToReturn <= 0L) {
                        Text(
                            text = strings.refundSelectItemsHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(strings.refundReasonLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("refund_reason_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRefundSale(target, selectedQtyMap.toMap(), reason)
                        refundTarget = null
                    },
                    enabled = !isBusy && totalSelectedToReturn > 0L,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_refund_btn")
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { refundTarget = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}
