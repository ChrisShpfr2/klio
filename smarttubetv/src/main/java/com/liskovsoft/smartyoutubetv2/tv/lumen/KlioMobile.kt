package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private val BG = Color(0xFF0E0E12)
private val SURFACE = Color(0xFF1C1C23)
private val DIM = Color(0xFFA3A3AE)

/**
 * Klio for phones and tablets (the `-PklioMobile` build), upright: YouTube-app style — a feed of big thumbnails (one
 * column on a phone, two to four on a tablet, by width), tabs at the bottom (Home, Explore, Subscriptions, Library),
 * search at the top, and downloads for offline in the Library. Videos play in Klio's player, full screen and sideways;
 * downloads play offline in [KlioOfflinePlayerActivity]. Feeds, accounts and profiles are the same as on the TV
 * (LumenData).
 */
class KlioMobileActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0E0E12.toInt()
        window.navigationBarColor = 0xFF15151B.toInt()
        LumenData.init(this)
        ProfileSettings.sync(this)
        KlioPlayerDefaults.apply(this)
        KlioDownloads.load(this)
        setContent {
            CompositionLocalProvider(LocalLumen provides GlassTheme, LocalConfig provides remember { LumenConfig(this) }) { MobileApp() }
        }
    }

    override fun onResume() {
        super.onResume()
        // What you watched (here, on the TV or on YouTube): the red progress lines under the thumbnails.
        lifecycleScope.launch { runCatching { LumenData.loadYtProgress() } }
    }
}

private enum class Tab(val label: String) { HOME("Home"), EXPLORE("Explore"), SUBS("Subscriptions"), LIBRARY("Library") }

/** The chips above the home feed. */
private val CHIPS: List<Pair<String, Hub?>> = listOf("For you" to null) + listOf(
    Hub.NEW_TO_YOU, Hub.LIVE, Hub.TRENDING, Hub.GAMING, Hub.NEWS, Hub.SPORTS, Hub.LEARNING, Hub.PODCASTS, Hub.TECH, Hub.COMEDY, Hub.COOKING,
).map { it.label to it }

@Composable
private fun MobileApp() {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(Tab.HOME) }
    var searching by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Video?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(2600); message = null } }
    BackHandler(enabled = sheet != null || searching || tab != Tab.HOME) {
        when { sheet != null -> sheet = null; searching -> searching = false; else -> tab = Tab.HOME }
    }
    Box(Modifier.fillMaxSize().background(BG)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar(onSearch = { searching = true })
            Box(Modifier.weight(1f)) {
                val onMenu: (Video) -> Unit = { sheet = it }
                when (tab) {
                    Tab.HOME -> HomeFeed(onMenu)
                    Tab.EXPLORE -> Feed("explore", { LumenData.hub(Hub.EXPLORE) }, onMenu)
                    Tab.SUBS -> Feed("subs", { LumenData.subscriptions() }, onMenu)
                    Tab.LIBRARY -> Library(onMenu)
                }
            }
            BottomBar(tab) { tab = it }
        }
        if (searching) SearchScreen(onClose = { searching = false }, onMenu = { sheet = it })
        sheet?.let { v -> VideoSheet(v, onClose = { sheet = null }, onMessage = { message = it }) }
        message?.let { m ->
            Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 84.dp), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xF0303038)).padding(horizontal = 18.dp, vertical = 10.dp)) { T(m, 14.sp, Color.White) }
            }
        }
    }
}

@Composable
private fun TopBar(onSearch: () -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        KlioMark(28.dp)
        Spacer(Modifier.width(8.dp))
        T("Klio", 21.sp, Color.White, FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onSearch), contentAlignment = Alignment.Center) { Icon(LumenIcons.Search, 24.dp, Color.White) }
        val avatar = LumenData.accountAvatar
        Box(Modifier.padding(start = 6.dp).size(34.dp).clip(CircleShape).background(SURFACE).clickable { if (!LumenData.signedIn) LumenData.signIn(ctx) },
            contentAlignment = Alignment.Center) {
            if (avatar != null) NetImage(avatar, Modifier.fillMaxSize(), size = 96) else Icon(LumenIcons.You, 20.dp, Color.White)
        }
    }
}

@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp).background(Color(0xFF15151B)), verticalAlignment = Alignment.CenterVertically) {
        Tab.values().forEach { t ->
            val on = t == tab
            val icon = when (t) { Tab.HOME -> LumenIcons.Home; Tab.EXPLORE -> LumenIcons.Explore; Tab.SUBS -> LumenIcons.Subscriptions; Tab.LIBRARY -> LumenIcons.Library }
            Column(Modifier.weight(1f).fillMaxHeight().clickable { onTab(t) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0x33FFFFFF) else Color.Transparent).padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Icon(icon, 22.dp, if (on) Color.White else DIM)
                }
                Spacer(Modifier.height(3.dp))
                T(t.label, 11.sp, if (on) Color.White else DIM, if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun HomeFeed(onMenu: (Video) -> Unit) {
    var chip by remember { mutableStateOf(0) }
    val (label, hub) = CHIPS[chip]
    Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CHIPS.forEachIndexed { i, (l, _) ->
                val on = i == chip
                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Color.White else SURFACE).clickable { chip = i }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    T(l, 14.sp, if (on) Color.Black else Color.White, FontWeight.Medium)
                }
            }
        }
        Feed("home:$label", { if (hub == null) LumenData.home() else LumenData.hub(hub) }, onMenu)
    }
}

