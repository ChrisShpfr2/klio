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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
 * Design 4, "Orbit" (by Lumen). Calm and spacious, in the spirit of a living-room media player:
 * - No sidebar: one floating glass tab bar at the top (labels for the main places, icons for the rest), switching as
 *   you land on a tab. Left at the edge of any row, or Up from the top, goes to the tabs.
 * - Home opens on a **top shelf**: the video you're on fills the top of the screen (picture, title, channel, numbers,
 *   Play and Channel buttons); the rows sit below it.
 * - **Posters**: cards are clean pictures; the title appears only on the card you're on.
 */
@Composable
fun OrbitDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val tabs = remember { FocusRequester() }
    var shelf by remember { mutableStateOf<Video?>(null) }
    LaunchedEffect(Unit) { snapshotFlow { s.focused ?: s.heroDefault }.collectLatest { kotlinx.coroutines.delay(400); shelf = it } }
    Box(Modifier.fillMaxSize().background(t.background)) {
        // The top shelf's picture, fading into the page (cached: one texture per frame).
        if (s.page == Page.HOME) Crossfade(shelf, Modifier.fillMaxWidth().fillMaxHeight(0.72f).cached(), animationSpec = tween(if (cfg.animations) 500 else 0), label = "orbit") { v ->
            Box(Modifier.fillMaxSize()) {
                if (v != null) NetImageBest(if (cfg.hdPictures) hiResUrls(v) else listOfNotNull(v.cardImageUrl), Modifier.fillMaxSize(), size = 1280)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to t.background.copy(alpha = 0.55f), 0.35f to Color.Transparent, 1f to t.background)))
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to t.background.copy(alpha = 0.92f), 0.55f to t.background.copy(alpha = 0.25f), 1f to Color.Transparent)))
            }
        } else Box(Modifier.fillMaxSize().cached().background(Brush.verticalGradient(listOf(t.backdrop.first().copy(alpha = 0.6f), t.background))))
        Column(Modifier.fillMaxSize()) {
            OrbitTabs(tabs)
            Box(Modifier.weight(1f).leftEdge { runCatching { tabs.requestFocus() } }) {
                when (s.page) {
                    Page.HOME -> if (LocalConfig.current.homeView(LocalState.current.design) == HomeView.GALLERY) GalleryHome(style = CardStyle.POSTER, header = { OrbitShelf(shelf) }, focusFirstTile = true) else OrbitHome(shelf)
                    Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.POSTER)
                    Page.SEARCH -> SearchPage()
                    Page.SETTINGS -> SettingsPage()
                    Page.SHORTS -> ShortsGrid()
                    Page.SUBSCRIPTIONS -> SubscriptionsPage(CardStyle.POSTER)
                    Page.YOU -> YouPage(CardStyle.POSTER)
                    Page.LIBRARY -> LibraryPage(CardStyle.POSTER)
                    Page.LIVE -> LivePage(CardStyle.LIVE)
                    Page.HISTORY -> HistoryPage(CardStyle.POSTER)
                    Page.CHANNEL -> ChannelPage(CardStyle.POSTER)
                    Page.PLAYLIST -> PlaylistPage(CardStyle.POSTER)
                }
            }
        }
    }
}

private val ORBIT_ICON_ONLY = setOf(NavKind.HISTORY, NavKind.SEARCH, NavKind.SETTINGS, NavKind.YOU)

