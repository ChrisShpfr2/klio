package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.VideoActionPresenter
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.menu.VideoMenuPresenter
import com.liskovsoft.smartyoutubetv2.common.misc.AppDataSourceManager
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withPermit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A row: its title and videos, and what loads more of it. */
data class Row(val title: String, val videos: List<Video>, val group: MediaGroup? = null, val key: String = title)

/** The category tiles of the Explore hub, and how each one is filled. */
enum class Hub(val label: String, val query: String?) {
    MUSIC("Music", null), GAMING("Gaming", null), LIVE("Live", null), NEWS("News", null), SPORTS("Sports", null),
    FITNESS("Fitness", "home workout"), BEAUTY("Beauty", "makeup tutorial"), TRAVEL("Travel", "travel vlog 4k"),
    COOKING("Cooking", "easy recipes"), TRENDING("Trending", null), RELAX("Relax", "lofi beats to relax"),
    SLEEP("Sleep", "sleep music 8 hours"), FOCUS("Focus", "deep focus music"), KIDS("Kids", null),
    LEARNING("Learning", "explained documentary"), PODCASTS("Podcasts", "podcast full episode"), TECH("Tech", "tech review"),
    COMEDY("Comedy", "stand up comedy"), TRAILERS("Trailers", "official trailer"), SCIENCE("Science", "science documentary"),
    /** YouTube-style "New to you": related to what you watch, from channels you haven't watched. */
    NEW_TO_YOU("New to you", null),
    /** A mix of what's trending and the main categories, in YouTube's order. */
    EXPLORE("Explore", null),
}

/**
 * Lumen's view of SmartTube's YouTube service (MediaServiceCore): every feed as a flow of rows, and the actions
 * (play, open, menu, sign in) handed to SmartTube's own presenters, so all of SmartTube's features stay behind them.
 */
object LumenData {
    private val service get() = YouTubeServiceManager.instance()
    private val content get() = service.contentService

    private fun toRow(g: MediaGroup?): Row? {
        if (g == null) return null
        val videos = runCatching { VideoGroup.from(g).videos.orEmpty() }.getOrDefault(emptyList()).filter { it != null && !it.isEmpty }
        if (videos.isEmpty()) return null
        return Row(g.title ?: "", videos, g, (g.title ?: "") + g.type)
    }

    /** Rows as they arrive (a feed with many shelves fills in as it loads). */
    private fun rows(source: () -> Observable<List<MediaGroup>>): Flow<List<Row>> = callbackFlow {
        val all = mutableListOf<Row>()
        val d = source().subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe(
            { groups -> groups.mapNotNull(::toRow).forEach { r -> if (all.none { it.key == r.key }) all += r.copy(videos = r.videos.distinctBy { it.videoId ?: it.channelId ?: it.playlistId ?: it.title }) }; trySend(all.toList()) },
            { e -> close(e) },
            { close() },
        )
        awaitClose { d.dispose() }
    }

    private fun group(source: () -> Observable<MediaGroup>): Flow<List<Row>> = rows { source().map { listOf(it) } }

