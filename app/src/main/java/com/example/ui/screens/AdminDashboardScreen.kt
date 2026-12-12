package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UiState
import com.example.model.AdminUser
import com.example.model.AppSettings
import com.example.model.Order
import com.example.model.UserProfile
import com.example.ui.components.ErrorRetryCard
import com.example.ui.components.FullScreenLoading
import com.example.ui.components.MKShopLogo
import com.example.ui.components.OrderStatusChip
import com.example.ui.components.PaymentStatusChip
import com.example.ui.theme.Amber100
import com.example.ui.theme.Amber600
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald700
import com.example.ui.theme.Emerald800
import com.example.ui.theme.Indigo100
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Red100
import com.example.ui.theme.Red600
import com.example.ui.theme.Sky100
import com.example.ui.theme.Sky600
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate900
import com.example.ui.theme.SurfaceOffWhite
import com.example.ui.theme.WhitePure
import com.example.util.Formatters
import com.example.viewmodel.AdminDashboardMetrics
import com.example.viewmodel.AdminViewModel

enum class AdminTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Filled.Dashboard),
    PRODUCTS("Products", Icons.Filled.Inventory),
    ORDERS("Orders", Icons.Filled.ReceiptLong),
    CUSTOMERS("Customers", Icons.Filled.Group),
    SETTINGS("Settings", Icons.Filled.Settings)
}

@Composable
fun AdminDashboardScreen(
    adminViewModel: AdminViewModel,
    onSwitchToCustomerStore: () -> Unit,
    onSignOut: () -> Unit
) {
    val metrics by adminViewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val productsState by adminViewModel.productsState.collectAsStateWithLifecycle()
    val ordersState by adminViewModel.ordersState.collectAsStateWithLifecycle()
    val orderHistory by adminViewModel.orderHistory.collectAsStateWithLifecycle()
    val customersState by adminViewModel.customersState.collectAsStateWithLifecycle()
    val admins by adminViewModel.admins.collectAsStateWithLifecycle()
    val appSettings by adminViewModel.appSettings.collectAsStateWithLifecycle()
    val isBusy by adminViewModel.isBusy.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AdminTab.DASHBOARD) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        adminViewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = SurfaceOffWhite,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Surface(color = WhitePure, shadowElevation = 2.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MKShopLogo(
                            subtitle = "Admin Portal",
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = onSwitchToCustomerStore,
                                border = BorderStroke(1.dp, Emerald600),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("admin_to_store_button")
                            ) {
                                Icon(Icons.Filled.Storefront, contentDescription = null, tint = Emerald700, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Storefront", color = Emerald700, style = MaterialTheme.typography.labelMedium)
                            }
                            IconButton(
                                onClick = onSignOut,
                                modifier = Modifier.testTag("admin_sign_out_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign Out", tint = Red600)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = WhitePure,
                        tonalElevation = 4.dp,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        AdminTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Emerald700,
                                    selectedTextColor = Emerald700,
                                    indicatorColor = Emerald100
                                ),
                                modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = WhitePure,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(12.dp))
                        AdminTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("admin_rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        AdminTab.DASHBOARD -> AdminOverviewTab(
                            metrics = metrics,
                            onNavigateToTab = { currentTab = it },
                            onSeedCatalog = { adminViewModel.seedStarterCatalog() },
                            isBusy = isBusy
                        )
                        AdminTab.PRODUCTS -> AdminProductsTab(
                            productsState = productsState,
                            isBusy = isBusy,
                            onSaveProduct = { prod, onDone -> adminViewModel.saveProduct(prod, onDone) },
                            onTogglePublish = { adminViewModel.togglePublished(it) },
                            onDeleteProduct = { adminViewModel.deleteProduct(it) }
                        )
                        AdminTab.ORDERS -> AdminOrdersTab(
                            ordersState = ordersState,
                            orderHistory = orderHistory,
                            isBusy = isBusy,
                            onVerifyGcash = { order, approved, note -> adminViewModel.verifyGcashPayment(order, approved, note) },
                            onUpdateStatus = { order, status, note -> adminViewModel.updateOrderStatus(order, status, note) }
                        )
                        AdminTab.CUSTOMERS -> AdminCustomersTab(
                            customersState = customersState,
                            orders = (ordersState as? UiState.Success)?.data ?: emptyList()
                        )
                        AdminTab.SETTINGS -> AdminSettingsTab(
                            settings = appSettings,
                            admins = admins,
                            isBusy = isBusy,
                            onSaveSettings = { adminViewModel.saveAppSettings(it) },
                            onSeedCatalog = { adminViewModel.seedStarterCatalog() },
                            onGrantAdmin = { uid, email, name -> adminViewModel.grantAdmin(uid, email, name) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminOverviewTab(
    metrics: AdminDashboardMetrics,
    onNavigateToTab: (AdminTab) -> Unit,
    onSeedCatalog: () -> Unit,
    isBusy: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Store Summary", style = MaterialTheme.typography.headlineMedium, color = Slate900)

        // Verified Sales Hero Metric
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Emerald700),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Verified Sales",
                        style = MaterialTheme.typography.labelLarge,
                        color = Emerald100
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = Formatters.formatPeso(metrics.verifiedSales),
                        style = MaterialTheme.typography.displayLarge,
                        color = WhitePure
                    )
                    Text(
                        text = "Verified GCash & Paid COD Orders",
                        style = MaterialTheme.typography.bodySmall,
                        color = Emerald100
                    )
                }
                Icon(
                    imageVector = Icons.Filled.AttachMoney,
                    contentDescription = null,
                    tint = WhitePure.copy(alpha = 0.85f),
                    modifier = Modifier.size(44.dp)
                )
            }
        }

        val cards = listOf(
            MetricTileData("Total Products", metrics.totalProducts.toString(), Icons.Filled.Inventory, Emerald100, Emerald700),
            MetricTileData("Total Orders", metrics.totalOrders.toString(), Icons.Filled.ReceiptLong, Sky100, Sky600),
            MetricTileData("Pending Orders", metrics.pendingOrders.toString(), Icons.Filled.HourglassTop, Amber100, Amber600),
            MetricTileData("Confirmed Orders", metrics.confirmedOrders.toString(), Icons.Filled.CheckCircle, Emerald100, Emerald700),
            MetricTileData("Shipped Orders", metrics.shippedOrders.toString(), Icons.Filled.LocalShipping, Indigo100, Indigo600),
            MetricTileData("Delivered Orders", metrics.deliveredOrders.toString(), Icons.Filled.TaskAlt, Emerald100, Emerald800),
            MetricTileData("Cancelled Orders", metrics.cancelledOrders.toString(), Icons.Filled.Cancel, Red100, Red600)
        )

        cards.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { tile ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = WhitePure),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (tile.label.contains("Product")) onNavigateToTab(AdminTab.PRODUCTS)
                                else onNavigateToTab(AdminTab.ORDERS)
                            }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(color = tile.badgeBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.size(36.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(tile.icon, contentDescription = null, tint = tile.badgeFg, modifier = Modifier.size(20.dp))
                                }
                            }
                            Text(tile.value, style = MaterialTheme.typography.headlineMedium, color = Slate900)
                            Text(tile.label, style = MaterialTheme.typography.labelMedium, color = Slate500)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        if (metrics.totalProducts == 0) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Emerald50),
                border = BorderStroke(1.dp, Emerald100),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Quick Storefront Setup", style = MaterialTheme.typography.titleMedium, color = Slate900)
                    Text(
                        text = "Populate MINE'S MK WATCH SHOP with the 8 official categories, default GCash settings, and 8 starter products so shoppers can browse immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500
                    )
                    Button(
                        onClick = onSeedCatalog,
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald600)
                    ) {
                        Text("Initialize Starter Catalog")
                    }
                }
            }
        }
    }
}

