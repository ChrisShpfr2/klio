package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/**
 * Design 3, "Neon Live". Logic, as in the screenshot:
 * - Sidebar: Home, Live, Subscriptions, Shorts, Explore, Library, Search; search, notifications and you at the top right.
 * - Home ("Picked for you 🔥"): the first pick as a large feature card beside four smaller ones, then LIVE FROM YOUR
 *   SUBSCRIPTIONS (with viewer counts), then New from channels you follow.
 * - Live: "Your subscriptions are live" as big cards (channel, title, when it started), then More live streams.
 * - Subscriptions: your channels as bubbles (LIVE under the ones streaming), filters All / Videos / Live / Shorts, and
 *   the feed as a grid with New and LIVE badges.
 * - Focus: a pink-to-blue glowing ring that grows with the card.
 */
@Composable
fun NeonDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    Box(Modifier.fillMaxSize()) {
        // The glows, painted once into a cached texture.
        Box(
            Modifier.fillMaxSize().cached().background(t.background)
                .background(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.4f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(1600f, 0f), radius = 1300f))
                .background(Brush.radialGradient(listOf(t.accent2.copy(alpha = 0.27f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(200f, 1100f), radius = 1100f)),
        )
        val sideFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        Row(Modifier.fillMaxSize()) {
            NeonSidebar(Modifier.width(if (LocalConfig.current.sidebarLabels) 210.dp else 80.dp).fillMaxHeight(), sideFocus)
            Column(Modifier.weight(1f).fillMaxHeight().leftEdge { runCatching { sideFocus.requestFocus() } }) {
                NeonTopRight()
                Box(Modifier.weight(1f)) {
                    when (s.page) {
                        Page.HOME -> if (LocalConfig.current.homeView(LocalState.current.design) == HomeView.GALLERY) GalleryHome(startPad = 0.dp, style = CardStyle.BELOW, header = { NeonPicks() }) else NeonHome()
                        Page.LIVE -> NeonLive()
                        Page.SUBSCRIPTIONS -> NeonSubscriptions()
                        Page.SHORTS -> ShortsGrid()
                        Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.BELOW)
                        Page.YOU -> YouPage(CardStyle.BELOW)
                        Page.LIBRARY -> LibraryPage(CardStyle.BELOW)
                        Page.HISTORY -> HistoryPage(CardStyle.BELOW)
                        Page.CHANNEL -> ChannelPage(CardStyle.BELOW)
                        Page.PLAYLIST -> PlaylistPage(CardStyle.BELOW)
                        Page.SEARCH -> SearchPage()
                        Page.SETTINGS -> SettingsPage()
                    }
                }
            }
        }
    }
}

@Composable
private fun NeonSidebar(modifier: Modifier, current: androidx.compose.ui.focus.FocusRequester) {
    val s = LocalState.current
    val cfg = LocalConfig.current
    // Live first, as Neon Live's sidebar.
    val items = navEntries().let { e -> if (LocalConfig.current.navOrder.isBlank()) e.sortedBy { if (it.kind == NavKind.LIVE) 0 else if (it.kind == NavKind.HOME) -1 else 1 } else e }
    val on = items.firstOrNull { navSelected(s.page, it.kind) }?.kind?.page ?: Page.HOME
    Column(modifier.background(Color(0x66000000)).padding(horizontal = 12.dp, vertical = 22.dp).loopFocus(true).menuEnter(current, nav = true, side = true)) {
        Box(Modifier.padding(start = 8.dp, bottom = 18.dp)) { RedLogo(30.dp) }
        items.forEach { n -> SideItem(if (cfg.sidebarLabels) n.kind.label else "", n.icon, n.kind.page == on, compact = true, modifier = if (n.kind.page == on) Modifier.focusRequester(current) else Modifier) { s.go(n.kind.page) } }
        Spacer(Modifier.weight(1f))
        QuickSideItem(if (cfg.sidebarLabels) "Quick settings" else "", compact = true)
    }
}

