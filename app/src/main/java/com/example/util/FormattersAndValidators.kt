package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.DeliveryAddress
import com.google.firebase.Timestamp
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

object Formatters {
    private val phpFormat: NumberFormat = NumberFormat.getCurrencyInstance(Locale("en", "PH")).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 2
    }

    private val dateTimeFormat = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.ENGLISH)

    fun formatPeso(amount: Double): String {
        val formatted = phpFormat.format(amount)
        return formatted.replace("PHP", "₱").replace("Php", "₱")
    }

    fun formatTimestamp(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        return dateTimeFormat.format(date)
    }
}

data class AddressValidationResult(
    val fullNameError: String? = null,
    val contactNumberError: String? = null,
    val houseNumberError: String? = null,
    val streetNameError: String? = null,
    val purokSitioError: String? = null,
    val barangayError: String? = null,
    val cityError: String? = null,
    val provinceError: String? = null,
    val zipCodeError: String? = null
) {
    val firstErrorMessage: String?
        get() = listOf(
            fullNameError,
            contactNumberError,
            houseNumberError,
            streetNameError,
            purokSitioError,
            barangayError,
            cityError,
            provinceError,
            zipCodeError
        ).firstOrNull { it != null }

    val isValid: Boolean
        get() = firstErrorMessage == null
}

object PhilippineAddressValidator {

    private val phMobileRegex = Regex("^(09\\d{9}|\\+639\\d{9}|639\\d{9})$")
    private val zipRegex = Regex("^\\d{4}$")

    fun normalizePhilippineMobile(input: String): String {
        val cleaned = input.replace(Regex("[\\s\\-()]"), "").trim()
        return when {
            cleaned.startsWith("+639") && cleaned.length == 13 -> "0" + cleaned.substring(3)
            cleaned.startsWith("639") && cleaned.length == 12 -> "0" + cleaned.substring(2)
            else -> cleaned
        }
    }

    fun isValidPhilippineMobile(input: String): Boolean {
        val cleaned = input.replace(Regex("[\\s\\-()]"), "").trim()
        return phMobileRegex.matches(cleaned)
    }

    fun validate(address: DeliveryAddress): AddressValidationResult {
        val name = address.fullName.trim()
        val phone = address.contactNumber.replace(Regex("[\\s\\-()]"), "").trim()
        val house = address.houseNumber.trim()
        val street = address.streetName.trim()
        val purok = address.purokSitio.trim()
        val brgy = address.barangay.trim()
        val city = address.cityMunicipality.trim()
        val province = address.province.trim()
        val zip = address.zipCode.trim()

        return AddressValidationResult(
            fullNameError = when {
                name.isEmpty() -> "Full name is required"
                name.length < 2 -> "Enter your complete full name"
                name.length > 100 -> "Name must be 100 characters or less"
                else -> null
            },
            contactNumberError = when {
                phone.isEmpty() -> "Philippine mobile number is required"
                !phMobileRegex.matches(phone) -> "Use valid PH mobile (e.g. 09171234567 or +639171234567)"
                else -> null
            },
            houseNumberError = when {
                house.isEmpty() -> "House number or building is required"
                house.length > 80 -> "House number must be 80 characters or less"
                else -> null
            },
            streetNameError = when {
                street.isEmpty() -> "Street name is required"
                street.length > 120 -> "Street name must be 120 characters or less"
                else -> null
            },
            purokSitioError = when {
                purok.isEmpty() -> "Purok / Sitio / Subdivision is required"
                purok.length > 120 -> "Purok / Sitio must be 120 characters or less"
                else -> null
            },
            barangayError = when {
                brgy.isEmpty() -> "Barangay is required"
                brgy.length > 100 -> "Barangay must be 100 characters or less"
                else -> null
            },
            cityError = when {
                city.isEmpty() -> "City / Municipality is required"
                city.length > 100 -> "City / Municipality must be 100 characters or less"
                else -> null
            },
            provinceError = when {
                province.isEmpty() -> "Province is required"
                province.length > 100 -> "Province must be 100 characters or less"
                else -> null
            },
            zipCodeError = when {
                zip.isEmpty() -> "ZIP code is required"
                !zipRegex.matches(zip) -> "Enter a valid 4-digit Philippine ZIP code"
                else -> null
            }
        )
    }
}

object ImageEncoder {
    /**
     * Compresses a Photo Picker URI into a compact JPEG data URI so product images
     * and GCash payment proofs synchronize cleanly through Firestore without requiring
     * broad storage permissions or unprovisioned Storage buckets.
     */
    fun encodePickedImageToDataUri(
        context: Context,
        uri: Uri,
        maxDimension: Int = 720,
        maxBytes: Int = 140_000
    ): String? {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimension * 2 || bounds.outHeight / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val original = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val ratio = minOf(
                maxDimension.toFloat() / original.width,
                maxDimension.toFloat() / original.height,
                1f
            )
            val scaled = if (ratio < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * ratio).toInt().coerceAtLeast(1),
                    (original.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                original
            }
            if (scaled !== original) original.recycle()

            var quality = 78
            var bytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                quality -= 10
            } while (bytes.size > maxBytes && quality >= 30)

            scaled.recycle()
            val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/jpeg;base64,$base64"
        } catch (_: Exception) {
            null
        }
    }
}

object OrderNotificationHelper {
    private const val CHANNEL_ID = "mk_shop_orders"
    private const val CHANNEL_NAME = "MINE'S MK WATCH SHOP Order Updates"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifications for order confirmations, GCash verification, shipping, and delivery updates."
                }
                val manager = context.getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(channel)
            } catch (_: Exception) {
                // Non-fatal on devices where NotificationManager is restricted
            }
        }
    }

    fun showOrderNotification(context: Context, idSeed: Int, title: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(idSeed, notification)
        } catch (_: SecurityException) {
            // Permission not granted
        }
    }
}
