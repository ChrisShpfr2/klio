package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** A setting with a fixed set of choices. */
interface Choice { val label: String }

enum class Accent(override val label: String, val a: Long, val b: Long) : Choice {
    THEME("Design's own", 0, 0), RED("Red", 0xFFFF3040, 0xFFFF7A59), VIOLET("Violet", 0xFF8C7BFF, 0xFFC45CFF),
    BLUE("Blue", 0xFF3F8CFF, 0xFF22E1FF), CYAN("Cyan", 0xFF22E1FF, 0xFF4F8BFF), GREEN("Green", 0xFF2BD98A, 0xFF9BE15D),
    ORANGE("Orange", 0xFFFF8A3D, 0xFFFFC145), PINK("Pink", 0xFFFF4FD8, 0xFFFF7EB3), GOLD("Gold", 0xFFE8B84A, 0xFFFFE29F),
    WHITE("White", 0xFFF4F0FF, 0xFFB9B2D9),
}

enum class BackgroundStyle(override val label: String) : Choice {
    HERO("Video picture"), AURORA("Aurora gradient"), SOLID("Solid dark"), BLACK("AMOLED black"),
}

enum class Corners(override val label: String, val scale: Float) : Choice { SHARP("Sharp", 0.25f), ROUNDED("Rounded", 1f), EXTRA("Extra round", 1.6f) }
enum class TextSize(override val label: String, val scale: Float) : Choice { S("Small", 0.88f), M("Medium", 1f), L("Large", 1.12f), XL("Extra large", 1.25f) }
enum class CardSize(override val label: String, val scale: Float) : Choice { S("Small", 0.82f), M("Medium", 1f), L("Large", 1.18f), XL("Extra large", 1.35f) }
enum class TitlePlace(override val label: String) : Choice { DESIGN("Design's own"), ON_PICTURE("On the picture"), BELOW("Below the picture") }
enum class FocusStyle(override val label: String) : Choice { RING("Ring"), GLOW("Glow"), SCALE("Grow only"), RING_GLOW("Ring and glow") }
enum class FocusGrow(override val label: String, val scale: Float) : Choice { NONE("None", 1f), SUBTLE("Subtle", 1.03f), NORMAL("Normal", 1.06f), BIG("Big", 1.1f) }
enum class StartPage(override val label: String, val page: Page) : Choice {
    HOME("Home", Page.HOME), SUBSCRIPTIONS("Subscriptions", Page.SUBSCRIPTIONS), EXPLORE("Explore", Page.EXPLORE),
    SHORTS("Shorts", Page.SHORTS), LIVE("Live", Page.LIVE), LIBRARY("Library", Page.LIBRARY), SEARCH("Search", Page.SEARCH),
}
enum class HeroSpeed(override val label: String, val ms: Long) : Choice { OFF("Don't rotate", 0), SLOW("Every 15 s", 15000), NORMAL("Every 8 s", 8000), FAST("Every 5 s", 5000) }

enum class RowSpacing(override val label: String, val bottom: androidx.compose.ui.unit.Dp) : Choice { COMPACT("Compact", 4.dp), NORMAL("Normal", 12.dp), ROOMY("Roomy", 28.dp) }
enum class RowLength(override val label: String, val n: Int) : Choice { L10("10 videos", 10), L20("20 videos", 20), L30("30 videos", 30), L50("50 videos", 50), ALL("Everything", 1000) }
enum class HeroSize(override val label: String, val fraction: Float) : Choice { COMPACT("Compact", 0.62f), NORMAL("Normal", 0.8f), FULL("Full screen", 0.97f) }
enum class HeroSource(override val label: String) : Choice { DESIGN("Design's own"), RECOMMENDED("Recommended"), CONTINUE("Continue watching"), SUBSCRIPTIONS("New from subscriptions"), TRENDING("Trending") }
enum class MinLength(override val label: String, val seconds: Int) : Choice { OFF("Show all", 0), M1("Hide under 1 min", 60), M3("Hide under 3 min", 180), M10("Hide under 10 min", 600), M20("Hide under 20 min", 1200) }

