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
 * Klio's player (the mockups): SmartTube's control row as liquid glass. Above the progress, two glass pills (the
 * favorites from the More panel on the left; like, dislike, comments, save and the channel on the right); below it ▶ and the time
 * pill on the left, Up next in the middle, autoplay, subtitles, quality and More on the right, each a glass circle.
 * The title, quality and clock at the top and the big ▶ while paused are KlioHud's. Only the look changes; every
 * SmartTube button and feature stays (the rest are in the More panel).
 *
 * TVs on Android 11 and older can't blur what's behind a view, so the frost is painted: translucent white over a
 * translucent dark tint, with a bright rim.
 */
object LumenPlayerSkin {
    private const val TAG_KEY = 0x4C554D45 // "LUME"

    @JvmStatic
    fun install(activity: Activity?, root: View?) {
        if (activity == null || root == null) return
        if (LumenPrefs.design(activity) == Design.CLASSIC) return
        val ids = Ids(activity)
        root.viewTreeObserver.addOnGlobalLayoutListener { runCatching { style(root, ids) } }
        // The controls appear (focus comes into the bar from elsewhere): focus on play / pause — not on a pill above.
        root.viewTreeObserver.addOnGlobalFocusChangeListener { old, now ->
            // Only while the bar is really on screen: when a video starts, Leanback puts focus into the hidden bar,
            // and moving it there showed play / pause's label on its own at the bottom left.
            if (ids.row != 0 && inside(now, ids.row) && !inside(old, ids.row) && !inside(now, ids.primary) && visible(root.findViewById(ids.row)))
                root.post { runCatching { focusPlay(root, ids) } }
        }
    }

    private class Ids(private val a: Activity) {
        private fun id(name: String) = a.resources.getIdentifier(name, "id", a.packageName)
        val row = id("transport_row")
        val progress = id("playback_progress")
        val primary = id("controls_dock")
        val secondary = id("secondary_controls_dock")
        val button = id("button")
        val card = id("controls_card")
        val timeInfo = id("time_info")
        /** The progress line in the design's / mood's accent color. */
        val accent: Int = runCatching {
            val cfg = LumenConfig(a)
            val t = cfg.apply(themeFor(LumenPrefs.design(a)))
            android.graphics.Color.argb((t.accent.alpha * 255).toInt(), (t.accent.red * 255).toInt(), (t.accent.green * 255).toInt(), (t.accent.blue * 255).toInt())
        }.getOrDefault(0xFF4CD787.toInt())
    }

    /** On screen and not faded out (Leanback hides the controls by fading their parents). */
    private fun visible(v: View?): Boolean {
        if (v == null || !v.isShown) return false
        var a = 1f
        var p: View? = v
        while (p != null) { a *= p.alpha; p = p.parent as? View }
        return a > 0.9f
    }

    private fun inside(v: View?, id: Int): Boolean {
        var p: View? = v
        while (p != null) { if (p.id == id) return true; p = p.parent as? View }
        return false
    }

    private fun bar(root: View, dock: Int): ViewGroup? =
        (if (dock != 0) root.findViewById<ViewGroup>(dock) else null)?.let { d -> (0 until d.childCount).map { d.getChildAt(it) }.firstOrNull { it is ViewGroup } as? ViewGroup }

    private fun style(root: View, ids: Ids) {
        if (root.width <= 0) return
        val u = maxOf(root.width, root.height) / 1280f // one unit of the 1280 × 720 mockups, in pixels
        // The title above the bar: KlioHud shows it at the top instead.
        (if (ids.card != 0) root.findViewById<View>(ids.card) else null)?.let { if (it.visibility != View.GONE) it.visibility = View.GONE }
        val row = if (ids.row != 0) root.findViewById<View>(ids.row) else null
        if (row != null && row.getTag(TAG_KEY) == null) {
            row.setTag(TAG_KEY, true)
            row.background = null
            row.setPadding((48 * u).toInt(), (6 * u).toInt(), (48 * u).toInt(), (14 * u).toInt())
            (row.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.leftMargin = 0; lp.rightMargin = 0; lp.bottomMargin = 0
                row.layoutParams = lp
            }
        }
        // The progress: the accent colour on a soft glass track (the presenter may set its colours again on each bind).
        val pv: View? = if (ids.progress != 0) root.findViewById(ids.progress) else null
        (pv as? SeekBar)?.let { sb ->
            if (sb.progressColor != ids.accent) { sb.setProgressColor(ids.accent); sb.setSecondaryProgressColor(0x66FFFFFF); sb.invalidate() }
            sb.setTrackColor(0x38FFFFFF)
        }
        // Above the progress: two glass pills (favorites | like, dislike, save, channel), a bubble behind the focused one.
        bar(root, ids.secondary)?.let { b ->
            if (b.getTag(TAG_KEY) == null) {
                b.setTag(TAG_KEY, true)
                b.background = GroupPills(b, 5, u)
                b.setPadding((4 * u).toInt(), (5 * u).toInt(), (4 * u).toInt(), (5 * u).toInt())
            }
            eachButton(b, ids.button) { v -> if (v.getTag(TAG_KEY) != "bubble") { v.setTag(TAG_KEY, "bubble"); v.background = bubble(u) } }
        }
        // Below: every button a glass circle.
        val primary = bar(root, ids.primary)
        primary?.let { b -> eachButton(b, ids.button) { v -> if (v.getTag(TAG_KEY) != "circle") { v.setTag(TAG_KEY, "circle"); v.background = circle(u) } } }
        // The time pill right after ▶ (and Live).
        val time = if (ids.timeInfo != 0) root.findViewById<View>(ids.timeInfo) else null
        if (time != null && primary != null && primary.childCount >= 6) {
            if (time.getTag(TAG_KEY) == null) {
                time.setTag(TAG_KEY, true)
                time.background = pill(u)
                time.setPadding((16 * u).toInt(), (9 * u).toInt(), (16 * u).toInt(), (9 * u).toInt())
            }
            val lastLeft = primary.getChildAt(primary.childCount - 6)
            val dock = primary.parent as? View
            val start = (dock?.left ?: 0) + primary.left + lastLeft.right + (10 * u).toInt()
            (time.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (kotlin.math.abs(lp.marginStart - start) > 1) { lp.marginStart = start; time.layoutParams = lp }
            }
        }
    }

