package com.example.ui.dualpos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.MmQrImageStorage
import com.example.dualpos.CustomerCartLine
import com.example.dualpos.CustomerDisplaySettings
import com.example.dualpos.PosDisplaySession
import com.example.dualpos.ThankYouAnimationIntensity
import com.example.dualpos.ThankYouAnimationStyle
import com.example.dualpos.ThankYouBackgroundTheme
import com.example.i18n.formatMmk
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.MmQrCardNavy
import com.example.ui.theme.MmQrCyanGlow
import com.example.ui.theme.MmQrDeepNavy
import com.example.ui.theme.MmQrElectricBlue
import com.example.ui.theme.MmQrGlassSurface
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MmQrMidNavy
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MonoFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * PART 2 — Premium Neon Navy Blue Customer Checkout Preview Screen.
 * Shows business logo, business name, "သင်ဝယ်ယူထားသော ပစ္စည်းများ", itemized receipt,
 * subtotal, discount, and visually prominent grand total in MMK.
 */
@Composable
fun CustomerCheckoutPreviewView(
    storeName: String,
    logoUrl: String?,
    session: PosDisplaySession?,
    paymentNotice: String? = null,
    isNoticeError: Boolean = false,
    modifier: Modifier = Modifier
) {
    val items = session?.items.orEmpty()
    val subtotal = session?.subtotalMmk ?: 0L
    val discount = session?.discountMmk ?: 0L
    val tax = session?.taxMmk ?: 0L
    val serviceCharge = session?.serviceChargeMmk ?: 0L
    val grandTotal = session?.grandTotalMmk ?: 0L

    val infiniteTransition = rememberInfiniteTransition(label = "checkout_ambient")
    val ambientPulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "checkout_pulse"
    )

    BoxWithConstraints(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF040D1E), MmQrDeepNavy, Color(0xFF091B3A))
                )
            )
            .testTag("customer_display_shopping_view")
    ) {
        val isWide = maxWidth >= 700.dp

        // Subtle ambient deep-navy fintech radial light
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(MmQrNeonBlue.copy(alpha = 0.16f * ambientPulse), Color.Transparent),
                    center = Offset(size.width * 0.9f, size.height * 0.12f),
                    radius = size.maxDimension * 0.48f
                ),
                radius = size.maxDimension * 0.48f,
                center = Offset(size.width * 0.9f, size.height * 0.12f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(MmQrLightCyan.copy(alpha = 0.10f * ambientPulse), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.88f),
                    radius = size.maxDimension * 0.42f
                ),
                radius = size.maxDimension * 0.42f,
                center = Offset(size.width * 0.12f, size.height * 0.88f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isWide) 28.dp else 18.dp, vertical = 20.dp)
        ) {
            // Header: Business Logo + Name + Heading + Item Count Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    CustomerStoreLogoBadge(
                        logoUrl = logoUrl,
                        storeName = storeName,
                        sizeDp = 52
                    )
                    Column {
                        Text(
                            text = storeName,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = CrispWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "သင်ဝယ်ယူထားသော ပစ္စည်းများ",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MmQrLightCyan,
                            modifier = Modifier.testTag("customer_checkout_heading_my")
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Surface(
                    color = MmQrElectricBlue.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.2.dp, MmQrLightCyan.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = "${session?.itemCount ?: items.sumOf { it.quantity }} Items",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MmQrLightCyan,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // Optional cancellation / payment retry notice (NEVER triggers thank-you)
            AnimatedVisibility(
                visible = !paymentNotice.isNullOrBlank(),
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(200))
            ) {
                val accent = if (isNoticeError) Color(0xFFF87171) else Color(0xFFFBBF24)
                Surface(
                    color = accent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .testTag("customer_payment_notice_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = paymentNotice.orEmpty(),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = CrispWhite
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    NeonGlassCartListPanel(
                        items = items,
                        modifier = Modifier
                            .weight(1.38f)
                            .fillMaxHeight()
                    )
                    NeonGlassTotalsPanel(
                        subtotal = subtotal,
                        discount = discount,
                        tax = tax,
                        serviceCharge = serviceCharge,
                        grandTotal = grandTotal,
                        expandHeight = true,
                        modifier = Modifier
                            .weight(0.86f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    NeonGlassCartListPanel(
                        items = items,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    NeonGlassTotalsPanel(
                        subtotal = subtotal,
                        discount = discount,
                        tax = tax,
                        serviceCharge = serviceCharge,
                        grandTotal = grandTotal,
                        expandHeight = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun NeonGlassCartListPanel(
    items: List<CustomerCartLine>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MmQrCardNavy.copy(alpha = 0.78f)),
        border = BorderStroke(1.2.dp, MmQrLightCyan.copy(alpha = 0.28f))
    ) {
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ShoppingBag,
                        contentDescription = null,
                        tint = MmQrLightCyan.copy(alpha = 0.55f),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "ပစ္စည်းများ ရွေးချယ်နေပါသည်...",
                        style = MaterialTheme.typography.titleMedium,
                        color = CrispWhite.copy(alpha = 0.72f)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items, key = { "${it.productId}_${it.unitPriceMmk}" }) { line ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF0E2344).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MmQrLightCyan.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customer_cart_item_${line.productId}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (line.imageUri.isNotBlank()) {
                                AsyncImage(
                                    model = MmQrImageStorage.resolveCoilModel(line.imageUri),
                                    contentDescription = line.productName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(1.dp, MmQrLightCyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MmQrElectricBlue.copy(alpha = 0.22f))
                                        .border(1.dp, MmQrLightCyan.copy(alpha = 0.38f), RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${line.quantity}×",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MmQrLightCyan
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = line.productName,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = CrispWhite,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${line.quantity} × ${formatMmk(line.unitPriceMmk)}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                                    color = MmQrLightCyan.copy(alpha = 0.82f)
                                )
                            }

                            Text(
                                text = formatMmk(line.lineTotalMmk),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = CrispWhite
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeonGlassTotalsPanel(
    subtotal: Long,
    discount: Long,
    tax: Long,
    serviceCharge: Long,
    grandTotal: Long,
    expandHeight: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1D3B).copy(alpha = 0.92f)),
        border = BorderStroke(
            width = 1.8.dp,
            brush = Brush.linearGradient(
                listOf(MmQrLightCyan.copy(alpha = 0.85f), MmQrNeonBlue.copy(alpha = 0.65f), MmQrCyanGlow.copy(alpha = 0.85f))
            )
        )
    ) {
        Column(
            modifier = if (expandHeight) {
                Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            },
            verticalArrangement = if (expandHeight) Arrangement.SpaceBetween else Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "CHECKOUT SUMMARY • စာရင်းချုပ်",
                    style = MaterialTheme.typography.labelLarge.copy(
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MmQrLightCyan
                )
                NeonSummaryRow(label = "Subtotal • စုစုပေါင်း", value = formatMmk(subtotal))
                if (discount > 0L) {
                    NeonSummaryRow(
                        label = "Discount • လျှော့စျေး",
                        value = "-${formatMmk(discount)}",
                        valueColor = Color(0xFF34D399)
                    )
                }
                if (tax > 0L) {
                    NeonSummaryRow(label = "Tax • အခွန်", value = formatMmk(tax))
                }
                if (serviceCharge > 0L) {
                    NeonSummaryRow(label = "Service • ဝန်ဆောင်ခ", value = formatMmk(serviceCharge))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(color = MmQrLightCyan.copy(alpha = 0.25f))
                Text(
                    text = "ကျသင့်ငွေ စုစုပေါင်း • GRAND TOTAL",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MmQrLightCyan
                )
                Text(
                    text = formatMmk(grandTotal),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 42.sp
                    ),
                    color = CrispWhite,
                    modifier = Modifier.testTag("customer_display_grand_total")
                )
            }
        }
    }
}

@Composable
private fun NeonSummaryRow(
    label: String,
    value: String,
    valueColor: Color = CrispWhite
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = CrispWhite.copy(alpha = 0.78f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor
        )
    }
}

/**
 * PART 3 — Dedicated Cash Payment Customer Screen.
 * Prioritizes exact amount due in MMK with title "ငွေသားဖြင့် ပေးချေရန်",
 * label "ကျသင့်ငွေ", subtle payment pulse animation, and WAITING_FOR_CASHIER_CONFIRMATION status.
 * Strictly NEVER shows MM QR image, banking info, or fake payment success.
 */
@Composable
fun CustomerCashPaymentView(
    storeName: String,
    logoUrl: String?,
    session: PosDisplaySession?,
    modifier: Modifier = Modifier
) {
    val grandTotal = session?.grandTotalMmk ?: 0L
    val infiniteTransition = rememberInfiniteTransition(label = "cash_payment_anim")
    val ringScale by infiniteTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cash_ring_scale"
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cash_glow_alpha"
    )

    BoxWithConstraints(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF040D1E), MmQrDeepNavy, MmQrMidNavy)
                )
            )
            .padding(20.dp)
            .testTag("customer_display_payment_selection_view"),
        contentAlignment = Alignment.Center
    ) {
        val compactHeight = maxHeight < 580.dp

        // Ambient subtle deep-navy light field
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(MmQrElectricBlue.copy(alpha = 0.24f * glowAlpha), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.minDimension * 0.62f
                ),
                radius = size.minDimension * 0.62f,
                center = Offset(size.width * 0.5f, size.height * 0.42f)
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 780.dp)
                .testTag("customer_cash_payment_view"),
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(containerColor = MmQrCardNavy.copy(alpha = 0.88f)),
            border = BorderStroke(
                width = 2.dp,
                brush = Brush.linearGradient(
                    listOf(
                        MmQrLightCyan.copy(alpha = 0.9f),
                        MmQrNeonBlue.copy(alpha = 0.7f),
                        MmQrCyanGlow.copy(alpha = 0.85f)
                    )
                )
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (compactHeight) 20.dp else 36.dp,
                        vertical = if (compactHeight) 16.dp else 34.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 10.dp else 20.dp)
            ) {
                // Store Identity
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CustomerStoreLogoBadge(
                        logoUrl = logoUrl,
                        storeName = storeName,
                        sizeDp = if (compactHeight) 32 else 42
                    )
                    Text(
                        text = storeName,
                        style = (if (compactHeight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                            .copy(fontWeight = FontWeight.Bold),
                        color = CrispWhite.copy(alpha = 0.92f)
                    )
                }

                // Subtle Cash Payment Pulse Emblem
                Box(
                    modifier = Modifier.size(if (compactHeight) 64.dp else 104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = MmQrLightCyan.copy(alpha = 0.18f * glowAlpha),
                            radius = (size.minDimension / 2f) * ringScale
                        )
                        drawCircle(
                            color = MmQrLightCyan.copy(alpha = 0.55f),
                            radius = size.minDimension * 0.39f,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Payments,
                        contentDescription = "Cash Payment",
                        tint = MmQrLightCyan,
                        modifier = Modifier.size(if (compactHeight) 28.dp else 44.dp)
                    )
                }

                // Exact Myanmar Cash Payment Title
                Text(
                    text = "ငွေသားဖြင့် ပေးချေရန်",
                    style = (if (compactHeight) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                        .copy(fontWeight = FontWeight.ExtraBold),
                    color = MmQrLightCyan,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("customer_cash_title")
                )

                // Prominent Exact Amount Due Panel ("ကျသင့်ငွေ")
                Surface(
                    color = Color(0xFF06152B).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.5.dp, MmQrLightCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (compactHeight) 16.dp else 28.dp,
                                vertical = if (compactHeight) 12.dp else 24.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 4.dp else 8.dp)
                    ) {
                        Text(
                            text = "ကျသင့်ငွေ",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MmQrLightCyan,
                            modifier = Modifier.testTag("customer_cash_amount_label")
                        )
                        Text(
                            text = formatMmk(grandTotal),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (compactHeight) 36.sp else 54.sp
                            ),
                            color = CrispWhite,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("customer_payment_selection_total")
                        )
                    }
                }

                // Explicit Waiting For Cashier Confirmation Status (never fake success!)
                Surface(
                    color = MmQrElectricBlue.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MmQrLightCyan.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = MmQrLightCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "ငွေကိုင်မှ အတည်ပြုမှု စောင့်ဆိုင်းနေပါသည် • WAITING FOR CASHIER",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = CrispWhite,
                            modifier = Modifier.testTag("customer_cash_waiting_status")
                        )
                    }
                }
            }
        }
    }
}

