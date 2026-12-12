package com.example.data

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

object AuthManager {
    private const val TAG = "Auth"

    @Volatile
    private var autoSignInJob: Job? = null

    fun attemptAutoSignIn(
        context: Context,
        credentialManager: CredentialManager,
        onAuthSuccess: () -> Unit,
        onUnauthenticated: () -> Unit,
        scope: CoroutineScope
    ) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            onUnauthenticated()
            return
        }
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        if (currentUser != null) {
            onAuthSuccess()
            return
        }
        val activity = context.findActivity() ?: run {
            onUnauthenticated()
            return
        }
        val clientId = resolveWebClientId(context) ?: run {
            onUnauthenticated()
            return
        }
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        autoSignInJob?.cancel()
        autoSignInJob = scope.launch {
            try {
                val cred = credentialManager.getCredential(activity, request).credential
                if (handleGoogleCredential(cred)) {
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Silent auto sign-in skipped: ${e::class.java.simpleName}: ${e.message}")
                onUnauthenticated()
            }
        }
    }

    fun onGoogleSignInClicked(
        context: Context,
        credentialManager: CredentialManager,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        scope: CoroutineScope,
        onAuthCancelled: () -> Unit = {}
    ) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            onAuthError("Firebase is not configured in this build. Please check google-services.json and retry.")
            return
        }
        val activity = context.findActivity() ?: run {
            onAuthError("Unable to launch Google Sign-In without an Activity context")
            return
        }
        val clientId = resolveWebClientId(context) ?: run {
            onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
            return
        }

        scope.launch {
            // Cancel any in-flight silent auto-sign-in so it does not collide with manual Sign-In.
            val pendingAuto = autoSignInJob
            if (pendingAuto != null && pendingAuto.isActive) {
                pendingAuto.cancel()
                runCatching { pendingAuto.join() }
            }
            autoSignInJob = null

            try {
                val primaryOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
                val primaryRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(primaryOption)
                    .build()

                val credential = try {
                    credentialManager.getCredential(activity, primaryRequest).credential
                } catch (primaryErr: GetCredentialException) {
                    Log.w(
                        TAG,
                        "Primary GetSignInWithGoogleOption failed (${primaryErr::class.java.simpleName}, type=${primaryErr.type}): ${primaryErr.errorMessage ?: primaryErr.message}",
                        primaryErr
                    )
                    if (shouldAttemptFallback(primaryErr)) {
                        try {
                            val fallbackOption = GetGoogleIdOption.Builder()
                                .setFilterByAuthorizedAccounts(false)
                                .setServerClientId(clientId)
                                .setAutoSelectEnabled(false)
                                .build()
                            val fallbackRequest = GetCredentialRequest.Builder()
                                .addCredentialOption(fallbackOption)
                                .build()
                            credentialManager.getCredential(activity, fallbackRequest).credential
                        } catch (fallbackErr: GetCredentialException) {
                            if (shouldUseFirebaseOAuthFallback(primaryErr, fallbackErr)) {
                                Log.i(TAG, "Credential Manager unavailable; falling back to Firebase OAuthProvider")
                                val provider = OAuthProvider.newBuilder("google.com").build()
                                Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
                                withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                                return@launch
                            }
                            throw fallbackErr
                        }
                    } else {
                        throw primaryErr
                    }
                }

                if (handleGoogleCredential(credential)) {
                    withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                } else {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError("Unexpected credential type returned by Google Sign-In")
                    }
                }
            } catch (e: GetCredentialCancellationException) {
                val msg = (e.errorMessage?.toString() ?: e.message).orEmpty()
                Log.w(TAG, "Google Sign-In cancelled/dismissed: $msg", e)
                if (isConfigurationOrBlockedCancellation(msg)) {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError(formatGoogleSignInError(e))
                    }
                } else {
                    withContext(Dispatchers.Main.immediate) { onAuthCancelled() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed (${e::class.java.simpleName}): ${e.message}", e)
                withContext(Dispatchers.Main.immediate) {
                    onAuthError(formatGoogleSignInError(e))
                }
            }
        }
    }

    private suspend fun handleGoogleCredential(cred: Credential): Boolean {
        if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
            Firebase.auth.signInWithCredential(
                GoogleAuthProvider.getCredential(token, null)
            ).await()
            return true
        }
        return false
    }

    private fun shouldAttemptFallback(error: GetCredentialException): Boolean {
        return when (error) {
            is GetCredentialCancellationException -> false
            is NoCredentialException,
            is GetCredentialUnsupportedException,
            is GetCredentialProviderConfigurationException,
            is GetCredentialCustomException -> true
            else -> false
        }
    }

    private fun shouldUseFirebaseOAuthFallback(
        primary: GetCredentialException,
        fallback: GetCredentialException
    ): Boolean {
        val providerMissing = primary is GetCredentialUnsupportedException ||
            primary is GetCredentialProviderConfigurationException ||
            fallback is GetCredentialUnsupportedException ||
            fallback is GetCredentialProviderConfigurationException
        return providerMissing
    }

    private fun isConfigurationOrBlockedCancellation(message: String): Boolean {
        if (message.isBlank()) return false
        val lower = message.lowercase()
        return lower.contains("28444") ||
            lower.contains("developer") ||
            lower.contains("not configured") ||
            lower.contains("blocked") ||
            lower.contains("sha") ||
            lower.contains("10:") ||
            lower.contains("16:")
    }

    internal fun formatGoogleSignInError(error: Throwable): String {
        val raw = when (error) {
            is GetCredentialException -> error.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                ?: error.localizedMessage
                ?: error.message
            else -> error.localizedMessage ?: error.message
        }.orEmpty()
        val lower = raw.lowercase()

        return when {
            lower.contains("28444") || lower.contains("developer console") || lower.contains("developer_error") ->
                "Google Sign-In is not authorized for this app's signing certificate (Error 28444). Add this APK's SHA-1 and SHA-256 fingerprints to Firebase Console and replace app/google-services.json."
            error is NoCredentialException || lower.contains("no credentials available") ->
                "No Google account credential could be retrieved. Ensure a Google account is signed in on this device, Google Sign-In is enabled in Firebase Authentication, and this APK's SHA-1/SHA-256 fingerprints are registered in Firebase."
            error is GetCredentialUnsupportedException || error is GetCredentialProviderConfigurationException ->
                "Google Credential Manager is unavailable or outdated on this device. Please update Google Play Services and try again."
            raw.isNotBlank() -> raw
            else -> "Google Sign-In failed (${error::class.java.simpleName}). Please try again."
        }
    }

    fun signOut(
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onSignOutComplete: () -> Unit = {}
    ) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    runCatching { Firebase.auth.signOut() }
                    onSignOutComplete()
                }
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    internal fun resolveWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        ).takeIf { it != 0 }
            ?: context.resources.getIdentifier(
                "default_web_client_id",
                "string",
                "com.example"
            )
        if (resId == 0) return null
        return try {
            context.getString(resId).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
