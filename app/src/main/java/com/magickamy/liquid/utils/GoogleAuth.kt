package com.magickamy.liquid.utils

import android.accounts.Account
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.magickamy.liquid.BuildConfig
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GoogleProfile(val name: String, val givenName: String, val email: String, val pictureUrl: String)

data class GoogleAuthorization(val profile: GoogleProfile, val accessToken: String, val idToken: String?)

data class GoogleDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

/** Google device authorization for Android TV and limited-input devices. */
object GoogleAuth {
    var youtubeGrantVersion by mutableIntStateOf(0)
        private set

    private const val DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"
    private const val BASIC_SCOPES = "openid email profile"
    private const val YOUTUBE_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val PREFS = "launcher_google"
    private const val BASE_REFRESH_KEY = "google_refresh"
    private const val YOUTUBE_REFRESH_KEY = "google_youtube_refresh"
    private const val BASE_SCOPES_KEY = "base_scopes"
    private const val YOUTUBE_SCOPES_KEY = "youtube_scopes"
    private const val ANDROID_YOUTUBE_GRANTED_KEY = "android_youtube_granted"
    private const val LEGACY_SCOPES_KEY = "scopes"

    @Volatile private var cachedBaseToken: String? = null
    @Volatile private var cachedBaseTokenExpiry = 0L
    @Volatile private var cachedYouTubeToken: String? = null
    @Volatile private var cachedYouTubeTokenExpiry = 0L

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean
        get() = BuildConfig.GOOGLE_CLIENT_ID.isNotBlank() && BuildConfig.GOOGLE_CLIENT_SECRET.isNotBlank()

    /** Basic account sign-in never asks for YouTube or other API permissions. */
    suspend fun requestCode(): GoogleDeviceCode = requestCode(BASIC_SCOPES)

    /** Called only when the user explicitly enables YouTube features. */
    suspend fun requestYouTubeCode(): GoogleDeviceCode = requestCode(YOUTUBE_SCOPE)