/** A feed: every row of [load] as one list of big cards; more is loaded at the end. */
@Composable
private fun Feed(key: String, load: () -> Flow<List<Row>>, onMenu: (Video) -> Unit) {
    var rows by remember(key) { mutableStateOf<List<Row>>(emptyList()) }
    var loading by remember(key) { mutableStateOf(true) }
    var failed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        load().catch { failed = true; loading = false }.collect { rows = it; loading = false }
    }
    val videos = remember(rows) { rows.flatMap { it.videos }.filter { it.videoId != null || it.playlistId != null || it.channelId != null }.distinctBy { it.videoId ?: it.playlistId ?: it.channelId } }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var more by remember(key) { mutableStateOf(false) }
    val nearEnd by remember { derivedStateOf { val l = grid.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, rows) {
        if (nearEnd && !more && rows.isNotEmpty()) {
            more = true
            val last = rows.last()
            runCatching { LumenData.more(last) }.getOrNull()?.let { r -> if (r.videos.isNotEmpty()) rows = rows.dropLast(1) + last.copy(videos = last.videos + r.videos) }
            more = false
        }
    }
    when {
        loading -> Center("Loading…")
        failed && videos.isEmpty() -> Center("Couldn't load this. Check the connection.")
        videos.isEmpty() -> Center("Nothing here yet")
        else -> VideoGrid(videos, grid, onMenu)
    }
}

@Composable
private fun VideoGrid(videos: List<Video>, grid: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState(), onMenu: (Video) -> Unit, header: (@Composable () -> Unit)? = null) {
    // One column on a phone held upright, two or more on a tablet or sideways (cards at least 300 dp wide).
    LazyVerticalGrid(GridCells.Adaptive(300.dp), state = grid, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        itemsIndexed(videos, key = { i, v -> "${v.videoId ?: v.playlistId ?: v.channelId}#$i" }) { _, v -> VideoCard(v, onMenu) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoCard(v: Video, onMenu: (Video) -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = { LumenData.open(ctx, v) }, onLongClick = { onMenu(v) })) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(SURFACE)) {
            NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 720)
            v.badge?.takeIf { it.isNotBlank() }?.let { b ->
                Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    T(b, 12.sp, Color.White, FontWeight.SemiBold)
                }
            }
            val p = LumenData.progress(v)
            if (p > 0.01f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(Color(0xFFFF3B3B)))
            }
            KlioDownloads.state(v.videoId)?.takeIf { it.state == KlioDownloads.State.DONE }?.let {
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(CircleShape).background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                    Icon(LumenIcons.Download, 15.dp, Color.White)
                }
            }
        }
        Row(Modifier.padding(top = 10.dp)) {
            Column(Modifier.weight(1f)) {
                T(v.getTitleFull() ?: v.title ?: "", 15.sp, Color.White, FontWeight.SemiBold, maxLines = 2, lineHeight = 20.sp)
                Spacer(Modifier.height(4.dp))
                val meta = listOfNotNull(v.author?.takeIf { it.isNotBlank() }, LumenData.viewsOf(v)).joinToString(" · ")
                T(meta, 12.5.sp, DIM, maxLines = 2, lineHeight = 17.sp)
            }
            Box(Modifier.size(36.dp).clip(CircleShape).clickable { onMenu(v) }, contentAlignment = Alignment.Center) { T("⋮", 20.sp, DIM, FontWeight.Bold) }
        }
    }
}

