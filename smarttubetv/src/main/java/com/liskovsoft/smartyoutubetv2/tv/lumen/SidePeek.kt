package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.view.FocusFinder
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/**
 * The Side Peek player (Glass Hero's "minimal player with an elegant side panel"): while SmartTube's player controls
 * are up, Up Next sits on the right of the video. Right from the controls moves into it, OK plays the video picked,
 * left goes back to the controls. SmartTube's player does all the playing.
 */
class SidePeek private constructor(
    private val root: ViewGroup,
    private val view: ComposeView,
    private val onPick: (Video) -> Unit,
    private val onChannel: () -> Unit,
) {
    private val videos = mutableStateOf<List<Video>>(emptyList())
    private val shown = mutableStateOf(false)
    private val focusIn = mutableStateOf(0)
    private var returnTo: View? = null

    var limit = 20
    private var wanted = false
    private var onControls = true
    private var transportId = 0

    fun setVideos(list: List<Video>) { if (list.isNotEmpty()) videos.value = list.filter { !it.isEmpty }.take(limit); update() }
    fun clear() { videos.value = emptyList() }
    fun setShown(on: Boolean) { wanted = on; update() }
    fun isShown() = shown.value
    private fun update() { shown.value = wanted && onControls && videos.value.isNotEmpty() }

    /** Shown with the control bar; down in the suggestions it steps away (they use the whole width). */
    private fun onFocus(v: View?) {
        if (v == null) return
        onControls = isInPanel(v) || isInside(v, transportId)
        update()
    }

    private fun isInside(v: View, id: Int): Boolean {
        if (id == 0) return true
        var p: View? = v
        while (p != null) { if (p.id == id) return true; p = p.parent as? View }
        return false
    }

    /** The panel ends just above the control bar, so the bar keeps the full width. */
    private fun fit() {
        if (!shown.value || transportId == 0) return
        val row = root.findViewById<View>(transportId) ?: return
        if (!row.isShown || row.height == 0) return
        val a = IntArray(2); val b = IntArray(2)
        row.getLocationInWindow(a); root.getLocationInWindow(b)
        val d = root.resources.displayMetrics.density
        val h = (a[1] - b[1] - (10 * d).toInt()).coerceAtLeast((180 * d).toInt())
        val lp = view.layoutParams
        if (kotlin.math.abs(lp.height - h) > 2) { lp.height = h; view.layoutParams = lp }
    }

    /**
     * Called for every key the player gets: right with nothing further right brings focus into the panel. True when
     * the key was used.
     */
    fun onKey(e: KeyEvent): Boolean {
        if (!shown.value || e.action != KeyEvent.ACTION_DOWN || e.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return false
        if (view.hasFocus()) return false
        val current = root.findFocus() ?: return false
        // On the seek bar ◀ ▶ seek; never take them there.
        if (current is com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.SeekBar || current is android.widget.SeekBar) return false
        if (current.id != View.NO_ID && runCatching { current.resources.getResourceEntryName(current.id) }.getOrNull() in setOf("playback_progress", "top_edge")) return false
        val next = FocusFinder.getInstance().findNextFocus(root, current, View.FOCUS_RIGHT)
        if (next != null && !isInPanel(next)) return false
        returnTo = current
        focusIn.value++
        return true
    }

    private fun isInPanel(v: View): Boolean {
        var p: View? = v
        while (p != null) { if (p === view) return true; p = p.parent as? View }
        return false
    }

    private fun leave() { returnTo?.requestFocus() ?: root.requestFocus() }

    private fun content() {
        view.setContent {
            TvCanvas { CompositionLocalProvider(LocalLumen provides GlassTheme) {
                val t = GlassTheme
                val first = remember { FocusRequester() }
                LaunchedEffect(focusIn.value) { if (focusIn.value > 0) runCatching { view.requestFocus(); first.requestFocus() } }
                AnimatedVisibility(shown.value, enter = slideInHorizontally { it / 2 } + fadeIn(), exit = slideOutHorizontally { it / 2 } + fadeOut()) {
                    Column(
                        Modifier.fillMaxSize().padding(top = 30.dp, bottom = 4.dp, end = 28.dp)
                            // Liquid glass, as the player's control bar.
                            .clip(RoundedCornerShape(26.dp)).background(Color(0x9915131D))
                            .background(Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x10FFFFFF), Color(0x08FFFFFF))))
                            .border(1.5.dp, Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x26FFFFFF))), RoundedCornerShape(26.dp))
                            .padding(18.dp)
                            .onPreviewKeyEvent { k ->
                                if (k.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT && k.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) { leave(); true } else false
                            },
                    ) {
                        T("Up Next", 20.sp, t.text, FontWeight.SemiBold)
                        Spacer(Modifier.height(14.dp))
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                            itemsIndexed(videos.value, key = { i, v -> (v.videoId ?: "") + i }) { i, v ->
                                Focusable(if (i == 0) Modifier.focusRequester(first) else Modifier, onClick = { onPick(v) }) { f ->
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (f) Color(0x40FFFFFF) else Color.Transparent)
                                            .then(if (f) Modifier.border(2.dp, t.focusBrush, RoundedCornerShape(14.dp)) else Modifier).padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(Modifier.size(128.dp, 72.dp).clip(RoundedCornerShape(10.dp)).background(t.surface)) {
                                            NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 320)
                                            v.badge?.takeIf { it.isNotBlank() }?.let { Badge(it, v.isLive, Modifier.align(Alignment.BottomEnd).padding(4.dp)) }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            T(v.title ?: "", 14.sp, t.text, FontWeight.Medium, maxLines = 2, lineHeight = 17.sp)
                                            T(v.secondTitle?.toString() ?: v.author ?: "", 11.sp, t.textDim, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Pill("More from this channel  ›", false) { onChannel() }
                    }
                }
            } }
        }
    }

    companion object {
        /** Adds the panel to the player's [root] when Side Peek is on and a Lumen design is in use; null otherwise. */
        @JvmStatic
        fun attach(activity: ComponentActivity, root: View, onPick: (Video) -> Unit, onChannel: () -> Unit): SidePeek? {
            if (!LumenPrefs.sidePeek(activity) || LumenPrefs.design(activity) == Design.CLASSIC) return null
            val group = root as? FrameLayout ?: return null
            val cv = ComposeView(activity).apply {
                setViewTreeLifecycleOwner(activity)
                setViewTreeSavedStateRegistryOwner(activity)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                isFocusable = false
            }
            val width = (activity.resources.displayMetrics.widthPixels * 0.32f).toInt()
            group.addView(cv, FrameLayout.LayoutParams(width, (activity.resources.displayMetrics.heightPixels * 0.58f).toInt(), Gravity.END or Gravity.TOP))
            return SidePeek(group, cv, onPick, onChannel).also { sp ->
                sp.limit = LumenConfig(activity).upNextCount.toInt()
                sp.transportId = activity.resources.getIdentifier("transport_row", "id", activity.packageName)
                group.viewTreeObserver.addOnGlobalFocusChangeListener { _, now -> sp.onFocus(now) }
                group.viewTreeObserver.addOnGlobalLayoutListener { runCatching { sp.fit() } }
                sp.content()
            }
        }
    }
}
