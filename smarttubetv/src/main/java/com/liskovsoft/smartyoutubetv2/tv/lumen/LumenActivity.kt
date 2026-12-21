package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.views.ViewManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** The places every design can show (each design picks which it offers and how it reaches them). */
enum class Page { HOME, SHORTS, EXPLORE, SUBSCRIPTIONS, YOU, LIBRARY, LIVE, SEARCH, SETTINGS, HUB, HISTORY, CHANNEL, PLAYLIST }

/** A feed being loaded or shown. */
class Feed {
    val rows = mutableStateOf<List<Row>>(emptyList())
    val loading = mutableStateOf(true)
    val error = mutableStateOf<String?>(null)
    var job: Job? = null
    var source: (() -> Flow<List<Row>>)? = null
}

/**
 * Everything the Lumen screens share: which design, which page, the feeds (kept while you move between pages, so
 * coming back is instant) and the focused video (the hero follows it).
 */
class LumenState(private val activity: LumenActivity) {
    val config = LumenConfig(activity)
    var design by mutableStateOf(LumenPrefs.design(activity))
    var page by mutableStateOf(config.startPage.page)
    /** Bumped when the account changes (sign in, switch, sign out): pictures and feeds follow. */
    var accountTick by mutableStateOf(0)
    var hub by mutableStateOf(Hub.TRENDING)
    var tab by mutableStateOf(0)
    var focused by mutableStateOf<Video?>(null)
    /** The Apple TV-style quick settings (≡ on the remote). */
    var quickOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    /** Bumped to put focus in the search field (and open the keyboard). */
    var searchFocusTick by mutableStateOf(0)
    /** The page's own Back (e.g. back up to Home's hero); true when it used the key. */
    var onBack: (() -> Boolean)? = null
    /** Scrolls Home back to its hero (the top tabs' Home and Up use it). */
    var scrollHome: (() -> Unit)? = null
    /** The video the hero shows when it doesn't follow focus (Settings → Home). */
    var heroDefault by mutableStateOf<Video?>(null)
    /** The channel the channel page shows, and the page to return to from it. */
    var channel by mutableStateOf<Video?>(null)
    private var beforeChannel = Page.HOME
    /** The profile switcher (the account picture) and the welcome screen (who's watching?). */
    var profilesOpen by mutableStateOf(false)
    /** The profile being switched to ("Switching to …" covers the screen meanwhile). */
    var switching by mutableStateOf<String?>(null)
    // "Who's watching?" once a day (the first start), not every time Klio comes back (after a video, after Android
    // closed it in the background); switching profile later is the profile button.
    var welcome by mutableStateOf(config.welcomeScreen && !LumenActivity.skipWelcome.also { LumenActivity.skipWelcome = false } && WelcomeDay.due(activity))

    fun openChannel(v: Video) {
        if (page != Page.CHANNEL) beforeChannel = page
        channel = v; page = Page.CHANNEL
    }
    fun closeChannel() { page = beforeChannel }

    /** The playlist the playlist page shows, and the page to return to from it. */
    var playlist by mutableStateOf<Video?>(null)
    private var beforePlaylist = Page.HOME
    fun openPlaylist(v: Video) {
        if (page != Page.PLAYLIST) beforePlaylist = page
        playlist = v; page = Page.PLAYLIST
    }
    fun closePlaylist() { page = beforePlaylist }

    /** Whether the design's main menu (sidebar / top tabs) has focus, and how to put focus there (Back from a page). */
    var navFocused by mutableStateOf(false)
    var focusNav: (() -> Unit)? = null
    /** Puts focus in the page (its start, or where you were); set by the page area of each design. */
    var focusContent: (() -> Boolean)? = null
    /** When "Press Back again to exit" was shown (0 = not showing). */
    var exitHintAt by mutableStateOf(0L)

    /** Glass: you're moving along the top tab bar (it stays, the sidebar steps aside). */
    var glassTop by mutableStateOf(false)
    private val feeds = mutableStateMapOf<String, Feed>()

    /** The feed under [key], loading it the first time (or again with [reload]). */
    fun feed(key: String, reload: Boolean = false, source: () -> Flow<List<Row>>): Feed {
        val f = feeds.getOrPut(key) { Feed() }
        f.source = source
        if (f.job == null || reload) start(f)
        return f
    }

