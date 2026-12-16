package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.model.AdminUser
import com.example.model.AppSettings
import com.example.model.CartItem
import com.example.model.CategoryItem
import com.example.model.CustomerNotification
import com.example.model.DeliveryAddress
import com.example.model.Order
import com.example.model.OrderLineItem
import com.example.model.OrderStatus
import com.example.model.OrderStatusHistory
import com.example.model.PaymentMethod
import com.example.model.PaymentRecord
import com.example.model.PaymentStatus
import com.example.model.Product
import com.example.model.StoreCategory
import com.example.model.UserProfile
import com.example.util.PhilippineAddressValidator
import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface AdminVerificationResult {
    data object Authorized : AdminVerificationResult
    data object Denied : AdminVerificationResult
    data class InfrastructureError(val message: String, val code: String? = null) : AdminVerificationResult
}

class StoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        context.applicationContext.getString(R.string.firestore_database_id).trim().let { dbId ->
            if (dbId.isNotEmpty() && !dbId.equals("(default)", ignoreCase = true)) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        }
    )

    companion object {
        private const val STORE_CONFIG_ID = "store_config"
        const val OFFICIAL_ADMIN_EMAIL = "casinoplusincphilippines@gmail.com"
    }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    // --- USER PROFILE & ADDRESS ---

    suspend fun ensureUserProfile(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/${user.uid}"
        return try {
            val docRef = db.collection("users").document(user.uid)
            val snap = docRef.get().await()
            val fullName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "Valued Shopper"
            val email = user.email?.takeIf { it.isNotBlank() } ?: "${user.uid}@mkshop.local"
            val photoUrl = user.photoUrl?.toString()?.take(1000)

            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to user.uid,
                    "fullName" to fullName.take(100),
                    "email" to email.take(150),
                    "role" to "customer",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!photoUrl.isNullOrBlank()) {
                    payload["photoUrl"] = photoUrl
                }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "fullName" to (snap.getString("fullName")?.takeIf { it.isNotBlank() } ?: fullName).take(100),
                    "email" to email.take(150),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!photoUrl.isNullOrBlank()) {
                    updates["photoUrl"] = photoUrl
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveDeliveryAddress(userId: String, address: DeliveryAddress): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cannot update another user's address" }
            db.collection("users").document(uid).update(
                mapOf(
                    "fullName" to address.fullName.trim().take(100),
                    "savedAddress" to address.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- ADMIN ROLE VERIFICATION ---

    suspend fun verifyIsAdmin(logDenied: Boolean = true): Boolean =
        verifyAdminAccess(logDenied) == AdminVerificationResult.Authorized

    suspend fun verifyAdminAccess(logDenied: Boolean = true): AdminVerificationResult {
        val user = auth.currentUser ?: return AdminVerificationResult.Denied
        val initialEmail = user.email?.trim().orEmpty()
        if (!initialEmail.equals(OFFICIAL_ADMIN_EMAIL, ignoreCase = true)) {
            if (logDenied) {
                Log.w("StoreRepository", "Admin access denied: signed-in email does not match official administrator.")
            }
            return AdminVerificationResult.Denied
        }

        val docPath = "admins/${user.uid}"
        return try {
            // Only force a remote token refresh if emailVerified is not yet true;
            // otherwise use the active session token so we do not trigger an immediate
            // Firestore gRPC credential invalidation right before reading admins/{uid}.
            if (!user.isEmailVerified) {
                user.reload().await()
                user.getIdToken(true).await()
            } else {
                user.getIdToken(false).await()
            }

            val email = user.email?.trim().orEmpty()
            val isOfficialVerifiedAdmin = user.isEmailVerified &&
                email.equals(OFFICIAL_ADMIN_EMAIL, ignoreCase = true)
            if (!isOfficialVerifiedAdmin) {
                return AdminVerificationResult.Denied
            }

            runCatching { db.enableNetwork().await() }

            val adminDocRef = db.collection("admins").document(user.uid)
            val ownAdminDoc = fetchServerAdminDocument(
                adminDocRef = adminDocRef,
                refreshTokenAndRetryOnPermissionError = {
                    user.getIdToken(true).await()
                }
            )

            if (!ownAdminDoc.exists()) {
                try {
                    val displayName = user.displayName?.takeIf { it.isNotBlank() }
                        ?: OFFICIAL_ADMIN_EMAIL.substringBefore("@")
                    adminDocRef.set(
                        mapOf(
                            "adminId" to user.uid,
                            "email" to OFFICIAL_ADMIN_EMAIL,
                            "displayName" to displayName.take(100),
                            "active" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Non-fatal audit record sync; server rules already verified admin access
                }
            }
            AdminVerificationResult.Authorized
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = classifyAdminException(e)
            if (logDenied || classified is AdminVerificationResult.InfrastructureError) {
                handleFirestoreError(e, OperationType.GET, docPath)
            }
            classified
        }
    }

    private suspend fun fetchServerAdminDocument(
        adminDocRef: DocumentReference,
        refreshTokenAndRetryOnPermissionError: suspend () -> Unit
    ): DocumentSnapshot {
        val retryDelaysMs = longArrayOf(0L, 400L, 1000L)
        var lastTransientError: Throwable? = null
        var refreshedPermissionOnce = false

        for (waitMs in retryDelaysMs) {
            if (waitMs > 0L) delay(waitMs)
            try {
                return adminDocRef.get(Source.SERVER).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val firestoreErr = unwrapFirestoreException(e)
                when (firestoreErr?.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED,
                    FirebaseFirestoreException.Code.UNAUTHENTICATED -> {
                        if (!refreshedPermissionOnce) {
                            refreshedPermissionOnce = true
                            refreshTokenAndRetryOnPermissionError()
                            delay(250L)
                            try {
                                return adminDocRef.get(Source.SERVER).await()
                            } catch (retryErr: CancellationException) {
                                throw retryErr
                            } catch (retryErr: Exception) {
                                val retryFsErr = unwrapFirestoreException(retryErr)
                                if (retryFsErr?.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                                    retryFsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                                    isNetworkError(retryErr)
                                ) {
                                    lastTransientError = retryErr
                                    continue
                                }
                                throw retryErr
                            }
                        }
                        throw e
                    }
                    FirebaseFirestoreException.Code.UNAVAILABLE,
                    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> {
                        lastTransientError = e
                    }
                    else -> {
                        if (isNetworkError(e)) {
                            lastTransientError = e
                        } else {
                            throw e
                        }
                    }
                }
            }
        }

        // Fallback: use Firestore Watch stream (which manages cold gRPC channel startup
        // and Play Services TLS setup automatically) and accept ONLY a server-confirmed snapshot.
        val watchSnap = withTimeoutOrNull(6000L) {
            adminDocRef.snapshots(MetadataChanges.INCLUDE)
                .first { !it.metadata.isFromCache }
        }
        if (watchSnap != null) {
            return watchSnap
        }

        throw lastTransientError ?: FirebaseFirestoreException(
            "Timed out waiting for Firestore server confirmation.",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
    }

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun isNetworkError(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any { it is FirebaseNetworkException }

    internal fun classifyAdminException(error: Throwable): AdminVerificationResult {
        val root = generateSequence(error) { it.cause }.lastOrNull { it !is CancellationException } ?: error
        val firestoreErr = unwrapFirestoreException(error)

        if (firestoreErr != null) {
            return when (firestoreErr.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> AdminVerificationResult.Denied

                FirebaseFirestoreException.Code.NOT_FOUND -> AdminVerificationResult.InfrastructureError(
                    message = "Firestore database not found for project mine-s-mk-watch-shop. Ensure the (default) Firestore database is created and firestore.rules are deployed.",
                    code = firestoreErr.code.name
                )

                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> {
                    val detail = firestoreErr.message?.trim()?.takeIf { it.isNotEmpty() }
                    val detailSuffix = if (detail != null) " [$detail]" else ""
                    AdminVerificationResult.InfrastructureError(
                        message = "Unable to reach Firestore to verify administrator access (${firestoreErr.code.name})$detailSuffix. Check your internet connection and retry.",
                        code = firestoreErr.code.name
                    )
                }

                else -> AdminVerificationResult.InfrastructureError(
                    message = firestoreErr.localizedMessage
                        ?: "Firestore error while verifying administrator access (${firestoreErr.code.name}).",
                    code = firestoreErr.code.name
                )
            }
        }

        if (isNetworkError(error)) {
            return AdminVerificationResult.InfrastructureError(
                message = "Network error while verifying administrator access. Check your internet connection and retry.",
                code = "NETWORK_ERROR"
            )
        }

        return AdminVerificationResult.InfrastructureError(
            message = root.localizedMessage ?: "Unable to verify administrator access right now.",
            code = root::class.java.simpleName
        )
    }

    // --- APP SETTINGS & CATEGORIES ---

    fun observeAppSettings(): Flow<AppSettings> = flow {
        val path = "app_settings/$STORE_CONFIG_ID"
        emitAll(
            db.collection("app_settings").document(STORE_CONFIG_ID)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AppSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?: AppSettings()
                    } else {
                        AppSettings()
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveAppSettings(settings: AppSettings): Result<Unit> {
        val path = "app_settings/$STORE_CONFIG_ID"
        return try {
            val uid = requireUserId()
            val payload = mutableMapOf<String, Any>(
                "gcashNumber" to settings.gcashNumber.trim(),
                "gcashAccountName" to settings.gcashAccountName.trim(),
                "gcashInstructions" to settings.gcashInstructions.trim(),
                "shippingFee" to settings.shippingFee.coerceAtLeast(0.0),
                "freeShippingMinimum" to settings.freeShippingMinimum.coerceAtLeast(0.0),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val notice = settings.storeNotice?.trim()
            if (!notice.isNullOrEmpty()) {
                payload["storeNotice"] = notice.take(300)
            }
            db.collection("app_settings").document(STORE_CONFIG_ID)
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeCategories(): Flow<List<CategoryItem>> = flow {
        val path = "categories"
        emitAll(
            db.collection("categories")
                .snapshots()
                .map { snap ->
                    val list = snap.toObjects(CategoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.active }
                        .sortedBy { it.sortOrder }
                    if (list.isNotEmpty()) {
                        list
                    } else {
                        StoreCategory.entries.mapIndexed { idx, cat ->
                            CategoryItem(
                                id = cat.slug,
                                name = cat.displayName,
                                slug = cat.slug,
                                sortOrder = idx.toLong(),
                                active = true
                            )
                        }
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // --- PRODUCTS (CUSTOMER + ADMIN) ---

    fun observePublishedProducts(): Flow<List<Product>> = flow {
        val path = "products"
        emitAll(
            db.collection("products")
                .whereEqualTo("published", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllProductsForAdmin(): Flow<List<Product>> = flow {
        val path = "products"
        emitAll(
            db.collection("products")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveProduct(product: Product): Result<String> {
        val isCreate = product.id.isBlank()
        val docRef = if (isCreate) {
            db.collection("products").document()
        } else {
            db.collection("products").document(product.id)
        }
        return try {
            requireUserId()
            require(product.name.trim().length >= 2) { "Product name must be at least 2 characters" }
            require(product.description.trim().isNotEmpty()) { "Product description is required" }
            require(product.price > 0.0) { "Price must be greater than zero" }
            require(product.stock >= 0L) { "Stock cannot be negative" }

            val sanitizedImages = product.images
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.length <= 250_000 }
                .take(8)

            if (isCreate) {
                val payload = mapOf(
                    "name" to product.name.trim().take(150),
                    "description" to product.description.trim().take(2000),
                    "price" to product.price,
                    "stock" to product.stock.coerceAtLeast(0L),
                    "category" to product.category.trim().take(60),
                    "images" to sanitizedImages,
                    "published" to product.published,
                    "featured" to product.featured,
                    "newArrival" to product.newArrival,
                    "bestSeller" to product.bestSeller,
                    "soldCount" to product.soldCount.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "name" to product.name.trim().take(150),
                    "description" to product.description.trim().take(2000),
                    "price" to product.price,
                    "stock" to product.stock.coerceAtLeast(0L),
                    "category" to product.category.trim().take(60),
                    "images" to sanitizedImages,
                    "published" to product.published,
                    "featured" to product.featured,
                    "newArrival" to product.newArrival,
                    "bestSeller" to product.bestSeller,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleProductPublished(productId: String, published: Boolean): Result<Unit> {
        val path = "products/$productId"
        return try {
            requireUserId()
            require(productId.isNotBlank())
            db.collection("products").document(productId).update(
                mapOf(
                    "published" to published,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(productId: String): Result<Unit> {
        val path = "products/$productId"
        return try {
            requireUserId()
            require(productId.isNotBlank())
            db.collection("products").document(productId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun seedStarterCatalog(): Result<Unit> {
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            StoreCategory.entries.forEachIndexed { idx, cat ->
                val catRef = db.collection("categories").document(cat.slug)
                batch.set(
                    catRef,
                    mapOf(
                        "name" to cat.displayName,
                        "slug" to cat.slug,
                        "iconName" to cat.slug,
                        "sortOrder" to idx.toLong(),
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            val existingSettings = db.collection("app_settings").document(STORE_CONFIG_ID).get().await()
            if (!existingSettings.exists()) {
                val defaults = AppSettings()
                batch.set(
                    db.collection("app_settings").document(STORE_CONFIG_ID),
                    mapOf(
                        "gcashNumber" to defaults.gcashNumber,
                        "gcashAccountName" to defaults.gcashAccountName,
                        "gcashInstructions" to defaults.gcashInstructions,
                        "shippingFee" to defaults.shippingFee,
                        "freeShippingMinimum" to defaults.freeShippingMinimum,
                        "storeNotice" to (defaults.storeNotice ?: ""),
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val starterProducts = listOf(
                Product(
                    name = "Emerald Linen Relaxed Shirt",
                    description = "Breathable tropical-weight cotton-linen blend button-down tailored for Philippine weather. Soft matte finish with reinforced collar.",
                    price = 899.0,
                    stock = 32,
                    category = StoreCategory.CLOTHING.displayName,
                    images = listOf("https://images.unsplash.com/photo-1596755094514-f87e34085b2c?w=800&q=80"),
                    published = true,
                    featured = true,
                    newArrival = true,
                    bestSeller = false,
                    soldCount = 14
                ),
                Product(
                    name = "CloudStride Everyday Sneakers",
                    description = "Lightweight cushioned walking sneakers with breathable knit upper and high-traction rubber outsole for all-day comfort.",
                    price = 2190.0,
                    stock = 18,
                    category = StoreCategory.SHOES.displayName,
                    images = listOf("https://images.unsplash.com/photo-1549298916-b41d501d3772?w=800&q=80"),
                    published = true,
                    featured = true,
                    newArrival = false,
                    bestSeller = true,
                    soldCount = 46
                ),
                Product(
                    name = "Pulse ANC Wireless Earbuds",
                    description = "Active noise-cancelling Bluetooth 5.3 earbuds with 36-hour charging case, crystal-clear call mics, and IPX5 sweat resistance.",
                    price = 1799.0,
                    stock = 25,
                    category = StoreCategory.GADGETS.displayName,
                    images = listOf("https://images.unsplash.com/photo-1590658268037-6bf12165a8df?w=800&q=80"),
                    published = true,
                    featured = true,
                    newArrival = true,
                    bestSeller = true,
                    soldCount = 63
                ),
                Product(
                    name = "StudioPro Wireless Over-Ear Headphones",
                    description = "Rich studio-grade acoustic drivers with memory foam earcups and USB-C fast charging.",
                    price = 3450.0,
                    stock = 12,
                    category = StoreCategory.ELECTRONICS.displayName,
                    images = listOf("https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=800&q=80"),
                    published = true,
                    featured = false,
                    newArrival = true,
                    bestSeller = true,
                    soldCount = 29
                ),
                Product(
                    name = "Botanical Glow Vitamin C Serum",
                    description = "Gentle brightening facial serum formulated with stabilized Vitamin C, niacinamide, and green tea extract for daily radiance.",
                    price = 649.0,
                    stock = 45,
                    category = StoreCategory.BEAUTY_PRODUCTS.displayName,
                    images = listOf("https://images.unsplash.com/photo-1620916566398-39f1143ab7be?w=800&q=80"),
                    published = true,
                    featured = true,
                    newArrival = false,
                    bestSeller = true,
                    soldCount = 81
                ),
                Product(
                    name = "Nordic Ceramic Diffuser & Lamp",
                    description = "Warm ambient ultrasonic aroma diffuser crafted in matte ceramic for serene bedrooms and workspaces.",
                    price = 1250.0,
                    stock = 20,
                    category = StoreCategory.HOME_AND_LIVING.displayName,
                    images = listOf("https://images.unsplash.com/photo-1513519245088-0e12902e5a38?w=800&q=80"),
                    published = true,
                    featured = false,
                    newArrival = true,
                    bestSeller = false,
                    soldCount = 11
                ),
                Product(
                    name = "Classic Tortoise Polarized Sunglasses",
                    description = "UV400 polarized lenses housed in lightweight acetate frames with protective vegan leather case.",
                    price = 790.0,
                    stock = 28,
                    category = StoreCategory.ACCESSORIES.displayName,
                    images = listOf("https://images.unsplash.com/photo-1511499767150-a48a237f0083?w=800&q=80"),
                    published = true,
                    featured = false,
                    newArrival = false,
                    bestSeller = true,
                    soldCount = 37
                ),
                Product(
                    name = "Insulated Vacuum Flask 750ml",
                    description = "Double-wall 304 stainless steel tumbler keeping drinks icy cold for 24 hours or piping hot for 12 hours.",
                    price = 540.0,
                    stock = 50,
                    category = StoreCategory.GENERAL_MERCHANDISE.displayName,
                    images = listOf("https://images.unsplash.com/photo-1602143407151-7111542de6e8?w=800&q=80"),
                    published = true,
                    featured = false,
                    newArrival = true,
                    bestSeller = false,
                    soldCount = 22
                )
            )

            starterProducts.forEach { p ->
                val ref = db.collection("products").document()
                batch.set(
                    ref,
                    mapOf(
                        "name" to p.name,
                        "description" to p.description,
                        "price" to p.price,
                        "stock" to p.stock,
                        "category" to p.category,
                        "images" to p.images,
                        "published" to p.published,
                        "featured" to p.featured,
                        "newArrival" to p.newArrival,
                        "bestSeller" to p.bestSeller,
                        "soldCount" to p.soldCount,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "products")
            Result.failure(e)
        }
    }

    // --- SHOPPING CART ---

    fun observeCart(userId: String): Flow<List<CartItem>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "carts/$userId/items"
        emitAll(
            db.collection("carts").document(userId).collection("items")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CartItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addToCart(product: Product, quantityToAdd: Long): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Please sign in first"))
        val path = "carts/$uid/items/${product.id}"
        return try {
            require(product.id.isNotBlank()) { "Invalid product" }
            require(product.published) { "This product is currently unavailable" }
            require(product.stock > 0L) { "This product is out of stock" }
            require(quantityToAdd >= 1L) { "Quantity must be at least 1" }

            val cartDocRef = db.collection("carts").document(uid)
                .collection("items").document(product.id)
            val existing = cartDocRef.get().await()
            val currentQty = existing.getLong("quantity") ?: 0L
            val desiredQty = currentQty + quantityToAdd
            if (desiredQty > product.stock) {
                return Result.failure(
                    IllegalStateException("Only ${product.stock} unit(s) available in stock")
                )
            }

            if (!existing.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "productId" to product.id,
                    "productName" to product.name.take(150),
                    "unitPrice" to product.price,
                    "quantity" to desiredQty.coerceAtMost(999L),
                    "maxStock" to product.stock,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val img = product.primaryImage.takeIf { it.isNotBlank() && it.length <= 250_000 }
                if (img != null) {
                    payload["productImage"] = img
                }
                cartDocRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "productName" to product.name.take(150),
                    "unitPrice" to product.price,
                    "quantity" to desiredQty.coerceAtMost(999L),
                    "maxStock" to product.stock,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val img = product.primaryImage.takeIf { it.isNotBlank() && it.length <= 250_000 }
                if (img != null) {
                    updates["productImage"] = img
                }
                cartDocRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCartQuantity(productId: String, newQuantity: Long, availableStock: Long): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Please sign in first"))
        val path = "carts/$uid/items/$productId"
        return try {
            val docRef = db.collection("carts").document(uid).collection("items").document(productId)
            if (newQuantity <= 0L) {
                docRef.delete().await()
                return Result.success(Unit)
            }
            if (newQuantity > availableStock) {
                return Result.failure(IllegalStateException("Only $availableStock item(s) available in stock"))
            }
            docRef.update(
                mapOf(
                    "quantity" to newQuantity.coerceAtMost(999L),
                    "maxStock" to availableStock,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFromCart(productId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Please sign in first"))
        val path = "carts/$uid/items/$productId"
        return try {
            db.collection("carts").document(uid).collection("items").document(productId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- SECURE TRANSACTIONAL ORDER PLACEMENT ---

    suspend fun placeOrderTransaction(
        orderId: String,
        itemsToBuy: List<CartItem>,
        address: DeliveryAddress,
        paymentMethod: PaymentMethod,
        gcashReferenceNumber: String?,
        gcashProofImage: String?,
        shippingFee: Double,
        saveAddressForFuture: Boolean,
        clearCartItems: Boolean
    ): Result<String> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Please sign in before placing an order"))
        val uid = user.uid
        val orderRef = db.collection("orders").document(orderId)

        return try {
            require(orderId.isNotBlank()) { "Invalid order ID" }
            require(itemsToBuy.isNotEmpty()) { "Your checkout bag is empty" }
            val groupedItems = itemsToBuy
                .groupBy { it.productId }
                .map { (_, group) ->
                    val first = group.first()
                    first.copy(quantity = group.sumOf { it.quantity })
                }
            require(groupedItems.size <= 50) { "You can checkout up to 50 different items per order" }
            require(groupedItems.all { it.productId.isNotBlank() && it.quantity > 0L }) {
                "Invalid product or quantity in checkout items"
            }

            val normalizedAddress = address.copy(
                contactNumber = PhilippineAddressValidator.normalizePhilippineMobile(address.contactNumber)
            )
            val addrValidation = PhilippineAddressValidator.validate(normalizedAddress)
            require(addrValidation.isValid) {
                addrValidation.firstErrorMessage ?: "Please complete all required Philippine delivery fields."
            }

            if (paymentMethod == PaymentMethod.GCASH) {
                require(!gcashReferenceNumber.isNullOrBlank()) { "GCash reference number is required" }
                require(!gcashProofImage.isNullOrBlank()) { "GCash payment proof screenshot is required" }
            }

            val safeShippingFee = shippingFee.coerceAtLeast(0.0)
            val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            val suffix = UUID.randomUUID().toString().take(5).uppercase(Locale.US)
            val orderNumber = "MK-$dateStamp-$suffix"
            val customerEmail = user.email?.trim()?.takeIf { it.length >= 3 } ?: "$uid@mkshop.local"

            db.runTransaction { transaction ->
                // 1. Read ALL product docs (and optional user profile) BEFORE any writes.
                // Note: Do NOT read orders/{orderId} prior to creating it — firestore.rules allows
                // order gets only on existing docs owned by the user, while set() on an existing
                // orderId is already blocked by orders allow update rules to prevent duplicates.
                val productSnaps = groupedItems.map { item ->
                    val prodRef = db.collection("products").document(item.productId)
                    item to transaction.get(prodRef)
                }
                val userRef = db.collection("users").document(uid)
                val userSnap = if (saveAddressForFuture) transaction.get(userRef) else null

                val verifiedLines = mutableListOf<OrderLineItem>()
                var computedSubtotal = 0.0

                for ((item, snap) in productSnaps) {
                    if (!snap.exists()) {
                        throw IllegalStateException("${item.productName} is no longer available.")
                    }
                    val published = snap.getBoolean("published") ?: false
                    if (!published) {
                        throw IllegalStateException("${item.productName} is no longer published.")
                    }
                    val currentStock = (snap.get("stock") as? Number)?.toLong() ?: 0L
                    val currentSold = (snap.get("soldCount") as? Number)?.toLong() ?: 0L
                    val livePrice = (snap.get("price") as? Number)?.toDouble() ?: item.unitPrice
                    val liveName = snap.getString("name") ?: item.productName
                    val liveImages = (snap.get("images") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    val liveImage = liveImages.firstOrNull() ?: item.productImage.orEmpty()

                    if (item.quantity <= 0L) {
                        throw IllegalStateException("Invalid quantity for $liveName.")
                    }
                    if (currentStock < item.quantity) {
                        throw IllegalStateException(
                            if (currentStock <= 0L) "$liveName is out of stock."
                            else "Insufficient stock for $liveName (only $currentStock left)."
                        )
                    }
                    if (livePrice <= 0.0) {
                        throw IllegalStateException("Invalid price for $liveName.")
                    }

                    val lineSubtotal = livePrice * item.quantity
                    computedSubtotal += lineSubtotal
                    verifiedLines.add(
                        OrderLineItem(
                            productId = item.productId,
                            productName = liveName,
                            productImage = liveImage,
                            unitPrice = livePrice,
                            quantity = item.quantity,
                            subtotal = lineSubtotal
                        )
                    )

                    // Update stock & sold count atomically
                    val newStock = currentStock - item.quantity
                    val newSoldCount = currentSold + item.quantity
                    transaction.update(
                        snap.reference,
                        mapOf(
                            "stock" to newStock,
                            "soldCount" to newSoldCount,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val finalTotal = computedSubtotal + safeShippingFee
                if (computedSubtotal <= 0.0 || finalTotal <= 0.0) {
                    throw IllegalStateException("Order total must be greater than zero.")
                }

                val initialPaymentStatus = if (paymentMethod == PaymentMethod.GCASH) {
                    PaymentStatus.PENDING_VERIFICATION.name
                } else {
                    PaymentStatus.UNPAID.name
                }

                val sanitizedCustomerName = normalizedAddress.fullName.trim().take(100)
                val savedAddressMap = normalizedAddress.toFirestoreMap()

                val orderPayload = mutableMapOf<String, Any>(
                    "orderNumber" to orderNumber,
                    "userId" to uid,
                    "customerName" to sanitizedCustomerName,
                    "customerEmail" to customerEmail.take(150),
                    "contactNumber" to normalizedAddress.contactNumber.trim().take(20),
                    "deliveryAddress" to savedAddressMap,
                    "items" to verifiedLines.map { it.toFirestoreMap() },
                    "subtotalAmount" to computedSubtotal,
                    "shippingFee" to safeShippingFee,
                    "totalAmount" to finalTotal,
                    "paymentMethod" to paymentMethod.name,
                    "paymentStatus" to initialPaymentStatus,
                    "paymentVerified" to false,
                    "orderStatus" to OrderStatus.PENDING.name,
                    "statusUpdatedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (paymentMethod == PaymentMethod.GCASH) {
                    orderPayload["paymentReferenceNumber"] = gcashReferenceNumber!!.trim().take(100)
                    orderPayload["paymentProofImage"] = gcashProofImage!!.take(350_000)
                }
                transaction.set(orderRef, orderPayload)

                // Create payment record
                val paymentRef = db.collection("payment_records").document(orderId)
                val paymentPayload = mutableMapOf<String, Any>(
                    "orderId" to orderId,
                    "orderNumber" to orderNumber,
                    "userId" to uid,
                    "customerName" to sanitizedCustomerName,
                    "paymentMethod" to paymentMethod.name,
                    "amount" to finalTotal,
                    "status" to initialPaymentStatus,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (paymentMethod == PaymentMethod.GCASH) {
                    paymentPayload["referenceNumber"] = gcashReferenceNumber!!.trim().take(100)
                    paymentPayload["proofImage"] = gcashProofImage!!.take(350_000)
                }
                transaction.set(paymentRef, paymentPayload)

                // Create initial order status history entry
                val historyRef = db.collection("order_status_history").document()
                val initialNote = if (paymentMethod == PaymentMethod.GCASH) {
                    "Order placed with GCash payment proof (Pending Verification)."
                } else {
                    "Order placed with Cash on Delivery (COD)."
                }
                transaction.set(
                    historyRef,
                    mapOf(
                        "orderId" to orderId,
                        "orderNumber" to orderNumber,
                        "userId" to uid,
                        "status" to OrderStatus.PENDING.name,
                        "paymentStatus" to initialPaymentStatus,
                        "note" to initialNote,
                        "updatedByUid" to uid,
                        "updatedByEmail" to customerEmail.take(150),
                        "updatedByRole" to "customer",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                // Create initial customer notification
                val notifRef = db.collection("notifications").document()
                transaction.set(
                    notifRef,
                    mapOf(
                        "userId" to uid,
                        "orderId" to orderId,
                        "orderNumber" to orderNumber,
                        "title" to "Order Placed: $orderNumber",
                        "message" to "Thank you! Your order totaling ₱${String.format(Locale.US, "%.2f", finalTotal)} is now Pending.",
                        "type" to "ORDER_PLACED",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                // Clear purchased items from cart
                if (clearCartItems) {
                    groupedItems.forEach { item ->
                        transaction.delete(
                            db.collection("carts").document(uid).collection("items").document(item.productId)
                        )
                    }
                }

                // Optionally save address (create user profile doc safely if not yet created)
                if (saveAddressForFuture && userSnap != null) {
                    if (!userSnap.exists()) {
                        val newUserPayload = mutableMapOf<String, Any>(
                            "userId" to uid,
                            "fullName" to sanitizedCustomerName,
                            "email" to customerEmail.take(150),
                            "role" to "customer",
                            "savedAddress" to savedAddressMap,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        val photoUrl = user.photoUrl?.toString()?.take(1000)
                        if (!photoUrl.isNullOrBlank()) {
                            newUserPayload["photoUrl"] = photoUrl
                        }
                        transaction.set(userRef, newUserPayload)
                    } else if (userSnap.getString("userId") == uid &&
                        userSnap.getString("role") == "customer" &&
                        userSnap.get("createdAt") != null
                    ) {
                        transaction.update(
                            userRef,
                            mapOf(
                                "fullName" to sanitizedCustomerName,
                                "savedAddress" to savedAddressMap,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }.await()

            Result.success(orderNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, orderRef.path)
            Result.failure(formatOrderPlacementException(e))
        }
    }

    internal fun formatOrderPlacementException(error: Throwable): Throwable {
        val firestoreErr = unwrapFirestoreException(error)
        if (firestoreErr != null) {
            val detail = firestoreErr.message?.trim()?.takeIf { it.isNotEmpty() }
            val userMessage = when (firestoreErr.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Firestore permission denied (${firestoreErr.code.name})${if (detail != null) ": $detail" else "."}"
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Your session expired (${firestoreErr.code.name}). Please sign in again before placing your order."
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Unable to reach Firestore to save your order (${firestoreErr.code.name})${if (detail != null) ": $detail" else ". Check your internet connection and retry."}"
                FirebaseFirestoreException.Code.ABORTED ->
                    "Item stock changed while checking out (ABORTED). Please tap Place Order again."
                else ->
                    "Firestore error while saving order (${firestoreErr.code.name})${if (detail != null) ": $detail" else "."}"
            }
            return FirebaseFirestoreException(userMessage, firestoreErr.code, error)
        }
        if (isNetworkError(error)) {
            return IllegalStateException(
                "Network error while saving your order. Check your internet connection and try again.",
                error
            )
        }
        return error
    }

    // --- CUSTOMER ORDERS & NOTIFICATIONS ---

    fun observeCustomerOrders(userId: String): Flow<List<Order>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "orders"
        emitAll(
            db.collection("orders")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCustomerOrderHistory(userId: String): Flow<List<OrderStatusHistory>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "order_status_history"
        emitAll(
            db.collection("order_status_history")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(OrderStatusHistory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeNotifications(userId: String): Flow<List<CustomerNotification>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "notifications"
        emitAll(
            db.collection("notifications")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CustomerNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        val path = "notifications/$notificationId"
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId)
                .update("read", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- ADMIN OBSERVATION STREAMS ---

    fun observeAllOrdersForAdmin(): Flow<List<Order>> = flow {
        val path = "orders"
        emitAll(
            db.collection("orders")
                .snapshots()
                .map { snap ->
                    snap.toObjects(Order::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllOrderHistoryForAdmin(): Flow<List<OrderStatusHistory>> = flow {
        val path = "order_status_history"
        emitAll(
            db.collection("order_status_history")
                .snapshots()
                .map { snap ->
                    snap.toObjects(OrderStatusHistory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllCustomersForAdmin(): Flow<List<UserProfile>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAllAdmins(): Flow<List<AdminUser>> = flow {
        val path = "admins"
        emitAll(
            db.collection("admins")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdminUser::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.email }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // --- ADMIN ORDER & PAYMENT ACTIONS ---

    suspend fun verifyGcashPayment(order: Order, approved: Boolean, note: String = ""): Result<Unit> {
        val adminUser = auth.currentUser ?: return Result.failure(IllegalStateException("Admin must be signed in"))
        val adminEmail = adminUser.email ?: adminUser.uid
        val orderRef = db.collection("orders").document(order.id)
        val paymentRef = db.collection("payment_records").document(order.id)

        return try {
            val newPaymentStatus = if (approved) PaymentStatus.VERIFIED.name else PaymentStatus.REJECTED.name
            val nextOrderStatus = if (approved && order.orderStatus == OrderStatus.PENDING.name) {
                OrderStatus.CONFIRMED.name
            } else {
                order.orderStatus
            }
            val historyNote = when {
                approved && note.isNotBlank() -> "GCash payment verified: $note"
                approved -> "GCash payment verified by administrator."
                note.isNotBlank() -> "GCash payment rejected: $note"
                else -> "GCash payment proof rejected by administrator."
            }

            val batch = db.batch()
            batch.update(
                orderRef,
                mapOf(
                    "paymentStatus" to newPaymentStatus,
                    "paymentVerified" to approved,
                    "orderStatus" to nextOrderStatus,
                    "verifiedByAdminUid" to adminUser.uid,
                    "verifiedByAdminEmail" to adminEmail.take(150),
                    "statusUpdatedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                paymentRef,
                mapOf(
                    "status" to newPaymentStatus,
                    "verifiedByAdminUid" to adminUser.uid,
                    "verifiedByAdminEmail" to adminEmail.take(150),
                    "verifiedAt" to FieldValue.serverTimestamp(),
                    "notes" to historyNote.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("order_status_history").document(),
                mapOf(
                    "orderId" to order.id,
                    "orderNumber" to order.orderNumber,
                    "userId" to order.userId,
                    "status" to nextOrderStatus,
                    "paymentStatus" to newPaymentStatus,
                    "note" to historyNote.take(300),
                    "updatedByUid" to adminUser.uid,
                    "updatedByEmail" to adminEmail.take(150),
                    "updatedByRole" to "admin",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("notifications").document(),
                mapOf(
                    "userId" to order.userId,
                    "orderId" to order.id,
                    "orderNumber" to order.orderNumber,
                    "title" to if (approved) "GCash Verified: ${order.orderNumber}" else "Payment Issue: ${order.orderNumber}",
                    "message" to historyNote.take(400),
                    "type" to if (approved) "PAYMENT_VERIFIED" else "PAYMENT_REJECTED",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, orderRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatus(
        order: Order,
        newStatus: OrderStatus,
        reasonOrNote: String = ""
    ): Result<Unit> {
        val adminUser = auth.currentUser ?: return Result.failure(IllegalStateException("Admin must be signed in"))
        val adminEmail = adminUser.email ?: adminUser.uid
        val orderRef = db.collection("orders").document(order.id)
        val paymentRef = db.collection("payment_records").document(order.id)

        return try {
            if (newStatus == OrderStatus.CANCELLED && reasonOrNote.isBlank()) {
                return Result.failure(IllegalArgumentException("Please provide a cancellation reason."))
            }

            val markCodPaid = newStatus == OrderStatus.DELIVERED &&
                order.paymentMethod == PaymentMethod.COD.name
            val finalPaymentStatus = if (markCodPaid) PaymentStatus.PAID.name else order.paymentStatus
            val finalPaymentVerified = if (markCodPaid) true else order.paymentVerified

            val noteText = when (newStatus) {
                OrderStatus.CANCELLED -> "Order cancelled: ${reasonOrNote.trim()}"
                OrderStatus.CONFIRMED -> reasonOrNote.trim().ifBlank { "Order confirmed by MINE'S MK WATCH SHOP." }
                OrderStatus.PREPARING -> reasonOrNote.trim().ifBlank { "Your items are being carefully packed." }
                OrderStatus.SHIPPED -> reasonOrNote.trim().ifBlank { "Order handed over to courier and is on the way." }
                OrderStatus.DELIVERED -> reasonOrNote.trim().ifBlank { "Order successfully delivered." }
                OrderStatus.PENDING -> reasonOrNote.trim().ifBlank { "Order returned to Pending." }
            }

            db.runTransaction { transaction ->
                val orderSnap = transaction.get(orderRef)
                if (!orderSnap.exists()) {
                    throw IllegalStateException("Order no longer exists.")
                }
                val previousStatus = orderSnap.getString("orderStatus") ?: OrderStatus.PENDING.name

                // Read products first if restoring stock on transition into CANCELLED
                val productRestores = if (newStatus == OrderStatus.CANCELLED && previousStatus != OrderStatus.CANCELLED.name) {
                    order.items.mapNotNull { line ->
                        if (line.productId.isBlank()) null
                        else {
                            val prodRef = db.collection("products").document(line.productId)
                            line to transaction.get(prodRef)
                        }
                    }
                } else {
                    emptyList()
                }

                for ((line, prodSnap) in productRestores) {
                    if (prodSnap.exists()) {
                        val currentStock = prodSnap.getLong("stock") ?: 0L
                        val currentSold = prodSnap.getLong("soldCount") ?: 0L
                        transaction.update(
                            prodSnap.reference,
                            mapOf(
                                "stock" to (currentStock + line.quantity),
                                "soldCount" to (currentSold - line.quantity).coerceAtLeast(0L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                val orderUpdates = mutableMapOf<String, Any>(
                    "orderStatus" to newStatus.name,
                    "paymentStatus" to finalPaymentStatus,
                    "paymentVerified" to finalPaymentVerified,
                    "statusUpdatedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (newStatus == OrderStatus.CANCELLED) {
                    orderUpdates["cancellationReason"] = reasonOrNote.trim().take(300)
                }
                if (markCodPaid) {
                    orderUpdates["verifiedByAdminUid"] = adminUser.uid
                    orderUpdates["verifiedByAdminEmail"] = adminEmail.take(150)
                }
                transaction.update(orderRef, orderUpdates)

                if (markCodPaid) {
                    transaction.update(
                        paymentRef,
                        mapOf(
                            "status" to PaymentStatus.PAID.name,
                            "verifiedByAdminUid" to adminUser.uid,
                            "verifiedByAdminEmail" to adminEmail.take(150),
                            "verifiedAt" to FieldValue.serverTimestamp(),
                            "notes" to "Cash on Delivery collected upon delivery.",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                transaction.set(
                    db.collection("order_status_history").document(),
                    mapOf(
                        "orderId" to order.id,
                        "orderNumber" to order.orderNumber,
                        "userId" to order.userId,
                        "status" to newStatus.name,
                        "paymentStatus" to finalPaymentStatus,
                        "note" to noteText.take(300),
                        "updatedByUid" to adminUser.uid,
                        "updatedByEmail" to adminEmail.take(150),
                        "updatedByRole" to "admin",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                val notifTitle = when (newStatus) {
                    OrderStatus.CONFIRMED -> "Order Confirmed: ${order.orderNumber}"
                    OrderStatus.PREPARING -> "Order Preparing: ${order.orderNumber}"
                    OrderStatus.SHIPPED -> "Order Shipped: ${order.orderNumber}"
                    OrderStatus.DELIVERED -> "Order Delivered: ${order.orderNumber}"
                    OrderStatus.CANCELLED -> "Order Cancelled: ${order.orderNumber}"
                    OrderStatus.PENDING -> "Order Update: ${order.orderNumber}"
                }

                transaction.set(
                    db.collection("notifications").document(),
                    mapOf(
                        "userId" to order.userId,
                        "orderId" to order.id,
                        "orderNumber" to order.orderNumber,
                        "title" to notifTitle.take(120),
                        "message" to noteText.take(400),
                        "type" to "ORDER_${newStatus.name}",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, orderRef.path)
            Result.failure(e)
        }
    }
}