/**
 * PART 4 — Futuristic Neon Navy Blue MM QR Payment Customer Screen.
 *
 * Visual hierarchy:
 * 1. Exact Amount in MMK
 * 2. Central Glassmorphism Card with Animated Neon Blue Border & Unobstructed Exact Merchant MM QR Image
 * 3. Instructions: "သင့် Banking App ဖြင့် QR Code ကို Scan ဖတ်ပြီး ငွေပေးချေပါ။"
 * 4. Business Name & Header: "MM QR ဖြင့် ငွေပေးချေရန်"
 *
 * Floating light particles are drawn strictly OUTSIDE the QR quiet zone so scanning is 100% unobstructed.
 */
@Composable
fun CustomerMmQrPaymentView(
    storeName: String,
    logoUrl: String?,
    session: PosDisplaySession?,
    modifier: Modifier = Modifier
) {
    val qrUrl = session?.mmQrImageUrl.orEmpty()
    val qrModel = remember(qrUrl) { qrUrl.takeIf { it.isNotBlank() }?.let { MmQrImageStorage.resolveCoilModel(it) } }
    val amount = session?.grandTotalMmk ?: 0L

    val infiniteTransition = rememberInfiniteTransition(label = "neon_mmqr_atmosphere")
    val borderSweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neon_border_sweep"
    )
    val particlePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "floating_particles"
    )

    BoxWithConstraints(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF030B1A), MmQrDeepNavy, MmQrMidNavy, Color(0xFF051329))
                )
            )
            .testTag("customer_display_mmqr_view")
    ) {
        val isWide = maxWidth >= 700.dp

        // Subtle ambient halos + floating light particles strictly around the outer edges (outside QR quiet zone!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(MmQrCyanGlow.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset(w * 0.14f, h * 0.16f),
                    radius = w * 0.45f
                ),
                radius = w * 0.45f,
                center = Offset(w * 0.14f, h * 0.16f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(MmQrNeonBlue.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.84f),
                    radius = w * 0.50f
                ),
                radius = w * 0.50f,
                center = Offset(w * 0.88f, h * 0.84f)
            )

            // Outer-perimeter floating light particles (strictly outside central QR safe zone)
            val edgeSeeds = listOf(
                Pair(0.06f, 0.18f), Pair(0.11f, 0.78f), Pair(0.05f, 0.52f),
                Pair(0.94f, 0.20f), Pair(0.92f, 0.65f), Pair(0.88f, 0.90f),
                Pair(0.24f, 0.06f), Pair(0.76f, 0.07f), Pair(0.30f, 0.95f)
            )
            edgeSeeds.forEachIndexed { idx, (fx, fy) ->
                val dx = cos(particlePhase + idx * 0.9f) * 10.dp.toPx()
                val dy = sin(particlePhase + idx * 1.1f) * 12.dp.toPx()
                val r = (2.5f + (idx % 3) * 1.5f).dp.toPx()
                drawCircle(
                    color = MmQrLightCyan.copy(alpha = 0.28f + 0.18f * sin(particlePhase + idx)),
                    radius = r,
                    center = Offset(w * fx + dx, h * fy + dy)
                )
            }
        }

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1120.dp)
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Hierarchy 1 (Amount) + 3 (Instructions) + 4 (Business Name) + Waiting Status
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    NeonMmQrInfoColumn(
                        storeName = storeName,
                        logoUrl = logoUrl,
                        amount = amount,
                        centered = false
                    )
                }

                // Hierarchy 2 (Central Glassmorphism Illuminated QR Card — unobstructed quiet zone!)
                NeonMerchantQrCard(
                    qrModel = qrModel,
                    borderSweep = borderSweep,
                    modifier = Modifier
                        .weight(1.02f)
                        .fillMaxHeight(0.92f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Amount & Header first
                NeonMmQrCompactHeader(storeName = storeName, logoUrl = logoUrl, amount = amount)
                // 2. Large Unobstructed QR Card
                NeonMerchantQrCard(
                    qrModel = qrModel,
                    borderSweep = borderSweep,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                )
                // 3. Instructions & Waiting Status
                Text(
                    text = "သင့် Banking App ဖြင့် QR Code ကို Scan ဖတ်ပြီး ငွေပေးချေပါ။",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = CrispWhite.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("customer_mmqr_instruction_text")
                )
                NeonMmQrWaitingBadge()
            }
        }
    }
}

