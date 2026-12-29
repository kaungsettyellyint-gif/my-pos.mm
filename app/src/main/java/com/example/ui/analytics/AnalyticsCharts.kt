package com.example.ui.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analytics.BreakdownEntry
import com.example.analytics.ProductAnalyticsRow
import com.example.analytics.TrendBucket
import com.example.i18n.formatMmk
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.MonoFontFamily
import kotlin.math.max

private val ChartCyan = Color(0xFF38BDF8)
private val ChartEmerald = Color(0xFF22C55E)
private val ChartAmber = Color(0xFFF59E0B)
private val ChartViolet = Color(0xFFA855F7)
private val ChartRose = Color(0xFFF43F5E)

@Composable
fun SalesProfitTrendChartCard(
    title: String,
    subtitle: String,
    points: List<TrendBucket>,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ChartLegendDot(color = GoldPrimary, label = "Net Sales")
                ChartLegendDot(color = ChartEmerald, label = "Gross Profit")
                ChartLegendDot(color = ChartCyan, label = "Purchases")
            }

            if (points.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No transactions in this period",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(185.dp)
                ) {
                    val maxVal = max(
                        1L,
                        points.maxOf { maxOf(it.netSalesMmk, it.grossProfitMmk, it.purchasesMmk, 0L) }
                    ).toFloat()

                    val leftPad = 8.dp.toPx()
                    val rightPad = 8.dp.toPx()
                    val topPad = 12.dp.toPx()
                    val bottomPad = 12.dp.toPx()
                    val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                    for (i in 0..3) {
                        val y = topPad + chartH * (i / 3f)
                        drawLine(
                            color = gridColor,
                            start = Offset(leftPad, y),
                            end = Offset(size.width - rightPad, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val stepX = if (points.size <= 1) 0f else chartW / (points.size - 1).toFloat()

                    fun xFor(index: Int): Float =
                        if (points.size <= 1) leftPad + chartW / 2f else leftPad + index * stepX

                    fun yFor(value: Long): Float {
                        val clamped = value.coerceAtLeast(0L).toFloat()
                        return topPad + chartH - (clamped / maxVal) * chartH
                    }

                    val barW = (chartW / max(points.size, 6) * 0.42f).coerceIn(6.dp.toPx(), 22.dp.toPx())
                    points.forEachIndexed { idx, pt ->
                        if (pt.purchasesMmk > 0L) {
                            val cx = xFor(idx)
                            val y = yFor(pt.purchasesMmk)
                            drawRoundRect(
                                color = ChartCyan.copy(alpha = 0.28f),
                                topLeft = Offset(cx - barW / 2f, y),
                                size = Size(barW, (topPad + chartH - y).coerceAtLeast(2f)),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }

                    val salesPath = Path()
                    val areaPath = Path()
                    points.forEachIndexed { idx, pt ->
                        val x = xFor(idx)
                        val y = yFor(pt.netSalesMmk)
                        if (idx == 0) {
                            salesPath.moveTo(x, y)
                            areaPath.moveTo(x, topPad + chartH)
                            areaPath.lineTo(x, y)
                        } else {
                            salesPath.lineTo(x, y)
                            areaPath.lineTo(x, y)
                        }
                    }
                    areaPath.lineTo(xFor(points.lastIndex), topPad + chartH)
                    areaPath.close()

                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(GoldPrimary.copy(alpha = 0.30f), Color.Transparent),
                            startY = topPad,
                            endY = topPad + chartH
                        )
                    )
                    drawPath(
                        path = salesPath,
                        color = GoldPrimary,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val profitPath = Path()
                    points.forEachIndexed { idx, pt ->
                        val x = xFor(idx)
                        val y = yFor(pt.grossProfitMmk)
                        if (idx == 0) profitPath.moveTo(x, y) else profitPath.lineTo(x, y)
                    }
                    drawPath(
                        path = profitPath,
                        color = ChartEmerald,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )

                    points.forEachIndexed { idx, pt ->
                        val x = xFor(idx)
                        drawCircle(color = GoldBright, radius = 3.5.dp.toPx(), center = Offset(x, yFor(pt.netSalesMmk)))
                        drawCircle(color = ChartEmerald, radius = 3.dp.toPx(), center = Offset(x, yFor(pt.grossProfitMmk)))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = points.first().label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (points.size > 2) {
                        Text(
                            text = points[points.size / 2].label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (points.size > 1) {
                        Text(
                            text = points.last().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PaymentMixDonutCard(
    title: String,
    breakdowns: List<BreakdownEntry>,
    modifier: Modifier = Modifier
) {
    val palette = listOf(GoldPrimary, ChartCyan, ChartEmerald, ChartViolet, ChartAmber, ChartRose)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            if (breakdowns.isEmpty()) {
                Text(
                    text = "No completed payments in range",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Canvas(modifier = Modifier.size(128.dp)) {
                        val total = breakdowns.sumOf { it.amountMmk }.coerceAtLeast(1L).toFloat()
                        val strokeW = 22.dp.toPx()
                        val inset = strokeW / 2f
                        val arcSize = Size(size.width - strokeW, size.height - strokeW)
                        var startAngle = -90f
                        breakdowns.forEachIndexed { idx, row ->
                            val sweep = (row.amountMmk / total) * 360f
                            if (sweep > 0.5f) {
                                drawArc(
                                    color = palette[idx % palette.size],
                                    startAngle = startAngle,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                                )
                                startAngle += sweep
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        breakdowns.forEachIndexed { idx, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(palette[idx % palette.size])
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${row.label} (${row.count})",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${"%.0f".format(row.sharePercent)}%",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProductRankingBarsCard(
    title: String,
    rows: List<ProductAnalyticsRow>,
    metricLabel: String = "Gross Profit",
    useRevenue: Boolean = false,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = metricLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (rows.isEmpty()) {
                Text(
                    text = "No product sales yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val topRows = rows.take(6)
                val maxVal = max(
                    1L,
                    topRows.maxOf { if (useRevenue) it.totalSalesRevenueMmk else it.grossProfitMmk.coerceAtLeast(0L) }
                ).toFloat()
                topRows.forEach { row ->
                    val value = if (useRevenue) row.totalSalesRevenueMmk else row.grossProfitMmk
                    val fraction = (value.coerceAtLeast(0L) / maxVal).coerceIn(0.04f, 1f)
                    val barColor = if (value < 0L) ChartRose else if (useRevenue) GoldPrimary else ChartEmerald
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${row.productName} (${row.quantitySold} sold)",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatMmk(value),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = barColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(barColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
