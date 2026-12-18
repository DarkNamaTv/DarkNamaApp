package com.magickamy.liquid.data.repository

import android.content.Context
import com.magickamy.liquid.utils.OfflineCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

open class BaseRepository(context: Context) {
    // Timeouts are per attempt; callTimeout caps the complete failover (including probes).
    protected val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .addInterceptor(ApiFailoverInterceptor(ServerSettingsRepository.get(context), ServerSwitchEvents::announce))
        .build()

    protected val API_KEY = ApiConfig.KEY

    init { OfflineCache.init(context) }

    /**
     * Fetches a catalogue page and remembers it. With no network, or when the request fails, the
     * last saved copy of the same page is returned instead, so lists, posters and titles still show.
     */
    protected suspend fun executeRequest(
        primaryUrl: String,
        requestBuilder: (String) -> Request
    ): String = withContext(Dispatchers.IO) {
        val key = OfflineCache.keyForUrl(primaryUrl)
        if (!OfflineCache.isOnline()) OfflineCache.read(key)?.let { return@withContext it }
        try {
            val request = requestBuilder(primaryUrl).newBuilder()
                .tag(CatalogueApiCall::class.java, CatalogueApiCall)
                .build()
            val body = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Catalogue API returned HTTP ${response.code}")
                response.body?.string()?.takeIf { it.isNotBlank() }
                    ?: throw IOException("Empty catalogue API response")
            }
            OfflineCache.write(key, body)
            body
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            OfflineCache.read(key) ?: throw e
        }
    }
}
