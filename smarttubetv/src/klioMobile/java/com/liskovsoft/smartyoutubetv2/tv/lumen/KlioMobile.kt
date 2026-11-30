package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Klio for phones and tablets (the `-PklioMobile` build), made for touch: a feed of big thumbnails (one column on a
 * phone, two to four on a tablet), tabs at the bottom (Home, Subscriptions, Library), search at the top, the phone's
 * own channel, playlist, history and account pages, and downloads for offline. Videos play in [KlioPhonePlayer].
 * Feeds, accounts and profiles are the same as on the TV (LumenData).
 */
class KlioMobileActivity : ComponentActivity() {
    /** Pages opened over the tabs (a channel, a playlist…); Back goes down the stack. */
    internal val stack = mutableStateListOf<Screen>()
    internal var accountTick by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0F0F12.toInt()
        window.navigationBarColor = 0xFF17171C.toInt()
        LumenData.init(this)
        ProfileSettings.sync(this)
        KlioPlayerDefaults.apply(this)
        KlioDownloads.load(this)
        handle(intent)
        setContent {
            CompositionLocalProvider(LocalLumen provides GlassTheme, LocalConfig provides remember { LumenConfig(this) }) { MobileApp(this) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A channel or playlist asked for from the player (or elsewhere). */
    private fun handle(i: Intent?) {
        val what = i?.getStringExtra("open") ?: return
        val v = i.getStringExtra("video")?.let { runCatching { Video.fromString(it) }.getOrNull() } ?: return
        stack += if (what == "playlist") Screen.Playlist(v) else Screen.Channel(v)
        i.removeExtra("open")
    }

    override fun onResume() {
        super.onResume()
        // What you watched (here, on the TV or on YouTube): the red lines under the thumbnails.
        lifecycleScope.launch { runCatching { LumenData.loadYtProgress() } }
        LumenHistory.reload()
    }
}

internal sealed class Screen {
    class Channel(val v: Video) : Screen()
    class Playlist(val v: Video) : Screen()
    object History : Screen()
    object Account : Screen()
    object Search : Screen()
}

private enum class Tab(val label: String) { HOME("Home"), SUBS("Subscriptions"), LIBRARY("Library") }

/** The chips above the home feed: YouTube's own feeds. */
private val CHIPS: List<Pair<String, Hub?>> = listOf("For you" to null) + listOf(Hub.LIVE, Hub.MUSIC, Hub.GAMING, Hub.NEWS, Hub.SPORTS, Hub.TRENDING).map { it.label to it }

@Composable
private fun MobileApp(act: KlioMobileActivity) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var menu by remember { mutableStateOf<Video?>(null) }
    var save by remember { mutableStateOf<Video?>(null) }
    var signIn by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(2600); message = null } }
    val top = act.stack.lastOrNull()
    BackHandler(enabled = top != null || tab != Tab.HOME) { if (top != null) act.stack.removeAt(act.stack.lastIndex) else tab = Tab.HOME }
    val onMenu: (Video) -> Unit = { menu = it }
    val nav = remember { Nav(act, onMenu, { signIn = true }, { message = it }) }
    // Updates come from GitHub (the phone release); the prompt shows once one is downloaded.
    LaunchedEffect(Unit) { KlioUpdater.check(act) }

    Box(Modifier.fillMaxSize().background(BG)) {
        // The tabs stay underneath pages opened over them, so their feeds and scroll positions are kept.
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar(nav)
            Box(Modifier.weight(1f)) {
                when (tab) {
                    Tab.HOME -> HomeFeed(nav)
                    Tab.SUBS -> Subscriptions(nav)
                    Tab.LIBRARY -> Library(nav)
                }
            }
            BottomBar(tab) { if (it == tab) {} else tab = it }
        }
        act.stack.forEachIndexed { i, s ->
            if (i == act.stack.lastIndex || s is Screen.Search) Box(Modifier.fillMaxSize().background(BG).statusBarsPadding().navigationBarsPadding()) {
                when (s) {
                    is Screen.Channel -> ChannelPage(s.v, nav)
                    is Screen.Playlist -> PlaylistPage(s.v, nav)
                    Screen.History -> HistoryPage(nav)
                    Screen.Account -> AccountPage(nav)
                    Screen.Search -> SearchPage(nav)
                }
            }
        }
        menu?.let { v -> VideoMenu(v, nav, onSave = { save = v }) { menu = null } }
        save?.let { v -> Sheet({ save = null }) { SaveToSheet(v) } }
        if (signIn) SignInSheet(nav) { signIn = false }
        if (KlioUpdater.prompt && KlioUpdater.ready != null) UpdateDialog()
        message?.let { m ->
            Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 84.dp), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xF0303038)).padding(horizontal = 18.dp, vertical = 10.dp)) { T(m, 14.sp, Color.White) }
            }
        }
    }
}

