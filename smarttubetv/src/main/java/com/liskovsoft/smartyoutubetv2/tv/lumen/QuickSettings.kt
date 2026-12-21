package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerEngine
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem

/** The subtitle languages the quick settings offer. */
enum class SubLang(val label: String, val names: List<String>) {
    OFF("Off", emptyList()),
    DE("Deutsch", listOf("german", "deutsch", "allemand", "alemán", "tedesco")),
    EN("English", listOf("english", "englisch", "anglais", "inglés", "inglese")),
    ES("Español", listOf("spanish", "spanisch", "español", "espagnol", "spagnolo")),
}

/**
 * The Apple TV-style quick settings: brightness, subtitles (with AI ones — YouTube's auto-generated captions and its
 * machine translation into the language you pick), the sleep timer, night tint and the design. Opened with the remote's
 * ≡ (Menu) button anywhere in Lumen and in the player.
 */
object Quick {
    private const val FILE = "lumen_quick"
    private fun p(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    val brightness = mutableFloatStateOf(1f)
    val warmth = mutableFloatStateOf(0f)
    val subLang = mutableStateOf(SubLang.OFF)
    val aiSubs = mutableStateOf(true)
    private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        brightness.floatValue = p(c).getFloat("brightness", 1f)
        warmth.floatValue = p(c).getFloat("warmth", 0f)
        subLang.value = runCatching { SubLang.valueOf(p(c).getString("sub_lang", "OFF")!!) }.getOrDefault(SubLang.OFF)
        aiSubs.value = p(c).getBoolean("ai_subs", true)
    }

    fun save(c: Context) = p(c).edit().putFloat("brightness", brightness.floatValue).putFloat("warmth", warmth.floatValue)
        .putString("sub_lang", subLang.value.name).putBoolean("ai_subs", aiSubs.value).apply()

    /** Brightness: the screen's own where the TV lets apps change it, and a dimming layer everywhere (Fire TV). */
    fun applyWindow(a: Activity?) {
        a ?: return
        runCatching {
            val lp = a.window.attributes
            lp.screenBrightness = if (brightness.floatValue >= 0.99f) -1f else brightness.floatValue.coerceIn(0.05f, 1f)
            a.window.attributes = lp
        }
    }

    // ---------------------------------------------------------------- Subtitles in the player

    private fun player(c: Context): PlayerEngine? = runCatching { PlaybackPresenter.instance(c).player }.getOrNull()

    /**
     * Picks the subtitle track for the chosen language: a real one first; with AI subtitles on, YouTube's
     * auto-generated one, then its machine translation into that language. Off turns subtitles off.
     */
    fun applySubtitles(c: Context): String {
        val pl = player(c) ?: return "Saved — applies when a video plays"
        val formats = runCatching { pl.subtitleFormats }.getOrNull().orEmpty()
        val want = subLang.value
        if (want == SubLang.OFF) {
            runCatching { pl.setFormat(FormatItem.SUBTITLE_NONE) }
            return "Subtitles off"
        }
        fun matches(f: FormatItem) = f.language?.lowercase()?.let { l -> want.names.any { l.contains(it) } } == true
        fun auto(f: FormatItem) = f.language?.endsWith("*") == true
        val human = formats.firstOrNull { matches(it) && !auto(it) }
        val generated = formats.firstOrNull { matches(it) && auto(it) }
        val pick = human ?: if (aiSubs.value) generated else null
        if (pick == null) return if (formats.isEmpty()) "This video has no subtitles" else "No ${want.label} subtitles" + if (!aiSubs.value) " — turn on AI subtitles" else ""
        runCatching { pl.setFormat(pick) }
        return if (pick === human) "${want.label} subtitles" else "${want.label} subtitles (AI)"
    }

    private var subsFor: String? = null
    private var subsRun = 0

    /**
     * Each new video: the chosen subtitles again, without touching the quick settings. Its subtitle list arrives a while
     * after the video starts (slower with YouTube's newer streams), so this waits for it — up to 30 s — applies the
     * choice, and once more a few seconds later in case the player set its own track meanwhile.
     */
    fun applyOnNewVideo(c: Context, videoId: String?) {
        load(c)
        if (subLang.value == SubLang.OFF || videoId == null || videoId == subsFor) return
        subsFor = videoId
        val run = ++subsRun
        val h = Handler(Looper.getMainLooper())
        var tries = 0
        val step = object : Runnable {
            override fun run() {
                if (run != subsRun) return // another video started
                val listed = runCatching { player(c)?.subtitleFormats }.getOrNull().orEmpty().isNotEmpty()
                if (listed) {
                    runCatching { applySubtitles(c) }
                    h.postDelayed({ if (run == subsRun) runCatching { applySubtitles(c) } }, 3000)
                } else if (++tries < 30) h.postDelayed(this, 1000)
            }
        }
        h.postDelayed(step, 1000)
    }
}

