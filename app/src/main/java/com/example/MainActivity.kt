package com.example

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AdminVerificationResult
import com.example.data.AuthManager
import com.example.data.StoreRepository
import com.example.data.UiState
import com.example.data.authStateFlow
import com.example.ui.components.FullScreenLoading
import com.example.ui.screens.AdminAuthScreen
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.CartScreen
import com.example.ui.screens.CheckoutScreen
import com.example.ui.screens.CustomerAuthScreen
import com.example.ui.screens.CustomerHomeScreen
import com.example.ui.screens.CustomerProfileScreen
import com.example.ui.screens.MyOrdersScreen
import com.example.ui.screens.NotificationsSheet
import com.example.ui.screens.ProductDetailScreen
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald700
import com.example.ui.theme.MKShopTheme
import com.example.ui.theme.Red100
import com.example.ui.theme.Red600
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate900
import com.example.ui.theme.WatchCharcoal
import com.example.ui.theme.WhitePure
import com.example.util.OrderNotificationHelper
import com.example.viewmodel.AdminViewModel
import com.example.viewmodel.ShopEvent
import com.example.viewmodel.ShopViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureFirebaseInitialized(this)
        OrderNotificationHelper.ensureChannel(this)
        setContent {
            MKShopTheme {
                MKShopApp()
            }
        }
    }
}

private sealed interface StartupFirebaseState {
    data object Ready : StartupFirebaseState
    data class Unavailable(val message: String) : StartupFirebaseState
}

private fun ensureFirebaseInitialized(context: Context): StartupFirebaseState {
    return try {
        val appContext = context.applicationContext ?: context
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            StartupFirebaseState.Ready
        } else {
            val options = FirebaseOptions.fromResource(appContext)
            if (options == null) {
                StartupFirebaseState.Unavailable(
                    "Firebase configuration is missing from this build (google-services.json was not packaged). Please ensure app/google-services.json is included and rebuild the APK."
                )
            } else {
                FirebaseApp.initializeApp(appContext, options)
                if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                    StartupFirebaseState.Ready
                } else {
                    StartupFirebaseState.Unavailable(
                        "Unable to initialize Firebase services. Please tap Retry to try again."
                    )
                }
            }
        }
    } catch (e: Exception) {
        Log.e("MainActivity", "Firebase initialization failed on startup", e)
        StartupFirebaseState.Unavailable(
            e.localizedMessage ?: "Unable to initialize Firebase services."
        )
    }
}

private fun obtainFirestoreSafely(context: Context): Result<FirebaseFirestore> {
    return try {
        val appContext = context.applicationContext ?: context
        val dbId = appContext.getString(R.string.firestore_database_id).trim()
        val db = if (dbId.isNotEmpty() && !dbId.equals("(default)", ignoreCase = true)) {
            FirebaseFirestore.getInstance(dbId)
        } else {
            FirebaseFirestore.getInstance()
        }
        Result.success(db)
    } catch (e: Exception) {
        Log.e("MainActivity", "Failed to obtain FirebaseFirestore instance", e)
        Result.failure(e)
    }
}

private enum class CustomerTab(val label: String, val icon: ImageVector) {
    HOME("Shop", Icons.Filled.Home),
    CART("Cart", Icons.Filled.ShoppingCart),
    ORDERS("Orders", Icons.Filled.ReceiptLong),
    PROFILE("Profile", Icons.Filled.Person)
}

@Composable
fun MKShopApp() {
    val context = LocalContext.current
    var startupState by remember { mutableStateOf(ensureFirebaseInitialized(context)) }

    when (val state = startupState) {
        is StartupFirebaseState.Unavailable -> {
            StartupRecoveryScreen(
                title = "Connection Setup Required",
                message = state.message,
                onRetry = { startupState = ensureFirebaseInitialized(context) }
            )
        }
        StartupFirebaseState.Ready -> {
            MKShopReadyApp()
        }
    }
}

