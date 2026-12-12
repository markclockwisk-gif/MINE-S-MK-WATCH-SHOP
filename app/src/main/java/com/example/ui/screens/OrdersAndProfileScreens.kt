package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.UiState
import com.example.model.CustomerNotification
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.OrderStatusHistory
import com.example.model.UserProfile
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.FullScreenLoading
import com.example.ui.components.OrderStatusChip
import com.example.ui.components.PaymentStatusChip
import com.example.ui.components.ProductImage
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald700
import com.example.ui.theme.Red100
import com.example.ui.theme.Red600
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.theme.SurfaceOffWhite
import com.example.ui.theme.WhitePure
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyOrdersScreen(
    ordersState: UiState<List<Order>>,
    orderHistory: List<OrderStatusHistory>,
    onStartShopping: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedOrder by remember { mutableStateOf<Order?>(null) }
    val statusTabs = remember { listOf("All") + OrderStatus.entries.map { it.label } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(WhitePure)
    ) {
        Surface(color = WhitePure, shadowElevation = 1.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "My Orders",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Slate900,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(statusTabs, key = { it }) { label ->
                        val active = selectedFilter == label
                        FilterChip(
                            selected = active,
                            onClick = { selectedFilter = label },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Emerald600,
                                selectedLabelColor = WhitePure
                            )
                        )
                    }
                }
            }
        }

        when (ordersState) {
            is UiState.Loading -> FullScreenLoading("Loading your orders...")
            is UiState.Error -> ErrorRetryCard(ordersState.message)
            is UiState.Success -> {
                val filtered = ordersState.data.filter { order ->
                    selectedFilter == "All" || order.parsedOrderStatus.label == selectedFilter
                }
                if (ordersState.data.isEmpty()) {
                    EmptyStateView(
                        illustrationRes = R.drawable.img_empty_orders,
                        title = "No orders placed yet",
                        subtitle = "Once you place an order, track every update from confirmation to delivery here.",
                        actionLabel = "Explore MINE'S MK WATCH SHOP",
                        onAction = onStartShopping,
                        modifier = Modifier.weight(1f)
                    )
                } else if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No $selectedFilter orders found.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Slate500
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filtered, key = { it.id }) { order ->
                            CustomerOrderCard(
                                order = order,
                                onClick = { selectedOrder = order }
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedOrder != null) {
        val current = selectedOrder!!
        val historyForOrder = orderHistory.filter { it.orderId == current.id }
        ModalBottomSheet(
            onDismissRequest = { selectedOrder = null },
            containerColor = WhitePure
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(current.orderNumber, style = MaterialTheme.typography.titleLarge, color = Slate900)
                        Text(
                            text = Formatters.formatTimestamp(current.createdAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate500
                        )
                    }
                    OrderStatusChip(current.parsedOrderStatus)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(color = SurfaceOffWhite, shape = RoundedCornerShape(50)) {
                        Text(
                            text = current.parsedPaymentMethod.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate700,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    PaymentStatusChip(current.parsedPaymentStatus)
                }

                if (!current.cancellationReason.isNullOrBlank()) {
                    Surface(
                        color = Red100,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Cancellation Reason: ${current.cancellationReason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Red600,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                HorizontalDivider(color = BorderSubtle)
                Text("Delivery Address", style = MaterialTheme.typography.titleSmall, color = Slate900)
                Text(current.customerName, style = MaterialTheme.typography.bodyMedium, color = Slate900)
                Text(current.contactNumber, style = MaterialTheme.typography.bodySmall, color = Emerald700)
                Text(
                    text = current.deliveryAddress.formattedSingleLine(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate700
                )
                if (current.deliveryAddress.deliveryInstructions.isNotBlank()) {
                    Text(
                        text = "Instructions: ${current.deliveryAddress.deliveryInstructions}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                }

                HorizontalDivider(color = BorderSubtle)
                Text("Purchased Items", style = MaterialTheme.typography.titleSmall, color = Slate900)
                current.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductImage(
                            imageSource = item.productImage,
                            contentDescription = item.productName,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.productName, style = MaterialTheme.typography.bodyMedium, color = Slate900)
                            Text(
                                text = "${item.quantity} x ${Formatters.formatPeso(item.unitPrice)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate500
                            )
                        }
                        Text(Formatters.formatPeso(item.subtotal), style = MaterialTheme.typography.titleSmall, color = Slate900)
                    }
                }

                HorizontalDivider(color = BorderSubtle)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Paid / Due", style = MaterialTheme.typography.titleMedium, color = Slate900)
                    Text(
                        Formatters.formatPeso(current.totalAmount),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Emerald700
                    )
                }

                if (historyForOrder.isNotEmpty()) {
                    HorizontalDivider(color = BorderSubtle)
                    Text("Order Status Timeline", style = MaterialTheme.typography.titleSmall, color = Slate900)
                    historyForOrder.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 5.dp)
                                    .size(8.dp)
                                    .background(Emerald600, CircleShape)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(entry.note, style = MaterialTheme.typography.bodySmall, color = Slate900)
                                Text(
                                    text = "${OrderStatus.fromRaw(entry.status).label} • ${Formatters.formatTimestamp(entry.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate500
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun CustomerOrderCard(
    order: Order,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WhitePure),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("customer_order_${order.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(order.orderNumber, style = MaterialTheme.typography.titleSmall, color = Slate900)
                    Text(
                        text = Formatters.formatTimestamp(order.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate500
                    )
                }
                OrderStatusChip(order.parsedOrderStatus)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = SurfaceOffWhite, shape = RoundedCornerShape(50)) {
                    Text(
                        text = order.parsedPaymentMethod.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate700,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                PaymentStatusChip(order.parsedPaymentStatus)
            }

            val firstItem = order.items.firstOrNull()
            if (firstItem != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProductImage(
                        imageSource = firstItem.productImage,
                        contentDescription = firstItem.productName,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(firstItem.productName, style = MaterialTheme.typography.bodyMedium, color = Slate900)
                        val extraCount = order.items.size - 1
                        Text(
                            text = if (extraCount > 0) "${firstItem.quantity} pcs (+$extraCount more item(s))" else "${firstItem.quantity} pcs",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate500
                        )
                    }
                    Text(
                        text = Formatters.formatPeso(order.totalAmount),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Emerald700
                    )
                }
            }

            Text(
                text = "Deliver to: ${order.deliveryAddress.formattedSingleLine()}",
                style = MaterialTheme.typography.bodySmall,
                color = Slate500
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSheet(
    notifications: List<CustomerNotification>,
    onMarkRead: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = WhitePure
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Order Notifications", style = MaterialTheme.typography.titleLarge, color = Slate900)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close notifications")
                }
            }
            Spacer(Modifier.height(8.dp))
            if (notifications.isEmpty()) {
                Text(
                    text = "No notifications yet. You will receive updates when your orders are confirmed, verified, shipped, or delivered.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Slate500,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(notifications, key = { it.id }) { notif ->
                        Surface(
                            color = if (notif.read) WhitePure else Emerald50,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (notif.read) BorderSubtle else Emerald100),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (!notif.read) onMarkRead(notif.id) }
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(notif.title, style = MaterialTheme.typography.titleSmall, color = Slate900)
                                    if (!notif.read) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(Emerald600, CircleShape)
                                        )
                                    }
                                }
                                Text(notif.message, style = MaterialTheme.typography.bodySmall, color = Slate700)
                                Text(
                                    text = Formatters.formatTimestamp(notif.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate400
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun CustomerProfileScreen(
    userProfile: UserProfile?,
    userEmail: String,
    isAdmin: Boolean,
    onOpenAdminPortal: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceOffWhite)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Customer Profile", style = MaterialTheme.typography.headlineMedium, color = Slate900)

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = WhitePure),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Emerald100,
                    shape = CircleShape,
                    modifier = Modifier.size(60.dp)
                ) {
                    if (!userProfile?.photoUrl.isNullOrBlank()) {
                        ProductImage(
                            imageSource = userProfile?.photoUrl,
                            contentDescription = "Profile photo",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Person, contentDescription = null, tint = Emerald700, modifier = Modifier.size(30.dp))
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userProfile?.fullName?.ifBlank { "Valued Shopper" } ?: "Valued Shopper",
                        style = MaterialTheme.typography.titleLarge,
                        color = Slate900
                    )
                    Text(text = userEmail, style = MaterialTheme.typography.bodySmall, color = Slate500)
                    Spacer(Modifier.height(4.dp))
                    Surface(color = Emerald50, shape = RoundedCornerShape(50)) {
                        Text(
                            text = if (isAdmin) "Verified Customer & Admin" else "Verified Customer",
                            style = MaterialTheme.typography.labelSmall,
                            color = Emerald700,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // Saved Delivery Address
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = WhitePure),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Emerald600)
                    Spacer(Modifier.width(8.dp))
                    Text("Saved Delivery Address", style = MaterialTheme.typography.titleMedium, color = Slate900)
                }
                val saved = userProfile?.savedAddress
                if (saved != null) {
                    Text(saved.fullName, style = MaterialTheme.typography.titleSmall, color = Slate900)
                    Text(saved.contactNumber, style = MaterialTheme.typography.bodySmall, color = Emerald700)
                    Text(saved.formattedSingleLine(), style = MaterialTheme.typography.bodyMedium, color = Slate700)
                } else {
                    Text(
                        text = "No saved delivery address yet. Complete your address during checkout to save it for future orders.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                }
            }
        }

        // Notification permission card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = WhitePure),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = Emerald600)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Order Push Alerts", style = MaterialTheme.typography.titleSmall, color = Slate900)
                        Text(
                            text = if (hasNotifPermission) "Enabled for order & GCash updates" else "Tap Enable to receive status alerts",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate500
                        )
                    }
                }
                if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    OutlinedButton(
                        onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        border = BorderStroke(1.dp, Emerald600)
                    ) {
                        Text("Enable", color = Emerald700)
                    }
                }
            }
        }

        // Admin Portal Button
        Button(
            onClick = onOpenAdminPortal,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Emerald700),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("profile_admin_portal_button")
        ) {
            Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (isAdmin) "Open Admin Dashboard" else "Administrator Login")
        }

        OutlinedButton(
            onClick = onSignOut,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Red600),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("profile_sign_out_button")
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = Red600)
            Spacer(Modifier.width(8.dp))
            Text("Sign Out", color = Red600)
        }
    }
}