/** What every page can do: open pages, the video menu, sign in, a short message. */
internal class Nav(val act: KlioMobileActivity, val menu: (Video) -> Unit, val signIn: () -> Unit, val toast: (String) -> Unit) {
    fun push(s: Screen) { act.stack += s }
    fun pop() { if (act.stack.isNotEmpty()) act.stack.removeAt(act.stack.lastIndex) }
    fun open(v: Video) {
        when {
            v.isChannel || (v.videoId == null && v.playlistId == null && v.channelId != null) -> push(Screen.Channel(v))
            v.videoId == null && v.playlistId != null -> push(Screen.Playlist(v))
            else -> LumenData.play(act, v)
        }
    }
}

@Composable
private fun TopBar(nav: Nav) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        KlioMark(26.dp)
        Spacer(Modifier.width(8.dp))
        T("Klio", 21.sp, Color.White, FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        IconTap(LumenIcons.Search) { nav.push(Screen.Search) }
        val avatar = LumenData.accountAvatar
        Box(Modifier.padding(start = 2.dp, end = 6.dp).size(32.dp).clip(CircleShape).background(SURFACE).clickable { if (LumenData.signedIn) nav.push(Screen.Account) else nav.signIn() },
            contentAlignment = Alignment.Center) {
            if (avatar != null) NetImage(avatar, Modifier.fillMaxSize(), size = 96) else Icon(LumenIcons.You, 19.dp, Color.White)
        }
    }
}

@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().height(60.dp).background(Color(0xFF17171C)), verticalAlignment = Alignment.CenterVertically) {
        Tab.values().forEach { t ->
            val on = t == tab
            val icon = when (t) { Tab.HOME -> LumenIcons.Home; Tab.SUBS -> LumenIcons.Subscriptions; Tab.LIBRARY -> LumenIcons.Library }
            Column(Modifier.weight(1f).fillMaxHeight().clickable { onTab(t) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0x33FFFFFF) else Color.Transparent).padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Icon(icon, 22.dp, if (on) Color.White else DIM)
                }
                Spacer(Modifier.height(2.dp))
                T(t.label, 11.sp, if (on) Color.White else DIM, if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

// ---------------------------------------------------------------- Feeds

@Composable
private fun Chips(labels: List<String>, current: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == current
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Color.White else SURFACE).clickable { onPick(i) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                T(l, 14.sp, if (on) Color.Black else Color.White, FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun HomeFeed(nav: Nav) {
    var chip by remember { mutableStateOf(0) }
    val (label, hub) = CHIPS[chip]
    Column {
        Chips(CHIPS.map { it.first }, chip) { chip = it }
        Feed("home:$label", { if (hub == null) LumenData.home() else LumenData.hub(hub) }, nav)
    }
}

@Composable
private fun Subscriptions(nav: Nav) {
    var channels by remember { mutableStateOf<List<Video>>(emptyList()) }
    LaunchedEffect(Unit) { runCatching { LumenData.channels().catch { }.collect { r -> channels = r.flatMap { it.videos }.distinctBy { it.channelId ?: it.title } } } }
    Feed("subs", { LumenData.subscriptions() }, nav, header = if (channels.isEmpty()) null else ({
        LazyRow(contentPadding = PaddingValues(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 6.dp)) {
            items(channels, key = { it.channelId ?: it.title ?: "" }) { c ->
                Column(Modifier.width(64.dp).clickable { nav.push(Screen.Channel(c)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(SURFACE)) { NetImage(c.cardImageUrl, Modifier.fillMaxSize(), size = 160) }
                    Spacer(Modifier.height(4.dp))
                    T(c.title ?: "", 11.sp, if (c.hasNewContent) Color.White else DIM, maxLines = 1)
                }
            }
        }
    }))
}

/** A feed: every row of [load] as one list of big cards; more is loaded at the end. */
@Composable
private fun Feed(key: String, load: () -> Flow<List<Row>>, nav: Nav, header: (@Composable () -> Unit)? = null) {
    val f = rememberPaged(key, load)
    when {
        f.loading && f.videos.isEmpty() -> Center("Loading…")
        f.failed && f.videos.isEmpty() -> Center("Couldn't load this. Check the connection.")
        f.videos.isEmpty() -> Center("Nothing here yet")
        else -> VideoGrid(f.videos, f.grid, nav, header)
    }
}

/** Rows from a feed, merged into one list, with the next page loaded as you near the end. */
internal class Paged {
    var rows by mutableStateOf<List<Row>>(emptyList())
    var loading by mutableStateOf(true)
    var failed by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var busy = false
    val grid = LazyGridState()
    val videos: List<Video> get() = rows.flatMap { it.videos }.filter { it.videoId != null || it.playlistId != null || it.channelId != null }
        .distinctBy { it.videoId ?: it.playlistId ?: it.channelId }
}

@Composable
internal fun rememberPaged(key: String, load: () -> Flow<List<Row>>): Paged {
    val p = remember(key) { Paged() }
    LaunchedEffect(key) { load().catch { p.failed = true; p.loading = false }.collect { p.rows = it; p.loading = false } }
    val nearEnd by remember(p) { derivedStateOf { val l = p.grid.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 6 } }
    LaunchedEffect(nearEnd, p.rows) { if (nearEnd) p.more() }
    return p
}

internal suspend fun Paged.more() {
    if (busy || ended || rows.isEmpty()) return
    busy = true
    val last = rows.last()
    val next = runCatching { LumenData.more(last) }.getOrNull()
    if (next == null || next.videos.size <= last.videos.size) ended = true
    if (next != null) rows = rows.dropLast(1) + next
    busy = false
}

@Composable
private fun VideoGrid(videos: List<Video>, grid: LazyGridState, nav: Nav, header: (@Composable () -> Unit)? = null, extra: (LazyGridScope.() -> Unit)? = null) {
    // One column on a phone held upright, two or more on a tablet or sideways (cards at least 300 dp wide).
    LazyVerticalGrid(GridCells.Adaptive(300.dp), state = grid, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        itemsIndexed(videos, key = { i, v -> "${v.videoId ?: v.playlistId ?: v.channelId}#$i" }) { _, v ->
            if (v.isChannel) ChannelCard(v, nav) else VideoCard(v, nav)
        }
        extra?.invoke(this)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoCard(v: Video, nav: Nav) {
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = { nav.open(v) }, onLongClick = { nav.menu(v) })) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(SURFACE)) {
            NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 720)
            Badge(v)
            Progress(v)
            if (v.videoId == null && v.playlistId != null) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.34f).background(Color(0xBB000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(LumenIcons.Library, 24.dp, Color.White); T(v.badge ?: "Playlist", 12.sp, Color.White, FontWeight.Medium) }
            }
            KlioDownloads.state(v.videoId)?.takeIf { it.state == KlioDownloads.State.DONE }?.let {
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                    Icon(LumenIcons.Download, 15.dp, Color.White)
                }
            }
        }
        Row(Modifier.padding(top = 10.dp)) {
            Column(Modifier.weight(1f)) {
                T(titleOf(v), 15.sp, Color.White, FontWeight.SemiBold, maxLines = 2, lineHeight = 20.sp)
                Spacer(Modifier.height(4.dp))
                val meta = listOfNotNull(v.author?.takeIf { it.isNotBlank() }, LumenData.viewsOf(v)).joinToString(" · ")
                T(meta, 12.5.sp, DIM, maxLines = 2, lineHeight = 17.sp)
            }
            Box(Modifier.size(36.dp).clip(CircleShape).clickable { nav.menu(v) }, contentAlignment = Alignment.Center) { Icon(PIcons.More, 18.dp, DIM) }
        }
    }
}