/**
 * Moods: a whole palette laid over the design (background, surfaces, accents, the backdrop's light). "Design's own"
 * keeps each design's colors.
 */
enum class Mood(
    override val label: String, val detail: String, val bg: Long, val surface: Long, val a1: Long, val a2: Long,
    val backdrop: List<Long>, val light: Boolean = false,
) : Choice {
    DESIGN("Design's own", "Each design's colors", 0, 0, 0, 0, emptyList()),
    MIDNIGHT("Midnight Violet", "Dusky violet and soft rose", 0xFF0B0A14, 0xFF17142A, 0xFFB69CFF, 0xFFFF7EB3, listOf(0xFF2B2050, 0xFF4A2C4F, 0xFF1B1530, 0xFF0B0A14)),
    CRIMSON("Crimson Cinema", "Theater black with red light", 0xFF0A0708, 0xFF1A1214, 0xFFFF2D4B, 0xFFFF8A5B, listOf(0xFF3A0A14, 0xFF240A10, 0xFF120709, 0xFF0A0708)),
    NEON("Neon Nights", "Electric pink and cyan", 0xFF07060F, 0xFF151127, 0xFFFF3DCB, 0xFF22E1FF, listOf(0xFF2A0A40, 0xFF0A2A40, 0xFF0F0A1F, 0xFF07060F)),
    OCEAN("Ocean Deep", "Deep blue and teal", 0xFF04101A, 0xFF0C1E2C, 0xFF2EC5FF, 0xFF2BD9B0, listOf(0xFF06304A, 0xFF0A4A5A, 0xFF071A28, 0xFF04101A)),
    FOREST("Forest Mist", "Moss green and fog", 0xFF07110C, 0xFF12201A, 0xFF5BE38C, 0xFFC8E86B, listOf(0xFF103A24, 0xFF22402A, 0xFF0C1C14, 0xFF07110C)),
    SUNSET("Sunset Ember", "Warm orange into magenta", 0xFF120A0A, 0xFF231414, 0xFFFF8A3D, 0xFFFF4F8B, listOf(0xFF5A2410, 0xFF4A1430, 0xFF1F0E12, 0xFF120A0A)),
    ARCTIC("Arctic Frost", "Icy blue on slate", 0xFF0E141B, 0xFF1A2430, 0xFF9AD8FF, 0xFFE4F1FF, listOf(0xFF24384C, 0xFF31475C, 0xFF16202B, 0xFF0E141B)),
    NOIR("Mono Noir", "Black and white, nothing else", 0xFF000000, 0xFF141414, 0xFFFFFFFF, 0xFF9E9E9E, listOf(0xFF1E1E1E, 0xFF111111, 0xFF050505, 0xFF000000)),
    GOLD("Royal Gold", "Navy night with gold", 0xFF070B18, 0xFF121A30, 0xFFE8B84A, 0xFFFFE29F, listOf(0xFF14214A, 0xFF2A2A40, 0xFF0C1226, 0xFF070B18)),
    SAKURA("Sakura", "Plum night, blossom pink", 0xFF120A12, 0xFF22142A, 0xFFFF9EC7, 0xFFC9A7FF, listOf(0xFF3E1A3A, 0xFF4A2246, 0xFF1C0F1E, 0xFF120A12)),
}

/** How often the feeds load again by themselves (only while you're not pressing keys, so nothing moves under you). */
enum class AutoRefresh(override val label: String, val min: Int) : Choice { OFF("Off", 0), M5("Every 5 min", 5), M15("Every 15 min", 15), M30("Every 30 min", 30), H1("Every hour", 60) }

/**
 * Topics you can keep off Home (and the other feeds made for you): recognised from the title and channel. Explore's
 * own category, search and your subscriptions still show them.
 */
