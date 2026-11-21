package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lumen TV's looks. Each is a whole layout with its own navigation logic, not only colors:
 * - [GLASS]: a glass sidebar, a full-bleed hero that follows the focused video, rows that slide up under a top tab bar,
 *   an Explore hub with category tiles and mixes, and the Side Peek player (Up Next beside the video).
 * - [CINEMATIC]: a slim sidebar plus top tabs (For you / Live / Subscriptions / Library), a rotating hero with Play now,
 *   live-first rows and a big-button "You" page.
 * - [NEON]: a sidebar with Live first, "Picked for you" with one large feature card, a live hub, a subscriptions page
 *   with channel avatars and filters, and glowing gradient focus rings.
 * - [CLASSIC]: SmartTube's own interface, unchanged.
 */
enum class Design(val label: String, val detail: String) {
    GLASS("Glass Hero", "Immersive hero, glass sidebar, Side Peek player (default)"),
    CINEMATIC("Cinematic", "Top tabs, rotating hero, live from your subscriptions first"),
    NEON("Neon Live", "Picked for you, live hub, subscriptions with channel bubbles"),
    ORBIT("Orbit", "Top shelf and floating tabs, posters that open up when you land on them"),
    STUDIO("Studio", "A tidy split view: sections on the left, a preview and gallery on the right"),
    GALLERY("Gallery", "No rows: categories on top (All first), everything as one tile gallery"),
    MOSAIC("Mosaic", "Categories down the left, a mosaic of big and small tiles beside them"),
    SPOTLIGHT("Spotlight", "The picture fills the screen; one shelf at the bottom, ▲ ▼ change shelf"),
    CLASSIC("Classic", "SmartTube's original interface"),
}

object LumenPrefs {
    private const val FILE = "lumen_prefs"
    private fun p(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun design(c: Context): Design = runCatching { Design.valueOf(p(c).getString("design", Design.GLASS.name)!!) }.getOrDefault(Design.GLASS)
    fun setDesign(c: Context, d: Design) = p(c).edit().putString("design", d.name).apply()

    fun sidePeek(c: Context) = p(c).getBoolean("side_peek", true)
    fun setSidePeek(c: Context, on: Boolean) = p(c).edit().putBoolean("side_peek", on).apply()

    fun heroMotion(c: Context) = p(c).getBoolean("hero_motion", true)
    fun setHeroMotion(c: Context, on: Boolean) = p(c).edit().putBoolean("hero_motion", on).apply()

    fun greetingName(c: Context): String = p(c).getString("greeting_name", "") ?: ""
    fun setGreetingName(c: Context, n: String) = p(c).edit().putString("greeting_name", n).apply()

    fun liveDictation(c: Context) = p(c).getBoolean("live_dictation", true)
    fun setLiveDictation(c: Context, on: Boolean) = p(c).edit().putBoolean("live_dictation", on).apply()

    fun dictationLanguage(c: Context): String = p(c).getString("dictation_lang", "") ?: ""
    fun setDictationLanguage(c: Context, l: String) = p(c).edit().putString("dictation_lang", l).apply()

    fun watchlist(c: Context): List<String> = p(c).getString("watchlist", "")!!.split('\n').filter { it.isNotBlank() }
    fun setWatchlist(c: Context, items: List<String>) = p(c).edit().putString("watchlist", items.joinToString("\n")).apply()

    fun relaxTimerMin(c: Context) = p(c).getInt("relax_timer", 0)
    fun setRelaxTimerMin(c: Context, m: Int) = p(c).edit().putInt("relax_timer", m).apply()
}

/** What a design draws with. */
data class LumenTheme(
    val design: Design,
    val background: Color,
    val surface: Color,
    val glass: Color,
    val glassBorder: Color,
    val text: Color,
    val textDim: Color,
    val accent: Color,
    val accent2: Color,
    val live: Color,
    val selectedNavBg: Color,
    val selectedNavText: Color,
    val cardCorner: Dp,
    val focusBrush: Brush,
    val focusScale: Float,
    val backdrop: List<Color>,
)

val GlassTheme = LumenTheme(
    design = Design.GLASS,
    background = Color(0xFF0B0A14),
    surface = Color(0xFF16141F),
    glass = Color(0x33FFFFFF),
    glassBorder = Color(0x2EFFFFFF),
    text = Color(0xFFF7F4FF),
    textDim = Color(0xB3E8E2F5),
    accent = Color(0xFFFF3B3B),
    accent2 = Color(0xFF8C7BFF),
    live = Color(0xFFE53935),
    selectedNavBg = Color(0xFFF4F0FF),
    selectedNavText = Color(0xFF15121F),
    cardCorner = 16.dp,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFD9D2FF))),
    focusScale = 1.06f,
    backdrop = listOf(Color(0xFF2B2050), Color(0xFF4A2C4F), Color(0xFF8A4B4A), Color(0xFF14121E)),
)

