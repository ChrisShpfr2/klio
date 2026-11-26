package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- Shared bits

@Composable
fun PageTitle(title: String, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    val t = LocalLumen.current
    Row(Modifier.fillMaxWidth().padding(start = Space.page, end = Space.page, top = 34.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, 34.sp, t.text, FontWeight.SemiBold)
            if (subtitle != null) T(subtitle, 15.sp, t.textDim)
        }
        actions()
    }
}

@Composable
fun FeedRows(key: String, style: CardStyle, cardWidth: Dp = 280.dp, empty: String = "Nothing here yet", source: () -> kotlinx.coroutines.flow.Flow<List<Row>>) {
    val s = LocalState.current
    val t = LocalLumen.current
    val f = s.feed(key, source = source)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LazyColumn(state = list, modifier = Modifier.upWithinList(list), contentPadding = PaddingValues(start = Space.page, bottom = 60.dp)) {
        when {
            f.rows.value.isEmpty() && f.loading.value -> item { Loading() }
            f.rows.value.isEmpty() -> item { Empty(if (LumenData.signedIn) f.error.value ?: empty else empty) }
            else -> itemsIndexed(f.rows.value.distinctBy { it.key }, key = { _, r -> r.key }) { i, r ->
                CardRow(r.title, r.videos, cardWidth, style, if (i == 0) Modifier.scrollTopOnFocus(list, scope) else Modifier, onFocus = { s.focused = it }, onEnd = { s.more(key, r) })
            }
        }
    }
}

@Composable
fun FeedGrid(key: String, columns: Int, style: CardStyle, shorts: Boolean = false, header: @Composable () -> Unit = {}, filter: (Video) -> Boolean = { true }, source: () -> kotlinx.coroutines.flow.Flow<List<Row>>) {
    val s = LocalState.current
    val f = s.feed(key, source = source)
    val cfg = LocalConfig.current
    val all = cfg.keep(f.rows.value.flatMap { it.videos }.filter(filter).distinctBy { it.videoId ?: it.title }, cap = false, topics = false)
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Fixed(columns), state = gridState, modifier = Modifier.upWithinList(gridState), contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
        when {
            all.isEmpty() && f.loading.value -> item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { Loading() }
            all.isEmpty() -> item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { Empty(f.error.value ?: "Nothing here yet") }
            else -> items(all.size) { i ->
                val v = all[i]
                if (i >= all.size - 6) LaunchedEffect(all.size) { f.rows.value.lastOrNull()?.let { s.more(key, it) } }
                if (shorts || v.isShorts) ShortCard(v, 200.dp, onFocus = { s.focused = it }) else VideoCard(v, 400.dp, style, onFocus = { s.focused = it })
            }
        }
    }
}

@Composable fun Loading() {
    val t = LocalLumen.current
    val a by rememberInfiniteTransition(label = "l").animateFloat(0.3f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "l")
    T("Loading…", 18.sp, t.textDim.copy(alpha = a), modifier = Modifier.padding(vertical = 30.dp))
}

@Composable fun Empty(msg: String) {
    val t = LocalLumen.current
    Column(Modifier.padding(vertical = 30.dp)) {
        T(msg, 18.sp, t.textDim, maxLines = 3)
        if (!LumenData.signedIn) { Spacer(Modifier.height(14.dp)); SignInHint() }
    }
}

// ---------------------------------------------------------------- Pages

@Composable fun ShortsGrid() {
    PageTitle("Shorts")
    Box(Modifier.padding(top = 100.dp)) { FeedGrid("shorts", 6, CardStyle.OVERLAY, shorts = true) { LumenData.shorts() } }
}

@Composable fun SubscriptionsPage(style: CardStyle) {
    val st = LocalState.current
    Column {
        PageTitle("Subscriptions", if (LumenData.signedIn) null else "Sign in to see your subscriptions")
        ChannelBubbles()
        Spacer(Modifier.height(10.dp))
        FilterBar(onRefresh = { st.refreshFeeds("subs") })
        Spacer(Modifier.height(10.dp))
        FeedGrid("subs", 3, style) { LumenData.subscriptions() }
    }
}

