package app.pbdrecorder.sync

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Google sign-in for Sheets access using Google Play services' Authorization API.
 * Scope drive.file = the app can only see the spreadsheet it creates, nothing
 * else in your Drive.
 */
object GoogleAuth {
    private val scopes = listOf(
        Scope("https://www.googleapis.com/auth/drive.file"),
        Scope("email"),
    )

    fun request(email: String?): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(scopes)
            .apply { if (!email.isNullOrBlank()) setAccount(Account(email, "com.google")) }
            .build()

    /** May return a result that needs the user (hasResolution) the first time. */
    suspend fun authorize(context: Context, email: String?): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(request(email)).await()

    fun resultFromIntent(context: Context, data: Intent?): AuthorizationResult =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)

    /** Forget a token Google rejected, so the next authorize() gets a fresh one. */
    suspend fun clearToken(context: Context, token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
    }

    @Suppress("DEPRECATION")
    fun emailOf(result: AuthorizationResult): String? =
        runCatching { result.toGoogleSignInAccount()?.email }.getOrNull()
}
