package com.dark.darknama.core.account

import android.content.Context
import java.io.File
import java.util.UUID

/**
 * Random per-install device id. Stored in noBackupFilesDir so a restored backup or a
 * device-to-device transfer never makes two devices share one id.
 */
object DeviceIdentity {
    @Volatile private var cached: String? = null

    fun get(context: Context): String {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val file = File(context.noBackupFilesDir, "device_id")
            val existing = runCatching { file.readText().trim() }.getOrNull()
            val id = if (!existing.isNullOrEmpty()) existing else UUID.randomUUID().toString().also {
                runCatching { file.writeText(it) }
            }
            cached = id
            return id
        }
    }
}
