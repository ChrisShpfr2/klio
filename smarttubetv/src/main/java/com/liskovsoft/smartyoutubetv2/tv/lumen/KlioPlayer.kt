package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.leanback.widget.Action
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/**
 * The options starred in the player's More panel. They sit in a glass pill above the progress line (up to four),
 * per profile (lumen_prefs is the profile's own file). Kept by resource name, so builds don't mix them up.
 */
object KlioFavorites {
    const val MAX = 4
    private const val KEY = "player_favs"
    private val DEFAULT = listOf("action_video_speed", "action_pip")
    private fun p(c: Context) = c.getSharedPreferences("lumen_prefs", Context.MODE_PRIVATE)

    @JvmStatic
    fun get(c: Context): List<String> {
        val s = p(c).getString(KEY, null) ?: return DEFAULT
        return s.split(',').filter { it.isNotBlank() }
    }

    @JvmStatic
    fun key(c: Context, a: Action): String = runCatching { c.resources.getResourceEntryName(a.id.toInt()) }.getOrDefault(a.id.toString())

    /** Star / unstar; false when four are already starred. */
    fun toggle(c: Context, key: String): Boolean {
        val cur = get(c).toMutableList()
        if (cur.contains(key)) cur.remove(key) else { if (cur.size >= MAX) return false; cur.add(key) }
        p(c).edit().putString(KEY, cur.joinToString(",")).apply()
        return true
    }
}

/** Short names for the More panel (SmartTube's labels are long or missing for some). */
private val NAMES = mapOf(
    "lb_control_skip_previous" to "Previous", "lb_control_skip_next" to "Next video", "action_video_speed" to "Speed",
    "action_pip" to "Minimize", "action_playback_queue" to "Queue", "action_subscribe" to "Subscribe",
    "action_chat" to "Live chat", "action_search" to "Search", "action_info" to "Video info", "action_video_stats" to "Stats",
    "action_screen_dimming" to "Screen off", "action_sound_off" to "Sound off", "action_video_zoom" to "Zoom",
    "action_rotate" to "Rotate", "action_flip" to "Flip", "action_afr" to "Frame rate", "action_content_block" to "Skip sponsors",
    "action_seek_interval" to "Seek step", "action_share" to "Share",
)

fun klioActionName(c: Context, a: Action): String = NAMES[KlioFavorites.key(c, a)] ?: a.label1?.toString() ?: "Option"

/** The liquid glass of the mockups, painted (Fire TV can't blur the video behind a view): tint, sheen, rim. */
private fun Modifier.glass(shape: Shape, strong: Boolean = false): Modifier = this
    .clip(shape)
    .background(Color(if (strong) 0xE0141821 else 0x73141821), shape)
    .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.12f))), shape)
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.18f))), shape)

/** What the HUD needs from the player (implemented by PlaybackFragment). */
interface KlioHudSource {
    fun controlsShown(): Boolean
    fun suggestionsShown(): Boolean
    fun playing(): Boolean
    fun video(): Video?
}

/**
 * The parts of the player screen that aren't SmartTube's control row: the title, channel, views and upload date at the
 * top left, the quality and the clock at the top right, and the big glass ▶ in the middle while it's paused. It shows
 * and hides with the controls and never takes focus.
 */
