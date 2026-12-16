package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StoreCategory(val displayName: String, val slug: String) {
    CLOTHING("Clothing", "clothing"),
    SHOES("Shoes", "shoes"),
    GADGETS("Gadgets", "gadgets"),
    ELECTRONICS("Electronics", "electronics"),
    BEAUTY_PRODUCTS("Beauty Products", "beauty-products"),
    HOME_AND_LIVING("Home and Living", "home-and-living"),
    ACCESSORIES("Accessories", "accessories"),
    GENERAL_MERCHANDISE("General Merchandise", "general-merchandise");

    companion object {
        val allNames: List<String> = entries.map { it.displayName }

        fun fromRaw(raw: String?): StoreCategory {
            return entries.firstOrNull {
                it.displayName.equals(raw, ignoreCase = true) ||
                    it.name.equals(raw, ignoreCase = true) ||
                    it.slug.equals(raw, ignoreCase = true)
            } ?: GENERAL_MERCHANDISE
        }
    }
}

enum class OrderStatus(val label: String) {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    PREPARING("Preparing"),
    SHIPPED("Shipped"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): OrderStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
        }
    }
}

enum class PaymentMethod(val label: String) {
    GCASH("GCash"),
    COD("Cash on Delivery (COD)");

    companion object {
        fun fromRaw(raw: String?): PaymentMethod {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: COD
        }
    }
}

enum class PaymentStatus(val label: String) {
    PENDING_VERIFICATION("Pending Verification"),
    VERIFIED("Verified"),
    REJECTED("Rejected"),
    UNPAID("Pay on Delivery"),
    PAID("Paid");

    companion object {
        fun fromRaw(raw: String?): PaymentStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNPAID
        }
    }
}

@Keep
@IgnoreExtraProperties
data class DeliveryAddress(
    val fullName: String = "",
    val contactNumber: String = "",
    val houseNumber: String = "",
    val streetName: String = "",
    val purokSitio: String = "",
    val barangay: String = "",
    val cityMunicipality: String = "",
    val province: String = "",
    val zipCode: String = "",
    val fullAddress: String = "",
    val deliveryInstructions: String = ""
) {
    fun formattedSingleLine(): String {
        if (fullAddress.isNotBlank()) return fullAddress
        return buildAddressString()
    }

    fun buildAddressString(): String {
        val parts = listOf(
            houseNumber.trim(),
            streetName.trim(),
            purokSitio.trim(),
            "Brgy. ${barangay.trim()}",
            cityMunicipality.trim(),
            province.trim(),
            zipCode.trim()
        ).filter { it.isNotBlank() && it != "Brgy." }
        return parts.joinToString(", ")
    }

    fun toFirestoreMap(): Map<String, Any> {
        val computedFull = buildAddressString().take(500)
        val map = mutableMapOf<String, Any>(
            "fullName" to fullName.trim().take(100),
            "contactNumber" to contactNumber.trim().take(20),
            "houseNumber" to houseNumber.trim().take(80),
            "streetName" to streetName.trim().take(120),
            "purokSitio" to purokSitio.trim().take(120),
            "barangay" to barangay.trim().take(100),
            "cityMunicipality" to cityMunicipality.trim().take(100),
            "province" to province.trim().take(100),
            "zipCode" to zipCode.trim().take(4),
            "fullAddress" to computedFull
        )
        val instructions = deliveryInstructions.trim().take(300)
        if (instructions.isNotEmpty()) {
            map["deliveryInstructions"] = instructions
        }
        return map
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val role: String = "customer",
    val savedAddress: DeliveryAddress? = null,
    val fcmToken: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminUser(
    @DocumentId val id: String = "",
    val adminId: String = "",
    val email: String = "",
    val displayName: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CategoryItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val slug: String = "",
    val iconName: String? = null,
    val sortOrder: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val price: Double = 0.0,
    val stock: Long = 0L,
    val category: String = StoreCategory.GENERAL_MERCHANDISE.displayName,
    val images: List<String> = emptyList(),
    val published: Boolean = true,
    val featured: Boolean = false,
    val newArrival: Boolean = false,
    val bestSeller: Boolean = false,
    val soldCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val primaryImage: String
        get() = images.firstOrNull().orEmpty()

    val inStock: Boolean
        get() = stock > 0L
}

@Keep
@IgnoreExtraProperties
data class CartItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val productId: String = "",
    val productName: String = "",
    val productImage: String? = null,
    val unitPrice: Double = 0.0,
    val quantity: Long = 1L,
    val maxStock: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val lineSubtotal: Double
        get() = unitPrice * quantity
}

@Keep
@IgnoreExtraProperties
data class OrderLineItem(
    val productId: String = "",
    val productName: String = "",
    val productImage: String = "",
    val unitPrice: Double = 0.0,
    val quantity: Long = 1L,
    val subtotal: Double = 0.0
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "productId" to productId,
        "productName" to productName,
        "productImage" to productImage,
        "unitPrice" to unitPrice,
        "quantity" to quantity,
        "subtotal" to subtotal
    )
}

