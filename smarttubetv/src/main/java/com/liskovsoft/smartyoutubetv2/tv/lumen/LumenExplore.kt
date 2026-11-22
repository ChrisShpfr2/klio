package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10

/**
 * Klio's Explore. YouTube's TV category feeds are thin and stale, and a plain search ("travel vlog") returns the
 * all-time most-watched videos — years old, and often ones you've seen. So each category is built from several
 * sources and ranked:
 * - **Sources**: YouTube's own category feed where it has one, plus two searches made for the category — one for what
 *   was uploaded *recently* (this week / this month), one for the *most-viewed this month*.
 * - **Ranking**: momentum (views per hour since upload), freshness (fading over about four days), a bonus when two
 *   sources agree, and a small one for channels you watch.
 * - **Never** what you've watched (Klio's and YouTube's history), no Shorts in the main list (they get their own), no
 *   upcoming premieres, and at most two videos per channel in the first twenty-four.
 * - **New for you** (Discover): what YouTube calls related to your recent videos, from channels you've **never**
 *   watched — the part of Explore that's actually about discovering.
 */
object LumenExplore {
    @Volatile private var app: Context? = null
    fun init(c: Context) { app = c.applicationContext }

    private class Recipe(val feed: (() -> Flow<List<Row>>)?, val queries: List<String>, val recent: Int)

    private const val WEEK = SearchOptions.UPLOAD_DATE_THIS_WEEK or SearchOptions.TYPE_VIDEO
    private const val MONTH = SearchOptions.UPLOAD_DATE_THIS_MONTH or SearchOptions.TYPE_VIDEO
    private const val TOP_MONTH = SearchOptions.UPLOAD_DATE_THIS_MONTH or SearchOptions.TYPE_VIDEO or SearchOptions.SORT_BY_VIEW_COUNT

    private fun recipe(h: Hub): Recipe? = when (h) {
        Hub.MUSIC -> Recipe({ LumenData.music() }, listOf("official music video", "new song"), WEEK)
        Hub.GAMING -> Recipe({ LumenData.gaming() }, listOf("gameplay", "gaming news"), WEEK)
        Hub.NEWS -> Recipe({ LumenData.news() }, listOf("news today", "breaking news"), SearchOptions.UPLOAD_DATE_TODAY or SearchOptions.TYPE_VIDEO)
        Hub.SPORTS -> Recipe({ LumenData.sports() }, listOf("highlights", "match highlights"), WEEK)
        Hub.LEARNING -> Recipe(null, listOf("explained", "documentary"), MONTH)
        Hub.PODCASTS -> Recipe(null, listOf("podcast full episode", "podcast interview"), WEEK)
        Hub.TECH -> Recipe(null, listOf("tech review", "unboxing"), WEEK)
        Hub.SCIENCE -> Recipe(null, listOf("science explained", "space documentary"), MONTH)
        Hub.COMEDY -> Recipe(null, listOf("stand up comedy", "comedy sketch"), MONTH)
        Hub.TRAILERS -> Recipe(null, listOf("official trailer", "teaser trailer"), WEEK)
        Hub.FITNESS -> Recipe(null, listOf("full body workout", "home workout"), MONTH)
        Hub.COOKING -> Recipe(null, listOf("recipe", "cooking at home"), MONTH)
        Hub.TRAVEL -> Recipe(null, listOf("travel vlog", "4k walking tour"), MONTH)
        Hub.BEAUTY -> Recipe(null, listOf("makeup tutorial", "skincare routine"), MONTH)
        else -> null // Trending, Live, Kids keep their own feeds; Relax / Sleep / Focus are evergreen searches.
    }

    /** Whether Explore ranks this category itself. */
    fun handles(h: Hub) = recipe(h) != null

    /** A category: the ranked list first ("Best of this week"), then a Shorts row, then the raw rows to keep loading. */
    fun hub(h: Hub): Flow<List<Row>> = flow {
        val r = recipe(h) ?: return@flow
        loadYtSeen()
        val sources: List<() -> Flow<List<Row>>> = listOfNotNull(r.feed) +
            r.queries.mapIndexed { i, q -> { LumenData.search(q, if (i == 0) r.recent else TOP_MONTH) } }
        val got = coroutineScope { sources.map { src -> async { first(src()) } } }
        val parts = ArrayList<List<Row>>()
        // Show something as soon as the first source answers, then rank again as the others arrive.
        for (d in got) {
            parts += d.await()
            val rows = build(h, parts)
            if (rows.isNotEmpty()) emit(rows)
        }
        if (parts.all { it.isEmpty() }) emit(emptyList())
    }