@Composable
private fun ChannelCard(c: Video, nav: Nav) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { nav.open(c) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(horizontal = 12.dp).size(72.dp).clip(CircleShape).background(SURFACE)) { NetImage(c.cardImageUrl, Modifier.fillMaxSize(), size = 200) }
        Column(Modifier.weight(1f)) {
            T(c.title ?: "", 16.sp, Color.White, FontWeight.SemiBold)
            c.secondTitle?.toString()?.takeIf { it.isNotBlank() }?.let { T(it, 12.5.sp, DIM, maxLines = 2) }
        }
    }
}

// ---------------------------------------------------------------- Search (YouTube's own results, as YouTube orders them)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SearchPage(nav: Nav) {
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val cfg = LocalConfig.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(text) { kotlinx.coroutines.delay(200); suggestions = runCatching { LumenData.suggestions(text) }.getOrDefault(emptyList()) }
    fun go(q: String) { if (q.isBlank()) return; text = q; query = q; keyboard?.hide(); cfg.rememberSearch(q) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(PIcons.Back) { nav.pop() }
            Row(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(50)).background(SURFACE).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) T("Search YouTube", 16.sp, DIM)
                    BasicTextField(text, { text = it; query = null }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go(text) }))
                }
                if (text.isNotEmpty()) Box(Modifier.size(34.dp).clip(CircleShape).clickable { text = ""; query = null; runCatching { focus.requestFocus() }; keyboard?.show() }, contentAlignment = Alignment.Center) {
                    Icon(PIcons.Close, 18.dp, DIM)
                }
            }
            Spacer(Modifier.width(8.dp))
        }
        val q = query
        if (q != null) Feed("search:$q", { LumenData.search(q) }, nav)
        else {
            val recent = cfg.recentSearches.split('\n').filter { it.isNotBlank() }
            val list = if (text.isBlank()) recent.take(12) else suggestions
            LazyColumn(Modifier.fillMaxSize()) {
                items(list) { s ->
                    Row(Modifier.fillMaxWidth().clickable { go(s) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (text.isBlank()) LumenIcons.History else LumenIcons.Search, 18.dp, DIM); Spacer(Modifier.width(16.dp)); T(s, 16.sp, Color.White, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Pages

@Composable
private fun PageBar(title: String, nav: Nav, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTap(PIcons.Back) { nav.pop() }
        T(title, 18.sp, Color.White, FontWeight.SemiBold, Modifier.weight(1f).padding(start = 4.dp))
        actions()
    }
}

/** A channel: its picture, name, subscribers and Subscribe; YouTube's own tabs (Videos, Shorts, Live, Playlists…). */
@Composable
private fun ChannelPage(start: Video, nav: Nav) {
    val ctx = LocalContext.current
    var channelId by remember { mutableStateOf(start.channelId) }
    var name by remember { mutableStateOf(start.author ?: start.title ?: "") }
    var avatar by remember { mutableStateOf(if (start.isChannel) start.cardImageUrl else null) }
    var subs by remember { mutableStateOf<String?>(null) }
    var subscribed by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(start.videoId) {
        // A video's channel: its id (and the numbers) come with the video's details.
        val vid = start.videoId ?: return@LaunchedEffect
        runCatching { yt.mediaItemService.getMetadataObserve(vid).first() }.getOrNull()?.let { m ->
            if (channelId == null) channelId = m.channelId
            if (name.isBlank()) name = m.author ?: ""
            avatar = avatar ?: m.authorImageUrl; subs = m.subscriberCount; subscribed = m.isSubscribed
        }
    }
    val id = channelId
    if (id == null) { Column { PageBar(name, nav); Center("Loading…") }; return }
    val f = rememberPaged("channel:$id") { LumenData.channel(id) }
    // The first video's details give the subscriber count and whether you're subscribed.
    val anyVideo = f.rows.flatMap { it.videos }.firstOrNull { it.videoId != null }?.videoId
    LaunchedEffect(anyVideo) {
        if (anyVideo == null || subscribed != null) return@LaunchedEffect
        runCatching { yt.mediaItemService.getMetadataObserve(anyVideo).first() }.getOrNull()?.let { m ->
            if (m.channelId == id) { subs = subs ?: m.subscriberCount; subscribed = m.isSubscribed; avatar = avatar ?: m.authorImageUrl; if (name.isBlank()) name = m.author ?: "" }
        }
    }
    var tab by remember(id) { mutableStateOf(0) }
    val rows = f.rows.filter { it.videos.isNotEmpty() }
    Column(Modifier.fillMaxSize()) {
        PageBar(name, nav) { IconTap(PIcons.Share, 22.dp) { share(ctx, Video().apply { channelId = id }) } }
        val row = rows.getOrNull(tab)
        val g = remember(id, tab) { LazyGridState() }
        val nearEnd by remember(g) { derivedStateOf { val l = g.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 6 } }
        var rowEnded by remember(id, tab) { mutableStateOf(false) }
        LaunchedEffect(nearEnd, row?.videos?.size) {
            if (!nearEnd || row == null || rowEnded) return@LaunchedEffect
            val next = runCatching { LumenData.more(row) }.getOrNull()
            if (next == null || next.videos.size <= row.videos.size) rowEnded = true
            if (next != null) f.rows = f.rows.map { if (it.key == row.key) next else it }
        }
        val header: @Composable () -> Unit = {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).clip(CircleShape).background(SURFACE)) { NetImage(avatar, Modifier.fillMaxSize(), size = 200) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        T(name, 20.sp, Color.White, FontWeight.Bold, maxLines = 2)
                        subs?.takeIf { it.isNotBlank() }?.let { T(it, 13.sp, DIM) }
                    }
                }
                if (LumenData.signedIn && subscribed != null) {
                    val on = subscribed == true
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(40.dp).clip(RoundedCornerShape(50)).background(if (on) SURFACE else Color.White).clickable {
                        (if (on) yt.mediaItemService.unsubscribeObserve(id) else yt.mediaItemService.subscribeObserve(id)).fire()
                        subscribed = !on; nav.toast(if (on) "Unsubscribed" else "Subscribed")
                    }, contentAlignment = Alignment.Center) { T(if (on) "Subscribed" else "Subscribe", 15.sp, if (on) Color.White else Color.Black, FontWeight.SemiBold) }
                }
                if (rows.size > 1) Box(Modifier.padding(top = 4.dp)) { Chips(rows.map { it.title.ifBlank { "Videos" } }, tab) { tab = it } }
            }
        }
        when {
            f.loading && rows.isEmpty() -> Center("Loading…")
            row == null -> Center(if (f.failed) "Couldn't load this channel." else "This channel has no videos.")
            else -> VideoGrid(row.videos, g, nav, header)
        }
    }
}

