package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.mutableStateOf
import java.util.Calendar
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/** Greeting for the hour ("Good morning"…), with the account's (or Settings') first name. */
fun greeting(ctx: android.content.Context): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val part = when (h) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; in 18..22 -> "Good evening"; else -> "Hello" }
    val name = LumenPrefs.greetingName(ctx).ifBlank { LumenData.accountName?.substringBefore(' ') ?: "" }
    return if (name.isBlank()) part else "$part,\n$name"
}

private data class NavItem(val page: Page, val label: String, val icon: ImageVector)

private val GLASS_NAV = listOf(
    NavItem(Page.HOME, "Home", LumenIcons.Home),
    NavItem(Page.SHORTS, "Shorts", LumenIcons.Shorts),
    NavItem(Page.EXPLORE, "Explore", LumenIcons.Explore),
    NavItem(Page.SUBSCRIPTIONS, "Subscriptions", LumenIcons.Subscriptions),
    NavItem(Page.YOU, "You", LumenIcons.You),
    NavItem(Page.LIBRARY, "Library", LumenIcons.Library),
    NavItem(Page.SETTINGS, "Settings", LumenIcons.Settings),
)

/** Lumen's mark and name, as the screenshots set YouTube's logo at the top of the sidebar. */
@Composable
fun LumenLogo(size: Dp = 30.dp, showName: Boolean = true, glow: Boolean = false) {
    val t = LocalLumen.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        KlioMark(size, glow)
        if (showName) { Spacer(Modifier.width(size * 0.4f)); T("Klio", (size.value * 0.8f).sp, t.text, FontWeight.Bold) }
    }
}

/**
 * Klio's logo, `size` tall. Menus show it plain; `glow` adds the red halo (a pre-rendered picture, since Compose's blur
 * needs Android 12 and Fire OS 8 is Android 11). The halo spills outside the logo's box without taking up layout space.
 */
@Composable
fun KlioMark(size: Dp, glow: Boolean = false) {
    val w = size * KLIO_ASPECT
    Box(Modifier.size(w, size), contentAlignment = Alignment.Center) {
        if (glow) androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.liskovsoft.smartyoutubetv2.tv.R.drawable.klio_logo_glow), null,
            Modifier.requiredSize(w * 1.438f, size * 1.601f),
        ) else androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.liskovsoft.smartyoutubetv2.tv.R.drawable.klio_logo), null, Modifier.fillMaxSize(),
        )
    }
}

/** Width ÷ height of Klio's logo. */
const val KLIO_ASPECT = 1.373f

/**
 * Design 1, "Glass Hero" (the default). Logic, as in the screenshot:
 * - A glass sidebar on the left: search, the logo, Home, Shorts, Explore, Subscriptions, You, Library, Settings.
 * - Home opens on a full-bleed hero: the picture follows the video you're on, the greeting and Continue watching sit
 *   over it ("Glass Hero").
 * - Moving down into the rows, the sidebar steps aside and a glass top tab bar slides in; the rows (For You, Shorts,
 *   the rest of Home) take the screen ("Dynamic Rows"). Up again brings the hero and the sidebar back.
 * - Explore is a hub: chips, category tiles, and Your Mix on the right ("Explore Hub").
 * - Videos play in the Side Peek player (Up Next beside the video, Settings → Player).
 */
private val GLASS_TOP_PAGES = setOf(Page.HOME, Page.SHORTS, Page.SUBSCRIPTIONS, Page.YOU)