    private suspend fun requestCode(scopes: String): GoogleDeviceCode = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("client_id", BuildConfig.GOOGLE_CLIENT_ID)
            .add("scope", scopes)
            .build()
        val json = post(DEVICE_CODE_URL, body)
        if (json.has("error")) error(json.optString("error_description", json.getString("error")))
        GoogleDeviceCode(
            deviceCode = json.getString("device_code"),
            userCode = json.getString("user_code"),
            verificationUrl = json.optString("verification_url", "https://www.google.com/device"),
            expiresInSeconds = json.optInt("expires_in", 900),
            intervalSeconds = json.optInt("interval", 5).coerceAtLeast(3)
        )
    }

    private data class TokenResult(
        val accessToken: String,
        val refreshToken: String,
        val scopes: String,
        val idToken: String?,
        val expiresInSeconds: Long
    )

    private suspend fun awaitToken(code: GoogleDeviceCode): TokenResult? {
        var interval = code.intervalSeconds
        val deadline = System.currentTimeMillis() + code.expiresInSeconds * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(interval * 1000L)
            val result = withContext(Dispatchers.IO) {
                try {
                    val body = FormBody.Builder()
                        .add("client_id", BuildConfig.GOOGLE_CLIENT_ID)
                        .add("client_secret", BuildConfig.GOOGLE_CLIENT_SECRET)
                        .add("device_code", code.deviceCode)
                        .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                        .build()
                    post(TOKEN_URL, body)
                } catch (_: Exception) {
                    null
                }
            } ?: continue
            when (result.optString("error")) {
                "" -> {
                    val token = result.optString("access_token")
                    if (token.isBlank()) return null
                    return TokenResult(
                        accessToken = token,
                        refreshToken = result.optString("refresh_token"),
                        scopes = result.optString("scope"),
                        idToken = result.optString("id_token").takeIf { it.isNotBlank() },
                        expiresInSeconds = result.optLong("expires_in", 3600L).coerceAtLeast(1L)
                    )
                }
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                else -> return null
            }
        }
        return null
    }

    suspend fun awaitAuthorization(context: Context, code: GoogleDeviceCode): GoogleAuthorization? {
        val token = awaitToken(code) ?: return null
        val profile = withContext(Dispatchers.IO) { fetchProfile(token.accessToken) } ?: return null
        migrateLegacyYouTubeGrant(context)
        if (token.refreshToken.isNotBlank()) TokenStore.save(context, BASE_REFRESH_KEY, token.refreshToken)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(BASE_SCOPES_KEY, token.scopes)
            .remove(LEGACY_SCOPES_KEY)
            .apply()
        cachedBaseToken = token.accessToken
        cachedBaseTokenExpiry = System.currentTimeMillis() + token.expiresInSeconds * 1000L - 60_000L
        return GoogleAuthorization(profile, token.accessToken, token.idToken)
    }

    /** Stores YouTube credentials separately; they can never replace the account sign-in token. */
    suspend fun awaitYouTubeAuthorization(context: Context, code: GoogleDeviceCode): Boolean {
        val token = awaitToken(code) ?: return false
        if (!token.scopes.split(' ').contains(YOUTUBE_SCOPE) || token.refreshToken.isBlank()) return false
        TokenStore.save(context, YOUTUBE_REFRESH_KEY, token.refreshToken)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(YOUTUBE_SCOPES_KEY, token.scopes)
            .apply()
        cachedYouTubeToken = token.accessToken
        cachedYouTubeTokenExpiry = System.currentTimeMillis() + token.expiresInSeconds * 1000L - 60_000L
        youtubeGrantVersion++
        return true
    }

    /** Preserve grants created by older releases before replacing their combined refresh token. */
    private fun migrateLegacyYouTubeGrant(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldScopes = prefs.getString(LEGACY_SCOPES_KEY, "") ?: ""
        if (oldScopes.contains(YOUTUBE_SCOPE) && TokenStore.load(context, YOUTUBE_REFRESH_KEY) == null) {
            TokenStore.load(context, BASE_REFRESH_KEY)?.let {
                TokenStore.save(context, YOUTUBE_REFRESH_KEY, it)
                prefs.edit().putString(YOUTUBE_SCOPES_KEY, oldScopes).apply()
                youtubeGrantVersion++
            }
        }
    }

    fun hasYouTube(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!DeviceUtils.isTv(context)) return prefs.getBoolean(ANDROID_YOUTUBE_GRANTED_KEY, false)
        val dedicated = TokenStore.load(context, YOUTUBE_REFRESH_KEY) != null &&
            (prefs.getString(YOUTUBE_SCOPES_KEY, "") ?: "").contains(YOUTUBE_SCOPE)
        val legacy = TokenStore.load(context, BASE_REFRESH_KEY) != null &&
            (prefs.getString(LEGACY_SCOPES_KEY, "") ?: "").contains(YOUTUBE_SCOPE)
        return dedicated || legacy
    }

    /** Revoke the optional YouTube grant at Google before removing its local credentials. */
    suspend fun disconnectYouTube(context: Context): Boolean = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!DeviceUtils.isTv(context)) {
            if (prefs.getBoolean(ANDROID_YOUTUBE_GRANTED_KEY, false)) {
                val email = ProfileStore.googleEmail(context)
                if (email.isBlank()) return@withContext false
                try {
                    Identity.getAuthorizationClient(context).revokeAccess(
                        RevokeAccessRequest.builder()
                            .setAccount(Account(email, "com.google"))
                            .setScopes(listOf(Scope(YOUTUBE_SCOPE)))
                            .build()
                    ).awaitResult()
                } catch (_: Exception) { return@withContext false }
            }
            cachedYouTubeToken = null
            cachedYouTubeTokenExpiry = 0L
            prefs.edit().remove(ANDROID_YOUTUBE_GRANTED_KEY).remove(YOUTUBE_SCOPES_KEY).apply()
            youtubeGrantVersion++
            return@withContext true
        }
        val legacyScopes = prefs.getString(LEGACY_SCOPES_KEY, "") ?: ""
        val dedicatedRefresh = TokenStore.load(context, YOUTUBE_REFRESH_KEY)
        val legacyCombinedGrant = dedicatedRefresh == null && legacyScopes.split(' ').contains(YOUTUBE_SCOPE)
        val refreshToken = dedicatedRefresh ?: if (legacyCombinedGrant) {
            TokenStore.load(context, BASE_REFRESH_KEY)
        } else null

        if (refreshToken != null) {
            val revokeBody = FormBody.Builder().add("token", refreshToken).build()
            val request = Request.Builder()
                .url("https://oauth2.googleapis.com/revoke")
                .post(revokeBody)
                .build()
            val revoked = try {
                client.newCall(request).execute().use { it.isSuccessful }
            } catch (_: Exception) {
                false
            }
            if (!revoked) return@withContext false
        }

        cachedYouTubeToken = null
        cachedYouTubeTokenExpiry = 0L
        TokenStore.clear(context, YOUTUBE_REFRESH_KEY)
        val editor = prefs.edit().remove(YOUTUBE_SCOPES_KEY)
            .putString(LEGACY_SCOPES_KEY,
                legacyScopes.split(' ').filter { it != YOUTUBE_SCOPE }.joinToString(" "))
        if (legacyCombinedGrant) {
            // The old release used one refresh token for both scopes. Revoking it also
            // revokes basic Google sign-in, so remove that local grant as well.
            TokenStore.clear(context, BASE_REFRESH_KEY)
            editor.remove(BASE_SCOPES_KEY).remove(LEGACY_SCOPES_KEY)
            cachedBaseToken = null
            cachedBaseTokenExpiry = 0L
        }
        editor.apply()
        youtubeGrantVersion++
        true
    }

    /** Base identity token used to establish the Liquid account session. */
    fun accessToken(context: Context): String? =
        refreshedAccessToken(context, BASE_REFRESH_KEY, youtube = false)

    /** YouTube-only token used by YouTube Data API calls. */
    suspend fun youtubeAccessToken(context: Context): String? {
        if (!DeviceUtils.isTv(context)) {
            if (!hasYouTube(context)) return null
            return try {
                val result = Identity.getAuthorizationClient(context).authorize(
                    AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(YOUTUBE_SCOPE))).build()
                ).awaitResult()
                if (result.hasResolution() || !result.grantedScopes.contains(YOUTUBE_SCOPE)) {
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .remove(ANDROID_YOUTUBE_GRANTED_KEY).apply()
                    youtubeGrantVersion++
                    null
                } else result.accessToken?.takeIf { it.isNotBlank() }
            } catch (_: Exception) { null }
        }
        if (TokenStore.load(context, YOUTUBE_REFRESH_KEY) != null) {
            return refreshedAccessToken(context, YOUTUBE_REFRESH_KEY, youtube = true)
        }
        val legacyScopes = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(LEGACY_SCOPES_KEY, "") ?: ""
        return if (legacyScopes.contains(YOUTUBE_SCOPE)) {
            refreshedAccessToken(context, BASE_REFRESH_KEY, youtube = true)
        } else null
    }

    private fun refreshedAccessToken(context: Context, tokenKey: String, youtube: Boolean): String? {
        val now = System.currentTimeMillis()
        val cached = if (youtube) cachedYouTubeToken else cachedBaseToken
        val expiry = if (youtube) cachedYouTubeTokenExpiry else cachedBaseTokenExpiry
        if (cached != null && now < expiry) return cached
        val refresh = TokenStore.load(context, tokenKey) ?: return null
        return try {
            val body = FormBody.Builder()
                .add("client_id", BuildConfig.GOOGLE_CLIENT_ID)
                .add("client_secret", BuildConfig.GOOGLE_CLIENT_SECRET)
                .add("refresh_token", refresh)
                .add("grant_type", "refresh_token")
                .build()
            val json = post(TOKEN_URL, body)
            val token = json.optString("access_token")
            if (token.isBlank()) {
                if (json.optString("error") == "invalid_grant") {
                    TokenStore.clear(context, tokenKey)
                    val scopeKey = if (youtube) YOUTUBE_SCOPES_KEY else BASE_SCOPES_KEY
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(scopeKey).apply()
                    if (youtube) {
                        cachedYouTubeToken = null
                        cachedYouTubeTokenExpiry = 0L
                        youtubeGrantVersion++
                    } else {
                        cachedBaseToken = null
                        cachedBaseTokenExpiry = 0L
                    }
                }
                null
            } else {
                val newExpiry = now + json.optLong("expires_in", 3600L) * 1000L - 60_000L
                if (youtube) {
                    cachedYouTubeToken = token
                    cachedYouTubeTokenExpiry = newExpiry
                } else {
                    cachedBaseToken = token
                    cachedBaseTokenExpiry = newExpiry
                }
                token
            }
        } catch (_: Exception) {
            null
        }
    }

    fun signOut(context: Context) {
        cachedBaseToken = null
        cachedBaseTokenExpiry = 0L
        cachedYouTubeToken = null
        cachedYouTubeTokenExpiry = 0L
        TokenStore.clear(context, BASE_REFRESH_KEY)
        TokenStore.clear(context, YOUTUBE_REFRESH_KEY)
        youtubeGrantVersion++
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    suspend fun mobileProfile(accessToken: String): GoogleProfile? = withContext(Dispatchers.IO) {
        fetchProfile(accessToken)
    }

    fun acceptMobileYouTubeAuthorization(context: Context, accessToken: String) {
        cachedYouTubeToken = accessToken
        cachedYouTubeTokenExpiry = 0L
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(ANDROID_YOUTUBE_GRANTED_KEY, true).apply()
        youtubeGrantVersion++
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
        addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
    }

    private fun fetchProfile(accessToken: String): GoogleProfile? = try {
        val request = Request.Builder().url(USERINFO_URL)
            .header("Authorization", "Bearer $accessToken").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val o = JSONObject(response.body?.string() ?: return null)
            val name = o.optString("name")
            GoogleProfile(
                name = name,
                givenName = o.optString("given_name").ifBlank { name.substringBefore(' ') },
                email = o.optString("email"),
                pictureUrl = o.optString("picture").replace(Regex("=s\\d+-c"), "=s256-c")
            )
        }
    } catch (_: Exception) {
        null
    }

    private fun post(url: String, body: FormBody): JSONObject =
        client.newCall(Request.Builder().url(url).post(body).build()).execute().use {
            JSONObject(it.body?.string() ?: "{}")
        }
}
