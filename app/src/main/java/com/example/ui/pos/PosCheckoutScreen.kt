package com.example.ui.pos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Branch
import com.example.data.Business
import com.example.data.CartItem
import com.example.data.CheckoutTotals
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.ReceiptExporter
import com.example.data.Sale
import com.example.dualpos.CustomerDisplayStage
import com.example.dualpos.DualPosConnectionStatus
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatMmk
import com.example.i18n.formatTimestamp
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.StockStatusBadge
import com.example.ui.theme.GoldBright
import com.example.ui.theme.LocalPosColors
import com.example.ui.theme.MmQrDeepNavy
import com.example.ui.theme.MmQrLightCyan
import com.example.ui.theme.MmQrNeonBlue
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NavyDeep

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosCheckoutScreen(
    business: Business?,
    activeBranch: Branch?,
    products: List<Product>,
    cartItems: List<CartItem>,
    checkoutTotals: CheckoutTotals,
    isBusy: Boolean,
    completedReceipt: Sale?,
    mmQrConfigured: Boolean = false,
    pendingMmQrCount: Int = 0,
    isDualTabletEnabled: Boolean = false,
    dualPosConnectionStatus: DualPosConnectionStatus? = null,
    dualPosDisplayStage: CustomerDisplayStage? = null,
    dualPosActiveTransactionId: String = "",
    onAddProduct: (Product) -> Unit,
    onUpdateQuantity: (Product, Long) -> Unit,
    onUpdateItemPrice: (Product, Long) -> Unit = { _, _ -> },
    onRemoveFromCart: (String) -> Unit,
    onDiscountChanged: (Long) -> Unit,
    onClearCart: () -> Unit,
    onOpenScanner: () -> Unit,
    onInitiateMmQrPayment: () -> Unit = {},
    onOpenPendingMmQr: () -> Unit = {},
    onOpenDualTabletSettings: () -> Unit = {},
    onPaymentSelectionPreviewChanged: (Boolean, PaymentMethod?) -> Unit = { _, _ -> },
    onCompleteSale: (
        method: PaymentMethod,
        cashReceivedMmk: Long,
        splitCashMmk: Long,
        splitBankQrMmk: Long,
        paymentReference: String?
    ) -> Unit,
    onDismissReceipt: () -> Unit
) {
    val strings = LocalPosStrings.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showPhoneCartSheet by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }

    val activeProducts = remember(products) { products.filterNot { it.archived } }
    val categories = remember(activeProducts) {
        activeProducts.map { it.category }.distinct().sorted()
    }
    val filteredProducts = remember(activeProducts, searchQuery, selectedCategory) {
        activeProducts.filter { prod ->
            val matchesCat = selectedCategory == null || prod.category == selectedCategory
            val q = searchQuery.trim()
            val matchesQuery = q.isBlank() ||
                prod.name.contains(q, ignoreCase = true) ||
                prod.barcode.contains(q, ignoreCase = true) ||
                prod.sku.contains(q, ignoreCase = true)
            matchesCat && matchesQuery
        }
    }

    val totalUnitsInCart = remember(cartItems) { cartItems.sumOf { it.quantity } }
    val cartQtyByProduct = remember(cartItems) { cartItems.associate { it.product.id to it.quantity } }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Side-by-side split pane on unfolded foldables (>= 700dp) and tablets (>= 840dp)
        val isSplitLayout = maxWidth >= 700.dp
        val gridColumns = when {
            maxWidth >= 1040.dp -> 3
            isSplitLayout -> 2
            maxWidth >= 520.dp -> 3
            else -> 2
        }

        if (isSplitLayout) {
            Row(modifier = Modifier.fillMaxSize()) {
                PosCatalogPane(
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    categories = categories,
                    selectedCategory = selectedCategory,
                    onCategorySelected = { selectedCategory = it },
                    products = filteredProducts,
                    cartQtyByProduct = cartQtyByProduct,
                    pendingMmQrCount = pendingMmQrCount,
                    onOpenPendingMmQr = onOpenPendingMmQr,
                    onProductClick = onAddProduct,
                    onOpenScanner = onOpenScanner,
                    columns = gridColumns,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                )
                HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                ) {
                    PosCartPane(
                        cartItems = cartItems,
                        totals = checkoutTotals,
                        taxRatePercent = business?.taxRatePercent ?: 0L,
                        serviceChargePercent = business?.serviceChargePercent ?: 0L,
                        isBusy = isBusy,
                        isDualTabletEnabled = isDualTabletEnabled,
                        dualPosConnectionStatus = dualPosConnectionStatus,
                        dualPosDisplayStage = dualPosDisplayStage,
                        dualPosActiveTransactionId = dualPosActiveTransactionId,
                        onOpenDualTabletSettings = onOpenDualTabletSettings,
                        onUpdateQuantity = onUpdateQuantity,
                        onUpdateItemPrice = onUpdateItemPrice,
                        onRemoveFromCart = onRemoveFromCart,
                        onDiscountChanged = onDiscountChanged,
                        onClearCart = onClearCart,
                        onCheckoutClick = {
                            showPaymentDialog = true
                            onPaymentSelectionPreviewChanged(true, null)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                PosCatalogPane(
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    categories = categories,
                    selectedCategory = selectedCategory,
                    onCategorySelected = { selectedCategory = it },
                    products = filteredProducts,
                    cartQtyByProduct = cartQtyByProduct,
                    pendingMmQrCount = pendingMmQrCount,
                    onOpenPendingMmQr = onOpenPendingMmQr,
                    onProductClick = onAddProduct,
                    onOpenScanner = onOpenScanner,
                    columns = gridColumns,
                    bottomExtraPadding = if (cartItems.isNotEmpty()) 96.dp else 16.dp,
                    modifier = Modifier.fillMaxSize()
                )

                // Sticky Bottom Checkout Bar on Phone when cart has items
                if (cartItems.isNotEmpty()) {
                    Surface(
                        color = NavyDeep,
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 8.dp,
                        onClick = { showPhoneCartSheet = true },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("pos_phone_cart_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = GoldBright,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "$totalUnitsInCart",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = NavyDeep,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = strings.cartTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                                    )
                                    Text(
                                        text = formatMmk(checkoutTotals.totalMmk),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = GoldBright
                                    )
                                }
                            }
                            Surface(
                                color = GoldBright,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = "${strings.checkoutBtn} →",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = NavyDeep,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Phone Cart Bottom Sheet
    if (showPhoneCartSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPhoneCartSheet = false },
            sheetState = sheetState
        ) {
            PosCartPane(
                cartItems = cartItems,
                totals = checkoutTotals,
                taxRatePercent = business?.taxRatePercent ?: 0L,
                serviceChargePercent = business?.serviceChargePercent ?: 0L,
                isBusy = isBusy,
                isDualTabletEnabled = isDualTabletEnabled,
                dualPosConnectionStatus = dualPosConnectionStatus,
                dualPosDisplayStage = dualPosDisplayStage,
                dualPosActiveTransactionId = dualPosActiveTransactionId,
                onOpenDualTabletSettings = onOpenDualTabletSettings,
                onUpdateQuantity = onUpdateQuantity,
                onUpdateItemPrice = onUpdateItemPrice,
                onRemoveFromCart = onRemoveFromCart,
                onDiscountChanged = onDiscountChanged,
                onClearCart = {
                    onClearCart()
                    showPhoneCartSheet = false
                },
                onCheckoutClick = {
                    showPhoneCartSheet = false
                    showPaymentDialog = true
                    onPaymentSelectionPreviewChanged(true, null)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(560.dp)
            )
        }
    }

    // Two Primary Payment Methods Checkout Dialog (CASH & MYANMAR MM QR ONLY)
    if (showPaymentDialog && cartItems.isNotEmpty()) {
        PosPaymentDialog(
            totalMmk = checkoutTotals.totalMmk,
            itemCount = totalUnitsInCart,
            mmQrConfigured = mmQrConfigured,
            isBusy = isBusy,
            onDismiss = {
                showPaymentDialog = false
                onPaymentSelectionPreviewChanged(false, null)
            },
            onMethodHighlighted = { method ->
                onPaymentSelectionPreviewChanged(true, method)
            },
            onConfirmCashPayment = { cashReceived ->
                showPaymentDialog = false
                onPaymentSelectionPreviewChanged(false, null)
                onCompleteSale(PaymentMethod.CASH, cashReceived, 0L, 0L, null)
            },
            onSelectMmQrPayment = {
                showPaymentDialog = false
                onPaymentSelectionPreviewChanged(true, PaymentMethod.MM_QR)
                onInitiateMmQrPayment()
            }
        )
    }

    // Completed Sale Digital Receipt Dialog
    if (completedReceipt != null) {
        DigitalReceiptDialog(
            business = business,
            branch = activeBranch,
            sale = completedReceipt,
            onDismiss = onDismissReceipt
        )
    }
}

@Composable
private fun PosCatalogPane(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    categories: List<String>,
    selectedCategory: String?,
    onCategorySelected: (String?) -> Unit,
    products: List<Product>,
    cartQtyByProduct: Map<String, Long>,
    pendingMmQrCount: Int = 0,
    onOpenPendingMmQr: () -> Unit = {},
    onProductClick: (Product) -> Unit,
    onOpenScanner: () -> Unit,
    columns: Int,
    bottomExtraPadding: androidx.compose.ui.unit.Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val strings = LocalPosStrings.current
    val posColors = LocalPosColors.current
    Column(modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(strings.searchProductsHint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).testTag("pos_search_input")
            )
            Button(
                onClick = onOpenScanner,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier
                    .height(54.dp)
                    .testTag("pos_scan_barcode_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = strings.scanBarcode
                )
            }
        }

        if (pendingMmQrCount > 0) {
            Spacer(Modifier.height(10.dp))
            Surface(
                onClick = onOpenPendingMmQr,
                color = posColors.lowBg,
                border = BorderStroke(1.dp, posColors.lowText.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pos_pending_mmqr_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PendingActions,
                            contentDescription = strings.pendingMmQrTitle,
                            tint = posColors.lowText,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${strings.pendingMmQrTitle} ($pendingMmQrCount)",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = posColors.lowText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = posColors.lowText
                    )
                }
            }
        }

        if (categories.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { onCategorySelected(null) },
                        label = { Text(strings.allCategories) }
                    )
                }
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onCategorySelected(if (selectedCategory == cat) null else cat) },
                        label = { Text(cat) }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (products.isEmpty()) {
            EmptyStatePanel(
                title = strings.noProductsFound,
                subtitle = strings.emptyCartDesc
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = bottomExtraPadding),
                modifier = Modifier.fillMaxSize()
            ) {
                items(products, key = { it.id }) { prod ->
                    val inCartQty = cartQtyByProduct[prod.id] ?: 0L
                    PosProductTile(
                        product = prod,
                        inCartQty = inCartQty,
                        onClick = { onProductClick(prod) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PosProductTile(
    product: Product,
    inCartQty: Long,
    onClick: () -> Unit
) {
    val canAdd = !product.isOutOfStock && inCartQty < product.stockQuantity
    Card(
        onClick = onClick,
        enabled = canAdd || inCartQty > 0L,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (inCartQty > 0L) 2.dp else 1.dp,
            color = if (inCartQty > 0L) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pos_product_card_${product.barcode.ifBlank { product.id }}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                ProductThumbnail(
                    imageUri = product.imageUri,
                    productName = product.name,
                    size = 76.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
                if (inCartQty > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Text(
                            text = "x$inCartQty",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = product.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = formatMmk(product.sellingPriceMmk),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(6.dp))
            StockStatusBadge(product = product)
        }
    }
}

@Composable
private fun PosCartPane(
    cartItems: List<CartItem>,
    totals: CheckoutTotals,
    taxRatePercent: Long,
    serviceChargePercent: Long,
    isBusy: Boolean,
    isDualTabletEnabled: Boolean = false,
    dualPosConnectionStatus: DualPosConnectionStatus? = null,
    dualPosDisplayStage: CustomerDisplayStage? = null,
    dualPosActiveTransactionId: String = "",
    onOpenDualTabletSettings: () -> Unit = {},
    onUpdateQuantity: (Product, Long) -> Unit,
    onUpdateItemPrice: (Product, Long) -> Unit = { _, _ -> },
    onRemoveFromCart: (String) -> Unit,
    onDiscountChanged: (Long) -> Unit,
    onClearCart: () -> Unit,
    onCheckoutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalPosStrings.current
    var discountInput by remember(totals.discountMmk) {
        mutableStateOf(if (totals.discountMmk == 0L) "" else totals.discountMmk.toString())
    }
    var editingPriceProduct by remember { mutableStateOf<Product?>(null) }
    var editingPriceInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.ShoppingCart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.cartTitle,
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isDualTabletEnabled && dualPosConnectionStatus != null) {
                    val statusTint = when (dualPosConnectionStatus) {
                        DualPosConnectionStatus.CONNECTED -> LocalPosColors.current.okText
                        DualPosConnectionStatus.SYNCING -> MmQrNeonBlue
                        DualPosConnectionStatus.RECONNECTING -> LocalPosColors.current.lowText
                        DualPosConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.error
                    }
                    Surface(
                        onClick = onOpenDualTabletSettings,
                        shape = RoundedCornerShape(999.dp),
                        color = statusTint.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, statusTint.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("pos_customer_display_status_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TabletMac,
                                contentDescription = "Customer Display Status",
                                tint = statusTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = dualPosConnectionStatus.name,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = statusTint
                            )
                        }
                    }
                }
                if (cartItems.isNotEmpty()) {
                    TextButton(onClick = onClearCart) {
                        Text(strings.cancel)
                    }
                }
            }
        }

        if (isDualTabletEnabled && dualPosConnectionStatus != null && dualPosDisplayStage != null) {
            val stageLabel = when (dualPosDisplayStage) {
                CustomerDisplayStage.IDLE_WALLPAPER,
                CustomerDisplayStage.RETURN_TO_IDLE -> "IDLE"
                CustomerDisplayStage.CHECKOUT_PREVIEW -> "CHECKOUT"
                CustomerDisplayStage.CASH_PAYMENT -> "CASH"
                CustomerDisplayStage.MMQR_PAYMENT -> "MM QR"
                CustomerDisplayStage.WAITING_FOR_CONFIRMATION -> "WAITING CONFIRM"
                CustomerDisplayStage.PAYMENT_COMPLETED,
                CustomerDisplayStage.THANK_YOU -> "THANK YOU"
            }
            val shortTx = dualPosActiveTransactionId
                .takeIf { it.isNotBlank() }
                ?.let { if (it.length > 14) it.takeLast(12) else it }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MmQrDeepNavy.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, MmQrNeonBlue.copy(alpha = 0.28f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("pos_customer_display_stage_badge")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Customer Screen: $stageLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MmQrNeonBlue
                    )
                    if (shortTx != null) {
                        Text(
                            text = "TX #$shortTx",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (cartItems.isEmpty()) {
            EmptyStatePanel(
                title = strings.emptyCartTitle,
                subtitle = strings.emptyCartDesc,
                icon = Icons.Rounded.ShoppingCart,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(cartItems, key = { it.product.id }) { item ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.product.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatMmk(item.product.sellingPriceMmk)} • Stock: ${item.product.stockQuantity}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        editingPriceProduct = item.product
                                        editingPriceInput = item.product.sellingPriceMmk.toString()
                                    },
                                    modifier = Modifier.testTag("cart_edit_price_${item.product.id}")
                                ) {
                                    Icon(
                                        Icons.Rounded.Edit,
                                        contentDescription = "Edit unit price",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onUpdateQuantity(item.product, item.quantity - 1L) },
                                    modifier = Modifier.testTag("cart_minus_${item.product.id}")
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease quantity", modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    text = "${item.quantity}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                IconButton(
                                    onClick = { onUpdateQuantity(item.product, item.quantity + 1L) },
                                    enabled = item.quantity < item.product.stockQuantity,
                                    modifier = Modifier.testTag("cart_plus_${item.product.id}")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase quantity", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onRemoveFromCart(item.product.id) },
                                    modifier = Modifier.testTag("cart_remove_${item.product.id}")
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = strings.deleteProduct,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (editingPriceProduct != null) {
                val targetProd = editingPriceProduct!!
                AlertDialog(
                    onDismissRequest = { editingPriceProduct = null },
                    title = { Text("Edit Unit Price • ${targetProd.name}") },
                    text = {
                        OutlinedTextField(
                            value = editingPriceInput,
                            onValueChange = { raw -> editingPriceInput = raw.filter { it.isDigit() }.take(10) },
                            label = { Text("Unit Price (MMK)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cart_edit_price_input")
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val parsed = editingPriceInput.toLongOrNull()
                                if (parsed != null) {
                                    onUpdateItemPrice(targetProd, parsed)
                                }
                                editingPriceProduct = null
                            },
                            modifier = Modifier.testTag("cart_edit_price_confirm_btn")
                        ) {
                            Text("Update Price")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { editingPriceProduct = null }) {
                            Text(strings.cancel)
                        }
                    }
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HorizontalDivider()
                OutlinedTextField(
                    value = discountInput,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }
                        discountInput = digits
                        onDiscountChanged(digits.toLongOrNull() ?: 0L)
                    },
                    label = { Text(strings.discount) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("cart_discount_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.subtotal, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatMmk(totals.subtotalMmk), fontFamily = MonoFontFamily)
                }
                if (totals.taxMmk > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${strings.taxLabel} ($taxRatePercent%)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("+${formatMmk(totals.taxMmk)}", fontFamily = MonoFontFamily)
                    }
                }
                if (totals.serviceChargeMmk > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${strings.serviceChargeLabel} ($serviceChargePercent%)", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("+${formatMmk(totals.serviceChargeMmk)}", fontFamily = MonoFontFamily)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        strings.total,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        formatMmk(totals.totalMmk),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Button(
                    onClick = onCheckoutClick,
                    enabled = !isBusy && cartItems.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("pos_checkout_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(strings.processingSale)
                    } else {
                        Text(
                            text = "${strings.checkoutBtn} • ${formatMmk(totals.totalMmk)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

private enum class CheckoutPaymentStep {
    SELECT_METHOD,
    CASH_INPUT,
    CASH_CONFIRM
}

@Composable
private fun PosPaymentDialog(
    totalMmk: Long,
    itemCount: Long,
    mmQrConfigured: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onMethodHighlighted: (PaymentMethod?) -> Unit = {},
    onConfirmCashPayment: (cashReceivedMmk: Long) -> Unit,
    onSelectMmQrPayment: () -> Unit
) {
    val strings = LocalPosStrings.current
    val posColors = LocalPosColors.current
    var step by remember { mutableStateOf(CheckoutPaymentStep.SELECT_METHOD) }
    var cashInput by remember(totalMmk) { mutableStateOf(totalMmk.toString()) }
    var submitted by remember { mutableStateOf(false) }

    val cashReceived = cashInput.toLongOrNull() ?: 0L
    val changeMmk = (cashReceived - totalMmk).coerceAtLeast(0L)
    val isCashValid = cashReceived >= totalMmk

    val dialogTitle = when (step) {
        CheckoutPaymentStep.SELECT_METHOD -> strings.paymentTitle
        CheckoutPaymentStep.CASH_INPUT -> strings.cashPaymentCardTitle
        CheckoutPaymentStep.CASH_CONFIRM -> strings.cashConfirmStepTitle
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy && !submitted) onDismiss() },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (step != CheckoutPaymentStep.SELECT_METHOD) {
                    IconButton(
                        onClick = {
                            if (!isBusy && !submitted) {
                                step = when (step) {
                                    CheckoutPaymentStep.CASH_CONFIRM -> CheckoutPaymentStep.CASH_INPUT
                                    CheckoutPaymentStep.CASH_INPUT -> {
                                        onMethodHighlighted(null)
                                        CheckoutPaymentStep.SELECT_METHOD
                                    }
                                    CheckoutPaymentStep.SELECT_METHOD -> CheckoutPaymentStep.SELECT_METHOD
                                }
                            }
                        },
                        modifier = Modifier.testTag("payment_step_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = strings.cancel
                        )
                    }
                }
                Text(
                    text = dialogTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Total Payable Banner
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(strings.total, style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = "$itemCount ${strings.itemsUnit}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                            )
                        }
                        Text(
                            text = formatMmk(totalMmk),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                when (step) {
                    CheckoutPaymentStep.SELECT_METHOD -> {
                        // A. CASH PAYMENT — Large clear payment card
                        Card(
                            onClick = {
                                onMethodHighlighted(PaymentMethod.CASH)
                                step = CheckoutPaymentStep.CASH_INPUT
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = posColors.okBg
                            ),
                            border = BorderStroke(1.5.dp, posColors.okText.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("payment_card_cash")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Surface(
                                    color = posColors.okText.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Payments,
                                            contentDescription = strings.cashPaymentCardTitle,
                                            tint = posColors.okText,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = strings.cashPaymentCardTitle,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = posColors.okText
                                    )
                                    Text(
                                        text = strings.cashPaymentCardSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = posColors.okText.copy(alpha = 0.85f)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = posColors.okText
                                )
                            }
                        }

                        // B. MYANMAR MM QR PAYMENT — Large clear payment card (disabled when unconfigured)
                        Card(
                            onClick = {
                                if (mmQrConfigured && !isBusy && !submitted) {
                                    submitted = true
                                    onSelectMmQrPayment()
                                }
                            },
                            enabled = mmQrConfigured && !isBusy && !submitted,
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (mmQrConfigured) MmQrDeepNavy else MaterialTheme.colorScheme.surfaceVariant,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (mmQrConfigured) MmQrNeonBlue else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("payment_card_mm_qr")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Surface(
                                        color = if (mmQrConfigured) {
                                            MmQrNeonBlue.copy(alpha = 0.22f)
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.size(52.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.QrCode2,
                                                contentDescription = strings.mmQrPaymentCardTitle,
                                                tint = if (mmQrConfigured) MmQrLightCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = strings.mmQrPaymentCardTitle,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (mmQrConfigured) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = strings.mmQrPaymentCardSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (mmQrConfigured) {
                                                MmQrLightCyan.copy(alpha = 0.88f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    if (mmQrConfigured) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MmQrLightCyan
                                        )
                                    }
                                }

                                if (!mmQrConfigured) {
                                    Surface(
                                        color = posColors.lowBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("mm_qr_not_configured_notice")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.WarningAmber,
                                                contentDescription = null,
                                                tint = posColors.lowText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = strings.mmQrNotConfiguredMsg,
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = posColors.lowText
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    CheckoutPaymentStep.CASH_INPUT -> {
                        OutlinedTextField(
                            value = cashInput,
                            onValueChange = { cashInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text(strings.cashReceived) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cash_received_input")
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilledTonalButton(onClick = { cashInput = totalMmk.toString() }) {
                                    Text(strings.exactAmount)
                                }
                            }
                            val notes = listOf(1000L, 5000L, 10000L, 20000L)
                            items(notes) { note ->
                                FilledTonalButton(onClick = { cashInput = note.toString() }) {
                                    Text("${note / 1000}K")
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.changeDue, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = formatMmk(changeMmk),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (isCashValid) posColors.okText else MaterialTheme.colorScheme.error
                            )
                        }
                        if (!isCashValid) {
                            Text(
                                text = strings.insufficientCashMsg,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    CheckoutPaymentStep.CASH_CONFIRM -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReceiptSummaryRow(strings.paymentTitle, "CASH")
                                ReceiptSummaryRow(strings.total, formatMmk(totalMmk))
                                ReceiptSummaryRow(strings.cashReceived, formatMmk(cashReceived))
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = strings.changeDue,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = formatMmk(changeMmk),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = posColors.okText
                                    )
                                }
                            }
                        }
                        Surface(
                            color = posColors.okBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, posColors.okText.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "ဝယ်သူထံမှ ငွေသားအပြည့်အဝ လက်ခံရရှိပြီးမှသာ အတည်ပြုပါ။ Server တွင် သိမ်းဆည်းပြီးမှ Customer Display ၌ ကျေးဇူးတင်ကြောင်း စာမျက်နှာ ပြသပါမည်။",
                                style = MaterialTheme.typography.bodySmall,
                                color = posColors.okText,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                CheckoutPaymentStep.SELECT_METHOD -> Unit
                CheckoutPaymentStep.CASH_INPUT -> {
                    Button(
                        onClick = { step = CheckoutPaymentStep.CASH_CONFIRM },
                        enabled = !isBusy && isCashValid,
                        modifier = Modifier.testTag("cash_proceed_confirm_btn")
                    ) {
                        Text(strings.cashReviewStepBtn)
                    }
                }
                CheckoutPaymentStep.CASH_CONFIRM -> {
                    Button(
                        onClick = {
                            if (!isBusy && !submitted) {
                                submitted = true
                                onConfirmCashPayment(cashReceived)
                            }
                        },
                        enabled = !isBusy && !submitted && isCashValid,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = posColors.okText,
                            contentColor = androidx.compose.ui.graphics.Color.White
                        ),
                        modifier = Modifier.testTag("confirm_cash_payment_btn")
                    ) {
                        Text(strings.cashConfirmBtn)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isBusy && !submitted) onDismiss() },
                enabled = !isBusy && !submitted
            ) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
fun DigitalReceiptDialog(
    business: Business?,
    branch: Branch?,
    sale: Sale,
    onDismiss: () -> Unit
) {
    val strings = LocalPosStrings.current
    val context = LocalContext.current
    val posColors = LocalPosColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = posColors.okText,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(strings.saleCompletedTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${strings.receiptNumberLabel}: ${sale.receiptNumber}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${business?.name.orEmpty()} • ${branch?.name.orEmpty()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatTimestamp(sale.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                sale.items.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${line.productName} x${line.quantity}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatMmk(line.lineTotalMmk),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                if (sale.taxMmk > 0L) {
                    ReceiptSummaryRow(strings.taxLabel, "+${formatMmk(sale.taxMmk)}")
                }
                if (sale.serviceChargeMmk > 0L) {
                    ReceiptSummaryRow(strings.serviceChargeLabel, "+${formatMmk(sale.serviceChargeMmk)}")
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
                val methodLabel = when (sale.parsedPaymentMethod) {
                    PaymentMethod.CASH -> "CASH"
                    PaymentMethod.MM_QR -> "Myanmar MM QR"
                    PaymentMethod.BANK_QR -> "Bank / QR"
                    PaymentMethod.SPLIT -> "Split"
                }
                ReceiptSummaryRow(strings.paymentTitle, methodLabel)
                if (sale.parsedPaymentMethod == PaymentMethod.SPLIT) {
                    ReceiptSummaryRow(strings.splitCashPartLabel, formatMmk(sale.splitCashMmk))
                    ReceiptSummaryRow(strings.splitBankQrPartLabel, formatMmk(sale.splitBankQrMmk))
                }
                ReceiptSummaryRow(strings.cashReceived, formatMmk(sale.cashReceivedMmk))
                if (sale.parsedPaymentMethod == PaymentMethod.CASH || sale.changeMmk > 0L) {
                    ReceiptSummaryRow(strings.changeDue, formatMmk(sale.changeMmk))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { ReceiptExporter.shareReceiptAsPdf(context, business, branch, sale) },
                        modifier = Modifier.weight(1f).testTag("share_receipt_pdf_btn")
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.sharePdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { ReceiptExporter.shareReceiptAsImage(context, business, branch, sale) },
                        modifier = Modifier.weight(1f).testTag("share_receipt_image_btn")
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.shareImage, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("receipt_done_btn")
            ) {
                Text(strings.done)
            }
        }
    )
}

@Composable
private fun ReceiptSummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
    }
}