@Composable
fun GlassDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val listState = rememberLazyListState()
    val topFocus = remember { FocusRequester() }
    val heroFocus = remember { FocusRequester() }
    val sideFocus = remember { FocusRequester() }
    var sideOpen by remember { mutableStateOf(false) }
    var sideHad by remember { mutableStateOf(false) }
    // "Dynamic Rows": once you go down from the hero into the rows, the sidebar steps aside for the top tab bar.
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 } }
    val topBar = (s.page == Page.HOME && (scrolled || s.glassTop || !cfg.heroOn)) || (s.glassTop && s.page in GLASS_TOP_PAGES)
    val sideW = if (cfg.sidebarLabels) 200.dp else 86.dp
    // The background follows the selected video once the remote rests (not on every card scrolled past).
    var bg by remember { mutableStateOf(s.heroDefault) }
    LaunchedEffect(Unit) {
        snapshotFlow { if (cfg.heroFollowsFocus) s.focused ?: s.heroDefault else s.heroDefault }.collectLatest { kotlinx.coroutines.delay(450); bg = it }
    }
    LaunchedEffect(sideOpen) { if (sideOpen) { kotlinx.coroutines.delay(60); runCatching { sideFocus.requestFocus() } } }

    Box(Modifier.fillMaxSize()) {
        LumenBackground(bg, (s.page == Page.HOME && scrolled) || s.page != Page.HOME)
        // The pages. Home's list runs under the sidebar (its hero leaves room); the others sit beside it.
        Box(
            Modifier.fillMaxSize()
                .padding(start = if (s.page == Page.HOME || topBar) 0.dp else sideW, top = if (topBar && s.page != Page.HOME) 96.dp else 0.dp)
                .leftEdge { sideOpen = true },
        ) {
            when (s.page) {
                Page.HOME -> if (LocalConfig.current.homeView(LocalState.current.design) == HomeView.GALLERY) Box(Modifier.padding(start = sideW)) { GalleryHome(style = CardStyle.OVERLAY, header = { GlassGalleryHeader() }, focusFirstTile = true) } else GlassHome(listState, topFocus, heroFocus, sideW)
                Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.OVERLAY)
                Page.HISTORY -> HistoryPage(CardStyle.OVERLAY)
                Page.CHANNEL -> ChannelPage(CardStyle.OVERLAY)
                Page.PLAYLIST -> PlaylistPage(CardStyle.OVERLAY)
                Page.SEARCH -> SearchPage()
                Page.SETTINGS -> SettingsPage()
                Page.SHORTS -> ShortsGrid()
                Page.SUBSCRIPTIONS -> SubscriptionsPage(CardStyle.OVERLAY)
                Page.YOU -> YouPage(CardStyle.OVERLAY)
                Page.LIBRARY -> LibraryPage(CardStyle.OVERLAY)
                Page.LIVE -> LivePage(CardStyle.LIVE)
            }
        }
        // The top tab bar of "Dynamic Rows". Up from its tabs goes back to the hero.
        AnimatedVisibility(topBar, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            GlassTopBar(topFocus) {
                s.glassTop = false
                if (s.page == Page.HOME) s.scrollHome?.invoke()
            }
        }
        // The sidebar: always there beside the pages, and over the rows when you press left at their edge.
        val showSide = !topBar || sideOpen
        AnimatedVisibility(showSide, enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
            Box(
                Modifier.width(sideW + 40.dp).fillMaxHeight()
                    // Over the rows (opened at their edge) a dark glass; on Home a soft fade, so rows passing under it recede.
                    .then(
                        if (topBar) Modifier.background(Brush.horizontalGradient(0f to t.background.copy(alpha = 0.95f), 0.8f to t.background.copy(alpha = 0.85f), 1f to Color.Transparent))
                        else if (s.page == Page.HOME) Modifier.background(Brush.horizontalGradient(0f to t.background.copy(alpha = 0.9f), 0.75f to t.background.copy(alpha = 0.6f), 1f to Color.Transparent))
                        else Modifier,
                    )
                    // Closes once focus leaves it (not on the first report, which comes before focus arrives).
                    .onFocusChanged { if (it.hasFocus) sideHad = true else if (sideHad) { sideHad = false; sideOpen = false } },
            ) {
                GlassSidebar(Modifier.width(sideW).fillMaxHeight().padding(start = 20.dp, top = 30.dp, bottom = 20.dp), sideFocus)
            }
        }
    }
}

/**
 * Behind every page: the focused video's picture (Settings → Look → Background), an aurora gradient, solid dark or
 * black, with the design's light over it and the dim from Settings.
 */
@Composable
fun LumenBackground(video: com.liskovsoft.smartyoutubetv2.common.app.models.data.Video?, dim: Boolean) {
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    // Everything behind the pages is one cached texture (redrawn only when the picture changes).
    Box(Modifier.fillMaxSize().cached()) { BackgroundLayers(video, dim) }
}