@Composable
private fun NeonTopRight() {
    val s = LocalState.current
    Row(Modifier.fillMaxWidth().padding(start = Space.page, end = 40.dp, top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        val cfg = LocalConfig.current
        Spacer(Modifier.weight(1f))
        if (cfg.topSearch) { RoundIcon(LumenIcons.Search) { s.go(Page.SEARCH) }; Spacer(Modifier.width(10.dp)) }
        if (cfg.topBell) { RoundIcon(LumenIcons.Bell) { s.go(Page.SUBSCRIPTIONS) }; Spacer(Modifier.width(12.dp)) }
        if (!KlioMode.mobile) RoundIcon(LumenIcons.Sliders) { s.quickOpen = true }
        if (cfg.topAvatar) { Spacer(Modifier.width(12.dp)); ProfileButton(42.dp) }
    }
}

@Composable
private fun SectionLabel(text: String, live: Boolean = false, seeAll: (() -> Unit)? = null) {
    val t = LocalLumen.current
    Row(Modifier.fillMaxWidth().padding(end = 40.dp, top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (live) T("((●)) ", 18.sp, t.live, FontWeight.Bold)
        T(text, if (live) 18.sp else 26.sp, t.text, FontWeight.Bold, modifier = Modifier.weight(1f))
        if (seeAll != null) Pill("See all →", false, onClick = seeAll)
    }
}

/** Neon's "Picked for you" — one large feature card and the next picks — on top of its gallery. */
@Composable
private fun NeonPicks() {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val home = s.feed("home") { LumenData.home() }
    val (pickTitle, pickList) = heroPick("Picked for you 🔥", forYouVideos())
    val picks = cfg.keep(pickList.filter { !it.isShorts })
    Column(Modifier.padding(start = 0.dp)) {
        SectionLabel(pickTitle)
        if (picks.isEmpty()) { if (home.loading.value) Loading() else Empty("Sign in for picks made for you.") }
        else LazyRow(contentPadding = PaddingValues(end = 40.dp, top = 8.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Top) {
            items(picks.take(8).distinctBy { it.videoId ?: it.title }, key = { it.videoId ?: it.title ?: "" }) { v ->
                val first = v === picks.first()
                val fr = remember { androidx.compose.ui.focus.FocusRequester() }
                if (first) LaunchedEffect(Unit) { kotlinx.coroutines.delay(200); if (FocusGate.auto) runCatching { fr.requestFocus() } }
                VideoCard(v, if (first) 430.dp else 220.dp, CardStyle.BELOW, if (first) Modifier.focusRequester(fr) else Modifier, big = first, onFocus = { s.focused = it })
            }
        }
    }
}

@Composable
private fun NeonHome() {
    val s = LocalState.current
    val home = s.feed("home") { LumenData.home() }
    val subs = s.feed("subs") { LumenData.subscriptions() }
    val cfg = LocalConfig.current
    val (pickTitle, pickList) = heroPick("Picked for you 🔥", forYouVideos())
    val picks = cfg.keep(pickList.filter { !it.isShorts })
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val filtersFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(start = Space.page, bottom = 60.dp)) {
        if (cfg.heroOn) item { SectionLabel(pickTitle) }
        if (cfg.heroOn) item {
            Box(Modifier.scrollTopOnFocus(list, scope)) {
            if (picks.isEmpty()) { if (home.loading.value) Loading() else Empty("Sign in for picks made for you.") }
            else LazyRow(contentPadding = PaddingValues(end = 40.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Top) {
                items(picks.take(12).distinctBy { it.videoId ?: it.title }, key = { it.videoId ?: it.title ?: "" }) { v ->
                    val first = v === picks.first()
                    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
                    if (first) LaunchedEffect(Unit) { kotlinx.coroutines.delay(200); if (FocusGate.auto) runCatching { fr.requestFocus() } }
                    VideoCard(v, if (first) 430.dp else 220.dp, CardStyle.BELOW, if (first) Modifier.focusRequester(fr) else Modifier, big = first, onFocus = { s.focused = it })
                }
            }
            }
        }
        // The rows from Settings → Home, in their order (Live only when someone you follow is live now).
        var first = !cfg.heroOn
        var firstRow = true
        item(key = "filters") { FilterBar(Modifier.padding(top = 10.dp), startPad = 0.dp, onRefresh = { s.refreshRecs() }, first = filtersFocus) }
        cfg.rowsInOrder().filter { cfg.rowOn(it) }.forEach { kind ->
            val f = first; first = false
            val f2 = firstRow; firstRow = false
            item(key = "row:" + kind.name, contentType = "row") { Box(Modifier.padding(top = 14.dp)) { HomeRowView(kind, home.rows.value, if (f2) filtersFocus else null, style = CardStyle.BELOW, startPad = 0.dp, initialFocus = f) } }
        }
    }
}

/** Live: your subscriptions that are live, as big cards with the channel, then more live streams. */
@Composable
private fun NeonLive() {
    val s = LocalState.current
    val t = LocalLumen.current
    val subs = s.feed("subs") { LumenData.subscriptions() }
    val live = s.feed("hub:LIVE") { LumenData.live() }
    val mine = LumenData.liveNow(subs.rows.value)
    LazyColumn(contentPadding = PaddingValues(start = Space.page, bottom = 60.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) { T("Your subscriptions are live ", 30.sp, t.text, FontWeight.Bold); Box(Modifier.size(14.dp).clip(CircleShape).background(t.live)) } }
        if (mine.isEmpty()) item { T(if (subs.loading.value) "Checking who's live…" else "None of your subscriptions are live right now.", 16.sp, t.textDim, modifier = Modifier.padding(top = 12.dp)) }
        if (mine.isNotEmpty()) item {
            val big = mine
            LazyRow(contentPadding = PaddingValues(end = 40.dp, top = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                items(big.distinctBy { it.videoId ?: it.title }, key = { (it.videoId ?: "") + it.title }) { v -> LiveBigCard(v) }
            }
        }
        item { SectionLabel("More live streams") }
        live.rows.value.forEach { r -> item(key = r.key) { CardRow(r.title, r.videos, 300.dp, CardStyle.LIVE) } }
        if (live.rows.value.isEmpty() && live.loading.value) item { Loading() }
    }
}

@Composable
private fun LiveBigCard(v: Video) {
    val t = LocalLumen.current
    Column(Modifier.width(420.dp)) {
        VideoCard(v, 420.dp, CardStyle.LIVE, big = true)
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Brush.linearGradient(listOf(t.accent, t.accent2))))
            Spacer(Modifier.width(10.dp))
            Column {
                T((v.author ?: "") + "  ✓", 15.sp, t.text, FontWeight.SemiBold)
                T(v.secondTitle?.toString() ?: "Live now", 12.sp, t.textDim)
            }
        }
    }
}

