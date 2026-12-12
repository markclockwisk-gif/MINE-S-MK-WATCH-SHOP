package com.example.data

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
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
    private const val MIN_USER_INTERACTION_MS = 400L

    @Volatile
    private var activeSignInJob: Job? = null

    fun onGoogleSignInClicked(
        context: Context,
        credentialManager: CredentialManager?,
        onAuthSuccess: () -> Unit,
        onAuthError: (String) -> Unit,
        scope: CoroutineScope,
        onAuthCancelled: () -> Unit = {}
    ) {
        Log.d(TAG, "onGoogleSignInClicked invoked")
        if (FirebaseApp.getApps(context).isEmpty()) {
            Log.e(TAG, "FirebaseApp is not initialized")
            onAuthError("Firebase is not configured in this build. Please check google-services.json and retry.")
            return
        }
        val activity = context.findActivity() ?: run {
            Log.e(TAG, "Unable to find Activity from context: ${context::class.java.name}")
            onAuthError("Unable to launch Google Sign-In without an Activity context.")
            return
        }
        val clientId = resolveWebClientId(context) ?: run {
            Log.e(TAG, "default_web_client_id string resource missing")
            onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
            return
        }

        if (activeSignInJob?.isActive == true) {
            Log.d(TAG, "Cancelling previous active sign-in job before starting a new request")
            activeSignInJob?.cancel()
        }

        activeSignInJob = scope.launch {
            try {
                val playServicesStatus = runCatching {
                    GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(activity)
                }.getOrDefault(ConnectionResult.SERVICE_MISSING)

                Log.d(
                    TAG,
                    "Starting Google Sign-In: playServicesStatus=$playServicesStatus (${GoogleApiAvailability.getInstance().getErrorString(playServicesStatus)}), hasCredentialManager=${credentialManager != null}"
                )

                if (playServicesStatus != ConnectionResult.SUCCESS || credentialManager == null) {
                    val reason = if (credentialManager == null) {
                        "Credential Manager initialization unavailable"
                    } else {
                        "Google Play Services unavailable (${GoogleApiAvailability.getInstance().getErrorString(playServicesStatus)}, code=$playServicesStatus)"
                    }
                    Log.w(TAG, "$reason; checking browser OAuth fallback")
                    attemptBrowserOAuthOrThrow(activity, reason)
                    withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                    return@launch
                }

                val credential = requestGoogleCredentialWithFallbacks(
                    activity = activity,
                    credentialManager = credentialManager,
                    clientId = clientId
                )

                if (credential == null) {
                    // Browser OAuth fallback completed directly with FirebaseAuth.
                    withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                    return@launch
                }

                if (handleGoogleCredential(credential)) {
                    withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                } else {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError("Unexpected credential type returned by Google Sign-In.")
                    }
                }
            } catch (e: QuickAbortedCancellationException) {
                Log.w(TAG, "Google Sign-In aborted before picker appeared (${e.elapsedMs}ms): ${e.message}", e.cause)
                withContext(Dispatchers.Main.immediate) {
                    onAuthError(
                        "Google Sign-In picker could not open. Ensure Google Play Services is enabled with a signed-in Google account and that this app's SHA-1/SHA-256 fingerprint is registered in Firebase Console."
                    )
                }
            } catch (e: GetCredentialCancellationException) {
                val msg = (e.errorMessage?.toString() ?: e.message).orEmpty()
                Log.w(TAG, "Google Sign-In cancelled by user: $msg", e)
                if (isConfigurationOrBlockedCancellation(msg)) {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError(formatGoogleSignInError(e))
                    }
                } else {
                    withContext(Dispatchers.Main.immediate) { onAuthCancelled() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Google Sign-In failed (${t::class.java.simpleName}): ${t.message}", t)
                withContext(Dispatchers.Main.immediate) {
                    onAuthError(formatGoogleSignInError(t))
                }
            }
        }
    }

    private suspend fun requestGoogleCredentialWithFallbacks(
        activity: Activity,
        credentialManager: CredentialManager,
        clientId: String
    ): Credential? {
        Log.d(TAG, "Requesting Google Sign-In credential via GetSignInWithGoogleOption")
        val primaryOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(primaryOption)
            .build()

        val startMs = System.currentTimeMillis()
        val primaryError: GetCredentialException = try {
            return credentialManager.getCredential(activity, primaryRequest).credential
        } catch (err: GetCredentialException) {
            err
        }

        val elapsedMs = System.currentTimeMillis() - startMs
        val primaryMsg = (primaryError.errorMessage?.toString() ?: primaryError.message).orEmpty()
        Log.w(
            TAG,
            "Primary GetSignInWithGoogleOption failed in ${elapsedMs}ms (${primaryError::class.java.simpleName}, type=${primaryError.type}): $primaryMsg",
            primaryError
        )

        if (primaryError is GetCredentialCancellationException) {
            if (isConfigurationOrBlockedCancellation(primaryMsg)) {
                throw primaryError
            }
            if (elapsedMs >= MIN_USER_INTERACTION_MS) {
                // Genuine user dismissal after seeing the account picker.
                throw primaryError
            }
            // Aborted almost instantaneously before any UI appeared (e.g. Play Services cooldown/blocked).
            if (hasBrowserForOAuth(activity)) {
                Log.i(TAG, "Instant cancellation (${elapsedMs}ms); falling back to Firebase OAuthProvider")
                val provider = OAuthProvider.newBuilder("google.com").build()
                Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
                return null
            }
            throw QuickAbortedCancellationException(elapsedMs, primaryMsg, primaryError)
        }

        if (isExplicitShaOrDeveloperError(primaryMsg)) {
            throw primaryError
        }

        if (shouldAttemptSecondaryOption(primaryError)) {
            try {
                Log.d(TAG, "Trying fallback GetGoogleIdOption")
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                return credentialManager.getCredential(activity, fallbackRequest).credential
            } catch (fallbackErr: GetCredentialException) {
                val fallbackMsg = (fallbackErr.errorMessage?.toString() ?: fallbackErr.message).orEmpty()
                Log.w(
                    TAG,
                    "Fallback GetGoogleIdOption failed (${fallbackErr::class.java.simpleName}, type=${fallbackErr.type}): $fallbackMsg",
                    fallbackErr
                )
                if (!isExplicitShaOrDeveloperError(fallbackMsg) &&
                    shouldUseFirebaseOAuthFallback(primaryError, fallbackErr) &&
                    hasBrowserForOAuth(activity)
                ) {
                    Log.i(TAG, "Credential Manager provider unavailable; falling back to Firebase OAuthProvider")
                    val provider = OAuthProvider.newBuilder("google.com").build()
                    Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
                    return null
                }
                throw fallbackErr
            }
        }

        throw primaryError
    }

    private suspend fun attemptBrowserOAuthOrThrow(activity: Activity, reason: String) {
        if (!hasBrowserForOAuth(activity)) {
            throw IllegalStateException(
                "$reason, and no web browser is available to complete Google Sign-In."
            )
        }
        Log.i(TAG, "Launching Firebase OAuthProvider web flow ($reason)")
        val provider = OAuthProvider.newBuilder("google.com").build()
        Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
    }

    internal fun hasBrowserForOAuth(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://accounts.google.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val pm = context.packageManager ?: return false
        return pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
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

    private fun shouldAttemptSecondaryOption(error: GetCredentialException): Boolean {
        return when (error) {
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
        return primary is GetCredentialUnsupportedException ||
            primary is GetCredentialProviderConfigurationException ||
            fallback is GetCredentialUnsupportedException ||
            fallback is GetCredentialProviderConfigurationException
    }

    private fun isExplicitShaOrDeveloperError(message: String): Boolean {
        if (message.isBlank()) return false
        val lower = message.lowercase()
        return lower.contains("28444") ||
            lower.contains("developer console") ||
            lower.contains("developer_error") ||
            lower.contains("caller not whitelisted")
    }

    private fun isConfigurationOrBlockedCancellation(message: String): Boolean {
        if (message.isBlank()) return false
        val lower = message.lowercase()
        return isExplicitShaOrDeveloperError(message) ||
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
            isExplicitShaOrDeveloperError(raw) ->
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
                    withContext(Dispatchers.Main.immediate) { onSignOutComplete() }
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

    private class QuickAbortedCancellationException(
        val elapsedMs: Long,
        message: String,
        cause: Throwable
    ) : Exception(message, cause)
}
