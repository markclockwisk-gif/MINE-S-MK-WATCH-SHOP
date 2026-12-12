package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.StoreRepository
import com.example.data.UiState
import com.example.data.unwrapFirestoreMessage
import com.example.model.AdminUser
import com.example.model.AppSettings
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.OrderStatusHistory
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

data class AdminDashboardMetrics(
    val totalProducts: Int = 0,
    val totalOrders: Int = 0,
    val pendingOrders: Int = 0,
    val confirmedOrders: Int = 0,
    val shippedOrders: Int = 0,
    val deliveredOrders: Int = 0,
    val cancelledOrders: Int = 0,
    val verifiedSales: Double = 0.0
)

class AdminViewModel(
    private val repository: StoreRepository,
    val currentAdminId: String
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    val productsState: StateFlow<UiState<List<Product>>> = repository.observeAllProductsForAdmin()
        .map<List<Product>, UiState<List<Product>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Admin products error", root)
            emit(UiState.Error(unwrapFirestoreMessage(root, "Failed to load products")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val ordersState: StateFlow<UiState<List<Order>>> = repository.observeAllOrdersForAdmin()
        .map<List<Order>, UiState<List<Order>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Admin orders error", root)
            emit(UiState.Error(unwrapFirestoreMessage(root, "Failed to load orders")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val orderHistory: StateFlow<List<OrderStatusHistory>> = repository.observeAllOrderHistoryForAdmin()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val customersState: StateFlow<UiState<List<UserProfile>>> = repository.observeAllCustomersForAdmin()
        .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Admin customers error", root)
            emit(UiState.Error(unwrapFirestoreMessage(root, "Failed to load customers")))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val admins: StateFlow<List<AdminUser>> = repository.observeAllAdmins()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val appSettings: StateFlow<AppSettings> = repository.observeAppSettings()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            emit(AppSettings())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AppSettings())

    val dashboardMetrics: StateFlow<AdminDashboardMetrics> = combine(
        productsState,
        ordersState
    ) { prodState, ordState ->
        val prods = (prodState as? UiState.Success)?.data ?: emptyList()
        val orders = (ordState as? UiState.Success)?.data ?: emptyList()
        AdminDashboardMetrics(
            totalProducts = prods.size,
            totalOrders = orders.size,
            pendingOrders = orders.count { it.parsedOrderStatus == OrderStatus.PENDING },
            confirmedOrders = orders.count { it.parsedOrderStatus == OrderStatus.CONFIRMED },
            shippedOrders = orders.count { it.parsedOrderStatus == OrderStatus.SHIPPED },
            deliveredOrders = orders.count { it.parsedOrderStatus == OrderStatus.DELIVERED },
            cancelledOrders = orders.count { it.parsedOrderStatus == OrderStatus.CANCELLED },
            verifiedSales = orders
                .filter { it.paymentVerified && it.parsedOrderStatus != OrderStatus.CANCELLED }
                .sumOf { it.totalAmount }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AdminDashboardMetrics())

    fun saveProduct(product: Product, onSuccess: () -> Unit = {}) {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val result = repository.saveProduct(product)
            _isBusy.value = false
            result.onSuccess {
                _events.tryEmit(if (product.id.isBlank()) "Product added to catalog" else "Product updated")
                onSuccess()
            }.onFailure { err ->
                _events.tryEmit(err.message ?: "Failed to save product")
            }
        }
    }

    fun togglePublished(product: Product) {
        viewModelScope.launch {
            repository.toggleProductPublished(product.id, !product.published)
                .onSuccess {
                    _events.tryEmit(if (!product.published) "${product.name} published" else "${product.name} unpublished")
                }
                .onFailure { err ->
                    _events.tryEmit(err.message ?: "Failed to update publish status")
                }
        }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch {
            repository.deleteProduct(product.id)
                .onSuccess { _events.tryEmit("${product.name} deleted") }
                .onFailure { err -> _events.tryEmit(err.message ?: "Failed to delete product") }
        }
    }

    fun verifyGcashPayment(order: Order, approved: Boolean, note: String = "") {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val result = repository.verifyGcashPayment(order, approved, note)
            _isBusy.value = false
            result.onSuccess {
                _events.tryEmit(if (approved) "GCash payment verified" else "GCash payment rejected")
            }.onFailure { err ->
                _events.tryEmit(err.message ?: "Failed to update payment status")
            }
        }
    }

    fun updateOrderStatus(order: Order, newStatus: OrderStatus, reasonOrNote: String = "") {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val result = repository.updateOrderStatus(order, newStatus, reasonOrNote)
            _isBusy.value = false
            result.onSuccess {
                _events.tryEmit("Order ${order.orderNumber} marked ${newStatus.label}")
            }.onFailure { err ->
                _events.tryEmit(err.message ?: "Failed to update order status")
            }
        }
    }

    fun saveAppSettings(settings: AppSettings) {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val result = repository.saveAppSettings(settings)
            _isBusy.value = false
            result.onSuccess { _events.tryEmit("Store settings saved") }
                .onFailure { err -> _events.tryEmit(err.message ?: "Failed to save settings") }
        }
    }

    fun seedStarterCatalog() {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val result = repository.seedStarterCatalog()
            _isBusy.value = false
            result.onSuccess { _events.tryEmit("Starter categories and catalog items added") }
                .onFailure { err -> _events.tryEmit(err.message ?: "Failed to seed catalog") }
        }
    }

    fun grantAdmin(uid: String, email: String, displayName: String) {
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            val result = repository.grantAdminByUid(uid, email, displayName)
            _isBusy.value = false
            result.onSuccess { _events.tryEmit("Administrator access granted") }
                .onFailure { err -> _events.tryEmit(err.message ?: "Failed to add administrator") }
        }
    }

    private companion object {
        const val TAG = "AdminVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
