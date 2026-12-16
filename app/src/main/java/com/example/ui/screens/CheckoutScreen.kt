package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.AppSettings
import com.example.model.CartItem
import com.example.model.DeliveryAddress
import com.example.model.PaymentMethod
import com.example.model.UserProfile
import com.example.ui.components.ProductImage
import com.example.ui.theme.Amber100
import com.example.ui.theme.Amber600
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.Emerald100
import com.example.ui.theme.Emerald50
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Emerald700
import com.example.ui.theme.GCashBlue
import com.example.ui.theme.GCashBlueLight
import com.example.ui.theme.Red100
import com.example.ui.theme.Red600
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import com.example.ui.theme.SurfaceOffWhite
import com.example.ui.theme.WhitePure
import com.example.util.AddressValidationResult
import com.example.util.Formatters
import com.example.util.ImageEncoder
import com.example.util.PhilippineAddressValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CheckoutScreen(
    items: List<CartItem>,
    userProfile: UserProfile?,
    appSettings: AppSettings,
    isPlacingOrder: Boolean,
    checkoutError: String? = null,
    onClearCheckoutError: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit,
    onPlaceOrder: (
        address: DeliveryAddress,
        paymentMethod: PaymentMethod,
        gcashReferenceNumber: String?,
        gcashProofImage: String?,
        saveAddressForFuture: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val saved = userProfile?.savedAddress
    var fullName by remember(userProfile?.id) {
        mutableStateOf(saved?.fullName?.ifBlank { userProfile.fullName } ?: userProfile?.fullName.orEmpty())
    }
    var contactNumber by remember(userProfile?.id) { mutableStateOf(saved?.contactNumber.orEmpty()) }
    var houseNumber by remember(userProfile?.id) { mutableStateOf(saved?.houseNumber.orEmpty()) }
    var streetName by remember(userProfile?.id) { mutableStateOf(saved?.streetName.orEmpty()) }
    var purokSitio by remember(userProfile?.id) { mutableStateOf(saved?.purokSitio.orEmpty()) }
    var barangay by remember(userProfile?.id) { mutableStateOf(saved?.barangay.orEmpty()) }
    var cityMunicipality by remember(userProfile?.id) { mutableStateOf(saved?.cityMunicipality.orEmpty()) }
    var province by remember(userProfile?.id) { mutableStateOf(saved?.province.orEmpty()) }
    var zipCode by remember(userProfile?.id) { mutableStateOf(saved?.zipCode.orEmpty()) }
    var deliveryInstructions by remember(userProfile?.id) { mutableStateOf(saved?.deliveryInstructions.orEmpty()) }
    var saveAddressForFuture by remember { mutableStateOf(true) }
    var isEditingAddress by remember(saved) { mutableStateOf(saved == null || !PhilippineAddressValidator.validate(saved).isValid) }
    var validationResult by remember { mutableStateOf<AddressValidationResult?>(null) }

    var selectedPayment by remember { mutableStateOf(PaymentMethod.COD) }
    var gcashReference by remember { mutableStateOf("") }
    var gcashProofDataUri by remember { mutableStateOf<String?>(null) }
    var paymentError by remember { mutableStateOf<String?>(null) }
    var localSubmitError by remember { mutableStateOf<String?>(null) }
    var isEncodingProof by remember { mutableStateOf(false) }

    val proofPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isEncodingProof = true
            scope.launch {
                val encoded = withContext(Dispatchers.IO) {
                    ImageEncoder.encodePickedImageToDataUri(context, uri, maxDimension = 800, maxBytes = 160_000)
                }
                isEncodingProof = false
                if (encoded != null) {
                    gcashProofDataUri = encoded
                    paymentError = null
                } else {
                    Toast.makeText(context, "Could not read selected image", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val subtotal = items.sumOf { it.lineSubtotal }
    val shippingFee = if (subtotal >= appSettings.freeShippingMinimum) 0.0 else appSettings.shippingFee
    val totalAmount = subtotal + shippingFee

    fun buildCurrentAddress() = DeliveryAddress(
        fullName = fullName.trim(),
        contactNumber = PhilippineAddressValidator.normalizePhilippineMobile(contactNumber),
        houseNumber = houseNumber.trim(),
        streetName = streetName.trim(),
        purokSitio = purokSitio.trim(),
        barangay = barangay.trim(),
        cityMunicipality = cityMunicipality.trim(),
        province = province.trim(),
        zipCode = zipCode.trim(),
        deliveryInstructions = deliveryInstructions.trim()
    )

    Scaffold(
        containerColor = SurfaceOffWhite,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(color = WhitePure, shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        enabled = !isPlacingOrder,
                        modifier = Modifier.testTag("checkout_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Checkout & Delivery", style = MaterialTheme.typography.titleLarge, color = Slate900)
                }
            }
        },
        bottomBar = {
            Surface(
                color = WhitePure,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeError = checkoutError ?: localSubmitError
                    if (!activeError.isNullOrBlank()) {
                        Surface(
                            color = Red100,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Red600.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checkout_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = "Order error",
                                    tint = Red600,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = activeError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Red600,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Total to Pay", style = MaterialTheme.typography.titleMedium, color = Slate900)
                        Text(
                            text = Formatters.formatPeso(totalAmount),
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = Emerald700
                        )
                    }
                    Button(
                        onClick = {
                            if (isPlacingOrder || isEncodingProof) return@Button
                            onClearCheckoutError()
                            if (items.isEmpty()) {
                                localSubmitError = "No items selected for checkout."
                                return@Button
                            }
                            val currentAddr = buildCurrentAddress()
                            val addrValidation = PhilippineAddressValidator.validate(currentAddr)
                            validationResult = addrValidation
                            if (!addrValidation.isValid) {
                                isEditingAddress = true
                                val addrErr = addrValidation.firstErrorMessage
                                    ?: "Please complete all required Philippine delivery fields."
                                localSubmitError = addrErr
                                Toast.makeText(context, addrErr, Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (selectedPayment == PaymentMethod.GCASH) {
                                val refTrim = gcashReference.trim()
                                if (refTrim.length < 6) {
                                    val msg = "Please enter your GCash Reference Number"
                                    paymentError = msg
                                    localSubmitError = msg
                                    return@Button
                                }
                                if (gcashProofDataUri.isNullOrBlank()) {
                                    val msg = "Please upload your GCash payment proof screenshot"
                                    paymentError = msg
                                    localSubmitError = msg
                                    return@Button
                                }
                            }
                            localSubmitError = null
                            paymentError = null
                            onPlaceOrder(
                                currentAddr,
                                selectedPayment,
                                if (selectedPayment == PaymentMethod.GCASH) gcashReference.trim() else null,
                                if (selectedPayment == PaymentMethod.GCASH) gcashProofDataUri else null,
                                saveAddressForFuture
                            )
                        },
                        enabled = !isPlacingOrder && !isEncodingProof && items.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("checkout_place_order_button")
                    ) {
                        if (isPlacingOrder) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = WhitePure, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Securing Order...")
                        } else {
                            Text("Place Order • ${Formatters.formatPeso(totalAmount)}", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // SECTION 1: Delivery Information
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = WhitePure),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocalShipping, contentDescription = null, tint = Emerald600)
                            Spacer(Modifier.width(8.dp))
                            Text("Delivery Information", style = MaterialTheme.typography.titleMedium, color = Slate900)
                        }
                        if (!isEditingAddress) {
                            TextButton(onClick = { isEditingAddress = true }) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit")
                            }
                        }
                    }

                    if (!isEditingAddress) {
                        val preview = buildCurrentAddress()
                        Surface(
                            color = Emerald50,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Emerald100),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(preview.fullName, style = MaterialTheme.typography.titleSmall, color = Slate900)
                                Text(preview.contactNumber, style = MaterialTheme.typography.bodyMedium, color = Emerald700)
                                Text(preview.buildAddressString(), style = MaterialTheme.typography.bodyMedium, color = Slate700)
                                if (preview.deliveryInstructions.isNotBlank()) {
                                    Text(
                                        text = "Note: ${preview.deliveryInstructions}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Slate500
                                    )
                                }
                            }
                        }
                    } else {
                        AddressField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = "1. Full Name *",
                            error = validationResult?.fullNameError,
                            tag = "checkout_full_name"
                        )
                        AddressField(
                            value = contactNumber,
                            onValueChange = { contactNumber = it },
                            label = "2. Philippine Contact Number * (09XXXXXXXXX)",
                            error = validationResult?.contactNumberError,
                            keyboardType = KeyboardType.Phone,
                            tag = "checkout_contact"
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AddressField(
                                value = houseNumber,
                                onValueChange = { houseNumber = it },
                                label = "3. House No. / Bldg *",
                                error = validationResult?.houseNumberError,
                                modifier = Modifier.weight(1f),
                                tag = "checkout_house"
                            )
                            AddressField(
                                value = streetName,
                                onValueChange = { streetName = it },
                                label = "4. Street Name *",
                                error = validationResult?.streetNameError,
                                modifier = Modifier.weight(1f),
                                tag = "checkout_street"
                            )
                        }
                        AddressField(
                            value = purokSitio,
                            onValueChange = { purokSitio = it },
                            label = "5. Purok / Sitio / Subdivision *",
                            error = validationResult?.purokSitioError,
                            tag = "checkout_purok"
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AddressField(
                                value = barangay,
                                onValueChange = { barangay = it },
                                label = "6. Barangay *",
                                error = validationResult?.barangayError,
                                modifier = Modifier.weight(1f),
                                tag = "checkout_barangay"
                            )
                            AddressField(
                                value = cityMunicipality,
                                onValueChange = { cityMunicipality = it },
                                label = "7. City / Municipality *",
                                error = validationResult?.cityError,
                                modifier = Modifier.weight(1f),
                                tag = "checkout_city"
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AddressField(
                                value = province,
                                onValueChange = { province = it },
                                label = "8. Province *",
                                error = validationResult?.provinceError,
                                modifier = Modifier.weight(1.4f),
                                tag = "checkout_province"
                            )
                            AddressField(
                                value = zipCode,
                                onValueChange = { if (it.length <= 4) zipCode = it.filter(Char::isDigit) },
                                label = "9. ZIP Code *",
                                error = validationResult?.zipCodeError,
                                keyboardType = KeyboardType.Number,
                                modifier = Modifier.weight(1f),
                                tag = "checkout_zip"
                            )
                        }
                        AddressField(
                            value = deliveryInstructions,
                            onValueChange = { deliveryInstructions = it },
                            label = "Delivery Instructions (Optional, e.g., landmark/gate)",
                            error = null,
                            tag = "checkout_instructions"
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = saveAddressForFuture,
                                onCheckedChange = { saveAddressForFuture = it },
                                colors = CheckboxDefaults.colors(checkedColor = Emerald600)
                            )
                            Text(
                                text = "Save this delivery address for future purchases",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate700
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val res = PhilippineAddressValidator.validate(buildCurrentAddress())
                                validationResult = res
                                if (res.isValid) {
                                    isEditingAddress = false
                                }
                            },
                            border = BorderStroke(1.dp, Emerald600),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Emerald700, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Review & Confirm Address", color = Emerald700)
                        }
                    }
                }
            }

            // SECTION 2: Payment Method
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = WhitePure),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Payments, contentDescription = null, tint = Emerald600)
                        Spacer(Modifier.width(8.dp))
                        Text("Payment Method", style = MaterialTheme.typography.titleMedium, color = Slate900)
                    }

                    // COD Option
                    Surface(
                        color = if (selectedPayment == PaymentMethod.COD) Emerald50 else WhitePure,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.5.dp,
                            if (selectedPayment == PaymentMethod.COD) Emerald600 else BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPayment = PaymentMethod.COD
                                paymentError = null
                                localSubmitError = null
                                onClearCheckoutError()
                            }
                            .testTag("payment_option_cod")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedPayment == PaymentMethod.COD,
                                onClick = {
                                    selectedPayment = PaymentMethod.COD
                                    paymentError = null
                                    localSubmitError = null
                                    onClearCheckoutError()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = Emerald600)
                            )
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text("Cash on Delivery (COD)", style = MaterialTheme.typography.titleSmall, color = Slate900)
                                Text(
                                    text = "Pay ${Formatters.formatPeso(totalAmount)} in cash upon delivery.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Slate500
                                )
                            }
                        }
                    }

                    // GCash Option
                    Surface(
                        color = if (selectedPayment == PaymentMethod.GCASH) GCashBlueLight else WhitePure,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.5.dp,
                            if (selectedPayment == PaymentMethod.GCASH) GCashBlue else BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPayment = PaymentMethod.GCASH
                                paymentError = null
                                localSubmitError = null
                                onClearCheckoutError()
                            }
                            .testTag("payment_option_gcash")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedPayment == PaymentMethod.GCASH,
                                    onClick = {
                                        selectedPayment = PaymentMethod.GCASH
                                        paymentError = null
                                        localSubmitError = null
                                        onClearCheckoutError()
                                    },
                                    colors = RadioButtonDefaults.colors(selectedColor = GCashBlue)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text("GCash (Manual Verification)", style = MaterialTheme.typography.titleSmall, color = Slate900)
                                    Text(
                                        text = "Status starts as PENDING VERIFICATION until checked by an admin.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Slate700
                                    )
                                }
                            }

                            if (selectedPayment == PaymentMethod.GCASH) {
                                Surface(
                                    color = WhitePure,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, GCashBlue.copy(alpha = 0.3f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Official MINE'S MK WATCH SHOP GCash Account", style = MaterialTheme.typography.labelMedium, color = GCashBlue)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = appSettings.gcashNumber,
                                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = Slate900
                                                )
                                                Text(
                                                    text = appSettings.gcashAccountName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Slate700
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(appSettings.gcashNumber))
                                                    Toast.makeText(context, "GCash number copied", Toast.LENGTH_SHORT).show()
                                                },
                                                border = BorderStroke(1.dp, GCashBlue)
                                            ) {
                                                Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = GCashBlue, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Copy", color = GCashBlue)
                                            }
                                        }
                                        Text(
                                            text = appSettings.gcashInstructions,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Slate500
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = gcashReference,
                                    onValueChange = { gcashReference = it },
                                    label = { Text("GCash Reference Number *") },
                                    placeholder = { Text("e.g. 9012345678901") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("checkout_gcash_reference")
                                )

                                OutlinedButton(
                                    onClick = {
                                        proofPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    border = BorderStroke(1.dp, GCashBlue),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("checkout_upload_proof_button")
                                ) {
                                    if (isEncodingProof) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Processing receipt...")
                                    } else {
                                        Icon(Icons.Filled.UploadFile, contentDescription = null, tint = GCashBlue)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (gcashProofDataUri == null) "Upload GCash Payment Proof *" else "Change Payment Proof Screenshot",
                                            color = GCashBlue
                                        )
                                    }
                                }

                                if (gcashProofDataUri != null) {
                                    ProductImage(
                                        imageSource = gcashProofDataUri,
                                        contentDescription = "Uploaded GCash proof",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(160.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }

                                Surface(
                                    color = Amber100,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Notice: Payment status will be marked PENDING VERIFICATION until an administrator verifies your GCash receipt.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Amber600,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (paymentError != null) {
                        Text(
                            text = paymentError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Red600
                        )
                    }
                }
            }

            // SECTION 3: Order Items Summary
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = WhitePure),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Order Summary (${items.size} item(s))", style = MaterialTheme.typography.titleMedium, color = Slate900)
                    items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProductImage(
                                imageSource = item.productImage,
                                contentDescription = item.productName,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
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
                            Text(
                                text = Formatters.formatPeso(item.lineSubtotal),
                                style = MaterialTheme.typography.titleSmall,
                                color = Slate900
                            )
                        }
                    }
                    HorizontalDivider(color = BorderSubtle)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal", style = MaterialTheme.typography.bodyMedium, color = Slate500)
                        Text(Formatters.formatPeso(subtotal), style = MaterialTheme.typography.bodyMedium, color = Slate900)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Shipping Fee", style = MaterialTheme.typography.bodyMedium, color = Slate500)
                        Text(
                            if (shippingFee == 0.0) "FREE" else Formatters.formatPeso(shippingFee),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (shippingFee == 0.0) Emerald700 else Slate900
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Amount", style = MaterialTheme.typography.titleMedium, color = Slate900)
                        Text(
                            Formatters.formatPeso(totalAmount),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Emerald700
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AddressField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    tag: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            isError = error != null,
            supportingText = if (error != null) {
                { Text(error, color = Red600) }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}