object KlioHud {
    @JvmStatic
    fun attach(activity: ComponentActivity, root: View, source: KlioHudSource) {
        if (LumenPrefs.design(activity) == Design.CLASSIC) return
        val group = root as? FrameLayout ?: return
        val qualityId = activity.resources.getIdentifier("quality_info", "id", activity.packageName)
        BtcTicker.load(activity)
        val cv = ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity); setViewTreeSavedStateRegistryOwner(activity)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        group.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.NO_GRAVITY))
        cv.setContent {
            TvCanvas {
                var shown by remember { mutableStateOf(false) }
                var paused by remember { mutableStateOf(false) }
                var video by remember { mutableStateOf<Video?>(null) }
                var quality by remember { mutableStateOf("") }
                var clock by remember { mutableStateOf("") }
                var date by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                    while (true) {
                        runCatching {
                            shown = source.controlsShown() && !source.suggestionsShown()
                            paused = !source.playing()
                            video = source.video()
                            quality = (if (qualityId != 0) root.findViewById<TextView>(qualityId)?.text?.toString() else null).orEmpty()
                            clock = fmt.format(java.util.Date())
                        }
                        kotlinx.coroutines.delay(250)
                    }
                }
                val v = video
                LaunchedEffect(v?.videoId) { date = null; if (v != null) date = runCatching { LumenData.publishedDate(v) }.getOrNull() }
                val a by animateFloatAsState(if (shown) 1f else 0f, tween(220), label = "hud")
                if (a > 0.01f && v != null) Box(Modifier.fillMaxSize().alpha(a)) {
                    Box(Modifier.fillMaxWidth().height(200.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))))
                    Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 30.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            T(v.getTitleFull() ?: v.getTitle() ?: "", 26.sp, Color.White, FontWeight.Bold, maxLines = 2, lineHeight = 31.sp)
                            Spacer(Modifier.height(10.dp))
                            val parts = listOfNotNull(
                                v.author?.takeIf { it.isNotBlank() },
                                LumenData.viewsOf(v)?.split(" • ")?.firstOrNull { it.contains("view", true) || it.contains("watching", true) || it.contains("Aufruf", true) },
                                date?.let { d -> if (d.firstOrNull()?.isDigit() == true) "Published $d" else d } ?: LumenData.ageOf(v),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                parts.forEachIndexed { i, p ->
                                    if (i > 0) T("  ·  ", 14.sp, Color.White.copy(alpha = 0.7f))
                                    T(p, 14.sp, if (i == 0) Color.White else Color.White.copy(alpha = 0.82f), if (i == 0) FontWeight.SemiBold else FontWeight.Normal)
                                }
                            }
                        }
                        Spacer(Modifier.width(40.dp))
                        // The BTC window sits in the top right corner in the player: the chips go left of it.
                        val btc = if (BtcTicker.on) ((if (BtcTicker.style == TickerStyle.PRICE) 210f else 250f) * BtcTicker.size.scale + 24f - 48f + 14f).coerceAtLeast(0f) else 0f
                        Row(Modifier.padding(end = btc.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val q = shortQuality(quality)
                            if (q.isNotBlank()) Chip(q, FontWeight.Bold)
                            Chip(clock, FontWeight.SemiBold)
                        }
                    }
                    if (paused) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(140.dp).border(4.dp, Color.White.copy(alpha = 0.85f), CircleShape).padding(8.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(124.dp).glass(CircleShape), contentAlignment = Alignment.Center) {
                                Image(LumenIcons.Play, null, Modifier.padding(start = 6.dp).size(52.dp), colorFilter = ColorFilter.tint(Color.White))
                            }
                        }
                    }
                }
            }
        }
    }

    /** SmartTube's label "4K/60/VP9/HDR/5.1" → "4K · 60 · HDR". */
    private fun shortQuality(q: String): String {
        val parts = q.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        val res = parts.firstOrNull() ?: return ""
        val fps = parts.getOrNull(1)?.takeIf { f -> f.all { it.isDigit() } && f.toInt() > 30 }
        val hdr = parts.firstOrNull { it.contains("HDR", true) }?.let { "HDR" }
        return listOfNotNull(res, fps, hdr).joinToString(" · ")
    }

    @Composable
    private fun Chip(text: String, weight: FontWeight) {
        Box(Modifier.height(34.dp).glass(RoundedCornerShape(50)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            T(text, 14.sp, Color.White, weight)
        }
    }
}

/**
 * The More panel (the ⋯ button): every player option that isn't on the bar, as glass tiles. OK runs it; holding OK
 * stars it, and starred options show in the pill on the player screen. Back closes.
 */
class KlioMore private constructor(private val view: ComposeView, private val root: View) {
    private val open = mutableStateOf(false)
    private val version = mutableIntStateOf(0)
    private var actions: () -> List<Action> = { emptyList() }
    private var perform: (Action) -> Unit = {}
    private var favoritesChanged: () -> Unit = {}

    fun isOpen() = open.value

    fun show() = set(true)
    fun close() = set(false)