/** A playlist: its videos in order, Play all and Shuffle. */
@Composable
private fun PlaylistPage(v: Video, nav: Nav) {
    val ctx = LocalContext.current
    val f = rememberPaged("playlist:${v.playlistId}") { LumenData.playlist(ctx, v) }
    val list = rememberLazyListState()
    val videos = f.videos.filter { it.videoId != null }
    val nearEnd by remember { derivedStateOf { val l = list.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 6 } }
    LaunchedEffect(nearEnd, f.rows) { if (nearEnd) f.more() }
    fun play(i: Int) = videos.getOrNull(i)?.let { s -> LumenData.play(ctx, s.apply { if (playlistId == null) playlistId = v.playlistId; if (playlistIndex < 0) playlistIndex = i }) }
    Column(Modifier.fillMaxSize()) {
        PageBar("", nav) { IconTap(PIcons.Share, 22.dp) { share(ctx, v) } }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    T(titleOf(v), 22.sp, Color.White, FontWeight.Bold, maxLines = 3, lineHeight = 27.sp)
                    Spacer(Modifier.height(4.dp))
                    T(listOfNotNull(v.author?.takeIf { it.isNotBlank() }, v.badge?.takeIf { it.isNotBlank() }).joinToString(" · "), 13.sp, DIM)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(50)).background(Color.White).clickable { play(0) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Icon(PIcons.Play, 18.dp, Color.Black); Spacer(Modifier.width(6.dp)); T("Play all", 15.sp, Color.Black, FontWeight.SemiBold)
                        }
                        Row(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(50)).background(SURFACE).clickable { if (videos.isNotEmpty()) play(videos.indices.random()) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Icon(PIcons.Shuffle, 18.dp, Color.White); Spacer(Modifier.width(6.dp)); T("Shuffle", 15.sp, Color.White, FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            when {
                f.loading && videos.isEmpty() -> item { Center("Loading…") }
                videos.isEmpty() -> item { Center("This playlist is empty.") }
                else -> itemsIndexed(videos, key = { i, s -> (s.videoId ?: "") + i }) { i, s -> VideoRow(s, i + 1, onMenu = nav.menu, onClick = { play(i) }) }
            }
        }
    }
}

