package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design 7, "Mosaic" (by Klio):
 * - **Top bar**: the places (Home, Explore, Shorts…), as in Gallery.
 * - **Categories down the left** (All, New to you, Explore, then Home's rows): landing on one shows it.
 * - **A mosaic** beside them: rows of four tiles where every few a wide one (two tiles across) stands out — the
 *   first one is the top pick. It keeps loading as you go down. Refresh and Filters sit above it.
 */
@Composable
fun MosaicDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val tabs = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(t.background)) {
        Box(Modifier.fillMaxSize().cached().background(Brush.verticalGradient(0f to t.backdrop.first().copy(alpha = 0.6f), 0.4f to t.background)))
        Column(Modifier.fillMaxSize()) {
            GalleryTop(tabs)
            Box(Modifier.weight(1f).leftEdge { runCatching { tabs.requestFocus() } }) {
                when (s.page) {
                    Page.HOME -> if (LocalConfig.current.homeView(s.design) == HomeView.ROWS) RowsHome() else MosaicHome()
                    Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.OVERLAY, gallery = true)
                    Page.SEARCH -> SearchPage()
                    Page.SETTINGS -> SettingsPage()
                    Page.SHORTS -> ShortsGrid()
                    Page.SUBSCRIPTIONS -> SubscriptionsPage(CardStyle.OVERLAY)
                    Page.YOU -> YouPage(CardStyle.OVERLAY)
                    Page.LIBRARY -> LibraryPage(CardStyle.OVERLAY)
                    Page.LIVE -> LivePage(CardStyle.LIVE)
                    Page.HISTORY -> HistoryPage(CardStyle.OVERLAY)
                    Page.CHANNEL -> ChannelPage(CardStyle.OVERLAY)
                    Page.PLAYLIST -> PlaylistPage(CardStyle.OVERLAY)
                }
            }
        }
    }
}

/** Which tiles of each group of ten are wide: the first (top pick) and the last (row three ends wide). */
private fun wide(i: Int) = i % 10 == 0 || i % 10 == 9

@Composable
private fun MosaicHome() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val kinds = cfg.rowsInOrder().filter { cfg.rowOn(it) }
    val all = kinds.associateWith { sectionVideos(it).second }
    val shownKinds = kinds.filter { it != HomeRowKind.SUBSCRIPTIONS && it != HomeRowKind.SHORTS && all[it].orEmpty().isNotEmpty() }
    var catName by rememberSaveable { mutableStateOf<String?>(null) }
    val cat = catName?.let { n -> shownKinds.firstOrNull { it.name == n } }
    val home = s.feed("home") { LumenData.home() }
    val raw = if (cat == null) interleave(kinds.mapNotNull { k -> ALL_WEIGHT[k]?.let { w -> all[k].orEmpty().filter { !it.isShorts } to w } }) else all[cat].orEmpty()
    val videos = remember(raw, cfg.filterKey()) { cfg.keep(raw.filter { !it.isShorts }.distinctBy { it.videoId ?: it.playlistId ?: it.title }, cap = false) }
    val current = remember { FocusRequester() }
    val filters = remember { FocusRequester() }
    val firstTile = remember { FocusRequester() }
    val grid = rememberLazyGridState()
    LaunchedEffect(catName) { if (grid.firstVisibleItemIndex > 0) runCatching { grid.scrollToItem(0) } }
    var focusedOnce by remember { mutableStateOf(false) }
    if (!focusedOnce && videos.isNotEmpty()) LaunchedEffect(Unit) {
        // The grid may not be laid out yet: try again for a moment.
        if (FocusGate.auto) for (i in 0 until 12) { kotlinx.coroutines.delay(100); if (runCatching { firstTile.requestFocus() }.isSuccess) break }
        focusedOnce = true
    }

    Row(Modifier.fillMaxSize().padding(start = 44.dp, top = 8.dp)) {
        // The categories, down the left.
        LazyColumn(Modifier.width(190.dp).fillMaxHeight().loopFocus(true).menuEnter(current), verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
            item { T("BROWSE", 12.sp, t.textDim, FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp)) }
            item(key = "all") { CategoryEntry("All", cat == null, if (cat == null) Modifier.focusRequester(current) else Modifier) { catName = null } }
            items(shownKinds, key = { it.name }) { k -> CategoryEntry(k.tabLabel(), cat == k, if (cat == k) Modifier.focusRequester(current) else Modifier) { catName = k.name } }
        }
        Spacer(Modifier.width(24.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
            val gap = 14.dp
            val w = (maxWidth - Space.page - gap * 3) / 4
            val h = 172.dp
            val full = { _: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope -> GridItemSpan(4) }
            LazyVerticalGrid(
                GridCells.Fixed(4), state = grid, modifier = Modifier.fillMaxSize().upWithinList(grid),
                contentPadding = PaddingValues(end = Space.page, bottom = 60.dp),
                horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                item(span = full, key = "filters") { FilterBar(startPad = 0.dp, onRefresh = { s.refreshRecs() }, first = filters) }
                when {
                    videos.isEmpty() && home.loading.value -> item(span = full) { Loading() }
                    videos.isEmpty() && !LumenData.signedIn && cat != null -> item(span = full) { SignInHint() }
                    videos.isEmpty() -> item(span = full) { Empty(if (PageFilter.active) "Nothing matches these filters" else "Nothing here yet") }
                    else -> items(videos.size, key = { i -> (videos[i].videoId ?: videos[i].playlistId ?: "") + i }, span = { i -> GridItemSpan(if (wide(i)) 2 else 1) }) { i ->
                        if (i >= videos.size - 8) LaunchedEffect(videos.size) { loadMore(s, cat) }
                        val big = wide(i)
                        val cw = if (big) w * 2 + gap else w
                        val m = (if (i == 0) Modifier.focusRequester(firstTile) else Modifier).then(if (i < 3) Modifier.focusProperties { up = filters } else Modifier)
                        // The tiles in the first column grow to the right (never over the categories).
                        GrowFromLeft(i % 10 == 0 || i % 10 == 3 || i % 10 == 7) {
                            VideoCard(videos[i], cw, CardStyle.OVERLAY, m, aspect = cw / h, big = big, onFocus = { s.focused = it }, showMeta = true)
                        }
                    }
                }
            }
        }
    }
}

/** One category in the list on the left: a bar marks the one shown; landing on one shows it. */
@Composable
private fun CategoryEntry(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalLumen.current
    Focusable(modifier, selectOnFocus = !selected, onClick = onClick) { f ->
        Row(
            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(10.dp))
                .background(if (f) t.selectedNavBg else if (selected) t.accent.copy(alpha = 0.14f) else Color.Transparent).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(4.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(if (selected && !f) t.accent else Color.Transparent))
            Spacer(Modifier.width(10.dp))
            T(label, 16.sp, if (f) t.selectedNavText else if (selected) t.accent else t.textDim, if (selected || f) FontWeight.Bold else FontWeight.Medium)
        }
    }
}
