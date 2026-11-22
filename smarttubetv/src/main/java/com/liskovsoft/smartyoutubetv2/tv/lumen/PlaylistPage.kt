package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/** How a playlist plays. Remembered for all playlists (Settings live in the page's "Play options"). */
enum class PlOrder(override val label: String) : FilterChoice { IN_ORDER("In order"), SHUFFLE("Shuffle"), REVERSE("Reverse") }
enum class PlStart(override val label: String) : FilterChoice { CONTINUE("Where I left off"), BEGINNING("From the start") }
enum class PlSort(override val label: String) : FilterChoice { PLAYLIST("Playlist order"), NEWEST("Newest first"), OLDEST("Oldest first"), VIEWS("Most viewed"), TITLE("Title A–Z") }
enum class PlEnd(override val label: String) : FilterChoice { STOP("Stop"), CONTINUE("Keep playing related") }

object PlaylistPrefs {
    private fun p(c: Context) = c.getSharedPreferences("lumen_playlist", Context.MODE_PRIVATE)
    var order by mutableStateOf(PlOrder.IN_ORDER)
    var start by mutableStateOf(PlStart.CONTINUE)
    var sort by mutableStateOf(PlSort.PLAYLIST)
    var end by mutableStateOf(PlEnd.STOP)
    private var loaded = false
    fun load(c: Context) {
        if (loaded) return; loaded = true
        val s = p(c)
        order = runCatching { PlOrder.valueOf(s.getString("order", null)!!) }.getOrDefault(PlOrder.IN_ORDER)
        start = runCatching { PlStart.valueOf(s.getString("start", null)!!) }.getOrDefault(PlStart.CONTINUE)
        sort = runCatching { PlSort.valueOf(s.getString("sort", null)!!) }.getOrDefault(PlSort.PLAYLIST)
        end = runCatching { PlEnd.valueOf(s.getString("end", null)!!) }.getOrDefault(PlEnd.STOP)
    }
    /** Another profile's options are in the file now: read them again next time. */
    fun reload() { loaded = false }
    fun save(c: Context) = p(c).edit().putString("order", order.name).putString("start", start.name).putString("sort", sort.name).putString("end", end.name).apply()
    /** The player's own "at the end" choice, while a playlist plays with its own; put back when you're back in Klio. */
    private var savedMode: Int? = null
    fun useMode(c: Context, mode: Int) {
        val d = com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(c)
        if (savedMode == null) savedMode = d.playbackMode
        d.setPlaybackMode(mode)
    }
    fun restoreMode(c: Context) {
        val m = savedMode ?: return
        savedMode = null
        runCatching { com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(c).setPlaybackMode(m) }
    }
    fun summary() = listOf(order.label, start.label, sort.label).joinToString(" · ")
}

/** The playlist's videos in the chosen sort. */
fun sortPlaylist(list: List<Video>, sort: PlSort): List<Video> = when (sort) {
    PlSort.PLAYLIST -> list
    PlSort.NEWEST -> list.sortedBy { if (LumenRecs.hasAge(it)) LumenRecs.hoursAgo(it) else Double.MAX_VALUE }
    PlSort.OLDEST -> list.sortedByDescending { if (LumenRecs.hasAge(it)) LumenRecs.hoursAgo(it) else -1.0 }
    PlSort.VIEWS -> list.sortedByDescending { LumenRecs.views(it) ?: 0L }
    PlSort.TITLE -> list.sortedBy { (it.title ?: "").lowercase() }
}

/**
 * Plays the playlist as chosen: the order (in order / shuffled / reversed) goes into the player's queue, so "next"
 * follows it; it starts at [from] (or where you left off); at the end it stops or keeps playing related videos.
 */
fun playPlaylist(c: Context, shown: List<Video>, from: Video?) {
    val videos = shown.filter { it.videoId != null }
    if (videos.isEmpty()) return
    val ordered = when (PlaylistPrefs.order) {
        PlOrder.IN_ORDER -> videos
        PlOrder.REVERSE -> videos.reversed()
        PlOrder.SHUFFLE -> videos.shuffled().let { l -> if (from != null) listOf(from) + l.filter { it.videoId != from.videoId } else l }
    }
    val start = from ?: if (PlaylistPrefs.start == PlStart.CONTINUE) {
        // The one you're in the middle of, else the first you haven't finished.
        ordered.firstOrNull { LumenData.progress(it) in 2f..94f } ?: ordered.firstOrNull { LumenData.progress(it) < 90f && it.videoId !in LumenHistory.seenIds } ?: ordered.first()
    } else ordered.first()
    runCatching {
        val q = com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist.instance()
        q.clear(); q.addAll(ordered); q.setCurrent(start)
        start.fromQueue = true // keep the queue (a video opened from outside it would cut it)
        // For this playlist only (put back when you return to Klio).
        PlaylistPrefs.useMode(c,
            if (PlaylistPrefs.end == PlEnd.STOP) com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_LIST
            else com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants.PLAYBACK_MODE_ALL,
        )
    }
    LumenData.play(c, start)
}

/**
 * A playlist, in Klio: its videos as a gallery, Play, and one small "Play options" button for how it plays (order,
 * where to start, sorting, what happens at the end) — so the options take no room until you want them.
 */
