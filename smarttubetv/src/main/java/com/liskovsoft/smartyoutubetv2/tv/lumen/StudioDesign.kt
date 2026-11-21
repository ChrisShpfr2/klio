package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.flow.collectLatest

/**
 * Design 5, "Studio" (by Lumen). Everything has its place, like a well-kept library:
 * - A slim icon rail on the far left (every page; it opens a page as you land on it).
 * - Home is split in two: on the left, Home's sections as a list (For You, Continue watching, Subscriptions, Live,
 *   Trending… in your Settings order); on the right, a **preview** of the video you're on (picture, title, channel,
 *   numbers) above a tidy three-column **gallery** of the section.
 * - One accent color, square-ish cards, generous spacing; no hero competing with the content.
 */
@Composable
fun StudioDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val rail = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(t.background)) {
        Box(Modifier.fillMaxSize().cached().background(Brush.linearGradient(listOf(t.backdrop.first().copy(alpha = 0.55f), t.background, t.background))))
        Row(Modifier.fillMaxSize()) {
            StudioRail(rail)
            Box(Modifier.weight(1f).fillMaxHeight().leftEdge { runCatching { rail.requestFocus() } }) {
                when (s.page) {
                    Page.HOME -> if (LocalConfig.current.homeView(LocalState.current.design) == HomeView.GALLERY) GalleryHome(startPad = 8.dp, header = { StudioPreview() }, focusFirstTile = true) else StudioHome()
                    Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.BELOW)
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

@Composable
private fun StudioRail(current: FocusRequester) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val items = navEntries()
    val on = items.firstOrNull { navSelected(s.page, it.kind) }?.kind ?: NavKind.HOME
    Column(
        Modifier.width(76.dp).fillMaxHeight().background(Color(0x59000000)).padding(vertical = 22.dp).menuEnter(current, nav = true, side = true),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LumenLogo(30.dp, showName = false)
        Spacer(Modifier.height(16.dp))
        items.forEach { n ->
            val sel = n.kind == on
            Focusable(if (sel) Modifier.focusRequester(current) else Modifier, selectOnFocus = cfg.menuOnFocus && !sel, onClick = { s.go(n.kind.page) }) { f ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(46.dp, 38.dp).clip(RoundedCornerShape(12.dp)).background(if (sel) t.selectedNavBg else if (f) Color(0x33FFFFFF) else Color.Transparent)
                            .then(if (f) Modifier.border(2.dp, t.focusBrush, RoundedCornerShape(12.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) { Icon(n.icon, 20.dp, if (sel) t.selectedNavText else t.text) }
                    if (f) T(n.kind.label, 10.sp, t.text, FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Focusable(onClick = { s.quickOpen = true }) { f ->
            Box(Modifier.size(46.dp, 38.dp).clip(RoundedCornerShape(12.dp)).background(if (f) Color(0x33FFFFFF) else Color.Transparent), contentAlignment = Alignment.Center) { Icon(LumenIcons.Sliders, 20.dp, t.text) }
        }
    }
}

/** A Home section's title and videos (the same sections Settings → Home rows lists). */
@Composable
fun sectionVideos(kind: HomeRowKind): Pair<String, List<Video>> {
    val s = LocalState.current
    val ctx = LocalContext.current
    val home = s.feed("home") { LumenData.home() }.rows.value
    return when (kind) {
        HomeRowKind.FOR_YOU -> "For You" to forYouVideos()
        HomeRowKind.BECAUSE -> (lumenRows().firstOrNull { it.key.startsWith("lumen:because") }?.title ?: "Because you watched…") to lumenRows().filter { it.key.startsWith("lumen:because") }.flatMap { it.videos }
        HomeRowKind.CONTINUE -> "Continue watching" to s.feed("history") { LumenData.history() }.rows.value.firstOrNull()?.videos?.filter { it.percentWatched in 1f..94f }.orEmpty()
        HomeRowKind.SHORTS -> "Shorts" to s.feed("shorts") { LumenData.shorts() }.rows.value.flatMap { it.videos }
        HomeRowKind.LIVE -> "Live from your subscriptions" to LumenData.liveNow(s.feed("subs") { LumenData.subscriptions() }.rows.value)
        HomeRowKind.SUBSCRIPTIONS -> "New from your subscriptions" to s.feed("subs") { LumenData.subscriptions() }.rows.value.flatMap { it.videos }.filter { !it.isLive }
        HomeRowKind.MORE_HOME -> "More from Home" to home.drop(1).flatMap { it.videos }
        HomeRowKind.HISTORY -> "Watch history" to (LumenHistory.all(ctx) + s.feed("history") { LumenData.history() }.rows.value.flatMap { it.videos }).distinctBy { it.videoId }
        HomeRowKind.PLAYLISTS -> "Your playlists" to s.feed("playlists") { LumenData.playlists() }.rows.value.flatMap { it.videos }
        else -> kind.label to s.feed("hub:" + kind.name) { LumenData.hub(Hub.valueOf(kind.name)) }.rows.value.flatMap { it.videos }
    }
}

/** Studio's preview panel (the video you're on, its picture on the right) on top of its gallery. */
@Composable
private fun StudioPreview() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    var shown by remember { mutableStateOf<Video?>(null) }
    LaunchedEffect(Unit) { snapshotFlow { s.focused ?: s.heroDefault }.collectLatest { kotlinx.coroutines.delay(300); shown = it } }
    Box(Modifier.fillMaxWidth().height(210.dp).padding(start = 8.dp, top = 20.dp, end = Space.page).clip(RoundedCornerShape(18.dp)).background(t.surface)) {
        Crossfade(shown, Modifier.fillMaxSize().cached(), animationSpec = tween(if (cfg.animations) 350 else 0), label = "studioG") { v ->
            Box(Modifier.fillMaxSize()) {
                if (v != null) NetImageBest(if (cfg.hdPictures) hiResUrls(v) else listOfNotNull(v.cardImageUrl), Modifier.fillMaxSize().padding(start = 300.dp), size = 960)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.28f to t.surface, 0.6f to t.surface.copy(alpha = 0.55f), 1f to Color.Transparent)))
            }
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 26.dp, end = 420.dp)) {
            T("NOW SELECTED", 12.sp, t.accent, FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            T(shown?.title ?: "", 24.sp, t.text, FontWeight.Bold, maxLines = 2, lineHeight = 28.sp)
            Spacer(Modifier.height(6.dp))
            T(listOfNotNull(shown?.let { runCatching { it.getAuthor() }.getOrNull() }, shown?.let { LumenData.viewsOf(it) }).joinToString(" • "), 13.sp, t.textDim)
            if (cfg.heroStats) VideoStats(shown, Modifier.padding(top = 6.dp), 13.sp)
        }
    }
}

@Composable
private fun StudioHome() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    val kinds = cfg.rowsInOrder().filter { cfg.rowOn(it) }
    var kind by remember { mutableStateOf(kinds.firstOrNull { it == HomeRowKind.FOR_YOU } ?: kinds.firstOrNull() ?: HomeRowKind.FOR_YOU) }
    val (title, raw) = sectionVideos(kind)
    val videos = cfg.keep(raw.distinctBy { it.videoId ?: it.playlistId ?: it.title }, cap = false)
    var preview by remember { mutableStateOf<Video?>(null) }
    LaunchedEffect(Unit) { snapshotFlow { s.focused }.collectLatest { kotlinx.coroutines.delay(300); preview = it } }
    // A new section previews its own first video until you land on another.
    LaunchedEffect(kind) { preview = null }
    val shown = preview ?: videos.firstOrNull()

    Row(Modifier.fillMaxSize()) {
        // Sections.
        val current = remember { FocusRequester() }
        Column(Modifier.width(250.dp).fillMaxHeight().padding(start = 24.dp, top = 30.dp, end = 12.dp)) {
            T(greeting(ctx).replace("\n", " "), 20.sp, t.text, FontWeight.SemiBold, maxLines = 2)
            Spacer(Modifier.height(18.dp))
            LazyColumn(Modifier.menuEnter(current), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 30.dp)) {
                items(kinds) { k ->
                    val sel = k == kind
                    Focusable(if (sel) Modifier.focusRequester(current) else Modifier, selectOnFocus = !sel, onClick = { kind = k }) { f ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (sel) t.accent.copy(alpha = 0.22f) else if (f) Color(0x26FFFFFF) else Color.Transparent)
                                .then(if (f) Modifier.border(2.dp, t.focusBrush, RoundedCornerShape(12.dp)) else Modifier).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(4.dp, 18.dp).clip(RoundedCornerShape(2.dp)).background(if (sel) t.accent else Color.Transparent))
                            Spacer(Modifier.width(10.dp))
                            T(k.label.removeSuffix("…"), 15.sp, if (sel || f) t.text else t.textDim, if (sel) FontWeight.SemiBold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
        // Preview and gallery.
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.fillMaxWidth().height(230.dp).padding(top = 24.dp, end = Space.page).clip(RoundedCornerShape(18.dp)).background(t.surface)) {
                Crossfade(shown, Modifier.fillMaxSize().cached(), animationSpec = tween(if (cfg.animations) 350 else 0), label = "studio") { v ->
                    Box(Modifier.fillMaxSize()) {
                        if (v != null) NetImageBest(if (cfg.hdPictures) hiResUrls(v) else listOfNotNull(v.cardImageUrl), Modifier.fillMaxSize().padding(start = 300.dp), size = 960)
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.28f to t.surface, 0.6f to t.surface.copy(alpha = 0.55f), 1f to Color.Transparent)))
                    }
                }
                Column(Modifier.align(Alignment.CenterStart).padding(start = 26.dp, end = 420.dp)) {
                    T(title, 12.sp, t.accent, FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    T(shown?.title ?: "", 24.sp, t.text, FontWeight.Bold, maxLines = 2, lineHeight = 28.sp)
                    Spacer(Modifier.height(6.dp))
                    T(listOfNotNull(shown?.let { runCatching { it.getAuthor() }.getOrNull() }, shown?.let { LumenData.viewsOf(it) }).joinToString(" • "), 13.sp, t.textDim)
                    if (cfg.heroStats) VideoStats(shown, Modifier.padding(top = 6.dp), 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            FilterBar(startPad = 0.dp, onRefresh = { s.refreshRecs() })
            Spacer(Modifier.height(12.dp))
            val grid = rememberLazyGridState()
            LaunchedEffect(kind) { grid.scrollToItem(0) }
            LazyVerticalGrid(
                GridCells.Fixed(3), state = grid, modifier = Modifier.weight(1f).upWithinList(grid),
                contentPadding = PaddingValues(end = Space.page, bottom = 50.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (videos.isEmpty()) item(span = { GridItemSpan(3) }) { Empty(if (kind == HomeRowKind.LIVE) "None of your subscriptions are live right now." else "Nothing here yet") }
                items(videos.size, key = { i -> (videos[i].videoId ?: videos[i].playlistId ?: "") + i }) { i ->
                    val v = videos[i]
                    if (v.isShorts) ShortCard(v, 200.dp, onFocus = { s.focused = it }, aspect = 16f / 9f) else VideoCard(v, 280.dp, CardStyle.BELOW, onFocus = { s.focused = it })
                }
            }
        }
    }
}