enum class Topic(val label: String, words: String) {
    GAMING("Gaming", "gaming|gameplay|gamer|let'?s ?play|lets ?play|playthrough|walkthrough|speedrun|e-?sports?|minecraft|fortnite|roblox|gta ?(v|5|6|vi|online)?|grand theft auto|valorant|league of legends|counter[- ]?strike|cs2|call of duty|warzone|apex legends|overwatch|pok[eé]mon|zelda|elden ring|ea ?fc ?\\d*|fifa ?\\d+|nintendo|playstation|ps5|xbox|steam deck|twitch|zocken|game ?review|video ?games?|gamescom|battlefield|cyberpunk|assassin'?s creed|red dead|skyrim|the sims|clash royale|brawl stars"),
    SPORTS("Sports", "highlights|bundesliga|champions league|premier league|la liga|nba|nfl|ufc|mma|formula ?1|f1|tennis|boxing|boxen|fußball|soccer|football match|goals"),
    NEWS("News", "news|nachrichten|breaking|tagesschau|heute journal|politik|politics|election|wahlkampf|bundestag"),
    MUSIC("Music", "official (music )?video|lyric video|lyrics|music video|\\bft\\.|feat\\.|remix|official audio|full album"),
    ;
    val regex = Regex("\\b($words)\\b", RegexOption.IGNORE_CASE)
    fun matches(v: com.liskovsoft.smartyoutubetv2.common.app.models.data.Video) = regex.containsMatchIn(v.title.orEmpty()) || regex.containsMatchIn(v.author.orEmpty())
}

/** Home as rows you scroll sideways, or as one tile gallery (chosen per design). */
enum class HomeView(override val label: String) : Choice { ROWS("Rows"), GALLERY("Gallery") }

/** A mood you made: a name, the background and two accent colors (the rest is worked out from them). */
data class CustomMood(val id: String, val name: String, val bg: Long, val a1: Long, val a2: Long) {
    fun toJson() = org.json.JSONObject().put("id", id).put("name", name).put("bg", bg).put("a1", a1).put("a2", a2)
    companion object {
        fun fromJson(o: org.json.JSONObject) = CustomMood(o.getString("id"), o.optString("name", "My mood"), o.getLong("bg"), o.getLong("a1"), o.getLong("a2"))
    }
}

/** How Home's For You is made. */
enum class RecsMode(override val label: String) : Choice { YOUTUBE("YouTube's own (as on YouTube)"), LUMEN("Klio's mix (re-ranked)") }

/** The rows Home can show, in the listener's order. */
enum class HomeRowKind(val label: String) {
    CONTINUE("Continue watching"), FOR_YOU("For You"), NEW_TO_YOU("New to you"), EXPLORE("Explore"), BECAUSE("Because you watched…"), SHORTS("Shorts"), LIVE("Live from your subscriptions"),
    SUBSCRIPTIONS("New from your subscriptions"), MORE_HOME("More from Home"), TRENDING("Trending"),
    GAMING("Gaming"), NEWS("News"), SPORTS("Sports"), HISTORY("Watch history"), PLAYLISTS("Your playlists"),
}

/** Sidebar entries that can be shown or hidden. */
enum class NavKind(val label: String, val page: Page) {
    HOME("Home", Page.HOME), SHORTS("Shorts", Page.SHORTS), EXPLORE("Explore", Page.EXPLORE), LIVE("Live", Page.LIVE),
    SUBSCRIPTIONS("Subscriptions", Page.SUBSCRIPTIONS), YOU("You", Page.YOU), LIBRARY("Library", Page.LIBRARY),
    HISTORY("History", Page.HISTORY), SEARCH("Search", Page.SEARCH), SETTINGS("Settings", Page.SETTINGS),
}

/**
 * Every Lumen TV setting, as live state: changing one redraws the app at once, and it's saved. Kept in plain shared
 * preferences (one key each) so a new setting never breaks an old install.
 */
class LumenConfig(private val c: Context) {
    private val p = c.getSharedPreferences("lumen_config", Context.MODE_PRIVATE)

    private fun <T : Enum<T>> en(key: String, def: T, values: Array<T>) = mutableStateOf(values.firstOrNull { it.name == p.getString(key, def.name) } ?: def)
    private fun bool(key: String, def: Boolean) = mutableStateOf(p.getBoolean(key, def))
    private fun flt(key: String, def: Float) = mutableStateOf(p.getFloat(key, def))
    private fun str(key: String, def: String) = mutableStateOf(p.getString(key, def) ?: def)