@Composable
private fun StartupRecoveryScreen(
    title: String,
    message: String,
    onRetry: () -> Unit,
    onSignOut: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WhitePure)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_mines_mk_logo),
                contentDescription = "MINE'S MK WATCH SHOP logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(120.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "MINE'S MK WATCH SHOP",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = WatchCharcoal,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            Surface(
                color = Red100,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Red600,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate500,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = WatchCharcoal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("startup_retry_button")
            ) {
                Text("Retry")
            }
            if (onSignOut != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Sign Out", color = WatchCharcoal)
                }
            }
        }
    }
}

@Composable
private fun MKShopReadyApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val authUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var wantsAdminPortal by rememberSaveable { mutableStateOf(false) }

    val user = authUser
    if (user == null) {
        if (wantsAdminPortal) {
            BackHandler { wantsAdminPortal = false }
            AdminAuthScreen(
                currentSignedInEmail = null,
                isCheckingAdmin = false,
                accessDeniedMessage = null,
                onBackToCustomer = { wantsAdminPortal = false },
                onAdminSignInSuccess = { wantsAdminPortal = true },
                onSignOutCurrentUser = {}
            )
        } else {
            CustomerAuthScreen(
                onAuthSuccess = {},
                onOpenAdminLogin = { wantsAdminPortal = true }
            )
        }
        return
    }

    var firestoreRetryNonce by remember { mutableStateOf(0) }
    val firestoreResult = remember(user.uid, firestoreRetryNonce) {
        obtainFirestoreSafely(context)
    }

    val performSignOut: () -> Unit = {
        wantsAdminPortal = false
        if (credentialManager != null) {
            AuthManager.signOut(credentialManager, scope)
        } else {
            runCatching { Firebase.auth.signOut() }
        }
    }

    val firestore = firestoreResult.getOrElse { err ->
        StartupRecoveryScreen(
            title = "Unable to Connect to Store Database",
            message = err.localizedMessage ?: "Please check your network connection and retry.",
            onRetry = { firestoreRetryNonce++ },
            onSignOut = performSignOut
        )
        return
    }

    key(user.uid) {
        val currentUid = user.uid
        var isCheckingAdmin by remember { mutableStateOf(false) }
        var adminVerificationResult by remember { mutableStateOf<AdminVerificationResult?>(null) }
        var adminCheckNonce by remember { mutableStateOf(0) }

        LaunchedEffect(wantsAdminPortal, currentUid, adminCheckNonce) {
            if (wantsAdminPortal) {
                isCheckingAdmin = true
                adminVerificationResult = StoreRepository(firestore).verifyAdminAccess(logDenied = true)
                isCheckingAdmin = false
            } else {
                adminVerificationResult = null
            }
        }

        if (wantsAdminPortal) {
            BackHandler { wantsAdminPortal = false }
            val currentVerification = adminVerificationResult
            when {
                isCheckingAdmin || currentVerification == null -> {
                    FullScreenLoading("Verifying administrator privileges...")
                }
                currentVerification is AdminVerificationResult.Authorized -> {
                    val adminViewModel: AdminViewModel = viewModel(
                        key = "admin_$currentUid",
                        factory = viewModelFactory {
                            initializer {
                                checkNotNull(this[APPLICATION_KEY])
                                AdminViewModel(StoreRepository(firestore), currentUid)
                            }
                        }
                    )
                    AdminDashboardScreen(
                        adminViewModel = adminViewModel,
                        onSwitchToCustomerStore = { wantsAdminPortal = false },
                        onSignOut = performSignOut
                    )
                }
                currentVerification is AdminVerificationResult.InfrastructureError -> {
                    StartupRecoveryScreen(
                        title = "Unable to Verify Administrator Access",
                        message = currentVerification.message,
                        onRetry = { adminCheckNonce++ },
                        onSignOut = performSignOut
                    )
                }
                else -> {
                    AdminAuthScreen(
                        currentSignedInEmail = user.email ?: user.uid,
                        isCheckingAdmin = isCheckingAdmin,
                        accessDeniedMessage = "ACCESS DENIED. You are not an authorized administrator.",
                        onBackToCustomer = { wantsAdminPortal = false },
                        onAdminSignInSuccess = {
                            adminVerificationResult = null
                            wantsAdminPortal = true
                            adminCheckNonce++
                        },
                        onSignOutCurrentUser = performSignOut
                    )
                }
            }
        } else {
            val shopViewModel: ShopViewModel = viewModel(
                key = "shop_$currentUid",
                factory = viewModelFactory {
                    initializer {
                        checkNotNull(this[APPLICATION_KEY])
                        ShopViewModel(StoreRepository(firestore), currentUid)
                    }
                }
            )
            CustomerStorefrontHost(
                shopViewModel = shopViewModel,
                userEmail = user.email ?: user.uid,
                onOpenAdminPortal = {
                    adminVerificationResult = null
                    wantsAdminPortal = true
                },
                onSignOut = performSignOut
            )
        }
    }
}

