package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.UiState
import com.example.model.Product
import com.example.model.StoreCategory
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.FullScreenLoading
import com.example.ui.components.ProductImage
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald700
import com.example.ui.theme.Red600
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate900
import com.example.ui.theme.SurfaceMuted
import com.example.ui.theme.WhitePure
import com.example.util.Formatters
import com.example.util.ImageEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AdminProductsTab(
    productsState: UiState<List<Product>>,
    isBusy: Boolean,
    onSaveProduct: (Product, () -> Unit) -> Unit,
    onTogglePublish: (Product) -> Unit,
    onDeleteProduct: (Product) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Product?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Product Management", style = MaterialTheme.typography.headlineMedium, color = Slate900)
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search catalog...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            when (productsState) {
                is UiState.Loading -> FullScreenLoading("Loading catalog...")
                is UiState.Error -> ErrorRetryCard(productsState.message)
                is UiState.Success -> {
                    val items = productsState.data.filter { p ->
                        search.isBlank() ||
                            p.name.contains(search, ignoreCase = true) ||
                            p.category.contains(search, ignoreCase = true)
                    }
                    if (items.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Tap + to add your first MINE'S MK WATCH SHOP product.", color = Slate500)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(items, key = { it.id }) { product ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = WhitePure),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ProductImage(
                                            imageSource = product.primaryImage,
                                            contentDescription = product.name,
                                            modifier = Modifier
                                                .size(72.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(product.name, style = MaterialTheme.typography.titleSmall, color = Slate900)
                                            Text(
                                                text = "${product.category} • Stock: ${product.stock}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Slate500
                                            )
                                            Text(
                                                text = Formatters.formatPeso(product.price),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = Emerald700
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = if (product.published) "Published" else "Draft",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (product.published) Emerald700 else Slate500
                                                )
                                                Switch(
                                                    checked = product.published,
                                                    onCheckedChange = { onTogglePublish(product) },
                                                    colors = SwitchDefaults.colors(checkedTrackColor = Emerald600)
                                                )
                                            }
                                        }
                                        Column {
                                            IconButton(
                                                onClick = {
                                                    editingProduct = product
                                                    showEditor = true
                                                },
                                                modifier = Modifier.testTag("admin_edit_product_${product.id}")
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Edit ${product.name}", tint = Emerald700)
                                            }
                                            IconButton(
                                                onClick = { pendingDelete = product },
                                                modifier = Modifier.testTag("admin_delete_product_${product.id}")
                                            ) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete ${product.name}", tint = Red600)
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

        FloatingActionButton(
            onClick = {
                editingProduct = null
                showEditor = true
            },
            containerColor = Emerald600,
            contentColor = WhitePure,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("admin_add_product_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Add Product")
        }
    }

    if (showEditor) {
        ProductEditorDialog(
            initial = editingProduct,
            isBusy = isBusy,
            onDismiss = { showEditor = false },
            onSave = { updated ->
                onSaveProduct(updated) { showEditor = false }
            }
        )
    }

    if (pendingDelete != null) {
        val target = pendingDelete!!
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete Product?") },
            text = { Text("Remove \"${target.name}\" permanently from MINE'S MK WATCH SHOP?") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProduct(target)
                    pendingDelete = null
                }) {
                    Text("Delete", color = Red600)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductEditorDialog(
    initial: Product?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var priceText by remember { mutableStateOf(initial?.price?.takeIf { it > 0 }?.toString().orEmpty()) }
    var stockText by remember { mutableStateOf(initial?.stock?.toString() ?: "10") }
    var category by remember { mutableStateOf(initial?.category ?: StoreCategory.CLOTHING.displayName) }
    var published by remember { mutableStateOf(initial?.published ?: true) }
    var featured by remember { mutableStateOf(initial?.featured ?: false) }
    var newArrival by remember { mutableStateOf(initial?.newArrival ?: true) }
    var bestSeller by remember { mutableStateOf(initial?.bestSeller ?: false) }
    var categoryExpanded by remember { mutableStateOf(false) }

    val images = remember { mutableStateListOf<String>().apply { addAll(initial?.images ?: emptyList()) } }
    var imageUrlInput by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val encodedList = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri ->
                        ImageEncoder.encodePickedImageToDataUri(context, uri, maxDimension = 640, maxBytes = 100_000)
                    }
                }
                val remaining = (6 - images.size).coerceAtLeast(0)
                images.addAll(encodedList.take(remaining))
                if (encodedList.isEmpty()) {
                    Toast.makeText(context, "Could not process selected images", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = WhitePure,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initial == null) "Add New Product" else "Edit Product",
                        style = MaterialTheme.typography.titleLarge,
                        color = Slate900
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description *") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Price (₱) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = stockText,
                        onValueChange = { stockText = it.filter(Char::isDigit) },
                        label = { Text("Stock Qty *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = it }
                ) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        StoreCategory.allNames.forEach { catName ->
                            DropdownMenuItem(
                                text = { Text(catName) },
                                onClick = {
                                    category = catName
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                // Multi-image uploader
                Text("Product Photos (${images.size}/6)", style = MaterialTheme.typography.titleSmall, color = Slate900)
                if (images.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(images.size) { idx ->
                            Box(modifier = Modifier.size(84.dp)) {
                                ProductImage(
                                    imageSource = images[idx],
                                    contentDescription = "Product image ${idx + 1}",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Surface(
                                    color = Slate900.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(24.dp)
                                ) {
                                    IconButton(onClick = { images.removeAt(idx) }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove image", tint = WhitePure, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        multiPhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    border = BorderStroke(1.dp, Emerald600),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = Emerald700)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Product Photos", color = Emerald700)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = imageUrlInput,
                        onValueChange = { imageUrlInput = it },
                        label = { Text("Or paste HTTPS image URL") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val trimmed = imageUrlInput.trim()
                            if (trimmed.startsWith("https://") && images.size < 6) {
                                images.add(trimmed)
                                imageUrlInput = ""
                            }
                        }
                    ) {
                        Text("Add", color = Emerald700)
                    }
                }

                // Product Visibility & Shelf Flags
                Surface(color = SurfaceMuted, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        FlagCheckbox("Published (Visible to customers)", published) { published = it }
                        FlagCheckbox("Featured Product", featured) { featured = it }
                        FlagCheckbox("New Arrival", newArrival) { newArrival = it }
                        FlagCheckbox("Best Seller", bestSeller) { bestSeller = it }
                    }
                }

                if (validationError != null) {
                    Text(validationError!!, style = MaterialTheme.typography.bodySmall, color = Red600)
                }

                Button(
                    onClick = {
                        val price = priceText.toDoubleOrNull()
                        val stock = stockText.toLongOrNull()
                        when {
                            name.trim().length < 2 -> validationError = "Product name must be at least 2 characters"
                            description.trim().isEmpty() -> validationError = "Product description is required"
                            price == null || price <= 0.0 -> validationError = "Enter a valid price greater than 0"
                            stock == null || stock < 0L -> validationError = "Enter a valid stock quantity"
                            else -> {
                                validationError = null
                                onSave(
                                    Product(
                                        id = initial?.id.orEmpty(),
                                        name = name.trim(),
                                        description = description.trim(),
                                        price = price,
                                        stock = stock,
                                        category = category,
                                        images = images.toList(),
                                        published = published,
                                        featured = featured,
                                        newArrival = newArrival,
                                        bestSeller = bestSeller,
                                        soldCount = initial?.soldCount ?: 0L,
                                        createdAt = initial?.createdAt
                                    )
                                )
                            }
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(if (initial == null) "Publish Product" else "Save Changes")
                }
            }
        }
    }
}

@Composable
private fun FlagCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = Emerald600)
        )
        Text(label, style = MaterialTheme.typography.bodySmall, color = Slate900)
    }
}