    /** Settings → Home → For You on "YouTube's own": Explore keeps YouTube's order too (nothing re-ranked or hidden). */
    private fun youtubeOrder(): Boolean =
        app?.getSharedPreferences("lumen_config", Context.MODE_PRIVATE)?.getString("recs_v2", "YOUTUBE") != "LUMEN"

    private fun build(h: Hub, parts: List<List<Row>>): List<Row> {
        if (youtubeOrder()) {
            // YouTube's own order: its category feed first, then its searches, taking turns; no repeats.
            val lists = parts.map { rows -> rows.flatMap { it.videos }.filter { !it.isShorts } }
            val merged = interleave(lists.map { it to 4 })
            val shorts = parts.flatten().flatMap { it.videos }.filter { it.isShorts }.distinctBy { it.videoId }
            return listOfNotNull(
                merged.takeIf { it.isNotEmpty() }?.let { Row(h.label, it, null, "explore:${h.name}:yt") },
                shorts.takeIf { it.size >= 4 }?.let { Row("${h.label} Shorts", it, null, "explore:${h.name}:shorts") },
            ) + parts.flatten().filter { it.group != null }.map { it.copy(key = "explore:${h.name}:raw:" + it.key) }
        }
        val seen = seenIds()
        val affinity = affinity()
        val entries = LinkedHashMap<String, Pair<Video, Int>>()
        parts.forEach { rows -> rows.flatMap { it.videos }.distinctBy { it.videoId }.forEach { v ->
            val id = v.videoId ?: return@forEach
            entries[id] = (entries[id]?.first ?: v) to ((entries[id]?.second ?: 0) + 1)
        } }
        val usable = entries.values.filter { (v, _) -> v.videoId !in seen && !v.isUpcoming && v.percentWatched < 50f }
        val ranked = usable.filter { !it.first.isShorts }.map { (v, n) -> v to score(v, n, affinity) }.sortedByDescending { it.second }.map { it.first }
        val rows = mutableListOf<Row>()
        if (ranked.isNotEmpty()) rows += Row("Best of ${h.label} right now", spread(ranked), null, "explore:${h.name}:top")
        val shorts = usable.map { it.first }.filter { it.isShorts }
        if (shorts.size >= 4) rows += Row("${h.label} Shorts", shorts, null, "explore:${h.name}:shorts")
        // The raw source rows last (left out of galleries by de-duplication): they carry YouTube's "load more".
        parts.flatten().filter { it.group != null }.forEach { raw -> rows += raw.copy(videos = raw.videos.filter { it.videoId !in seen && !it.isShorts }, key = "explore:${h.name}:raw:" + raw.key) }
        return rows.filter { it.videos.isNotEmpty() }
    }

    private fun score(v: Video, sources: Int, affinity: Map<String, Int>): Double {
        val hours = if (LumenRecs.hasAge(v)) LumenRecs.hoursAgo(v) else 24.0 * 45
        val views = LumenRecs.views(v)?.toDouble() ?: 0.0
        var s = 0.55 * log10(1.0 + views / (hours + 3.0))          // momentum: views per hour
        s += 0.6 * exp(-hours / 96.0)                               // fresh
        s += 0.15 * log10(1.0 + views) / 6.0                        // a little for sheer popularity
        s += 0.35 * (sources - 1)                                   // sources agree
        s += 0.2 * ln(1.0 + (affinity[LumenHistory.channelKey(v)] ?: 0))
        if (v.isLive) s += 0.1
        return s
    }

    /** At most two per channel in the first 24, never the same channel twice in a row. */
    private fun spread(list: List<Video>): List<Video> {
        val out = ArrayList<Video>(list.size)
        val pool = list.toMutableList()
        val per = HashMap<String, Int>()
        while (pool.isNotEmpty()) {
            val last = out.lastOrNull()?.let { LumenHistory.channelKey(it) }
            val pick = pool.firstOrNull { v -> val k = LumenHistory.channelKey(v); k != last && (out.size >= 24 || (per[k] ?: 0) < 2) } ?: pool.first()
            pool.remove(pick); out += pick; per.merge(LumenHistory.channelKey(pick), 1, Int::plus)
        }
        return out
    }