    // Look
    var accent by en("accent", Accent.THEME, Accent.values())
    var background by en("background", BackgroundStyle.HERO, BackgroundStyle.values())
    var backgroundDim by flt("bg_dim", 0.55f)
    var corners by en("corners", Corners.ROUNDED, Corners.values())
    var textSize by en("text_size", TextSize.M, TextSize.values())
    var cardSize by en("card_size", CardSize.M, CardSize.values())
    var titlePlace by en("title_place", TitlePlace.DESIGN, TitlePlace.values())
    var focusStyle by en("focus_style", FocusStyle.RING, FocusStyle.values())
    var focusGrow by en("focus_grow", FocusGrow.NORMAL, FocusGrow.values())
    var animations by bool("animations", true)
    var showClock by bool("clock", true)
    var sidebarLabels by bool("sidebar_labels", true)

    // Cards
    var cardViews by bool("card_views", true)
    var cardLikes by bool("card_likes", true)
    var cardDislikes by bool("card_dislikes", true)
    var cardDuration by bool("card_duration", true)
    var cardProgress by bool("card_progress", true)
    var cardChannel by bool("card_channel", true)
    var shortsSquare by bool("shorts_square", true)

    // Home
    var greeting by bool("greeting", true)
    var name by str("name", "")
    var heroFollowsFocus by bool("hero_follows", true)
    var heroSpeed by en("hero_speed", HeroSpeed.NORMAL, HeroSpeed.values())
    var startPage by en("start_page", StartPage.HOME, StartPage.values())
    var homeRows by str("home_rows", HomeRowKind.values().joinToString(",") { it.name })
    var hiddenRows by str("hidden_rows", "GAMING,NEWS,SPORTS,HISTORY,PLAYLISTS")
    /** Topics kept off Home (comma names of [Topic]). */
    var hiddenTopics by str("hidden_topics", "")
    var autoRefresh by en("auto_refresh", AutoRefresh.M15, AutoRefresh.values())
    var hiddenNav by str("hidden_nav", "")
    /** The order of the sidebar / top bar entries ("" = each design's own). */
    var navOrder by str("nav_order", "")

    // Home layout (more)
    var heroOn by bool("hero_on", true)
    var heroSize by en("hero_size", HeroSize.NORMAL, HeroSize.values())
    var heroSource by en("hero_source", HeroSource.DESIGN, HeroSource.values())
    var heroStats by bool("hero_stats", true)
    var heroPlayButton by bool("hero_play", true)
    var rowTitles by bool("row_titles", true)
    var rowLength by en("row_length", RowLength.L30, RowLength.values())
    var rowSpacing by en("row_spacing", RowSpacing.NORMAL, RowSpacing.values())
    var seeAllButtons by bool("see_all", true)
    var topSearch by bool("top_search", true)
    var topAvatar by bool("top_avatar", true)
    var topBell by bool("top_bell", true)

    // What's shown (filters, everywhere)
    var hideWatched by bool("hide_watched", false)
    var hideShorts by bool("hide_shorts", false)
    var hideLiveInFeeds by bool("hide_live", false)
    var hideUpcoming by bool("hide_upcoming", false)
    var minLength by en("min_length", MinLength.OFF, MinLength.values())
    var blockedWords by str("blocked_words", "")

    // Mood, profiles, recommendations, search
    var mood by en("mood", Mood.DESIGN, Mood.values())
    var welcomeScreen by bool("welcome", true)
    // YouTube's own recommendations by default (a new key, so earlier installs switch too); Klio's mix is opt-in.
    var recs by en("recs_v2", RecsMode.YOUTUBE, RecsMode.values())
    var searchHideWatched by bool("search_hide_watched", true)
    var recentSearches by str("recent_searches", "")
    /** Accounts left out of "Who's watching?" and the profile switcher (by e-mail or name, one per line). */
    var hiddenAccounts by str("hidden_accounts", "")
    /** The designs whose Home is a gallery (the others show rows). */
    var galleryDesigns by str("gallery_designs", "GALLERY")
    /** Your own moods (JSON), and the one in use ("" = the mood above). */
    var customMoods by str("custom_moods", "[]")
    var customMood by str("custom_mood", "")
    /** The mood being edited, shown live everywhere until it's saved or dropped (not saved). */
    var previewMood by mutableStateOf<CustomMood?>(null)

