package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.Product
import com.example.data.StockMovement
import com.example.data.StockMovementType
import com.example.data.UserRole
import com.example.i18n.AppLanguage
import com.example.i18n.LocalPosStrings
import com.example.i18n.formatTimestamp
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.StockStatusBadge
import com.example.ui.theme.LocalPosColors
import com.example.ui.theme.MonoFontFamily

private enum class StockFilter { ALL, LOW, OUT }

@Composable
fun InventoryScreen(
    products: List<Product>,
    movements: List<StockMovement>,
    role: UserRole,
    isBusy: Boolean,
    onRestockOrAdjust: (Product, StockMovementType, Long, String) -> Unit
) {
    val strings = LocalPosStrings.current
    val isOwner = role == UserRole.OWNER

    var selectedTab by remember { mutableIntStateOf(0) }
    var stockFilter by remember { mutableStateOf(StockFilter.ALL) }
    var restockTarget by remember { mutableStateOf<Product?>(null) }
    var adjustTarget by remember { mutableStateOf<Product?>(null) }

    val activeProducts = remember(products) { products.filterNot { it.archived } }
    val filteredProducts = remember(activeProducts, stockFilter) {
        when (stockFilter) {
            StockFilter.ALL -> activeProducts
            StockFilter.LOW -> activeProducts.filter { it.isLowStock }
            StockFilter.OUT -> activeProducts.filter { it.isOutOfStock }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = strings.inventoryTitle,
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isSplitPane = maxWidth >= 760.dp

            if (isSplitPane) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Text(strings.stockListTab, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        StockLevelsPane(
                            allProducts = activeProducts,
                            filteredProducts = filteredProducts,
                            stockFilter = stockFilter,
                            isOwner = isOwner,
                            onFilterChanged = { stockFilter = it },
                            onRestock = { restockTarget = it },
                            onAdjust = { adjustTarget = it }
                        )
                    }
                    HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Text(strings.movementsTab, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        MovementsPane(movements = movements)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = { Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("inventory_tab_stock")
                        ) {
                            Text(strings.stockListTab)
                        }
                        SegmentedButton(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("inventory_tab_movements")
                        ) {
                            Text(strings.movementsTab)
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    if (selectedTab == 0) {
                        StockLevelsPane(
                            allProducts = activeProducts,
                            filteredProducts = filteredProducts,
                            stockFilter = stockFilter,
                            isOwner = isOwner,
                            onFilterChanged = { stockFilter = it },
                            onRestock = { restockTarget = it },
                            onAdjust = { adjustTarget = it }
                        )
                    } else {
                        MovementsPane(movements = movements)
                    }
                }
            }
        }
    }

    if (restockTarget != null) {
        val prod = restockTarget!!
        StockUpdateDialog(
            title = "${strings.restockDialogTitle}: ${prod.name}",
            fieldLabel = strings.addQuantityLabel,
            initialQty = "10",
            isBusy = isBusy,
            onDismiss = { restockTarget = null },
            onConfirm = { qty, note ->
                onRestockOrAdjust(prod, StockMovementType.RESTOCK, qty, note)
                restockTarget = null
            }
        )
    }

    if (adjustTarget != null) {
        val prod = adjustTarget!!
        StockUpdateDialog(
            title = "${strings.adjustDialogTitle}: ${prod.name}",
            fieldLabel = strings.newStockQtyLabel,
            initialQty = prod.stockQuantity.toString(),
            isBusy = isBusy,
            onDismiss = { adjustTarget = null },
            onConfirm = { qty, note ->
                onRestockOrAdjust(prod, StockMovementType.ADJUSTMENT, qty, note)
                adjustTarget = null
            }
        )
    }
}