@Composable
private fun BackgroundLayers(video: com.liskovsoft.smartyoutubetv2.common.app.models.data.Video?, dim: Boolean) {
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    when (cfg.background) {
        BackgroundStyle.HERO -> {
            Crossfade(video, animationSpec = tween(if (cfg.animations) 450 else 0), label = "hero") { v ->
                Box(Modifier.fillMaxSize()) {
                    if (v != null) NetImageBest(if (cfg.hdPictures) hiResUrls(v) else listOfNotNull(v.cardImageUrl), Modifier.fillMaxSize(), size = 1280)
                    else Box(Modifier.fillMaxSize().background(Brush.linearGradient(t.backdrop)))
                }
            }
            // The screenshot's mood: violet dusk light from the left, sunset warmth on the right, deep at the bottom.
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to t.backdrop.last().copy(alpha = 0.95f), 0.42f to t.backdrop[1].copy(alpha = 0.55f), 1f to t.backdrop[0].copy(alpha = 0.15f))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to t.background.copy(alpha = 0.95f))))
        }
        BackgroundStyle.AURORA -> {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(t.backdrop)))
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.35f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(1900f, 200f), radius = 1500f)))
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(t.accent2.copy(alpha = 0.3f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(300f, 1300f), radius = 1300f)))
        }
        BackgroundStyle.SOLID -> Box(Modifier.fillMaxSize().background(t.background))
        BackgroundStyle.BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
    }
    if (dim) Box(Modifier.fillMaxSize().background(t.background.copy(alpha = (0.35f + cfg.backgroundDim * 0.55f).coerceIn(0f, 0.95f))))
}

@Composable
private fun GlassSidebar(modifier: Modifier, current: FocusRequester) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val items = navEntries(setOf(NavKind.SEARCH))
    val currentPage = items.firstOrNull { navSelected(s.page, it.kind) }?.kind?.page ?: Page.HOME
    // No box around it: the sidebar sits right on the picture, as in the screenshot.
    Column(modifier.padding(horizontal = 4.dp, vertical = 6.dp).loopFocus(true).menuEnter(current, nav = true, side = true)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Focusable(onClick = { s.glassTop = false; s.go(Page.SEARCH) }) { f ->
                Box(Modifier.size(40.dp).clip(CircleShape).background(if (f) t.selectedNavBg else Color.Transparent), contentAlignment = Alignment.Center) {
                    Icon(LumenIcons.Search, 22.dp, if (f) t.selectedNavText else t.text)
                }
            }
            Box(Modifier.padding(start = 10.dp).width(1.dp).height(26.dp).background(t.glassBorder))
            Spacer(Modifier.width(12.dp))
            LumenLogo(24.dp)
        }
        Spacer(Modifier.height(34.dp))
        items.forEach { n ->
            SideItem(
                if (cfg.sidebarLabels) n.kind.label else "", n.icon, n.kind.page == currentPage, compact = items.size > 8,
                modifier = if (n.kind.page == currentPage) Modifier.focusRequester(current) else Modifier,
            ) { s.glassTop = false; s.go(n.kind.page) }
        }
        Spacer(Modifier.weight(1f))
        QuickSideItem(if (cfg.sidebarLabels) "Quick settings" else "")
    }
}