    private fun focusPlay(root: View, ids: Ids) {
        val b = bar(root, ids.primary) ?: return
        val buttons = ArrayList<View>()
        eachButton(b, ids.button) { buttons += it }
        buttons.firstOrNull()?.requestFocus()
    }

    private fun eachButton(v: View, id: Int, f: (View) -> Unit) {
        if (v.id == id && id != 0) f(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) eachButton(v.getChildAt(i), id, f)
    }

    /** A pane of liquid glass: dark tint, top sheen, specular highlight, bright rim (the quick settings use it too). */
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

    private fun glassShape(shape: Int, radius: Float, u: Float, tint: Int, top: Int, bottom: Int, rim: Int, rimWidth: Float): Drawable {
        fun g() = GradientDrawable().apply { this.shape = shape; if (shape == GradientDrawable.RECTANGLE) cornerRadius = radius }
        val base = g().apply { setColor(tint) }
        val sheen = g().apply { orientation = GradientDrawable.Orientation.TL_BR; colors = intArrayOf(top, bottom, top and 0x00FFFFFF or ((top ushr 25) shl 24)) }
        val edge = g().apply { setColor(0); setStroke((rimWidth * u).toInt().coerceAtLeast(1), rim) }
        return LayerDrawable(arrayOf(base, sheen, edge))
    }

    /** The time pill. */
    private fun pill(u: Float) = glassShape(GradientDrawable.RECTANGLE, 999f, u, 0x59141821, 0x38FFFFFF, 0x0FFFFFFF, 0x59FFFFFF, 1f)

    /** A glass circle behind each button under the progress; brighter, with a white ring, when focused. */
    private fun circle(u: Float): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), glassShape(GradientDrawable.OVAL, 0f, u, 0x66141821, 0xB3FFFFFF.toInt(), 0x59FFFFFF, 0xFFFFFFFF.toInt(), 3f))
        addState(intArrayOf(), glassShape(GradientDrawable.OVAL, 0f, u, 0x59141821, 0x38FFFFFF, 0x0FFFFFFF, 0x52FFFFFF, 1f))
    }

    /** The round glass behind a focused button inside a pill. */
    private fun bubble(u: Float): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), glassShape(GradientDrawable.OVAL, 0f, u, 0x00000000, 0x80FFFFFF.toInt(), 0x40FFFFFF, 0xF2FFFFFF.toInt(), 2f))
        addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0) })
    }

    /** Glass pills behind the button groups of a bar: the first ones, and the last [rightCount]. */
    private class GroupPills(private val bar: ViewGroup, private val rightCount: Int, private val u: Float) : Drawable() {
        private val tint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0x66141821 }
        private val sheen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeWidth = maxOf(1f, 1.2f * u); color = 0x61FFFFFF
        }
        private val r = android.graphics.RectF()

        override fun draw(canvas: android.graphics.Canvas) {
            val n = bar.childCount
            if (n == 0) return
            val right = maxOf(0, n - rightCount)
            if (right > 0) group(canvas, 0, right - 1)
            group(canvas, right, n - 1)
        }

        private fun group(canvas: android.graphics.Canvas, from: Int, to: Int) {
            if (from > to) return
            var top = Int.MAX_VALUE; var bottom = 0
            for (i in from..to) { val c = bar.getChildAt(i); top = minOf(top, c.top); bottom = maxOf(bottom, c.bottom) }
            val pad = 4 * u
            r.set(maxOf(0f, bar.getChildAt(from).left - pad), maxOf(0f, top - pad), minOf(bar.width.toFloat(), bar.getChildAt(to).right + pad), minOf(bar.height.toFloat(), bottom + pad))
            val radius = r.height() / 2
            canvas.drawRoundRect(r, radius, radius, tint)
            sheen.shader = android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, intArrayOf(0x38FFFFFF, 0x0DFFFFFF, 0x1FFFFFFF), null, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRoundRect(r, radius, radius, sheen)
            val h = rim.strokeWidth / 2
            r.inset(h, h)
            canvas.drawRoundRect(r, radius - h, radius - h, rim)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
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

/** How far a gamepad's triggers skip (10 seconds, as on YouTube; the player has no skip buttons — ◀ ▶ seek). */
enum class SkipStep(override val label: String, val seconds: Int) : Choice { S5("5 seconds", 5), S10("10 seconds", 10), S15("15 seconds", 15), S30("30 seconds", 30), S60("1 minute", 60) }

object PlayerSkip {
    private fun p(c: android.content.Context) = c.getSharedPreferences("lumen_prefs", android.content.Context.MODE_PRIVATE)
    fun step(c: android.content.Context): SkipStep = runCatching { SkipStep.valueOf(p(c).getString("skip_step", null)!!) }.getOrDefault(SkipStep.S10)
    fun set(c: android.content.Context, s: SkipStep) = p(c).edit().putString("skip_step", s.name).apply()
    @JvmStatic fun ms(c: android.content.Context): Long = step(c).seconds * 1000L
}
