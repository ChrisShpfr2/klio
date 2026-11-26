package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Explore's chips, in order: Discover first, then every category. */
private val EXPLORE_HUBS = listOf(
    Hub.NEW_TO_YOU, Hub.TRENDING, Hub.GAMING, Hub.NEWS, Hub.SPORTS, Hub.LIVE, Hub.LEARNING, Hub.PODCASTS, Hub.TECH,
    Hub.SCIENCE, Hub.COMEDY, Hub.TRAILERS, Hub.FITNESS, Hub.COOKING, Hub.TRAVEL, Hub.BEAUTY,
)
private val DISCOVER_ROWS = listOf(Hub.GAMING, Hub.NEWS, Hub.LEARNING, Hub.PODCASTS, Hub.SPORTS, Hub.TECH)
private val TILE_HUBS = listOf(Hub.NEW_TO_YOU, Hub.GAMING, Hub.LIVE, Hub.NEWS, Hub.SPORTS, Hub.LEARNING, Hub.PODCASTS, Hub.TRAILERS)

/**
 * Explore, rebuilt as one place to discover: a chip bar (Discover and sixteen categories, landing on a chip shows it),
 * then either
 * - **Discover**: Trending now in big cards, category tiles with a picture from each, Relax / Sleep / Focus mixes, and
 *   a row from each main category with See all; or
 * - **a category**: its videos as a gallery that keeps loading as you go down.
 */
@Composable
fun ExplorePage(style: CardStyle, gallery: Boolean = false) {
    val s = LocalState.current
    val t = LocalLumen.current
    var chip by remember { mutableStateOf<Hub?>(if (s.page == Page.HUB) s.hub else null) }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Explore", "Trending, categories and mixes")
        val current = remember { androidx.compose.ui.focus.FocusRequester() }
        LazyRow(
            Modifier.loopFocus(false).menuEnter(current), contentPadding = PaddingValues(horizontal = Space.page),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Pill(if (gallery) "All" else "Discover", chip == null, if (chip == null) Modifier.focusRequester(current) else Modifier, icon = LumenIcons.Sparkle, onFocusSelect = chip != null) { chip = null } }
            items(EXPLORE_HUBS) { h -> Pill(h.label, chip == h, if (chip == h) Modifier.focusRequester(current) else Modifier, onFocusSelect = chip != h) { chip = h } }
        }
        Spacer(Modifier.height(10.dp))
        FilterBar()
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f)) {
            val c = chip
            if (c == null) { if (gallery) ExploreAll(style) else Discover(style) { chip = it } } else HubGallery(c, style)
        }
    }
}

@Composable
private fun Discover(style: CardStyle, onHub: (Hub) -> Unit) {
    val s = LocalState.current
    val list = rememberLazyListState()
    LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(Space.rowGap)) {
        item(key = "new") {
            s.feed("explore:new") { LumenExplore.newForYou() }.rows.value.firstOrNull()?.let { r ->
                CardRow(r.title, r.videos, 300.dp, style, startPad = Space.page, titleIcon = "✨", showMeta = true, onFocus = { s.focused = it })
            }
        }
        item(key = "trending") {
            val tr = s.feed("hub:TRENDING") { LumenData.hub(Hub.TRENDING) }
            tr.rows.value.firstOrNull()?.let { r ->
                CardRow("Trending now", r.videos, 420.dp, style, startPad = Space.page, titleIcon = "🔥", showMeta = true, onFocus = { s.focused = it }, seeAll = { onHub(Hub.TRENDING) })
            } ?: if (tr.loading.value) Box(Modifier.padding(start = Space.page)) { Loading() } else Unit
        }
        item(key = "tiles") {
            Column {
                SectionTitle("Browse by category")
                LazyRow(contentPadding = PaddingValues(horizontal = Space.page, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(TILE_HUBS) { h -> CategoryTile(h) { onHub(h) } }
                }
            }
        }
        item(key = "moods") {
            Box(Modifier.padding(start = Space.page)) { RelaxButtons() }
        }
        DISCOVER_ROWS.forEach { h ->
            item(key = "row:" + h.name) {
                s.feed("hub:" + h.name) { LumenData.hub(h) }.rows.value.firstOrNull()?.let { r ->
                    CardRow(h.label, r.videos, 300.dp, style, startPad = Space.page, showMeta = true, onFocus = { s.focused = it }, seeAll = { onHub(h) })
                }
            }
        }
    }
}