@Composable
private fun Center(text: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { T(text, 15.sp, DIM) }

// ---------------------------------------------------------------- Search

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SearchScreen(onClose: () -> Unit, onMenu: (Video) -> Unit) {
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(text) { kotlinx.coroutines.delay(250); suggestions = runCatching { LumenData.suggestions(text) }.getOrDefault(emptyList()) }
    fun go(q: String) { if (q.isBlank()) return; text = q; query = q; keyboard?.hide() }
    Column(Modifier.fillMaxSize().background(BG).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) { T("←", 22.sp, Color.White) }
            Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(50)).background(SURFACE).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) T("Search YouTube", 16.sp, DIM)
                BasicTextField(text, { text = it; query = null }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go(text) }))
            }
        }
        val q = query
        if (q != null) Feed("search:$q", { LumenData.search(q) }, onMenu)
        else LazyColumn(Modifier.fillMaxSize()) {
            items(suggestions) { s ->
                Row(Modifier.fillMaxWidth().clickable { go(s) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(LumenIcons.Search, 18.dp, DIM); Spacer(Modifier.width(16.dp)); T(s, 16.sp, Color.White)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Library

@Composable
private fun Library(onMenu: (Video) -> Unit) {
    val ctx = LocalContext.current
    var history by remember { mutableStateOf<List<Video>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<Video>>(emptyList()) }
    LaunchedEffect(Unit) { runCatching { LumenData.history().catch { }.collect { r -> history = r.flatMap { it.videos }.take(30) } } }
    LaunchedEffect(Unit) { runCatching { LumenData.playlists().catch { }.collect { r -> playlists = r.flatMap { it.videos }.take(30) } } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Section("Downloads") }
        if (KlioDownloads.items.isEmpty()) item {
            T("Videos you download play here without internet. Hold a video (or ⋮) and pick Download.", 14.sp, DIM, maxLines = 3, modifier = Modifier.padding(horizontal = 16.dp))
        }
        items(KlioDownloads.items.toList(), key = { "dl:" + it.id }) { d -> DownloadRow(d) }
        if (history.isNotEmpty()) {
            item { Section("History") }
            item { MiniRow(history, onMenu) }
        }
        if (playlists.isNotEmpty()) {
            item { Section("Playlists") }
            item { MiniRow(playlists, onMenu) }
        }
        item { Section("Account") }
        item {
            val accounts = remember { LumenData.accounts }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { a ->
                    val current = LumenData.accountName == a.name
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SURFACE).clickable {
                        if (!current) { LumenData.selectAccount(ctx, a); (ctx as? android.app.Activity)?.recreate() }
                    }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(a.name ?: "Account", 15.sp, Color.White, FontWeight.Medium, Modifier.weight(1f))
                        if (current) T("current", 12.sp, DIM)
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SURFACE).clickable { if (LumenData.signedIn) LumenData.addAccount(ctx) else LumenData.signIn(ctx) }.padding(14.dp)) {
                    T(if (LumenData.signedIn) "Add an account" else "Sign in", 15.sp, Color.White, FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) = T(title, 19.sp, Color.White, FontWeight.Bold, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 10.dp))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniRow(videos: List<Video>, onMenu: (Video) -> Unit) {
    val ctx = LocalContext.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(videos, key = { it.videoId ?: it.playlistId ?: it.hashCode().toString() }) { v ->
            Column(Modifier.width(180.dp).combinedClickable(onClick = { LumenData.open(ctx, v) }, onLongClick = { onMenu(v) })) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(SURFACE)) {
                    NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 360)
                    val p = LumenData.progress(v)
                    if (p > 0.01f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(p.coerceIn(0f, 1f)).height(3.dp).background(Color(0xFFFF3B3B)))
                }
                Spacer(Modifier.height(6.dp))
                T(v.getTitleFull() ?: v.title ?: "", 13.sp, Color.White, FontWeight.Medium, maxLines = 2, lineHeight = 17.sp)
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
        Box(Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(SURFACE)) {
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
                    Box(Modifier.fillMaxWidth(d.progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(Color(0xFFFF3B3B)))
                }
            }
        }
        Box(Modifier.size(40.dp).clip(CircleShape).clickable { KlioDownloads.delete(ctx, d.id) }, contentAlignment = Alignment.Center) { T("✕", 16.sp, DIM) }
    }
}

// ---------------------------------------------------------------- Video actions

@Composable
private fun VideoSheet(v: Video, onClose: () -> Unit, onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val dl = KlioDownloads.state(v.videoId)
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClick = onClose), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(SURFACE).clickable(enabled = false) {}
            .navigationBarsPadding().padding(vertical = 12.dp)) {
            T(v.getTitleFull() ?: v.title ?: "", 15.sp, Color.White, FontWeight.SemiBold, maxLines = 2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            @Composable fun Item(label: String, f: () -> Unit) =
                Row(Modifier.fillMaxWidth().clickable { onClose(); f() }.padding(horizontal = 20.dp, vertical = 15.dp)) { T(label, 16.sp, Color.White) }
            if (v.videoId != null && !v.isLive) {
                when (dl?.state) {
                    KlioDownloads.State.DONE -> {
                        Item("Play offline") { ctx.startActivity(Intent(ctx, KlioOfflinePlayerActivity::class.java).putExtra("id", dl.id).putExtra("title", dl.title)) }
                        Item("Delete download") { KlioDownloads.delete(ctx, dl.id); onMessage("Download deleted") }
                    }
                    KlioDownloads.State.DOWNLOADING, KlioDownloads.State.QUEUED, KlioDownloads.State.MERGING ->
                        Item("Cancel download") { KlioDownloads.delete(ctx, dl.id); onMessage("Download cancelled") }
                    else -> Item("Download") { KlioDownloads.start(ctx, v); onMessage("Downloading — see Library") }
                }
            }
            if (v.channelId != null || v.author != null) Item("Go to channel") { LumenData.channel(ctx, v) }
            Item("More options") { LumenData.menu(ctx, v) }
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
        root.addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, android.view.Gravity.CENTER))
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

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = super.onKeyDown(keyCode, event)
}
