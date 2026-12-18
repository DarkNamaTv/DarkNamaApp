package com.magickamy.liquid.utils

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import com.magickamy.liquid.core.sync.SyncRecorder

/**
 * The launcher profile: either a Google account (name + photo, via [GoogleAuth]) or, when not
 * signed in, a local display name. Only the name, e-mail and photo URL are kept - no tokens.
 */
object ProfileStore {
    var changes by mutableIntStateOf(0)
        private set
    private const val PREFS = "launcher_profile"
    private const val KEY_NAME = "display_name"
    private const val KEY_G_NAME = "google_name"
    private const val KEY_G_GIVEN = "google_given_name"
    private const val KEY_G_EMAIL = "google_email"
    private const val KEY_G_PICTURE = "google_picture"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun localName(context: Context): String = prefs(context).getString(KEY_NAME, "") ?: ""

    fun saveLocalName(context: Context, name: String) {
        val normalized = name.trim().take(24)
        prefs(context).edit().putString(KEY_NAME, normalized).apply()
        changes++
        SyncRecorder.profile(context, normalized)
    }

    internal fun resetSyncedSettings(context: Context) {
        prefs(context).edit().remove(KEY_NAME).apply()
        changes++
    }

    internal fun profileForSync(context: Context): Map<String, String> =
        mapOf("local_name" to JSONObject().put("local_name", localName(context)).toString())

    internal fun applySynced(context: Context, payload: String) {
        val name = JSONObject(payload).optString("local_name").trim().take(24)
        prefs(context).edit().putString(KEY_NAME, name).apply()
        changes++
    }

    fun saveGoogle(context: Context, profile: GoogleProfile) {
        prefs(context).edit()
            .putString(KEY_G_NAME, profile.name).putString(KEY_G_GIVEN, profile.givenName)
            .putString(KEY_G_EMAIL, profile.email).putString(KEY_G_PICTURE, profile.pictureUrl).apply()
    }

    fun signOutGoogle(context: Context) {
        GoogleAuth.signOut(context)
        prefs(context).edit().remove(KEY_G_NAME).remove(KEY_G_GIVEN).remove(KEY_G_EMAIL)
            .remove(KEY_G_PICTURE).apply()
    }

    fun googlePicture(context: Context): String = prefs(context).getString(KEY_G_PICTURE, "") ?: ""
    fun googleName(context: Context): String = prefs(context).getString(KEY_G_NAME, "") ?: ""
    fun googleEmail(context: Context): String = prefs(context).getString(KEY_G_EMAIL, "") ?: ""
    fun isGoogleSignedIn(context: Context): Boolean = googleEmail(context).isNotBlank() || googleName(context).isNotBlank()

    /** What the greeting calls you: the Google first name, else the local name, else nothing. */
    fun greetingName(context: Context): String =
        (prefs(context).getString(KEY_G_GIVEN, "") ?: "").ifBlank { localName(context) }
}
