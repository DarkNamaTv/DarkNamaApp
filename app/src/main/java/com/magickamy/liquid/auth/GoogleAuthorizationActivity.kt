package com.magickamy.liquid.auth

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

/**
 * Runs Google's native Android authorization UI outside the Compose screens.
 * Access tokens are returned only to the calling app process and are never persisted here.
 */
class GoogleAuthorizationActivity : ComponentActivity() {
    private lateinit var authorizationLauncher: androidx.activity.result.ActivityResultLauncher<IntentSenderRequest>

    companion object {
        const val EXTRA_SCOPES = "google_auth_scopes"
        const val EXTRA_ACCESS_TOKEN = "google_auth_access_token"
        const val EXTRA_GRANTED_SCOPES = "google_auth_granted_scopes"
        const val EXTRA_ERROR = "google_auth_error"

        fun createIntent(context: Context, scopes: List<String>): Intent =
            Intent(context, GoogleAuthorizationActivity::class.java)
                .putExtra(EXTRA_SCOPES, scopes.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authorizationLauncher = registerForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { activityResult ->
            val data = activityResult.data
            if (activityResult.resultCode != RESULT_OK || data == null) {
                finishWithError("Google authorization was cancelled.")
            } else {
                try {
                    val result = Identity.getAuthorizationClient(this)
                        .getAuthorizationResultFromIntent(data)
                    finishWithResult(result.accessToken, result.grantedScopes)
                } catch (error: Exception) {
                    finishWithError(error.message ?: "Google authorization failed.")
                }
            }
        }
        if (savedInstanceState != null) return

        val scopes = intent.getStringArrayExtra(EXTRA_SCOPES)
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (scopes.isEmpty()) {
            finishWithError("No Google permissions were requested.")
            return
        }

        val request = AuthorizationRequest.builder()
            .setRequestedScopes(scopes.map(::Scope))
            .build()

        Identity.getAuthorizationClient(this).authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pending = result.pendingIntent
                    if (pending == null) {
                        finishWithError("Google authorization requires a resolution, but none was returned.")
                    } else {
                        try {
                            authorizationLauncher.launch(
                                IntentSenderRequest.Builder(pending.intentSender).build()
                            )
                        } catch (e: Exception) {
                            finishWithError(e.message ?: "Could not open Google authorization.")
                        }
                    }
                } else {
                    finishWithResult(result.accessToken, result.grantedScopes)
                }
            }
            .addOnFailureListener { error ->
                finishWithError(error.message ?: "Google authorization failed.")
            }
    }

    private fun finishWithResult(accessToken: String?, scopes: List<String>?) {
        if (accessToken.isNullOrBlank()) {
            finishWithError("Google did not return an access token.")
            return
        }
        setResult(RESULT_OK, Intent()
            .putExtra(EXTRA_ACCESS_TOKEN, accessToken)
            .putExtra(EXTRA_GRANTED_SCOPES, scopes?.toTypedArray() ?: emptyArray()))
        finish()
    }

    private fun finishWithError(message: String) {
        setResult(RESULT_CANCELED, Intent().putExtra(EXTRA_ERROR, message))
        finish()
    }
}
