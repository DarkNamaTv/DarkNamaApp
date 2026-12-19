package com.magickamy.liquid.core.account

import android.content.Context
import android.os.Build
import com.magickamy.liquid.utils.TokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PlatformUser(val id: String, val name: String?, val email: String?)

data class PlatformDevice(
    val id: String,
    val name: String?,
    val platform: String?,
    val createdAt: Long,
    val lastSeenAt: Long
)

/**
 * Account API client. It deliberately has its own HTTP client and never uses catalogue
 * failover or stale-cache behavior.
 */
object PlatformAccount {
    private const val BASE_URL = "https://api.magickamy.ir"
    private const val REFRESH_TOKEN_KEY = "platform_refresh"
    private const val SESSION_KEY = "platform_session"
    private const val ACCOUNT_PREFS = "platform_account"
    private const val ACCOUNT_ID_KEY = "user_id"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()
    private val refreshMutex = Mutex()
    private val sessionMutex = Mutex()

    @Volatile private var accessToken: String? = null
    @Volatile private var accessTokenExpiresAt = 0L
    @Volatile private var accessTokenOwnerId: String? = null

    private data class Session(val refreshToken: String, val userId: String?)

    fun isSignedIn(context: Context): Boolean = loadSession(context) != null

    suspend fun restoreSession(context: Context): Boolean = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            val session = loadSession(context) ?: return@withLock false
            val token = validAccessToken(context, session.userId) ?: return@withLock false
            if (session.userId.isNullOrBlank()) {
                val me = request("/v1/me", bearer = token)
                val userId = me.optString("id").takeIf { it.isNotBlank() }
                    ?: throw IOException("The account service returned no account id.")
                saveSession(context, Session(session.refreshToken, userId))
                accessTokenOwnerId = userId
            }
            true
        }
    }

    suspend fun accountId(context: Context): String? {
        if (!restoreSession(context)) return null
        return storedAccountId(context)
    }

    fun storedAccountId(context: Context): String? = loadSession(context)?.userId

    suspend fun syncRequest(context: Context, expectedAccountId: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            if (storedAccountId(context) != expectedAccountId) throw IOException("The active account changed during synchronization.")
            authenticatedRequest(context, "/v1/sync", method = "POST", body = body, expectedAccountId = expectedAccountId)
        }
    }

    suspend fun signIn(context: Context, googleAccessToken: String): PlatformUser =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
            require(googleAccessToken.isNotBlank()) { "Google did not provide an access token." }
            val body = JSONObject()
                .put("google_access_token", googleAccessToken)
                .put("device_id", DeviceIdentity.get(context))
                .put("device_name", Build.MODEL.orEmpty().take(80))
                .put("platform", "android")
            val response = request("/v1/auth/google", body)
            val refresh = response.optString("refresh_token")
            val access = response.optString("access_token")
            if (refresh.isBlank() || access.isBlank()) throw IOException("The account service returned an invalid session.")
            val user = response.optJSONObject("user")
                ?: throw IOException("The account service returned no user.")
            val userId = user.optString("id").takeIf { it.isNotBlank() }
                ?: throw IOException("The account service returned no user id.")
            saveSession(context, Session(refresh, userId))
            setAccessToken(access, response.optLong("expires_in", 900), userId)
            PlatformUser(userId, user.optNullableString("name"), user.optNullableString("email"))
            }
        }

    suspend fun devices(context: Context): List<PlatformDevice> = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            val response = authenticatedRequest(context, "/v1/devices")
            val rows = response.optJSONArray("devices")
                ?: throw IOException("The account service returned an invalid device list.")
            List(rows.length()) { index ->
                val row = rows.getJSONObject(index)
                PlatformDevice(
                    id = row.getString("id"),
                    name = row.optNullableString("name"),
                    platform = row.optNullableString("platform"),
                    createdAt = row.optLong("created_at"),
                    lastSeenAt = row.optLong("last_seen_at")
                )
            }
        }
    }

    suspend fun removeDevice(context: Context, deviceId: String): Unit = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            val encodedId = java.net.URLEncoder.encode(deviceId, Charsets.UTF_8.name())
            authenticatedRequest(context, "/v1/devices/$encodedId", method = "DELETE")
            Unit
        }
    }

    /** Permanently deletes the server account and its synced data, then clears this device's session. */
    suspend fun deleteAccount(context: Context): Unit = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            authenticatedRequest(context, "/v1/me", method = "DELETE")
            TokenStore.clearSecure(context, SESSION_KEY, REFRESH_TOKEN_KEY)
            if (!context.getSharedPreferences(ACCOUNT_PREFS, Context.MODE_PRIVATE).edit().clear().commit()) {
                throw IOException("Unable to clear the saved account identity.")
            }
            accessToken = null
            accessTokenExpiresAt = 0L
            accessTokenOwnerId = null
        }
    }

    suspend fun signOut(context: Context): Unit = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
        var failure: Exception? = null
        try {
            authenticatedRequest(context, "/v1/auth/logout", method = "POST")
        } catch (e: Exception) {
            failure = e
        } finally {
            try {
                TokenStore.clearSecure(context, SESSION_KEY, REFRESH_TOKEN_KEY)
                if (!context.getSharedPreferences(ACCOUNT_PREFS, Context.MODE_PRIVATE).edit().clear().commit()) {
                    throw IOException("Unable to clear the saved account identity.")
                }
            } catch (e: Exception) {
                if (failure == null) failure = e
            }
            accessToken = null
            accessTokenExpiresAt = 0L
            accessTokenOwnerId = null
        }
        failure?.let { throw it }
        Unit
        }
    }

    private suspend fun authenticatedRequest(
        context: Context,
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        expectedAccountId: String? = null,
    ): JSONObject {
        val token = validAccessToken(context, expectedAccountId) ?: throw IOException("Sign in to your account first.")
        return try {
            request(path, body = body, method = method, bearer = token)
        } catch (e: ApiException) {
            if (e.status != 401) throw e
            val refreshed = refreshAccessToken(context, token, expectedAccountId) ?: throw e
            request(path, body = body, method = method, bearer = refreshed)
        }
    }

    private suspend fun validAccessToken(context: Context, expectedAccountId: String? = null): String? = refreshMutex.withLock {
        val session = loadSession(context) ?: return@withLock null
        if (expectedAccountId != null && session.userId != expectedAccountId) return@withLock null
        val cached = accessToken
        if (cached != null && accessTokenOwnerId == session.userId &&
            System.currentTimeMillis() < accessTokenExpiresAt) return@withLock cached
        refreshAccessTokenLocked(context)
    }

    private suspend fun refreshAccessToken(
        context: Context,
        rejectedToken: String,
        expectedAccountId: String? = null,
    ): String? = refreshMutex.withLock {
        val session = loadSession(context) ?: return@withLock null
        if (expectedAccountId != null && session.userId != expectedAccountId) return@withLock null
        accessToken?.let {
            if (it != rejectedToken && accessTokenOwnerId == session.userId &&
                System.currentTimeMillis() < accessTokenExpiresAt) return@withLock it
        }
        refreshAccessTokenLocked(context)
    }

    private fun refreshAccessTokenLocked(context: Context): String? {
        val session = loadSession(context) ?: return null
        return try {
            val response = request("/v1/auth/refresh", JSONObject().put("refresh_token", session.refreshToken))
            val newRefresh = response.optString("refresh_token")
            val access = response.optString("access_token")
            if (newRefresh.isBlank() || access.isBlank()) throw IOException("The account service returned an invalid refresh response.")
            saveSession(context, Session(newRefresh, session.userId))
            setAccessToken(access, response.optLong("expires_in", 900), session.userId)
            access
        } catch (e: ApiException) {
            if (e.status == 401) {
                try {
                    TokenStore.clearSecure(context, SESSION_KEY, REFRESH_TOKEN_KEY)
                    context.getSharedPreferences(ACCOUNT_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
                } finally {
                    accessToken = null
                    accessTokenExpiresAt = 0L
                    accessTokenOwnerId = null
                }
                null
            } else {
                throw e
            }
        }
    }

    private fun setAccessToken(token: String, expiresInSeconds: Long, ownerId: String?) {
        accessToken = token
        accessTokenExpiresAt = System.currentTimeMillis() +
            (expiresInSeconds.coerceAtLeast(1) * 1000L) - 30_000L
        accessTokenOwnerId = ownerId
    }

    private fun loadSession(context: Context): Session? {
        val stored = TokenStore.loadSecure(context, SESSION_KEY)
        if (!stored.isNullOrBlank()) {
            return runCatching {
                val value = JSONObject(stored)
                Session(
                    refreshToken = value.getString("refresh_token"),
                    userId = value.optString("user_id").takeIf { it.isNotBlank() && it != "null" },
                )
            }.getOrNull()
        }
        val legacyRefresh = TokenStore.loadSecure(context, REFRESH_TOKEN_KEY) ?: return null
        val legacyUserId = context.getSharedPreferences(ACCOUNT_PREFS, Context.MODE_PRIVATE)
            .getString(ACCOUNT_ID_KEY, null)
        val session = Session(legacyRefresh, legacyUserId)
        saveSession(context, session)
        TokenStore.clearSecure(context, REFRESH_TOKEN_KEY)
        context.getSharedPreferences(ACCOUNT_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        return session
    }

    private fun saveSession(context: Context, session: Session) {
        val value = JSONObject()
            .put("refresh_token", session.refreshToken)
            .put("user_id", session.userId ?: JSONObject.NULL)
            .toString()
        TokenStore.saveSecure(context, SESSION_KEY, value)
    }

    private fun request(
        path: String,
        body: JSONObject? = null,
        method: String = if (body == null) "GET" else "POST",
        bearer: String? = null
    ): JSONObject {
        val builder = Request.Builder().url("$BASE_URL$path")
        if (bearer != null) builder.header("Authorization", "Bearer $bearer")
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            else -> builder.method(method, (body ?: JSONObject()).toString().toRequestBody(jsonType))
        }
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val code = runCatching { JSONObject(text).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "http_${response.code}"
                throw ApiException(response.code, code)
            }
            if (text.isBlank()) throw IOException("The account service returned an empty response.")
            return JSONObject(text)
        }
    }

    private fun JSONObject.optNullableString(key: String): String? =
        optString(key).takeIf { it.isNotBlank() && it != "null" }

    class ApiException(val status: Int, val code: String) :
        IOException("Account request failed: $code")
}
