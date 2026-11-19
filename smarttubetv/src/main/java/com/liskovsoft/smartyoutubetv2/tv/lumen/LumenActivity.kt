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
enum class Page { HOME, SHORTS, EXPLORE, SUBSCRIPTIONS, YOU, LIBRARY, LIVE, SEARCH, SETTINGS, HUB, HISTORY, CHANNEL }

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
    var hub by mutableStateOf(Hub.MUSIC)
    var tab by mutableStateOf(0)
    var focused by mutableStateOf<Video?>(null)
    /** The Apple TV-style quick settings (≡ on the remote). */
    var quickOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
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
    var welcome by mutableStateOf(config.welcomeScreen)

    fun openChannel(v: Video) {
        if (page != Page.CHANNEL) beforeChannel = page
        channel = v; page = Page.CHANNEL
    }
    fun closeChannel() { page = beforeChannel }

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
    fun refreshAll() { feeds.values.forEach { it.job?.cancel(); it.job = null } }

    /** Loads the next page of a row in place. */
    fun more(key: String, row: Row) {
        val f = feeds[key] ?: return
        activity.lifecycleScope.launch {
            val next = LumenData.more(row) ?: return@launch
            f.rows.value = f.rows.value.map { if (it.key == row.key) next else it }
        }
    }

    fun go(p: Page) { page = p; tab = 0 }
}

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
        if (LumenPrefs.design(this) == Design.CLASSIC) { openClassic(); return }
        state = LumenState(this)
        LumenExplore.init(this)
        Quick.load(this)
        Quick.applyWindow(this)
        LumenDimmer.apply(this)
        setContent { LumenRoot(state) }
        // Every channel SmartTube would open (menus, the player's "More from this channel", search) opens in Lumen.
        com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter.sExternalOpener =
            com.liskovsoft.smartyoutubetv2.common.app.presenters.ChannelPresenter.ExternalOpener { ctx, id, item -> openChannelFrom(ctx, id, item) }
        handleIntent(intent)
        // Signing in (or switching / signing out) reloads every feed and the account picture.
        runCatching {
            com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance().signInService.addOnAccountChange {
                runOnUiThread { state.refreshAll(); state.accountTick++ }
            }
        }
        lastSigned = LumenData.signedIn
        lastAccounts = LumenData.accountsSignature
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: android.content.Intent?) {
        val id = i?.getStringExtra(EXTRA_CHANNEL) ?: return
        if (!::state.isInitialized) return
        state.welcome = false
        state.openChannel(channelVideo(id, i.getStringExtra(EXTRA_TITLE), i.getStringExtra(EXTRA_PICTURE)))
        i.removeExtra(EXTRA_CHANNEL)
    }

    companion object {
        const val EXTRA_CHANNEL = "lumen_channel"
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
        if (::state.isInitialized) {
            // Back from the player: what was watched moves to the front of Continue watching.
            state.refresh("history")
            // Something new was watched: For You is worked out again (it leaves out what you've seen).
            val top = LumenHistory.all(this).firstOrNull()?.videoId
            if (top != lastWatched) { lastWatched = top; state.refresh("lumen") }
            // Back from signing in: everything reloads as the account.
            val signed = LumenData.signedIn
            val accs = LumenData.accountsSignature
            if (signed != lastSigned || accs != lastAccounts) { lastSigned = signed; lastAccounts = accs; state.refreshAll(); state.accountTick++ }
            if (LumenPrefs.design(this) != state.design) state.design = LumenPrefs.design(this)
            // A newer Klio on GitHub? (at most every three hours; downloads it, then asks)
            lifecycleScope.launch { KlioUpdater.check(this@LumenActivity) }
            if (state.design == Design.CLASSIC) openClassic()
        }
    }

    private fun openClassic() {
        startActivity(android.content.Intent(this, com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::state.isInitialized) return super.dispatchKeyEvent(event)
        // ≡ (Menu) opens and closes the quick settings (Info / Guide too, for remotes without ≡); Back closes them first.
        if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_INFO || event.keyCode == KeyEvent.KEYCODE_GUIDE) {
            if (event.action == KeyEvent.ACTION_UP) state.quickOpen = !state.quickOpen
            return true
        }
        if (KlioUpdater.prompt && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) KlioUpdater.prompt = false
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
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (state.onBack?.invoke() == true) return true
            if (state.page == Page.CHANNEL) { state.closeChannel(); return true }
            if (state.page != Page.HOME) { state.go(Page.HOME); return true }
            if (state.tab != 0) { state.tab = 0; return true }
        }
        if (event.keyCode == KeyEvent.KEYCODE_SEARCH && event.action == KeyEvent.ACTION_UP) {
            state.go(Page.SEARCH); return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        super.onDestroy()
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
                        else -> GlassDesign()
                    }
                }
            }
            ProfileSwitcher(state.profilesOpen) { state.profilesOpen = false }
            if (!state.welcome) UpdatePrompt()
            if (state.welcome) WelcomeScreen { state.welcome = false }
            BrightnessLayer()
            QuickSettingsPanel(state.quickOpen) { state.quickOpen = false }
        }
    }
}