/** A dimming (and warming) layer over everything, from the quick settings' brightness and night tint. */
@Composable
fun BrightnessLayer() {
    if (LumenDimmer.active.value) return // the whole-TV layer already dims
    val b = Quick.brightness.floatValue
    val w = Quick.warmth.floatValue
    if (b < 0.99f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ((1f - b) * 0.85f).coerceIn(0f, 0.85f))))
    if (w > 0.01f) Box(Modifier.fillMaxSize().background(Color(0xFFFF8A3D).copy(alpha = w * 0.22f)))
}

/** The panel: slides in from the right, glass, tiles and sliders (Apple TV's Control Center). */
@Composable
fun QuickSettingsPanel(visible: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val first = remember { FocusRequester() }
    var message by remember { mutableStateOf<String?>(null) }
    // The panel's Bluetooth page (devices list) instead of the main page.
    var bluetooth by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (!visible) bluetooth = false }
    LaunchedEffect(visible) { FocusGate.panelOpen = visible; if (visible) { kotlinx.coroutines.delay(120); runCatching { first.requestFocus() } } }
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(2500); message = null } }
    AnimatedVisibility(visible, enter = slideInHorizontally { it / 3 } + fadeIn(), exit = slideOutHorizontally { it / 3 } + fadeOut()) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.45f to Color.Transparent, 1f to Color(0x99000000)))) {
            Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 28.dp, top = 28.dp, bottom = 28.dp).width(400.dp).fillMaxHeight()
                    .clip(RoundedCornerShape(30.dp)).background(Color(0xD91C1A24)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(30.dp))
                    .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    .padding(22.dp)
                    .onPreviewKeyEvent { k ->
                        val e = k.nativeKeyEvent
                        if (e.action == KeyEvent.ACTION_UP && e.keyCode == KeyEvent.KEYCODE_BACK && bluetooth) { bluetooth = false; true }
                        else if (e.action == KeyEvent.ACTION_UP && (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_MENU)) { onClose(); true } else false
                    },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (bluetooth) {
                    BluetoothList(onMessage = { message = it }, onBack = { bluetooth = false })
                    Spacer(Modifier.height(6.dp))
                    message?.let { T(it, 14.sp, Color.White, FontWeight.Medium, maxLines = 2) }
                } else {
                // Time and date, as Control Center opens with.
                val now = remember { java.util.Date() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(android.text.format.DateFormat.getTimeFormat(ctx).format(now), 30.sp, Color.White, FontWeight.SemiBold)
                        T(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(now), 13.sp, Color(0xB3FFFFFF))
                    }
                    Avatar(44.dp)
                }

                // Brightness, with sun icons at its ends.
                QuickSlider("Brightness", LumenIcons.Sun, Quick.brightness.floatValue, 0.15f, Modifier.focusRequester(first)) { Quick.brightness.floatValue = it; Quick.save(ctx); Quick.applyWindow(ctx as? Activity); LumenDimmer.apply(ctx) }
                QuickSlider("Night tint", LumenIcons.Moon, Quick.warmth.floatValue, 0f) { Quick.warmth.floatValue = it; Quick.save(ctx); LumenDimmer.apply(ctx) }
                // Brightness for the whole TV (every app), as Fire OS has no brightness of its own.
                var everywhere by remember { mutableStateOf(LumenDimmer.everywhere(ctx)) }
                Pill(if (everywhere) "✓ Brightness for the whole TV" else "Brightness for the whole TV", everywhere, icon = LumenIcons.Sun) {
                    if (LumenDimmer.setEverywhere(ctx, !everywhere)) { everywhere = !everywhere; message = if (everywhere) "Dims every app, not only Klio" else "Only Klio is dimmed" }
                    else message = "Allow \"Display over other apps\" for Klio first"
                }

                // Subtitles: language as a segmented row, AI subtitles as a tile.
                T("Subtitles", 13.sp, Color(0xB3FFFFFF), FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color(0x26FFFFFF)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubLang.values().forEach { l ->
                        Focusable(Modifier.weight(1f), onClick = { Quick.subLang.value = l; Quick.save(ctx); message = Quick.applySubtitles(ctx) }) { f ->
                            Box(
                                Modifier.fillMaxWidth().clip(CircleShape).background(if (Quick.subLang.value == l) Color.White else if (f) Color(0x40FFFFFF) else Color.Transparent)
                                    .padding(vertical = 9.dp), contentAlignment = Alignment.Center,
                            ) { T(l.label, 13.sp, if (Quick.subLang.value == l) Color.Black else Color.White, FontWeight.SemiBold) }
                        }
                    }
                }
                // The tiles that apply here, two per row, filled in order (no gaps when one isn't shown, e.g. Profiles
                // in the player).
                val tiles = mutableListOf<@Composable (Modifier) -> Unit>()
                tiles += { m -> QuickTile("AI subtitles", if (Quick.aiSubs.value) "Auto & translated" else "Off", LumenIcons.Sparkle, Quick.aiSubs.value, m) {
                    Quick.aiSubs.value = !Quick.aiSubs.value; Quick.save(ctx); message = Quick.applySubtitles(ctx)
                } }
                tiles += { m ->
                    val sleep = RelaxMode.endsAt
                    QuickTile("Sleep", if (sleep > 0) "${((sleep - System.currentTimeMillis()) / 60000).coerceAtLeast(1)} min" else "Off", LumenIcons.Moon, sleep > 0, m) {
                        message = Sleep.cycle(ctx)
                    }
                }
                tiles += { m -> QuickTile("Design", LumenPrefs.design(ctx).label, LumenIcons.Sparkle, false, m) {
                    val all = Design.values().filter { it != Design.CLASSIC }
                    val next = all[(all.indexOf(LumenPrefs.design(ctx)) + 1) % all.size]
                    LumenPrefs.setDesign(ctx, next); (ctx as? LumenActivity)?.state?.design = next; message = "Design: ${next.label}"
                } }
                tiles += { m ->
                    val cfg = LocalConfig.current
                    QuickTile("Mood", cfg.moodName(), LumenIcons.Sun, false, m) {
                        // The built-in moods, then yours, in a circle.
                        val keys = Mood.values().map { "m:" + it.name } + cfg.moods().map { "c:" + it.id }
                        val now = if (cfg.customMood.isNotBlank()) "c:" + cfg.customMood else "m:" + cfg.mood.name
                        val next = keys[(keys.indexOf(now) + 1).mod(keys.size)]
                        if (next.startsWith("c:")) cfg.customMood = next.removePrefix("c:") else { cfg.customMood = ""; cfg.mood = Mood.valueOf(next.removePrefix("m:")) }
                        cfg.save()
                        message = "Mood: ${cfg.moodName()}"
                    }
                }
                tiles += { m -> QuickTile("Player", "Quality, speed…", LumenIcons.Settings, false, m) {
                    LumenData.settingItems(ctx).firstOrNull { it.title.contains("Player", true) }?.onClick?.run()
                } }
                if (ctx is LumenActivity) tiles += { m -> QuickTile("Profiles", LumenData.accountName ?: "No account", LumenIcons.You, false, m) {
                    ctx.state.quickOpen = false; ctx.state.profilesOpen = true
                } }
                tiles += { m ->
                    @Suppress("UNUSED_VARIABLE") val btTick = LumenBluetooth.tick.intValue
                    val connected = remember(btTick, visible) { LumenBluetooth.devices(ctx).filter { it.connected }.map { it.name } }
                    QuickTile("Bluetooth", connected.firstOrNull()?.let { if (connected.size > 1) "$it +${connected.size - 1}" else it } ?: if (LumenBluetooth.on) "Devices" else "Off",
                        LumenIcons.Bluetooth, connected.isNotEmpty(), m) {
                        // Android 12+ asks once for Bluetooth access; Fire OS (Android 11) doesn't.
                        if (!LumenBluetooth.allowed(ctx) && android.os.Build.VERSION.SDK_INT >= 31) (ctx as? Activity)?.requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT), 71)
                        bluetooth = true
                    }
                }
                tiles += { m ->
                    LaunchedEffect(visible) { if (visible) KlioAirPlay.refresh(ctx) }
                    QuickTile("AirPlay", KlioAirPlay.label(ctx), LumenIcons.AirPlay, KlioAirPlay.on == true, m) { message = KlioAirPlay.toggle(ctx) }
                }
                // The minimized video: back to full screen.
                val pip = remember(visible) { runCatching { com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(ctx).isInPipMode }.getOrDefault(false) }
                if (pip) tiles += { m -> QuickTile("Back to video", "Full screen", LumenIcons.Play, true, m) {
                    onClose()
                    (ctx as? LumenActivity)?.maximizeVideo()
                } }
                tiles += { m ->
                    LaunchedEffect(Unit) { BtcTicker.load(ctx) }
                    QuickTile("BTC price", if (BtcTicker.on) BtcTicker.priceText() else "Off", LumenIcons.Chart, BtcTicker.on, m) { message = BtcTicker.toggle(ctx) }
                }
                tiles.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { tile -> tile(Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(6.dp))
                message?.let { T(it, 14.sp, Color.White, FontWeight.Medium, maxLines = 2) }
                T("≡ or Back closes", 12.sp, Color(0x80FFFFFF))
                } // main page
            }
        }
    }
}

