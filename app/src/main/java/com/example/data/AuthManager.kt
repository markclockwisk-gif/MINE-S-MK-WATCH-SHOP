package com.example.data

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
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
import java.security.MessageDigest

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
        Log.d(TAG, "onGoogleSignInClicked invoked (pkg=${context.packageName})")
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

        val certInfo = readApkCertificateFingerprints(activity)
        val firebaseProjectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull()
        Log.i(
            TAG,
            "Sign-In diagnostics: pkg=${activity.packageName}, firebaseProject=$firebaseProjectId, webClientId=$clientId, sha1=${certInfo.sha1 ?: "unavailable"}, sha256=${certInfo.sha256 ?: "unavailable"}"
        )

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
                    "Google Play Services check: status=$playServicesStatus (${GoogleApiAvailability.getInstance().getErrorString(playServicesStatus)}), hasCredentialManager=${credentialManager != null}"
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
                    clientId = clientId,
                    certInfo = certInfo
                )

                if (credential == null) {
                    // Browser OAuth fallback completed directly with FirebaseAuth.
                    withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                    return@launch
                }

                if (handleGoogleCredential(credential)) {
                    Log.i(TAG, "Firebase Google credential sign-in succeeded")
                    withContext(Dispatchers.Main.immediate) { onAuthSuccess() }
                } else {
                    Log.e(TAG, "Unexpected credential class=${credential::class.java.name}, type=${credential.type}")
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError("Unexpected credential type returned by Google Sign-In (${credential.type}).")
                    }
                }
            } catch (e: QuickAbortedCancellationException) {
                Log.w(TAG, "Google Sign-In aborted before picker appeared (${e.elapsedMs}ms): ${e.message}", e.cause)
                withContext(Dispatchers.Main.immediate) {
                    onAuthError(
                        formatDiagnosticError(
                            summary = "Google Sign-In picker could not open (aborted in ${e.elapsedMs}ms). Ensure Google Play Services is enabled with a Google account and that SHA-1 ${certInfo.sha1 ?: "(apk sha1)"} is registered in Firebase Console.",
                            errorCode = "CANCELLED_BEFORE_UI",
                            certInfo = certInfo
                        )
                    )
                }
            } catch (e: GetCredentialCancellationException) {
                val msg = (e.errorMessage?.toString() ?: e.message).orEmpty()
                Log.w(TAG, "Google Sign-In cancelled: type=${e.type}, msg=$msg", e)
                if (isConfigurationOrBlockedCancellation(msg)) {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError(formatGoogleSignInError(e, certInfo))
                    }
                } else {
                    withContext(Dispatchers.Main.immediate) { onAuthCancelled() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                logDetailedSignInFailure("Final Google Sign-In failure", t)
                withContext(Dispatchers.Main.immediate) {
                    onAuthError(formatGoogleSignInError(t, certInfo))
                }
            }
        }
    }

    private suspend fun requestGoogleCredentialWithFallbacks(
        activity: Activity,
        credentialManager: CredentialManager,
        clientId: String,
        certInfo: ApkCertFingerprints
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
        logDetailedSignInFailure(
            "Primary GetSignInWithGoogleOption failed in ${elapsedMs}ms",
            primaryError
        )

        if (primaryError is GetCredentialCancellationException) {
            if (isConfigurationOrBlockedCancellation(primaryMsg)) {
                if (hasBrowserForOAuth(activity)) {
                    return tryBrowserOAuthFallback(activity, primaryError, certInfo)
                }
                throw primaryError
            }
            if (elapsedMs >= MIN_USER_INTERACTION_MS) {
                // Genuine user dismissal after seeing the account picker.
                throw primaryError
            }
            if (hasBrowserForOAuth(activity)) {
                Log.i(TAG, "Instant cancellation (${elapsedMs}ms); falling back to Firebase OAuthProvider")
                return tryBrowserOAuthFallback(activity, primaryError, certInfo)
            }
            throw QuickAbortedCancellationException(elapsedMs, primaryMsg, primaryError)
        }

        if (shouldAttemptSecondaryOption(primaryError)) {
            val fallbackError: GetCredentialException = try {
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
            } catch (err: GetCredentialException) {
                err
            }

            logDetailedSignInFailure("Fallback GetGoogleIdOption failed", fallbackError)

            if (hasBrowserForOAuth(activity)) {
                return tryBrowserOAuthFallback(activity, fallbackError, certInfo)
            }
            throw fallbackError
        }

        if (hasBrowserForOAuth(activity)) {
            return tryBrowserOAuthFallback(activity, primaryError, certInfo)
        }

        throw primaryError
    }

    private suspend fun tryBrowserOAuthFallback(
        activity: Activity,
        credentialError: Throwable,
        certInfo: ApkCertFingerprints
    ): Credential? {
        return try {
            Log.i(
                TAG,
                "Falling back to Firebase OAuthProvider(google.com) after Credential Manager error (${credentialError::class.java.simpleName})"
            )
            val provider = OAuthProvider.newBuilder("google.com").build()
            Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
            Log.i(TAG, "Firebase OAuthProvider(google.com) sign-in succeeded")
            null
        } catch (oauthError: CancellationException) {
            throw oauthError
        } catch (oauthError: Throwable) {
            logDetailedSignInFailure("Firebase OAuthProvider(google.com) fallback failed", oauthError)
            throw ChainedSignInException(
                credentialError = credentialError,
                oauthError = oauthError,
                certInfo = certInfo
            )
        }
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

    private fun isExplicitShaOrDeveloperError(message: String): Boolean {
        if (message.isBlank()) return false
        val lower = message.lowercase()
        return lower.contains("28444") ||
            lower.contains("developer console") ||
            lower.contains("developer_error") ||
            lower.contains("caller not whitelisted") ||
            lower.contains("10:") ||
            lower.contains("[10]")
    }

    private fun isConfigurationOrBlockedCancellation(message: String): Boolean {
        if (message.isBlank()) return false
        val lower = message.lowercase()
        return isExplicitShaOrDeveloperError(message) ||
            lower.contains("not configured") ||
            lower.contains("blocked") ||
            lower.contains("sha") ||
            lower.contains("16:")
    }

    private fun logDetailedSignInFailure(stage: String, error: Throwable) {
        val code = extractErrorCode(error)
        val raw = extractRawMessage(error)
        Log.e(
            TAG,
            "$stage: exception=${error::class.java.name}, code=${code ?: "none"}, msg=$raw, cause=${error.cause?.let { "${it::class.java.simpleName}:${it.message}" } ?: "none"}",
            error
        )
    }

    private fun extractErrorCode(error: Throwable): String? = when (error) {
        is FirebaseAuthException -> error.errorCode
        is GetCredentialException -> {
            val msg = (error.errorMessage?.toString() ?: error.message).orEmpty()
            val embeddedCode = Regex("\\b(28444|10|16|12500|12501|12502|7|8)\\b").find(msg)?.value
            if (embeddedCode != null) "${error::class.java.simpleName}:$embeddedCode" else error.type
        }
        is ChainedSignInException -> {
            val c1 = extractErrorCode(error.credentialError)
            val c2 = extractErrorCode(error.oauthError)
            listOfNotNull(c1, c2).joinToString(" -> ").ifBlank { null }
        }
        else -> {
            val msg = (error.localizedMessage ?: error.message).orEmpty()
            Regex("\\b(28444|10|16|12500|12501|12502|7|8)\\b").find(msg)?.value
        }
    }

    private fun extractRawMessage(error: Throwable): String = when (error) {
        is GetCredentialException -> error.errorMessage?.toString()?.takeIf { it.isNotBlank() }
            ?: error.localizedMessage
            ?: error.message
        else -> error.localizedMessage ?: error.message
    }.orEmpty()

    internal fun formatGoogleSignInError(
        error: Throwable,
        certInfo: ApkCertFingerprints = ApkCertFingerprints(null, null)
    ): String {
        if (error is ChainedSignInException) {
            val primaryDesc = formatGoogleSignInError(error.credentialError, certInfo)
            val oauthCode = extractErrorCode(error.oauthError) ?: error.oauthError::class.java.simpleName
            val oauthMsg = extractRawMessage(error.oauthError).ifBlank { oauthCode }
            return "$primaryDesc\n\nWeb OAuth fallback also failed ($oauthCode): $oauthMsg"
        }

        val raw = extractRawMessage(error)
        val lower = raw.lowercase()
        val code = extractErrorCode(error)

        val base = when {
            isExplicitShaOrDeveloperError(raw) ->
                "Google Sign-In is not authorized for this APK's signing certificate (Error 28444 / SHA-1 mismatch). Add BOTH SHA-1 and SHA-256 to Firebase Console for package com.aistudio.mkshop.v7k2mp and update app/google-services.json."
            error is NoCredentialException || lower.contains("no credentials available") ->
                "No Google account credential could be retrieved. Ensure a Google account is signed in on this device, Google Sign-In is enabled in Firebase Authentication, and BOTH SHA-1 and SHA-256 of this APK are registered in Firebase."
            error is GetCredentialUnsupportedException || error is GetCredentialProviderConfigurationException ->
                "Google Credential Manager is unavailable or outdated on this device. Please update Google Play Services and try again."
            error is FirebaseAuthException ->
                "Firebase Authentication rejected Google Sign-In (${error.errorCode}): ${raw.ifBlank { "check Firebase Authentication Google provider configuration" }}"
            error is FirebaseException ->
                "Firebase error during Google Sign-In: ${raw.ifBlank { error::class.java.simpleName }}"
            raw.isNotBlank() -> raw
            else -> "Google Sign-In failed (${error::class.java.simpleName}). Please try again."
        }
        return formatDiagnosticError(summary = base, errorCode = code, certInfo = certInfo)
    }

    private fun formatDiagnosticError(
        summary: String,
        errorCode: String?,
        certInfo: ApkCertFingerprints
    ): String {
        val details = buildList {
            if (!errorCode.isNullOrBlank()) add("Code: $errorCode")
            if (!certInfo.sha1.isNullOrBlank()) add("APK SHA-1: ${certInfo.sha1}")
        }
        return if (details.isEmpty()) summary else "$summary\n[${details.joinToString(" | ")}]"
    }

    @Suppress("DEPRECATION")
    internal fun readApkCertificateFingerprints(context: Context): ApkCertFingerprints {
        return try {
            val pm = context.packageManager ?: return ApkCertFingerprints(null, null)
            val rawBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = pkgInfo.signingInfo
                val signers = signingInfo?.apkContentsSigners
                    ?: signingInfo?.signingCertificateHistory
                signers?.firstOrNull()?.toByteArray()
            } else {
                val pkgInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES
                )
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            }
            if (rawBytes == null) {
                ApkCertFingerprints(null, null)
            } else {
                ApkCertFingerprints(
                    sha1 = digestHex(rawBytes, "SHA-1"),
                    sha256 = digestHex(rawBytes, "SHA-256")
                )
            }
        } catch (t: Throwable) {
            Log.d(TAG, "Unable to read APK signing certificate: ${t.message}")
            ApkCertFingerprints(null, null)
        }
    }

    private fun digestHex(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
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

    internal data class ApkCertFingerprints(
        val sha1: String?,
        val sha256: String?
    )

    private class QuickAbortedCancellationException(
        val elapsedMs: Long,
        message: String,
        cause: Throwable
    ) : Exception(message, cause)

    private class ChainedSignInException(
        val credentialError: Throwable,
        val oauthError: Throwable,
        val certInfo: ApkCertFingerprints
    ) : Exception(credentialError.message, credentialError)
}
