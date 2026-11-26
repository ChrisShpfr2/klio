package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties

private val CINE_TABS = listOf("For you", "Live", "Subscriptions", "Library")

/** The top tabs' focus handle: Up from the hero's Play now lands on the tab you're on. */
private object CineTabs { val focus = androidx.compose.ui.focus.FocusRequester() }

/**
 * Design 2, "Cinematic". Logic, as in the screenshot:
 * - A slim sidebar (Home, Shorts, Subscriptions, You, Search, Settings) and, on Home, top tabs: For you / Live /
 *   Subscriptions / Library, switched in place.
 * - For you opens on a cinematic hero that rotates through the top recommendations by itself (dots under it), with
 *   Play now; under it, Live from your subscriptions, then the rest.
 * - Scrolling into the rows trades the sidebar for a compact top bar (logo, search, tabs, avatar).
 * - You is a greeting page over a picture: Continue watching and four big buttons (Recommended, Live, Subscriptions,
 *   Library).
 */
@Composable
fun CinematicDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val list = rememberLazyListState()
    val cfg = LocalConfig.current
    // The sidebar stays (always one press of left away); it no longer folds while scrolling, which re-laid out every row.
    val sideW = if (cfg.sidebarLabels) 176.dp else 76.dp
    val sideFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    Box(Modifier.fillMaxSize()) {
        // One opaque gradient (the red glow mixed into the background), cached: a single texture per frame.
        Box(Modifier.fillMaxSize().cached().background(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.33f).compositeOver(t.background), t.background), radius = 1400f)))
        Row(Modifier.fillMaxSize()) {
            CineSidebar(Modifier.width(sideW).fillMaxHeight(), sideFocus)
            Box(Modifier.weight(1f).fillMaxHeight().leftEdge { runCatching { sideFocus.requestFocus() } }) {
                when (s.page) {
                    Page.HOME -> CineHome(list)
                    Page.YOU -> CineYou()
                    Page.SEARCH -> SearchPage()
                    Page.SETTINGS -> SettingsPage()
                    Page.SHORTS -> ShortsGrid()
                    Page.SUBSCRIPTIONS -> SubscriptionsPage(CardStyle.BELOW)
                    Page.LIBRARY -> LibraryPage(CardStyle.BELOW)
                    Page.LIVE -> LivePage(CardStyle.LIVE)
                    Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.BELOW)
                    Page.HISTORY -> HistoryPage(CardStyle.BELOW)
                    Page.CHANNEL -> ChannelPage(CardStyle.BELOW)
                    Page.PLAYLIST -> PlaylistPage(CardStyle.BELOW)
                }
            }
        }
    }
}

@Composable
private fun CineSidebar(modifier: Modifier, current: androidx.compose.ui.focus.FocusRequester) {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val items = navEntries()
    val on = items.firstOrNull { navSelected(s.page, it.kind) }?.kind?.page ?: Page.HOME
    Column(modifier.background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 22.dp).loopFocus(true).menuEnter(current, nav = true, side = true)) {
        Box(Modifier.padding(start = 8.dp, bottom = 18.dp)) { RedLogo(30.dp) }
        items.forEach { n -> SideItem(if (cfg.sidebarLabels) n.kind.label else "", n.icon, n.kind.page == on, compact = true, modifier = if (n.kind.page == on) Modifier.focusRequester(current) else Modifier) { s.go(n.kind.page) } }
        Spacer(Modifier.weight(1f))
        QuickSideItem(if (cfg.sidebarLabels) "Quick settings" else "", compact = true)
    }
}

/** The red play mark the Cinematic design wears (Lumen's play in a red tile). */
@Composable
fun RedLogo(size: androidx.compose.ui.unit.Dp) = KlioMark(size)

