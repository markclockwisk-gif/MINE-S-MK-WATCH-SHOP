package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.StoreRepository
import com.example.model.AppSettings
import com.example.model.CartItem
import com.example.model.DeliveryAddress
import com.example.model.PaymentMethod
import com.example.model.UserProfile
import com.example.ui.screens.CheckoutScreen
import com.example.ui.theme.MKShopTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaceOrderFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private val sampleCartItem = CartItem(
        id = "prod_1",
        userId = "user_1",
        productId = "prod_1",
        productName = "MK Heritage Chronograph",
        unitPrice = 4999.0,
        quantity = 1L,
        maxStock = 5L
    )

    private val validAddress = DeliveryAddress(
        fullName = "Juan Dela Cruz",
        contactNumber = "+639171234567",
        houseNumber = "14A",
        streetName = "Mabini St.",
        purokSitio = "Purok 2",
        barangay = "Poblacion",
        cityMunicipality = "Makati City",
        province = "Metro Manila",
        zipCode = "1210",
        deliveryInstructions = "Near green gate"
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FirebaseApp.getApps(context).toList().forEach { it.delete() }
        val options = FirebaseOptions.fromResource(context)
            ?: FirebaseOptions.Builder()
                .setApplicationId("1:909123965272:android:ae4baf09b50c18a61fd52d")
                .setApiKey("AIzaSyTestKeyForUnitTestsOnly0000000000")
                .setProjectId("mine-s-mk-watch-shop")
                .build()
        FirebaseApp.initializeApp(context, options)
    }

    @Test
    fun deliveryAddressToFirestoreMap_enforcesRuleLengthLimits() {
        val oversized = validAddress.copy(
            houseNumber = "H".repeat(120),
            streetName = "S".repeat(200),
            purokSitio = "P".repeat(200),
            barangay = "B".repeat(150),
            cityMunicipality = "C".repeat(150),
            province = "R".repeat(150),
            deliveryInstructions = "D".repeat(450)
        )
        val map = oversized.toFirestoreMap()
        assertTrue((map["houseNumber"] as String).length <= 80)
        assertTrue((map["streetName"] as String).length <= 120)
        assertTrue((map["purokSitio"] as String).length <= 120)
        assertTrue((map["barangay"] as String).length <= 100)
        assertTrue((map["cityMunicipality"] as String).length <= 100)
        assertTrue((map["province"] as String).length <= 100)
        assertTrue((map["fullAddress"] as String).length <= 500)
        assertTrue((map["deliveryInstructions"] as String).length <= 300)
    }

    @Test
    fun formatOrderPlacementException_surfacesPermissionAndNetworkDetailsClearly() {
        val repo = StoreRepository(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())

        val perm = repo.formatOrderPlacementException(
            FirebaseFirestoreException(
                "Missing or insufficient permissions.",
                FirebaseFirestoreException.Code.PERMISSION_DENIED
            )
        )
        assertTrue(perm is FirebaseFirestoreException)
        assertTrue(perm.message!!.contains("PERMISSION_DENIED"))
        assertTrue(perm.message!!.contains("Missing or insufficient permissions."))

        val unauth = repo.formatOrderPlacementException(
            FirebaseFirestoreException("No token", FirebaseFirestoreException.Code.UNAUTHENTICATED)
        )
        assertTrue(unauth.message!!.contains("UNAUTHENTICATED"))

        val unavail = repo.formatOrderPlacementException(
            FirebaseFirestoreException("Offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        )
        assertTrue(unavail.message!!.contains("UNAVAILABLE"))

        val netErr = repo.formatOrderPlacementException(RuntimeException("Wrap", FirebaseNetworkException("No network")))
        assertTrue(netErr.message!!.contains("Network error"))
    }

    @Test
    fun placeOrderTransaction_whenSignedOut_returnsFailure() = runBlocking {
        val auth = FirebaseAuth.getInstance()
        auth.signOut()
        val repo = StoreRepository(FirebaseFirestore.getInstance(), auth)
        val result = repo.placeOrderTransaction(
            orderId = "test-order-id-1",
            itemsToBuy = listOf(sampleCartItem),
            address = validAddress,
            paymentMethod = PaymentMethod.COD,
            gcashReferenceNumber = null,
            gcashProofImage = null,
            shippingFee = 85.0,
            saveAddressForFuture = true,
            clearCartItems = true
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("sign in", ignoreCase = true) == true)
    }

    @Test
    fun checkoutScreen_validSavedAddress_invokesOnPlaceOrderOnce() {
        var callCount = 0
        var submittedMethod: PaymentMethod? = null
        var submittedContact: String? = null

        composeRule.setContent {
            MKShopTheme {
                CheckoutScreen(
                    items = listOf(sampleCartItem),
                    userProfile = UserProfile(
                        id = "user_1",
                        userId = "user_1",
                        fullName = "Juan Dela Cruz",
                        email = "juan@example.com",
                        savedAddress = validAddress
                    ),
                    appSettings = AppSettings(),
                    isPlacingOrder = false,
                    onBack = {},
                    onPlaceOrder = { addr, method, _, _, _ ->
                        callCount++
                        submittedMethod = method
                        submittedContact = addr.contactNumber
                    }
                )
            }
        }

        composeRule.onNodeWithTag("checkout_place_order_button").performClick()
        assertEquals(1, callCount)
        assertEquals(PaymentMethod.COD, submittedMethod)
        assertEquals("09171234567", submittedContact)
    }

    @Test
    fun checkoutScreen_whilePlacingOrder_showsLoadingAndBlocksDuplicateClicks() {
        var callCount = 0

        composeRule.setContent {
            MKShopTheme {
                CheckoutScreen(
                    items = listOf(sampleCartItem),
                    userProfile = UserProfile(
                        id = "user_1",
                        userId = "user_1",
                        fullName = "Juan Dela Cruz",
                        email = "juan@example.com",
                        savedAddress = validAddress
                    ),
                    appSettings = AppSettings(),
                    isPlacingOrder = true,
                    onBack = {},
                    onPlaceOrder = { _, _, _, _, _ -> callCount++ }
                )
            }
        }

        composeRule.onNodeWithText("Securing Order...").assertIsDisplayed()
        composeRule.onNodeWithTag("checkout_place_order_button").assertIsNotEnabled()
        assertEquals(0, callCount)
    }

    @Test
    fun checkoutScreen_displaysServerErrorBannerAndValidationErrors() {
        var callCount = 0

        composeRule.setContent {
            MKShopTheme {
                CheckoutScreen(
                    items = listOf(sampleCartItem),
                    userProfile = UserProfile(
                        id = "user_1",
                        userId = "user_1",
                        fullName = "Juan Dela Cruz",
                        email = "juan@example.com",
                        savedAddress = null
                    ),
                    appSettings = AppSettings(),
                    isPlacingOrder = false,
                    checkoutError = "Firestore permission denied (PERMISSION_DENIED): Missing or insufficient permissions.",
                    onBack = {},
                    onPlaceOrder = { _, _, _, _, _ -> callCount++ }
                )
            }
        }

        composeRule.onNodeWithTag("checkout_error_banner").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Firestore permission denied (PERMISSION_DENIED): Missing or insufficient permissions."
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("checkout_place_order_button").performClick()
        assertEquals(0, callCount)
    }
}