/** Watch history: all of it, newest first (YouTube's, with what was played in Klio slotted in). */
@Composable
private fun HistoryPage(nav: Nav) {
    val ctx = LocalContext.current
    val f = rememberPaged("history") { LumenData.history() }
    val local = remember(LumenHistory.tick.intValue) { LumenHistory.all(ctx) }
    val yt = f.videos
    val complete = !f.loading && (f.ended || f.rows.lastOrNull()?.group == null)
    val videos = remember(local, yt, complete) { LumenHistory.merged(yt, local, complete) }
    val list = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { val l = list.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 8 } }
    LaunchedEffect(nearEnd, f.rows) { if (nearEnd) f.more() }
    Column(Modifier.fillMaxSize()) {
        PageBar("History", nav)
        when {
            f.loading && yt.isEmpty() -> Center("Loading…")
            videos.isEmpty() -> Center("What you watch shows up here.")
            else -> LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 20.dp)) {
                items(videos.size, key = { i -> (videos[i].videoId ?: "") + i }) { i -> VideoRow(videos[i], onMenu = nav.menu) }
            }
        }
    }
}

@Composable
private fun Library(nav: Nav) {
    val ctx = LocalContext.current
    var history by remember { mutableStateOf<List<Video>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<Video>>(emptyList()) }
    LaunchedEffect(Unit) { runCatching { LumenData.history().catch { }.collect { r -> history = r.flatMap { it.videos }.take(20) } } }
    LaunchedEffect(Unit) { runCatching { LumenData.playlists().catch { }.collect { r -> playlists = r.flatMap { it.videos }.distinctBy { it.playlistId ?: it.title } } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().clickable { if (LumenData.signedIn) nav.push(Screen.Account) else nav.signIn() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(SURFACE), contentAlignment = Alignment.Center) {
                    LumenData.accountAvatar?.let { NetImage(it, Modifier.fillMaxSize(), size = 150) } ?: Icon(LumenIcons.You, 26.dp, Color.White)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    T(LumenData.accountName ?: "Not signed in", 18.sp, Color.White, FontWeight.Bold)
                    T(if (LumenData.signedIn) "Accounts and settings" else "Sign in for your subscriptions and history", 13.sp, DIM, maxLines = 2)
                }
                Icon(LumenIcons.Chevron, 18.dp, DIM)
            }
        }
        item { SectionTitle("History", if (history.isNotEmpty()) "See all" else null) { nav.push(Screen.History) } }
        if (history.isNotEmpty()) item { MiniRow(history, nav) }
        else item { T(if (LumenData.signedIn) "Loading…" else "What you watch shows up here.", 14.sp, DIM, modifier = Modifier.padding(horizontal = 16.dp)) }
        item { SectionTitle("Downloads", null) {} }
        if (KlioDownloads.items.isEmpty()) item {
            T("Videos you download play here without internet. Tap ⋮ on a video, or Download under the player.", 14.sp, DIM, maxLines = 3, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 16.dp))
        }
        items(KlioDownloads.items.toList(), key = { "dl:" + it.id }) { d -> DownloadRow(d) }
        if (playlists.isNotEmpty()) {
            item { SectionTitle("Playlists", null) {} }
            items(playlists, key = { "pl:" + (it.playlistId ?: it.title) }) { p ->
                Row(Modifier.fillMaxWidth().clickable { nav.open(p) }.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(SURFACE)) { NetImage(p.cardImageUrl, Modifier.fillMaxSize(), size = 360) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(titleOf(p), 15.sp, Color.White, FontWeight.Medium, maxLines = 2)
                        T(listOfNotNull(p.author?.takeIf { it.isNotBlank() }, p.badge?.takeIf { it.isNotBlank() }).joinToString(" · "), 12.sp, DIM)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        T(title, 19.sp, Color.White, FontWeight.Bold, Modifier.weight(1f))
        if (action != null) Box(Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onAction).padding(horizontal = 12.dp, vertical = 6.dp)) { T(action, 14.sp, Color(0xFF6EA8FF), FontWeight.SemiBold) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniRow(videos: List<Video>, nav: Nav) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(videos, key = { it.videoId ?: it.playlistId ?: it.hashCode().toString() }) { v ->
            Column(Modifier.width(168.dp).combinedClickable(onClick = { nav.open(v) }, onLongClick = { nav.menu(v) })) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(SURFACE)) {
                    NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 360); Badge(v); Progress(v)
                }
                Spacer(Modifier.height(6.dp))
                T(titleOf(v), 13.sp, Color.White, FontWeight.Medium, maxLines = 2, lineHeight = 17.sp)
                T(v.author ?: "", 12.sp, DIM)
            }
        }
    }
}

