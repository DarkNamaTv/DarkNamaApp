package com.magickamy.liquid.utils

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.magickamy.liquid.HomeButtonService

/**
 * The two ways DarkNama can act as the TV's home screen: being Android's default home app, or,
 * where the TV does not allow that (Google TV), catching the remote's Home button with
 * [HomeButtonService].
 */
object HomeAppControl {
    fun isDefaultHome(context: Context): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    fun isHomeButtonEnabled(context: Context): Boolean {
        val service = ComponentName(context, HomeButtonService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == service }
    }

    fun actsAsHome(context: Context): Boolean = isDefaultHome(context) || isHomeButtonEnabled(context)

    /** Android 10+ "make this your home app" prompt, or null when the TV does not offer it. */
    fun roleRequest(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roles = context.getSystemService(RoleManager::class.java) ?: return null
        if (!roles.isRoleAvailable(RoleManager.ROLE_HOME) || roles.isRoleHeld(RoleManager.ROLE_HOME)) return null
        return roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
    }

    fun openHomeSettings(context: Context): Boolean = open(context, Settings.ACTION_HOME_SETTINGS)

    fun openAccessibilitySettings(context: Context): Boolean =
        open(context, Settings.ACTION_ACCESSIBILITY_SETTINGS) || open(context, Settings.ACTION_SETTINGS)

    private fun open(context: Context, action: String): Boolean = try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }
}