/** Gallery design's Explore "All": new-for-you, trending and every main category, mixed into one gallery. */
@Composable
private fun ExploreAll(style: CardStyle) {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val newOnes = s.feed("explore:new") { LumenExplore.newForYou() }.rows.value.flatMap { it.videos }
    val trending = s.feed("hub:TRENDING") { LumenData.hub(Hub.TRENDING) }.rows.value.firstOrNull()?.videos.orEmpty()
    val cats = DISCOVER_ROWS.map { h -> s.feed("hub:" + h.name) { LumenData.hub(h) }.rows.value.firstOrNull()?.videos.orEmpty() to 1 }
    val raw = interleave(listOf(newOnes to 2, trending to 2) + cats).filter { !it.isShorts }
    val videos = androidx.compose.runtime.remember(raw, cfg.filterKey()) { cfg.keep(raw, cap = false, topics = false) }
    val grid = rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Fixed(4), state = grid, modifier = Modifier.upWithinList(grid),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (videos.isEmpty()) item(span = { GridItemSpan(4) }) { Loading() }
        items(videos.size, key = { i -> (videos[i].videoId ?: "") + i }) { i -> VideoCard(videos[i], 260.dp, style, onFocus = { s.focused = it }, showMeta = true) }
    }
}

/** A category's videos as a gallery, loading more near the end. */
@Composable
fun HubGallery(h: Hub, style: CardStyle) {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val key = "hub:" + h.name
    val f = s.feed(key) { LumenData.hub(h) }
    val videos = cfg.keep(f.rows.value.flatMap { it.videos }.distinctBy { it.videoId ?: it.playlistId ?: it.title }, cap = false, topics = false)
    val grid = rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Fixed(4), state = grid, modifier = Modifier.upWithinList(grid),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        when {
            videos.isEmpty() && f.loading.value -> item(span = { GridItemSpan(4) }) { Loading() }
            videos.isEmpty() -> item(span = { GridItemSpan(4) }) { Empty(f.error.value ?: "Nothing here right now") }
            else -> items(videos.size, key = { i -> (videos[i].videoId ?: videos[i].playlistId ?: "") + i }) { i ->
                if (i >= videos.size - 8) LaunchedEffect(videos.size) { f.rows.value.lastOrNull()?.let { s.more(key, it) } }
                if (videos[i].isShorts) ShortCard(videos[i], 200.dp, onFocus = { s.focused = it }) else VideoCard(videos[i], 260.dp, style, onFocus = { s.focused = it }, showMeta = true)
            }
        }
    }
}

/** A section's title at the page margin, with an optional line under it. */
@Composable
fun SectionTitle(title: String, sub: String? = null) {
    val t = LocalLumen.current
    Column(Modifier.padding(start = Space.page, end = Space.page, bottom = Space.title)) {
        T(title, 20.sp, t.text, FontWeight.SemiBold)
        if (sub != null) T(sub, 13.sp, t.textDim)
    }
}

@Composable
private fun CategoryTile(h: Hub, onClick: () -> Unit) {
    val s = LocalState.current
    val t = LocalLumen.current
    val pic = s.feed("hub:" + h.name) { LumenData.hub(h) }.rows.value.firstOrNull()?.videos?.firstOrNull()?.cardImageUrl
    Focusable(Modifier.width(230.dp), onClick = onClick) { f ->
        Box(
            Modifier.focusLook(f, 18.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(t.accent2.copy(alpha = 0.5f), t.accent.copy(alpha = 0.5f)))),
        ) {
            if (pic != null) NetImage(pic, Modifier.fillMaxSize(), size = 480)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color(0x22000000), 1f to Color(0xD9000000))))
            T(h.label, 20.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
        }
    }
}
