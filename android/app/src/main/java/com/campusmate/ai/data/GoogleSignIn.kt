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

    fun signOut() {
        try { FirebaseAuth.getInstance().signOut() } catch (_: Exception) {}
    }
}