@Composable
fun SideItem(label: String, icon: ImageVector, selected: Boolean, compact: Boolean = false, modifier: Modifier = Modifier, menu: Boolean = true, onClick: () -> Unit) {
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    Focusable(
        modifier.fillMaxWidth().padding(vertical = 3.dp), selectOnFocus = menu && cfg.menuOnFocus && !selected,
        // OK on the page you're on goes into it.
        onClick = { if (menu && selected) fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right) else onClick() },
    ) { f ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(when { selected -> t.selectedNavBg; f -> Color(0x33FFFFFF); else -> Color.Transparent })
                .then(if (f) Modifier.border(2.dp, t.focusBrush, RoundedCornerShape(22.dp)) else Modifier)
                .padding(horizontal = 14.dp, vertical = if (compact) 9.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, 20.dp, if (selected) t.selectedNavText else t.text)
            Spacer(Modifier.width(14.dp))
            T(label, if (compact) 13.sp else 15.sp, if (selected) t.selectedNavText else t.text, if (selected) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}

/** The sidebar's way into the quick settings (for remotes without a ≡ button). */
@Composable
fun QuickSideItem(label: String, compact: Boolean = false) {
    val s = LocalState.current
    // No quick settings on the phone.
    if (!KlioMode.mobile) SideItem(label, LumenIcons.Sliders, false, compact, menu = false) { s.quickOpen = true }
}

@Composable
private fun GlassTopBar(current: FocusRequester, onUp: () -> Unit) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    Row(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to t.background.copy(alpha = 0.98f), 0.72f to t.background.copy(alpha = 0.92f), 1f to Color.Transparent))
            .padding(start = 48.dp, end = 48.dp, top = 22.dp, bottom = 34.dp).loopFocus(false)
            .onPreviewKeyEvent { k ->
                if (k.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && k.nativeKeyEvent.action == android.view.KeyEvent.ACTION_DOWN) { onUp(); true } else false
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LumenLogo(26.dp)
        Spacer(Modifier.weight(1f))
        val tabs = listOf(Page.HOME to "Home", Page.SHORTS to "Shorts", Page.SUBSCRIPTIONS to "Subscriptions", Page.YOU to "You")
            .sortedBy { (p, _) -> cfg.navIndex(NavKind.values().first { it.page == p }) }
        val on = tabs.firstOrNull { it.first == s.page }?.first ?: Page.HOME
        Row(
            Modifier.clip(CircleShape).background(Color(0x40FFFFFF)).border(1.dp, t.glassBorder, CircleShape).padding(5.dp).menuEnter(current, nav = true),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabs.forEach { (p, label) ->
                Pill(label, s.page == p, if (p == on) Modifier.focusRequester(current) else Modifier, onFocusSelect = cfg.menuOnFocus && s.page != p) {
                    if (p == Page.HOME && s.page == Page.HOME) onUp() else { s.glassTop = true; s.go(p) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Clock()
        if (cfg.topSearch) { RoundIcon(LumenIcons.Search) { s.go(Page.SEARCH) }; Spacer(Modifier.width(10.dp)) }
        if (cfg.topBell) { RoundIcon(LumenIcons.Bell) { s.go(Page.SUBSCRIPTIONS) }; Spacer(Modifier.width(12.dp)) }
        if (!KlioMode.mobile) RoundIcon(LumenIcons.Sliders) { s.quickOpen = true }
        if (cfg.topAvatar) { Spacer(Modifier.width(12.dp)); ProfileButton(40.dp) }
    }
}

/** The time, where Settings → Look → Clock has it on. */
@Composable
fun Clock() {
    val cfg = LocalConfig.current
    val t = LocalLumen.current
    if (!cfg.showClock) return
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(15_000); now = System.currentTimeMillis() } }
    val ctx = LocalContext.current
    T(android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(now)), 18.sp, t.text, FontWeight.Medium, modifier = Modifier.padding(end = 16.dp))
}

@Composable
fun RoundIcon(icon: ImageVector, size: Dp = 42.dp, onClick: () -> Unit) {
    val t = LocalLumen.current
    Focusable(onClick = onClick) { f ->
        Box(Modifier.size(size).clip(CircleShape).background(if (f) t.selectedNavBg else Color(0x26FFFFFF)), contentAlignment = Alignment.Center) {
            Icon(icon, size * 0.5f, if (f) t.selectedNavText else t.text)
        }
    }
}

/** What the hero shows: the design's own pick, or what Settings → Home → Hero shows says. */
@Composable
fun heroPick(ownTitle: String, own: List<Video>): Pair<String, List<Video>> {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val (title, list) = when (cfg.heroSource) {
        HeroSource.DESIGN -> ownTitle to own
        HeroSource.RECOMMENDED -> "Recommended" to forYouVideos()
        HeroSource.CONTINUE -> "Continue watching" to s.feed("history") { LumenData.history() }.rows.value.firstOrNull()?.videos.orEmpty()
        HeroSource.SUBSCRIPTIONS -> "New from your subscriptions" to s.feed("subs") { LumenData.subscriptions() }.rows.value.flatMap { it.videos }.filter { !it.isLive && !it.isShorts }
        HeroSource.TRENDING -> "Trending" to s.feed("hub:TRENDING") { LumenData.hub(Hub.TRENDING) }.rows.value.firstOrNull()?.videos.orEmpty()
    }
    return if (list.isEmpty()) ownTitle to own else title to list
}

