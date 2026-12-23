package com.magickamy.liquid.utils

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AccountScopedFilesTest {
    @Test
    fun anonymousAndAuthenticatedAccountFilesRemainSeparateAcrossAccountSwitches() {
        val root = Files.createTempDirectory("darknama-account-files").toFile()
        try {
            val anonymous = AccountScopedFiles.file(root, "favorites.json", null)
            val accountA = AccountScopedFiles.file(root, "favorites.json", "account-a")
            val accountB = AccountScopedFiles.file(root, "favorites.json", "account-b")

            assertNotEquals(anonymous.absolutePath, accountA.absolutePath)
            assertNotEquals(accountA.absolutePath, accountB.absolutePath)
            assertTrue(accountA.parentFile!!.isDirectory)
            assertTrue(accountB.parentFile!!.isDirectory)
            assertTrue(anonymous.parentFile == root)

            anonymous.writeText("local-only")
            accountA.writeText("account-a")
            assertFalse(accountB.exists())
            assertTrue(anonymous.readText() == "local-only")
            assertTrue(accountA.readText() == "account-a")
        } finally {
            root.deleteRecursively()
        }
    }
}
