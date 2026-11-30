package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

/**
 * Lumen's own watch history: every video that starts playing (from Lumen, from Up Next, from autoplay) is kept here,
 * newest first. YouTube's history only fills in when the account's history isn't paused (and with a delay); this one
 * always works, and feeds the History page, Continue watching and the recommendations.
 */
object LumenHistory {
    private const val FILE = "lumen_history"
    private const val MAX = 400
    private var cache: MutableList<Video>? = null
    private var lastId: String? = null

    /** Bumps on every change, so pages showing the history redraw. */
    val tick = mutableIntStateOf(0)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Synchronized
    fun all(c: Context): List<Video> {
        cache?.let { return it.toList() }
        val list = p(c).getString("items", "").orEmpty().split('\u001E').filter { it.isNotBlank() }
            .mapNotNull { runCatching { Video.fromString(it) }.getOrNull() }.filter { it.videoId != null }.toMutableList()
        cache = list
        return list.toList()
    }

    /** Called by the player for each video it starts. */
    @JvmStatic
    @Synchronized
    fun add(c: Context?, v: Video?) {
        if (c == null || v == null || v.videoId == null || v.videoId == lastId) return
        lastId = v.videoId
        val list = (cache ?: all(c).toMutableList()).also { cache = it }
        list.removeAll { it.videoId == v.videoId }
        list.add(0, Video.from(v))
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(c)
    }

    @Synchronized
    fun remove(c: Context, id: String) { all(c); cache?.removeAll { it.videoId == id }; save(c) }

    /** Forgets what's in memory (another profile's history is now in the file). */
    @Synchronized
    fun reload() { cache = null; lastId = null; tick.intValue++ }

    @Synchronized
    fun clear(c: Context) { cache = mutableListOf(); lastId = null; save(c) }

    fun ids(c: Context): Set<String> = all(c).mapNotNull { it.videoId }.toSet()

    /** The ids played in Klio, without a Context (empty until the history was first read). */
    val seenIds: Set<String> get() = synchronized(this) { cache?.mapNotNull { it.videoId }?.toSet() ?: emptySet() }

    /** How often you watch each channel (by channel id, else name): the recommendations' "channels you like". */
    fun channelCounts(c: Context): Map<String, Int> = all(c).groupingBy { channelKey(it) }.eachCount().filterKeys { it.isNotBlank() }

    fun channelKey(v: Video): String = v.channelId ?: runCatching { v.getAuthor() }.getOrNull().orEmpty()

    private fun save(c: Context) {
        val text = (cache ?: return).joinToString("\u001E") { it.toString() }
        p(c).edit().putString("items", text).apply()
        tick.intValue++
    }

    /**
     * The whole watch history, newest first: YouTube's (every device, all of it, page by page) with what was played in
     * Klio but isn't in YouTube's put where it belongs — just before the next video of Klio's list that YouTube has.
     * Klio's own videos older than everything YouTube sent so far wait until YouTube's history has come in completely
     * ([ytComplete]). Without YouTube's history (signed out, history paused) it is Klio's list.
     */
    fun merged(yt: List<Video>, local: List<Video>, ytComplete: Boolean): List<Video> {
        if (yt.isEmpty()) return local
        val ytIds = yt.mapNotNull { it.videoId }.toHashSet()
        val before = HashMap<String, MutableList<Video>>()
        var pending = mutableListOf<Video>()
        for (v in local) {
            val id = v.videoId ?: continue
            if (id in ytIds) { if (pending.isNotEmpty()) { before.getOrPut(id) { mutableListOf() } += pending; pending = mutableListOf() } }
            else pending += v
        }
        val out = ArrayList<Video>(yt.size + local.size)
        for (v in yt) { v.videoId?.let { before.remove(it) }?.let { out += it }; out += v }
        if (ytComplete) out += pending
        return out.distinctBy { it.videoId ?: it.title }
    }
}
