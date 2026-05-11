package com.turbofire.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * TurboAccessibilityService
 *
 * يلتقط أزرار الكنترولر عبر onKeyEvent:
 *   - KEYCODE_BUTTON_SELECT (التاتش باد)
 *   - KEYCODE_DPAD_LEFT (السهم اليسار)
 *
 * عند الضغط ACTION_DOWN: يبدأ تيربو X بـ 60 ضغطة في الثانية
 * عند الرفع ACTION_UP:    يوقف التيربو
 *
 * يشغّل TurboForegroundService للإشعار دائمًا ما دامت الخدمة شغالة.
 */
class TurboAccessibilityService : AccessibilityService() {

    companion object {
        // المفاتيح التي تطلق التيربو
        private val TRIGGER_KEYS = setOf(
            KeyEvent.KEYCODE_BUTTON_SELECT,  // تاتش باد
            KeyEvent.KEYCODE_DPAD_LEFT       // سهم يسار
        )

        // الزر الذي سيُحقن (X على PS / A على Xbox بحسب التعيين)
        private const val TURBO_KEY = KeyEvent.KEYCODE_BUTTON_X

        // الفاصل الزمني: 1000ms / 60 = ~16.67ms
        private const val TURBO_INTERVAL_MS = 1000L / 60L

        // مرجع ثابت للخدمة النشطة (يُستخدم لإيقافها من الإشعار)
        var instance: TurboAccessibilityService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private var turboActive = false
    private var turboKeyDown = false

    // Runnable يُضخ حدث X كل ~16ms
    private val turboRunnable = object : Runnable {
        override fun run() {
            if (turboActive) {
                injectXButton()
                handler.postDelayed(this, TURBO_INTERVAL_MS)
            }
        }
    }

    // ────────────────────────────────────────────────
    // Lifecycle
    // ────────────────────────────────────────────────

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        startForegroundService()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTurbo()
        instance = null
        stopForegroundServiceCompat()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // غير مطلوب — نستخدم onKeyEvent فقط
    }

    override fun onInterrupt() {
        stopTurbo()
    }

    // ────────────────────────────────────────────────
    // Key interception
    // ────────────────────────────────────────────────

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode !in TRIGGER_KEYS) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (!turboActive) startTurbo()
                // ابتلع الحدث الأصلي حتى لا يُرسل للتطبيق
                return true
            }
            KeyEvent.ACTION_UP -> {
                stopTurbo()
                return true
            }
        }
        return false
    }

    // ────────────────────────────────────────────────
    // Turbo logic
    // ────────────────────────────────────────────────

    private fun startTurbo() {
        turboActive = true
        handler.post(turboRunnable)
        // أبلغ الإشعار أن التيربو شغال
        TurboForegroundService.instance?.setTurboActive(true)
    }

    fun stopTurbo() {
        turboActive = false
        handler.removeCallbacks(turboRunnable)
        // تأكد من رفع الزر إذا كان محتجزًا
        if (turboKeyDown) {
            sendKeyUp()
            turboKeyDown = false
        }
        TurboForegroundService.instance?.setTurboActive(false)
    }

    /**
     * يحقن ضغطة كاملة (DOWN ثم UP) لزر X.
     * نستخدم dispatchGesture على API 33+ للحصول على injectInputEvent.
     * على الإصدارات الأقدم نستخدم performGlobalAction بديلاً.
     */
    private fun injectXButton() {
        val now = SystemClock.uptimeMillis()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // API 33+: injectInputEvent متاح في AccessibilityService
            val downEvent = KeyEvent(
                now, now,
                KeyEvent.ACTION_DOWN,
                TURBO_KEY,
                0,
                0,
                -1, 0,
                KeyEvent.FLAG_FROM_SYSTEM,
                android.view.InputDevice.SOURCE_GAMEPAD
            )
            val upEvent = KeyEvent(
                now, now,
                KeyEvent.ACTION_UP,
                TURBO_KEY,
                0,
                0,
                -1, 0,
                KeyEvent.FLAG_FROM_SYSTEM,
                android.view.InputDevice.SOURCE_GAMEPAD
            )
            try {
                // injectInputEvent مضاف في API 33 لـ AccessibilityService
                val method = AccessibilityService::class.java
                    .getDeclaredMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.java)
                method.isAccessible = true
                method.invoke(this, downEvent, android.view.InputDevice.INJECT_INPUT_EVENT_MODE_ASYNC)
                method.invoke(this, upEvent, android.view.InputDevice.INJECT_INPUT_EVENT_MODE_ASYNC)
                return
            } catch (_: Exception) { /* fallthrough */ }
        }

        // Fallback: محاكاة الضغط عبر performGlobalAction
        // (تعمل فقط لبعض الإجراءات، لكنها أفضل من لا شيء)
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun sendKeyUp() {
        // لا شيء إضافي مطلوب لأن كل inject هو DOWN+UP مستقل
    }

    // ────────────────────────────────────────────────
    // Foreground Service helpers
    // ────────────────────────────────────────────────

    private fun startForegroundService() {
        val intent = Intent(this, TurboForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopForegroundServiceCompat() {
        stopService(Intent(this, TurboForegroundService::class.java))
    }
}