    private fun start(f: Feed) {
        val source = f.source ?: return
        run {
            f.job?.cancel()
            f.loading.value = true
            f.error.value = null
            f.job = activity.lifecycleScope.launch {
                source().catch { e -> f.error.value = e.message ?: "Couldn't load this" }.collect { r -> f.rows.value = r; f.loading.value = false }
                f.loading.value = false
            }
        }
    }

    /** The rows a feed shows now (empty when it never loaded). */
    fun feedRows(key: String): List<Row> = feeds[key]?.rows?.value.orEmpty()

    /** Loads a feed again now (its old rows stay on screen until the new ones arrive). */
    fun refresh(key: String) { feeds[key]?.let { it.job?.cancel(); it.job = null; start(it) } }
    /** Everything loads again now (another account): the old rows go, so nothing of the last profile stays on screen. */
    /** Every feed loads again in the background; what's on screen stays until the new rows arrive. */
    fun softRefresh(keys: Collection<String> = feeds.keys.toList()) { keys.forEach { k -> if (!k.startsWith("search:")) refresh(k) } }
    fun hasFeed(key: String) = feeds.containsKey(key)

    /** The feeds Refresh is reloading (its icon turns until they're in). */
    var refreshKeys by mutableStateOf<List<String>>(emptyList())
    fun isRefreshing() = refreshKeys.any { feeds[it]?.loading?.value == true }
    fun refreshFeeds(vararg keys: String) { refreshKeys = keys.toList(); keys.forEach { refresh(it) } }
    fun refreshAll() { feeds.values.forEach { it.job?.cancel(); it.job = null; it.rows.value = emptyList(); start(it) } }

    private val moreBusy = HashSet<String>()
    /** Rows that have no further pages ("key/rowKey"): YouTube sent everything there is. */
    val ended = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    fun hasEnded(key: String, row: Row?) = row != null && ended["$key/${row.key}"] == true

    /** Loads the next page of a row in place (one page at a time per row). */
    fun more(key: String, row: Row) {
        val f = feeds[key] ?: return
        val id = "$key/${row.key}"
        if (ended[id] == true || !moreBusy.add(id)) return
        activity.lifecycleScope.launch {
            try {
                val next = LumenData.more(row)
                if (next == null || next.videos.size <= row.videos.size) ended[id] = true
                if (next != null) f.rows.value = f.rows.value.map { if (it.key == row.key) next else it }
            } finally { moreBusy.remove(id) }
        }
    }

    fun go(p: Page) { page = p; tab = 0 }
}

/** Whether the TV's on-screen keyboard is showing (Back on it closes it without the app seeing the key). */
object Ime { var visible by mutableStateOf(false) }

/** Back for what's being changed right now (a setting row, a text field); the newest first. */
object BackStack {
    private val handlers = mutableListOf<() -> Boolean>()
    fun push(h: () -> Boolean) { handlers += h }
    fun remove(h: () -> Boolean) { handlers.remove(h) }
    fun active() = handlers.isNotEmpty()
    fun pop(): Boolean = handlers.lastOrNull()?.invoke() ?: false
}

val LocalState = androidx.compose.runtime.staticCompositionLocalOf<LumenState> { error("no state") }

/** Bumps when the account changes; 0 outside the Lumen screens (the player), so it is safe to read anywhere. */
val LocalAccountTick = androidx.compose.runtime.compositionLocalOf { 0 }

/**
 * Lumen TV's main screen: the design picked in Settings (Glass Hero by default), on top of SmartTube's service, player
 * and settings. "Classic" hands over to SmartTube's own browse screen.
 */
