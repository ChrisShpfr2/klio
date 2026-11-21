package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.animateFloat
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

interface FilterChoice { val label: String }

enum class TypeFilter(override val label: String) : FilterChoice { ALL("All"), VIDEOS("Videos"), SHORTS("Shorts"), LIVE("Live now") }
enum class LengthFilter(override val label: String, val min: Int, val max: Int) : FilterChoice {
    ANY("Any", 0, Int.MAX_VALUE), SHORT("Under 4 min", 1, 239), MEDIUM("4–20 min", 240, 1200),
    LONG("20–60 min", 1201, 3600), FEATURE("Over 1 hour", 3601, Int.MAX_VALUE),
}
/** When it came out: from [minHours] to [maxHours] ago. */
enum class DateFilter(override val label: String, val minHours: Double, val maxHours: Double) : FilterChoice {
    ANY("Any time", 0.0, Double.MAX_VALUE), DAY("Last 24 hours", 0.0, 24.0), WEEK("This week", 0.0, 168.0),
    MONTH("This month", 0.0, 744.0), YEAR("This year", 0.0, 8784.0), OLDER("Over a year ago", 8784.0, Double.MAX_VALUE),
}
enum class SortFilter(override val label: String) : FilterChoice { BEST("Recommended"), NEWEST("Newest first"), OLDEST("Oldest first"), VIEWS("Most viewed") }
enum class SeenFilter(override val label: String) : FilterChoice { ALL("Show all"), HIDE("Hide watched") }

/**
 * The filters on Home, Explore and the other pages: type, length, when it came out, order and watched. They apply to
 * every row and gallery at once (through [LumenConfig.keep]) and last until Klio closes. Everything starts on All.
 */
object PageFilter {
    var type by mutableStateOf(TypeFilter.ALL)
    var length by mutableStateOf(LengthFilter.ANY)
    var date by mutableStateOf(DateFilter.ANY)
    var sort by mutableStateOf(SortFilter.BEST)
    var seen by mutableStateOf(SeenFilter.ALL)
    /** The filter panel is open. */
    var open by mutableStateOf(false)

    val count get() = listOf(type != TypeFilter.ALL, length != LengthFilter.ANY, date != DateFilter.ANY, sort != SortFilter.BEST, seen != SeenFilter.ALL).count { it }
    val active get() = count > 0
    fun key() = listOf(type, length, date, sort, seen)
    fun reset() { type = TypeFilter.ALL; length = LengthFilter.ANY; date = DateFilter.ANY; sort = SortFilter.BEST; seen = SeenFilter.ALL }
    /** "Over 1 hour · This week" — what's on, for the collapsed button. */
    fun summary() = listOfNotNull(
        type.takeIf { it != TypeFilter.ALL }?.label, length.takeIf { it != LengthFilter.ANY }?.label,
        date.takeIf { it != DateFilter.ANY }?.label, sort.takeIf { it != SortFilter.BEST }?.label, seen.takeIf { it != SeenFilter.ALL }?.label,
    ).joinToString(" · ")

    fun apply(list: List<Video>, seconds: (Video) -> Int): List<Video> {
        if (!active) return list
        val kept = list.filter { v ->
            val typeOk = when (type) {
                TypeFilter.ALL -> true; TypeFilter.VIDEOS -> !v.isShorts && !v.isLive; TypeFilter.SHORTS -> v.isShorts; TypeFilter.LIVE -> LumenData.isLiveNow(v)
            }
            val lenOk = length == LengthFilter.ANY || (!v.isLive && seconds(v).let { it in length.min..length.max })
            val dateOk = date == DateFilter.ANY || (LumenData.isLiveNow(v) && date != DateFilter.OLDER) ||
                (LumenRecs.hasAge(v) && LumenRecs.hoursAgo(v).let { it >= date.minHours && it <= date.maxHours })
            val seenOk = seen == SeenFilter.ALL || (v.percentWatched < 5f && v.videoId !in LumenHistory.seenIds)
            typeOk && lenOk && dateOk && seenOk
        }
        return when (sort) {
            SortFilter.BEST -> kept
            // Unknown ages go last either way.
            SortFilter.NEWEST -> kept.sortedBy { if (LumenRecs.hasAge(it)) LumenRecs.hoursAgo(it) else Double.MAX_VALUE }
            SortFilter.OLDEST -> kept.sortedByDescending { if (LumenRecs.hasAge(it)) LumenRecs.hoursAgo(it) else -1.0 }
            SortFilter.VIEWS -> kept.sortedByDescending { LumenRecs.views(it) ?: 0L }
        }
    }
}

/**
 * Refresh and one "Filters" button (with how many are on, and Clear). OK on Filters opens [FilterPanel].
 * [onRefresh] adds Refresh (new recommendations) first.
 */