/** Home: the hero with the greeting and Continue watching, then the rows (For You, Shorts, the rest of Home). */
@Composable
private fun GlassHome(listState: androidx.compose.foundation.lazy.LazyListState, topFocus: FocusRequester, heroFocus: FocusRequester, sideW: Dp) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    val home = s.feed("home") { LumenData.home() }
    val history = s.feed("history") { LumenData.history() }
    val homeRows by home.rows
    val continueRow = continueVideos(history.rows.value).take(20)
    // Continue watching from YouTube's history; when that's paused or empty, what you played in Lumen.
    val localRecent = remember(LumenHistory.tick.intValue) { LumenHistory.all(ctx).take(20) }
    val cont = if (cfg.rowOn(HomeRowKind.CONTINUE)) continueRow.ifEmpty { history.rows.value.firstOrNull()?.videos?.take(20).orEmpty() }.ifEmpty { localRecent } else emptyList()
    val (heroTitle, heroRow) = heroPick(
        if (cont.isNotEmpty()) "Continue watching" else homeRows.firstOrNull()?.title?.ifBlank { null } ?: "Recommended",
        cont.ifEmpty { homeRows.firstOrNull()?.videos.orEmpty() },
    )
    LaunchedEffect(heroRow.firstOrNull()?.videoId) { s.heroDefault = heroRow.firstOrNull(); if (s.focused == null) s.focused = heroRow.firstOrNull() }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val toTop: () -> Unit = { scope.launch { listState.scrollToItem(0); runCatching { heroFocus.requestFocus() } } }
    // Back from the rows returns to the hero (and the sidebar), as the screenshot's two Home states.
    androidx.compose.runtime.DisposableEffect(listState) {
        s.onBack = { if (cfg.heroOn && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120)) { s.glassTop = false; toTop(); true } else false }
        s.scrollHome = toTop
        onDispose { s.onBack = null; s.scrollHome = null }
    }
    val filtersFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().upWithinList(listState), contentPadding = PaddingValues(bottom = 60.dp, top = if (cfg.heroOn) 0.dp else 100.dp)) {
        if (cfg.heroOn) item(key = "hero", contentType = "hero") {
            Column(
                // Glass's hero is the whole screen at Normal (as in the screenshot); Compact shows the first row under it.
                Modifier.fillMaxWidth().fillParentMaxHeight(if (cfg.heroSize == HeroSize.COMPACT) 0.72f else 0.97f).padding(start = sideW + 24.dp, top = if (cfg.heroSize == HeroSize.COMPACT) 90.dp else 150.dp)
                    // Back up into the hero: the list goes all the way to the top again.
                    .onFocusChanged { if (it.hasFocus && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) scope.launch { listState.scrollToItem(0) } },
            ) {
                if (cfg.greeting) T(greeting(ctx) + " ♡", 44.sp, t.text, FontWeight.Medium, maxLines = 2, lineHeight = 52.sp)
                Spacer(Modifier.weight(1f))
                // The focused video: its title, views, likes and dislikes.
                if (cfg.heroStats) s.focused?.let { f ->
                    T(f.title ?: "", 17.sp, t.text, FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp))
                    VideoStats(f, Modifier.padding(bottom = 14.dp), 13.sp)
                }
                when {
                    heroRow.isNotEmpty() -> CardRow(
                        heroTitle, heroRow, 236.dp, CardStyle.OVERLAY,
                        titleSize = 16.sp, titleWeight = FontWeight.Medium, aspect = 1.5f, endArrow = true, onFocus = { s.focused = it }, initialFocus = true, firstFocus = heroFocus,
                    )
                    home.loading.value -> Loading()
                    !LumenData.signedIn -> SignInHint()
                    else -> Empty(home.error.value ?: "Nothing to show yet")
                }
            }
        }
        // "Dynamic Rows": the rows picked in Settings → Home, in their order, under the top bar.
        var first = true
        item(key = "filters", contentType = "filters") { FilterBar(Modifier.padding(top = if (cfg.heroOn) 70.dp else 0.dp, bottom = 6.dp), startPad = 48.dp, onRefresh = { s.refreshRecs() }, first = filtersFocus) }
        cfg.rowsInOrder().filter { cfg.rowOn(it) && (it != HomeRowKind.CONTINUE || !cfg.heroOn) }.forEach { kind ->
            val up: FocusRequester? = if (first) filtersFocus else null
            val firstRow = first
            first = false
            item(key = "row:" + kind.name, contentType = "row") { HomeRowView(kind, homeRows, up, 0.dp, initialFocus = firstRow && !cfg.heroOn) }
        }
    }
}