class LumenActivity : ComponentActivity() {
    lateinit var state: LumenState
    private var lastSigned = false
    private var lastAccounts = ""
    private var lastWatched: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The phone / tablet build has its own upright interface.
        KlioMobileHooks.home?.let { startActivity(android.content.Intent(this, it)); finish(); return }
        if (LumenPrefs.design(this) == Design.CLASSIC) { openClassic(); return }
        if (intent?.getBooleanExtra(EXTRA_SKIP_WELCOME, false) == true) skipWelcome = true
        // The settings of the profile in use (switched elsewhere, e.g. in SmartTube's settings).
        ProfileSettings.sync(this)
        KlioPlayerDefaults.apply(this)
        KlioPlayerDefaults.best4k(this)
        // Quick settings in every app: switched on again if the TV turned the service off.
        if (!KlioMode.mobile) LumenQuickService.keepOn(this)
        BtcTicker.load(this)
        state = LumenState(this)
        current = this
        LumenExplore.init(this)
        LumenData.init(this)
        Quick.load(this)
        Quick.applyWindow(this)
        LumenDimmer.apply(this)
        setContent { LumenRoot(state) }
        // Follow the keyboard: the search field leaves when Back closes it.
        window.decorView.viewTreeObserver.addOnGlobalLayoutListener {
            val v = androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) ?: false
            if (v != Ime.visible) Ime.visible = v
        }
        // Every channel SmartTube would open (menus, the player's "More from this channel", search) opens in Lumen.
        com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter.sExternalOpener =
            com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter.ExternalOpener { ctx, id, item -> openChannelFrom(ctx, id, item) }
        handleIntent(intent)
        startAutoRefresh()
        // adb-only test hook (DUMP permission): am broadcast -a app.lumentv.tv.PLAYER_TEST --es audio aac|ac3|default
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(this, object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    val d = com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData.instance(c)
                    when (i.getStringExtra("audio")) {
                        "aac" -> d.setFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.AUDIO_HQ_MP4A)
                        "ac3" -> d.setFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.AUDIO_51_AC3)
                        "default" -> d.setFormat(d.defaultAudioFormat)
                    }
                    // --es lang de|en, --es page SETTINGS|HISTORY…, --es channel <channel id>
                    i.getStringExtra("lang")?.let { code -> KlioLanguage.values().firstOrNull { it.code == code }?.let { KlioLang.set(c, it) } }
                    i.getStringExtra("page")?.let { p -> runCatching { state.go(Page.valueOf(p)) } }
                    i.getStringExtra("channel")?.let { id -> state.openChannel(Video().apply { channelId = id }) }
                    android.util.Log.w("KlioTest", "audio=${d.getFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.TYPE_AUDIO)} video=${d.getFormat(com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem.TYPE_VIDEO)} lang=${d.audioLanguage}")
                }
            }, android.content.IntentFilter("app.lumentv.tv.PLAYER_TEST"), "android.permission.DUMP", null, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        }
        // Signing in (or switching / signing out) reloads every feed and the account picture.
        if (!listening) runCatching {
            listening = true
            com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().signInService.addOnAccountChange {
                current?.let { a -> a.runOnUiThread { a.accountChanged() } }
            }
        }
        lastSigned = LumenData.signedIn
        lastAccounts = LumenData.accountsSignature
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    @Volatile private var lastKeyAt = 0L
    private var lastFeedRefresh = System.currentTimeMillis()
    private var lastLiveRefresh = System.currentTimeMillis()

    /**
     * The feeds keep themselves fresh: live streams every three minutes (who went live, who ended), everything every
     * N minutes (Settings → Home) — only while Klio is in front and you haven't pressed a key for a minute, so nothing
     * moves while you're choosing.
     */
    private fun startAutoRefresh() {
        lifecycleScope.launch {
            while (true) {
                kotlinx.coroutines.delay(30_000)
                if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) continue
                val now = System.currentTimeMillis()
                if (now - lastKeyAt < 60_000) continue
                val every = state.config.autoRefresh.min * 60_000L
                if (every > 0 && now - lastFeedRefresh >= every) {
                    lastFeedRefresh = now; lastLiveRefresh = now
                    state.softRefresh(); LumenData.loadYtProgress(force = true)
                } else if (now - lastLiveRefresh >= 180_000) {
                    lastLiveRefresh = now
                    state.softRefresh(listOf("subs", "hub:LIVE").filter { state.hasFeed(it) })
                }
            }
        }
    }

    /** Back after a while (the TV was on something else): fresh feeds right away. */
    private fun refreshIfStale() {
        val every = state.config.autoRefresh.min * 60_000L
        val now = System.currentTimeMillis()
        if (every > 0 && now - lastFeedRefresh >= every) { lastFeedRefresh = now; lastLiveRefresh = now; state.softRefresh() }
        else if (now - lastLiveRefresh >= 180_000) { lastLiveRefresh = now; state.softRefresh(listOf("subs", "hub:LIVE").filter { state.hasFeed(it) }) }
    }

    /**
     * Another profile: its own settings load (Klio starts again as that profile, straight to its Home), or — same
     * settings — every feed loads again at once.
     */
    fun accountChanged() {
        if (!::state.isInitialized || isFinishing || isDestroyed || state.switching != null) return
        // SmartTube tells us late (on a background thread): nothing to do when it's the switch we already made.
        if (LumenData.signedIn == lastSigned && LumenData.accountsSignature == lastAccounts) return
        lastSigned = LumenData.signedIn
        lastAccounts = LumenData.accountsSignature
        if (ProfileSettings.sync(this)) { skipWelcome = true; recreate(); return }
        state.refreshAll(); state.accountTick++
    }

    /**
     * Switching profile, in order: select the account, drop SmartTube's cached login and fetch the new account's
     * (so nothing loads as the old one), load that profile's settings, then start Klio fresh as that profile —
     * straight to its Home, with its own feed. "Switching to …" covers the screen meanwhile.
     */
    fun switchProfile(account: com.liskovsoft.mediaserviceinterfaces.oauth.Account?, label: String) {
        if (!::state.isInitialized || state.switching != null) return
        state.profilesOpen = false
        state.switching = label
        lifecycleScope.launch {
            // SmartTube's presenter wants the main thread; the login fetch is network.
            LumenData.selectAccount(this@LumenActivity, account)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().invalidateCache() }
                runCatching { com.liskovsoft.youtubeapi.service.YouTubeSignInService.instance().checkAuth() }
            }
            ProfileSettings.sync(this@LumenActivity)
            LumenExplore.reset()
            LumenRecs.shownBefore.clear()
            startActivity(
                android.content.Intent(this@LumenActivity, LumenActivity::class.java).putExtra(EXTRA_SKIP_WELCOME, true)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }

    /** The player is in its little window (picture in picture) while you browse. */
    fun isVideoMinimized() = runCatching { com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter.instance(this).isInPipMode }.getOrDefault(false)

    /** Back to the video, full screen. */
    fun maximizeVideo() {
        // Starting the player's screen again takes it out of its little window (SmartTube's own startView skips it
        // when the player is still its "top" screen, which it is while minimized).
        val ok = runCatching {
            startActivity(android.content.Intent(this, com.liskovsoft.smartyoutubetv2.tv.ui.playback.PlaybackActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }.isSuccess
        if (!ok) runCatching { ViewManager.instance(this).startView(com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView::class.java, true) }
    }

    /** Klio's search, with the field ready (the remote's mic key, or the search key). */
    fun openSearch() {
        if (!::state.isInitialized) return
        state.welcome = false
        FocusGate.byClick()
        state.go(Page.SEARCH)
        state.searchFocusTick++
    }

    private fun handleIntent(i: android.content.Intent?) {
        if (i?.getBooleanExtra(EXTRA_SEARCH, false) == true) { i.removeExtra(EXTRA_SEARCH); openSearch(); return }
        val id = i?.getStringExtra(EXTRA_CHANNEL) ?: return
        if (!::state.isInitialized) return
        state.welcome = false
        state.openChannel(channelVideo(id, i.getStringExtra(EXTRA_TITLE), i.getStringExtra(EXTRA_PICTURE)))
        i.removeExtra(EXTRA_CHANNEL)
    }

    companion object {
        /** The Klio screen in front (the account listener is added once and talks to it). */
        @Volatile var current: LumenActivity? = null
        private var listening = false
        /** Set before Klio starts again for another profile: straight to Home, no "Who's watching?". */
        @Volatile var skipWelcome = false
        const val EXTRA_SKIP_WELCOME = "lumen_skip_welcome"
        const val EXTRA_CHANNEL = "lumen_channel"
        const val EXTRA_SEARCH = "lumen_search"
        const val EXTRA_TITLE = "lumen_channel_title"
        const val EXTRA_PICTURE = "lumen_channel_picture"

        fun channelVideo(id: String, title: String?, picture: String?) = Video().apply { channelId = id; this.title = title; cardImageUrl = picture }

        /** Opens a channel in Lumen's channel page, from anywhere (the player included). */
        fun openChannelFrom(ctx: android.content.Context?, id: String, item: Video?): Boolean {
            ctx ?: return false
            if (LumenPrefs.design(ctx) == Design.CLASSIC) return false
            val title = item?.let { runCatching { if (it.isChannel) it.title else it.getAuthor() }.getOrNull() }
            val picture = item?.takeIf { it.isChannel }?.cardImageUrl
            if (ctx is LumenActivity && ctx::state.isInitialized) { ctx.state.openChannel(channelVideo(id, title, picture)); return true }
            ctx.startActivity(
                android.content.Intent(ctx, LumenActivity::class.java).putExtra(EXTRA_CHANNEL, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_PICTURE, picture)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
            return true
        }
    }

    override fun onResume() {
        super.onResume()
        // As SmartTube's own screens do: the view stack knows Lumen is on top (the player returns here).
        runCatching { ViewManager.instance(this).addTop(this) }
        if (::state.isInitialized) current = this
        if (::state.isInitialized) {
            // Back from the player: a playlist's "stop at the end" was for that playlist only.
            PlaylistPrefs.restoreMode(this)
            refreshIfStale()
            // What you watched on YouTube elsewhere (phone, computer): progress bars and where to continue.
            lifecycleScope.launch { LumenData.loadYtProgress() }
            // Back from the player: what was watched moves to the front of Continue watching.
            state.refresh("history")
            // Something new was watched: For You is worked out again (it leaves out what you've seen).
            val top = LumenHistory.all(this).firstOrNull()?.videoId
            if (top != lastWatched) { lastWatched = top; state.refresh("lumen") }
            // Back from signing in: everything reloads as the account.
            val signed = LumenData.signedIn
            val accs = LumenData.accountsSignature
            if (signed != lastSigned || accs != lastAccounts) { accountChanged(); return }
            if (LumenPrefs.design(this) != state.design) state.design = LumenPrefs.design(this)
            // A newer Klio on GitHub? (at most every three hours; downloads it, then asks)
            if (!KlioMode.mobile) lifecycleScope.launch { KlioUpdater.check(this@LumenActivity) }
            if (state.design == Design.CLASSIC) openClassic()
        }
    }

    private fun openClassic() {
        startActivity(android.content.Intent(this, com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::state.isInitialized) return super.dispatchKeyEvent(event)
        lastKeyAt = System.currentTimeMillis()
        if (state.switching != null) return true
        // The update pop-up keeps every key until Install now or Later is picked: no Back, no ≡, nothing behind it.
        if (KlioUpdater.prompt && KlioUpdater.ready != null && !state.welcome) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_INFO ||
                event.keyCode == KeyEvent.KEYCODE_GUIDE || event.keyCode == KeyEvent.KEYCODE_HOME) return true
            if (state.quickOpen) state.quickOpen = false
            return super.dispatchKeyEvent(event)
        }
        // ≡ (Menu) opens and closes the quick settings (Info / Guide too, for remotes without ≡); Back closes them first.
        if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_INFO || event.keyCode == KeyEvent.KEYCODE_GUIDE) {
            if (event.action == KeyEvent.ACTION_UP && !KlioMode.mobile) state.quickOpen = !state.quickOpen
            return true
        }
        if (state.profilesOpen && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) state.profilesOpen = false
            return true
        }
        if (state.welcome && event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (state.quickOpen && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) state.quickOpen = false
            return true
        }
        // Something being changed (a setting, a text) finishes first.
        if (event.keyCode == KeyEvent.KEYCODE_BACK && BackStack.active()) {
            if (event.action == KeyEvent.ACTION_UP) BackStack.pop()
            return true
        }
        // Back while the video plays minimized: it goes full screen again.
        if (event.keyCode == KeyEvent.KEYCODE_BACK && isVideoMinimized()) {
            if (event.action == KeyEvent.ACTION_UP) maximizeVideo()
            return true
        }
        // Back, as YouTube's TV app does it: from a page to the menu; in the menu to Home; on Home's menu, once more
        // (after "Press Back again to exit") leaves Klio.
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action != KeyEvent.ACTION_UP) return true
            if (state.onBack?.invoke() == true) return true
            if (state.page == Page.CHANNEL) { state.closeChannel(); return true }
            if (state.page == Page.PLAYLIST) { state.closePlaylist(); return true }
            val toMenu = state.focusNav
            if (!state.navFocused && toMenu != null) {
                toMenu()
                if (state.page == Page.HOME && state.tab == 0) state.exitHintAt = System.currentTimeMillis()
                return true
            }
            // In the menu on another page: Home, with focus on its first video (as when Klio starts).
            if (state.page != Page.HOME || state.tab != 0) { FocusGate.byClick(); state.go(Page.HOME); return true }
            if (System.currentTimeMillis() - state.exitHintAt < 3000) { finish(); return true }
            state.exitHintAt = System.currentTimeMillis()
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_SEARCH || event.keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || event.keyCode == KeyEvent.KEYCODE_ASSIST) {
            if (event.action == KeyEvent.ACTION_UP && !Ime.visible) openSearch()
            if (!Ime.visible) return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Back in front (the player minimized into its little window, or closed): focus returns to what you opened —
     * otherwise nothing has focus and the next key lands in the menu.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::state.isInitialized) window.decorView.postDelayed({ LastOpened.restore() }, 250)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (current === this) current = null
        if (isFinishing) runCatching { ViewManager.instance(this).removeTop(this) }
    }
}

