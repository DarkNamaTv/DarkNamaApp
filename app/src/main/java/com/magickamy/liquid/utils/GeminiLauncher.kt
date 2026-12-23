package com.magickamy.liquid.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.magickamy.liquid.R

/** Opens Gemini: the Gemini app if present, else the TV's voice assistant, else gemini.google.com. */
object GeminiLauncher {
    private const val GEMINI_PACKAGE = "com.google.android.apps.bard"

    fun open(context: Context) {
        val attempts = listOf<() -> Intent?>(
            { context.packageManager.getLaunchIntentForPackage(GEMINI_PACKAGE) },
            { Intent("android.intent.action.VOICE_ASSIST") },
            { Intent(Intent.ACTION_ASSIST) },
            { Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com")) }
        )
        for (attempt in attempts) {
            val intent = attempt()?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: continue
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // try the next option
            }
        }
        Toast.makeText(context, R.string.gemini_unavailable, Toast.LENGTH_SHORT).show()
    }
}