@Composable
fun FilterButtons(onRefresh: (() -> Unit)? = null, first: FocusRequester? = null) {
    val t = LocalLumen.current
    val fm = if (first != null) Modifier.focusRequester(first) else Modifier
    // "Clear" goes away when used: focus moves to Filters instead of getting lost.
    val filtersButton = remember { FocusRequester() }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onRefresh != null) RefreshPill(fm, onRefresh)
        Pill(if (PageFilter.active) "Filters · ${PageFilter.count}" else "Filters", PageFilter.active || PageFilter.open,
            (if (onRefresh == null) fm else Modifier).focusRequester(filtersButton), icon = LumenIcons.Filter) { PageFilter.open = !PageFilter.open }
        if (PageFilter.active && !PageFilter.open) {
            Pill("Clear", false) { runCatching { filtersButton.requestFocus() }; PageFilter.reset() }
            T(PageFilter.summary(), 13.sp, t.textDim, maxLines = 1)
        }
    }
}

/**
 * Refresh, showing that it works: the arrow turns while the new videos load ("Refreshing…"), then "Updated" for a
 * moment. It turns for at least a little while, so a fast reload is still seen.
 */
@Composable
fun RefreshPill(modifier: Modifier = Modifier, onRefresh: () -> Unit) {
    val st = LocalState.current
    var phase by remember { mutableStateOf(0) } // 0 ready, 1 refreshing, 2 updated
    LaunchedEffect(phase) {
        if (phase == 1) {
            kotlinx.coroutines.delay(700)
            kotlinx.coroutines.withTimeoutOrNull(20_000) { androidx.compose.runtime.snapshotFlow { st.isRefreshing() }.first { !it } }
            phase = 2
        } else if (phase == 2) { kotlinx.coroutines.delay(1800); phase = 0 }
    }
    val turn = if (phase == 1) {
        val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "refresh")
        val a by spin.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.LinearEasing)), label = "turn")
        a
    } else 0f
    Pill(
        when (phase) { 1 -> "Refreshing…"; 2 -> "Updated"; else -> "Refresh" }, phase == 2, modifier,
        icon = if (phase == 2) LumenIcons.Check else LumenIcons.Refresh, iconTurn = turn,
    ) { if (phase != 1) { phase = 1; onRefresh() } }
}

/** The open filter panel: a row of choices per filter (OK picks one), then Done / Reset. Back closes it. */
@Composable
fun FilterPanel(modifier: Modifier = Modifier, startPad: Dp = Space.page) {
    val t = LocalLumen.current
    AnimatedVisibility(PageFilter.open, modifier, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
        DisposableEffect(Unit) {
            val back = { PageFilter.open = false; true }
            BackStack.push(back)
            onDispose { BackStack.remove(back) }
        }
        Column(
            Modifier.padding(start = startPad, end = Space.page, top = 10.dp, bottom = 6.dp).clip(RoundedCornerShape(22.dp))
                .background(t.surface.copy(alpha = 0.9f)).border(1.dp, t.glassBorder, RoundedCornerShape(22.dp)).padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ChoiceLine("Type", TypeFilter.values().toList(), PageFilter.type, first) { PageFilter.type = it }
            ChoiceLine("Length", LengthFilter.values().toList(), PageFilter.length) { PageFilter.length = it }
            ChoiceLine("Released", DateFilter.values().toList(), PageFilter.date) { PageFilter.date = it }
            ChoiceLine("Order", SortFilter.values().toList(), PageFilter.sort) { PageFilter.sort = it }
            ChoiceLine("Watched", SeenFilter.values().toList(), PageFilter.seen) { PageFilter.seen = it }
            Row(Modifier.padding(start = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Done", true) { PageFilter.open = false }
                if (PageFilter.active) Pill("Reset all", false) { PageFilter.reset() }
            }
        }
    }
}

@Composable
private fun <T : FilterChoice> ChoiceLine(title: String, choices: List<T>, current: T, first: FocusRequester? = null, pick: (T) -> Unit) {
    val t = LocalLumen.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(title, 14.sp, t.textDim, FontWeight.SemiBold, modifier = Modifier.padding(start = 18.dp).width(86.dp))
        LazyRow(contentPadding = PaddingValues(end = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(choices, key = { (it as Enum<*>).name }) { c ->
                Pill(c.label, c == current, if (c == current && first != null) Modifier.focusRequester(first) else Modifier) { pick(c) }
            }
        }
    }
}

/** Refresh + Filters, and the panel under them when open (Home, Explore, Subscriptions in every design). */
@Composable
fun FilterBar(modifier: Modifier = Modifier, startPad: Dp = Space.page, onRefresh: (() -> Unit)? = null, first: FocusRequester? = null) {
    Column(modifier) {
        Row(Modifier.padding(start = startPad, end = Space.page)) { FilterButtons(onRefresh, first) }
        FilterPanel(startPad = startPad)
    }
}

/** Home's Refresh: YouTube's Home and Klio's For You load again, and what you were just shown moves down the list. */
fun LumenState.refreshRecs() {
    // YouTube's own recommendations: just load them again (YouTube sends new ones). Klio's mix also moves down what
    // it showed last time.
    if (config.recs == RecsMode.YOUTUBE) { refreshFeeds("home", "shorts", "subs"); return }
    LumenRecs.shownBefore += LumenRecs.lastMix
    // YouTube's own Home (signed out, or For You on "YouTube's only"): its first row moves down too.
    feedRows("home").firstOrNull()?.videos?.take(24)?.mapNotNull { it.videoId }?.let { LumenRecs.shownBefore += it }
    refreshFeeds("home", "lumen", "shorts", "subs")
}
