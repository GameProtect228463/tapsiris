package com.TJPK.tapsiris.data.remote

import android.content.Context
import androidx.credentials.*
import com.TJPK.tapsiris.BuildConfig
import com.google.android.libraries.identity.googleid.*

object GoogleSignIn {
    private suspend fun token(context: Context): String {
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT_ID)
            .setNonce(Session.nonce()).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(context).getCredential(context, request).credential
        require(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }

    suspend fun signIn(context: Context) = runCatching {
        Session.google(token(context)).getOrThrow()
    }

    suspend fun link(context: Context) = runCatching {
        Session.link(token(context))
    }

    suspend fun clear(context: Context) =
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
}
