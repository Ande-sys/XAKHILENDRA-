package com.example.data.auth

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.firebase.FirebaseProvider
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

private const val TAG = "Auth"

sealed interface AuthResult {
    data class Success(val user: FirebaseUser) : AuthResult
    data object Cancelled : AuthResult
    data class Failure(val message: String) : AuthResult
}

class AuthRepository(private val appContext: Context) {

    private val auth get() = FirebaseProvider.auth
    private val firestore get() = FirebaseProvider.firestore(appContext)

    val currentUser: FirebaseUser? get() = auth.currentUser

    fun observeAuthUser(): Flow<FirebaseUser?> = callbackFlow {
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /**
     * Silent auto sign-in using a single-option GetGoogleIdOption request.
     */
    suspend fun attemptSilentSignIn(activityContext: Context): AuthResult {
        auth.currentUser?.let {
            updatePresence(it, online = true)
            return AuthResult.Success(it)
        }
        val webClientId = resolveWebClientId(activityContext) ?: return AuthResult.Cancelled
        val credentialManager = CredentialManager.create(activityContext)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        return try {
            val response = credentialManager.getCredential(activityContext, request)
            signInWithCredentialResponse(response.credential)
        } catch (_: NoCredentialException) {
            AuthResult.Cancelled
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Silent Google Sign-In cancelled.", e)
            AuthResult.Cancelled
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Silent Google Sign-In skipped: ${e.message}")
            AuthResult.Cancelled
        } catch (e: Exception) {
            Log.w(TAG, "Silent Google Sign-In error: ${e.message}")
            AuthResult.Cancelled
        }
    }

    /**
     * Interactive Google Sign-In using a single-option GetSignInWithGoogleOption request.
     */
    suspend fun signInWithGoogle(activityContext: Context): AuthResult {
        val webClientId = resolveWebClientId(activityContext)
            ?: return AuthResult.Failure("Firebase Google Sign-In client ID is missing in configuration.")
        val credentialManager = CredentialManager.create(activityContext)
        val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val response = credentialManager.getCredential(activityContext, request)
            signInWithCredentialResponse(response.credential)
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In was cancelled by user or play services config.", e)
            AuthResult.Cancelled
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google Sign-In credential error", e)
            AuthResult.Failure(e.errorMessage?.toString() ?: "Unable to complete Google Sign-In.")
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected sign-in error", e)
            AuthResult.Failure(e.localizedMessage ?: "Sign-in failed. Please try again.")
        }
    }

    private suspend fun signInWithCredentialResponse(credential: androidx.credentials.Credential): AuthResult {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            val result = auth.signInWithCredential(firebaseCred).await()
            val user = result.user ?: return AuthResult.Failure("Sign-in succeeded but user is null.")
            updatePresence(user, online = true)
            return AuthResult.Success(user)
        }
        return AuthResult.Failure("Unsupported credential type returned.")
    }

    suspend fun updatePresence(user: FirebaseUser, online: Boolean) {
        runCatching {
            val displayName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: "Trader"
            val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "X"
            val payload = mapOf(
                "uid" to user.uid,
                "displayName" to displayName.take(80),
                "avatarInitial" to initial,
                "online" to online,
                "lastSeenAt" to Timestamp.now()
            )
            firestore.collection("publicProfiles")
                .document(user.uid)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { e ->
            Log.w(TAG, "Presence sync deferred: ${e.message}")
        }
    }

    suspend fun signOut(activityContext: Context) {
        auth.currentUser?.let { updatePresence(it, online = false) }
        auth.signOut()
        runCatching {
            CredentialManager.create(activityContext)
                .clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private fun resolveWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId == 0) return null
        return context.getString(resId).takeIf { it.isNotBlank() }
    }
}
