package com.liskovsoft.smartyoutubetv2.tv.lumen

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/**
 * Design 6, "Gallery" (by Klio). No rows to swipe through sideways:
 * - **Top bar**: the logo and the places (Home, Explore, Subscriptions…), switching as you land on them.
 * - **Category tabs** under it: All first, then every Home row from Settings → Home (For You, Subscriptions, Trending…).
 * - **One tile gallery** fills the rest: four videos across (six Shorts), going down — it keeps loading as you go.
 *   All mixes every category: For You leads, the others take turns, nothing twice.
 * - The filter bar (and Refresh) sits between the tabs and the gallery.
 */
@Composable
fun GalleryDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val tabs = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(t.background)) {
        Box(Modifier.fillMaxSize().cached().background(Brush.verticalGradient(0f to t.backdrop.first().copy(alpha = 0.55f), 0.45f to t.background)))
        Column(Modifier.fillMaxSize()) {
            GalleryTop(tabs)
            Box(Modifier.weight(1f).leftEdge { runCatching { tabs.requestFocus() } }) {
                when (s.page) {
                    Page.HOME -> if (LocalConfig.current.homeView(LocalState.current.design) == HomeView.GALLERY) GalleryHome() else RowsHome()
                    Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.BELOW, gallery = true)
                    Page.SEARCH -> SearchPage()
                    Page.SETTINGS -> SettingsPage()
                    Page.SHORTS -> ShortsGrid()
                    Page.SUBSCRIPTIONS -> SubscriptionsPage(CardStyle.BELOW)
                    Page.YOU -> YouPage(CardStyle.BELOW)
                    Page.LIBRARY -> LibraryPage(CardStyle.BELOW)
                    Page.LIVE -> LivePage(CardStyle.LIVE)
                    Page.HISTORY -> HistoryPage(CardStyle.BELOW)
                    Page.CHANNEL -> ChannelPage(CardStyle.BELOW)
                    Page.PLAYLIST -> PlaylistPage(CardStyle.BELOW)
                }
            }
        }
    }
}

private val GALLERY_ICON_ONLY = setOf(NavKind.HISTORY, NavKind.SEARCH, NavKind.SETTINGS, NavKind.YOU)

