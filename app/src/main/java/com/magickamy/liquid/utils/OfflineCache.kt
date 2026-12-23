package com.magickamy.liquid.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.security.MessageDigest

/**
 * The app's memory of the last data it received (catalogue pages, channel lists, YouTube rows), kept
 * in the app's private files so it survives restarts and is never cleared by the system. When the
 * network is down or a request fails, the newest saved copy is shown instead of an error.
 * (Poster and thumbnail pictures are kept separately by the image loader's disk cache.)
 */
object OfflineCache {
    private const val MAX_BYTES = 120L * 1024 * 1024
    @Volatile private var dir: File? = null
    @Volatile private var connectivity: ConnectivityManager? = null
    @Volatile private var writes = 0

    fun init(context: Context) {
        if (dir != null) return
        val app = context.applicationContext
        dir = File(app.filesDir, "offline_cache").apply { mkdirs() }
        connectivity = app.getSystemService(ConnectivityManager::class.java)
    }

    /** A stable key for a request URL. The host is ignored, so the same page saved from one
     * server is found again after the app fails over to another. */
    fun keyForUrl(url: String): String {
        val parsed = url.toHttpUrlOrNull()
        return sha256(if (parsed != null) parsed.encodedPath + "?" + (parsed.encodedQuery ?: "") else url)
    }

    fun key(raw: String): String = sha256(raw)

    fun read(key: String): String? = try {
        dir?.let { File(it, key).takeIf { f -> f.isFile }?.readText() }?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    fun delete(key: String) {
        try { dir?.let { File(it, key).delete() } } catch (_: Exception) { }
    }

    fun write(key: String, body: String) {
        val folder = dir ?: return
        try {
            val target = File(folder, key)
            val temp = File(folder, "$key.tmp")
            temp.writeText(body)
            if (!temp.renameTo(target)) { target.delete(); temp.renameTo(target) }
            if (++writes % 25 == 0) prune(folder)
        } catch (_: Exception) {
        }
    }

    /** False when the device has no network at all (the app then goes straight to saved data). */
    fun isOnline(): Boolean = try {
        val manager = connectivity ?: return true
        val network = manager.activeNetwork ?: return false
        manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) {
        true
    }

    private fun prune(folder: File) {
        val files = folder.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_BYTES * 8 / 10) break
            total -= file.length()
            file.delete()
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