@Composable
private fun NeonMerchantQrCard(
    qrModel: Any?,
    borderSweep: Float,
    modifier: Modifier = Modifier
) {
    val angle = borderSweep * 2f * PI.toFloat()
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            MmQrLightCyan,
            MmQrElectricBlue,
            MmQrCyanGlow,
            MmQrNeonBlue
        ),
        start = Offset(cos(angle) * 400f + 400f, sin(angle) * 400f + 400f),
        end = Offset(-cos(angle) * 400f + 400f, -sin(angle) * 400f + 400f)
    )

    // Outer glassmorphism neon halo frame (strictly OUTSIDE the pure white QR quiet zone!)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(32.dp),
        color = MmQrGlassSurface,
        border = BorderStroke(2.5.dp, borderBrush)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            // Pure white unobstructed QR quiet zone card — zero overlays, zero particles, zero distortion!
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CrispWhite,
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (qrModel != null) {
                        AsyncImage(
                            model = qrModel,
                            contentDescription = "Merchant Myanmar MM QR Code",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .testTag("customer_display_exact_mmqr_image")
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = MmQrDeepNavy,
                                modifier = Modifier.size(64.dp)
                            )
                            Text(
                                text = "MM QR image not uploaded in Owner Settings",
                                style = MaterialTheme.typography.titleMedium,
                                color = MmQrDeepNavy,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeonMmQrInfoColumn(
    storeName: String,
    logoUrl: String?,
    amount: Long,
    centered: Boolean
) {
    val align = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start

    Column(
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Hierarchy 1: Amount (most visually prominent)
        Surface(
            color = MmQrCardNavy.copy(alpha = 0.88f),
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(
                1.8.dp,
                Brush.linearGradient(listOf(MmQrLightCyan, MmQrElectricBlue))
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = align,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "MM QR ဖြင့် ငွေပေးချေရန်",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MmQrLightCyan,
                    modifier = Modifier.testTag("customer_mmqr_title_my")
                )
                Text(
                    text = formatMmk(amount),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 46.sp
                    ),
                    color = CrispWhite,
                    modifier = Modifier.testTag("customer_display_mmqr_amount")
                )
            }
        }

        // Hierarchy 3: Payment Instructions
        Text(
            text = "သင့် Banking App ဖြင့် QR Code ကို Scan ဖတ်ပြီး ငွေပေးချေပါ။",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = CrispWhite.copy(alpha = 0.92f),
            textAlign = textAlign,
            modifier = Modifier.testTag("customer_mmqr_instruction_text")
        )
        Text(
            text = "KBZPay • WavePay • CB Pay • AYA Pay • uabpay • MM QR",
            style = MaterialTheme.typography.labelLarge,
            color = MmQrLightCyan.copy(alpha = 0.8f),
            textAlign = textAlign
        )

        // Waiting status badge (never auto-confirms)
        NeonMmQrWaitingBadge()

        // Hierarchy 4: Business Name & Logo
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            CustomerStoreLogoBadge(logoUrl = logoUrl, storeName = storeName, sizeDp = 40)
            Text(
                text = storeName,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = CrispWhite.copy(alpha = 0.88f),
                textAlign = textAlign
            )
        }
    }
}