@Composable
fun GalleryTop(current: FocusRequester) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val items = navEntries().sortedBy { it.kind in GALLERY_ICON_ONLY }
    val on = items.firstOrNull { navSelected(s.page, it.kind) }?.kind ?: NavKind.HOME
    Row(Modifier.fillMaxWidth().padding(start = Space.page, end = Space.page, top = 20.dp, bottom = 8.dp).loopFocus(false), verticalAlignment = Alignment.CenterVertically) {
        KlioMark(24.dp)
        Spacer(Modifier.width(28.dp))
        Row(Modifier.menuEnter(current, nav = true), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEach { n ->
                val sel = n.kind == on
                val m = if (sel) Modifier.focusRequester(current) else Modifier
                Focusable(m, selectOnFocus = cfg.menuOnFocus && !sel, onClick = { s.go(n.kind.page) }) { f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.clip(CircleShape).background(if (f) t.selectedNavBg else Color.Transparent).padding(horizontal = if (n.kind in GALLERY_ICON_ONLY) 10.dp else 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (n.kind in GALLERY_ICON_ONLY) Icon(n.icon, 19.dp, if (f) t.selectedNavText else if (sel) t.text else t.textDim)
                            else T(n.kind.label, 16.sp, if (f) t.selectedNavText else if (sel) t.text else t.textDim, if (sel) FontWeight.Bold else FontWeight.Medium)
                        }
                        // The page you're on: a short line under it.
                        Box(Modifier.padding(top = 3.dp).width(18.dp).height(3.dp).clip(CircleShape).background(if (sel) t.accent else Color.Transparent))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Clock()
        if (!KlioMode.mobile) RoundIcon(LumenIcons.Sliders) { s.quickOpen = true }
        if (cfg.topAvatar) { Spacer(Modifier.width(12.dp)); ProfileButton(38.dp) }
    }
}

/** A category tab's short name. */
fun HomeRowKind.tabLabel() = when (this) {
    HomeRowKind.CONTINUE -> "Continue"; HomeRowKind.BECAUSE -> "Because you watched"; HomeRowKind.LIVE -> "Live now"
    HomeRowKind.SUBSCRIPTIONS -> "Subscriptions"; HomeRowKind.MORE_HOME -> "More"; HomeRowKind.HISTORY -> "History"
    HomeRowKind.PLAYLISTS -> "Playlists"; else -> label
}

/** What All mixes, and how many each category puts in per turn (For You leads). */
val ALL_WEIGHT = mapOf(
    HomeRowKind.FOR_YOU to 3, HomeRowKind.SUBSCRIPTIONS to 2, HomeRowKind.BECAUSE to 1, HomeRowKind.LIVE to 1,
    HomeRowKind.MORE_HOME to 1, HomeRowKind.TRENDING to 1, HomeRowKind.NEW_TO_YOU to 1, HomeRowKind.GAMING to 1,
    HomeRowKind.NEWS to 1, HomeRowKind.SPORTS to 1,
)

/** Takes turns over the lists (each giving its weight per turn), keeping the first copy of each video. */
fun interleave(lists: List<Pair<List<Video>, Int>>): List<Video> {
    val its = lists.map { it.first.iterator() to it.second }
    val seen = HashSet<String>()
    val out = ArrayList<Video>()
    var any = true
    while (any) {
        any = false
        its.forEach { (it, w) ->
            var n = 0
            while (n < w && it.hasNext()) {
                val v = it.next()
                val id = v.videoId ?: v.playlistId ?: v.title ?: continue
                if (seen.add(id)) { out += v; n++ }
            }
            if (it.hasNext()) any = true
        }
    }
    return out
}

@Composable
fun GalleryHome(
    startPad: androidx.compose.ui.unit.Dp = Space.page,
    style: CardStyle = CardStyle.BELOW,
    header: (@Composable () -> Unit)? = null,
    focusFirstTile: Boolean = header == null,
) {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val kinds = cfg.rowsInOrder().filter { cfg.rowOn(it) }
    // Every category's videos (each loads its own feed once; All needs them all anyway).
    val all = kinds.associateWith { sectionVideos(it).second }
    // Only categories with something in them (they appear as their feeds arrive).
    // Subscriptions has its own place in the top bar, so it's not a tab here (its videos still go into All).
    val shownKinds = kinds.filter { it != HomeRowKind.SUBSCRIPTIONS && all[it].orEmpty().isNotEmpty() }
    var catName by rememberSaveable { mutableStateOf<String?>(null) }
    val cat = catName?.let { n -> shownKinds.firstOrNull { it.name == n } }
    val home = s.feed("home") { LumenData.home() }
    LaunchedEffect(all[HomeRowKind.FOR_YOU]?.firstOrNull()?.videoId) { if (s.heroDefault == null) s.heroDefault = all[HomeRowKind.FOR_YOU]?.firstOrNull() }

    val raw = if (cat == null) interleave(kinds.mapNotNull { k -> ALL_WEIGHT[k]?.let { w -> all[k].orEmpty().filter { !it.isShorts } to w } }) else all[cat].orEmpty()
    val videos = remember(raw, cfg.filterKey()) { cfg.keep(raw.distinctBy { it.videoId ?: it.playlistId ?: it.title }, cap = false) }
    val shorts = cat == HomeRowKind.SHORTS
    val cols = if (shorts) 6 else 4
    val current = remember { FocusRequester() }
    val filters = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    // A new category starts at its first row (under the design's own top part).
    // Another category: the tabs stay exactly where they are (only when they were scrolled up out of view does the
    // list come back to them), so moving along the tabs never makes the page jump.
    val tabsIndex = if (header != null) 1 else 0
    LaunchedEffect(catName) { if (grid.firstVisibleItemIndex > tabsIndex) runCatching { grid.scrollToItem(tabsIndex) } }
    // The first tile takes focus when Home opens (not when you're moving through the tabs) — unless the design's own
    // top part (a hero with Play) takes it.
    val firstTile = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }
    if (focusFirstTile && !focusedOnce && videos.isNotEmpty()) LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); if (FocusGate.auto) runCatching { firstTile.requestFocus() }; focusedOnce = true }
    val full = { _: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope -> GridItemSpan(cols) }
    // One scrolling page: the design's own top part, the categories (with Refresh + Filters on the right), then tiles.
    LazyVerticalGrid(
        GridCells.Fixed(cols), state = grid, modifier = Modifier.fillMaxSize().upWithinList(grid),
        contentPadding = PaddingValues(start = startPad, end = Space.page, top = 6.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        if (header != null) item(span = full, key = "header", contentType = "header") {
            // Full width (out of the grid's side padding), as the design draws it.
            Box(Modifier.padding(end = 0.dp).layoutFullWidth(startPad)) { header() }
        }
        item(span = full, key = "tabs", contentType = "tabs") {
            Column {
                Row(Modifier.fillMaxWidth().loopFocus(false), verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f).menuEnter(current), contentPadding = PaddingValues(end = 16.dp, top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item(key = "all") { Pill("All", cat == null, if (cat == null) Modifier.focusRequester(current) else Modifier, onFocusSelect = cat != null) { catName = null } }
                        items(shownKinds, key = { it.name }) { k -> Pill(k.tabLabel(), cat == k, if (cat == k) Modifier.focusRequester(current) else Modifier, onFocusSelect = cat != k) { catName = k.name } }
                    }
                    FilterButtons(onRefresh = { s.refreshRecs() }, first = filters)
                }
                FilterPanel(startPad = 0.dp)
            }
        }
        when {
            videos.isEmpty() && home.loading.value -> item(span = full) { Loading() }
            videos.isEmpty() && !LumenData.signedIn && cat != null -> item(span = full) { SignInHint() }
            videos.isEmpty() -> item(span = full) { Empty(if (PageFilter.active) "Nothing matches these filters" else "Nothing here yet") }
            else -> items(videos.size, key = { i -> (videos[i].videoId ?: videos[i].playlistId ?: "") + i }) { i ->
                if (i >= videos.size - 8) LaunchedEffect(videos.size) { loadMore(s, cat) }
                val v = videos[i]
                // Up from the first row goes to the categories, wherever along the row you are.
                val m = (if (i == 0) Modifier.focusRequester(firstTile) else Modifier).then(if (i < cols) Modifier.focusProperties { up = current } else Modifier)
                GrowFromLeft(i % cols == 0) {
                    if (shorts || v.isShorts) ShortCard(v, 180.dp, onFocus = { s.focused = it }, modifier = m)
                    else VideoCard(v, 270.dp, style, m, onFocus = { s.focused = it }, showMeta = true)
                }
            }
        }
    }
}

