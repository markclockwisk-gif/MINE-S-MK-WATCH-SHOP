package com.example

import android.content.Context
import androidx.credentials.exceptions.NoCredentialException
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthManagerTest {

    @Test
    fun resolveWebClientId_returnsGeneratedWebOAuthClientIdFromGoogleServices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clientId = AuthManager.resolveWebClientId(context)
        assertEquals(
            "909123965272-pasgd6pudfrn1552n8vdqio05cvi08m7.apps.googleusercontent.com",
            clientId
        )
    }

    @Test
    fun formatGoogleSignInError_surfacesActionableMessageFor28444AndNoCredential() {
        val devError = RuntimeException("[28444] Developer console is not set up correctly.")
        val formattedDev = AuthManager.formatGoogleSignInError(devError)
        assertTrue(formattedDev.contains("28444"))
        assertTrue(formattedDev.contains("SHA-1"))

        val noCred = NoCredentialException("No credentials available")
        val formattedNoCred = AuthManager.formatGoogleSignInError(noCred)
        assertTrue(formattedNoCred.contains("SHA-1"))
    }
}