/** Glass's Home as a gallery keeps its hero mood: the greeting over the picture of the video you're on, its title and numbers. */
@Composable
private fun GlassGalleryHeader() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().height(250.dp).padding(start = 24.dp, top = 70.dp, end = 420.dp)) {
        if (cfg.greeting) T(greeting(ctx) + " ♡", 40.sp, t.text, FontWeight.Medium, maxLines = 2, lineHeight = 46.sp)
        Spacer(Modifier.weight(1f))
        s.focused?.let { f ->
            T(f.title ?: "", 17.sp, t.text, FontWeight.SemiBold, maxLines = 1)
            if (cfg.heroStats) VideoStats(f, Modifier.padding(top = 4.dp), 13.sp)
        }
    }
}

/** One of Home's rows (Settings → Home → Rows), loading its own feed. Every design builds Home from these. */
@Composable
fun HomeRowView(
    kind: HomeRowKind, homeRows: List<Row>, up: FocusRequester?, topSpace: Dp = 0.dp, style: CardStyle = CardStyle.OVERLAY,
    startPad: Dp = 48.dp, initialFocus: Boolean = false,
) {
    val s = LocalState.current
    val aspect = if (style == CardStyle.OVERLAY) 1.6f else 16f / 9f
    if (topSpace > 0.dp) Spacer(Modifier.height(topSpace))
    when (kind) {
        HomeRowKind.FOR_YOU -> {
            // Lumen's mix (YouTube's picks re-ranked with your history, nothing you've seen), or YouTube's own.
            val mix = lumenRows().firstOrNull { it.key == "lumen:mix" }
            val r = mix ?: homeRows.firstOrNull()
            if (r != null) CardRow(if (mix != null) "For You" else "For You", r.videos, 330.dp, style, startPad = startPad, aspect = aspect, showMeta = true, upFocus = up, initialFocus = initialFocus, onFocus = { s.focused = it }, onEnd = { if (mix == null) s.more("home", r) })
        }
        HomeRowKind.BECAUSE -> Column {
            lumenRows().filter { it.key.startsWith("lumen:because") }.forEachIndexed { i, r ->
                CardRow(r.title, r.videos, 300.dp, style, startPad = startPad, aspect = aspect, showMeta = true, upFocus = if (i == 0) up else null, onFocus = { s.focused = it })
            }
        }
        HomeRowKind.MORE_HOME -> Column { homeRows.drop(1).forEachIndexed { i, r -> CardRow(r.title, r.videos, 300.dp, style, startPad = startPad, aspect = aspect, showMeta = true, upFocus = if (i == 0) up else null, onFocus = { s.focused = it }, onEnd = { s.more("home", r) }) } }
        HomeRowKind.SHORTS -> s.feed("shorts") { LumenData.shorts() }.rows.value.firstOrNull()?.let { r -> CardRow("Shorts", r.videos, 300.dp, style, startPad = startPad, shorts = true, shortAspect = 0.95f, upFocus = up, initialFocus = initialFocus, seeAll = { s.go(Page.SHORTS) }) }
        HomeRowKind.LIVE -> {
            // Only channels you follow that are streaming right now; nothing live, no row.
            val live = LumenData.liveNow(s.feed("subs") { LumenData.subscriptions() }.rows.value)
            if (live.isNotEmpty()) CardRow("Live from your subscriptions", live, 300.dp, CardStyle.LIVE, startPad = startPad, upFocus = up, initialFocus = initialFocus, seeAll = { s.go(Page.LIVE) })
        }
        HomeRowKind.SUBSCRIPTIONS -> if (LumenData.signedIn) {
            val f = s.feed("subs") { LumenData.subscriptions() }
            val v = f.rows.value.flatMap { it.videos }.filter { !it.isLive }
            if (v.isNotEmpty()) CardRow("New from your subscriptions", v, 300.dp, style, startPad = startPad, aspect = aspect, showMeta = true, upFocus = up, initialFocus = initialFocus, seeAll = { s.go(Page.SUBSCRIPTIONS) }, onEnd = { f.rows.value.lastOrNull()?.let { s.more("subs", it) } })
        }
        HomeRowKind.CONTINUE -> {
            val ctx = LocalContext.current
            val yt = continueVideos(s.feed("history") { LumenData.history() }.rows.value)
            val v = yt.ifEmpty { remember(LumenHistory.tick.intValue) { LumenHistory.all(ctx).take(20) } }
            if (v.isNotEmpty()) CardRow(if (yt.isNotEmpty()) "Continue watching" else "Recently watched", v, 300.dp, style, startPad = startPad, aspect = aspect, upFocus = up, initialFocus = initialFocus, onFocus = { s.focused = it })
        }
        HomeRowKind.HISTORY -> s.feed("history") { LumenData.history() }.rows.value.firstOrNull()?.let { r ->
            CardRow("Watch history", r.videos, 300.dp, style, startPad = startPad, aspect = aspect, upFocus = up, initialFocus = initialFocus, onFocus = { s.focused = it }, onEnd = { s.more("history", r) })
        }
        HomeRowKind.PLAYLISTS -> {
            val v = s.feed("playlists") { LumenData.playlists() }.rows.value.flatMap { it.videos }
            if (v.isNotEmpty()) CardRow("Your playlists", v, 300.dp, style, startPad = startPad, aspect = aspect, upFocus = up, initialFocus = initialFocus, seeAll = { s.go(Page.LIBRARY) })
        }
        HomeRowKind.TRENDING, HomeRowKind.NEW_TO_YOU, HomeRowKind.EXPLORE, HomeRowKind.GAMING, HomeRowKind.NEWS, HomeRowKind.SPORTS -> {
            val hub = Hub.valueOf(kind.name)
            s.feed("hub:" + hub.name) { LumenData.hub(hub) }.rows.value.firstOrNull()?.let { r ->
                CardRow(kind.label, r.videos, 300.dp, style, startPad = startPad, aspect = aspect, showMeta = true, upFocus = up, initialFocus = initialFocus, onFocus = { s.focused = it }, seeAll = { s.hub = hub; s.go(Page.HUB) })
            }
        }
    }
}