/** Your channels as round pictures (with LIVE under the ones streaming now); a channel opens its page. */
@Composable fun ChannelBubbles(size: Dp = 76.dp) {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val f = s.feed("channels") { LumenData.channels() }
    val ytHistory = s.feed("history") { LumenData.history() }.rows.value
    // The channels you watch most first (Klio's history on this TV plus your YouTube history); the rest as YouTube
    // orders them (new uploads first).
    val channels = remember(f.rows.value, ytHistory, LumenHistory.tick.intValue) {
        val watched = (LumenHistory.all(ctx) + ytHistory.flatMap { it.videos }).distinctBy { it.videoId ?: it.title }
        val byId = watched.groupingBy { it.channelId.orEmpty() }.eachCount()
        val byName = watched.groupingBy { runCatching { it.getAuthor() }.getOrNull().orEmpty().lowercase() }.eachCount()
        f.rows.value.flatMap { it.videos }.distinctBy { it.channelId ?: it.title }.withIndex()
            .sortedWith(compareByDescending<IndexedValue<Video>> { (_, c) -> maxOf(byId[c.channelId.orEmpty()] ?: 0, byName[c.title.orEmpty().lowercase()] ?: 0) }.thenBy { it.index })
            .map { it.value }
    }
    if (channels.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = Space.page), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        items(channels, key = { it.channelId ?: it.title ?: "" }) { c ->
            Focusable(onClick = { s.openChannel(c) }, onLongClick = { LumenData.menu(ctx, c) }) { focused ->
                Column(Modifier.width(size + 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(size).scale(if (focused) 1.1f else 1f).clip(CircleShape)
                            .border(if (focused || c.hasNewContent) 3.dp else 0.dp, if (focused) t.focusBrush else SolidColor(t.live), CircleShape)
                            .background(t.surface),
                    ) { NetImage(c.cardImageUrl, Modifier.fillMaxSize(), size = 240) }
                    Spacer(Modifier.height(6.dp))
                    T(c.title ?: "", 12.sp, t.text, FontWeight.Medium)
                    if (c.isLive) T("LIVE", 10.sp, t.live, FontWeight.Bold)
                }
            }
        }
    }
}

@Composable fun YouPage(style: CardStyle) {
    val s0 = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    Column {
        PageTitle("You", LumenData.accountName ?: "Not signed in") {
            Pill(if (LumenData.signedIn) "Switch profile" else "Sign in", false, icon = LumenIcons.You) { if (LumenData.signedIn) s0.profilesOpen = true else LumenData.signIn(ctx) }
        }
        Box(Modifier.weight(1f)) {
            val s = LocalState.current
            val history = s.feed("history") { LumenData.history() }
            val lists = s.feed("playlists") { LumenData.playlists() }
            LazyColumn(contentPadding = PaddingValues(start = Space.page, bottom = 60.dp)) {
                history.rows.value.firstOrNull()?.let { r -> item { CardRow("History", r.videos, 280.dp, style, onFocus = { s.focused = it }, onEnd = { s.more("history", r) }) } }
                items(lists.rows.value.distinctBy { it.key }, key = { it.key }) { r -> CardRow(r.title, r.videos, 280.dp, style, onFocus = { s.focused = it }) }
                if (history.rows.value.isEmpty() && lists.rows.value.isEmpty()) item { if (history.loading.value) Loading() else Empty("Your history and playlists show up here.") }
            }
        }
    }
}

@Composable fun LibraryPage(style: CardStyle) {
    Column {
        PageTitle("Library", "Your playlists, Watch later and liked videos")
        FeedRows("playlists", style, empty = "Sign in to see your playlists.") { LumenData.playlists() }
    }
}

@Composable fun LivePage(style: CardStyle) {
    val s = LocalState.current
    Column {
        PageTitle("Live", "From your subscriptions, then everything live now")
        val subs = s.feed("subs") { LumenData.subscriptions() }
        val liveSubs = LumenData.liveNow(subs.rows.value)
        LazyColumn(contentPadding = PaddingValues(start = Space.page, bottom = 60.dp)) {
            if (liveSubs.isNotEmpty()) item { CardRow("Your subscriptions are live", liveSubs, 380.dp, CardStyle.LIVE, titleIcon = "●", onFocus = { s.focused = it }) }
            item { LiveRows(style) }
            // Streams that have finished: their own section, under everything that's live now.
            val endedSubs = LumenData.endedIn(subs.rows.value)
            if (endedSubs.isNotEmpty()) item { CardRow("Ended — from your subscriptions", endedSubs, 300.dp, style, onFocus = { s.focused = it }) }
        }
    }
}