@Composable
private fun NeonMmQrCompactHeader(
    storeName: String,
    logoUrl: String?,
    amount: Long
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CustomerStoreLogoBadge(logoUrl = logoUrl, storeName = storeName, sizeDp = 34)
            Text(
                text = storeName,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = CrispWhite.copy(alpha = 0.9f)
            )
        }
        Text(
            text = "MM QR ဖြင့် ငွေပေးချေရန်",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MmQrLightCyan,
            modifier = Modifier.testTag("customer_mmqr_title_my")
        )
        Text(
            text = formatMmk(amount),
            style = MaterialTheme.typography.displaySmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 38.sp
            ),
            color = CrispWhite,
            modifier = Modifier.testTag("customer_display_mmqr_amount")
        )
    }
}

@Composable
private fun NeonMmQrWaitingBadge() {
    Surface(
        color = MmQrElectricBlue.copy(alpha = 0.20f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.2.dp, MmQrLightCyan.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = MmQrLightCyan,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "ငွေပေးချေမှုကို စောင့်ဆိုင်းနေပါသည်",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = CrispWhite,
                modifier = Modifier.testTag("customer_mmqr_waiting_status")
            )
        }
    }
}

/**
 * PART 6 & PART 7 — Premium Neon Navy Blue Customer Thank-You Animation Screen.
 * Reusable for both real server-confirmed completion on the Customer Display tablet AND
 * live preview in Owner Settings → Customer Display → Thank You Screen (without creating a sale).
 */