@Composable
private fun DownloadRow(d: KlioDownloads.Item) {
    val ctx = LocalContext.current
    val thumb = remember(d.id, d.state) { runCatching { BitmapFactory.decodeFile(KlioDownloads.thumb(ctx, d.id).absolutePath)?.asImageBitmap() }.getOrNull() }
    Row(Modifier.fillMaxWidth().clickable {
        when (d.state) {
            KlioDownloads.State.DONE -> ctx.startActivity(Intent(ctx, KlioOfflinePlayerActivity::class.java).putExtra("id", d.id).putExtra("title", d.title))
            KlioDownloads.State.FAILED -> KlioDownloads.start(ctx, Video().apply { videoId = d.id; title = d.title; author = d.author })
            else -> {}
        }
    }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(140.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(SURFACE)) {
            if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(d.title, 14.sp, Color.White, FontWeight.SemiBold, maxLines = 2, lineHeight = 18.sp)
            Spacer(Modifier.height(4.dp))
            val status = when (d.state) {
                KlioDownloads.State.QUEUED -> "Waiting…"
                KlioDownloads.State.DOWNLOADING -> "Downloading ${(d.progress * 100).toInt()}%  ${d.quality}"
                KlioDownloads.State.MERGING -> "Finishing…"
                KlioDownloads.State.DONE -> listOf(d.author, d.quality, "%.0f MB".format(d.bytes / 1_000_000.0)).filter { it.isNotBlank() }.joinToString(" · ")
                KlioDownloads.State.FAILED -> d.error ?: "Failed — tap to try again"
            }
            T(status, 12.sp, if (d.state == KlioDownloads.State.FAILED) Color(0xFFFF8A80) else DIM, maxLines = 2)
            if (d.state == KlioDownloads.State.DOWNLOADING || d.state == KlioDownloads.State.MERGING) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxWidth(d.progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(RED))
                }
            }
        }
        Box(Modifier.size(40.dp).clip(CircleShape).clickable { KlioDownloads.delete(ctx, d.id) }, contentAlignment = Alignment.Center) { Icon(PIcons.Trash, 18.dp, DIM) }
    }
}

// ---------------------------------------------------------------- Account and settings

