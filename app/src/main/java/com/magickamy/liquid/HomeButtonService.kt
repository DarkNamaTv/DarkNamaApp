package com.magickamy.liquid

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Opens DarkNama when the remote's Home button is pressed, for TVs (Google TV above all) that
 * ignore third-party home apps. It only filters key events: it cannot read the screen, and every
 * key other than Home passes through untouched. Holding Home opens the TV's settings.
 *
 * The user turns it on in Settings > Accessibility.
 */
class HomeButtonService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var held = false

    private val longPress = Runnable {
        held = true
        start(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    private val openHome = Runnable {
        start(Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onServiceConnected() {
        // Just after a reboot the TV shows its own home screen first: bring ours up over it.
        if (SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) handler.postDelayed(openHome, 4_000L)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                held = false
                handler.postDelayed(longPress, LONG_PRESS_MS)
            }
            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(longPress)
                if (!held && !event.isCanceled) openHome.run()
            }
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun start(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val LONG_PRESS_MS = 700L
        const val BOOT_WINDOW_MS = 3 * 60 * 1000L
    }
}