@Composable
fun CustomerThankYouView(
    storeName: String,
    settings: CustomerDisplaySettings?,
    paidAmountMmk: Long,
    receiptNumber: String,
    countdownSec: Int,
    isPreviewMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val effectiveSettings = settings ?: CustomerDisplaySettings()
    val theme = effectiveSettings.parsedThankYouBackgroundTheme
    val animStyle = effectiveSettings.parsedThankYouAnimationStyle
    val intensity = effectiveSettings.parsedThankYouAnimationIntensity
    val borderColor = parseHexColorOrDefault(effectiveSettings.thankYouBorderColorHex, MmQrLightCyan)
    val textColor = parseHexColorOrDefault(effectiveSettings.thankYouTextColorHex, CrispWhite)
    val bgTop = parseHexColorOrDefault(theme.topHex, Color(0xFF050E1E))
    val bgMid = parseHexColorOrDefault(theme.midHex, Color(0xFF0A1E3D))
    val bgBottom = parseHexColorOrDefault(theme.bottomHex, Color(0xFF040A16))

    // Animated checkmark path draw-in
    val checkProgress = remember(receiptNumber, isPreviewMode) { Animatable(0f) }
    LaunchedEffect(receiptNumber, isPreviewMode) {
        checkProgress.snapTo(0f)
        checkProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "thank_you_neon_sweep")
    val sweepPos by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (2600 / intensity.factor).toInt().coerceIn(1400, 4200),
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "light_sweep"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "thank_you_glow"
    )

    Box(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(bgTop, bgMid, bgBottom)))
            .padding(28.dp)
            .testTag("customer_display_payment_completed_view"),
        contentAlignment = Alignment.Center
    ) {
        // Ambient neon light field & soft blue light sweep
        Canvas(modifier = Modifier.fillMaxSize()) {
            val haloAlpha = (0.24f * glowPulse * intensity.factor).coerceIn(0.08f, 0.42f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(borderColor.copy(alpha = haloAlpha), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.42f),
                    radius = size.maxDimension * 0.55f
                ),
                radius = size.maxDimension * 0.55f,
                center = Offset(size.width * 0.5f, size.height * 0.42f)
            )
            if (animStyle == ThankYouAnimationStyle.AURORA_SWEEP || animStyle == ThankYouAnimationStyle.NEON_RING_CHECK) {
                val xCenter = size.width * sweepPos
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            borderColor.copy(alpha = (0.12f * intensity.factor).coerceAtMost(0.22f)),
                            Color.Transparent
                        ),
                        start = Offset(xCenter - size.width * 0.25f, 0f),
                        end = Offset(xCenter + size.width * 0.25f, size.height)
                    )
                )
            }
        }

        // Glassmorphism Thank-You Card with Neon Cyan Glowing Frame
        Surface(
            shape = RoundedCornerShape(34.dp),
            color = Color(0xFF0A1C3A).copy(alpha = 0.86f),
            border = BorderStroke(
                width = if (animStyle == ThankYouAnimationStyle.MINIMAL_FADE) 1.5.dp else 2.5.dp,
                brush = Brush.linearGradient(
                    listOf(
                        borderColor.copy(alpha = 0.95f),
                        MmQrElectricBlue.copy(alpha = 0.72f),
                        borderColor.copy(alpha = 0.90f)
                    )
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .testTag("customer_thank_you_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 34.dp, vertical = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (isPreviewMode) {
                    Surface(
                        color = borderColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "PREVIEW ONLY • NO REAL SALE CREATED",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = borderColor,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Optional Store Logo + Optional Business Name
                if (effectiveSettings.thankYouShowStoreLogo || effectiveSettings.thankYouShowBusinessName) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (effectiveSettings.thankYouShowStoreLogo) {
                            CustomerStoreLogoBadge(
                                logoUrl = effectiveSettings.logoImageUrl,
                                storeName = storeName,
                                sizeDp = 46
                            )
                        }
                        if (effectiveSettings.thankYouShowBusinessName) {
                            Text(
                                text = storeName,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = textColor.copy(alpha = 0.92f),
                                modifier = Modifier.testTag("customer_thank_you_business_name")
                            )
                        }
                    }
                }

                // Animated Neon Vector Checkmark Emblem
                Box(
                    modifier = Modifier.size(116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val baseRadius = size.minDimension * 0.42f
                        val pulseRadius = if (animStyle == ThankYouAnimationStyle.PULSE_GLOW) {
                            baseRadius * (1.0f + 0.14f * glowPulse)
                        } else {
                            baseRadius * 1.12f
                        }
                        // Soft outer glow ring
                        drawCircle(
                            color = borderColor.copy(alpha = (0.18f * glowPulse * intensity.factor).coerceAtMost(0.32f)),
                            radius = pulseRadius,
                            center = center
                        )
                        // Neon inner ring
                        drawCircle(
                            color = borderColor.copy(alpha = 0.22f),
                            radius = baseRadius,
                            center = center
                        )
                        drawCircle(
                            color = borderColor,
                            radius = baseRadius,
                            center = center,
                            style = Stroke(width = 4.dp.toPx())
                        )
                        // Animated vector checkmark stroke
                        val p = checkProgress.value
                        val start = Offset(size.width * 0.31f, size.height * 0.52f)
                        val mid = Offset(size.width * 0.45f, size.height * 0.65f)
                        val end = Offset(size.width * 0.70f, size.height * 0.37f)
                        val path = Path().apply {
                            moveTo(start.x, start.y)
                            val firstLeg = (p / 0.45f).coerceIn(0f, 1f)
                            lineTo(
                                start.x + (mid.x - start.x) * firstLeg,
                                start.y + (mid.y - start.y) * firstLeg
                            )
                            if (p > 0.45f) {
                                val secondLeg = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                                lineTo(
                                    mid.x + (end.x - mid.x) * secondLeg,
                                    mid.y + (end.y - mid.y) * secondLeg
                                )
                            }
                        }
                        drawPath(
                            path = path,
                            color = textColor,
                            style = Stroke(
                                width = 6.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                // Myanmar Thank-You Message (Default: "ဝယ်ယူအားပေးမှုအတွက် ကျေးဇူးတင်ရှိပါသည်။")
                Text(
                    text = effectiveSettings.resolvedThankYouMy,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = textColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("customer_payment_success_my")
                )

                // English Thank-You Message (Default: "Thank you for shopping with us!")
                Text(
                    text = effectiveSettings.resolvedThankYouEn,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = borderColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("customer_payment_success_en")
                )

                // Paid Amount & Receipt Pill (shown on confirmed real transactions)
                if (paidAmountMmk > 0L || receiptNumber.isNotBlank()) {
                    Surface(
                        color = Color(0xFF061327).copy(alpha = 0.85f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (paidAmountMmk > 0L) {
                                Text(
                                    text = formatMmk(paidAmountMmk),
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = textColor
                                )
                            }
                            if (receiptNumber.isNotBlank()) {
                                Text(
                                    text = "Receipt #$receiptNumber",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                    color = borderColor.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }

                if (countdownSec > 0) {
                    Text(
                        text = "Returning to welcome screen in ${countdownSec}s...",
                        style = MaterialTheme.typography.labelLarge,
                        color = textColor.copy(alpha = 0.68f),
                        modifier = Modifier.testTag("customer_thank_you_countdown")
                    )
                }
            }
        }
    }
}

@Composable
fun CustomerStoreLogoBadge(
    logoUrl: String?,
    storeName: String,
    sizeDp: Int = 46
) {
    val resolvedModel = remember(logoUrl) {
        logoUrl?.takeIf { it.isNotBlank() }?.let { MmQrImageStorage.resolveCoilModel(it) }
    }
    if (resolvedModel != null) {
        AsyncImage(
            model = resolvedModel,
            contentDescription = "$storeName Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.2.dp, MmQrLightCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .testTag("customer_store_logo_image")
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MmQrElectricBlue.copy(alpha = 0.24f))
                .border(1.2.dp, MmQrLightCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Storefront,
                contentDescription = storeName,
                tint = MmQrLightCyan,
                modifier = Modifier.size((sizeDp * 0.55f).dp)
            )
        }
    }
}

fun parseHexColorOrDefault(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        Color(android.graphics.Color.parseColor(hex.trim()))
    }.getOrDefault(fallback)
}