@Composable
private fun StockLevelsPane(
    allProducts: List<Product>,
    filteredProducts: List<Product>,
    stockFilter: StockFilter,
    isOwner: Boolean,
    onFilterChanged: (StockFilter) -> Unit,
    onRestock: (Product) -> Unit,
    onAdjust: (Product) -> Unit
) {
    val strings = LocalPosStrings.current
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = stockFilter == StockFilter.ALL,
                    onClick = { onFilterChanged(StockFilter.ALL) },
                    label = { Text("${strings.allFilter} (${allProducts.size})") }
                )
            }
            item {
                FilterChip(
                    selected = stockFilter == StockFilter.LOW,
                    onClick = { onFilterChanged(StockFilter.LOW) },
                    label = { Text("${strings.lowStockFilter} (${allProducts.count { it.isLowStock }})") }
                )
            }
            item {
                FilterChip(
                    selected = stockFilter == StockFilter.OUT,
                    onClick = { onFilterChanged(StockFilter.OUT) },
                    label = { Text("${strings.outOfStockFilter} (${allProducts.count { it.isOutOfStock }})") }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filteredProducts.isEmpty()) {
            EmptyStatePanel(
                title = strings.noProductsFound,
                subtitle = strings.allStockHealthy,
                icon = Icons.Rounded.Inventory2
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredProducts, key = { it.id }) { prod ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inventory_card_${prod.barcode.ifBlank { prod.id }}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProductThumbnail(prod.imageUri, prod.name, size = 50.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = prod.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Min: ${prod.minStockAlert} ${prod.unit} • ${prod.barcode.ifBlank { prod.sku }}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StockStatusBadge(product = prod)
                            }

                            if (isOwner) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { onRestock(prod) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("restock_btn_${prod.id}")
                                    ) {
                                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.restockBtn)
                                    }
                                    OutlinedButton(
                                        onClick = { onAdjust(prod) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("adjust_btn_${prod.id}")
                                    ) {
                                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(strings.adjustBtn)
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

@Composable
private fun MovementsPane(movements: List<StockMovement>) {
    val strings = LocalPosStrings.current
    if (movements.isEmpty()) {
        EmptyStatePanel(
            title = strings.noMovementsYet,
            subtitle = strings.inventoryTitle,
            icon = Icons.Rounded.History
        )
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(movements, key = { it.id }) { mov ->
                MovementHistoryCard(movement = mov)
            }
        }
    }
}

@Composable
private fun MovementHistoryCard(movement: StockMovement) {
    val strings = LocalPosStrings.current
    val posColors = LocalPosColors.current
    val isPositive = movement.quantityDelta > 0L
    val typeLabel = when (movement.parsedType) {
        StockMovementType.INITIAL -> strings.movementInitial
        StockMovementType.SALE -> strings.movementSale
        StockMovementType.RESTOCK -> strings.movementRestock
        StockMovementType.PURCHASE -> if (strings.language == AppLanguage.MY) "ကုန်ဝယ်ယူမှု" else "Purchase"
        StockMovementType.ADJUSTMENT -> strings.movementAdjustment
        StockMovementType.REFUND -> strings.movementRefund
        StockMovementType.DAMAGED -> if (strings.language == AppLanguage.MY) "ပျက်စီး/ဆုံးရှုံး" else "Damaged"
    }

    val deltaColor = if (isPositive) posColors.okText else posColors.outText
    val deltaBg = if (isPositive) posColors.okBg else posColors.outBg
    val deltaSign = if (isPositive) "+${movement.quantityDelta}" else "${movement.quantityDelta}"

    Card(
        shape = RoundedCornerShape(14.dp),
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
            Surface(
                color = deltaBg,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = deltaSign,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = deltaColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = movement.productName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$typeLabel • ${movement.previousStock} → ${movement.newStock} • ${movement.performedByName}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!movement.note.isNullOrBlank()) {
                    Text(
                        text = movement.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatTimestamp(movement.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StockUpdateDialog(
    title: String,
    fieldLabel: String,
    initialQty: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit
) {
    val strings = LocalPosStrings.current
    var qtyText by remember { mutableStateOf(initialQty) }
    var noteText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(fieldLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("stock_dialog_qty_input")
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(strings.noteOptionalLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = qtyText.toLongOrNull() ?: return@Button
                    onConfirm(value, noteText)
                },
                enabled = !isBusy && qtyText.toLongOrNull() != null,
                modifier = Modifier.testTag("stock_dialog_confirm_btn")
            ) {
                Text(strings.confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}