/**
 * Every TV draws the same picture: the layout is made for a 1280 × 720 canvas and scaled to the screen (a Fire TV 4K
 * reports 960 × 540 at its density, a 4K Google TV 1920 × 1080).
 */
@Composable
fun TvCanvas(fontScale: Float = 1f, content: @Composable () -> Unit) {
    val metrics = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics
    val d = maxOf(metrics.widthPixels, metrics.heightPixels) / 1280f
    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d, fontScale), content = content)
}

/** "Switching to Mely…" while the profile changes (Klio then starts again as that profile). */
@Composable
private fun SwitchingScreen(name: String) {
    val t = LocalLumen.current
    Box(Modifier.fillMaxSize().background(t.background), contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            LumenLogo(52.dp, glow = true)
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 30.dp))
            T("Switching to $name…", 28.sp, t.text, androidx.compose.ui.text.font.FontWeight.SemiBold)
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp))
            T("Loading this profile's settings and feed", 15.sp, t.textDim)
        }
    }
}

/** "Press Back again to exit Klio", for three seconds after the first Back on Home. */
@Composable
private fun ExitHint(state: LumenState) {
    val showing = state.exitHintAt > 0
    androidx.compose.runtime.LaunchedEffect(state.exitHintAt) { if (state.exitHintAt > 0) { kotlinx.coroutines.delay(3000); state.exitHintAt = 0 } }
    androidx.compose.animation.AnimatedVisibility(showing, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) {
            Box(Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(0xE6202024)).padding(horizontal = 26.dp, vertical = 12.dp)) {
                T("Press Back again to exit Klio", 16.sp, androidx.compose.ui.graphics.Color.White, androidx.compose.ui.text.font.FontWeight.Medium)
            }
        }
    }
}

