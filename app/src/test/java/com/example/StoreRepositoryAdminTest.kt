package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminVerificationResult
import com.example.data.StoreRepository
import com.example.viewmodel.AdminViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreRepositoryAdminTest {

    private lateinit var context: Context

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
    fun firestoreDatabaseConfig_usesDefaultDatabase() {
        val dbId = context.getString(R.string.firestore_database_id).trim()
        assertTrue(
            "Expected empty firestore_database_id so app connects to (default), got '$dbId'",
            dbId.isEmpty() || dbId.equals("(default)", ignoreCase = true)
        )
    }

    @Test
    fun officialAdminEmail_isStrictlyLockedToOfficialAccount() {
        assertEquals("casinoplusincphilippines@gmail.com", StoreRepository.OFFICIAL_ADMIN_EMAIL)
    }

    @Test
    fun classifyAdminException_separatesPermissionDeniedFromInfrastructureErrors() {
        val repo = StoreRepository(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())

        assertEquals(
            AdminVerificationResult.Denied,
            repo.classifyAdminException(
                FirebaseFirestoreException("Permission denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
            )
        )
        assertEquals(
            AdminVerificationResult.Denied,
            repo.classifyAdminException(
                FirebaseFirestoreException("Unauthenticated", FirebaseFirestoreException.Code.UNAUTHENTICATED)
            )
        )

        val notFound = repo.classifyAdminException(
            FirebaseFirestoreException("Database not found", FirebaseFirestoreException.Code.NOT_FOUND)
        )
        assertTrue(notFound is AdminVerificationResult.InfrastructureError)
        val notFoundErr = notFound as AdminVerificationResult.InfrastructureError
        assertEquals("NOT_FOUND", notFoundErr.code)
        assertTrue(notFoundErr.message.contains("(default)"))
        assertTrue(notFoundErr.message.contains("mine-s-mk-watch-shop"))

        val unavailable = repo.classifyAdminException(
            RuntimeException(
                "Wrapper",
                FirebaseFirestoreException("Client is offline", FirebaseFirestoreException.Code.UNAVAILABLE)
            )
        )
        assertTrue(unavailable is AdminVerificationResult.InfrastructureError)
        val unavailableErr = unavailable as AdminVerificationResult.InfrastructureError
        assertEquals("UNAVAILABLE", unavailableErr.code)
        assertTrue(unavailableErr.message.contains("Client is offline"))

        val deadline = repo.classifyAdminException(
            FirebaseFirestoreException("Timed out", FirebaseFirestoreException.Code.DEADLINE_EXCEEDED)
        )
        assertTrue(deadline is AdminVerificationResult.InfrastructureError)
        assertEquals("DEADLINE_EXCEEDED", (deadline as AdminVerificationResult.InfrastructureError).code)

        val network = repo.classifyAdminException(RuntimeException("Wrap", FirebaseNetworkException("Offline")))
        assertTrue(network is AdminVerificationResult.InfrastructureError)
        assertEquals("NETWORK_ERROR", (network as AdminVerificationResult.InfrastructureError).code)
    }

    @Test
    fun verifyAdminAccess_whenSignedOut_returnsDenied() = runBlocking {
        val auth = FirebaseAuth.getInstance()
        auth.signOut()
        val repo = StoreRepository(FirebaseFirestore.getInstance(), auth)
        assertEquals(AdminVerificationResult.Denied, repo.verifyAdminAccess(logDenied = false))
        assertFalse(repo.verifyIsAdmin(logDenied = false))
    }

    @Test
    fun adminGrantFunctions_areRemovedFromRepositoryAndViewModel() {
        val repoMethods = StoreRepository::class.java.declaredMethods.map { it.name }
        val vmMethods = AdminViewModel::class.java.declaredMethods.map { it.name }
        assertFalse(repoMethods.any { it.contains("grantAdmin", ignoreCase = true) })
        assertFalse(vmMethods.any { it.contains("grantAdmin", ignoreCase = true) })
    }
}
