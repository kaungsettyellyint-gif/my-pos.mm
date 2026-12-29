package com.example.ui.products

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PresetProductImages
import com.example.data.Product
import com.example.data.UserRole
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatMmk
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.StockStatusBadge
import com.example.ui.theme.MonoFontFamily

@Composable
fun ProductsScreen(
    products: List<Product>,
    role: UserRole,
    isBusy: Boolean,
    prefillBarcodeForNewProduct: String?,
    externalScannedBarcodeForForm: String?,
    openAddImmediately: Boolean,
    onConsumePrefill: () -> Unit,
    onConsumeFormBarcode: () -> Unit,
    onOpenCatalogScanner: () -> Unit,
    onOpenBarcodeCaptureForForm: () -> Unit,
    onSaveProduct: (
        existing: Product?,
        name: String,
        sku: String,
        barcode: String,
        category: String,
        unit: String,
        variants: List<String>,
        imageUri: String?,
        purchasePrice: Long,
        sellingPrice: Long,
        stockQty: Long,
        minStockAlert: Long,
        onDone: () -> Unit
    ) -> Unit,
    onArchiveProduct: (Product, Boolean) -> Unit,
    onDeleteProduct: (Product) -> Unit
) {
    val strings = LocalPosStrings.current
    val isOwner = role == UserRole.OWNER

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    var showFormDialog by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var detailProduct by remember { mutableStateOf<Product?>(null) }
    var formInitialBarcode by remember { mutableStateOf("") }
    var deletingProduct by remember { mutableStateOf<Product?>(null) }

    LaunchedEffect(prefillBarcodeForNewProduct, openAddImmediately) {
        if (isOwner && (!prefillBarcodeForNewProduct.isNullOrBlank() || openAddImmediately)) {
            editingProduct = null
            formInitialBarcode = prefillBarcodeForNewProduct.orEmpty()
            showFormDialog = true
            onConsumePrefill()
        }
    }

    val scopedByArchive = remember(products, showArchived) {
        products.filter { it.archived == showArchived }
    }
    val categories = remember(scopedByArchive) { scopedByArchive.map { it.category }.distinct().sorted() }
    val filtered = remember(scopedByArchive, searchQuery, selectedCategory) {
        scopedByArchive.filter { prod ->
            val matchesCat = selectedCategory == null || prod.category == selectedCategory
            val q = searchQuery.trim()
            val matchesQ = q.isBlank() ||
                prod.name.contains(q, ignoreCase = true) ||
                prod.sku.contains(q, ignoreCase = true) ||
                prod.barcode.contains(q, ignoreCase = true) ||
                prod.variants.any { it.contains(q, ignoreCase = true) }
            matchesCat && matchesQ
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                    text = strings.productsTitle,
                    style = MaterialTheme.typography.headlineSmall
                )
                OutlinedButton(
                    onClick = onOpenCatalogScanner,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("products_scan_lookup_btn")
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.scanBarcode)
                }
            }

            if (!isOwner) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.ownerOnlyNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(strings.searchProductsHint) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("products_search_input")
            )

            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = !showArchived && selectedCategory == null,
                        onClick = {
                            showArchived = false
                            selectedCategory = null
                        },
                        label = { Text(strings.allCategories) }
                    )
                }
                items(categories) { cat ->
                    FilterChip(
                        selected = !showArchived && selectedCategory == cat,
                        onClick = {
                            showArchived = false
                            selectedCategory = if (selectedCategory == cat) null else cat
                        },
                        label = { Text(cat) }
                    )
                }
                val archivedCount = products.count { it.archived }
                if (archivedCount > 0 || showArchived) {
                    item {
                        FilterChip(
                            selected = showArchived,
                            onClick = {
                                showArchived = !showArchived
                                selectedCategory = null
                            },
                            label = { Text("${strings.showArchivedFilter} ($archivedCount)") },
                            modifier = Modifier.testTag("products_archived_filter")
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                EmptyStatePanel(
                    title = strings.noProductsFound,
                    subtitle = strings.searchProductsHint
                )
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = if (maxWidth >= 600.dp) 2 else 1
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { prod ->
                            Card(
                                onClick = { detailProduct = prod },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("product_item_${prod.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProductThumbnail(prod.imageUri, prod.name, size = 58.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = prod.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(prod.category)
                                                append(" • ${prod.unit}")
                                                if (prod.barcode.isNotBlank()) append(" • ${prod.barcode}")
                                            },
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = formatMmk(prod.sellingPriceMmk),
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            StockStatusBadge(product = prod)
                                        }
                                    }

                                    if (isOwner) {
                                        Column {
                                            IconButton(
                                                onClick = {
                                                    editingProduct = prod
                                                    formInitialBarcode = prod.barcode
                                                    showFormDialog = true
                                                },
                                                modifier = Modifier.testTag("edit_product_${prod.id}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Edit,
                                                    contentDescription = strings.editProduct,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onArchiveProduct(prod, !prod.archived) },
                                                modifier = Modifier.testTag("archive_product_${prod.id}")
                                            ) {
                                                Icon(
                                                    imageVector = if (prod.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                                                    contentDescription = if (prod.archived) strings.restoreProduct else strings.archiveProduct,
                                                    modifier = Modifier.size(20.dp)
                                                )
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

        if (isOwner) {
            FloatingActionButton(
                onClick = {
                    editingProduct = null
                    formInitialBarcode = ""
                    showFormDialog = true
                },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("add_product_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = strings.addProduct)
            }
        }
    }

    // Product Detail Dialog
    if (detailProduct != null) {
        val prod = detailProduct!!
        AlertDialog(
            onDismissRequest = { detailProduct = null },
            title = { Text(prod.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProductThumbnail(prod.imageUri, prod.name, size = 64.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StockStatusBadge(product = prod)
                            Text(
                                text = "${prod.category} • ${prod.unit}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider()
                    DetailRow(strings.skuLabel, prod.sku.ifBlank { "-" })
                    DetailRow(strings.barcodeLabel, prod.barcode.ifBlank { "-" })
                    DetailRow(strings.purchasePriceMmk, formatMmk(prod.purchasePriceMmk))
                    DetailRow(strings.sellingPriceMmk, formatMmk(prod.sellingPriceMmk))
                    DetailRow(strings.profitMarginLabel, formatMmk(prod.profitPerUnitMmk))
                    DetailRow(strings.minStockAlertLabel, "${prod.minStockAlert} ${prod.unit}")
                    if (prod.variants.isNotEmpty()) {
                        Text(
                            text = strings.variantsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(prod.variants) { v ->
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = v,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (isOwner) {
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    detailProduct = null
                                    editingProduct = prod
                                    formInitialBarcode = prod.barcode
                                    showFormDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(strings.editProduct, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    detailProduct = null
                                    deletingProduct = prod
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(strings.deleteProduct, color = MaterialTheme.colorScheme.error, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailProduct = null }) {
                    Text(strings.done)
                }
            }
        )
    }

    if (showFormDialog) {
        ProductFormDialog(
            existing = editingProduct,
            initialBarcode = formInitialBarcode,
            externalScannedBarcode = externalScannedBarcodeForForm,
            onConsumeExternalBarcode = onConsumeFormBarcode,
            isBusy = isBusy,
            onRequestBarcodeScan = onOpenBarcodeCaptureForForm,
            onDismiss = { showFormDialog = false },
            onSave = { name, sku, barcode, cat, unit, variants, imgUri, buy, sell, stock, minAlert ->
                onSaveProduct(
                    editingProduct,
                    name,
                    sku,
                    barcode,
                    cat,
                    unit,
                    variants,
                    imgUri,
                    buy,
                    sell,
                    stock,
                    minAlert
                ) {
                    showFormDialog = false
                }
            }
        )
    }

    if (deletingProduct != null) {
        val target = deletingProduct!!
        AlertDialog(
            onDismissRequest = { deletingProduct = null },
            title = { Text(strings.deleteProduct) },
            text = { Text("${strings.deleteConfirmMsg}\n\n${target.name}") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteProduct(target)
                        deletingProduct = null
                    }
                ) {
                    Text(strings.deleteProduct)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProduct = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}

@Composable
private fun ProductFormDialog(
    existing: Product?,
    initialBarcode: String,
    externalScannedBarcode: String?,
    onConsumeExternalBarcode: () -> Unit,
    isBusy: Boolean,
    onRequestBarcodeScan: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        sku: String,
        barcode: String,
        category: String,
        unit: String,
        variants: List<String>,
        imageUri: String?,
        purchasePrice: Long,
        sellingPrice: Long,
        stockQty: Long,
        minStockAlert: Long
    ) -> Unit
) {
    val strings = LocalPosStrings.current
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var sku by remember(existing) { mutableStateOf(existing?.sku.orEmpty()) }
    var barcode by remember(existing, initialBarcode) {
        mutableStateOf(if (initialBarcode.isNotBlank()) initialBarcode else existing?.barcode.orEmpty())
    }
    var category by remember(existing) { mutableStateOf(existing?.category ?: "Beverages") }
    var unit by remember(existing) { mutableStateOf(existing?.unit ?: "pcs") }
    var variantsText by remember(existing) {
        mutableStateOf(existing?.variants?.joinToString(", ").orEmpty())
    }
    var imageUri by remember(existing) { mutableStateOf(existing?.imageUri) }
    var purchasePrice by remember(existing) { mutableStateOf((existing?.purchasePriceMmk ?: 0L).toString()) }
    var sellingPrice by remember(existing) { mutableStateOf((existing?.sellingPriceMmk ?: 1000L).toString()) }
    var stockQty by remember(existing) { mutableStateOf((existing?.stockQuantity ?: 10L).toString()) }
    var minAlert by remember(existing) { mutableStateOf((existing?.minStockAlert ?: 3L).toString()) }

    // Live sync whenever the user returns from the camera barcode scanner while form is open
    LaunchedEffect(externalScannedBarcode) {
        if (!externalScannedBarcode.isNullOrBlank()) {
            barcode = externalScannedBarcode
            onConsumeExternalBarcode()
        }
    }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            imageUri = uri.toString()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existing == null) strings.addProduct else strings.editProduct)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ProductThumbnail(imageUri = imageUri, productName = name, size = 60.dp)
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("pick_product_photo_btn")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.pickProductPhoto)
                    }
                }

                // Quick preset product image chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = listOf(
                        "Cola" to PresetProductImages.COCA_COLA,
                        "Water" to PresetProductImages.WATER,
                        "Noodles" to PresetProductImages.NOODLES
                    )
                    items(presets) { (label, key) ->
                        FilterChip(
                            selected = imageUri == key,
                            onClick = { imageUri = key },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.productName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("product_name_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text(strings.barcodeLabel) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("product_barcode_input")
                    )
                    IconButton(
                        onClick = onRequestBarcodeScan,
                        modifier = Modifier.testTag("product_form_scan_barcode_btn")
                    ) {
                        Icon(
                            Icons.Rounded.QrCodeScanner,
                            contentDescription = strings.scanBarcode,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text(strings.skuLabel) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(strings.categoryLabel) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text(strings.unitLabel) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("product_unit_input")
                    )
                    OutlinedTextField(
                        value = variantsText,
                        onValueChange = { variantsText = it },
                        label = { Text(strings.variantsLabel) },
                        placeholder = { Text(strings.variantsHint) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f).testTag("product_variants_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = purchasePrice,
                        onValueChange = { purchasePrice = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.purchasePriceMmk) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellingPrice,
                        onValueChange = { sellingPrice = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.sellingPriceMmk) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("product_selling_price_input")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stockQty,
                        onValueChange = { stockQty = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.stockQuantityLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("product_stock_input")
                    )
                    OutlinedTextField(
                        value = minAlert,
                        onValueChange = { minAlert = it.filter { ch -> ch.isDigit() } },
                        label = { Text(strings.minStockAlertLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedVariants = variantsText
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                    onSave(
                        name,
                        sku,
                        barcode,
                        category,
                        unit,
                        parsedVariants,
                        imageUri,
                        purchasePrice.toLongOrNull() ?: 0L,
                        sellingPrice.toLongOrNull() ?: 0L,
                        stockQty.toLongOrNull() ?: 0L,
                        minAlert.toLongOrNull() ?: 3L
                    )
                },
                enabled = !isBusy && name.isNotBlank(),
                modifier = Modifier.testTag("save_product_btn")
            ) {
                Text(strings.saveProduct)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}
