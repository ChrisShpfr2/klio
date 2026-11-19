package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateOf

/**
 * Brightness for the whole TV: the quick settings' brightness and night tint as a see-through layer over every app
 * (Netflix, the Fire TV home screen…), not only Lumen. Fire OS doesn't let apps add tiles to its own quick settings,
 * so this is the way to get it everywhere. Needs "Display over other apps" for Lumen TV.
 */
object LumenDimmer {
    private const val FILE = "lumen_quick"
    private var view: FrameLayout? = null
    private var black: View? = null
    private var warm: View? = null
    private var host: Context? = null

    /** On while the layer is showing (Lumen's own dimming then steps aside, so nothing is dimmed twice). */
    val active = mutableStateOf(false)

    fun everywhere(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("everywhere", false)

    fun canDraw(c: Context) = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c)

    /** Turns it on or off; false when the permission is missing (the TV's settings screen for it is opened, if any). */
    fun setEverywhere(c: Context, on: Boolean): Boolean {
        if (on && !canDraw(c)) {
            runCatching {
                c.startActivity(android.content.Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + c.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return false
        }
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("everywhere", on).apply()
        apply(c)
        return true
    }

    /** Shows, updates or removes the layer from the quick settings' values. */
    fun apply(c: Context) {
        // With the quick-settings service on, the layer is its accessibility overlay (no extra permission needed).
        val service = LumenQuickService.instance
        val app: Context = service ?: c.applicationContext
        val b = Quick.brightness.floatValue
        val w = Quick.warmth.floatValue
        if (!everywhere(app) || (service == null && !canDraw(app)) || (b >= 0.99f && w <= 0.01f)) { remove(app); return }
        if (view != null && host !== app) remove(host ?: app)
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (view == null) {
            val root = FrameLayout(app)
            black = View(app).also { root.addView(it, FrameLayout.LayoutParams(-1, -1)) }
            warm = View(app).also { root.addView(it, FrameLayout.LayoutParams(-1, -1)) }
            val type = if (service != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                else if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
            if (runCatching { wm.addView(root, lp) }.isFailure) return
            view = root; host = app
        }
        black?.setBackgroundColor(android.graphics.Color.argb((((1f - b) * 0.85f).coerceIn(0f, 0.85f) * 255).toInt(), 0, 0, 0))
        warm?.setBackgroundColor(android.graphics.Color.argb(((w * 0.22f).coerceIn(0f, 1f) * 255).toInt(), 0xFF, 0x8A, 0x3D))
        active.value = true
    }

    private fun remove(app: Context) {
        val v = view ?: run { active.value = false; return }
        runCatching { ((host ?: app).getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) }
        view = null; black = null; warm = null; host = null
        active.value = false
    }
}