private data class MetricTileData(
    val label: String,
    val value: String,
    val icon: ImageVector,
    val badgeBg: Color,
    val badgeFg: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminCustomersTab(
    customersState: UiState<List<UserProfile>>,
    orders: List<Order>
) {
    var selectedCustomer by remember { mutableStateOf<UserProfile?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Registered Customers",
            style = MaterialTheme.typography.headlineMedium,
            color = Slate900,
            modifier = Modifier.padding(16.dp)
        )

        when (customersState) {
            is UiState.Loading -> FullScreenLoading("Loading customers...")
            is UiState.Error -> ErrorRetryCard(customersState.message)
            is UiState.Success -> {
                val customers = customersState.data
                if (customers.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No registered customers yet.", color = Slate500)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(customers, key = { it.userId }) { customer ->
                            val customerOrders = orders.filter { it.userId == customer.userId }
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = WhitePure),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedCustomer = customer }
                                    .testTag("admin_customer_${customer.userId}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(customer.fullName, style = MaterialTheme.typography.titleSmall, color = Slate900)
                                        Text(customer.email, style = MaterialTheme.typography.bodySmall, color = Slate500)
                                    }
                                    Surface(color = Emerald50, shape = RoundedCornerShape(50)) {
                                        Text(
                                            text = "${customerOrders.size} order(s)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Emerald700,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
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

    if (selectedCustomer != null) {
        val cust = selectedCustomer!!
        val custOrders = orders.filter { it.userId == cust.userId }
        ModalBottomSheet(onDismissRequest = { selectedCustomer = null }, containerColor = WhitePure) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(cust.fullName, style = MaterialTheme.typography.titleLarge, color = Slate900)
                Text(cust.email, style = MaterialTheme.typography.bodyMedium, color = Slate500)
                HorizontalDivider(color = BorderSubtle)
                Text("Customer Order History (${custOrders.size})", style = MaterialTheme.typography.titleSmall, color = Slate900)

                if (custOrders.isEmpty()) {
                    Text("This customer has not placed any orders yet.", style = MaterialTheme.typography.bodyMedium, color = Slate500)
                } else {
                    custOrders.forEach { order ->
                        Surface(
                            color = SurfaceOffWhite,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(order.orderNumber, style = MaterialTheme.typography.titleSmall, color = Slate900)
                                    Text(
                                        Formatters.formatPeso(order.totalAmount),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Emerald700
                                    )
                                }
                                Text(Formatters.formatTimestamp(order.createdAt), style = MaterialTheme.typography.labelSmall, color = Slate500)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OrderStatusChip(order.parsedOrderStatus)
                                    PaymentStatusChip(order.parsedPaymentStatus)
                                }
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
private fun AdminSettingsTab(
    settings: AppSettings,
    admins: List<AdminUser>,
    isBusy: Boolean,
    onSaveSettings: (AppSettings) -> Unit,
    onSeedCatalog: () -> Unit,
    onGrantAdmin: (String, String, String) -> Unit
) {
    var gcashNumber by remember(settings.gcashNumber) { mutableStateOf(settings.gcashNumber) }
    var gcashName by remember(settings.gcashAccountName) { mutableStateOf(settings.gcashAccountName) }
    var gcashInstructions by remember(settings.gcashInstructions) { mutableStateOf(settings.gcashInstructions) }
    var shippingFeeText by remember(settings.shippingFee) { mutableStateOf(settings.shippingFee.toString()) }
    var freeShipMinText by remember(settings.freeShippingMinimum) { mutableStateOf(settings.freeShippingMinimum.toString()) }
    var storeNotice by remember(settings.storeNotice) { mutableStateOf(settings.storeNotice.orEmpty()) }

    var newAdminUid by remember { mutableStateOf("") }
    var newAdminEmail by remember { mutableStateOf("") }
    var newAdminName by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Store & Payment Settings", style = MaterialTheme.typography.headlineMedium, color = Slate900)

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = WhitePure),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Payments, contentDescription = null, tint = Emerald600)
                    Spacer(Modifier.width(8.dp))
                    Text("Official GCash & Shipping Config", style = MaterialTheme.typography.titleMedium, color = Slate900)
                }
                OutlinedTextField(
                    value = gcashNumber,
                    onValueChange = { gcashNumber = it },
                    label = { Text("Shop GCash Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gcashName,
                    onValueChange = { gcashName = it },
                    label = { Text("GCash Account Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gcashInstructions,
                    onValueChange = { gcashInstructions = it },
                    label = { Text("GCash Payment Instructions") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = shippingFeeText,
                        onValueChange = { shippingFeeText = it },
                        label = { Text("Shipping Fee (₱)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = freeShipMinText,
                        onValueChange = { freeShipMinText = it },
                        label = { Text("Free Ship Min (₱)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = storeNotice,
                    onValueChange = { storeNotice = it },
                    label = { Text("Storefront Notice Banner") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onSaveSettings(
                            AppSettings(
                                gcashNumber = gcashNumber.trim(),
                                gcashAccountName = gcashName.trim(),
                                gcashInstructions = gcashInstructions.trim(),
                                shippingFee = shippingFeeText.toDoubleOrNull() ?: 85.0,
                                freeShippingMinimum = freeShipMinText.toDoubleOrNull() ?: 1500.0,
                                storeNotice = storeNotice.trim()
                            )
                        )
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_save_settings_button")
                ) {
                    Text("Save Store Settings")
                }
            }
        }

        // Catalog Setup Utility
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = WhitePure),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Starter Catalog Setup", style = MaterialTheme.typography.titleMedium, color = Slate900)
                Text(
                    text = "Adds the 8 MINE'S MK WATCH SHOP categories and starter catalog items to Firestore if you want ready-made inventory to customize.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate500
                )
                OutlinedButton(
                    onClick = onSeedCatalog,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, Emerald600)
                ) {
                    Text("Add Starter Categories & Products", color = Emerald700)
                }
            }
        }

        // Admin Access Control
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = WhitePure),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Authorized Administrators", style = MaterialTheme.typography.titleMedium, color = Slate900)
                admins.forEach { admin ->
                    Surface(
                        color = SurfaceOffWhite,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(admin.displayName, style = MaterialTheme.typography.titleSmall, color = Slate900)
                            Text("${admin.email} • UID: ${admin.adminId}", style = MaterialTheme.typography.labelSmall, color = Slate500)
                        }
                    }
                }
                OutlinedTextField(
                    value = newAdminUid,
                    onValueChange = { newAdminUid = it },
                    label = { Text("Firebase User UID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newAdminEmail,
                    onValueChange = { newAdminEmail = it },
                    label = { Text("Admin Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newAdminName,
                    onValueChange = { newAdminName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        onGrantAdmin(newAdminUid, newAdminEmail, newAdminName)
                        newAdminUid = ""
                        newAdminEmail = ""
                        newAdminName = ""
                    },
                    enabled = !isBusy && newAdminUid.isNotBlank() && newAdminEmail.isNotBlank(),
                    border = BorderStroke(1.dp, Emerald600)
                ) {
                    Text("Grant Admin Access", color = Emerald700)
                }
            }
        }
    }
}
