package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.ui.input.key.onPreviewKeyEvent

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

private enum class ChannelTab(val label: String) { LATEST("Latest"), POPULAR("Most popular"), SHORTS("Shorts"), LIVE("Live"), PLAYLISTS("Playlists"), HOME("Featured") }

/**
 * A channel, organized as YouTube does and then some:
 * - **Header**: picture, name, and stats — subscribers, how many views its recent videos average, its top video, how
 *   often it uploads and when it last did.
 * - **Tabs** (landing on one shows it): Home (the channel's own shelves), Latest, Most popular (YouTube's sorting; or the
 *   uploads by views), Shorts, Live and Playlists — only the ones the channel has.
 */
@Composable
fun ChannelPage(style: CardStyle) {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val ch = s.channel ?: return
    val id = ch.channelId ?: return
    val shelves = s.feed("ch:$id") { LumenData.channel(id) }
    val sorted = s.feed("chs:$id") { LumenData.channelSorted(id) }

    // The channel's uploads as SmartTube's own channel screen loads them: newest first, with every further page (YouTube's
    // "Latest" sorting stops after a couple of dozen). Latest uses it; the sorting is the fallback.
    val uploadsFeed = s.feed("chu:$id") { LumenData.playlist(ctx, Video().apply { channelId = id }) }
    val uploadsRow = uploadsFeed.rows.value.firstOrNull()?.takeIf { r -> r.videos.any { it.videoId != null } }
    val latestKey = if (uploadsRow != null) "chu:$id" else "chs:$id"
    val latestRow = uploadsRow ?: sorted.rows.value.firstOrNull()

    val shelfVideos = shelves.rows.value.flatMap { it.videos }
    val latest = (latestRow?.videos ?: shelves.rows.value.firstOrNull { r -> r.videos.any { !it.isShorts && it.videoId != null } }?.videos).orEmpty()
        .filter { it.videoId != null && !it.isShorts }
        // Newest first (YouTube's "Latest" already is; the shelf fallback may not be).
        .let { l -> if (l.all { LumenRecs.hasAge(it) }) l.sortedBy { LumenRecs.hoursAgo(it) } else l }
    val all = (latest + shelfVideos + sorted.rows.value.flatMap { it.videos }).distinctBy { it.videoId ?: it.playlistId ?: it.title }
    val uploads = all.filter { it.videoId != null && !it.isShorts && !it.isLive }
    val popular = sorted.rows.value.getOrNull(1)?.videos?.takeIf { it.isNotEmpty() } ?: uploads.sortedByDescending { LumenRecs.views(it) ?: 0L }
    val shorts = all.filter { it.isShorts }
    // Live now and upcoming first, finished streams after them.
    val live = all.filter { LumenData.isLiveNow(it) || it.isUpcoming } + all.filter { LumenData.endedLive(it) }
    val playlists = all.filter { it.videoId == null && it.playlistId != null }

    var info by remember(id) { mutableStateOf<LumenData.ChannelInfo?>(null) }
    val anyVideo = uploads.firstOrNull()?.videoId ?: all.firstOrNull { it.videoId != null }?.videoId
    LaunchedEffect(id, anyVideo) { if (info == null && anyVideo != null) info = LumenData.channelInfo(id, anyVideo) }

    val name = info?.name ?: ch.title ?: uploads.firstOrNull()?.let { runCatching { it.getAuthor() }.getOrNull() } ?: "Channel"
    val tabs = ChannelTab.values().filter { tab ->
        when (tab) {
            ChannelTab.HOME -> shelves.rows.value.isNotEmpty(); ChannelTab.LATEST -> latest.isNotEmpty(); ChannelTab.POPULAR -> popular.size > 3
            ChannelTab.SHORTS -> shorts.isNotEmpty(); ChannelTab.LIVE -> live.isNotEmpty(); ChannelTab.PLAYLISTS -> playlists.isNotEmpty()
        }
    }.ifEmpty { listOf(ChannelTab.HOME) }
    var tab by remember(id) { mutableStateOf(ChannelTab.LATEST) }
    var query by remember(id) { mutableStateOf("") }
    var editing by remember(id) { mutableStateOf(false) }
    val picked = if (tab in tabs) tab else tabs.first()
    // The filter searches videos: on Featured (shelves) it searches Latest — moving right through the tabs to the
    // filter passes Featured on the way.
    val shown = if (query.isNotBlank() && picked == ChannelTab.HOME && ChannelTab.LATEST in tabs) ChannelTab.LATEST else picked

    Column(Modifier.fillMaxSize()) {
        // Header: a wide picture from the channel, darkened, with the channel's picture, name and stats over it.
        Box(Modifier.fillMaxWidth().height(210.dp)) {
            uploads.firstOrNull()?.let { NetImageBest(hiResUrls(it), Modifier.fillMaxSize().cached(), size = 1280) }
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to t.background, 0.55f to t.background.copy(alpha = 0.75f), 1f to t.background.copy(alpha = 0.35f))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to t.background)))
            Row(Modifier.align(Alignment.BottomStart).padding(start = Space.page, end = Space.page, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(104.dp).clip(CircleShape).background(t.surface).border(3.dp, Color(0x55FFFFFF), CircleShape)) {
                    (info?.avatar ?: ch.cardImageUrl)?.let { NetImage(it, Modifier.fillMaxSize(), size = 300) }
                }
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    T(name, 34.sp, t.text, FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    StatChips(info?.subscribers, uploads)
                }
                Spacer(Modifier.width(16.dp))
                uploads.firstOrNull()?.let { v -> Pill("Play latest", false, icon = LumenIcons.Play) { LumenData.play(ctx, v) }; Spacer(Modifier.width(10.dp)) }
                Pill("Subscribe & more", false, icon = LumenIcons.Bell) { LumenData.menu(ctx, ch) }
            }
        }
        // Tabs, then the filter (searches the whole channel: with a filter, every page of the tab is loaded).
        val current = remember { FocusRequester() }
        Row(Modifier.padding(start = Space.page, top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // The filter is part of the tab row (◀ ▶ reach it; the row goes round).
            Row(Modifier.loopFocus(false).menuEnter(current), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { tb -> Pill(tb.label, shown == tb, if (shown == tb) Modifier.focusRequester(current) else Modifier, onFocusSelect = shown != tb) { tab = tb } }
                if (!editing) {
                    Spacer(Modifier.width(8.dp))
                    Pill(if (query.isBlank()) "Filter" else "Filter: $query", query.isNotBlank(), icon = LumenIcons.Filter) { editing = true }
                    if (query.isNotBlank()) Pill("Clear", false) { query = "" }
                }
            }
            // The text field sits outside the tab row (whose focus always goes back to the tab you're on).
            if (editing) { Spacer(Modifier.width(18.dp)); FilterField(query, onDone = { query = it; editing = false }) }
        }
        Box(Modifier.weight(1f)) {
            when {
                all.isEmpty() && (shelves.loading.value || sorted.loading.value) -> Box(Modifier.padding(start = Space.page)) { Loading() }
                all.isEmpty() -> Box(Modifier.padding(start = Space.page)) { Empty(shelves.error.value ?: "This channel has nothing to show") }
                shown == ChannelTab.HOME -> {
                    val list = rememberLazyListState()
                    LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(Space.rowGap)) {
                        shelves.rows.value.distinctBy { it.key }.forEach { r ->
                            item(key = "shelf:" + r.key) {
                                CardRow(r.title.ifBlank { "Featured" }, r.videos, 280.dp, style, startPad = Space.page, shorts = r.videos.all { it.isShorts }, showMeta = true, onFocus = { s.focused = it }, onEnd = { s.more("ch:$id", r) })
                            }
                        }
                    }
                }
                else -> {
                    val (videos, key, row) = when (shown) {
                        ChannelTab.LATEST -> Triple(latest, latestKey, latestRow)
                        ChannelTab.POPULAR -> Triple(popular, "chs:$id", sorted.rows.value.getOrNull(1))
                        ChannelTab.SHORTS -> Triple(shorts, null, null)
                        ChannelTab.LIVE -> Triple(live, null, null)
                        else -> Triple(playlists, null, null)
                    }
                    // A filter goes through all of the tab's videos: its pages keep loading until YouTube has no more.
                    val q = query.trim().lowercase()
                    val complete = key == null || row == null || row.group == null || s.hasEnded(key, row)
                    if (q.isNotEmpty() && !complete && key != null && row != null) LaunchedEffect(q, row.videos.size) { s.more(key, row) }
                    val matching = if (q.isEmpty()) videos else videos.filter { v -> channelVideoTitle(v).lowercase().contains(q) }
                    Column {
                        if (q.isNotEmpty()) T(
                            (if (complete) "${matching.size} of ${videos.size} videos match" else "Searching the whole channel… ${videos.size} videos so far, ${matching.size} match"),
                            14.sp, t.textDim, modifier = Modifier.padding(start = Space.page, bottom = 10.dp),
                        )
                        ChannelGrid(matching, style, shown == ChannelTab.SHORTS, row?.videos?.size ?: 0) { if (key != null && row != null) s.more(key, row) }
                    }
                }
            }
        }
    }
}