/** Sleep timer from the quick settings: Off → 15 → 30 → 60 → 90 min → Off; stops the video when it's up. */
object Sleep {
    private val steps = listOf(15, 30, 60, 90)
    private var index = -1
    fun cycle(c: Context): String {
        index = if (index + 1 >= steps.size) -1 else index + 1
        if (index < 0) { RelaxMode.cancel(); return "Sleep timer off" }
        RelaxMode.startTimer(c, steps[index])
        return "Stops in ${steps[index]} min"
    }
}

@Composable
private fun QuickSlider(title: String, icon: ImageVector, value: Float, min: Float, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    Column {
        T(title, 13.sp, Color(0xB3FFFFFF), FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Focusable(
            modifier.fillMaxWidth().onPreviewKeyEvent { k ->
                val e = k.nativeKeyEvent
                if (e.action != KeyEvent.ACTION_DOWN) false
                else if (e.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { onChange((value - 0.05f).coerceIn(min, 1f)); true }
                else if (e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { onChange((value + 0.05f).coerceIn(min, 1f)); true }
                else false
            },
            onClick = { onChange(if (value >= 0.99f) min else (value + 0.25f).coerceAtMost(1f)) },
        ) { f ->
            // A tall rounded bar that fills, as Control Center's sliders.
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x33FFFFFF))
                    .then(if (f) Modifier.border(2.dp, Color.White, RoundedCornerShape(18.dp)) else Modifier),
            ) {
                Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).fillMaxHeight().background(Color(0xF2FFFFFF)))
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, 22.dp, Color(0xFF5A5A66))
                    Spacer(Modifier.weight(1f))
                    T("${(value * 100).toInt()}%", 14.sp, if (value > 0.85f) Color(0xFF2A2A33) else Color.White, FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun QuickTile(title: String, value: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Focusable(modifier, onClick = onClick) { f ->
        Column(
            Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(20.dp))
                .background(if (on) Color.White else Color(0x33FFFFFF))
                .then(if (f) Modifier.border(2.dp, if (on) Color(0xFF8C7BFF) else Color.White, RoundedCornerShape(22.dp)) else Modifier)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) Color(0xFF8C7BFF) else Color(0x40FFFFFF)), contentAlignment = Alignment.Center) { Icon(icon, 18.dp, Color.White) }
                Spacer(Modifier.width(10.dp))
                Column {
                    T(title, 14.sp, if (on) Color.Black else Color.White, FontWeight.SemiBold)
                    T(value, 12.sp, if (on) Color(0xFF55505F) else Color(0xB3FFFFFF))
                }
            }
        }
    }
}

