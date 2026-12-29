package com.example.ui.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ExpenseCategory
import com.example.data.PaymentMethod
import com.example.data.Product
import com.example.data.PurchaseItem
import com.example.data.Supplier
import com.example.i18n.formatMmk
import com.example.ui.theme.MonoFontFamily

@Composable
fun RecordPurchaseDialog(
    products: List<Product>,
    suppliers: List<Supplier>,
    onDismiss: () -> Unit,
    onConfirm: (
        supplierId: String?,
        supplierName: String,
        invoiceNumber: String,
        items: List<PurchaseItem>,
        paidAmountMmk: Long,
        notes: String
    ) -> Unit
) {
    val activeProducts = remember(products) { products.filterNot { it.archived } }
    var selectedProduct by remember(activeProducts) { mutableStateOf(activeProducts.firstOrNull()) }
    var showProductDropdown by remember { mutableStateOf(false) }

    var selectedSupplier by remember(suppliers) { mutableStateOf<Supplier?>(suppliers.firstOrNull()) }
    var customSupplierName by remember { mutableStateOf(suppliers.firstOrNull()?.name ?: "") }
    var showSupplierDropdown by remember { mutableStateOf(false) }

    var qtyText by remember { mutableStateOf("10") }
    var unitCostText by remember(selectedProduct) {
        mutableStateOf((selectedProduct?.purchasePriceMmk ?: 0L).takeIf { it > 0L }?.toString() ?: "")
    }
    var invoiceNumber by remember { mutableStateOf("") }
    var paidText by remember { mutableStateOf("") }
    var payInFull by remember { mutableStateOf(true) }
    var notes by remember { mutableStateOf("") }

    val qty = qtyText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val unitCost = unitCostText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    val totalMmk = qty * unitCost
    val effectivePaid = if (payInFull) totalMmk else (paidText.toLongOrNull()?.coerceIn(0L, totalMmk) ?: 0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Stock Purchase", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Stock purchases automatically increase inventory & update weighted cost. Purchases are NOT counted as Operating Expenses (COGS is recognized only when sold).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Product Picker
                OutlinedButton(
                    onClick = { showProductDropdown = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(selectedProduct?.name ?: "Select Product")
                }
                DropdownMenu(
                    expanded = showProductDropdown,
                    onDismissRequest = { showProductDropdown = false }
                ) {
                    activeProducts.forEach { prod ->
                        DropdownMenuItem(
                            text = { Text("${prod.name} (Stock: ${prod.stockQuantity})") },
                            onClick = {
                                selectedProduct = prod
                                unitCostText = prod.purchasePriceMmk.takeIf { it > 0L }?.toString() ?: ""
                                showProductDropdown = false
                            }
                        )
                    }
                }

                // Supplier Picker + Name Input
                if (suppliers.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showSupplierDropdown = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Supplier: ${selectedSupplier?.name ?: "Custom"}")
                    }
                    DropdownMenu(
                        expanded = showSupplierDropdown,
                        onDismissRequest = { showSupplierDropdown = false }
                    ) {
                        suppliers.forEach { sup ->
                            DropdownMenuItem(
                                text = { Text(sup.name) },
                                onClick = {
                                    selectedSupplier = sup
                                    customSupplierName = sup.name
                                    showSupplierDropdown = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customSupplierName,
                    onValueChange = {
                        customSupplierName = it
                        if (selectedSupplier?.name != it) selectedSupplier = null
                    },
                    label = { Text("Supplier Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter(Char::isDigit) },
                        label = { Text("Quantity") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unitCostText,
                        onValueChange = { unitCostText = it.filter(Char::isDigit) },
                        label = { Text("Unit Cost (MMK)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "Purchase Total: ${formatMmk(totalMmk)}",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = payInFull,
                        onClick = { payInFull = true },
                        label = { Text("Paid in Full") }
                    )
                    FilterChip(
                        selected = !payInFull,
                        onClick = { payInFull = false },
                        label = { Text("Credit / Partial") }
                    )
                }

                if (!payInFull) {
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = it.filter(Char::isDigit) },
                        label = { Text("Paid Now (MMK)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = { invoiceNumber = it },
                    label = { Text("Supplier Invoice # (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val prod = selectedProduct ?: return@Button
                    if (qty <= 0L) return@Button
                    val item = PurchaseItem(
                        productId = prod.id,
                        productName = prod.name,
                        quantity = qty,
                        unitCostMmk = unitCost,
                        lineTotalMmk = qty * unitCost
                    )
                    onConfirm(
                        selectedSupplier?.id,
                        customSupplierName.ifBlank { "Walk-in Supplier" },
                        invoiceNumber,
                        listOf(item),
                        effectivePaid,
                        notes
                    )
                },
                enabled = selectedProduct != null && qty > 0L,
                modifier = Modifier.testTag("confirm_record_purchase_btn")
            ) {
                Text("Save Purchase")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddOperatingExpenseDialog(
    onDismiss: () -> Unit,
    onConfirm: (
        category: ExpenseCategory,
        title: String,
        amountMmk: Long,
        paymentMethod: PaymentMethod,
        notes: String
    ) -> Unit
) {
    var category by remember { mutableStateOf(ExpenseCategory.RENT) }
    var showCatMenu by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var notes by remember { mutableStateOf("") }

    val amount = amountText.toLongOrNull() ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Operating Expense", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Track non-inventory costs (rent, electricity, salaries, packaging, delivery, marketing). Deducted from Gross Profit to compute Net Profit/Loss.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { showCatMenu = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Category: ${category.name.replace('_', ' ')}")
                }
                DropdownMenu(
                    expanded = showCatMenu,
                    onDismissRequest = { showCatMenu = false }
                ) {
                    ExpenseCategory.entries.forEach { cat ->
                        DropdownMenuItem(
                            text = { Text(cat.name.replace('_', ' ')) },
                            onClick = {
                                category = cat
                                showCatMenu = false
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Expense Description") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter(Char::isDigit) },
                    label = { Text("Amount (MMK)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PaymentMethod.CASH, PaymentMethod.MM_QR, PaymentMethod.BANK_QR).forEach { pm ->
                        FilterChip(
                            selected = method == pm,
                            onClick = { method = pm },
                            label = { Text(pm.name.replace('_', ' ')) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && amount > 0L) {
                        onConfirm(category, title, amount, method, notes)
                    }
                },
                enabled = title.isNotBlank() && amount > 0L,
                modifier = Modifier.testTag("confirm_add_expense_btn")
            ) {
                Text("Save Expense")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddSupplierDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, contactName: String, phone: String, email: String, address: String, notes: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var contactName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Supplier", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Supplier Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = contactName, onValueChange = { contactName = it }, label = { Text("Contact Person") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, contactName, phone, email, address, notes) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_supplier_btn")
            ) {
                Text("Save Supplier")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
