package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UiState
import com.example.model.AppSettings
import com.example.model.Product
import com.example.model.StoreCategory
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.FullScreenLoading
import com.example.ui.components.MKShopLogo
import com.example.ui.components.ProductCard
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald700
import com.example.ui.theme.Emerald800
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate900
import com.example.ui.theme.SurfaceOffWhite
import com.example.ui.theme.WhitePure

@Composable
fun CustomerHomeScreen(
    productsState: UiState<List<Product>>,
    filteredProducts: List<Product>,
    searchQuery: String,
    selectedCategory: String,
    cartItemCount: Int,
    unreadNotificationCount: Int,
    appSettings: AppSettings,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onOpenCart: () -> Unit,
    onOpenNotifications: () -> Unit,
    onProductClick: (Product) -> Unit,
    onQuickAdd: (Product) -> Unit,
    modifier: Modifier = Modifier
) {
    val allCategoryNames = remember { listOf("All") + StoreCategory.allNames }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WhitePure)
    ) {
        // Brand Header Bar
        Surface(
            color = WhitePure,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MKShopLogo(
                        subtitle = "Watches & Everyday Essentials",
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier.testTag("home_notifications_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (unreadNotificationCount > 0) {
                                        Badge(containerColor = Emerald600) {
                                            Text(unreadNotificationCount.coerceAtMost(99).toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Notifications,
                                    contentDescription = "Notifications",
                                    tint = Slate900
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenCart,
                            modifier = Modifier.testTag("home_cart_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (cartItemCount > 0) {
                                        Badge(containerColor = Emerald600) {
                                            Text(cartItemCount.coerceAtMost(99).toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ShoppingCart,
                                    contentDescription = "Shopping Cart",
                                    tint = Slate900
                                )
                            }
                        }
                    }
                }

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search clothing, shoes, gadgets, beauty...") },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = Emerald700)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear search", tint = Slate400)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Emerald600,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = SurfaceOffWhite,
                        unfocusedContainerColor = SurfaceOffWhite
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }
        }

        when (productsState) {
            is UiState.Loading -> FullScreenLoading("Loading MINE'S MK WATCH SHOP catalog...")
            is UiState.Error -> ErrorRetryCard(productsState.message)
            is UiState.Success -> {
                val allPublished = productsState.data
                val showCuratedSections = searchQuery.isBlank() && selectedCategory == "All" && allPublished.isNotEmpty()
                val featured = remember(allPublished) { allPublished.filter { it.featured } }
                val newArrivals = remember(allPublished) { allPublished.filter { it.newArrival } }
                val bestSellers = remember(allPublished) {
                    allPublished.filter { it.bestSeller }
                        .ifEmpty { allPublished.sortedByDescending { it.soldCount }.take(6) }
                }
                val recommendations = remember(allPublished) {
                    allPublished.filter { it.inStock }.take(6)
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = when {
                        maxWidth >= 900.dp -> 4
                        maxWidth >= 600.dp -> 3
                        else -> 2
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 28.dp)
                    ) {
                        // Store Notice Banner
                        if (!appSettings.storeNotice.isNullOrBlank()) {
                            item {
                                Surface(
                                    color = Emerald50,
                                    border = BorderStroke(1.dp, Emerald100),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = appSettings.storeNotice!!,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Emerald800,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }

                        // Hero Storefront Banner
                        if (showCuratedSections) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .height(172.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_hero_storefront),
                                        contentDescription = "MINE'S MK WATCH SHOP Featured Collection",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.horizontalGradient(
                                                    colors = listOf(
                                                        Emerald800.copy(alpha = 0.85f),
                                                        Emerald700.copy(alpha = 0.45f),
                                                        Color.Transparent
                                                    )
                                                )
                                            )
                                            .padding(20.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth(0.75f)) {
                                            Surface(
                                                color = WhitePure.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text(
                                                    text = "NATIONWIDE PH DELIVERY",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = WhitePure,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = "Fresh Arrivals & Everyday Essentials",
                                                style = MaterialTheme.typography.headlineMedium,
                                                color = WhitePure
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "Pay easily with GCash or Cash on Delivery.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = WhitePure.copy(alpha = 0.9f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Category Filter Bar
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(allCategoryNames, key = { it }) { cat ->
                                    val selected = selectedCategory.equals(cat, ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectCategory(cat) },
                                        label = { Text(cat) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = Emerald600,
                                            selectedLabelColor = WhitePure,
                                            containerColor = SurfaceOffWhite,
                                            labelColor = Slate900
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = BorderSubtle
                                        ),
                                        modifier = Modifier.testTag("category_chip_$cat")
                                    )
                                }
                            }
                        }

                        if (allPublished.isEmpty()) {
                            item {
                                Surface(
                                    color = SurfaceOffWhite,
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Inventory2,
                                            contentDescription = null,
                                            tint = Emerald600,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            text = "No Published Products Yet",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = Slate900
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Administrators can add and publish products from the Admin Portal. All updates sync live via Firebase.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Slate500
                                        )
                                    }
                                }
                            }
                        } else {
                            if (showCuratedSections && featured.isNotEmpty()) {
                                item {
                                    HorizontalProductShelf(
                                        title = "Featured Products",
                                        subtitle = "Handpicked highlights",
                                        products = featured,
                                        onProductClick = onProductClick,
                                        onQuickAdd = onQuickAdd
                                    )
                                }
                            }
                            if (showCuratedSections && newArrivals.isNotEmpty()) {
                                item {
                                    HorizontalProductShelf(
                                        title = "New Arrivals",
                                        subtitle = "Just landed in MINE'S MK WATCH SHOP",
                                        products = newArrivals,
                                        onProductClick = onProductClick,
                                        onQuickAdd = onQuickAdd
                                    )
                                }
                            }
                            if (showCuratedSections && bestSellers.isNotEmpty()) {
                                item {
                                    HorizontalProductShelf(
                                        title = "Best-Selling Products",
                                        subtitle = "Shopper favorites",
                                        products = bestSellers,
                                        onProductClick = onProductClick,
                                        onQuickAdd = onQuickAdd
                                    )
                                }
                            }
                            if (showCuratedSections && recommendations.isNotEmpty()) {
                                item {
                                    HorizontalProductShelf(
                                        title = "Recommended For You",
                                        subtitle = "In-stock picks ready to ship",
                                        products = recommendations,
                                        onProductClick = onProductClick,
                                        onQuickAdd = onQuickAdd
                                    )
                                }
                            }

                            // Main Catalog Grid Header
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (selectedCategory == "All") "All Products" else selectedCategory,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = Slate900
                                    )
                                    Text(
                                        text = "${filteredProducts.size} item(s)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Slate500
                                    )
                                }
                            }

                            if (filteredProducts.isEmpty()) {
                                item {
                                    Text(
                                        text = "No matching products found. Try clearing your search or choosing another category.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Slate500,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
                                    )
                                }
                            } else {
                                val rows = filteredProducts.chunked(columns)
                                items(rows, key = { row -> row.joinToString("_") { it.id } }) { rowProducts ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        for (colIdx in 0 until columns) {
                                            val product = rowProducts.getOrNull(colIdx)
                                            if (product != null) {
                                                ProductCard(
                                                    product = product,
                                                    onClick = { onProductClick(product) },
                                                    onQuickAdd = { onQuickAdd(product) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            } else {
                                                Spacer(Modifier.weight(1f))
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
    }
}

@Composable
private fun HorizontalProductShelf(
    title: String,
    subtitle: String,
    products: List<Product>,
    onProductClick: (Product) -> Unit,
    onQuickAdd: (Product) -> Unit
) {
    Column(modifier = Modifier.padding(top = 14.dp)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = Slate900
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Slate500
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(products, key = { "${title}_${it.id}" }) { product ->
                ProductCard(
                    product = product,
                    onClick = { onProductClick(product) },
                    onQuickAdd = { onQuickAdd(product) },
                    modifier = Modifier.width(172.dp)
                )
            }
        }
    }
}
