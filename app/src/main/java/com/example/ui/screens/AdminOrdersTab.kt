package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.UiState
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.OrderStatusHistory
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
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
import com.example.ui.theme.GCashBlue
import com.example.ui.theme.GCashBlueLight
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Red600
import com.example.ui.theme.Sky600
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.theme.SurfaceOffWhite
import com.example.ui.theme.WhitePure
import com.example.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminOrdersTab(
    ordersState: UiState<List<Order>>,
    orderHistory: List<OrderStatusHistory>,
    isBusy: Boolean,
    onVerifyGcash: (Order, Boolean, String) -> Unit,
    onUpdateStatus: (Order, OrderStatus, String) -> Unit
) {
    var filterLabel by remember { mutableStateOf("All") }
    var selectedOrderId by remember { mutableStateOf<String?>(null) }
    var showCancelDialogFor by remember { mutableStateOf<Order?>(null) }
    var cancellationReason by remember { mutableStateOf("") }

    val filters = remember {
        listOf("All", "GCash Pending") + OrderStatus.entries.map { it.label }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(top = 16.dp)) {
            Text(
                text = "Order Management",
                style = MaterialTheme.typography.headlineMedium,
                color = Slate900,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filters, key = { it }) { label ->
                    val active = filterLabel == label
                    FilterChip(
                        selected = active,
                        onClick = { filterLabel = label },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Emerald600,
                            selectedLabelColor = WhitePure
                        )
                    )
                }
            }
        }

        when (ordersState) {
            is UiState.Loading -> FullScreenLoading("Loading store orders...")
            is UiState.Error -> ErrorRetryCard(ordersState.message)
            is UiState.Success -> {
                val allOrders = ordersState.data
                val filtered = allOrders.filter { order ->
                    when (filterLabel) {
                        "All" -> true
                        "GCash Pending" -> order.parsedPaymentMethod == PaymentMethod.GCASH &&
                            order.parsedPaymentStatus == PaymentStatus.PENDING_VERIFICATION
                        else -> order.parsedOrderStatus.label == filterLabel
                    }
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No orders match \"$filterLabel\".", color = Slate500)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filtered, key = { it.id }) { order ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = WhitePure),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedOrderId = order.id }
                                    .testTag("admin_order_card_${order.id}")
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

                                    Text(
                                        text = "${order.customerName} • ${order.contactNumber}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Slate900
                                    )
                                    Text(
                                        text = order.deliveryAddress.formattedSingleLine(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Slate700
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(color = SurfaceOffWhite, shape = RoundedCornerShape(50)) {
                                                Text(
                                                    text = order.parsedPaymentMethod.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            PaymentStatusChip(order.parsedPaymentStatus)
                                        }
                                        Text(
                                            text = Formatters.formatPeso(order.totalAmount),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Emerald700
                                        )
                                    }

                                    Text(
                                        text = "${order.items.sumOf { it.quantity }} item(s): " +
                                            order.items.joinToString { "${it.productName} x${it.quantity}" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Slate500
                                    )
                                }
                            }
                        }
                    }
                }

                val liveSelected = selectedOrderId?.let { id -> allOrders.firstOrNull { it.id == id } }
                if (liveSelected != null) {
                    val history = orderHistory.filter { it.orderId == liveSelected.id }
                    ModalBottomSheet(
                        onDismissRequest = { selectedOrderId = null },
                        containerColor = WhitePure
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // ORDER INFORMATION
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(liveSelected.orderNumber, style = MaterialTheme.typography.titleLarge, color = Slate900)
                                    Text("ID: ${liveSelected.id}", style = MaterialTheme.typography.labelSmall, color = Slate500)
                                    Text(Formatters.formatTimestamp(liveSelected.createdAt), style = MaterialTheme.typography.bodySmall, color = Slate500)
                                }
                                OrderStatusChip(liveSelected.parsedOrderStatus)
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(color = SurfaceOffWhite, shape = RoundedCornerShape(50)) {
                                    Text(
                                        text = liveSelected.parsedPaymentMethod.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                PaymentStatusChip(liveSelected.parsedPaymentStatus)
                            }

                            // CUSTOMER INFORMATION (Explicitly required fields)
                            Surface(
                                color = Emerald50,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Emerald100),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Customer & Delivery Details", style = MaterialTheme.typography.titleSmall, color = Emerald700)
                                    val addr = liveSelected.deliveryAddress
                                    Text("Name: ${liveSelected.customerName}", style = MaterialTheme.typography.bodyMedium, color = Slate900)
                                    Text("Contact: ${liveSelected.contactNumber}", style = MaterialTheme.typography.bodyMedium, color = Slate900)
                                    Text("House/Bldg & Street: ${addr.houseNumber}, ${addr.streetName}", style = MaterialTheme.typography.bodySmall, color = Slate700)
                                    Text("Purok/Sitio/Subd: ${addr.purokSitio}", style = MaterialTheme.typography.bodySmall, color = Slate700)
                                    Text("Barangay: ${addr.barangay}", style = MaterialTheme.typography.bodySmall, color = Slate700)
                                    Text("City/Municipality: ${addr.cityMunicipality}", style = MaterialTheme.typography.bodySmall, color = Slate700)
                                    Text("Province & ZIP: ${addr.province}, ${addr.zipCode}", style = MaterialTheme.typography.bodySmall, color = Slate700)
                                    if (addr.deliveryInstructions.isNotBlank()) {
                                        Text("Instructions: ${addr.deliveryInstructions}", style = MaterialTheme.typography.bodySmall, color = Slate900)
                                    }
                                }
                            }

                            // PURCHASED PRODUCTS
                            Text("Purchased Products", style = MaterialTheme.typography.titleSmall, color = Slate900)
                            liveSelected.items.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProductImage(
                                        imageSource = item.productImage,
                                        contentDescription = item.productName,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.productName, style = MaterialTheme.typography.bodyMedium, color = Slate900)
                                        Text(
                                            text = "Qty: ${item.quantity} • Unit: ${Formatters.formatPeso(item.unitPrice)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Slate500
                                        )
                                    }
                                    Text(
                                        text = Formatters.formatPeso(item.subtotal),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Slate900
                                    )
                                }
                            }

                            HorizontalDivider(color = BorderSubtle)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Order Amount", style = MaterialTheme.typography.titleMedium, color = Slate900)
                                Text(
                                    Formatters.formatPeso(liveSelected.totalAmount),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Emerald700
                                )
                            }

                            // GCASH PROOF & VERIFICATION ACTIONS
                            if (liveSelected.parsedPaymentMethod == PaymentMethod.GCASH) {
                                Surface(
                                    color = GCashBlueLight,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("GCash Payment Verification", style = MaterialTheme.typography.titleSmall, color = GCashBlue)
                                        Text(
                                            text = "Ref No: ${liveSelected.paymentReferenceNumber ?: "Not provided"}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Slate900
                                        )
                                        if (!liveSelected.paymentProofImage.isNullOrBlank()) {
                                            ProductImage(
                                                imageSource = liveSelected.paymentProofImage,
                                                contentDescription = "GCash proof screenshot",
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(200.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                            )
                                        }
                                        if (liveSelected.parsedPaymentStatus == PaymentStatus.PENDING_VERIFICATION) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Button(
                                                    onClick = { onVerifyGcash(liveSelected, true, "") },
                                                    enabled = !isBusy,
                                                    colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Verify GCash")
                                                }
                                                OutlinedButton(
                                                    onClick = { onVerifyGcash(liveSelected, false, "Reference or screenshot mismatch") },
                                                    enabled = !isBusy,
                                                    border = BorderStroke(1.dp, Red600),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("Reject", color = Red600)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // ORDER STATUS WORKFLOW ACTIONS
                            if (liveSelected.parsedOrderStatus != OrderStatus.CANCELLED &&
                                liveSelected.parsedOrderStatus != OrderStatus.DELIVERED
                            ) {
                                Text("Admin Actions", style = MaterialTheme.typography.titleSmall, color = Slate900)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onUpdateStatus(liveSelected, OrderStatus.CONFIRMED, "") },
                                            enabled = !isBusy && liveSelected.parsedOrderStatus == OrderStatus.PENDING,
                                            colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Confirm")
                                        }
                                        Button(
                                            onClick = { onUpdateStatus(liveSelected, OrderStatus.PREPARING, "") },
                                            enabled = !isBusy && liveSelected.parsedOrderStatus in listOf(OrderStatus.PENDING, OrderStatus.CONFIRMED),
                                            colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.Inventory, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Preparing")
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onUpdateStatus(liveSelected, OrderStatus.SHIPPED, "") },
                                            enabled = !isBusy && liveSelected.parsedOrderStatus in listOf(OrderStatus.CONFIRMED, OrderStatus.PREPARING),
                                            colors = ButtonDefaults.buttonColors(containerColor = Sky600),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Shipped")
                                        }
                                        Button(
                                            onClick = { onUpdateStatus(liveSelected, OrderStatus.DELIVERED, "") },
                                            enabled = !isBusy && liveSelected.parsedOrderStatus == OrderStatus.SHIPPED,
                                            colors = ButtonDefaults.buttonColors(containerColor = Emerald700),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Filled.TaskAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Delivered")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            cancellationReason = ""
                                            showCancelDialogFor = liveSelected
                                        },
                                        enabled = !isBusy,
                                        border = BorderStroke(1.dp, Red600),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Filled.Cancel, contentDescription = null, tint = Red600, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Cancel Order with Reason", color = Red600)
                                    }
                                }
                            }

                            if (history.isNotEmpty()) {
                                HorizontalDivider(color = BorderSubtle)
                                Text("Order Status History", style = MaterialTheme.typography.titleSmall, color = Slate900)
                                history.forEach { entry ->
                                    Row(verticalAlignment = Alignment.Top) {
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
                                                text = "${entry.status} • ${entry.updatedByEmail} (${entry.updatedByRole}) • ${Formatters.formatTimestamp(entry.createdAt)}",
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
        }
    }

    if (showCancelDialogFor != null) {
        val target = showCancelDialogFor!!
        AlertDialog(
            onDismissRequest = { showCancelDialogFor = null },
            title = { Text("Cancel ${target.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Please enter a recorded reason for cancelling this order (stock will be restored):")
                    OutlinedTextField(
                        value = cancellationReason,
                        onValueChange = { cancellationReason = it },
                        label = { Text("Cancellation Reason *") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = cancellationReason.isNotBlank(),
                    onClick = {
                        onUpdateStatus(target, OrderStatus.CANCELLED, cancellationReason.trim())
                        showCancelDialogFor = null
                    }
                ) {
                    Text("Confirm Cancel", color = Red600)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialogFor = null }) { Text("Keep Order") }
            }
        )
    }
}