val CinematicTheme = LumenTheme(
    design = Design.CINEMATIC,
    background = Color(0xFF0A0A0C),
    surface = Color(0xFF17171B),
    glass = Color(0x26FFFFFF),
    glassBorder = Color(0x1FFFFFFF),
    text = Color(0xFFFFFFFF),
    textDim = Color(0xB3FFFFFF),
    accent = Color(0xFFFF0033),
    accent2 = Color(0xFF6E8BFF),
    live = Color(0xFFFF1E3C),
    selectedNavBg = Color(0xFFFFFFFF),
    selectedNavText = Color(0xFF0A0A0C),
    cardCorner = 12.dp,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFFFFF))),
    focusScale = 1.05f,
    backdrop = listOf(Color(0xFF1A0A0E), Color(0xFF3A0A14), Color(0xFF0A0A0C), Color(0xFF0A0A0C)),
)

val NeonTheme = LumenTheme(
    design = Design.NEON,
    background = Color(0xFF0B0712),
    surface = Color(0xFF17111F),
    glass = Color(0x24FFFFFF),
    glassBorder = Color(0x1FFFFFFF),
    text = Color(0xFFFFFFFF),
    textDim = Color(0xB3EDE6FF),
    accent = Color(0xFFFF2E63),
    accent2 = Color(0xFF7B3CFF),
    live = Color(0xFFFF1F4B),
    selectedNavBg = Color(0xFFF2EEFF),
    selectedNavText = Color(0xFF120C1C),
    cardCorner = 14.dp,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFFF2E9A), Color(0xFF8E5BFF), Color(0xFF3FA9FF))),
    focusScale = 1.07f,
    backdrop = listOf(Color(0xFF2A0A33), Color(0xFF55102E), Color(0xFF0B0712), Color(0xFF0B0712)),
)

val OrbitTheme = GlassTheme.copy(
    design = Design.ORBIT, background = Color(0xFF080A10), surface = Color(0xFF151A24), accent = Color(0xFF5AC8FA), accent2 = Color(0xFFB3E5FF),
    selectedNavBg = Color(0xFFFFFFFF), selectedNavText = Color(0xFF0A0C12), cardCorner = 18.dp, focusScale = 1.08f,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFFFFF))),
    backdrop = listOf(Color(0xFF14243A), Color(0xFF1A2236), Color(0xFF0C1018), Color(0xFF080A10)),
)

val StudioTheme = GlassTheme.copy(
    design = Design.STUDIO, background = Color(0xFF0D0D10), surface = Color(0xFF18181D), accent = Color(0xFFFFB648), accent2 = Color(0xFFFF7A59),
    selectedNavBg = Color(0xFFFFB648), selectedNavText = Color(0xFF16120A), cardCorner = 10.dp, focusScale = 1.04f,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFFFB648), Color(0xFFFF7A59))),
    backdrop = listOf(Color(0xFF2A1F12), Color(0xFF1C1712), Color(0xFF111014), Color(0xFF0D0D10)),
)

val GalleryTheme = GlassTheme.copy(
    design = Design.GALLERY, background = Color(0xFF0B0B0D), surface = Color(0xFF17171B), accent = Color(0xFFFF2D2D), accent2 = Color(0xFFFF8A65),
    textDim = Color(0xA6FFFFFF), selectedNavBg = Color(0xFFFFFFFF), selectedNavText = Color(0xFF0B0B0D), cardCorner = 14.dp, focusScale = 1.05f,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFFFFF))),
    backdrop = listOf(Color(0xFF2A0C0E), Color(0xFF1A0E10), Color(0xFF0E0E10), Color(0xFF0B0B0D)),
)

val MosaicTheme = GlassTheme.copy(
    design = Design.MOSAIC, background = Color(0xFF0C0D0F), surface = Color(0xFF17191C), accent = Color(0xFFC6F35B), accent2 = Color(0xFF6FD3A8),
    text = Color(0xFFF2F4EE), textDim = Color(0xB3F2F4EE), selectedNavBg = Color(0xFFC6F35B), selectedNavText = Color(0xFF0C0D0F), cardCorner = 14.dp, focusScale = 1.04f,
    focusBrush = Brush.linearGradient(listOf(Color(0xFFC6F35B), Color(0xFFC6F35B))),
    backdrop = listOf(Color(0xFF1C2414), Color(0xFF141A14), Color(0xFF0F1011), Color(0xFF0C0D0F)),
)

val SpotlightTheme = GlassTheme.copy(
    design = Design.SPOTLIGHT, background = Color(0xFF07090D), surface = Color(0xFF141820), accent = Color(0xFF9AD8FF), accent2 = Color(0xFF7FA8D8),
    text = Color.White, textDim = Color(0xC7FFFFFF), selectedNavBg = Color(0xEBFFFFFF), selectedNavText = Color(0xFF07090D), cardCorner = 16.dp, focusScale = 1.08f,
    focusBrush = Brush.linearGradient(listOf(Color.White, Color.White)),
    backdrop = listOf(Color(0xFF1A2A40), Color(0xFF14202E), Color(0xFF0B0F16), Color(0xFF07090D)),
)

fun themeFor(d: Design) = when (d) {
    Design.MOSAIC -> MosaicTheme
    Design.SPOTLIGHT -> SpotlightTheme
    Design.CINEMATIC -> CinematicTheme
    Design.NEON -> NeonTheme
    Design.ORBIT -> OrbitTheme
    Design.STUDIO -> StudioTheme
    Design.GALLERY -> GalleryTheme
    else -> GlassTheme
}

val LocalLumen = staticCompositionLocalOf { GlassTheme }
