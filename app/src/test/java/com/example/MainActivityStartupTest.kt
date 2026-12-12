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
}