@Composable
fun PlaylistPage(style: CardStyle) {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val pl = s.playlist ?: return
    LaunchedEffect(Unit) { PlaylistPrefs.load(ctx) }
    val key = "pl:" + (pl.playlistId ?: pl.title)
    val f = s.feed(key) { LumenData.playlist(ctx, pl) }
    val raw = f.rows.value.flatMap { it.videos }.distinctBy { it.videoId ?: it.title }
    val videos = remember(raw, PlaylistPrefs.sort) { sortPlaylist(raw, PlaylistPrefs.sort) }
    var options by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Play takes the whole playlist (all its pages), sorted as chosen — not only what has loaded so far.
    var starting by remember { mutableStateOf(false) }
    fun play(from: Video?) {
        if (starting) return
        starting = true
        scope.launch {
            val full = f.rows.value.map { LumenData.all(it) }.flatMap { it.videos }.distinctBy { it.videoId ?: it.title }
            playPlaylist(ctx, sortPlaylist(full.ifEmpty { videos }, PlaylistPrefs.sort), from)
            starting = false
        }
    }
    val playButton = remember { FocusRequester() }
    val firstTile = remember { FocusRequester() }
    // Focus lands on Play when the list is there (the most likely next step).
    var focused by remember(key) { mutableStateOf(false) }
    if (!focused && videos.isNotEmpty()) LaunchedEffect(Unit) { kotlinx.coroutines.delay(200); runCatching { playButton.requestFocus() }; focused = true }

    val grid = rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Fixed(4), state = grid, modifier = Modifier.upWithinList(grid),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = 30.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        val full = { _: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope -> GridItemSpan(4) }
        item(span = full, key = "head") {
            Column {
                T(pl.title ?: "Playlist", 34.sp, t.text, FontWeight.Bold, maxLines = 2)
                T(listOfNotNull(runCatching { pl.getAuthor() }.getOrNull()?.takeIf { it.isNotBlank() }, if (raw.isNotEmpty()) "${raw.size} videos" else null).joinToString(" • "), 15.sp, t.textDim)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill(if (PlaylistPrefs.order == PlOrder.SHUFFLE) "Shuffle play" else "Play", true, Modifier.focusRequester(playButton), icon = LumenIcons.Play) { play(null) }
                    Pill("Play options", options, icon = LumenIcons.Settings) { options = !options }
                    if (!options) T(PlaylistPrefs.summary(), 13.sp, t.textDim, maxLines = 1)
                }
                AnimatedVisibility(options, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    DisposableEffect(Unit) {
                        val back = { options = false; true }
                        BackStack.push(back); onDispose { BackStack.remove(back) }
                    }
                    Column(
                        Modifier.padding(top = 12.dp).clip(RoundedCornerShape(22.dp)).background(t.surface.copy(alpha = 0.9f))
                            .border(1.dp, t.glassBorder, RoundedCornerShape(22.dp)).padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OptionLine("Order", PlOrder.values().toList(), PlaylistPrefs.order) { PlaylistPrefs.order = it; PlaylistPrefs.save(ctx) }
                        OptionLine("Start", PlStart.values().toList(), PlaylistPrefs.start) { PlaylistPrefs.start = it; PlaylistPrefs.save(ctx) }
                        OptionLine("Sort", PlSort.values().toList(), PlaylistPrefs.sort) { PlaylistPrefs.sort = it; PlaylistPrefs.save(ctx) }
                        OptionLine("At the end", PlEnd.values().toList(), PlaylistPrefs.end) { PlaylistPrefs.end = it; PlaylistPrefs.save(ctx) }
                        Row(Modifier.padding(start = 18.dp)) { Pill("Done", true) { options = false; runCatching { playButton.requestFocus() } } }
                    }
                }
            }
        }
        when {
            videos.isEmpty() && f.loading.value -> item(span = full) { Loading() }
            videos.isEmpty() -> item(span = full) { Empty(if (LumenData.signedIn) f.error.value ?: "This playlist is empty" else "Sign in to see this playlist") }
            else -> items(videos.size, key = { i -> (videos[i].videoId ?: "") + i }) { i ->
                val v = videos[i]
                if (i >= videos.size - 8) LaunchedEffect(videos.size) { f.rows.value.lastOrNull()?.let { s.more(key, it) } }
                // OK on a video plays the playlist from there (in the chosen order).
                VideoCard(v, 260.dp, style, if (i == 0) Modifier.focusRequester(firstTile) else Modifier, onFocus = { s.focused = it }, showMeta = true, onClick = { play(v) })
            }
        }
    }
}

@Composable
private fun <T : FilterChoice> OptionLine(title: String, choices: List<T>, current: T, pick: (T) -> Unit) {
    val t = LocalLumen.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(title, 14.sp, t.textDim, FontWeight.SemiBold, modifier = Modifier.padding(start = 18.dp).width(100.dp))
        LazyRow(contentPadding = PaddingValues(end = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(choices, key = { (it as Enum<*>).name }) { c -> Pill(c.label, c == current) { pick(c) } }
        }
    }
}