@Composable
private fun CustomerStorefrontHost(
    shopViewModel: ShopViewModel,
    userEmail: String,
    onOpenAdminPortal: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val productsState by shopViewModel.productsState.collectAsStateWithLifecycle()
    val filteredProducts by shopViewModel.filteredProducts.collectAsStateWithLifecycle()
    val searchQuery by shopViewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by shopViewModel.selectedCategory.collectAsStateWithLifecycle()
    val cartState by shopViewModel.cartState.collectAsStateWithLifecycle()
    val ordersState by shopViewModel.ordersState.collectAsStateWithLifecycle()
    val orderHistory by shopViewModel.orderHistory.collectAsStateWithLifecycle()
    val notifications by shopViewModel.notifications.collectAsStateWithLifecycle()
    val userProfile by shopViewModel.userProfile.collectAsStateWithLifecycle()
    val appSettings by shopViewModel.appSettings.collectAsStateWithLifecycle()
    val isAdmin by shopViewModel.isAdmin.collectAsStateWithLifecycle()
    val isPlacingOrder by shopViewModel.isPlacingOrder.collectAsStateWithLifecycle()
    val checkoutError by shopViewModel.checkoutError.collectAsStateWithLifecycle()
    val buyNowItems by shopViewModel.buyNowItems.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(CustomerTab.HOME) }
    var selectedProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCheckoutScreen by rememberSaveable { mutableStateOf(false) }
    var showNotificationsSheet by remember { mutableStateOf(false) }
    var placedOrderNumber by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        shopViewModel.events.collect { event ->
            when (event) {
                is ShopEvent.ShowMessage -> {
                    launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(event.message)
                    }
                }
                is ShopEvent.OrderPlacedSuccess -> {
                    showCheckoutScreen = false
                    selectedProductId = null
                    placedOrderNumber = event.orderNumber
                }
                is ShopEvent.NewOrderNotification -> {
                    OrderNotificationHelper.showOrderNotification(
                        context = context,
                        idSeed = event.idSeed,
                        title = event.title,
                        message = event.message
                    )
                }
            }
        }
    }

    val liveProducts = (productsState as? UiState.Success)?.data ?: emptyList()
    val cartItems = (cartState as? UiState.Success)?.data ?: emptyList()
    val cartBadgeCount = cartItems.sumOf { it.quantity }.toInt()
    val unreadNotifs = notifications.count { !it.read }

    if (showCheckoutScreen) {
        BackHandler(enabled = !isPlacingOrder) {
            shopViewModel.clearCheckoutError()
            showCheckoutScreen = false
        }
        CheckoutScreen(
            items = buyNowItems?.takeIf { it.isNotEmpty() } ?: cartItems,
            userProfile = userProfile,
            appSettings = appSettings,
            isPlacingOrder = isPlacingOrder,
            checkoutError = checkoutError,
            onClearCheckoutError = shopViewModel::clearCheckoutError,
            snackbarHostState = snackbarHostState,
            onBack = {
                shopViewModel.clearCheckoutError()
                showCheckoutScreen = false
            },
            onPlaceOrder = { address, method, ref, proof, saveAddr ->
                shopViewModel.placeOrder(address, method, ref, proof, saveAddr)
            }
        )
    } else if (selectedProductId != null) {
        val product = liveProducts.firstOrNull { it.id == selectedProductId }
        BackHandler { selectedProductId = null }
        if (product != null) {
            ProductDetailScreen(
                product = product,
                onBack = { selectedProductId = null },
                onAddToCart = { qty -> shopViewModel.addToCart(product, qty) },
                onBuyNow = { qty ->
                    if (shopViewModel.startBuyNowCheckout(product, qty)) {
                        showCheckoutScreen = true
                    }
                }
            )
        } else {
            LaunchedEffect(Unit) { selectedProductId = null }
        }
    } else {
        if (currentTab != CustomerTab.HOME) {
            BackHandler { currentTab = CustomerTab.HOME }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 700.dp

            Scaffold(
                containerColor = WhitePure,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = WhitePure,
                            tonalElevation = 4.dp,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            CustomerTab.entries.forEach { tab ->
                                val badge = when (tab) {
                                    CustomerTab.CART -> cartBadgeCount
                                    else -> 0
                                }
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (badge > 0) {
                                                    Badge(containerColor = Emerald600) {
                                                        Text(badge.coerceAtMost(99).toString())
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(tab.icon, contentDescription = tab.label)
                                        }
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Emerald700,
                                        selectedTextColor = Emerald700,
                                        indicatorColor = Emerald100
                                    ),
                                    modifier = Modifier.testTag("customer_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = WhitePure,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            CustomerTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (currentTab) {
                            CustomerTab.HOME -> CustomerHomeScreen(
                                productsState = productsState,
                                filteredProducts = filteredProducts,
                                searchQuery = searchQuery,
                                selectedCategory = selectedCategory,
                                cartItemCount = cartBadgeCount,
                                unreadNotificationCount = unreadNotifs,
                                appSettings = appSettings,
                                onSearchChange = shopViewModel::updateSearchQuery,
                                onSelectCategory = shopViewModel::selectCategory,
                                onOpenCart = { currentTab = CustomerTab.CART },
                                onOpenNotifications = { showNotificationsSheet = true },
                                onProductClick = { selectedProductId = it.id },
                                onQuickAdd = { shopViewModel.addToCart(it, 1L) }
                            )
                            CustomerTab.CART -> CartScreen(
                                cartState = cartState,
                                liveProducts = liveProducts,
                                appSettings = appSettings,
                                onUpdateQuantity = shopViewModel::updateCartQuantity,
                                onRemoveItem = shopViewModel::removeFromCart,
                                onProceedToCheckout = {
                                    if (shopViewModel.startCartCheckout()) {
                                        showCheckoutScreen = true
                                    }
                                },
                                onContinueShopping = { currentTab = CustomerTab.HOME }
                            )
                            CustomerTab.ORDERS -> MyOrdersScreen(
                                ordersState = ordersState,
                                orderHistory = orderHistory,
                                onStartShopping = { currentTab = CustomerTab.HOME }
                            )
                            CustomerTab.PROFILE -> CustomerProfileScreen(
                                userProfile = userProfile,
                                userEmail = userEmail,
                                isAdmin = isAdmin,
                                onOpenAdminPortal = onOpenAdminPortal,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNotificationsSheet) {
        NotificationsSheet(
            notifications = notifications,
            onMarkRead = shopViewModel::markNotificationRead,
            onDismiss = { showNotificationsSheet = false }
        )
    }

    if (placedOrderNumber != null) {
        AlertDialog(
            onDismissRequest = { placedOrderNumber = null },
            containerColor = WhitePure,
            modifier = Modifier.testTag("order_success_dialog"),
            title = { Text("Order Successful", color = Slate900) },
            text = {
                Text(
                    text = "Your order ${placedOrderNumber} has been saved and inventory has been reserved. Track live updates in My Orders.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    placedOrderNumber = null
                    currentTab = CustomerTab.ORDERS
                }) {
                    Text("View My Orders", color = Emerald700)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    placedOrderNumber = null
                    currentTab = CustomerTab.HOME
                }) {
                    Text("Continue Shopping")
                }
            }
        )
    }
}