@Composable private fun LiveRows(style: CardStyle) {
    val s = LocalState.current
    val f = s.feed("hub:LIVE") { LumenData.live() }
    Column {
        // Live rows first (LIVE cards), the "Ended recently" row last in plain cards.
        f.rows.value.sortedBy { it.key == "live:ended" }.forEach { r -> CardRow(r.title.ifBlank { "Live now" }, r.videos, 300.dp, if (r.key == "live:ended") style else CardStyle.LIVE, onFocus = { s.focused = it }) }
        if (f.rows.value.isEmpty() && f.loading.value) Loading()
    }
}

@Composable fun HubPage(style: CardStyle) {
    val s = LocalState.current
    Column {
        PageTitle(s.hub.label)
        FeedRows("hub:" + s.hub.name, style) { LumenData.hub(s.hub) }
    }
}

// ---------------------------------------------------------------- Search, with dictation

/**
 * Search: type with the remote's keyboard, or dictate. The mic uses Android's speech recognizer where there is one
 * (Google TV, Android TV), showing the words live as you speak; on Fire TV, holding the remote's voice button while
 * the field is selected types what you say (Fire OS dictation). Suggestions come as you type; results are rows.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun SearchPage() {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(s.searchQuery) }
    var submitted by remember { mutableStateOf(s.searchQuery) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var listening by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    val field = remember { FocusRequester() }
    // The field is a button until OK is pressed on it: only then the keyboard opens (moving past it never does).
    val fieldBtn = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    // While typing: suggestions, and the results already load behind the keyboard (no need to type it all).
    LaunchedEffect(text) {
        delay(250)
        suggestions = if (text.isNotBlank() && LumenConfig(ctx).suggestions) LumenData.suggestions(text) else emptyList()
        delay(450)
        val q = text.trim()
        if (editing && q.length >= 2 && q != submitted) { submitted = q; s.searchQuery = q }
    }
    LaunchedEffect(Unit) { delay(300); if (FocusGate.auto) runCatching { fieldBtn.requestFocus() } }

    val recognizer = remember { if (SpeechRecognizer.isRecognitionAvailable(ctx)) SpeechRecognizer.createSpeechRecognizer(ctx) else null }
    DisposableEffect(recognizer) { onDispose { runCatching { recognizer?.destroy() } } }
    fun submit(q: String) { if (q.isBlank()) return; text = q; submitted = q; s.searchQuery = q; s.refresh("search:$q") }
    fun dictate() {
        val r = recognizer
        if (r == null) {
            hint = "Press OK on the search field, then hold the voice button on your remote and speak."
            runCatching { fieldBtn.requestFocus() }
            return
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { listening = true; partial = "" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(e: Int) { listening = false; hint = "Didn't catch that — try again, or hold the remote's voice button." }
            override fun onResults(b: Bundle?) {
                listening = false
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { submit(it) }
            }
            override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial = it; text = it } }
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        val lang = LumenPrefs.dictationLanguage(ctx)
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (lang.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        })
    }

    val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // The remote's mic / search key: straight into the field, keyboard up.
    LaunchedEffect(s.searchFocusTick) { if (s.searchFocusTick > 0) { delay(250); editing = true } }
    // Typing: the text field takes focus and the keyboard opens.
    LaunchedEffect(editing) { if (editing) { delay(60); runCatching { field.requestFocus() }; kb?.show() } }
    val cfg = LocalConfig.current
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // After a search, focus goes to the first result as soon as there is one (not to whatever is near — the menu).
    val firstResult = remember { FocusRequester() }
    val searchButton = remember { FocusRequester() }
    var wantResults by remember { mutableStateOf(false) }
    /** Done typing: focus goes to the field button first (never lost to the menu), then to the first result. */
    fun stopEditing(toResults: Boolean) {
        runCatching { fieldBtn.requestFocus() }
        editing = false
        if (toResults) wantResults = true
    }
    fun go() {
        val q = text.trim(); if (q.isEmpty()) return
        submit(q); cfg.rememberSearch(q); kb?.hide()
        stopEditing(true)
    }
    // The keyboard closed (Back on it, or its own button): the search so far stays, focus goes to its first result.
    var fieldHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var was = Ime.visible
        snapshotFlow { Ime.visible }.collect { v ->
            if (was && !v && editing) {
                val q = text.trim()
                if (q.isNotBlank()) { if (q != submitted) submit(q); cfg.rememberSearch(q) }
                stopEditing(q.isNotBlank())
            }
            was = v
        }
    }
    fun pick(q: String) { text = q; submit(q); cfg.rememberSearch(q); kb?.hide(); stopEditing(true) }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Search")
        // Room for the BTC price window at the top right when it's on.
        Row(Modifier.padding(start = Space.page, end = if (BtcTicker.on) 250.dp else Space.page), verticalAlignment = Alignment.CenterVertically) {
            var fieldFocused by remember { mutableStateOf(false) }
            Box(
                Modifier.weight(1f).height(56.dp).clip(CircleShape).background(Color(0x33FFFFFF))
                    .border(2.dp, if (fieldFocused || editing) t.focusBrush else SolidColor(t.glassBorder), CircleShape),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (editing) Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) T("Type to search — or say it", 19.sp, t.textDim)
                    BasicTextField(
                        text, { text = it }, singleLine = true,
                        textStyle = TextStyle(color = t.text, fontSize = 19.sp),
                        cursorBrush = SolidColor(t.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        // Fire TV's keyboard has no Search key, only Next (and others have Done / Go): all of them search.
                        keyboardActions = KeyboardActions(onSearch = { go() }, onNext = { go() }, onDone = { go() }, onGo = { go() }, onSend = { go() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { f ->
                            // Focus left the text field some other way: back to the button look (not on the first
                            // report, which comes before the field has taken focus at all).
                            if (!f.isFocused && fieldHasFocus && editing && !Ime.visible) editing = false
                            fieldHasFocus = f.isFocused
                        }.onPreviewKeyEvent { k ->
                            val e = k.nativeKeyEvent
                            if (e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN || e.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                                if (e.action == android.view.KeyEvent.ACTION_DOWN) { kb?.hide(); stopEditing(text.isNotBlank()) }
                                return@onPreviewKeyEvent true
                            }
                            if ((e.keyCode == android.view.KeyEvent.KEYCODE_ENTER || e.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER || e.keyCode == android.view.KeyEvent.KEYCODE_SEARCH) && e.action == android.view.KeyEvent.ACTION_UP) { go(); true } else false
                        },
                    )
                } else Focusable(Modifier.fillMaxSize().focusRequester(fieldBtn), onFocus = null, onClick = { editing = true }) { f ->
                    LaunchedEffect(f) { fieldFocused = f }
                    Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(LumenIcons.Search, 20.dp, if (f) t.text else t.textDim); Spacer(Modifier.width(12.dp))
                        T(text.ifEmpty { "Search YouTube" }, 19.sp, if (text.isEmpty()) t.textDim else t.text, modifier = Modifier.weight(1f))
                        if (f) T("OK to type", 13.sp, t.textDim)
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            MicButton(listening) { dictate() }
            Spacer(Modifier.width(12.dp))
            Pill("Search", false, Modifier.focusRequester(searchButton), icon = LumenIcons.Search) { go() }
        }
        if (listening) T("Listening…  $partial", 18.sp, t.accent, FontWeight.Medium, modifier = Modifier.padding(start = Space.page + 24.dp, top = 10.dp))
        hint?.let { T(it, 15.sp, t.textDim, maxLines = 2, modifier = Modifier.padding(start = Space.page + 24.dp, top = 10.dp)) }
        // Suggestions for what's typed so far (still there after the keyboard closes), and always your recent searches.
        val recent = cfg.recentSearches.split('\n').filter { it.isNotBlank() }
        val sugg = if (text.isNotBlank()) suggestions.filter { !it.equals(submitted, true) || it != text } else emptyList()
        Spacer(Modifier.height(10.dp))
        if (sugg.isNotEmpty()) LazyRow(Modifier.loopFocus(false), contentPadding = PaddingValues(horizontal = Space.page, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(sugg) { q -> Pill(q, q.equals(submitted, true), icon = LumenIcons.Search) { pick(q) } }
        }
        if (recent.isNotEmpty()) LazyRow(Modifier.loopFocus(false), contentPadding = PaddingValues(horizontal = Space.page, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(recent) { q -> Pill(q, false, icon = LumenIcons.History) { pick(q) } }
        }
        if (submitted.isNotBlank()) {
            // YouTube's own search filters.
            LazyRow(contentPadding = PaddingValues(horizontal = Space.page, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SearchFilter.values().toList()) { f -> Pill(f.label, filter == f, onFocusSelect = false) { filter = f } }
            }
            Box(Modifier.weight(1f)) { SearchResults(submitted, filter, firstResult, wantResults) { wantResults = false } }
        }
    }
}

/** Search filters, mapped to YouTube's search options. */
enum class SearchFilter(val label: String, val options: Int) {
    ALL("All", 0),
    VIDEOS("Videos", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.TYPE_VIDEO),
    CHANNELS("Channels", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.TYPE_CHANNEL),
    PLAYLISTS("Playlists", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.TYPE_PLAYLIST),
    LIVE("Live now", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.FEATURE_LIVE),
    TODAY("Today", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.UPLOAD_DATE_TODAY),
    WEEK("This week", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.UPLOAD_DATE_THIS_WEEK),
    VIEWS("Most viewed", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.SORT_BY_VIEW_COUNT),
    NEWEST("Newest", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.SORT_BY_UPLOAD_DATE),
    LONG("Over 20 min", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.DURATION_OVER_20),
    UHD("4K", com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.FEATURE_4K),
}

/**
 * Results as a gallery: channels it found as round pictures on top, then every video and playlist in a grid (the rows
 * YouTube sends, flattened, without repeats), loading more as you reach the end. What you've already watched is left
 * out (Settings → Search & voice).
 */
@Composable
fun SearchResults(q: String, filter: SearchFilter, first: FocusRequester? = null, takeFocus: Boolean = false, onFocused: () -> Unit = {}) {
    val s = LocalState.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    val key = "search:$q:${filter.name}"
    val f = s.feed(key) { LumenData.search(q, filter.options) }
    val watched = remember(LumenHistory.tick.intValue) { LumenHistory.ids(ctx) }
    val all = f.rows.value.flatMap { it.videos }.distinctBy { it.videoId ?: it.playlistId ?: it.channelId ?: it.title }
    val channels = all.filter { it.isChannel }
    val videos = all.filter { !it.isChannel }.filter { v ->
        !cfg.searchHideWatched || (v.videoId !in watched && LumenData.progress(v) < 30f)
    }.let { cfg.keep(it, cap = false, topics = false) }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    // The first result takes focus once it's there (after a search).
    if (takeFocus && first != null && (videos.isNotEmpty() || channels.isNotEmpty())) LaunchedEffect(q, filter, videos.size > 0) {
        // The grid may not be laid out yet: try again for a moment.
        for (i in 0 until 12) { kotlinx.coroutines.delay(100); if (runCatching { grid.scrollToItem(0); first.requestFocus() }.isSuccess) break }
        onFocused()
    }
    LazyVerticalGrid(
        GridCells.Fixed(4), state = grid, modifier = Modifier.upWithinList(grid),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = 10.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        val full = { _: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope -> androidx.compose.foundation.lazy.grid.GridItemSpan(4) }
        if (channels.isNotEmpty()) item(span = full) {
            Column {
                T("Channels", 18.sp, LocalLumen.current.text, FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp)) { items(channels) { c -> ChannelBubble(c, 84.dp, if (c === channels.first() && first != null) Modifier.focusRequester(first) else Modifier) } }
            }
        }
        when {
            videos.isEmpty() && f.loading.value -> item(span = full) { Loading() }
            videos.isEmpty() -> item(span = full) { Empty(f.error.value ?: if (all.isNotEmpty()) "Only videos you've already watched — or try another filter" else "No results for \"$q\"") }
            else -> items(videos.size, key = { i -> (videos[i].videoId ?: videos[i].playlistId ?: "") + i }) { i ->
                val v = videos[i]
                if (i >= videos.size - 8) LaunchedEffect(videos.size) { f.rows.value.lastOrNull()?.let { s.more(key, it) } }
                VideoCard(v, 260.dp, CardStyle.BELOW, if (i == 0 && channels.isEmpty() && first != null) Modifier.focusRequester(first) else Modifier, onFocus = { s.focused = it }, showMeta = true)
            }
        }
    }
}

/** A channel as a round picture with its name; OK opens its page. */
@Composable
fun ChannelBubble(c: Video, size: Dp, modifier: Modifier = Modifier) {
    val s = LocalState.current
    val t = LocalLumen.current
    Focusable(modifier.width(size + 30.dp), onClick = { s.openChannel(c) }) { f ->
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(size).focusLook(f, size / 2, ring = false).clip(CircleShape).background(t.surface).then(if (f) Modifier.border(3.dp, t.focusBrush, CircleShape) else Modifier)) {
                NetImage(c.cardImageUrl, Modifier.fillMaxSize(), size = 240)
            }
            Spacer(Modifier.height(8.dp))
            T(c.title ?: "", 13.sp, if (f) t.text else t.textDim, FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun MicButton(listening: Boolean, onClick: () -> Unit) {
    val t = LocalLumen.current
    val pulse by rememberInfiniteTransition(label = "mic").animateFloat(1f, 1.18f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "mic")
    Focusable(onClick = onClick) { f ->
        Box(
            Modifier.size(60.dp).scale(if (listening) pulse else if (f) 1.08f else 1f).clip(CircleShape)
                .background(if (listening) Brush.linearGradient(listOf(t.accent, t.accent2)) else if (f) SolidColor(t.selectedNavBg) else SolidColor(Color(0x33FFFFFF))),
            contentAlignment = Alignment.Center,
        ) { Icon(LumenIcons.Mic, 28.dp, if (f && !listening) t.selectedNavText else Color.White) }
    }
}



/**
 * Watch history: everything you played in Lumen (always recorded, newest first) and YouTube's own history (when it
 * isn't paused for your account), as one gallery — or each on its own.
 */
@Composable
fun HistoryPage(style: CardStyle) {
    val s = LocalState.current
    val ctx = LocalContext.current
    val local = remember(LumenHistory.tick.intValue) { LumenHistory.all(ctx) }
    val yt = s.feed("history") { LumenData.history() }
    var tab by remember { mutableStateOf(0) }
    val ytVideos = yt.rows.value.flatMap { it.videos }
    val videos = when (tab) {
        1 -> local
        2 -> ytVideos
        else -> (local + ytVideos).distinctBy { it.videoId ?: it.title }
    }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Watch history", "${local.size} watched in Klio" + if (ytVideos.isNotEmpty()) " · YouTube history included" else "") {
            if (local.isNotEmpty()) Pill("Clear Klio history", false) { LumenHistory.clear(ctx) }
        }
        val current = remember { FocusRequester() }
        Row(Modifier.padding(start = Space.page, bottom = 12.dp).loopFocus(false).menuEnter(current), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Everything", "Watched in Klio", "YouTube history").forEachIndexed { i, label ->
                Pill(label, tab == i, if (tab == i) Modifier.focusRequester(current) else Modifier, onFocusSelect = tab != i) { tab = i }
            }
        }
        val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        LazyVerticalGrid(
            GridCells.Fixed(4), state = grid, modifier = Modifier.weight(1f).upWithinList(grid),
            contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            when {
                videos.isEmpty() && yt.loading.value -> item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(4) }) { Loading() }
                videos.isEmpty() -> item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(4) }) { Empty("What you watch shows up here.") }
                else -> items(videos.size, key = { i -> (videos[i].videoId ?: "") + i }) { i ->
                    if (tab != 1 && i >= videos.size - 8) LaunchedEffect(videos.size) { yt.rows.value.lastOrNull()?.let { s.more("history", it) } }
                    VideoCard(videos[i], 260.dp, style, onFocus = { s.focused = it }, showMeta = true)
                }
            }
        }
    }
}