/**
 * Continue watching: what you started and haven't finished — from YouTube's history and from this TV (Klio's history
 * with the position the player saved), newest first, nothing twice.
 */
@Composable
fun continueVideos(ytHistory: List<Row>): List<Video> {
    val ctx = LocalContext.current
    val local = remember(LumenHistory.tick.intValue) { LumenHistory.all(ctx).take(60) }
    return (local + ytHistory.firstOrNull()?.videos.orEmpty()).distinctBy { it.videoId ?: it.title }
        .filter { !it.isLive && LumenData.progress(it) in 2f..94f }
}

/** Lumen's For You rows (empty while loading, or with Settings → Home → For You on YouTube's only). */
@Composable
fun lumenRows(): List<Row> {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    if (cfg.recs != RecsMode.LUMEN) return emptyList()
    return s.feed("lumen") { LumenData.lumenForYou(ctx) }.rows.value
}

/** The videos For You is made of, for heroes and picks: Lumen's mix, or YouTube's Home. */
@Composable
fun forYouVideos(): List<Video> {
    val s = LocalState.current
    val mix = lumenRows().firstOrNull { it.key == "lumen:mix" }?.videos.orEmpty()
    return mix.ifEmpty { s.feed("home") { LumenData.home() }.rows.value.firstOrNull()?.videos.orEmpty() }
}

@Composable
fun SignInHint() {
    val t = LocalLumen.current
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("Sign in to see your subscriptions, history and recommendations.", 16.sp, t.textDim)
        Spacer(Modifier.width(16.dp))
        Pill("Sign in", false, icon = LumenIcons.You) { LumenData.signIn(ctx) }
    }
}

// ---------------------------------------------------------------- Explore Hub

private val HUB_CHIPS = listOf(Hub.NEW_TO_YOU, Hub.GAMING, Hub.LIVE, Hub.FITNESS, Hub.BEAUTY, Hub.TRAVEL, Hub.COOKING, Hub.NEWS, Hub.SPORTS, Hub.TRENDING)
private val HUB_TILES = listOf(Hub.NEW_TO_YOU, Hub.GAMING, Hub.LIVE, Hub.TRAVEL, Hub.FITNESS, Hub.BEAUTY)

private fun hubColors(h: Hub): List<Color> = when (h) {
    Hub.MUSIC -> listOf(Color(0xFF3A2D6B), Color(0xFF7A5CC9)); Hub.GAMING -> listOf(Color(0xFF14326B), Color(0xFF2F7BE0))
    Hub.LIVE -> listOf(Color(0xFF5A1018), Color(0xFFD7263D)); Hub.TRAVEL -> listOf(Color(0xFF6B3A1C), Color(0xFFE08A4B))
    Hub.FITNESS -> listOf(Color(0xFF1E2A3A), Color(0xFF5E7FA8)); Hub.BEAUTY -> listOf(Color(0xFF5A2236), Color(0xFFD98AA8))
    else -> listOf(Color(0xFF2A2440), Color(0xFF6B5FA8))
}

