package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.view.KeyEvent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.flow.collectLatest

/**
 * Design 8, "Spotlight" (by Klio): the video you're on fills the screen, its title big at the top left, and Home is
 * ONE shelf at the bottom. ▲ ▼ on the shelf change it (Continue, For You, New to you, Explore, the categories…), the
 * names of the shelves beside it show where you are; ◀ ▶ go along it. ▲ on the first shelf goes up to Refresh /
 * Filters and the places.
 */
@Composable
fun SpotlightDesign() {
    val s = LocalState.current
    val t = LocalLumen.current
    val tabs = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(t.background)) {
        if (s.page == Page.HOME) SpotlightBackdrop()
        else Box(Modifier.fillMaxSize().cached().background(Brush.verticalGradient(0f to t.backdrop.first().copy(alpha = 0.6f), 0.45f to t.background)))
        Column(Modifier.fillMaxSize()) {
            GalleryTop(tabs)
            Box(Modifier.weight(1f).leftEdge { runCatching { tabs.requestFocus() } }) {
                when (s.page) {
                    Page.HOME -> if (LocalConfig.current.homeView(s.design) == HomeView.ROWS) RowsHome() else SpotlightHome()
                    Page.EXPLORE, Page.HUB -> ExplorePage(CardStyle.OVERLAY, gallery = true)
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

/** The picture of the video you're on, over the whole screen (it waits a moment, so moving along stays smooth). */
@Composable
private fun SpotlightBackdrop() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    var shown by remember { mutableStateOf<Video?>(null) }
    LaunchedEffect(Unit) { snapshotFlow { s.focused ?: s.heroDefault }.collectLatest { kotlinx.coroutines.delay(350); shown = it } }
    Crossfade(shown, Modifier.fillMaxSize().cached(), animationSpec = tween(if (cfg.animations) 500 else 0), label = "spot") { v ->
        Box(Modifier.fillMaxSize()) {
            if (v != null) NetImageBest(if (cfg.hdPictures) hiResUrls(v) else listOfNotNull(v.cardImageUrl), Modifier.fillMaxSize(), size = 1600)
        }
    }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to t.background.copy(alpha = 0.95f), 0.42f to t.background.copy(alpha = 0.6f), 0.75f to Color.Transparent)))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 0.8f to t.background.copy(alpha = 0.97f))))
}

@Composable
private fun SpotlightHome() {
    val s = LocalState.current
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val kinds = cfg.rowsInOrder().filter { cfg.rowOn(it) && it != HomeRowKind.SHORTS && it != HomeRowKind.MORE_HOME }
    val homeRows = s.feed("home") { LumenData.home() }.rows.value
    // For You is all of YouTube's Home here (one shelf holds what other designs spread over several rows).
    val all = kinds.associateWith { k -> if (k == HomeRowKind.FOR_YOU && cfg.recs == RecsMode.YOUTUBE) "For You" to homeRows.flatMap { it.videos }.distinctBy { it.videoId ?: it.title } else sectionVideos(k) }
    val shelves = kinds.filter { all[it]?.second.orEmpty().isNotEmpty() }
    var shelfName by rememberSaveable { mutableStateOf<String?>(null) }
    val shelfIndex = shelves.indexOfFirst { it.name == shelfName }.coerceAtLeast(0)
    val shelf = shelves.getOrNull(shelfIndex)
    val videos = remember(shelf, all[shelf]?.second, cfg.filterKey()) { cfg.keep(all[shelf]?.second.orEmpty().filter { !it.isShorts }, cap = false) }
    val home = s.feed("home") { LumenData.home() }
    var at by remember(shelf) { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    val filters = remember { FocusRequester() }
    val row = rememberLazyListState()
    LaunchedEffect(videos.firstOrNull()?.videoId) { if (s.heroDefault == null) s.heroDefault = videos.firstOrNull() }
    // A new shelf starts at its start, with focus on its first video (when you moved there, or when Home opens).
    var focusedOnce by remember { mutableStateOf(false) }
    var moved by remember { mutableIntStateOf(0) }
    LaunchedEffect(shelf, videos.isNotEmpty(), moved) {
        if (videos.isEmpty()) return@LaunchedEffect
        runCatching { row.scrollToItem(0) }
        // The row may not be laid out yet: try again for a moment.
        if (moved > 0 || (!focusedOnce && FocusGate.auto)) for (i in 0 until 10) { kotlinx.coroutines.delay(80); if (runCatching { first.requestFocus() }.isSuccess) break }
        focusedOnce = true
    }
    val hero = videos.getOrNull(at)
    // The picture behind is the video you're on (also before anything has focus).
    LaunchedEffect(hero?.videoId) { if (hero != null) s.focused = hero }
    val keys = Modifier.onKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.action != KeyEvent.ACTION_DOWN) false
        else when (k.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> { shelves.getOrNull(shelfIndex + 1)?.let { shelfName = it.name; moved++ }; true }
            KeyEvent.KEYCODE_DPAD_UP -> if (shelfIndex > 0) { shelfName = shelves[shelfIndex - 1].name; moved++; true } else false
            else -> false
        }
    }
    Column(Modifier.fillMaxSize().padding(start = 56.dp)) {
        // What you're on, big.
        Column(Modifier.padding(top = 30.dp).width(600.dp)) {
            T(listOfNotNull(shelf?.let { all[it]?.first ?: it.label }, if (videos.isNotEmpty()) "${at + 1} of ${videos.size}" else null).joinToString(" · ").uppercase(), 13.sp, t.accent, FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            T(hero?.title ?: if (home.loading.value) "Loading…" else if (!LumenData.signedIn) "Sign in for your recommendations" else "Nothing here yet", 44.sp, t.text, FontWeight.Black, maxLines = 2, lineHeight = 48.sp)
            Spacer(Modifier.height(10.dp))
            T(listOfNotNull(hero?.let { runCatching { it.getAuthor() }.getOrNull() }, hero?.let { LumenData.viewsOf(it) }).joinToString(" · "), 15.sp, t.textDim)
            if (cfg.heroStats) VideoStats(hero, Modifier.padding(top = 6.dp), 14.sp)
            Spacer(Modifier.height(16.dp))
            FilterBar(startPad = 0.dp, onRefresh = { s.refreshRecs() }, first = filters)
        }
        Spacer(Modifier.weight(1f))
        // The shelves: the one you're on big, its neighbours small (▲ ▼ change).
        Row(Modifier.fillMaxWidth().padding(end = 56.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            shelves.forEachIndexed { i, k ->
                if (kotlin.math.abs(i - shelfIndex) <= 3) T(k.tabLabel(), if (i == shelfIndex) 22.sp else 14.sp, if (i == shelfIndex) t.text else t.textDim.copy(alpha = 0.55f), if (i == shelfIndex) FontWeight.ExtraBold else FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            if (shelves.size > 1) T("▲ ▼ change shelf", 12.sp, t.textDim)
        }
        LazyRow(
            Modifier.fillMaxWidth().height(200.dp).then(keys), state = row,
            contentPadding = PaddingValues(end = 56.dp, top = 12.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Bottom,
        ) {
            itemsIndexed(videos, key = { i, v -> (v.videoId ?: v.playlistId ?: "") + i }) { i, v ->
                if (i >= videos.size - 6) LaunchedEffect(videos.size) { loadMore(s, shelf) }
                GrowFromLeft(i == 0) { VideoCard(v, 260.dp, CardStyle.OVERLAY, if (i == 0) Modifier.focusRequester(first) else Modifier, onFocus = { s.focused = it; at = i }) }
            }
        }
    }
}
