package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.StoreRepository
import com.example.data.UiState
import com.example.data.unwrapFirestoreMessage
import com.example.model.AppSettings
import com.example.model.CartItem
import com.example.model.CategoryItem
import com.example.model.CustomerNotification
import com.example.model.DeliveryAddress
import com.example.model.Order
import com.example.model.OrderStatusHistory
import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface ShopEvent {
    data class ShowMessage(val message: String) : ShopEvent
    data class OrderPlacedSuccess(val orderNumber: String) : ShopEvent
    data class NewOrderNotification(val title: String, val message: String, val idSeed: Int) : ShopEvent
}

class ShopViewModel(
    private val repository: StoreRepository,
    val currentUserId: String
) : ViewModel() {

    private val _events = MutableSharedFlow<ShopEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _isPlacingOrder = MutableStateFlow(false)
    val isPlacingOrder: StateFlow<Boolean> = _isPlacingOrder.asStateFlow()

    private val _checkoutError = MutableStateFlow<String?>(null)
    val checkoutError: StateFlow<String?> = _checkoutError.asStateFlow()

    // Buy-Now direct checkout override (null = checkout full cart)
    private val _buyNowItems = MutableStateFlow<List<CartItem>?>(null)
    val buyNowItems: StateFlow<List<CartItem>?> = _buyNowItems.asStateFlow()

    private val isOrderSubmitting = AtomicBoolean(false)
    private var activeCheckoutOrderId: String = UUID.randomUUID().toString()
    private val seenNotificationIds = mutableSetOf<String>()
    private var initialNotifLoaded = false

    init {
        viewModelScope.launch {
            repository.ensureUserProfile()
            _isAdmin.value = repository.verifyIsAdmin(logDenied = false)
        }
        viewModelScope.launch {
            repository.observeNotifications(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Notification observer error", firestoreError ?: error)
                }
                .collect { list ->
                    if (!initialNotifLoaded) {
                        seenNotificationIds.addAll(list.map { it.id })
                        initialNotifLoaded = true
                    } else {
                        list.filter { !it.read && it.id !in seenNotificationIds }.forEach { notif ->
                            seenNotificationIds.add(notif.id)
                            _events.tryEmit(
                                ShopEvent.NewOrderNotification(
                                    title = notif.title,
                                    message = notif.message,
                                    idSeed = notif.id.hashCode()
                                )
                            )
                        }
                    }
                }
        }
    }

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val appSettings: StateFlow<AppSettings> = repository.observeAppSettings()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing settings", firestoreError ?: error)
            emit(AppSettings())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AppSettings())

    val categories: StateFlow<List<CategoryItem>> = repository.observeCategories()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing categories", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val productsState: StateFlow<UiState<List<Product>>> = repository.observePublishedProducts()
        .map<List<Product>, UiState<List<Product>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing products", root)
            emit(UiState.Error(unwrapFirestoreMessage(root, "Failed to load products")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val filteredProducts: StateFlow<List<Product>> = combine(
        productsState,
        _searchQuery,
        _selectedCategory
    ) { state, query, category ->
        val items = (state as? UiState.Success)?.data ?: emptyList()
        items.filter { product ->
            val matchesCat = category == "All" || product.category.equals(category, ignoreCase = true)
            val q = query.trim()
            val matchesSearch = q.isEmpty() ||
                product.name.contains(q, ignoreCase = true) ||
                product.description.contains(q, ignoreCase = true) ||
                product.category.contains(q, ignoreCase = true)
            matchesCat && matchesSearch
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val cartState: StateFlow<UiState<List<CartItem>>> = repository.observeCart(currentUserId)
        .map<List<CartItem>, UiState<List<CartItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing cart", root)
            emit(UiState.Error(unwrapFirestoreMessage(root, "Failed to load cart")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val ordersState: StateFlow<UiState<List<Order>>> = repository.observeCustomerOrders(currentUserId)
        .map<List<Order>, UiState<List<Order>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing orders", root)
            emit(UiState.Error(unwrapFirestoreMessage(root, "Failed to load orders")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val orderHistory: StateFlow<List<OrderStatusHistory>> = repository.observeCustomerOrderHistory(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val notifications: StateFlow<List<CustomerNotification>> = repository.observeNotifications(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun refreshAdminStatus() {
        viewModelScope.launch {
            _isAdmin.value = repository.verifyIsAdmin(logDenied = false)
        }
    }

    fun addToCart(product: Product, quantity: Long) {
        viewModelScope.launch {
            val result = repository.addToCart(product, quantity)
            result.onSuccess {
                _events.tryEmit(ShopEvent.ShowMessage("${product.name} added to cart"))
            }.onFailure { err ->
                _events.tryEmit(ShopEvent.ShowMessage(err.message ?: "Could not add item to cart"))
            }
        }
    }

    fun updateCartQuantity(item: CartItem, newQty: Long) {
        val liveProducts = (productsState.value as? UiState.Success)?.data ?: emptyList()
        val liveStock = liveProducts.firstOrNull { it.id == item.productId }?.stock ?: item.maxStock
        viewModelScope.launch {
            val result = repository.updateCartQuantity(item.productId, newQty, liveStock)
            result.onFailure { err ->
                _events.tryEmit(ShopEvent.ShowMessage(err.message ?: "Could not update quantity"))
            }
        }
    }

    fun removeFromCart(productId: String) {
        viewModelScope.launch {
            repository.removeFromCart(productId)
                .onFailure { err ->
                    _events.tryEmit(ShopEvent.ShowMessage(err.message ?: "Failed to remove item"))
                }
        }
    }

    fun startCartCheckout(): Boolean {
        val cart = (cartState.value as? UiState.Success)?.data ?: emptyList()
        if (cart.isEmpty()) {
            _events.tryEmit(ShopEvent.ShowMessage("Your cart is empty"))
            return false
        }
        val liveProducts = (productsState.value as? UiState.Success)?.data ?: emptyList()
        for (item in cart) {
            val product = liveProducts.firstOrNull { it.id == item.productId }
            if (product == null || !product.published || product.stock <= 0L) {
                _events.tryEmit(ShopEvent.ShowMessage("${item.productName} is out of stock. Remove it to continue."))
                return false
            }
            if (item.quantity > product.stock) {
                _events.tryEmit(ShopEvent.ShowMessage("Only ${product.stock} left for ${item.productName}. Please adjust quantity."))
                return false
            }
        }
        _buyNowItems.value = null
        _checkoutError.value = null
        activeCheckoutOrderId = UUID.randomUUID().toString()
        return true
    }

    fun startBuyNowCheckout(product: Product, quantity: Long): Boolean {
        if (!product.published || product.stock <= 0L) {
            _events.tryEmit(ShopEvent.ShowMessage("This product is out of stock"))
            return false
        }
        if (quantity < 1L || quantity > product.stock) {
            _events.tryEmit(ShopEvent.ShowMessage("Only ${product.stock} unit(s) available"))
            return false
        }
        _buyNowItems.value = listOf(
            CartItem(
                id = product.id,
                userId = currentUserId,
                productId = product.id,
                productName = product.name,
                productImage = product.primaryImage,
                unitPrice = product.price,
                quantity = quantity,
                maxStock = product.stock
            )
        )
        _checkoutError.value = null
        activeCheckoutOrderId = UUID.randomUUID().toString()
        return true
    }

    fun getCheckoutItems(): List<CartItem> {
        val direct = _buyNowItems.value
        if (!direct.isNullOrEmpty()) return direct
        return (cartState.value as? UiState.Success)?.data ?: emptyList()
    }

    fun clearCheckoutError() {
        _checkoutError.value = null
    }

    fun saveDeliveryAddress(address: DeliveryAddress) {
        viewModelScope.launch {
            repository.saveDeliveryAddress(currentUserId, address)
                .onSuccess { _events.tryEmit(ShopEvent.ShowMessage("Delivery address saved")) }
                .onFailure { _events.tryEmit(ShopEvent.ShowMessage(it.message ?: "Failed to save address")) }
        }
    }

    fun placeOrder(
        address: DeliveryAddress,
        paymentMethod: PaymentMethod,
        gcashReferenceNumber: String?,
        gcashProofImage: String?,
        saveAddressForFuture: Boolean
    ) {
        if (!isOrderSubmitting.compareAndSet(false, true)) return
        val items = getCheckoutItems()
        if (items.isEmpty()) {
            isOrderSubmitting.set(false)
            val emptyMessage = "No items selected for checkout"
            _checkoutError.value = emptyMessage
            _events.tryEmit(ShopEvent.ShowMessage(emptyMessage))
            return
        }
        val settings = appSettings.value
        val subtotal = items.sumOf { it.lineSubtotal }
        val shipping = if (subtotal >= settings.freeShippingMinimum) 0.0 else settings.shippingFee
        val isFromCart = _buyNowItems.value == null
        val orderIdForAttempt = activeCheckoutOrderId

        _checkoutError.value = null
        _isPlacingOrder.value = true
        viewModelScope.launch {
            try {
                val result = repository.placeOrderTransaction(
                    orderId = orderIdForAttempt,
                    itemsToBuy = items,
                    address = address,
                    paymentMethod = paymentMethod,
                    gcashReferenceNumber = gcashReferenceNumber,
                    gcashProofImage = gcashProofImage,
                    shippingFee = shipping,
                    saveAddressForFuture = saveAddressForFuture,
                    clearCartItems = isFromCart
                )
                result.onSuccess { orderNumber ->
                    _buyNowItems.value = null
                    activeCheckoutOrderId = UUID.randomUUID().toString()
                    _checkoutError.value = null
                    _events.tryEmit(ShopEvent.OrderPlacedSuccess(orderNumber))
                }.onFailure { err ->
                    val message = unwrapFirestoreMessage(err, "Failed to place order")
                    _checkoutError.value = message
                    _events.tryEmit(ShopEvent.ShowMessage(message))
                }
            } finally {
                _isPlacingOrder.value = false
                isOrderSubmitting.set(false)
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
        }
    }

    private companion object {
        const val TAG = "ShopVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
