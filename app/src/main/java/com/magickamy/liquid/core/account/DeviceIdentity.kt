package com.magickamy.liquid.core.account

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
            val existing = if (file.exists()) {
                AtomicFile(file).openRead().bufferedReader().use { it.readText().trim() }
            } else null
            val id = existing?.takeIf {
                runCatching { UUID.fromString(it).toString().equals(it, ignoreCase = true) }.getOrDefault(false)
            }
                ?: UUID.randomUUID().toString().also {
                    file.writeTextAtomically(it)
                }
            cached = id
            return id
        }
    }

    private fun File.writeTextAtomically(value: String) {
        val atomic = AtomicFile(this)
        var stream: FileOutputStream? = null
        try {
            stream = atomic.startWrite()
            stream.write(value.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
            stream = null
        } catch (e: Exception) {
            stream?.let(atomic::failWrite)
            throw IOException("Unable to persist this installation's device id.", e)
        }
    }
}
