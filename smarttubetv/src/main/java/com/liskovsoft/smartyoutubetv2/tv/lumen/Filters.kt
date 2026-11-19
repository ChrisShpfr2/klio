package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

enum class TypeFilter(val label: String) { ALL("All types"), VIDEOS("Videos only"), SHORTS("Shorts only"), LIVE("Live only") }
enum class LengthFilter(val label: String, val min: Int, val max: Int) {
    ANY("Any length", 0, Int.MAX_VALUE), SHORT("Under 4 min", 1, 239), MEDIUM("4–20 min", 240, 1200), LONG("Over 20 min", 1201, Int.MAX_VALUE)
}
enum class DateFilter(val label: String, val hours: Double) { ANY("Any time", 0.0), TODAY("Today", 24.0), WEEK("This week", 168.0), MONTH("This month", 744.0) }

/**
 * The filter bar on Home, Explore and the other pages: type, length, upload date and "not watched". It applies to
 * every row and gallery in the app at once (through [LumenConfig.keep]) and lasts until Klio closes, so it's a quick
 * way to say "only long videos from this week" without touching Settings → What's shown.
 */
object PageFilter {
    var type by mutableStateOf(TypeFilter.ALL)
    var length by mutableStateOf(LengthFilter.ANY)
    var date by mutableStateOf(DateFilter.ANY)
    var unwatched by mutableStateOf(false)

    val active get() = type != TypeFilter.ALL || length != LengthFilter.ANY || date != DateFilter.ANY || unwatched
    fun key() = listOf(type, length, date, unwatched)
    fun reset() { type = TypeFilter.ALL; length = LengthFilter.ANY; date = DateFilter.ANY; unwatched = false }

    fun apply(list: List<Video>, seconds: (Video) -> Int): List<Video> = if (!active) list else list.filter { v ->
        val typeOk = when (type) {
            TypeFilter.ALL -> true; TypeFilter.VIDEOS -> !v.isShorts && !v.isLive; TypeFilter.SHORTS -> v.isShorts; TypeFilter.LIVE -> LumenData.isLiveNow(v)
        }
        val lenOk = length == LengthFilter.ANY || (!v.isLive && seconds(v).let { it in length.min..length.max })
        val dateOk = date == DateFilter.ANY || v.isLive || (LumenRecs.hasAge(v) && LumenRecs.hoursAgo(v) <= date.hours)
        val seenOk = !unwatched || (v.percentWatched < 5f && v.videoId !in LumenHistory.seenIds)
        typeOk && lenOk && dateOk && seenOk
    }
}

private fun <T : Enum<T>> T.next(values: Array<T>): T = values[(ordinal + 1) % values.size]

/**
 * The bar itself: OK on a chip moves it to its next choice. [onRefresh] adds "Refresh" (new recommendations) first.
 */
@Composable
fun FilterBar(modifier: Modifier = Modifier, startPad: Dp = Space.page, onRefresh: (() -> Unit)? = null, first: androidx.compose.ui.focus.FocusRequester? = null) {
    val fm = if (first != null) Modifier.focusRequester(first) else Modifier
    // "Clear filters" goes away when used: focus moves to the type chip instead of getting lost.
    val typeChip = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LazyRow(modifier, contentPadding = PaddingValues(start = startPad, end = Space.page), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onRefresh != null) item(key = "refresh") { Pill("Refresh", false, fm, icon = LumenIcons.Refresh, onClick = onRefresh) }
        item(key = "type") { Pill(PageFilter.type.label, PageFilter.type != TypeFilter.ALL, (if (onRefresh == null) fm else Modifier).focusRequester(typeChip), icon = LumenIcons.Filter) { PageFilter.type = PageFilter.type.next(TypeFilter.values()) } }
        item(key = "len") { Pill(PageFilter.length.label, PageFilter.length != LengthFilter.ANY) { PageFilter.length = PageFilter.length.next(LengthFilter.values()) } }
        item(key = "date") { Pill(PageFilter.date.label, PageFilter.date != DateFilter.ANY) { PageFilter.date = PageFilter.date.next(DateFilter.values()) } }
        item(key = "seen") { Pill(if (PageFilter.unwatched) "Not watched" else "Watched too", PageFilter.unwatched) { PageFilter.unwatched = !PageFilter.unwatched } }
        if (PageFilter.active) item(key = "reset") { Pill("Clear filters", false) { runCatching { typeChip.requestFocus() }; PageFilter.reset() } }
    }
}

/** Home's Refresh: YouTube's Home and Klio's For You load again, and what you were just shown moves down the list. */
fun LumenState.refreshRecs() {
    LumenRecs.shownBefore += LumenRecs.lastMix
    // YouTube's own Home (signed out, or For You on "YouTube's only"): its first row moves down too.
    feedRows("home").firstOrNull()?.videos?.take(24)?.mapNotNull { it.videoId }?.let { LumenRecs.shownBefore += it }
    listOf("home", "lumen", "shorts", "subs").forEach { refresh(it) }
}
