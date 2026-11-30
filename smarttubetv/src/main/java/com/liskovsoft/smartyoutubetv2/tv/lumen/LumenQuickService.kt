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
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    private val underBar = mutableStateOf(false)
    private val tick = mutableIntStateOf(0)
    private val message = mutableStateOf<String?>(null)

    override fun onServiceConnected() {
        log("connected, flags ${serviceInfo?.flags}")
        instance = this
        Quick.load(this)
        LumenDimmer.apply(this)
        BtcTicker.load(this)
        updateTicker()
        // Klio AirPlay asks to be brought to the front when an iPhone starts a video or mirroring (Android doesn't let
        // apps in the background open themselves; an accessibility service may).
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(this, object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    log("AirPlay wants the front")
                    launch(Intent().setComponent(android.content.ComponentName(KlioAirPlay.PACKAGE, "io.github.jqssun.airplay.MainActivity"))
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
            }, android.content.IntentFilter("app.klio.airplay.SHOW"), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        }
        // For testing over adb only (needs the DUMP permission, which apps don't get; adb input can't reach this
        // service's key filter): am broadcast -a app.lumentv.tv.QUICK_TEST --es do open|key --ei key <keycode>
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(this, object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    when (i.getStringExtra("do")) {
                        "open" -> show()
                        "close" -> close()
                        "key" -> { val k = i.getIntExtra("key", 0); panelKey(KeyEvent(KeyEvent.ACTION_DOWN, k)); panelKey(KeyEvent(KeyEvent.ACTION_UP, k)) }
                        // Tests: the player's audio format (aac / ac3 / default) and video format (4k / auto).
                        "format" -> {
                            val d = com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(c)
                            when (i.getStringExtra("audio")) {
                                "aac" -> d.setFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.AUDIO_HQ_MP4A)
                                "ac3" -> d.setFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.AUDIO_51_AC3)
                                "default" -> d.setFormat(d.defaultAudioFormat)
                            }
                            log("test: audio=${d.getFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.TYPE_AUDIO)} video=${d.getFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.TYPE_VIDEO)}")
                        }
                        // Tests: switch the design and which designs show Home as a gallery, then restart Klio.
                        "design" -> {
                            log("test: design was ${LumenPrefs.design(c)} gallery_designs was ${c.getSharedPreferences("lumen_config", Context.MODE_PRIVATE).getString("gallery_designs", "GALLERY")}")
                            i.getStringExtra("name")?.let { n -> runCatching { LumenPrefs.setDesign(c, Design.valueOf(n)) } }
                            i.getStringExtra("gallery")?.let { g -> c.getSharedPreferences("lumen_config", Context.MODE_PRIVATE).edit().putString("gallery_designs", g).commit() }
                            launch(Intent(c, LumenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
                        }
                    }
                }
            }, android.content.IntentFilter("app.lumentv.tv.QUICK_TEST"), "android.permission.DUMP", null, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        }
    }

    override fun onDestroy() {
        close(); removeView(); removeTicker(); instance = null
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
        // The BTC window steps below the top bar only on Klio's own screens (their buttons are at the top right);
        // in Klio's player and in every other app it sits in the very corner.
        // (The keyboard is its own window: it doesn't count as leaving Klio.)
        if (!pkg.contains("ime", true) && !pkg.contains("inputmethod", true) && !pkg.contains("keyboard", true))
            underBar.value = pkg == packageName && e.className?.toString()?.endsWith("PlaybackActivity") != true
        log("front: $pkg / ${e.className}")
    }

    // ---------------------------------------------------------------- Keys

    // Hold Home: as Fire TV's own quick menu opens. A short press still goes Home.
    private var homeDown = false
    private var homeLong = false
    private val homeHeld = Runnable { if (homeDown) { homeLong = true; show() } }

    private fun trigger(): String = getSharedPreferences("lumen_quick", Context.MODE_PRIVATE).getString("global_trigger", "menu2") ?: "menu2"

    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode !in DPAD_KEYS) log("key ${e.keyCode} action ${e.action} repeat ${e.repeatCount} open ${open.value} front $foreground")
        // The remote's mic / search key while Klio is in front: Klio's search, ready to type or speak. (While you're
        // in the search field with the keyboard up it's left alone, for Fire TV's own voice typing.)
        if (e.keyCode in VOICE_KEYS && foreground == packageName && !open.value && !Ime.visible) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                launch(Intent(this, LumenActivity::class.java).putExtra(LumenActivity.EXTRA_SEARCH, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
            return true
        }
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
            if (e.action == KeyEvent.ACTION_UP && e.keyCode == KeyEvent.KEYCODE_BACK && (btPage.value || appsPage.value)) { btPage.value = false; appsPage.value = false; tick.intValue++; return true }
            if (e.action == KeyEvent.ACTION_UP && (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_MENU)) close()
            return true
        }
        restartTimer()
        if (btPage.value) btKey(e.keyCode) else if (appsPage.value) appsKey(e.keyCode) else mainKey(e.keyCode)
        tick.intValue++
        return true
    }

    /** Main page: ▲▼ rows (no wrap-around), ◀▶ change a slider or move between the two tiles of a row, OK presses. */
    private fun mainKey(code: Int) {
        val rows = rows()
        val r = selRow.intValue.coerceIn(0, rows.lastIndex)
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> selRow.intValue = (r - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_DOWN -> selRow.intValue = (r + 1).coerceAtMost(rows.lastIndex)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val d = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                val row = rows[r]
                if (row.size == 1 && row[0].level != null) row[0].change(d)
                else selCol.intValue = (selCol.intValue + d).coerceIn(0, row.lastIndex)
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val row = rows[r]
                row[selCol.intValue.coerceIn(0, row.lastIndex)].press()
            }
        }
        selCol.intValue = selCol.intValue.coerceIn(0, rows[selRow.intValue.coerceIn(0, rows.lastIndex)].lastIndex)
    }

    /** Apps page: ▲▼ apps, OK opens one; the last is "Back". */
    private fun appsKey(code: Int) {
        val apps = tvApps()
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> appSel.intValue = (appSel.intValue - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_DOWN -> appSel.intValue = (appSel.intValue + 1).coerceAtMost(apps.size)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val a = apps.getOrNull(appSel.intValue)
                if (a == null) appsPage.value = false else { close(); launch(a.intent) }
            }
        }
    }

    /** Bluetooth page: ▲▼ devices, OK connects / disconnects; the last two are "Pair a new device" and "Back". */
    private fun btKey(code: Int) {
        val devs = LumenBluetooth.devices(this)
        val count = devs.size + 2
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> btSel.intValue = (btSel.intValue - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_DOWN -> btSel.intValue = (btSel.intValue + 1).coerceAtMost(count - 1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val i = btSel.intValue
                when {
                    i < devs.size -> {
                        val m = LumenBluetooth.toggle(this, devs[i])
                        message.value = m
                        if (m.startsWith("Opened")) close()
                    }
                    i == devs.size -> { close(); LumenBluetooth.openSettings(this) }
                    else -> btPage.value = false
                }
            }
        }
    }

    // ---------------------------------------------------------------- What the panel offers

    /** A slider (when it has a [level]) or a tile. */
    private class Item(val title: String, val icon: ImageVector, val value: () -> String, val level: (() -> Float)? = null,
                       val change: (Int) -> Unit = {}, val press: () -> Unit = {}, val on: () -> Boolean = { false })

    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val selRow = mutableIntStateOf(0)
    private val selCol = mutableIntStateOf(0)
    private val btPage = mutableStateOf(false)
    private val btSel = mutableIntStateOf(0)
    private val appsPage = mutableStateOf(false)
    private val appSel = mutableIntStateOf(0)

    /** The TV apps you can open (Fire OS has no way to open its own "Your apps" screen from outside). */
    private class TvApp(val label: String, val intent: Intent, val icon: androidx.compose.ui.graphics.ImageBitmap?)
    private var appsCache: List<TvApp>? = null
    private fun tvApps(): List<TvApp> = appsCache ?: run {
        val pm = packageManager
        val found = LinkedHashMap<String, TvApp>()
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).forEach { cat ->
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0).forEach { r ->
                val pkg = r.activityInfo.packageName
                if (pkg in found || pkg == "com.amazon.tv.launcher" || pkg.startsWith("com.amazon.tv.settings")) return@forEach
                val i = Intent(Intent.ACTION_MAIN).addCategory(cat).setClassName(pkg, r.activityInfo.name)
                val icon = runCatching { r.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                found[pkg] = TvApp(r.loadLabel(pm).toString(), i, icon)
            }
        }
        found.values.sortedBy { it.label.lowercase() }.also { appsCache = it }
    }

    /** The panel, as rows: the sliders on their own, then the tiles two by two (as Klio's own quick settings). */
    private fun rows(): List<List<Item>> {
        val connected = LumenBluetooth.devices(this).filter { it.connected }.map { it.name }
        val volume = if (Build.VERSION.SDK_INT >= 21 && audio.isVolumeFixed) null else Item("Volume", LumenIcons.Speaker, {
            "${audio.getStreamVolume(AudioManager.STREAM_MUSIC)} / ${audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
        }, { audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }, change = { d ->
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (d > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        })
        val tiles = listOf(
            Item("Bluetooth", LumenIcons.Bluetooth, { connected.firstOrNull()?.let { if (connected.size > 1) "$it +${connected.size - 1}" else it } ?: if (LumenBluetooth.on) "Devices" else "Off" },
                press = { btPage.value = true; btSel.intValue = 0 }, on = { connected.isNotEmpty() }),
            Item("AirPlay", LumenIcons.AirPlay, { KlioAirPlay.label(this) }, press = { message.value = KlioAirPlay.toggle(this) }, on = { KlioAirPlay.on == true }),
            Item("Play / Pause", LumenIcons.Play, { "What's playing" }, press = { media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }),
            Item("Sleep timer", LumenIcons.Moon, { if (sleepAt > 0) "${((sleepAt - System.currentTimeMillis()) / 60000).coerceAtLeast(1)} min" else "Off" },
                press = { cycleSleep(1) }, on = { sleepAt > 0 }),
            Item("TV off", LumenIcons.Moon, { "Pause and sleep" }, press = { close(); media(KeyEvent.KEYCODE_MEDIA_PAUSE); if (!(Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN))) performGlobalAction(GLOBAL_ACTION_HOME) }),
            Item("BTC price", LumenIcons.Chart, { if (BtcTicker.on) BtcTicker.priceText() else "Off" }, press = { message.value = BtcTicker.toggle(this) }, on = { BtcTicker.on }),
            Item("Apps", LumenIcons.Library, { "Open an app" }, press = { appsCache = null; appsPage.value = true; appSel.intValue = 0 }),
            Item("Klio", LumenIcons.Home, { "Open" }, press = { close(); launch(packageManager.getLaunchIntentForPackage(packageName)) }),
            Item("Fire TV settings", LumenIcons.Settings, { "Open" }, press = { close(); launch(Intent(Settings.ACTION_SETTINGS)) }),
        )
        return listOfNotNull(
            listOf(Item("Brightness", LumenIcons.Sun, { "${(Quick.brightness.floatValue * 100).toInt()}%" }, { Quick.brightness.floatValue }, change = { d ->
                Quick.brightness.floatValue = (Quick.brightness.floatValue + d * 0.05f).coerceIn(0.15f, 1f); wholeTv()
            }, press = { Quick.brightness.floatValue = if (Quick.brightness.floatValue >= 0.99f) 0.6f else 1f; wholeTv() })),
            listOf(Item("Night tint", LumenIcons.Moon, { "${(Quick.warmth.floatValue * 100).toInt()}%" }, { Quick.warmth.floatValue }, change = { d ->
                Quick.warmth.floatValue = (Quick.warmth.floatValue + d * 0.05f).coerceIn(0f, 1f); wholeTv()
            }, press = { Quick.warmth.floatValue = if (Quick.warmth.floatValue > 0.01f) 0f else 0.5f; wholeTv() })),
            volume?.let { listOf(it) },
        ) + tiles.chunked(2)
    }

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
        selRow.intValue = 0; selCol.intValue = 0; btPage.value = false; appsPage.value = false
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

    // ---------------------------------------------------------------- The BTC price window (over every app)

    private var tickerView: ComposeView? = null
    private var tickerOwner: OverlayOwner? = null

    /** Shows or hides the price window to match the setting. */
    fun updateTicker() { main.post { if (BtcTicker.on) addTicker() else removeTicker() } }

    private fun addTicker() {
        if (tickerView != null) return
        val o = OverlayOwner().also { it.start(); tickerOwner = it }
        val cv = ComposeView(this).apply {
            setViewTreeLifecycleOwner(o); setViewTreeSavedStateRegistryOwner(o)
            // Under Klio's top bar (its buttons stay visible), in the very corner everywhere else; it steps aside
            // while the quick settings are open.
            setContent { TvCanvas {
                // Below the minimized video when there is one (it sits in the same corner).
                val pip = androidx.compose.runtime.remember { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    while (true) { pip.value = runCatching { com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(this@LumenQuickService).isInPipMode }.getOrDefault(false); kotlinx.coroutines.delay(1000) }
                }
                val top by androidx.compose.animation.core.animateDpAsState(if (pip.value) 205.dp else if (underBar.value) 92.dp else 20.dp, label = "tickerTop")
                if (!open.value) Box(Modifier.padding(top = top, end = 24.dp)) { BtcTickerCard() }
            } }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.END }
        val r = runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(cv, lp) }
        log("ticker added: ${r.isSuccess} ${r.exceptionOrNull()}")
        if (r.isSuccess) tickerView = cv else { o.stop(); tickerOwner = null }
    }

    private fun removeTicker() {
        tickerView?.let { v -> runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } }
        tickerView = null; tickerOwner?.stop(); tickerOwner = null
    }

    private fun removeView() {
        view?.let { v -> runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } }
        view = null; owner?.stop(); owner = null
    }

    @androidx.compose.runtime.Composable
    private fun Panel() {
        tick.intValue // redraw on every key
        AnimatedVisibility(open.value, enter = slideInHorizontally { it / 3 } + fadeIn(), exit = slideOutHorizontally { it / 3 } + fadeOut()) {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.45f to Color.Transparent, 1f to Color(0x99000000)))) {
                val list = androidx.compose.foundation.lazy.rememberLazyListState()
                // The panel scrolls with the selection (the overlay can't take focus, so it follows our own cursor).
                val target = if (btPage.value) btSel.intValue + 1 else if (appsPage.value) appSel.intValue + 1 else selRow.intValue
                androidx.compose.runtime.LaunchedEffect(target, btPage.value, appsPage.value) { runCatching { list.animateScrollToItem((target - 1).coerceAtLeast(0)) } }
                androidx.compose.foundation.lazy.LazyColumn(
                    state = list,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 28.dp, top = 28.dp, bottom = 28.dp).width(400.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(30.dp)).background(Color(0xD91C1A24)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(30.dp)),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "head") {
                        val now = java.util.Date()
                        Column {
                            T(android.text.format.DateFormat.getTimeFormat(this@LumenQuickService).format(now), 30.sp, Color.White, FontWeight.SemiBold)
                            T(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(now), 13.sp, Color(0xB3FFFFFF))
                        }
                    }
                    if (btPage.value) bluetoothPage() else if (appsPage.value) appsListPage() else mainPage()
                    item(key = "foot") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            message.value?.let { T(it, 14.sp, Color.White, FontWeight.Medium, maxLines = 2) }
                            T(if (btPage.value) "▲▼ choose · OK connects · Back returns" else if (appsPage.value) "▲▼ choose · OK opens · Back returns" else "▲▼ ◀▶ move · ◀▶ on a slider changes it · OK · Back closes", 12.sp, Color(0x80FFFFFF))
                        }
                    }
                }
            }
        }
    }

    private fun androidx.compose.foundation.lazy.LazyListScope.mainPage() {
        val rows = rows()
        rows.forEachIndexed { r, row ->
            item(key = "row$r") {
                if (row.size == 1 && row[0].level != null) PanelSlider(row[0], r == selRow.intValue)
                else androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEachIndexed { c, it -> PanelTile(it, r == selRow.intValue && c == selCol.intValue, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    private fun androidx.compose.foundation.lazy.LazyListScope.bluetoothPage() {
        val devs = LumenBluetooth.devices(this@LumenQuickService)
        item(key = "bt-title") {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(LumenIcons.Bluetooth, 22.dp, Color.White); Spacer(Modifier.width(10.dp))
                T("Bluetooth", 20.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                T(if (LumenBluetooth.on) "On" else "Off", 13.sp, Color(0xB3FFFFFF))
            }
        }
        devs.forEachIndexed { i, d ->
            item(key = "bt$i") {
                ListRow(if (d.kind == LumenBluetooth.Kind.AUDIO) LumenIcons.Speaker else LumenIcons.Bluetooth, d.name, LumenBluetooth.label(d),
                    if (d.connected && d.kind == LumenBluetooth.Kind.INPUT) null else if (d.connected) "Disconnect" else "Connect", btSel.intValue == i, d.connected)
            }
        }
        item(key = "bt-pair") { ListRow(LumenIcons.Plus, "Pair a new device", "Opens Fire TV's Bluetooth screen", null, btSel.intValue == devs.size, false) }
        item(key = "bt-back") { ListRow(LumenIcons.Home, "Back", null, null, btSel.intValue == devs.size + 1, false) }
    }

    private fun androidx.compose.foundation.lazy.LazyListScope.appsListPage() {
        val apps = tvApps()
        item(key = "apps-title") { T("Apps", 20.sp, Color.White, FontWeight.SemiBold) }
        apps.forEachIndexed { i, a ->
            item(key = "app$i") {
                val sel = appSel.intValue == i
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (sel) Color.White else Color(0x26FFFFFF)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (a.icon != null) androidx.compose.foundation.Image(a.icon, null, Modifier.size(width = 54.dp, height = 32.dp).clip(RoundedCornerShape(6.dp)))
                    else Icon(LumenIcons.Library, 20.dp, if (sel) Color.Black else Color.White)
                    Spacer(Modifier.width(12.dp))
                    T(a.label, 15.sp, if (sel) Color.Black else Color.White, FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    if (sel) T("Open", 12.sp, Color.Black, FontWeight.Bold)
                }
            }
        }
        item(key = "apps-back") { ListRow(LumenIcons.Home, "Back", null, null, appSel.intValue == apps.size, false) }
    }

    @androidx.compose.runtime.Composable
    private fun PanelSlider(item: Item, sel: Boolean) {
        val v = item.level?.invoke()?.coerceIn(0f, 1f) ?: 0f
        Column {
            T(item.title, 13.sp, Color(0xB3FFFFFF), FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x33FFFFFF))
                    .then(if (sel) Modifier.border(2.dp, Color.White, RoundedCornerShape(18.dp)) else Modifier),
            ) {
                Box(Modifier.fillMaxWidth(v).fillMaxHeight().background(Color(0xF2FFFFFF)))
                androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(item.icon, 22.dp, Color(0xFF5A5A66))
                    Spacer(Modifier.weight(1f))
                    T(item.value(), 14.sp, if (v > 0.85f) Color(0xFF2A2A33) else Color.White, FontWeight.SemiBold)
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun PanelTile(item: Item, sel: Boolean, modifier: Modifier) {
        val on = item.on()
        Column(
            modifier.height(70.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Color.White else Color(0x33FFFFFF))
                .then(if (sel) Modifier.border(2.dp, if (on) Color(0xFF8C7BFF) else Color.White, RoundedCornerShape(22.dp)) else Modifier)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) Color(0xFF8C7BFF) else Color(0x40FFFFFF)), contentAlignment = Alignment.Center) { Icon(item.icon, 18.dp, Color.White) }
                Spacer(Modifier.width(10.dp))
                Column {
                    T(item.title, 14.sp, if (on) Color.Black else Color.White, FontWeight.SemiBold, maxLines = 1)
                    T(item.value(), 12.sp, if (on) Color(0xFF55505F) else Color(0xB3FFFFFF), maxLines = 1)
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ListRow(icon: ImageVector, title: String, detail: String?, action: String?, sel: Boolean, good: Boolean) {
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (sel) Color.White else Color(0x26FFFFFF)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, 18.dp, if (sel) Color.Black else Color.White)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T(title, 15.sp, if (sel) Color.Black else Color.White, FontWeight.SemiBold, maxLines = 1)
                if (detail != null) T(detail, 12.sp, if (sel) Color(0x99000000) else if (good) Color(0xFF7CE38B) else Color(0xB3FFFFFF))
            }
            if (sel && action != null) T(action, 12.sp, Color.Black, FontWeight.Bold)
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
        private val DPAD_KEYS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)
        /** Search, voice assist, assist (what TV remotes' mic buttons send). */
        private val VOICE_KEYS = setOf(KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST)
        /** The running service (Compose state: Klio's own BTC window steps aside the moment the service's is there). */
        var instance: LumenQuickService? by androidx.compose.runtime.mutableStateOf(null)
            private set

        /** Whether the user has turned the service on (Settings → Accessibility). */
        fun enabled(c: Context): Boolean {
            val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            return list.split(':').any { it.startsWith(c.packageName + "/") && it.endsWith("LumenQuickService") }
        }

        private fun component(c: Context) = c.packageName + "/" + LumenQuickService::class.java.name

        /** Whether Klio may switch its service on itself (granted once: adb shell pm grant <pkg> WRITE_SECURE_SETTINGS). */
        fun canSwitch(c: Context) = c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED

        /** The one-time command that lets Klio switch its quick settings on by itself. */
        fun grantCommand(c: Context) = "adb shell pm grant ${c.packageName} android.permission.WRITE_SECURE_SETTINGS"

        /**
         * Switches the quick-settings service on (or off), keeping other apps' accessibility services. Works only with
         * the permission above; returns false without it.
         */
        fun setEnabled(c: Context, on: Boolean): Boolean {
            if (!canSwitch(c)) return false
            return runCatching {
                val r = c.contentResolver
                val list = Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                    .split(':').filter { it.isNotBlank() && !it.endsWith("LumenQuickService") }
                val next = if (on) list + component(c) else list
                Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next.joinToString(":"))
                if (on) Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                true
            }.getOrDefault(false)
        }

        /** Quick settings everywhere turned on in Klio, but the TV switched the service off: on again (if allowed). */
        fun keepOn(c: Context) {
            val p = c.getSharedPreferences("lumen_quick", Context.MODE_PRIVATE)
            if (p.getBoolean("want_everywhere", true) && !enabled(c)) setEnabled(c, true)
        }
        fun want(c: Context, on: Boolean) = c.getSharedPreferences("lumen_quick", Context.MODE_PRIVATE).edit().putBoolean("want_everywhere", on).apply()

        /** Opens the TV's accessibility settings, where the service is turned on. */
        fun openSettings(c: Context): Boolean = runCatching {
            c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false)
    }
}