@Keep
@IgnoreExtraProperties
data class Order(
    @DocumentId val id: String = "",
    val orderNumber: String = "",
    val userId: String = "",
    val customerName: String = "",
    val customerEmail: String = "",
    val contactNumber: String = "",
    val deliveryAddress: DeliveryAddress = DeliveryAddress(),
    val items: List<OrderLineItem> = emptyList(),
    val subtotalAmount: Double = 0.0,
    val shippingFee: Double = 0.0,
    val totalAmount: Double = 0.0,
    val paymentMethod: String = PaymentMethod.COD.name,
    val paymentStatus: String = PaymentStatus.UNPAID.name,
    val paymentVerified: Boolean = false,
    val paymentReferenceNumber: String? = null,
    val paymentProofImage: String? = null,
    val orderStatus: String = OrderStatus.PENDING.name,
    val cancellationReason: String? = null,
    val verifiedByAdminUid: String? = null,
    val verifiedByAdminEmail: String? = null,
    @ServerTimestamp val statusUpdatedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedOrderStatus: OrderStatus
        get() = OrderStatus.fromRaw(orderStatus)

    val parsedPaymentMethod: PaymentMethod
        get() = PaymentMethod.fromRaw(paymentMethod)

    val parsedPaymentStatus: PaymentStatus
        get() = PaymentStatus.fromRaw(paymentStatus)
}

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val userId: String = "",
    val customerName: String = "",
    val paymentMethod: String = PaymentMethod.COD.name,
    val amount: Double = 0.0,
    val referenceNumber: String? = null,
    val proofImage: String? = null,
    val status: String = PaymentStatus.UNPAID.name,
    val verifiedByAdminUid: String? = null,
    val verifiedByAdminEmail: String? = null,
    val verifiedAt: Timestamp? = null,
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderStatusHistory(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val userId: String = "",
    val status: String = "",
    val paymentStatus: String? = null,
    val note: String = "",
    val updatedByUid: String = "",
    val updatedByEmail: String = "",
    val updatedByRole: String = "customer",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppSettings(
    @DocumentId val id: String = "store_config",
    val gcashNumber: String = "09171234567",
    val gcashAccountName: String = "MINE'S MK WATCH SHOP",
    val gcashInstructions: String = "Send the exact total amount via GCash Express Send to the official MINE'S MK WATCH SHOP number above, then enter your 13-digit GCash Reference Number and upload a screenshot of your receipt.",
    val shippingFee: Double = 85.0,
    val freeShippingMinimum: Double = 1500.0,
    val storeNotice: String? = "Free nationwide shipping on orders ₱1,500 and above!",
    val updatedByUid: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomerNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "ORDER_UPDATE",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)
