package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityStartupTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun mainActivity_launchesDirectlyWithoutCrashing_andNavigatesToAdminPortal() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FirebaseApp.getApps(ctx).toList().forEach { it.delete() }

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("WELCOME TO").assertIsDisplayed()
            composeRule.onNodeWithText("MINE'S MK WATCH SHOP").assertIsDisplayed()
            composeRule.onNodeWithTag("login_brand_logo").assertIsDisplayed()
            composeRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
            composeRule.onNodeWithTag("open_admin_login_button").assertIsDisplayed()

            composeRule.onNodeWithTag("open_admin_login_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("admin_google_sign_in_button").assertIsDisplayed()
            composeRule.onNodeWithTag("admin_login_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("MINE'S MK WATCH SHOP").assertIsDisplayed()
        }
    }

    @Test
    fun googleSignInButton_whenClicked_triggersAuthFlowAndShowsErrorWhenUnavailable() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FirebaseApp.getApps(ctx).toList().forEach { it.delete() }

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("google_sign_in_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    composeRule.onNodeWithTag("customer_auth_error_banner").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("customer_auth_error_banner").assertIsDisplayed()
        }
    }

    @Test
    fun adminGoogleSignInButton_whenClicked_triggersAuthFlowAndShowsErrorWhenUnavailable() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FirebaseApp.getApps(ctx).toList().forEach { it.delete() }

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("open_admin_login_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("admin_google_sign_in_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                runCatching {
                    composeRule.onNodeWithTag("admin_access_denied_banner").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("admin_access_denied_banner").assertIsDisplayed()
        }
    }

    @Test
    fun authDiagnostics_verifyWebClientIdAndErrorCodeFormatting() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val clientId = com.example.data.AuthManager.resolveWebClientId(ctx)
        org.junit.Assert.assertEquals(
            "909123965272-pasgd6pudfrn1552n8vdqio05cvi08m7.apps.googleusercontent.com",
            clientId
        )

        val err = androidx.credentials.exceptions.GetCredentialCustomException(
            type = "com.google.android.libraries.identity.googleid.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL",
            errorMessage = "[28444] Developer console is not set up correctly."
        )
        val formatted = com.example.data.AuthManager.formatGoogleSignInError(
            error = err,
            certInfo = com.example.data.AuthManager.ApkCertFingerprints(
                sha1 = "18:CF:95:DD:3A:AD:12:18:74:74:1A:50:21:6E:44:45:11:2E:6A:50",
                sha256 = "AA:50:B2:BC:60:24:B8:11:E3:20:DE:09:26:21:75:AC:74:AC:FB:77:C2:FF:94:6E:FA:9E:D7:10:17:58:F7:D4"
            )
        )
        org.junit.Assert.assertTrue(formatted.contains("SHA-1"))
        org.junit.Assert.assertTrue(formatted.contains("28444"))
        org.junit.Assert.assertTrue(formatted.contains("18:CF:95:DD:3A:AD:12:18:74:74:1A:50:21:6E:44:45:11:2E:6A:50"))
    }
}
