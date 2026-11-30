package com.campusmate.ai.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.campusmate.ai.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

/**
 * Google login: Credential Manager (account picker) -> Firebase Auth -> Firebase ID token,
 * which the FastAPI backend verifies at POST /auth/google.
 */
object GoogleSignIn {
    class NotConfigured(msg: String) : Exception(msg)

    suspend fun getFirebaseIdToken(activityContext: Context): String {
        if (BuildConfig.WEB_CLIENT_ID.isBlank() || BuildConfig.WEB_CLIENT_ID.startsWith("REPLACE")) {
            throw NotConfigured("Set GOOGLE_WEB_CLIENT_ID in gradle.properties and add google-services.json")
        }
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(BuildConfig.WEB_CLIENT_ID)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val result = CredentialManager.create(activityContext).getCredential(activityContext, request)
        val cred = result.credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalStateException("Unexpected credential type")
        }
        val googleToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
        val fbUser = try {
            FirebaseAuth.getInstance()
                .signInWithCredential(GoogleAuthProvider.getCredential(googleToken, null)).await().user
        } catch (e: IllegalStateException) {
            throw NotConfigured("Firebase isn't configured: add google-services.json to app/")
        }
        return fbUser?.getIdToken(true)?.await()?.token ?: throw IllegalStateException("No Firebase token")
    }

    /** Turns low-level Credential Manager / Firebase failures into messages a student can act on. */
    fun friendlyError(e: Throwable): String {
        val raw = e.message.orEmpty()
        return when {
            e is androidx.credentials.exceptions.NoCredentialException ->
                "No Google account found on this phone. Add one in Settings > Accounts, then try again."
            e is androidx.credentials.exceptions.GetCredentialProviderConfigurationException ->
                "Google Play services is missing or out of date. Update it from the Play Store and try again."
            e is androidx.credentials.exceptions.GetCredentialInterruptedException ->
                "Sign-in was interrupted. Please try again."
            "28444" in raw || "Developer console" in raw ->
                "Google sign-in isn't set up for this build yet. Please use email and password for now, or contact support."
            e is java.io.IOException || e is java.net.UnknownHostException ||
                e is com.google.firebase.FirebaseNetworkException || "network" in raw.lowercase() ->
                "No internet connection. Check your network and try again."
            e is com.google.firebase.auth.FirebaseAuthInvalidCredentialsException ->
                "Google sign-in was rejected. Please try again."
            e is com.google.firebase.auth.FirebaseAuthException ->
                "Could not sign you in with Google. Please try again."
            else -> "Google sign-in failed. Please try again or use email and password."
        }
    }

    fun signOut() {
        try { FirebaseAuth.getInstance().signOut() } catch (_: Exception) {}
    }
}
