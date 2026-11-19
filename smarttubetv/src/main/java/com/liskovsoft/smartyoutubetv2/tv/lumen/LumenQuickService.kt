package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Quick settings for the whole Fire TV, in any app — the Apple TV Control Center Fire OS doesn't have.
 *
 * Fire OS doesn't let apps add to its own quick settings, so this is an accessibility service: it sees the remote's
 * keys only to catch the shortcut (≡ twice quickly; or once, in Settings) and, while the panel is open, to drive it
 * (▲▼ choose, ◀▶ change, OK, Back closes). Nothing is recorded or sent anywhere. The panel floats over the app you're
 * in: brightness and night tint for the whole TV, volume, play/pause, a sleep timer, and shortcuts to Lumen and the
 * Fire TV settings.
 */
class LumenQuickService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var foreground: String? = null
    private var lastMenuDown = 0L
    private var swallowing = false
    private val autoClose = Runnable { close() }

    private val open = mutableStateOf(false)
    private val selected = mutableIntStateOf(0)
    private val tick = mutableIntStateOf(0)
    private val message = mutableStateOf<String?>(null)

    override fun onServiceConnected() {
        log("connected, flags ${serviceInfo?.flags}")
        instance = this
        Quick.load(this)
        LumenDimmer.apply(this)
    }

    override fun onDestroy() {
        close(); removeView(); instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg.startsWith("com.android.systemui")) return
        // Lumen's own overlays (this panel, the dimming layer) aren't "Klio in front": only its screens are. Without
        // this, opening the panel once during a video made ≡ stop working until the app changed screens.
        if (pkg == packageName && e.className?.toString()?.endsWith("Activity") != true) return
        foreground = pkg
        log("front: $pkg / ${e.className}")
    }

    // ---------------------------------------------------------------- Keys

    // Hold Home: as Fire TV's own quick menu opens. A short press still goes Home.
    private var homeDown = false
    private var homeLong = false
    private val homeHeld = Runnable { if (homeDown) { homeLong = true; show() } }

    private fun trigger(): String = getSharedPreferences("lumen_quick", Context.MODE_PRIVATE).getString("global_trigger", "menu2") ?: "menu2"

    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_MENU || e.keyCode == KeyEvent.KEYCODE_HOME) log("key ${e.keyCode} action ${e.action} repeat ${e.repeatCount} open ${open.value} front $foreground")
        if (e.keyCode == KeyEvent.KEYCODE_HOME && trigger() == "home") return homeKey(e)
        if (open.value) return panelKey(e)
        if (e.keyCode != KeyEvent.KEYCODE_MENU || trigger() == "home") return false
        // Lumen has its own quick settings on ≡.
        if (foreground == packageName) return false
        // The panel opens on the press itself (not when you let go): on the first press with "≡ once", on the second
        // quick press with "≡ twice" (the first one still reaches the app, for its own ≡ menu).
        if (e.action == KeyEvent.ACTION_DOWN) {
            if (swallowing) return true // held down: repeats
            val now = SystemClock.uptimeMillis()
            if (trigger() == "menu1" || now - lastMenuDown < 500) { swallowing = true; lastMenuDown = 0; show(); return true }
            lastMenuDown = now
            return false
        }
        if (e.action == KeyEvent.ACTION_UP && swallowing) { swallowing = false; return true }
        return false
    }

    private fun log(m: String) = android.util.Log.w("LumenQuick", m)

    private fun homeKey(e: KeyEvent): Boolean {
        when (e.action) {
            KeyEvent.ACTION_DOWN -> if (e.repeatCount == 0) {
                homeDown = true; homeLong = false
                main.postDelayed(homeHeld, 550)
            }
            KeyEvent.ACTION_UP -> {
                homeDown = false
                main.removeCallbacks(homeHeld)
                if (!homeLong) { close(); performGlobalAction(GLOBAL_ACTION_HOME) }
                homeLong = false
            }
        }
        return true
    }

    private fun panelKey(e: KeyEvent): Boolean {
        val handled = e.keyCode in setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU,
        )
        if (!handled) { close(); return false } // any other key: close and let it through
        if (e.action != KeyEvent.ACTION_DOWN) {
            if (e.action == KeyEvent.ACTION_UP && e.keyCode == KeyEvent.KEYCODE_MENU && swallowing) { swallowing = false; return true }
            if (e.action == KeyEvent.ACTION_UP && (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_MENU)) close()
            return true
        }
        restartTimer()
        val items = items()
        val item = items.getOrNull(selected.intValue) ?: return true
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> selected.intValue = (selected.intValue - 1 + items.size) % items.size
            KeyEvent.KEYCODE_DPAD_DOWN -> selected.intValue = (selected.intValue + 1) % items.size
            KeyEvent.KEYCODE_DPAD_LEFT -> item.change(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> item.change(+1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> item.press()
        }
        tick.intValue++
        return true
    }

    // ---------------------------------------------------------------- What the panel offers

    private class Item(val title: String, val icon: ImageVector, val value: () -> String, val level: (() -> Float)? = null,
                       val change: (Int) -> Unit = {}, val press: () -> Unit = {})

    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    /** Which paired device the Bluetooth row shows (◀ ▶ moves; the last stop is "Pair a new device"). */
    private var btIndex = 0
    private fun bluetoothItem(): Item {
        val devs = LumenBluetooth.devices(this)
        val stops = devs.size + 1
        val i = btIndex.coerceIn(0, devs.size)
        val d = devs.getOrNull(i)
        return Item("Bluetooth", LumenIcons.Bluetooth, { d?.let { "${it.name} · ${if (it.connected) "connected" else "OK connects"}" } ?: "Pair a new device ▸" },
            change = { dir -> btIndex = (i + dir + stops) % stops },
            press = {
                if (d == null) { close(); LumenBluetooth.openSettings(this) }
                else if (LumenBluetooth.toggle(this, d).startsWith("Opened")) close()
            })
    }

    private fun items(): List<Item> = listOfNotNull(
        Item("Brightness", LumenIcons.Sun, { "${(Quick.brightness.floatValue * 100).toInt()}%" }, { Quick.brightness.floatValue }, change = { d ->
            Quick.brightness.floatValue = (Quick.brightness.floatValue + d * 0.05f).coerceIn(0.15f, 1f); wholeTv()
        }, press = { Quick.brightness.floatValue = if (Quick.brightness.floatValue >= 0.99f) 0.6f else 1f; wholeTv() }),
        Item("Night tint", LumenIcons.Moon, { "${(Quick.warmth.floatValue * 100).toInt()}%" }, { Quick.warmth.floatValue }, change = { d ->
            Quick.warmth.floatValue = (Quick.warmth.floatValue + d * 0.05f).coerceIn(0f, 1f); wholeTv()
        }, press = { Quick.warmth.floatValue = if (Quick.warmth.floatValue > 0.01f) 0f else 0.5f; wholeTv() }),
        if (Build.VERSION.SDK_INT >= 21 && audio.isVolumeFixed) null else Item("Volume", LumenIcons.Speaker, {
            "${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} / ${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
        }, { audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }, change = { d ->
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (d > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        }),
        bluetoothItem(),
        Item("AirPlay", LumenIcons.AirPlay, { KlioAirPlay.label(this) }, change = { KlioAirPlay.toggle(this) }, press = { KlioAirPlay.toggle(this) }),
        Item("Play / Pause", LumenIcons.Play, { "What's playing" }, press = { media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }),
        Item("Sleep timer", LumenIcons.Moon, { if (sleepAt > 0) "${((sleepAt - System.currentTimeMillis()) / 60000).coerceAtLeast(1)} min" else "Off" },
            change = { d -> cycleSleep(d) }, press = { cycleSleep(1) }),
        Item("Sleep now", LumenIcons.Moon, { "TV off" }, press = { close(); media(KeyEvent.KEYCODE_MEDIA_PAUSE); if (!(Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN))) performGlobalAction(GLOBAL_ACTION_HOME) }),
        Item("Apps", LumenIcons.Library, { "All your apps" }, press = { close(); launch(Intent("com.amazon.tv.intent.action.SHOW_APPS").addCategory(Intent.CATEGORY_DEFAULT)) }),
        Item("Klio", LumenIcons.Home, { "Open" }, press = { close(); launch(packageManager.getLaunchIntentForPackage(packageName)) }),
        Item("Fire TV settings", LumenIcons.Settings, { "Open" }, press = { close(); launch(Intent(Settings.ACTION_SETTINGS)) }),
    )

    /** Brightness here is always for the whole TV. */
    private fun wholeTv() {
        Quick.save(this)
        getSharedPreferences("lumen_quick", Context.MODE_PRIVATE).edit().putBoolean("everywhere", true).apply()
        LumenDimmer.apply(this)
    }

    private fun media(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun launch(i: Intent?) { i ?: return; runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    // Sleep: pause what's playing, then put the TV to sleep (screen off where Fire OS allows it, else Home).
    private var sleepAt = 0L
    private val sleepSteps = listOf(0, 15, 30, 60, 90)
    private val sleepNow = Runnable {
        sleepAt = 0
        media(KeyEvent.KEYCODE_MEDIA_PAUSE)
        val off = Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        if (!off) performGlobalAction(GLOBAL_ACTION_HOME)
    }
    private fun cycleSleep(d: Int) {
        val cur = if (sleepAt == 0L) 0 else sleepSteps.indexOfFirst { it * 60000L >= sleepAt - System.currentTimeMillis() }.coerceAtLeast(1)
        val next = (cur + d + sleepSteps.size) % sleepSteps.size
        main.removeCallbacks(sleepNow)
        if (sleepSteps[next] == 0) { sleepAt = 0; message.value = "Sleep timer off" }
        else { sleepAt = System.currentTimeMillis() + sleepSteps[next] * 60000L; main.postDelayed(sleepNow, sleepSteps[next] * 60000L); message.value = "Sleeps in ${sleepSteps[next]} min" }
    }

    // ---------------------------------------------------------------- The overlay

    private fun show() {
        log("show over $foreground")
        KlioAirPlay.refresh(this)
        Quick.load(this)
        ensureView()
        selected.intValue = 0
        message.value = null
        open.value = true
        restartTimer()
    }

    private fun close() {
        open.value = false
        main.removeCallbacks(autoClose)
    }

    private fun restartTimer() { main.removeCallbacks(autoClose); main.postDelayed(autoClose, 10_000) }

    private fun ensureView() {
        if (view != null) return
        val o = OverlayOwner().also { it.start(); owner = it }
        val cv = ComposeView(this).apply {
            setViewTreeLifecycleOwner(o); setViewTreeSavedStateRegistryOwner(o)
            setContent { TvCanvas { CompositionLocalProvider(LocalLumen provides GlassTheme) { Panel() } } }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        val r = runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(cv, lp) }
        log("overlay added: ${r.isSuccess} ${r.exceptionOrNull()}")
        if (r.isSuccess) view = cv
    }

    private fun removeView() {
        view?.let { v -> runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } }
        view = null; owner?.stop(); owner = null
    }

    @androidx.compose.runtime.Composable
    private fun Panel() {
        tick.intValue // redraw on every key
        val items = items()
        AnimatedVisibility(open.value, enter = slideInHorizontally { it / 3 } + fadeIn(), exit = slideOutHorizontally { it / 3 } + fadeOut()) {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.5f to Color.Transparent, 1f to Color(0x99000000)))) {
                Column(
                    Modifier.align(Alignment.CenterEnd).padding(end = 28.dp, top = 28.dp, bottom = 28.dp).width(380.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(30.dp)).background(Color(0xE61C1A24))
                        .background(Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x08FFFFFF))))
                        .border(1.5.dp, Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF))), RoundedCornerShape(30.dp))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val now = java.util.Date()
                    T(android.text.format.DateFormat.getTimeFormat(this@LumenQuickService).format(now), 30.sp, Color.White, FontWeight.SemiBold)
                    T(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(now), 13.sp, Color(0xB3FFFFFF))
                    Spacer(Modifier.height(8.dp))
                    items.forEachIndexed { i, item -> Row(item, i == selected.intValue) }
                    Spacer(Modifier.weight(1f))
                    message.value?.let { T(it, 14.sp, Color.White, FontWeight.Medium) }
                    T("▲▼ choose · ◀▶ change · OK · Back closes", 12.sp, Color(0x80FFFFFF))
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Row(item: Item, on: Boolean) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(if (on) Color(0x40FFFFFF) else Color(0x14FFFFFF))
                .then(if (on) Modifier.border(2.dp, Color.White, shape) else Modifier).padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { Icon(item.icon, 17.dp, Color.White) }
                Spacer(Modifier.width(12.dp))
                T(item.title, 15.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                T(item.value(), 14.sp, Color(0xCCFFFFFF), FontWeight.Medium)
            }
            item.level?.let { lv ->
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxWidth(lv().coerceIn(0f, 1f)).height(6.dp).background(Color.White))
                }
            }
        }
    }

    /** The overlay's lifecycle (a service has none of its own that Compose can use). */
    private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        fun start() { saved.performRestore(null); registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE); registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
        fun stop() { registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY) }
    }

    companion object {
        var instance: LumenQuickService? = null
            private set

        /** Whether the user has turned the service on (Settings → Accessibility). */
        fun enabled(c: Context): Boolean {
            val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            return list.split(':').any { it.startsWith(c.packageName + "/") && it.endsWith("LumenQuickService") }
        }

        /** Opens the TV's accessibility settings, where the service is turned on. */
        fun openSettings(c: Context): Boolean = runCatching {
            c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false)
    }
}
