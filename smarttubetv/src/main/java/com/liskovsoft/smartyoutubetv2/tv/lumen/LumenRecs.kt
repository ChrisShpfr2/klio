package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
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
 * Lumen's recommendations, on top of YouTube's own. YouTube's Home stays the backbone; Lumen re-ranks it with what it
 * knows about you and adds what YouTube's TV feed leaves out:
 * - **Sources**: YouTube's Home, the new uploads of your subscriptions, and the videos YouTube calls related to the
 *   last few things you watched ("Because you watched …").
 * - **Never what you've seen**: anything in your Lumen or YouTube history is left out.
 * - **Channels you actually watch** rank higher (how often each appears in your history), **fresh** uploads rank
 *   higher (fading over about three days), **popular** ones a little higher, and a video several sources agree on
 *   higher still. Shorts are kept for the Shorts row.
 * - **Variety**: at most two videos per channel in the first twenty, never two in a row.
 */
object LumenRecs {
    private val service get() = YouTubeServiceManager.instance()

    data class Scored(val v: Video, val score: Double)

    /** Videos the last mixes put at the top; Refresh moves them down so new ones come up. */
    val shownBefore: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())
    @Volatile var lastMix: List<String> = emptyList()

    /** "For You" rows: the Lumen mix, then up to three "Because you watched" rows. */
    fun forYou(c: Context): Flow<List<Row>> = flow {
        val result = coroutineScope {
            val home = async { firstRows(LumenData.home()) }
            val subs = async { firstRows(LumenData.subscriptions()) }
            val ytHistory = async { firstRows(LumenData.history()) }
            Triple(home.await(), subs.await(), ytHistory.await())
        }
        val (home, subs, ytHistory) = result
        val local = LumenHistory.all(c)
        val seen = LumenHistory.ids(c) + ytHistory.flatMap { it.videos }.mapNotNull { it.videoId }
        val affinity = HashMap<String, Int>().apply {
            LumenHistory.channelCounts(c).forEach { (k, n) -> merge(k, n, Int::plus) }
            ytHistory.flatMap { it.videos }.forEach { merge(LumenHistory.channelKey(it), 1, Int::plus) }
        }
        // What the last few videos you watched are related to.
        val recent = (local + ytHistory.flatMap { it.videos }).distinctBy { it.videoId }.filter { !it.isShorts && !it.isLive }.take(3)
        val related = coroutineScope { recent.map { v -> async { v to relatedTo(v) } }.awaitAll() }

        val candidates = LinkedHashMap<String, MutableList<Pair<Video, Double>>>()
        fun add(v: Video, weight: Double) {
            val id = v.videoId ?: return
            if (id in seen || v.isShorts || v.isUpcoming || v.percentWatched >= 70f) return
            candidates.getOrPut(id) { mutableListOf() } += v to weight
        }
        home.flatMap { it.videos }.forEachIndexed { i, v -> add(v, 1.0 / (1 + i * 0.04)) }
        subs.flatMap { it.videos }.forEachIndexed { i, v -> if (hoursAgo(v) < 24 * 4) add(v, 0.85 / (1 + i * 0.05)) }
        related.forEach { (_, list) -> list.forEachIndexed { i, v -> add(v, 0.9 / (1 + i * 0.08)) } }

        val scored = candidates.values.map { entries ->
            val v = entries.maxByOrNull { it.second }!!.first
            var s = entries.maxOf { it.second } + 0.3 * (entries.size - 1)
            s += 0.35 * ln(1.0 + (affinity[LumenHistory.channelKey(v)] ?: 0))
            s += 0.4 * exp(-hoursAgo(v) / 72.0)
            views(v)?.let { s += 0.08 * (log10(it.toDouble().coerceAtLeast(1.0)) / 6.0) }
            if (v.isLive) s += if ((affinity[LumenHistory.channelKey(v)] ?: 0) > 0) 0.2 else -0.2
            if (v.videoId in shownBefore) s -= 0.9
            Scored(v, s)
        }.sortedByDescending { it.score }

        val rows = mutableListOf<Row>()
        val mix = diversify(scored).map { it.v }
        if (mix.isNotEmpty()) rows += Row("For You", mix, null, "lumen:mix")
        lastMix = mix.take(24).mapNotNull { it.videoId }
        val used = mix.take(20).mapNotNull { it.videoId }.toMutableSet()
        related.forEachIndexed { i, (src, list) ->
            val fresh = list.filter { it.videoId !in seen && !it.isShorts && it.videoId !in used }.take(20)
            if (fresh.size >= 4) { rows += Row("Because you watched ${src.title ?: ""}".trim(), fresh, null, "lumen:because:$i"); used += fresh.mapNotNull { it.videoId } }
        }
        emit(rows)
    }

    /** Greedy re-order: the best next video whose channel hasn't just appeared or filled its share. */
    private fun diversify(list: List<Scored>): List<Scored> {
        val out = ArrayList<Scored>(list.size)
        val pool = list.toMutableList()
        val perChannel = HashMap<String, Int>()
        while (pool.isNotEmpty()) {
            val last = out.lastOrNull()?.let { LumenHistory.channelKey(it.v) }
            val pick = pool.firstOrNull { s ->
                val k = LumenHistory.channelKey(s.v)
                k != last && (out.size >= 20 || (perChannel[k] ?: 0) < 2)
            } ?: pool.first()
            pool.remove(pick)
            out += pick
            perChannel.merge(LumenHistory.channelKey(pick.v), 1, Int::plus)
        }
        return out
    }

    /** The videos YouTube shows next to [v] (its "related" list). */
    suspend fun relatedTo(v: Video): List<Video> {
        val id = v.videoId ?: return emptyList()
        val meta = with(LumenData) { runCatching { service.mediaItemService.getMetadataObserve(id).await() }.getOrNull() } ?: return emptyList()
        return meta.suggestions.orEmpty().filter { g -> g.mediaItems?.any { it.videoId != null } == true }.take(1)
            .flatMap { g -> g.mediaItems.orEmpty().mapNotNull { runCatching { Video.from(it) }.getOrNull() } }
            .filter { it.videoId != null && it.videoId != id }
    }

    private suspend fun firstRows(f: Flow<List<Row>>): List<Row> =
        withTimeoutOrNull(9000) { runCatching { f.first { it.isNotEmpty() } }.getOrNull() } ?: emptyList()

    /** Whether the card says how old it is ("3 hours ago" / "vor 3 Stunden"). */
    fun hasAge(v: Video): Boolean = v.secondTitle?.toString()?.lowercase()?.let { t -> AGE.containsMatchIn(t) } == true
    private val AGE = Regex("\\d+\\s*(second|sekunde|minute|hour|stunde|day|tag|week|woche|month|monat|year|jahr)")

    /** Hours since upload, from the card's "3 hours ago" / "vor 3 Stunden" (a week when unknown). */
    fun hoursAgo(v: Video): Double {
        val t = v.secondTitle?.toString()?.lowercase() ?: return 168.0
        val m = Regex("(\\d+)\\s*(second|sekunde|minute|minute|hour|stunde|day|tag|week|woche|month|monat|year|jahr)").find(t) ?: return 168.0
        val n = m.groupValues[1].toDouble()
        return when (m.groupValues[2]) {
            "second", "sekunde" -> n / 3600; "minute" -> n / 60; "hour", "stunde" -> n
            "day", "tag" -> n * 24; "week", "woche" -> n * 168; "month", "monat" -> n * 720; else -> n * 8760
        }
    }

    /** View count from "1.2M views" / "1,2 Mio. Aufrufe". */
    fun views(v: Video): Long? {
        val t = v.secondTitle?.toString() ?: return null
        val m = Regex("([\\d.,]+)\\s*(K|M|B|Mio\\.?|Mrd\\.?|Tsd\\.?)?\\s*(views|Aufrufe|watching)", RegexOption.IGNORE_CASE).find(t) ?: return null
        val num = m.groupValues[1].replace(",", ".").let { s -> if (s.count { it == '.' } > 1) s.replace(".", "") else s }.toDoubleOrNull() ?: return null
        val mul = when (m.groupValues[2].lowercase().trimEnd('.')) { "k", "tsd" -> 1e3; "m", "mio" -> 1e6; "b", "mrd" -> 1e9; else -> 1.0 }
        return (num * mul).toLong()
    }
}