@Composable
private fun CineTopBar(compact: Boolean) {
    val s = LocalState.current
    val t = LocalLumen.current
    Row(
        Modifier.fillMaxWidth().background(if (compact) Brush.verticalGradient(listOf(Color(0xF2000000), Color.Transparent)) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
            .padding(horizontal = Space.page, vertical = 20.dp).loopFocus(false),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact) { RedLogo(26.dp); Spacer(Modifier.width(10.dp)); T("Klio", 22.sp, t.text, FontWeight.Bold); Spacer(Modifier.width(24.dp)); RoundIcon(LumenIcons.Search) { s.go(Page.SEARCH) } }
        Spacer(Modifier.weight(1f))
        val cfg = LocalConfig.current
        Row(Modifier.menuEnter(CineTabs.focus, nav = true, backTarget = false), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CINE_TABS.forEachIndexed { i, label ->
                Pill(label, s.page == Page.HOME && s.tab == i, if (i == s.tab) Modifier.focusRequester(CineTabs.focus) else Modifier, onFocusSelect = cfg.menuOnFocus && s.tab != i) { s.page = Page.HOME; s.tab = i }
            }
        }
        Spacer(Modifier.weight(1f))
        if (!compact && cfg.topSearch) { RoundIcon(LumenIcons.Search) { s.go(Page.SEARCH) }; Spacer(Modifier.width(12.dp)) }
        if (!KlioMode.mobile) RoundIcon(LumenIcons.Sliders) { s.quickOpen = true }
        if (cfg.topAvatar) { Spacer(Modifier.width(12.dp)); ProfileButton(42.dp) }
    }
}

@Composable
private fun CineHome(list: androidx.compose.foundation.lazy.LazyListState) {
    val s = LocalState.current
    Column(Modifier.fillMaxSize()) {
        CineTopBar(compact = false)
        Box(Modifier.weight(1f)) {
            when (s.tab) {
                0 -> if (LocalConfig.current.homeView(LocalState.current.design) == HomeView.GALLERY) CineGallery() else CineForYou(list)
                1 -> CineLive()
                2 -> FeedGrid("subs", 4, CardStyle.BELOW) { LumenData.subscriptions() }
                else -> FeedRows("playlists", CardStyle.BELOW, empty = "Sign in to see your library.") { LumenData.playlists() }
            }
        }
    }
}

/** For you: the rotating hero (random picks from the feed, ◀ ▶ to browse), Live from your subscriptions, the rest. */
@Composable
private fun CineForYou(list: androidx.compose.foundation.lazy.LazyListState) {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val home = s.feed("home") { LumenData.home() }
    val subs = s.feed("subs") { LumenData.subscriptions() }
    val cfg = LocalConfig.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val filtersFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(bottom = 60.dp)) {
        if (cfg.heroOn) item(key = "hero", contentType = "hero") { CineHero(Modifier.scrollTopOnFocus(list, scope)) }
        // The rows from Settings → Home, in their order (Live only when someone you follow is live now).
        var first = true
        // Up from the first row goes to Refresh / Filters (not past them to the tabs).
        item(key = "filters", contentType = "filters") { FilterBar(Modifier.padding(top = 14.dp, bottom = 4.dp), onRefresh = { s.refreshRecs() }, first = filtersFocus) }
        cfg.rowsInOrder().filter { cfg.rowOn(it) }.forEach { kind ->
            val f = first; first = false
            item(key = "row:" + kind.name, contentType = "row") { HomeRowView(kind, home.rows.value, if (f) filtersFocus else null, style = CardStyle.BELOW, startPad = Space.page, initialFocus = f && !cfg.heroOn) }
        }
    }
}

