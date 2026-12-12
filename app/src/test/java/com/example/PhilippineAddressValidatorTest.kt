package com.example

import com.example.model.DeliveryAddress
import com.example.util.Formatters
import com.example.util.PhilippineAddressValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhilippineAddressValidatorTest {

    @Test
    fun validPhilippineMobileFormatsPassAndNormalize() {
        assertTrue(PhilippineAddressValidator.isValidPhilippineMobile("09171234567"))
        assertTrue(PhilippineAddressValidator.isValidPhilippineMobile("+639171234567"))
        assertTrue(PhilippineAddressValidator.isValidPhilippineMobile("639171234567"))
        assertFalse(PhilippineAddressValidator.isValidPhilippineMobile("08123456789"))
        assertFalse(PhilippineAddressValidator.isValidPhilippineMobile("12345"))
        assertEquals("09171234567", PhilippineAddressValidator.normalizePhilippineMobile("+639171234567"))
    }

    @Test
    fun completeDeliveryAddressPassesValidation() {
        val valid = DeliveryAddress(
            fullName = "Juan Dela Cruz",
            contactNumber = "09171234567",
            houseNumber = "14A",
            streetName = "Mabini St.",
            purokSitio = "Purok 2",
            barangay = "Poblacion",
            cityMunicipality = "Makati City",
            province = "Metro Manila",
            zipCode = "1210",
            deliveryInstructions = "Near green gate"
        )
        assertTrue(PhilippineAddressValidator.validate(valid).isValid)
    }

    @Test
    fun incompleteAddressOrInvalidZipFailsValidation() {
        val invalid = DeliveryAddress(
            fullName = "J",
            contactNumber = "123",
            houseNumber = "",
            streetName = "Mabini St.",
            purokSitio = "",
            barangay = "Poblacion",
            cityMunicipality = "Makati City",
            province = "Metro Manila",
            zipCode = "12"
        )
        val result = PhilippineAddressValidator.validate(invalid)
        assertFalse(result.isValid)
        assertTrue(result.fullNameError != null)
        assertTrue(result.contactNumberError != null)
        assertTrue(result.houseNumberError != null)
        assertTrue(result.purokSitioError != null)
        assertTrue(result.zipCodeError != null)
    }

    @Test
    fun pesoFormattingIncludesSymbol() {
        val formatted = Formatters.formatPeso(1250.5)
        assertTrue(formatted.contains("₱"))
        assertTrue(formatted.contains("1,250.50"))
    }
}