@Composable
private fun AccountPage(nav: Nav) {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val accounts = remember(tick) { LumenData.accounts }
    Column(Modifier.fillMaxSize()) {
        PageBar("Account", nav)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            SectionTitle("Accounts", null) {}
            accounts.forEach { a ->
                val current = a.isSelected
                Row(Modifier.fillMaxWidth().clickable {
                    if (!current) { LumenData.selectAccount(ctx, a); nav.toast("Switched to ${a.name ?: "account"}"); nav.act.recreate() }
                }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(SURFACE)) { NetImage(a.avatarImageUrl, Modifier.fillMaxSize(), size = 120) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        T(a.name ?: "Account", 15.sp, Color.White, FontWeight.Medium)
                        a.email?.takeIf { it.isNotBlank() }?.let { T(it, 12.sp, DIM) }
                    }
                    if (current) Icon(LumenIcons.Check, 20.dp, Color.White)
                }
            }
            SheetItem("Add an account", LumenIcons.Plus) { nav.signIn() }
            if (LumenData.signedIn) SheetItem("Sign out of this account", PIcons.Close, "Removes it from Klio on this phone") {
                runCatching { yt.signInService.selectedAccount?.let { yt.signInService.removeAccount(it) } }
                tick++; nav.act.recreate()
            }
            SectionTitle("Downloads", null) {}
            val bytes = KlioDownloads.items.sumOf { it.bytes }
            SheetItem("Delete all downloads", PIcons.Trash, "%d videos · %.0f MB".format(KlioDownloads.items.size, bytes / 1_000_000.0)) {
                KlioDownloads.items.toList().forEach { KlioDownloads.delete(ctx, it.id) }; nav.toast("Downloads deleted")
            }
            SectionTitle("History", null) {}
            SheetItem("Clear what was watched in Klio", LumenIcons.History, "Your YouTube history stays (change it on youtube.com)") { LumenHistory.clear(ctx); nav.toast("Cleared") }
            SectionTitle("About", null) {}
            val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
            SheetItem("Klio for phones", null, "Version $version") {}
            if (KlioUpdater.canUpdate) {
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                SheetItem("Check for updates", LumenIcons.Refresh, KlioUpdater.status) { scope.launch { KlioUpdater.check(ctx, manual = true) } }
            }
        }
    }
}

/**
 * Sign in with a code: Google sends a code, you enter it on youtube.com/activate (on this phone or any other device),
 * and Klio signs in as soon as that's done.
 */