/** The quick settings inside SmartTube's player (≡ opens it), with the brightness layer over the video. */
class PlayerQuick private constructor(private val view: ComposeView, private val root: View) {
    private val open = mutableStateOf(false)
    fun toggle() = set(!open.value)
    fun isOpen() = open.value

    /**
     * Opening moves focus into the panel; closing hands it back to the player. Before, the closed (invisible) panel
     * kept focus, so the remote did nothing until you left the video.
     */
    fun set(on: Boolean) {
        open.value = on
        if (on) {
            view.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            view.isFocusable = true
            view.requestFocus()
        } else {
            view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            view.isFocusable = false
            view.clearFocus()
            val target = (root as? ViewGroup)?.let { g -> (0 until g.childCount).map { g.getChildAt(it) }.firstOrNull { it !== view && it.isShown && it.requestFocus() } }
            if (target == null) root.requestFocus()
        }
    }

    companion object {
        @JvmStatic
        fun attach(activity: ComponentActivity, root: View): PlayerQuick? {
            if (LumenPrefs.design(activity) == Design.CLASSIC || KlioMode.mobile) return null
            val group = root as? FrameLayout ?: return null
            Quick.load(activity)
            Quick.applyWindow(activity)
            val cv = ComposeView(activity).apply {
                setViewTreeLifecycleOwner(activity); setViewTreeSavedStateRegistryOwner(activity)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            }
            group.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.NO_GRAVITY))
            val q = PlayerQuick(cv, root)
            cv.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            cv.isFocusable = false
            cv.setContent {
                TvCanvas {
                    CompositionLocalProvider(LocalLumen provides GlassTheme, LocalConfig provides remember { LumenConfig(activity) }) {
                        BrightnessLayer()
                        QuickSettingsPanel(q.open.value) { q.set(false) }
                    }
                }
            }
            return q
        }
    }
}