@Composable
private fun OrbitTabs(current: FocusRequester) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    // Labelled tabs first, then the icon ones (history, you, search, settings).
    val items = navEntries().sortedBy { it.kind in ORBIT_ICON_ONLY }
    val on = items.firstOrNull { navSelected(s.page, it.kind) }?.kind ?: NavKind.HOME
    Row(Modifier.fillMaxWidth().padding(start = Space.page, end = Space.page, top = 22.dp, bottom = 10.dp).loopFocus(false), verticalAlignment = Alignment.CenterVertically) {
        LumenLogo(26.dp, showName = false)
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.clip(CircleShape).background(Color(0x40141822)).background(Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x0AFFFFFF))))
                .border(1.dp, Color(0x40FFFFFF), CircleShape).padding(5.dp).menuEnter(current, nav = true),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { n ->
                val m = if (n.kind == on) Modifier.focusRequester(current) else Modifier
                val sel = n.kind == on
                if (n.kind in ORBIT_ICON_ONLY) Focusable(m, selectOnFocus = cfg.menuOnFocus && !sel, onClick = { s.go(n.kind.page) }) { f ->
                    Box(Modifier.width(44.dp).height(38.dp).clip(CircleShape).background(if (sel || f) t.selectedNavBg else Color.Transparent), contentAlignment = Alignment.Center) {
                        Icon(n.icon, 19.dp, if (sel || f) t.selectedNavText else t.text)
                    }
                } else Pill(n.kind.label, sel, m, onFocusSelect = cfg.menuOnFocus && !sel) { s.go(n.kind.page) }
            }
        }
        Spacer(Modifier.weight(1f))
        Clock()
        if (!KlioMode.mobile) RoundIcon(LumenIcons.Sliders) { s.quickOpen = true }
        if (cfg.topAvatar) { Spacer(Modifier.width(12.dp)); ProfileButton(40.dp) }
    }
}

/** Orbit's top shelf — the video you're on, big — above its gallery of posters. */
@Composable
private fun OrbitShelf(shelf: Video?) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    val home = s.feed("home") { LumenData.home() }
    Column(Modifier.fillMaxWidth().height(if (cfg.heroSize == HeroSize.COMPACT) 170.dp else 230.dp).padding(start = Space.page, end = 520.dp, top = 24.dp)) {
        val v = shelf
        T(v?.title ?: if (home.loading.value) "Loading…" else "", 34.sp, t.text, FontWeight.Bold, maxLines = 2, lineHeight = 38.sp)
        Spacer(Modifier.height(8.dp))
        T(listOfNotNull(v?.let { runCatching { it.getAuthor() }.getOrNull() }, v?.let { LumenData.viewsOf(it) }).joinToString(" • "), 15.sp, t.textDim)
        if (cfg.heroStats) VideoStats(v, Modifier.padding(top = 6.dp), 14.sp)
    }
}

@Composable
private fun OrbitHome(shelf: Video?) {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    val home = s.feed("home") { LumenData.home() }
    val picks = forYouVideos()
    LaunchedEffect(picks.firstOrNull()?.videoId) { if (s.heroDefault == null) s.heroDefault = picks.firstOrNull() }
    val list = rememberLazyListState()
    val filtersFocus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(Space.rowGap)) {
        if (cfg.heroOn) item(key = "shelf") {
            // The top shelf: what you're on, big.
            Column(Modifier.fillMaxWidth().height(if (cfg.heroSize == HeroSize.COMPACT) 190.dp else 270.dp).padding(start = Space.page, end = 520.dp, top = 30.dp).scrollTopOnFocus(list, androidx.compose.runtime.rememberCoroutineScope())) {
                val v = shelf
                T(v?.title ?: if (home.loading.value) "Loading…" else "", 36.sp, t.text, FontWeight.Bold, maxLines = 2, lineHeight = 40.sp)
                Spacer(Modifier.height(8.dp))
                T(listOfNotNull(v?.let { runCatching { it.getAuthor() }.getOrNull() }, v?.let { LumenData.viewsOf(it) }).joinToString(" • "), 15.sp, t.textDim)
                if (cfg.heroStats) VideoStats(v, Modifier.padding(top = 6.dp), 14.sp)
                Spacer(Modifier.weight(1f))
                if (v != null && cfg.heroPlayButton) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("Play", true, icon = LumenIcons.Play) { LumenData.play(ctx, v) }
                    if (v.channelId != null) Pill("Channel", false, icon = LumenIcons.You) { s.openChannel(LumenActivity.channelVideo(v.channelId, runCatching { v.getAuthor() }.getOrNull(), null)) }
                }
            }
        }
        var first = true
        item(key = "filters") { FilterBar(onRefresh = { s.refreshRecs() }, first = filtersFocus) }
        cfg.rowsInOrder().filter { cfg.rowOn(it) }.forEach { kind ->
            val f = first; first = false
            item(key = "row:" + kind.name) { HomeRowView(kind, home.rows.value, if (f) filtersFocus else null, style = CardStyle.POSTER, startPad = Space.page, initialFocus = f) }
        }
    }
}
