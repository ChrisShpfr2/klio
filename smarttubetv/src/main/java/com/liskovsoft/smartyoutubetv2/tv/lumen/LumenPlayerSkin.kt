package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.app.Activity
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.SeekBar

/**
 * SmartTube's player controls in liquid glass (the Lumen designs): the control bar floats as a rounded pane of frosted
 * glass — a dark tint for legibility, a light sheen from the top, a bright rim — with a white progress line, a soft track
 * and glass bubbles behind the focused buttons. Only the look changes; every SmartTube button and feature stays.
 *
 * TVs on Android 11 and older can't blur what's behind a view, so the frost is painted: layers of translucent white
 * over a translucent dark base.
 */
object LumenPlayerSkin {
    private const val TAG_KEY = 0x4C554D45 // "LUME"

    @JvmStatic
    fun install(activity: Activity?, root: View?) {
        if (activity == null || root == null) return
        if (LumenPrefs.design(activity) == Design.CLASSIC) return
        val d = activity.resources.displayMetrics.density
        val ids = Ids(activity)
        root.viewTreeObserver.addOnGlobalLayoutListener { runCatching { style(root, d, ids) } }
    }

    private class Ids(private val a: Activity) {
        private fun id(name: String) = a.resources.getIdentifier(name, "id", a.packageName)
        val row = id("transport_row")
        val progress = id("playback_progress")
        val primary = id("controls_dock")
        val secondary = id("secondary_controls_dock")
        val button = id("button")
        val card = id("controls_card")
        val sidePeek = LumenPrefs.sidePeek(a)
    }

    private fun style(root: View, d: Float, ids: Ids) {
        if (ids.sidePeek) (if (ids.card != 0) root.findViewById<View>(ids.card) else null)?.let { c ->
            val end = (root.width * 0.33f).toInt()
            if (end > 0 && c.paddingRight != end) c.setPadding(c.paddingLeft, c.paddingTop, end, c.paddingBottom)
        }
        val row = if (ids.row != 0) root.findViewById<View>(ids.row) else null
        if (row != null && row.getTag(TAG_KEY) == null) {
            row.setTag(TAG_KEY, true)
            row.background = glass(28 * d, d)
            row.setPadding((26 * d).toInt(), (14 * d).toInt(), (26 * d).toInt(), (12 * d).toInt())
            (row.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.leftMargin = (36 * d).toInt(); lp.rightMargin = (36 * d).toInt(); lp.bottomMargin = (10 * d).toInt()
                row.layoutParams = lp
            }
        }
        // The progress: a white line on a soft glass track (the presenter may set its colours again on each bind).
        val pv: View? = if (ids.progress != 0) root.findViewById(ids.progress) else null
        pv?.let { v ->
            (v as? SeekBar)?.let { sb ->
                if (sb.progressColor != WHITE) { sb.setProgressColor(WHITE); sb.setSecondaryProgressColor(0x80FFFFFF.toInt()); sb.invalidate() }
                sb.setTrackColor(0x38FFFFFF)
            }
        }
        // Buttons: a glass bubble behind the focused one.
        for (dock in intArrayOf(ids.primary, ids.secondary)) {
            if (dock == 0) continue
            val g = root.findViewById<ViewGroup>(dock) ?: continue
            eachButton(g, ids.button) { b ->
                if (b.getTag(TAG_KEY) == null) { b.setTag(TAG_KEY, true); b.background = bubble(d) }
            }
        }
    }

    private fun eachButton(v: View, id: Int, f: (View) -> Unit) {
        if (v.id == id && id != 0) f(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) eachButton(v.getChildAt(i), id, f)
    }

    private const val WHITE = 0xFFFFFFFF.toInt()

    /** A pane of liquid glass: dark tint, top sheen, specular highlight, bright rim. */
    fun glass(radius: Float, d: Float): Drawable {
        val base = GradientDrawable().apply { cornerRadius = radius; setColor(0x8C15131D.toInt()) }
        val sheen = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x33FFFFFF, 0x14FFFFFF, 0x0AFFFFFF)).apply { cornerRadius = radius }
        val highlight = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x40FFFFFF, 0x00FFFFFF)).apply { cornerRadius = radius }
        val rim = GradientDrawable().apply { cornerRadius = radius; setColor(0); setStroke((1.5f * d).toInt().coerceAtLeast(1), 0x66FFFFFF) }
        return LayerDrawable(arrayOf(base, sheen, highlight, rim)).apply {
            val i = (1.5f * d).toInt()
            setLayerInset(2, i, i, i, (60 * d).toInt())
        }
    }

    /** The round glass behind a focused control button. */
    private fun bubble(d: Float): Drawable = StateListDrawable().apply {
        val on = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            colors = intArrayOf(0x66FFFFFF, 0x2EFFFFFF); orientation = GradientDrawable.Orientation.TOP_BOTTOM
            setStroke((1.5f * d).toInt().coerceAtLeast(1), 0xB3FFFFFF.toInt())
        }
        addState(intArrayOf(android.R.attr.state_focused), on)
        addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0) })
    }
}

/**
 * The player as YouTube's: the original audio (not a dub in the TV's language), the best picture and sound the TV
 * can play, and Up Next under the video (Down from the controls) instead of the side panel. Set once per profile;
 * changing them afterwards sticks.
 */
object KlioPlayerDefaults {
    @JvmStatic
    fun apply(c: android.content.Context) {
        val p = c.getSharedPreferences("lumen_prefs", android.content.Context.MODE_PRIVATE)
        if (p.getBoolean("player_defaults_v1", false)) return
        runCatching {
            val d = com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(c)
            d.audioLanguage = ""
            d.setFormat(d.defaultVideoFormat)
            d.setFormat(d.defaultAudioFormat)
        }
        c.getSharedPreferences("lumen_config", android.content.Context.MODE_PRIVATE).edit().putBoolean("side_peek", false).apply()
        p.edit().putBoolean("side_peek", false).putBoolean("player_defaults_v1", true).apply()
    }

    /**
     * 4K first: the player asks for 2160p60 (VP9) whenever the TV can decode it (the Fire TV 4K Max's MediaTek VP9 and
     * AV1 decoders go to 3840 × 2176), and YouTube's next best when a video has no 4K (the selector takes the closest
     * format at or below the one asked for). Set once per profile, over any earlier choice or preset.
     */
    @JvmStatic
    fun best4k(c: android.content.Context) {
        val p = c.getSharedPreferences("lumen_prefs", android.content.Context.MODE_PRIVATE)
        if (p.getBoolean("player_4k_v2", false)) return
        runCatching {
            val d = com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(c)
            val fourK = com.liskovsoft.sharedutils.helpers.DeviceHelpers.isVP9ResolutionSupported(2160)
            d.setFormat(if (fourK) com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.VIDEO_4K_VP9_60 else d.defaultVideoFormat)
            android.util.Log.w("KlioPlayer", "video format set: 4K=$fourK")
        }
        p.edit().putBoolean("player_4k_v2", true).apply()
    }
}
