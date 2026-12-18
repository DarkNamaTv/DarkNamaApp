package com.magickamy.liquid.utils

import java.io.File
import java.security.MessageDigest

internal object AccountScopedFiles {
    fun file(filesDir: File, name: String, accountId: String?): File {
        val directory = if (accountId == null) {
            filesDir
        } else {
            val key = MessageDigest.getInstance("SHA-256")
                .digest(accountId.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            File(File(filesDir, "platform_accounts"), key)
        }
        if (directory != filesDir && !directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            error("Unable to create account-scoped storage.")
        }
        return File(directory, name)
    }
}