    /** Mosaic and Spotlight are their own layout unless rows were chosen for them ("-NAME" in the list). */
    private fun ownLayout(d: Design) = d == Design.MOSAIC || d == Design.SPOTLIGHT
    fun homeView(d: Design) = if (ownLayout(d)) (if ("-" + d.name in galleryDesigns.split(',')) HomeView.ROWS else HomeView.GALLERY)
        else if (d.name in galleryDesigns.split(',')) HomeView.GALLERY else HomeView.ROWS
    fun setHomeView(d: Design, v: HomeView) {
        val set = galleryDesigns.split(',').filter { it.isNotBlank() }.toMutableSet()
        if (ownLayout(d)) { if (v == HomeView.ROWS) set += "-" + d.name else set -= "-" + d.name }
        else if (v == HomeView.GALLERY) set += d.name else set -= d.name
        galleryDesigns = set.joinToString(","); save()
    }
    fun moods(): List<CustomMood> = runCatching {
        val a = org.json.JSONArray(customMoods); (0 until a.length()).map { CustomMood.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun saveMood(m: CustomMood) {
        val list = moods().filter { it.id != m.id } + m
        customMoods = org.json.JSONArray().apply { list.forEach { put(it.toJson()) } }.toString(); customMood = m.id; save()
    }
    fun deleteMood(id: String) {
        customMoods = org.json.JSONArray().apply { moods().filter { it.id != id }.forEach { put(it.toJson()) } }.toString()
        if (customMood == id) customMood = ""
        save()
    }
    /** The mood in use: what you're editing, else your own mood, else none (then [mood] applies). */
    fun activeCustom(): CustomMood? = previewMood ?: customMood.takeIf { it.isNotBlank() }?.let { id -> moods().firstOrNull { it.id == id } }
    /** The name of the mood in use. */
    fun moodName() = activeCustom()?.name ?: mood.label

    // Navigation & speed
    var menuOnFocus by bool("menu_on_focus", true)
    var hdPictures by bool("hd_pictures", true)

    // Player & search
    var sidePeek by bool("side_peek", LumenPrefs.sidePeek(c))
    var upNextCount by flt("up_next", 20f)
    var liveDictation by bool("live_dictation", true)
    var dictationLanguage by str("dictation_lang", "")
    var suggestions by bool("suggestions", true)

    fun rowsInOrder(): List<HomeRowKind> {
        val order = homeRows.split(',').mapNotNull { n -> HomeRowKind.values().firstOrNull { it.name == n } }.toMutableList()
        // Rows added in a newer Lumen go in their natural place (after the row before them), not at the end.
        HomeRowKind.values().forEachIndexed { i, k ->
            if (k !in order) {
                val after = HomeRowKind.values().take(i).lastOrNull { it in order }
                order.add(if (after == null) 0 else order.indexOf(after) + 1, k)
            }
        }
        return order
    }
    fun rowOn(r: HomeRowKind) = r.name !in hiddenRows.split(',')

    /** What the filters depend on: rows filter again only when one of them changes. */
    fun topicOn(t: Topic) = t.name !in hiddenTopics.split(',')
    fun filterKey() = listOf(hiddenTopics, hideWatched, hideShorts, hideLiveInFeeds, hideUpcoming, minLength, blockedWords, rowLength, PageFilter.key())

    /** A row's videos after Settings → What's shown (and the row length). */
    /** Remembers a search (newest first, ten kept). */
    fun rememberSearch(q: String) {
        val list = listOf(q) + recentSearches.split('\n').filter { it.isNotBlank() && !it.equals(q, true) }
        recentSearches = list.take(10).joinToString("\n"); save()
    }

    fun keep(list: List<com.liskovsoft.smartyoutubetv2.common.app.models.data.Video>, cap: Boolean = true, topics: Boolean = true): List<com.liskovsoft.smartyoutubetv2.common.app.models.data.Video> {
        val offTopics = if (topics) Topic.values().filter { !topicOn(it) } else emptyList()
        val list = if (offTopics.isEmpty()) list else list.filter { v -> offTopics.none { it.matches(v) } }
        val words = blockedWords.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val min = minLength.seconds
        val out = if (!hideWatched && !hideShorts && !hideLiveInFeeds && !hideUpcoming && min == 0 && words.isEmpty()) list else list.filter { v ->
            !(hideWatched && LumenData.progress(v) >= 90f) && !(hideShorts && v.isShorts) && !(hideLiveInFeeds && v.isLive) &&
                !(hideUpcoming && v.isUpcoming) && !(min > 0 && !v.isLive && seconds(v.badge) in 1 until min) &&
                (words.isEmpty() || words.none { w -> (v.title ?: "").lowercase().contains(w) || (v.author ?: "").lowercase().contains(w) })
        }
        val shown = PageFilter.apply(out) { seconds(it.badge) }
        return if (cap && shown.size > rowLength.n) shown.take(rowLength.n) else shown
    }

    private fun seconds(badge: String?): Int {
        val parts = badge?.trim()?.split(':')?.mapNotNull { it.toIntOrNull() } ?: return 0
        if (parts.isEmpty() || parts.size > 3) return 0
        return parts.fold(0) { a, n -> a * 60 + n }
    }
    /** The menu entries in your order (new ones in their natural place at the end). */
    fun navInOrder(): List<NavKind> {
        val order = navOrder.split(',').mapNotNull { n -> NavKind.values().firstOrNull { it.name == n } }
        return order + NavKind.values().filter { it !in order }
    }
    fun navIndex(n: NavKind) = navInOrder().indexOf(n)
    fun navOn(n: NavKind) = n == NavKind.HOME || n == NavKind.SETTINGS || n.name !in hiddenNav.split(',')

    /** Saves everything (called after each change). */
    fun save() {
        p.edit().apply {
            putString("accent", accent.name); putString("background", background.name); putFloat("bg_dim", backgroundDim)
            putString("corners", corners.name); putString("text_size", textSize.name); putString("card_size", cardSize.name)
            putString("title_place", titlePlace.name); putString("focus_style", focusStyle.name); putString("focus_grow", focusGrow.name)
            putBoolean("animations", animations); putBoolean("clock", showClock); putBoolean("sidebar_labels", sidebarLabels)
            putBoolean("card_views", cardViews); putBoolean("card_likes", cardLikes); putBoolean("card_dislikes", cardDislikes)
            putBoolean("card_duration", cardDuration); putBoolean("card_progress", cardProgress); putBoolean("card_channel", cardChannel)
            putBoolean("shorts_square", shortsSquare); putBoolean("greeting", greeting); putString("name", name)
            putBoolean("hero_follows", heroFollowsFocus); putString("hero_speed", heroSpeed.name); putString("start_page", startPage.name)
            putString("home_rows", homeRows); putString("hidden_rows", hiddenRows); putString("hidden_topics", hiddenTopics); putString("auto_refresh", autoRefresh.name); putString("hidden_nav", hiddenNav); putString("nav_order", navOrder)
            putBoolean("side_peek", sidePeek); putFloat("up_next", upNextCount); putBoolean("live_dictation", liveDictation)
            putString("dictation_lang", dictationLanguage); putBoolean("suggestions", suggestions)
            putBoolean("hero_on", heroOn); putString("hero_size", heroSize.name); putString("hero_source", heroSource.name)
            putBoolean("hero_stats", heroStats); putBoolean("hero_play", heroPlayButton); putBoolean("row_titles", rowTitles)
            putString("row_length", rowLength.name); putString("row_spacing", rowSpacing.name); putBoolean("see_all", seeAllButtons)
            putBoolean("top_search", topSearch); putBoolean("top_avatar", topAvatar); putBoolean("top_bell", topBell)
            putBoolean("hide_watched", hideWatched); putBoolean("hide_shorts", hideShorts); putBoolean("hide_live", hideLiveInFeeds)
            putBoolean("hide_upcoming", hideUpcoming); putString("min_length", minLength.name); putString("blocked_words", blockedWords)
            putBoolean("menu_on_focus", menuOnFocus); putBoolean("hd_pictures", hdPictures)
            putString("mood", mood.name); putBoolean("welcome", welcomeScreen); putString("recs_v2", recs.name)
            putBoolean("search_hide_watched", searchHideWatched); putString("recent_searches", recentSearches); putString("hidden_accounts", hiddenAccounts)
            putString("gallery_designs", galleryDesigns); putString("custom_moods", customMoods); putString("custom_mood", customMood)
        }.apply()
        LumenPrefs.setSidePeek(c, sidePeek)
        LumenPrefs.setGreetingName(c, name)
        LumenPrefs.setLiveDictation(c, liveDictation)
        LumenPrefs.setDictationLanguage(c, dictationLanguage)
    }

    fun reset() { p.edit().clear().apply() }

    /** The design's theme with these settings applied (accent, corners, focus). */
    fun apply(design: LumenTheme): LumenTheme {
        val own = activeCustom()
        val m = mood.takeIf { it != Mood.DESIGN && own == null }
        val base = if (own != null) customTheme(design, own) else if (m == null) design else design.copy(
            background = Color(m.bg), surface = Color(m.surface), accent = Color(m.a1), accent2 = Color(m.a2),
            backdrop = m.backdrop.map { Color(it) },
            focusBrush = if (m == Mood.NOIR) Brush.linearGradient(listOf(Color.White, Color.White)) else Brush.linearGradient(listOf(Color(m.a1), Color(m.a2))),
            selectedNavBg = if (m == Mood.NOIR) Color.White else Color(m.a1), selectedNavText = Color(0xFF0B0A10),
            live = if (m == Mood.NOIR) Color(0xFFE0E0E0) else design.live,
        )
        val acc = accent.takeIf { it != Accent.THEME }
        val a1 = acc?.let { Color(it.a) } ?: base.accent
        val a2 = acc?.let { Color(it.b) } ?: base.accent2
        val ring = when {
            acc != null -> Brush.linearGradient(listOf(a1, a2))
            else -> base.focusBrush
        }
        val bg = if (background == BackgroundStyle.BLACK) Color.Black else base.background
        return base.copy(
            accent = a1, accent2 = a2, focusBrush = ring, focusScale = focusGrow.scale,
            cardCorner = base.cardCorner * corners.scale, background = bg,
            selectedNavBg = if (acc != null && acc != Accent.WHITE) a1 else base.selectedNavBg,
            selectedNavText = if (acc != null && acc != Accent.WHITE) Color.White else base.selectedNavText,
        )
    }
}

/** A mood you made, over a design: surfaces and the backdrop's light are worked out from its three colors. */
fun customTheme(design: LumenTheme, m: CustomMood): LumenTheme {
    val bg = Color(m.bg); val a1 = Color(m.a1); val a2 = Color(m.a2)
    fun mix(a: Color, b: Color, f: Float) = Color(a.red * f + b.red * (1 - f), a.green * f + b.green * (1 - f), a.blue * f + b.blue * (1 - f), 1f)
    val mono = a1 == Color.White || (a1.red == a1.green && a1.green == a1.blue)
    return design.copy(
        background = bg, surface = mix(Color.White, bg, 0.07f), accent = a1, accent2 = a2,
        backdrop = listOf(mix(a1, bg, 0.28f), mix(a2, bg, 0.22f), mix(Color.White, bg, 0.04f), bg),
        focusBrush = Brush.linearGradient(listOf(a1, a2)), selectedNavBg = a1,
        selectedNavText = if (mono || (a1.red * 0.3f + a1.green * 0.59f + a1.blue * 0.11f) > 0.55f) Color(0xFF0B0A10) else Color.White,
    )
}

val LocalConfig = staticCompositionLocalOf<LumenConfig> { error("no config") }

@Suppress("unused") private val keepDp = 0.dp