/** Cinematic's rotating hero (the picks of For You, one after another), with Play now. Used by the rows and the gallery. */
@Composable
private fun CineHero(modifier: Modifier = Modifier) {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val cfg = LocalConfig.current
    val home = s.feed("home") { LumenData.home() }
    val (pickTitle, pickList) = heroPick("Picked from your feed", forYouVideos())
    // Six picks drawn at random from the whole feed below (not just its first videos), drawn again on Refresh and for
    // another profile. They're drawn once the feed has enough in it, so they don't change while it loads.
    val pool = (pickList + home.rows.value.flatMap { it.videos }).filter { !it.isShorts && !it.isUpcoming && it.videoId != null }.distinctBy { it.videoId }
    val ready = pool.size >= 12 || !home.loading.value
    val picks = remember(ready, s.refreshKeys, s.accountTick) { if (ready) pool.take(60).shuffled().take(6) else pool.take(5) }
    var index by remember(picks) { mutableIntStateOf(0) }
    val speed = cfg.heroSpeed
    // A new one every few seconds; moving by hand starts the wait again.
    LaunchedEffect(picks, speed, index) { if (picks.size > 1 && speed.ms > 0) { delay(speed.ms); index = (index + 1) % picks.size } }
    val hero = picks.getOrNull(index)
    // ◀ ▶ on Play now go through the picks (◀ on the first one still opens the menu).
    val browse = Modifier.onKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.action != android.view.KeyEvent.ACTION_DOWN || picks.size < 2) false
        else when (k.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { index = (index + 1) % picks.size; true }
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> if (index > 0) { index -= 1; true } else false
            else -> false
        }
    }
    // Back up into the hero: the list goes all the way to the top (the tabs above stay reachable).
    Box(Modifier.fillMaxWidth().height(520.dp * cfg.heroSize.fraction).then(modifier)) {
        Crossfade(hero, Modifier.cached(), animationSpec = tween(if (cfg.animations) 600 else 0), label = "cineHero") { h ->
            Box(Modifier.fillMaxSize().padding(start = 300.dp)) {
                if (h != null) NetImageBest(if (cfg.hdPictures) hiResUrls(h) else listOfNotNull(h.cardImageUrl), Modifier.fillMaxSize(), size = 1280)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to t.background, 0.4f to Color.Transparent)))
            }
        }
        Box(Modifier.fillMaxSize().cached().background(Brush.horizontalGradient(0.15f to t.background, 0.6f to Color(0x660A0A0C), 1f to Color.Transparent)).background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to t.background)))
        Column(Modifier.align(Alignment.CenterStart).padding(start = Space.page).width(520.dp)) {
            T(pickTitle, 15.sp, t.textDim, FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            T(hero?.title ?: if (home.loading.value) "Loading…" else "Sign in for recommendations", 40.sp, t.text, FontWeight.Bold, maxLines = 2, lineHeight = 44.sp)
            Spacer(Modifier.height(8.dp))
            T(hero?.author ?: "", 15.sp, t.textDim)
            if (cfg.heroStats) VideoStats(hero, Modifier.padding(top = 6.dp), 14.sp)
            Spacer(Modifier.height(20.dp))
            val playFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            var focusedOnce by remember { androidx.compose.runtime.mutableStateOf(false) }
            if (hero != null && !focusedOnce) LaunchedEffect(Unit) { delay(200); if (FocusGate.auto) runCatching { playFocus.requestFocus() }; focusedOnce = true }
            if (hero != null && cfg.heroPlayButton) Focusable(Modifier.focusRequester(playFocus).focusProperties { up = CineTabs.focus }.then(browse), onClick = { LumenData.play(ctx, hero) }) { f ->
                Row(
                    Modifier.focusLook(f, 30.dp, ring = false).clip(CircleShape).background(Color.White)
                        .then(if (f) Modifier.border(3.dp, Color(0x99FFFFFF), CircleShape) else Modifier).padding(horizontal = 22.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Icon(LumenIcons.Play, 18.dp, Color.Black); Spacer(Modifier.width(8.dp)); T("Play now", 16.sp, Color.Black, FontWeight.SemiBold) }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picks.size > 1) { Icon(LumenIcons.Chevron, 14.dp, Color(0x99FFFFFF), Modifier.graphicsLayer { rotationZ = 180f }); Spacer(Modifier.width(4.dp)) }
            picks.indices.forEach { i -> Box(Modifier.size(if (i == index) 22.dp else 8.dp, 8.dp).clip(CircleShape).background(if (i == index) Color.White else Color(0x66FFFFFF))) }
            if (picks.size > 1) { Spacer(Modifier.width(4.dp)); Icon(LumenIcons.Chevron, 14.dp, Color(0x99FFFFFF)) }
        }
    }
}

/** Cinematic's Home as a gallery: the rotating hero stays on top, the categories and tiles under it. */
@Composable
private fun CineGallery() = GalleryHome(style = CardStyle.BELOW, header = { CineHero() }, focusFirstTile = false)