@Composable
private fun SignInSheet(nav: Nav, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var code by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        val d = yt.signInService.signInObserve().subscribeOn(io.reactivex.schedulers.Schedulers.io()).observeOn(io.reactivex.android.schedulers.AndroidSchedulers.mainThread())
            .subscribe({ code = it }, { error = it.message ?: "Couldn't start signing in" }, {
                nav.toast("Signed in"); onClose(); nav.act.recreate()
            })
        onDispose { d.dispose() }
    }
    Sheet(onClose) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 8.dp)) {
            T("Sign in to YouTube", 20.sp, Color.White, FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            T("1. Open youtube.com/activate — on this phone or any other device.\n2. Enter the code below and pick your account.\nKlio signs in by itself as soon as that's done.", 14.sp, DIM, maxLines = 6, lineHeight = 20.sp)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(16.dp)).background(SURFACE2).clickable {
                code?.let { c -> (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", c)); nav.toast("Code copied") }
            }, contentAlignment = Alignment.Center) {
                when {
                    error != null -> T(error ?: "", 14.sp, Color(0xFFFF8A80), maxLines = 3)
                    code == null -> Spinner()
                    else -> T(code ?: "", 30.sp, Color.White, FontWeight.Bold)
                }
            }
            if (code != null) T("Tap the code to copy it.", 12.sp, DIM, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Color.White).clickable {
                code?.let { c -> (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", c)) }
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/activate"))) }
            }, contentAlignment = Alignment.Center) { T("Open youtube.com/activate", 15.sp, Color.Black, FontWeight.SemiBold) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** "Klio 1.60 is ready": only Install now or Later close it (Back and taps outside do nothing). */
@Composable
private fun UpdateDialog() {
    val ctx = LocalContext.current
    val u = KlioUpdater.ready ?: return
    BackHandler {}
    Box(Modifier.fillMaxSize().background(Color(0xAA000000)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {},
        contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(SURFACE).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            KlioMark(36.dp, glow = true)
            Spacer(Modifier.height(14.dp))
            T("Klio ${u.name} is ready", 20.sp, Color.White, FontWeight.Bold)
            if (u.notes.isNotBlank()) { Spacer(Modifier.height(6.dp)); T(u.notes.take(160), 14.sp, DIM, maxLines = 4, lineHeight = 19.sp) }
            Spacer(Modifier.height(4.dp))
            T("You're on ${KlioUpdater.currentName}", 12.sp, DIM)
            KlioUpdater.status?.takeIf { it.startsWith("Allow") }?.let { T(it, 13.sp, Color(0xFF6EA8FF), FontWeight.Medium, maxLines = 2, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(50)).background(Color.White).clickable { KlioUpdater.install(ctx) }, contentAlignment = Alignment.Center) {
                T("Install now", 15.sp, Color.Black, FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(50)).clickable { KlioUpdater.prompt = false }, contentAlignment = Alignment.Center) {
                T("Later", 15.sp, Color.White, FontWeight.Medium)
            }
        }
    }
}

// ---------------------------------------------------------------- Video menu

@Composable
private fun VideoMenu(v: Video, nav: Nav, onSave: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val dl = KlioDownloads.state(v.videoId)
    Sheet(onClose) {
        T(titleOf(v), 15.sp, Color.White, FontWeight.SemiBold, maxLines = 2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        fun go(f: () -> Unit) { onClose(); f() }
        if (v.videoId != null) {
            if (LumenData.signedIn) SheetItem("Save to playlist", PIcons.Save) { go(onSave) }
            if (!v.isLive) when (dl?.state) {
                KlioDownloads.State.DONE -> {
                    SheetItem("Play offline", LumenIcons.Play) { go { ctx.startActivity(Intent(ctx, KlioOfflinePlayerActivity::class.java).putExtra("id", dl.id).putExtra("title", dl.title)) } }
                    SheetItem("Delete download", PIcons.Trash) { go { KlioDownloads.delete(ctx, dl.id); nav.toast("Download deleted") } }
                }
                KlioDownloads.State.DOWNLOADING, KlioDownloads.State.QUEUED, KlioDownloads.State.MERGING ->
                    SheetItem("Cancel download", PIcons.Close) { go { KlioDownloads.delete(ctx, dl.id); nav.toast("Download cancelled") } }
                else -> SheetItem("Download", LumenIcons.Download) { go { KlioDownloads.start(ctx, v); nav.toast("Downloading — see Library") } }
            }
        }
        if (v.playlistId != null && v.videoId == null) SheetItem("Open playlist", LumenIcons.Library) { go { nav.push(Screen.Playlist(v)) } }
        SheetItem("Share", PIcons.Share) { go { share(ctx, v) } }
        if (!v.isChannel && (v.channelId != null || v.videoId != null)) SheetItem("Go to channel", LumenIcons.You, v.author) { go { nav.push(Screen.Channel(Video().apply { channelId = v.channelId; author = v.author; videoId = v.videoId })) } }
        if (v.videoId != null && LumenHistory.ids(ctx).contains(v.videoId)) SheetItem("Remove from Klio's history", LumenIcons.History) { go { LumenHistory.remove(ctx, v.videoId); nav.toast("Removed") } }
    }
}

@Composable
private fun SaveToSheet(v: Video) {
    val id = v.videoId ?: return
    val lists = remember { mutableStateListOf<Triple<String, String, Boolean>>() }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(id) {
        runCatching { yt.mediaItemService.getPlaylistsInfoObserve(id).first() }.getOrNull()?.forEach { pl -> lists += Triple(pl.playlistId, pl.title, pl.isSelected) }
        loading = false
    }
    T("Save to…", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    if (loading) Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { Spinner() }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        lists.forEachIndexed { i, (pid, title, saved) ->
            SheetItem(title, checked = saved) {
                (if (saved) yt.mediaItemService.removeFromPlaylistObserve(pid, id) else yt.mediaItemService.addToPlaylistObserve(pid, id)).fire()
                lists[i] = Triple(pid, title, !saved)
            }
        }
    }
}

// ---------------------------------------------------------------- Offline player

/** Plays a downloaded video full screen (Android's own player, works without internet). */
class KlioOfflinePlayerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val id = intent.getStringExtra("id") ?: run { finish(); return }
        val file = KlioDownloads.file(this, id)
        if (!file.exists()) { finish(); return }
        val root = FrameLayout(this).apply { setBackgroundColor(android.graphics.Color.BLACK) }
        val video = VideoView(this)
        root.addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER))
        setContentView(root)
        val controls = MediaController(this)
        controls.setAnchorView(video)
        video.setMediaController(controls)
        video.setVideoPath(file.absolutePath)
        val key = "offline_pos_$id"
        val prefs = getSharedPreferences("klio_offline", Context.MODE_PRIVATE)
        video.setOnPreparedListener { video.seekTo(prefs.getInt(key, 0)); video.start(); controls.show(2500) }
        video.setOnCompletionListener { prefs.edit().remove(key).apply(); finish() }
        this.video = video; this.prefs = prefs; this.key = key
    }

    private var video: VideoView? = null
    private var prefs: android.content.SharedPreferences? = null
    private var key: String? = null

    override fun onPause() {
        super.onPause()
        val v = video ?: return
        if (v.duration > 0 && v.currentPosition < v.duration - 3000) prefs?.edit()?.putInt(key, v.currentPosition)?.apply()
        v.pause()
    }
}