/** Explore Hub: chips, tiles with a picture from each category, and "Your Mix" on the right. */
@Composable
private fun GlassExplore() {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    var chip by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxSize().padding(start = Space.page, top = 36.dp, end = 32.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Explore", 34.sp, t.text, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                RoundIcon(LumenIcons.Search) { s.go(Page.SEARCH) }
                Spacer(Modifier.width(12.dp)); Avatar(40.dp)
            }
            Spacer(Modifier.height(18.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Pill("All", chip == null) { chip = null } }
                items(HUB_CHIPS) { h -> Pill(h.label, chip == h.name) { chip = h.name } }
            }
            Spacer(Modifier.height(12.dp))
            FilterBar(startPad = 0.dp)
            Spacer(Modifier.height(16.dp))
            val picked = chip?.let { Hub.valueOf(it) }
            if (picked == null) {
                LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
                    items(HUB_TILES) { h -> HubTile(h) { s.hub = h; s.go(Page.HUB) } }
                }
            } else {
                val f = s.feed("hub:" + picked.name) { LumenData.hub(picked) }
                LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
                    if (f.loading.value && f.rows.value.isEmpty()) item { T("Loading…", 16.sp, t.textDim) }
                    items(f.rows.value.distinctBy { it.key }, key = { it.key }) { r -> CardRow(r.title.ifBlank { picked.label }, r.videos, 260.dp, CardStyle.OVERLAY, onFocus = { s.focused = it }, onEnd = { s.more("hub:" + picked.name, r) }) }
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        YourMix(Modifier.width(300.dp).fillMaxHeight().padding(bottom = 32.dp, top = 60.dp))
    }
}

@Composable
private fun HubTile(h: Hub, onClick: () -> Unit) {
    val s = LocalState.current
    val t = LocalLumen.current
    val f = s.feed("hub:" + h.name) { LumenData.hub(h) }
    val pic = f.rows.value.firstOrNull()?.videos?.firstOrNull()?.cardImageUrl
    Focusable(onClick = onClick) { focused ->
        Box(Modifier.focusLook(focused, 18.dp).fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(hubColors(h)))) {
            if (pic != null) NetImage(pic, Modifier.fillMaxSize(), size = 480)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color(0x33000000), 1f to Color(0xCC000000))))
            T(h.label, 22.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomStart).padding(16.dp))
        }
    }
}

/** "Your Mix": your playlists (or calm mixes) with Play all. */
@Composable
private fun YourMix(modifier: Modifier) {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val lists = s.feed("playlists") { LumenData.playlists() }
    val relax = s.feed("hub:RELAX") { LumenData.hub(Hub.RELAX) }
    val mixes = (lists.rows.value.flatMap { it.videos } + relax.rows.value.flatMap { it.videos }).take(8)
    Column(modifier.clip(RoundedCornerShape(24.dp)).background(Color(0x38FFFFFF)).border(1.dp, t.glassBorder, RoundedCornerShape(24.dp)).padding(18.dp)) {
        T("Your Mix", 20.sp, t.text, FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Pill("Play all", false, icon = LumenIcons.Play) { mixes.firstOrNull()?.let { LumenData.open(ctx, it) } }
        Spacer(Modifier.height(16.dp))
        RelaxButtons()
        Spacer(Modifier.height(14.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(mixes.distinctBy { it.videoId ?: it.playlistId ?: it.title }, key = { it.videoId ?: it.playlistId ?: it.title ?: "" }) { v ->
                Focusable(onClick = { LumenData.open(ctx, v) }, onLongClick = { LumenData.menu(ctx, v) }) { f ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (f) Color(0x40FFFFFF) else Color.Transparent).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        NetImage(v.cardImageUrl, Modifier.size(72.dp, 44.dp).clip(RoundedCornerShape(8.dp)), size = 200)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            T(v.title ?: "", 13.sp, t.text, FontWeight.Medium)
                            T(v.author ?: "", 11.sp, t.textDim)
                        }
                    }
                }
            }
        }
    }
}