/** The channel's numbers, worked out from what it has uploaded. */
@Composable
private fun StatChips(subscribers: String?, uploads: List<Video>) {
    val views = uploads.mapNotNull { LumenRecs.views(it) }
    val avg = if (views.isNotEmpty()) views.average().toLong() else null
    val top = views.maxOrNull()
    val ages = uploads.map { LumenRecs.hoursAgo(it) }.filter { it < 24 * 365 * 3 }.sorted()
    val rhythm = if (ages.size >= 4) {
        val gaps = ages.zipWithNext { a, b -> b - a }.sorted()
        val median = gaps[gaps.size / 2]
        when { median < 30 -> "New video almost daily"; median < 24 * 10 -> "New video every ~${(median / 24).toInt().coerceAtLeast(1)} days"; else -> "New video every ~${(median / 168).toInt().coerceAtLeast(1)} weeks" }
    } else null
    val latest = uploads.firstOrNull()?.let { v -> LumenData.viewsOf(v)?.split(" • ")?.lastOrNull { it.contains("ago", true) || it.contains("vor ", true) } }
    val chips = listOfNotNull(
        subscribers?.let { LumenIcons.Groups to it },
        avg?.let { LumenIcons.Eye to "Ø ${LumenData.compact(it)} views" },
        top?.let { LumenIcons.Sparkle to "Top ${LumenData.compact(it)} views" },
        rhythm?.let { LumenIcons.Live to it },
    ).take(4)
    val t = LocalLumen.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { (icon, text) ->
            Row(Modifier.clip(CircleShape).background(Color(0x33FFFFFF)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, 14.dp, t.text); Spacer(Modifier.width(6.dp)); T(text, 13.sp, t.text, FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ChannelGrid(videos: List<Video>, style: CardStyle, shorts: Boolean, loaded: Int, more: () -> Unit) {
    val s = LocalState.current
    val grid = rememberLazyGridState()
    val cols = if (shorts) 6 else 4
    // Opening a channel puts focus on its newest video (once; moving along the tabs doesn't pull focus away).
    val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    var focusedOnce by androidx.compose.runtime.remember { mutableStateOf(false) }
    if (!focusedOnce && videos.isNotEmpty()) LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); if (FocusGate.auto) runCatching { first.requestFocus() }; focusedOnce = true }
    LazyVerticalGrid(
        GridCells.Fixed(cols), state = grid, modifier = Modifier.upWithinList(grid),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (videos.isEmpty()) item(span = { GridItemSpan(cols) }) {
            Empty("Nothing here")
            // An empty (filtered) list still loads on, page by page.
            LaunchedEffect(loaded) { more() }
        }
        items(videos.size, key = { i -> (videos[i].videoId ?: videos[i].playlistId ?: "") + i }) { i ->
            // Keyed on how many the channel's page has (not how many show): a page of Shorts or repeats still
            // asks for the next one, so scrolling goes all the way back to the channel's first video.
            if (i >= videos.size - 8) LaunchedEffect(videos.size, loaded) { more() }
            val v = videos[i]
            val m = if (i == 0) Modifier.focusRequester(first) else Modifier
            if (shorts || v.isShorts) ShortCard(v, 190.dp, onFocus = { s.focused = it }, modifier = m) else VideoCard(v, 260.dp, style, m, onFocus = { s.focused = it }, showMeta = true)
        }
    }
}

private fun channelVideoTitle(v: Video) = runCatching { v.getTitleFull() }.getOrNull() ?: v.title ?: ""

/** The filter's text field (the TV's keyboard); Done, Back, Up or Down finishes it. */
@Composable
private fun FilterField(value: String, onDone: (String) -> Unit) {
    val t = LocalLumen.current
    var text by remember { mutableStateOf(value) }
    val field = remember { FocusRequester() }
    fun done() = onDone(text.trim())
    androidx.compose.runtime.DisposableEffect(Unit) {
        val back: () -> Boolean = { done(); true }
        BackStack.push(back)
        onDispose { BackStack.remove(back) }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { field.requestFocus() } }
    Box(
        Modifier.width(360.dp).clip(CircleShape).background(t.accent.copy(alpha = 0.28f)).border(3.dp, t.focusBrush, CircleShape)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        if (text.isEmpty()) T("Words in the title", 15.sp, t.textDim)
        androidx.compose.foundation.text.BasicTextField(
            text, { text = it }, singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = t.text, fontSize = 15.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(t.accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { done() }, onNext = { done() }, onSearch = { done() }, onGo = { done() }),
            modifier = Modifier.fillMaxWidth().focusRequester(field).onPreviewKeyEvent { k ->
                val c = k.nativeKeyEvent.keyCode
                if (c == android.view.KeyEvent.KEYCODE_DPAD_DOWN || c == android.view.KeyEvent.KEYCODE_DPAD_UP) { if (k.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP) done(); true } else false
            },
        )
    }
}
