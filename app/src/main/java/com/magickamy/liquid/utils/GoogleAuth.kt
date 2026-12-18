package com.magickamy.liquid.utils

import android.content.Context
import com.magickamy.liquid.BuildConfig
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

/**
 * Google OAuth device flow for TVs: the TV shows a short code, you approve it on your phone,
 * and the TV receives your name and photo. The ID token is exchanged for a DarkNama session;
 * the Google refresh token is retained only for separately requested Google features.
 */
object GoogleAuth {
    private const val DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"

    // Google's TV (device) flow rejects the hidden "drive.appdata" folder scope with
    // "invalid_scope". "drive.file" works and only reaches files this app created itself.
    private const val SCOPES = "openid email profile " +
        "https://www.googleapis.com/auth/youtube.readonly"
    private const val PREFS = "launcher_google"

    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedTokenExpiry = 0L

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    /** False when the build has no OAuth client (see the setup steps). */
    val isConfigured: Boolean
        get() = BuildConfig.GOOGLE_CLIENT_ID.isNotBlank() && BuildConfig.GOOGLE_CLIENT_SECRET.isNotBlank()

    /** Step 1: ask Google for the code to show on screen. Throws with a readable message. */
    suspend fun requestCode(): GoogleDeviceCode = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("client_id", BuildConfig.GOOGLE_CLIENT_ID)
            .add("scope", SCOPES)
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

    /** Step 2: wait until the code is approved on another device. Returns null if it expired or was denied. */
    suspend fun awaitAuthorization(context: Context, code: GoogleDeviceCode): GoogleAuthorization? {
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
                    result.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                        TokenStore.save(context, "google_refresh", it)
                    }
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("scopes", result.optString("scope")).apply()
                    cachedToken = token
                    cachedTokenExpiry = System.currentTimeMillis() + result.optLong("expires_in", 3600) * 1000L - 60_000L
                    val profile = withContext(Dispatchers.IO) { fetchProfile(token) } ?: return null
                    val idToken = result.optString("id_token").takeIf { it.isNotBlank() }
                    return GoogleAuthorization(profile, token, idToken)
                }
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                else -> return null // access_denied, expired_token, ...
            }
        }
        return null
    }

    suspend fun awaitProfile(context: Context, code: GoogleDeviceCode): GoogleProfile? =
        awaitAuthorization(context, code)?.profile

    /** Scopes the user actually approved (they can untick some on Google's consent screen). */
    fun hasScope(context: Context, fragment: String): Boolean =
        (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("scopes", "") ?: "").contains(fragment) &&
            TokenStore.load(context, "google_refresh") != null

    fun hasDrive(context: Context) = hasScope(context, "drive.file")
    fun hasYouTube(context: Context) = hasScope(context, "youtube.readonly")

    /** A valid access token from the stored refresh token, or null when signed out / revoked. Blocking. */
    fun accessToken(context: Context): String? {
        val now = System.currentTimeMillis()
        cachedToken?.let { if (now < cachedTokenExpiry) return it }
        val refresh = TokenStore.load(context, "google_refresh") ?: return null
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
                // The user revoked access or the test-mode token expired: forget it.
                if (json.optString("error") == "invalid_grant") signOut(context)
                null
            } else {
                cachedToken = token
                cachedTokenExpiry = now + json.optLong("expires_in", 3600) * 1000L - 60_000L
                token
            }
        } catch (_: Exception) {
            null
        }
    }

    fun signOut(context: Context) {
        cachedToken = null
        cachedTokenExpiry = 0L
        TokenStore.clear(context, "google_refresh")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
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
                // Ask Google for a crisper square crop than the default 96px.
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