    suspend fun <T> Observable<T>.await(): T = suspendCancellableCoroutine { c ->
        val d = subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).firstElement()
            .subscribe({ c.resume(it) }, { c.resumeWithException(it) }, { c.resumeWithException(NoSuchElementException("empty")) })
        c.invokeOnCancellation { d.dispose() }
    }

    /** Home; signed out (or when YouTube sends nothing) it falls back to Trending, then Music, so it's never empty. */
    fun home(): Flow<List<Row>> = kotlinx.coroutines.flow.flow {
        var got = false
        runCatching { rows { content.homeObserve }.collect { if (it.isNotEmpty()) { got = true; emit(it) } } }
        if (!got) runCatching { rows { content.trendingObserve }.collect { if (it.isNotEmpty()) { got = true; emit(it) } } }
        if (!got) runCatching { rows { content.musicObserve }.collect { if (it.isNotEmpty()) { got = true; emit(it) } } }
        if (!got) emit(emptyList())
    }
    /**
     * Trending. YouTube retired its Trending feed (2025), so when it comes back empty this is the week's most-viewed
     * videos from search instead.
     */
    fun trending(): Flow<List<Row>> = kotlinx.coroutines.flow.flow {
        val yt = kotlinx.coroutines.withTimeoutOrNull(7000) { runCatching { rows { content.trendingObserve }.first { it.isNotEmpty() } }.getOrNull() }
        if (yt != null) { emit(yt); return@flow }
        // YouTube's own category feeds, merged: the most-viewed recent videos (no Shorts).
        val parts = kotlinx.coroutines.coroutineScope {
            listOf<() -> Flow<List<Row>>>({ music() }, { gaming() }, { news() }, { sports() }).map { f ->
                async { kotlinx.coroutines.withTimeoutOrNull(8000) { runCatching { f().first { it.isNotEmpty() } }.getOrNull() }.orEmpty() }
            }.map { it.await() }
        }
        val videos = parts.flatten().flatMap { it.videos }.filter { !it.isShorts && !it.isUpcoming && it.videoId != null }
            .distinctBy { it.videoId }
            // Trending = recent and fast-growing: dated in the last two weeks, ranked by views per hour.
            .filter { v -> LumenRecs.hasAge(v) && LumenRecs.hoursAgo(v) < 24 * 14 }
            .sortedByDescending { v -> (LumenRecs.views(v) ?: 0L) / (LumenRecs.hoursAgo(v) + 6.0) }
        emit(if (videos.isEmpty()) emptyList() else listOf(Row("Trending", videos, null, "trending:merged")))
    }
    fun music() = rows { content.musicObserve }
    fun gaming() = rows { content.gamingObserve }
    fun news() = rows { content.newsObserve }
    fun sports() = rows { content.sportsObserve }
    /** Live: YouTube's live rows with only what's streaming now, then one "Ended recently" row for finished streams. */
    fun live(): Flow<List<Row>> = kotlinx.coroutines.flow.flow {
        rows { content.liveObserve }.collect { rs ->
            val now = rs.map { r -> r.copy(videos = r.videos.filter { isLiveNow(it) }) }.filter { it.videos.isNotEmpty() }
            val ended = rs.flatMap { it.videos }.filter { endedLive(it) }.distinctBy { it.videoId }
            emit(now + if (ended.isNotEmpty()) listOf(Row("Ended recently", ended, null, "live:ended")) else emptyList())
        }
    }

    /** Streaming right now (not a premiere waiting to start, not a finished stream). */
    fun isLiveNow(v: Video): Boolean = v.isLive && !v.isUpcoming && !v.isLiveEnd && !endedText(v) && !hasLength(v)
    /** A stream that has finished ("Streamed 2 hours ago" / "Live-Stream vor 2 Std."). */
    fun endedLive(v: Video): Boolean = !v.isUpcoming && (v.isLiveEnd || endedText(v) || (v.isLive && hasLength(v)))
    /** A running stream has no length; one with a length ("19:21:49") has finished and is a recording now. */
    private fun hasLength(v: Video): Boolean = v.badge?.trim()?.matches(Regex("\\d{1,3}(:\\d{2}){1,2}")) == true
    private fun endedText(v: Video): Boolean = v.secondTitle?.toString()?.let { t -> ENDED.containsMatchIn(t) } == true
    private val ENDED = Regex("streamed|was live|gestreamt|live übertragen|stream beendet|livestream vor|live-stream vor", RegexOption.IGNORE_CASE)
    fun kids() = rows { content.kidsHomeObserve }
    fun playlists() = rows { content.playlistRowsObserve }
    fun subscriptions() = group { content.subscriptionsObserve }
    fun history() = group { content.historyObserve }.onEach { learnProgress(it) }
    fun shorts() = group { content.shortsObserve }
    fun recommended() = group { content.recommendedObserve }
    fun channels() = group { content.subscribedChannelsByNewContentObserve }
    fun myVideos() = group { content.myVideosObserve }
    fun search(q: String) = rows { content.getSearchObserve(q) }

    /** Search with YouTube's filters (SearchOptions: type, upload date, sort, live…); 0 = YouTube's default. */
    fun search(q: String, options: Int) = if (options == 0) search(q) else rows { content.getSearchObserve(q, options) }

    /** A playlist's videos (as SmartTube loads them for its own playlist screen; "more" continues it). */
    fun playlist(c: Context, v: Video): Flow<List<Row>> = group {
        com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelUploadsPresenter.instance(c).obtainUploadsObservable(v)
    }

    /** A channel's shelves as YouTube shows them (Videos, Shorts, Live, Playlists, featured…). */
    fun channel(id: String) = rows { content.getChannelObserve(id) }

    /** A channel's uploads sorted by YouTube: Latest, Popular, Oldest. */
    fun channelSorted(id: String) = rows { content.getChannelSortingOptionsObserve(id) }

    /** Lumen's improved For You (see [LumenRecs]). */
    fun lumenForYou(c: Context) = LumenRecs.forYou(c)

    /** A channel's numbers from one of its videos: subscribers and its picture. */
    data class ChannelInfo(val subscribers: String?, val avatar: String?, val name: String?)
    private val channelInfos = java.util.concurrent.ConcurrentHashMap<String, ChannelInfo>()
    suspend fun channelInfo(channelId: String, anyVideoId: String?): ChannelInfo? {
        channelInfos[channelId]?.let { return it }
        val id = anyVideoId ?: return null
        val m = runCatching { service.mediaItemService.getMetadataObserve(id).await() }.getOrNull() ?: return null
        return ChannelInfo(m.subscriberCount?.takeIf { it.isNotBlank() }, m.authorImageUrl, m.author).also { channelInfos[channelId] = it }
    }

    /** A category: Explore ranks most of them itself ([LumenExplore]); Live, Kids and Trending have their own feeds. */
    fun hub(h: Hub): Flow<List<Row>> = when {
        LumenExplore.handles(h) -> LumenExplore.hub(h)
        h == Hub.LIVE -> live(); h == Hub.TRENDING -> trending(); h == Hub.KIDS -> kids()
        h == Hub.NEW_TO_YOU -> LumenExplore.newForYou(); h == Hub.EXPLORE -> LumenExplore.exploreMix()
        else -> search(h.query ?: h.label)
    }

    suspend fun more(row: Row): Row? {
        val g = row.group ?: return null
        val next = runCatching { content.continueGroupObserve(g).await() }.getOrNull() ?: return null
        val extra = toRow(next) ?: return null
        return row.copy(videos = (row.videos + extra.videos).distinctBy { it.videoId ?: it.channelId ?: it.title }, group = next)
    }

    suspend fun suggestions(q: String): List<String> = if (q.isBlank()) emptyList() else runCatching { content.getSearchTagsObserve(q).await() }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- Views, likes, dislikes

    /** A video's numbers: views (YouTube's), likes and dislikes (Return YouTube Dislike, as SmartTube shows them). */
    data class Stats(val views: String?, val likes: String?, val dislikes: String?)
    private val stats = java.util.concurrent.ConcurrentHashMap<String, Stats>()

    fun cachedStats(id: String?): Stats? = id?.let { stats[it] ?: quick[it] }

    private val quick = java.util.concurrent.ConcurrentHashMap<String, Stats>()
    private val gate = kotlinx.coroutines.sync.Semaphore(4)

    /** For thumbnails: one Return YouTube Dislike call (views, likes, dislikes), four at a time, kept. */
    suspend fun quickStats(v: Video): Stats? {
        val id = v.videoId ?: return null
        stats[id]?.let { return it }
        quick[id]?.let { return it }
        return gate.withPermit {
            quick[id] ?: run {
                val ryd = runCatching { service.mediaItemService.getDislikeDataObserve(id).await() }.getOrNull()
                val r = Stats(
                    ryd?.viewCount?.takeIf { it > 0 }?.let { compact(it) } ?: viewsOf(v)?.substringBefore(" "),
                    ryd?.likeCount?.takeIf { it.isNotBlank() }, ryd?.dislikeCount?.takeIf { it.isNotBlank() },
                )
                quick[id] = r
                r
            }
        }
    }

    suspend fun stats(v: Video): Stats? {
        val id = v.videoId ?: return null
        stats[id]?.let { return it }
        val items = service.mediaItemService
        val meta = runCatching { items.getMetadataObserve(id).await() }.getOrNull()
        val ryd = runCatching { items.getDislikeDataObserve(id).await() }.getOrNull()
        val views = meta?.viewCount?.takeIf { it.isNotBlank() }
            ?: ryd?.viewCount?.takeIf { it > 0 }?.let { compact(it) + " views" }
            ?: viewsOf(v)
        val result = Stats(views, ryd?.likeCount?.takeIf { it.isNotBlank() } ?: meta?.likeCount, ryd?.dislikeCount?.takeIf { it.isNotBlank() } ?: meta?.dislikeCount)
        stats[id] = result
        return result
    }

    fun compact(n: Long): String = when {
        n >= 1_000_000_000 -> String.format("%.1fB", n / 1e9).replace(".0B", "B")
        n >= 1_000_000 -> String.format("%.1fM", n / 1e6).replace(".0M", "M")
        n >= 1_000 -> String.format("%.1fK", n / 1e3).replace(".0K", "K")
        else -> n.toString()
    }

    @Volatile private var app: Context? = null
    fun init(c: Context) { app = c.applicationContext }

    /**
     * How much of a video you've watched (0–100): YouTube's mark from the feed, or what the player saved on this TV —
     * whichever is further (YouTube's mark comes late, and only when history is on).
     */
    fun progress(v: Video): Float {
        val yt = maxOf(v.percentWatched.coerceAtLeast(0f), v.videoId?.let { ytWatched[it] } ?: 0f)
        val c = app ?: return yt
        val st = v.videoId?.let { runCatching { com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService.instance(c).getByVideoId(it) }.getOrNull() }
        val local = if (st != null && st.durationMs > 0) (st.positionMs * 100f / st.durationMs).coerceIn(0f, 100f) else 0f
        return maxOf(yt, local)
    }

    /**
     * How far you got in each video on YouTube itself (phone, computer, other TVs), from your YouTube watch history —
     * feeds like Home don't carry it, so every card looks it up here.
     */
    private val ytWatched = java.util.concurrent.ConcurrentHashMap<String, Float>()
    /** Bumps when [ytWatched] learned something (cards redraw their progress). */
    val progressTick = androidx.compose.runtime.mutableIntStateOf(0)
    @Volatile private var ytLoadedAt = 0L

    private fun learnProgress(rows: List<Row>) {
        var n = 0
        rows.flatMap { it.videos }.forEach { v ->
            val id = v.videoId ?: return@forEach
            if (v.percentWatched > 0f && v.percentWatched > (ytWatched[id] ?: 0f)) { ytWatched[id] = v.percentWatched; n++ }
        }
        if (n > 0) progressTick.intValue++
    }

    /** Reads the first pages of your YouTube history (at most every two minutes). */
    suspend fun loadYtProgress(force: Boolean = false) {
        if (!signedIn || (!force && System.currentTimeMillis() - ytLoadedAt < 120_000)) return
        ytLoadedAt = System.currentTimeMillis()
        val first = kotlinx.coroutines.withTimeoutOrNull(15_000) { runCatching { history().first { it.isNotEmpty() } }.getOrNull() } ?: return
        learnProgress(first.map { all(it, 200) })
    }

    /** Before playing: YouTube's position (from another device) when it's further along than the card knew. */
    fun withYtPosition(v: Video): Video {
        val yt = v.videoId?.let { ytWatched[it] } ?: return v
        if (yt > v.percentWatched && yt < 98f) v.percentWatched = yt
        return v
    }

    /** Loads a row to its end (up to [max] videos), page by page. */
    suspend fun all(row: Row, max: Int = 300): Row {
        var r = row
        while (r.videos.size < max) { r = more(r) ?: break }
        return r
    }

    private val AGE_PART = Regex("\\d+\\s*(second|sekunde|minute|hour|stunde|day|tag|week|woche|month|monat|year|jahr)", RegexOption.IGNORE_CASE)

    /** When it came out, from what the feed sent ("3 days ago", "vor 3 Tagen", "Streamed 5 hours ago"); null if not sent. */
    fun ageOf(v: Video): String? = v.secondTitle?.toString()?.split("•", "·")?.map { it.trim() }
        ?.firstOrNull { p -> AGE_PART.containsMatchIn(p) && (p.contains("ago", true) || p.contains("vor ", true) || p.contains("Streamed", true) || p.contains("Premiered", true)) }

    private val dates = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun cachedDate(id: String?): String? = id?.let { dates[it] }

    /** The upload date from the video's own page, for cards whose feed didn't send one (kept; four at a time). */
    suspend fun publishedDate(v: Video): String? {
        val id = v.videoId ?: return null
        dates[id]?.let { return it }
        return gate.withPermit {
            dates[id] ?: runCatching { service.mediaItemService.getMetadataObserve(id).await() }.getOrNull()?.publishedDate
                ?.takeIf { it.isNotBlank() }?.also { dates[id] = it }
        }
    }

    /** The views and age a card shows ("12M views • 1 month ago"), from what the feed sent. */
    fun viewsOf(v: Video): String? = v.secondTitle?.toString()?.split("•", "·")?.map { it.trim() }
        ?.filter { p -> p.contains("view", true) || p.contains("watching", true) || p.contains("ago", true) || p.contains("Aufruf", true) || p.contains("vor ", true) }
        ?.joinToString(" • ")?.takeIf { it.isNotBlank() }

    // ---------------------------------------------------------------- Account

    val signedIn: Boolean get() = runCatching { service.signInService.isSigned }.getOrDefault(false)
    val accountName: String? get() = runCatching { service.signInService.selectedAccount?.name }.getOrNull()
    val accountAvatar: String? get() = runCatching { service.signInService.selectedAccount?.avatarImageUrl }.getOrNull()

    /** The accounts added on this TV (profiles), and switching between them (null = no account). */
    val accounts: List<com.liskovsoft.mediaserviceinterfaces.oauth.Account>
        get() = runCatching { service.signInService.accounts.orEmpty() }.getOrDefault(emptyList())
    /** What identifies an account in Settings → Profiles (its e-mail, else its name). */
    fun accountKey(a: com.liskovsoft.mediaserviceinterfaces.oauth.Account): String = (a.email ?: a.name ?: a.id.toString())
    /** Changes whenever an account is added, removed or switched (Klio reloads when it does). */
    val accountsSignature: String get() = accounts.joinToString("|") { accountKey(it) + (if (it.isSelected) "*" else "") }
    fun selectAccount(c: Context, a: com.liskovsoft.mediaserviceinterfaces.oauth.Account?) =
        runCatching { com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter.instance(c).selectAccount(a) }

    // ---------------------------------------------------------------- Actions (SmartTube's presenters do the work)

    /** Plays a video, opens a channel or a playlist, as SmartTube does for that kind of item. */
    /** Streams live right now in these rows (not upcoming or ended ones). */
    fun liveNow(rows: List<Row>): List<Video> = rows.flatMap { it.videos }.filter { isLiveNow(it) }.distinctBy { it.videoId }
    /** Finished streams in these rows (shown under the live ones, never mixed in). */
    fun endedIn(rows: List<Row>): List<Video> = rows.flatMap { it.videos }.filter { endedLive(it) }.distinctBy { it.videoId }

    /** Opens an item: a playlist opens in Klio's playlist page, everything else as SmartTube would. */
    fun open(c: Context, v: Video) {
        val a = c as? LumenActivity
        if (a != null && v.videoId == null && v.playlistId != null && !v.isChannel) { a.state.openPlaylist(v); return }
        VideoActionPresenter.instance(c).apply(withYtPosition(v))
    }
    fun play(c: Context, v: Video) = PlaybackPresenter.instance(c).openVideo(withYtPosition(v))
    fun menu(c: Context, v: Video) = VideoMenuPresenter.instance(c).showMenu(v)
    fun channel(c: Context, v: Video) = ChannelPresenter.instance(c).openChannel(v)
    /** Signed out: SmartTube's sign-in (a code for youtube.com/activate). Signed in: its account page (switch, add, sign out). */
    fun signIn(c: Context) {
        if (signedIn) com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.AccountSettingsPresenter.instance(c).show()
        else SignInPresenter.instance(c).start()
    }

    /** Signs in one more Google account (it's added next to the ones already on this TV). */
    fun addAccount(c: Context) = runCatching { SignInPresenter.instance(c).start() }

    /** SmartTube's settings pages, each opening its own dialog. */
    fun settingItems(c: Context) = runCatching { AppDataSourceManager.instance().getSettingItems(c) }.getOrDefault(emptyList())

}