    private fun set(on: Boolean) {
        open.value = on
        if (on) {
            version.intValue++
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
        fun attach(activity: ComponentActivity, root: View, actions: () -> List<Action>, perform: (Action) -> Unit, favoritesChanged: () -> Unit): KlioMore? {
            if (LumenPrefs.design(activity) == Design.CLASSIC) return null
            val group = root as? FrameLayout ?: return null
            val cv = ComposeView(activity).apply {
                setViewTreeLifecycleOwner(activity); setViewTreeSavedStateRegistryOwner(activity)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            }
            group.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.NO_GRAVITY))
            val m = KlioMore(cv, root)
            m.actions = actions; m.perform = perform; m.favoritesChanged = favoritesChanged
            cv.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            cv.isFocusable = false
            cv.setContent { TvCanvas { m.Panel(activity) } }
            return m
        }
    }

    @Composable
    private fun Panel(ctx: Context) {
        val visible = open.value
        AnimatedVisibility(visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            AnimatedVisibility(visible, enter = slideInHorizontally(tween(200)) { it / 3 } + fadeIn(tween(200)), exit = slideOutHorizontally(tween(160)) { it / 3 } + fadeOut(tween(160))) {
                val v = version.intValue
                val list = remember(v) { actions() }
                var favs by remember(v) { mutableStateOf(KlioFavorites.get(ctx)) }
                var message by remember(v) { mutableStateOf<String?>(null) }
                val first = remember { FocusRequester() }
                LaunchedEffect(v) { FocusGate.panelOpen = true; kotlinx.coroutines.delay(120); runCatching { first.requestFocus() } }
                LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(2500); message = null } }
                // Below the BTC window (it sits in the top right corner in the player).
                val top = if (BtcTicker.on) 20f + (if (BtcTicker.style == TickerStyle.PRICE) 72f else 110f) * BtcTicker.size.scale + 12f else 28f
                Column(
                    Modifier.padding(start = 28.dp, end = 28.dp, bottom = 28.dp, top = top.dp).width(560.dp).fillMaxHeight().glass(RoundedCornerShape(32.dp), strong = true).padding(24.dp)
                        .trapFocus()
                        .onPreviewKeyEvent { k ->
                            val e = k.nativeKeyEvent
                            if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) close(); true } else false
                        },
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        T("More", 22.sp, Color.White, FontWeight.ExtraBold, Modifier.weight(1f))
                        T("Hold OK to ★ favorite  ·  Back closes", 13.sp, Color.White.copy(alpha = 0.75f))
                    }
                    T(message ?: "★ Favorites show on the player screen (${favs.size} of ${KlioFavorites.MAX})", 13.sp,
                        if (message != null) Color(0xFFFFC94A) else Color.White.copy(alpha = 0.78f))
                    list.chunked(4).forEachIndexed { r, row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEachIndexed { c, a ->
                                val key = KlioFavorites.key(ctx, a)
                                val fav = favs.contains(key)
                                Tile(
                                    a, klioActionName(ctx, a), fav,
                                    Modifier.weight(1f).then(if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier),
                                    onClick = { close(); view.post { perform(a) } },
                                    onLong = {
                                        if (KlioFavorites.toggle(ctx, key)) { favs = KlioFavorites.get(ctx); favoritesChanged() }
                                        else message = "Four favorites at most: hold OK on one to unstar it first"
                                    },
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        LaunchedEffect(visible) { if (!visible) FocusGate.panelOpen = false }
    }

    @Composable
    private fun Tile(a: Action, name: String, fav: Boolean, modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit) {
        val icon = remember(a, a.icon) { runCatching { a.icon?.toBitmap(64, 64)?.asImageBitmap() }.getOrNull() }
        Focusable(modifier.height(76.dp), onLongClick = onLong, onClick = onClick) { f ->
            val shape = RoundedCornerShape(20.dp)
            val bg = when {
                f -> Modifier.clip(shape).background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.8f))), shape)
                fav -> Modifier.clip(shape).background(Brush.linearGradient(listOf(Color(0x38FFC94A), Color(0x0DFFC94A))), shape).border(1.dp, Color(0x99FFC94A), shape)
                else -> Modifier.clip(shape).background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f))), shape)
                    .border(1.dp, Color.White.copy(alpha = 0.2f), shape)
            }
            Box(Modifier.fillMaxSize().then(bg)) {
                Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (icon != null) Image(icon, null, Modifier.size(26.dp), colorFilter = if (f) ColorFilter.tint(Color(0xFF10141A)) else null)
                    Spacer(Modifier.height(6.dp))
                    T(name, 13.sp, if (f) Color(0xFF10141A) else Color.White, FontWeight.SemiBold)
                }
                T(if (fav) "★" else "☆", 14.sp, if (fav) (if (f) Color(0xFFB87900) else Color(0xFFFFC94A)) else (if (f) Color(0x5510141A) else Color.White.copy(alpha = 0.3f)),
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 10.dp))
            }
        }
    }
}