@Composable
private fun CineLive() {
    val s = LocalState.current
    val subs = s.feed("subs") { LumenData.subscriptions() }
    val live = s.feed("hub:LIVE") { LumenData.live() }
    val home = s.feed("home") { LumenData.home() }
    val liveSubs = LumenData.liveNow(subs.rows.value)
    LazyColumn(contentPadding = PaddingValues(start = Space.page, bottom = 60.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) { T("((●)) ", 28.sp, LocalLumen.current.live, FontWeight.Bold); T("Live", 34.sp, LocalLumen.current.text, FontWeight.Bold) } }
        if (liveSubs.isNotEmpty()) {
            item { T("From your subscriptions", 16.sp, LocalLumen.current.textDim, modifier = Modifier.padding(bottom = 16.dp)) }
            item { CardRow("", liveSubs, 320.dp, CardStyle.LIVE) }
        } else if (!subs.loading.value) item { T("None of your subscriptions are live right now.", 16.sp, LocalLumen.current.textDim, modifier = Modifier.padding(bottom = 16.dp)) }
        live.rows.value.forEach { r -> item { CardRow(r.title.ifBlank { "Live now" }, r.videos, 300.dp, CardStyle.LIVE) } }
    }
}

/** You: "Good morning, Name 👋" over a picture, Continue watching, and four big buttons to the main places. */
@Composable
private fun CineYou() {
    val s = LocalState.current
    val t = LocalLumen.current
    val history = s.feed("history") { LumenData.history() }
    val cont = history.rows.value.firstOrNull()?.videos?.take(15).orEmpty()
    val bg = cont.firstOrNull()?.bgImageUrl ?: cont.firstOrNull()?.cardImageUrl
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        if (bg != null) NetImageBest(hiResUrls(cont.firstOrNull()), Modifier.fillMaxSize(), size = 1600)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99000000), 0.5f to Color(0xCC0A0A0C), 1f to t.background)))
        Column(Modifier.fillMaxSize().padding(start = Space.page, top = 40.dp, end = 40.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(84.dp); Spacer(Modifier.width(20.dp))
                T(greeting(ctx) + " 👋", 34.sp, t.text, FontWeight.Bold, maxLines = 2, lineHeight = 40.sp, modifier = Modifier.weight(1f))
                RoundIcon(LumenIcons.Search) { s.go(Page.SEARCH) }; Spacer(Modifier.width(10.dp)); RoundIcon(LumenIcons.Bell) { s.go(Page.SUBSCRIPTIONS) }
            }
            Spacer(Modifier.height(30.dp))
            if (cont.isNotEmpty()) CardRow("Continue watching", cont, 280.dp, CardStyle.BELOW) else if (!LumenData.signedIn) SignInHint()
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 36.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                BigButton(LumenIcons.Sparkle, "Recommended", "for you", Modifier.weight(1f)) { s.page = Page.HOME; s.tab = 0 }
                BigButton(LumenIcons.Live, "Live", "Your subscriptions", Modifier.weight(1f)) { s.page = Page.HOME; s.tab = 1 }
                BigButton(LumenIcons.Groups, "Subscriptions", null, Modifier.weight(1f)) { s.page = Page.HOME; s.tab = 2 }
                BigButton(LumenIcons.Library, "Library", null, Modifier.weight(1f)) { s.page = Page.HOME; s.tab = 3 }
            }
        }
    }
}

@Composable
fun BigButton(icon: ImageVector, title: String, sub: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalLumen.current
    Focusable(modifier, onClick = onClick) { f ->
        Row(
            Modifier.fillMaxWidth().height(84.dp).focusLook(f, 18.dp, ring = false).clip(RoundedCornerShape(18.dp))
                .background(if (f) Brush.linearGradient(listOf(t.accent, t.accent2)) else Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x1AFFFFFF))))
                .border(1.dp, t.glassBorder, RoundedCornerShape(18.dp)).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, 28.dp, Color.White); Spacer(Modifier.width(14.dp))
            Column { T(title, 18.sp, Color.White, FontWeight.SemiBold); if (sub != null) T(sub, 12.sp, Color(0xCCFFFFFF)) }
        }
    }
}