private val SUB_FILTERS = listOf("All", "Videos", "Live", "Shorts")

/** Subscriptions: channel bubbles, filters, and a two-column grid with New and LIVE badges. */
@Composable
private fun NeonSubscriptions() {
    val s = LocalState.current
    var filter by rememberSaveable { mutableIntStateOf(0) }
    Column {
        Row(Modifier.padding(start = Space.page, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(LumenIcons.Groups, 24.dp, LocalLumen.current.text); Spacer(Modifier.width(10.dp))
            T("SUBSCRIPTIONS", 18.sp, LocalLumen.current.text, FontWeight.Bold)
        }
        ChannelBubbles(80.dp)
        Row(Modifier.padding(start = Space.page, top = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SUB_FILTERS.forEachIndexed { i, f -> Pill(f, filter == i) { filter = i } }
        }
        FeedGrid("subs", 3, CardStyle.BELOW, filter = { v ->
            when (filter) { 1 -> !v.isLive && !v.isShorts; 2 -> v.isLive; 3 -> v.isShorts; else -> true }
        }) { LumenData.subscriptions() }
    }
}

/** Explore: the category tiles as neon cards, each opening its feed. */
@Composable
private fun NeonExplore() {
    val s = LocalState.current
    val t = LocalLumen.current
    if (s.page == Page.HUB) { HubPage(CardStyle.BELOW); return }
    Column {
        PageTitle("Explore")
        LazyVerticalGrid(GridCells.Fixed(4), contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(Hub.values().toList()) { h ->
                Focusable(onClick = { s.hub = h; s.go(Page.HUB) }) { f ->
                    Box(
                        Modifier.focusLook(f, 18.dp).fillMaxWidth().height(120.dp).clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF2A1240), Color(0xFF5B1A4A))))
                            .border(1.dp, t.glassBorder, RoundedCornerShape(18.dp)).padding(16.dp),
                    ) { T(h.label, 22.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomStart)) }
                }
            }
        }
    }
}