    /** "New for you": related to what you watched lately, only from channels you've never watched. */
    fun newForYou(): Flow<List<Row>> = flow {
        val c = app ?: return@flow emit(emptyList())
        val yt = if (LumenData.signedIn) first(LumenData.history()).flatMap { it.videos } else emptyList()
        ytSeen = yt.mapNotNull { it.videoId }.toSet(); ytSeenAt = System.currentTimeMillis()
        val recent = (LumenHistory.all(c) + yt).distinctBy { it.videoId }.filter { !it.isShorts && !it.isLive }.take(6)
        if (recent.isEmpty()) return@flow emit(emptyList())
        val related = coroutineScope { recent.map { v -> async { withTimeoutOrNull(8000) { LumenRecs.relatedTo(v) }.orEmpty() } }.awaitAll() }
        val seen = seenIds()
        val known = affinity().keys + recent.map { LumenHistory.channelKey(it) }
        val count = HashMap<String, Int>()
        related.flatten().forEach { v -> v.videoId?.let { count.merge(it, 1, Int::plus) } }
        val fresh = related.flatten().distinctBy { it.videoId }
            .filter { it.videoId !in seen && !it.isShorts && !it.isUpcoming && LumenHistory.channelKey(it) !in known }
            .sortedByDescending { score(it, count[it.videoId] ?: 1, emptyMap()) }
        // One per channel: it's about finding new channels.
        val one = fresh.distinctBy { LumenHistory.channelKey(it) }
        emit(if (one.isNotEmpty()) listOf(Row("New to you", one, null, "explore:new")) else emptyList())
    }

    /**
     * Explore as one feed: YouTube's trending and the main categories (each as YouTube orders it), taking turns, so
     * the first screen already spans everything. Shows as soon as the first source answers.
     */
    fun exploreMix(): Flow<List<Row>> = flow {
        val hubs = listOf(Hub.TRENDING, Hub.GAMING, Hub.NEWS, Hub.SPORTS, Hub.LEARNING, Hub.TECH, Hub.PODCASTS, Hub.SCIENCE, Hub.COMEDY, Hub.TRAILERS)
        val got = coroutineScope { hubs.map { h -> async { first(LumenData.hub(h)) } } }
        val parts = arrayOfNulls<List<Video>>(hubs.size)
        for ((i, d) in got.withIndex()) {
            parts[i] = d.await().flatMap { it.videos }.filter { !it.isShorts && !it.isUpcoming }
            val mixed = interleave(parts.filterNotNull().map { it to 2 })
            if (mixed.isNotEmpty()) emit(listOf(Row("Explore", mixed, null, "explore:mix")))
        }
        if (parts.all { it.isNullOrEmpty() }) emit(emptyList())
    }

    @Volatile private var ytSeen: Set<String> = emptySet()
    @Volatile private var ytSeenAt = 0L
    /** Another profile: forget the last one's watch history. */
    fun reset() { ytSeen = emptySet(); ytSeenAt = 0L }
    /** YouTube's watch history (kept ten minutes), so Explore leaves out what you watched on other devices too. */
    private suspend fun loadYtSeen() {
        if (System.currentTimeMillis() - ytSeenAt < 10 * 60_000) return
        ytSeenAt = System.currentTimeMillis()
        if (LumenData.signedIn) ytSeen = first(LumenData.history()).flatMap { it.videos }.mapNotNull { it.videoId }.toSet()
    }
    private fun seenIds(): Set<String> = (app?.let { LumenHistory.ids(it) } ?: LumenHistory.seenIds) + ytSeen
    private fun affinity(): Map<String, Int> = app?.let { LumenHistory.channelCounts(it) } ?: emptyMap()

    private suspend fun first(f: Flow<List<Row>>): List<Row> =
        withTimeoutOrNull(9000) { runCatching { f.first { it.isNotEmpty() } }.getOrNull() } ?: emptyList()
}