/** Lets a full-width grid item reach the screen's left edge again (the grid pads its items by [startPad]). */
private fun Modifier.layoutFullWidth(startPad: androidx.compose.ui.unit.Dp): Modifier = this.layout { measurable, constraints ->
    val extra = (startPad.roundToPx() + Space.page.roundToPx())
    val p = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = (constraints.minWidth + extra).coerceAtMost(constraints.maxWidth + extra)))
    layout(constraints.maxWidth, p.height) { p.place(-startPad.roundToPx(), 0) }
}

/** Up from the filter bar goes to the category tabs (the one you're on), wherever you are along the bar. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun galleryUp(tabs: FocusRequester): Modifier = Modifier.focusProperties {
    exit = { d ->
        when (d) {
            androidx.compose.ui.focus.FocusDirection.Up -> tabs
            // Right at the end of the bar stays put (it used to jump up to the quick settings icon).
            androidx.compose.ui.focus.FocusDirection.Right -> FocusRequester.Cancel
            else -> FocusRequester.Default
        }
    }
}.focusGroup()

/** The Gallery design's Home as rows (Settings → Design & mood → Home as: Rows). */
@Composable
fun RowsHome() {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val home = s.feed("home") { LumenData.home() }
    val filtersFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.foundation.lazy.LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(Space.rowGap)) {
        item(key = "filters") { FilterBar(onRefresh = { s.refreshRecs() }, first = filtersFocus) }
        var first = true
        cfg.rowsInOrder().filter { cfg.rowOn(it) }.forEach { kind ->
            val f = first; first = false
            item(key = "row:" + kind.name) { HomeRowView(kind, home.rows.value, if (f) filtersFocus else null, style = CardStyle.BELOW, startPad = Space.page, initialFocus = f) }
        }
    }
}

/** The next page of what the gallery shows (All: YouTube's Home and your subscriptions). */
fun loadMore(s: LumenState, cat: HomeRowKind?) {
    fun last(key: String) = s.feedRows(key).lastOrNull()?.let { s.more(key, it) }
    when (cat) {
        null -> { last("home"); last("subs") }
        HomeRowKind.FOR_YOU, HomeRowKind.MORE_HOME -> last("home")
        HomeRowKind.SUBSCRIPTIONS -> last("subs")
        HomeRowKind.SHORTS -> last("shorts")
        HomeRowKind.HISTORY -> s.feedRows("history").firstOrNull()?.let { s.more("history", it) }
        HomeRowKind.TRENDING, HomeRowKind.GAMING, HomeRowKind.NEWS, HomeRowKind.SPORTS -> last("hub:" + cat.name)
        else -> Unit
    }
}