@Composable
fun LumenRoot(state: LumenState) {
    TvCanvas(state.config.textSize.scale) {
        CompositionLocalProvider(LocalConfig provides state.config) { LumenRootInner(state) }
    }
}

@Composable
private fun LumenRootInner(state: LumenState) {
    val cfg = state.config
    CompositionLocalProvider(LocalState provides state, LocalAccountTick provides state.accountTick, LocalLumen provides cfg.apply(themeFor(state.design))) {
        Box(Modifier.fillMaxSize().background(cfg.apply(themeFor(state.design)).background)) {
            // The page appears after "Who's watching?" (so it loads, and takes focus, as the profile you picked).
            if (!state.welcome) Crossfade(state.design, animationSpec = tween(if (cfg.animations) 400 else 0), label = "design") { d ->
                CompositionLocalProvider(LocalLumen provides cfg.apply(themeFor(d))) {
                    when (d) {
                        Design.CINEMATIC -> CinematicDesign()
                        Design.NEON -> NeonDesign()
                        Design.ORBIT -> OrbitDesign()
                        Design.STUDIO -> StudioDesign()
                        Design.GALLERY -> GalleryDesign()
                        Design.MOSAIC -> MosaicDesign()
                        Design.SPOTLIGHT -> SpotlightDesign()
                        else -> GlassDesign()
                    }
                }
            }
            ProfileSwitcher(state.profilesOpen) { state.profilesOpen = false }
            if (!state.welcome) UpdatePrompt()
            if (state.welcome) { val wc = androidx.compose.ui.platform.LocalContext.current; WelcomeScreen { WelcomeDay.mark(wc); state.welcome = false } }
            ExitHint(state)
            state.switching?.let { SwitchingScreen(it) }
            // The BTC price window (drawn here when the quick-settings service, which shows it over every app, is off).
            if (BtcTicker.on && LumenQuickService.instance == null) Box(Modifier.fillMaxSize().padding(top = 92.dp, end = 24.dp), contentAlignment = androidx.compose.ui.Alignment.TopEnd) { BtcTickerCard() }
            BrightnessLayer()
            if (!KlioMode.mobile) QuickSettingsPanel(state.quickOpen) { state.quickOpen = false }
        }
    }
}

