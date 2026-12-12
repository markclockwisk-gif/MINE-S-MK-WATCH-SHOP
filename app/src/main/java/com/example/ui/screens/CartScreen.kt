package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UiState
import com.example.model.AppSettings
import com.example.model.CartItem
import com.example.model.Product
import com.example.ui.components.EmptyStateView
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
import com.example.ui.theme.SurfaceOffWhite
import com.example.ui.theme.WhitePure
import com.example.util.Formatters

@Composable
fun CartScreen(
    cartState: UiState<List<CartItem>>,
    liveProducts: List<Product>,
    appSettings: AppSettings,
    onUpdateQuantity: (CartItem, Long) -> Unit,
    onRemoveItem: (String) -> Unit,
    onProceedToCheckout: () -> Unit,
    onContinueShopping: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WhitePure)
    ) {
        Surface(color = WhitePure, shadowElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Shopping Cart",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Slate900
                )
                val count = (cartState as? UiState.Success)?.data?.sumOf { it.quantity } ?: 0L
                Surface(color = Emerald50, shape = RoundedCornerShape(50)) {
                    Text(
                        text = "$count item(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Emerald700,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }

        when (cartState) {
            is UiState.Loading -> FullScreenLoading("Loading your cart...")
            is UiState.Error -> ErrorRetryCard(cartState.message)
            is UiState.Success -> {
                val items = cartState.data
                if (items.isEmpty()) {
                    EmptyStateView(
                        illustrationRes = R.drawable.img_empty_cart,
                        title = "Your MINE'S MK WATCH SHOP cart is empty",
                        subtitle = "Discover clothing, gadgets, sneakers, beauty essentials, and more.",
                        actionLabel = "Browse Products",
                        onAction = onContinueShopping,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    val subtotal = items.sumOf { it.lineSubtotal }
                    val qualifiesFreeShipping = subtotal >= appSettings.freeShippingMinimum
                    val shipping = if (qualifiesFreeShipping) 0.0 else appSettings.shippingFee
                    val total = subtotal + shipping

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!qualifiesFreeShipping && appSettings.freeShippingMinimum > 0.0) {
                            item {
                                val remaining = appSettings.freeShippingMinimum - subtotal
                                Surface(
                                    color = Emerald50,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Emerald100),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Add ${Formatters.formatPeso(remaining)} more to unlock FREE nationwide shipping!",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Emerald700,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }

                        items(items, key = { it.productId }) { item ->
                            val liveProduct = liveProducts.firstOrNull { it.id == item.productId }
                            val availableStock = liveProduct?.stock ?: item.maxStock
                            val stockIssue = liveProduct == null || !liveProduct.published || availableStock < item.quantity

                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = WhitePure),
                                border = BorderStroke(1.dp, if (stockIssue) Red600 else BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cart_item_${item.productId}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProductImage(
                                        imageSource = liveProduct?.primaryImage ?: item.productImage,
                                        contentDescription = item.productName,
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = item.productName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = Slate900,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { onRemoveItem(item.productId) },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("cart_remove_${item.productId}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.DeleteOutline,
                                                    contentDescription = "Remove ${item.productName}",
                                                    tint = Red600
                                                )
                                            }
                                        }

                                        Text(
                                            text = "Unit: ${Formatters.formatPeso(item.unitPrice)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Slate500
                                        )

                                        if (stockIssue) {
                                            Text(
                                                text = if (availableStock <= 0L) "Out of stock — remove to checkout" else "Only $availableStock left in stock",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Red600
                                            )
                                        }

                                        Spacer(Modifier.height(8.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                color = SurfaceOffWhite,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, BorderSubtle)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    IconButton(
                                                        onClick = { onUpdateQuantity(item, item.quantity - 1L) },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("cart_minus_${item.productId}")
                                                    ) {
                                                        Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity")
                                                    }
                                                    Text(
                                                        text = item.quantity.toString(),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = Slate900,
                                                        modifier = Modifier.padding(horizontal = 6.dp)
                                                    )
                                                    IconButton(
                                                        onClick = { onUpdateQuantity(item, item.quantity + 1L) },
                                                        enabled = item.quantity < availableStock,
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("cart_plus_${item.productId}")
                                                    ) {
                                                        Icon(Icons.Filled.Add, contentDescription = "Increase quantity")
                                                    }
                                                }
                                            }

                                            Text(
                                                text = Formatters.formatPeso(item.lineSubtotal),
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                                color = Emerald700
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Checkout Summary
                    Surface(
                        color = WhitePure,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Subtotal", style = MaterialTheme.typography.bodyMedium, color = Slate500)
                                Text(Formatters.formatPeso(subtotal), style = MaterialTheme.typography.bodyMedium, color = Slate900)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Shipping Fee", style = MaterialTheme.typography.bodyMedium, color = Slate500)
                                Text(
                                    text = if (shipping == 0.0) "FREE" else Formatters.formatPeso(shipping),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (shipping == 0.0) Emerald700 else Slate900
                                )
                            }
                            HorizontalDivider(color = BorderSubtle)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Total Amount", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Text(
                                    text = Formatters.formatPeso(total),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Emerald700
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = onProceedToCheckout,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("cart_proceed_checkout_button")
                            ) {
                                Text("Proceed to Checkout", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
