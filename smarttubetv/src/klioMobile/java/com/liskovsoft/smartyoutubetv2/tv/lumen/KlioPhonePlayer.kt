package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.PlaybackFragment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PSheet { NONE, SETTINGS, QUALITY, SPEED, CAPTIONS, AUDIO, COMMENTS, DESCRIPTION, SAVE }

/**
 * Klio's player on a phone or tablet, over SmartTube's player (which still does the playing: streams, formats,
 * SponsorBlock, history). Upright: the video on top and the watch page under it — title, channel and Subscribe,
 * like / share / download / save, comments, description, up next. Sideways: the video full screen. Touch: tap shows
 * the controls, double tap on the left / right skips 10 s back / ahead, drag the bar to seek. On a tablet held
 * sideways the video sits left with Up next beside it (full screen with the button).
 */
class KlioPhonePlayer(private val a: ComponentActivity, private val root: ViewGroup, private val f: PlaybackFragment) : MobilePlayerUi {
    private var sheet by mutableStateOf(PSheet.NONE)
    private val meta = MetaState()
    private var tabletFull by mutableStateOf(false)
    private var backDown = false

    init {
        // SmartTube's TV controls and their dark backdrop never show on the phone.
        listOf("playback_controls_dock", "playback_fragment_background").forEach { n ->
            a.resources.getIdentifier(n, "id", a.packageName).takeIf { it != 0 }?.let { root.findViewById<View>(it)?.visibility = View.GONE }
        }
        runCatching { f.progressBarManager.disableProgressBar() }
        root.findViewById<View>(com.liskovsoft.smartyoutubetv2.tv.R.id.leanback_subtitles)?.let { s ->
            val p = (8 * a.resources.displayMetrics.density).toInt(); s.setPadding(p, 0, p, 0)
        }
        val cv = ComposeView(a).apply {
            setViewTreeLifecycleOwner(a); setViewTreeSavedStateRegistryOwner(a)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        }
        root.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        cv.setContent { CompositionLocalProvider(LocalLumen provides GlassTheme) { Screen() } }
        bars(a.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE)
    }

    // ------------------------------------------------------------ Back, rotation, system bars

    override fun onKey(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (event.action == KeyEvent.ACTION_DOWN) { backDown = wantsBack(); return backDown }
        if (event.action == KeyEvent.ACTION_UP && backDown) { backDown = false; back(); return true }
        return false
    }

    private fun landscape() = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private fun tablet() = a.resources.configuration.smallestScreenWidthDp >= 600
    private fun wantsBack() = sheet != PSheet.NONE || tabletFull || (landscape() && !tablet())

    private fun back() {
        when {
            sheet != PSheet.NONE -> sheet = when (sheet) { PSheet.QUALITY, PSheet.SPEED, PSheet.CAPTIONS, PSheet.AUDIO -> PSheet.SETTINGS; else -> PSheet.NONE }
            tabletFull -> tabletFull = false
            landscape() -> force(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT)
        }
    }

    /** Full screen on / off: turns the screen, then follows the phone again once it's held that way. */
    private fun toggleFull() {
        if (tablet() && landscape()) { tabletFull = !tabletFull; return }
        force(if (landscape()) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
    }

    private var forced: Int? = null
    private val orientation = object : OrientationEventListener(a) {
        override fun onOrientationChanged(deg: Int) {
            val want = forced ?: return
            if (deg < 0) return
            val upright = deg < 25 || deg > 335
            val sideways = deg in 65..115 || deg in 245..295
            if ((want == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT && upright) || (want == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE && sideways)) {
                forced = null; disable()
                a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            }
        }
    }

    private fun force(o: Int) {
        forced = o; a.requestedOrientation = o
        if (orientation.canDetectOrientation()) orientation.enable()
    }

    /** Upright: status and navigation bars shown (the watch page sits between them). Sideways: all screen. */
    private fun bars(upright: Boolean) {
        val w = a.window
        @Suppress("DEPRECATION")
        if (upright) {
            w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            w.statusBarColor = android.graphics.Color.BLACK
            w.navigationBarColor = 0xFF0F0F12.toInt()
        } else {
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
        if (Build.VERSION.SDK_INT >= 28) w.attributes = w.attributes.apply {
            layoutInDisplayCutoutMode = if (upright) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** SmartTube's video picture (and its subtitles) go where the screen keeps room for the video. */
    private fun placeVideo(r: Rect) {
        if (r.width <= 0f || r.height <= 0f) return
        listOf(com.liskovsoft.smartyoutubetv2.tv.R.id.surface_root, com.liskovsoft.smartyoutubetv2.tv.R.id.leanback_subtitles).forEach { id ->
            val v = root.findViewById<View>(id) ?: return@forEach
            val lp = (v.layoutParams as? FrameLayout.LayoutParams) ?: return@forEach
            val w = r.width.roundToInt(); val h = r.height.roundToInt(); val x = r.left.roundToInt(); val y = r.top.roundToInt()
            if (lp.width == w && lp.height == h && lp.leftMargin == x && lp.topMargin == y && lp.gravity == (Gravity.TOP or Gravity.START)) return@forEach
            lp.width = w; lp.height = h; lp.leftMargin = x; lp.topMargin = y; lp.gravity = Gravity.TOP or Gravity.START
            v.layoutParams = lp
        }
    }

    // ------------------------------------------------------------ The screen

    @Composable
    private fun Screen() {
        val cfg = LocalConfiguration.current
        val sideways = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
        val tab = cfg.smallestScreenWidthDp >= 600
        LaunchedEffect(sideways) { bars(!sideways) }
        val p = remember { PlayerState() }
        LaunchedEffect(Unit) { while (true) { p.poll(f); delay(250) } }
        val id = p.video?.videoId
        // Loaded in the player's own scope: the screen may be rebuilt (rotation, window changes) without stopping it.
        LaunchedEffect(id) { if (id != null && meta.loadedFor != id) a.lifecycleScope.launch { meta.load(p.video) } }

        Box(Modifier.fillMaxSize()) {
            when {
                sideways && (!tab || tabletFull) -> VideoArea(p, meta, Modifier.fillMaxSize(), full = true)
                sideways -> Row(Modifier.fillMaxSize().background(BG)) {
                    Column(Modifier.weight(0.64f).fillMaxHeight()) {
                        VideoArea(p, meta, Modifier.fillMaxWidth().aspectRatio(16f / 9f), full = false)
                        WatchPage(p, meta, Modifier.weight(1f), withUpNext = false)
                    }
                    UpNextList(meta, Modifier.weight(0.36f).fillMaxHeight())
                }
                else -> Column(Modifier.fillMaxSize().background(BG)) {
                    VideoArea(p, meta, Modifier.fillMaxWidth().aspectRatio(16f / 9f), full = false)
                    WatchPage(p, meta, Modifier.weight(1f), withUpNext = true)
                }
            }
            Sheets(p, meta)
        }
    }

    // ------------------------------------------------------------ Video and touch controls

    @Composable
    private fun VideoArea(p: PlayerState, meta: MetaState, modifier: Modifier, full: Boolean) {
        var controls by remember { mutableStateOf(true) }
        var lastTouch by remember { mutableStateOf(System.currentTimeMillis()) }
        var skip by remember { mutableStateOf<Pair<Boolean, Long>?>(null) } // (ahead, when)
        var dragging by remember { mutableStateOf<Float?>(null) }
        // Controls go away after a few seconds of playing untouched.
        LaunchedEffect(controls, lastTouch, p.playing, dragging) {
            if (controls && p.playing && dragging == null && sheet == PSheet.NONE) { delay(3500); controls = false }
        }
        val started = p.position > 0 || p.playing
        Box(
            modifier.background(if (started) Color.Transparent else Color.Black)
                .onGloballyPositioned { placeVideo(it.boundsInRoot()) }
                .pointerTaps(
                    onTap = { controls = !controls; lastTouch = System.currentTimeMillis() },
                    onDoubleTap = { x, width ->
                        val ahead = x > width / 2
                        f.positionMs = (f.positionMs + if (ahead) 10_000 else -10_000).coerceIn(0, maxOf(0, f.durationMs - 1000))
                        skip = ahead to System.currentTimeMillis()
                    },
                ),
        ) {
            // Double tap feedback.
            skip?.let { (ahead, at) ->
                LaunchedEffect(at) { delay(650); skip = null }
                Box(Modifier.fillMaxHeight().fillMaxWidth(0.4f).align(if (ahead) Alignment.CenterEnd else Alignment.CenterStart)
                    .clip(if (ahead) RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50) else RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50))
                    .background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                    T(if (ahead) "10 s  »" else "«  10 s", 14.sp, Color.White, FontWeight.SemiBold)
                }
            }
            if (!started || (p.loading && !p.playing)) Spinner(Modifier.align(Alignment.Center))
            AnimatedVisibility(controls || !started, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().background(Color(0x77000000))) {
                    // Top: leave (or leave full screen), title when full screen; captions and settings.
                    Row(Modifier.fillMaxWidth().padding(horizontal = if (full) 16.dp else 4.dp, vertical = if (full) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTap(PIcons.Down, 26.dp) { if (full) toggleFull() else a.finish() }
                        if (full) T(titleOf(p.video ?: Video()), 16.sp, Color.White, FontWeight.SemiBold, Modifier.weight(1f).padding(start = 4.dp))
                        else Spacer(Modifier.weight(1f))
                        if (p.hasCaptions) IconTap(PIcons.CC, 24.dp, if (p.captionsOn) Color.White else Color(0x99FFFFFF)) {
                            val subs = f.subtitleFormats.orEmpty()
                            if (p.captionsOn) f.setFormat(FormatItem.SUBTITLE_NONE) else (subs.firstOrNull { it.isDefault } ?: subs.firstOrNull())?.let { f.setFormat(it) }
                            lastTouch = System.currentTimeMillis()
                        }
                        IconTap(PIcons.Gear, 24.dp) { sheet = PSheet.SETTINGS }
                    }
                    // Middle: previous, play / pause, next.
                    if (started) Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (full) 56.dp else 36.dp)) {
                        IconTap(PIcons.Prev, 28.dp) { f.skipToPrevious(); lastTouch = System.currentTimeMillis() }
                        val ended = !p.playing && p.duration > 0 && p.position >= p.duration - 1500
                        Box(Modifier.size(if (full) 76.dp else 64.dp).clip(CircleShape).background(Color(0x55000000)).clickable {
                            if (ended) f.positionMs = 0
                            f.playWhenReady = !p.playing || ended; p.playing = f.playWhenReady; lastTouch = System.currentTimeMillis()
                        }, contentAlignment = Alignment.Center) {
                            if (p.loading && p.playing) Spinner() else Icon(if (ended) PIcons.Replay else if (p.playing) PIcons.Pause else PIcons.Play, if (full) 40.dp else 34.dp, Color.White)
                        }
                        IconTap(PIcons.Next, 28.dp) { f.skipToNext(); lastTouch = System.currentTimeMillis() }
                    }
                    // Bottom: time, full screen, the bar.
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = if (full) 24.dp else 12.dp).padding(bottom = if (full) 14.dp else 0.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val shown = dragging?.let { (it * p.duration).toLong() } ?: p.position
                            if (p.live) Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(RED)); Spacer(Modifier.width(6.dp)); T("LIVE", 13.sp, Color.White, FontWeight.Bold)
                            } else T("${fmtTime(shown)} / ${fmtTime(p.duration)}", 13.sp, Color.White, FontWeight.Medium)
                            Spacer(Modifier.weight(1f))
                            IconTap(if (full) PIcons.FullscreenExit else PIcons.Fullscreen, 24.dp) { toggleFull() }
                        }
                        SeekBar(p, dragging, { dragging = it; lastTouch = System.currentTimeMillis() }) { fr ->
                            f.positionMs = (fr * p.duration).toLong(); p.position = f.positionMs; dragging = null
                        }
                    }
                }
            }
            // Controls hidden: the thin red line along the bottom (upright).
            if (!controls && started && !full && !p.live) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color(0x44FFFFFF))) {
                Box(Modifier.fillMaxWidth(p.fraction).fillMaxHeight().background(RED))
            }
        }
    }

    /** Taps on the video: one tap toggles the controls; a double tap left / right skips. */
    private fun Modifier.pointerTaps(onTap: () -> Unit, onDoubleTap: (Float, Float) -> Unit) = this.then(
        Modifier.pointerInputCompat { width -> detectTapGestures(onTap = { onTap() }, onDoubleTap = { o -> onDoubleTap(o.x, width) }) }
    )

    @Composable
    private fun SeekBar(p: PlayerState, dragging: Float?, onDrag: (Float?) -> Unit, onSeek: (Float) -> Unit) {
        var width by remember { mutableStateOf(1f) }
        val fr = dragging ?: p.fraction
        Box(
            Modifier.fillMaxWidth().height(28.dp)
                .onGloballyPositioned { width = it.size.width.toFloat().coerceAtLeast(1f) }
                .pointerInputCompat { w ->
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFraction = (o.x / w).coerceIn(0f, 1f); onDrag(dragFraction) },
                        onDragEnd = { onSeek(dragFraction ?: 0f) },
                        onDragCancel = { onDrag(null) },
                        onHorizontalDrag = { change, _ -> dragFraction = (change.position.x / w).coerceIn(0f, 1f); onDrag(dragFraction) },
                    )
                }
                .pointerInputCompat(key = "tap") { w -> detectTapGestures { o -> onSeek((o.x / w).coerceIn(0f, 1f)) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxWidth(p.buffered.coerceIn(0f, 1f)).fillMaxHeight().background(Color(0x55FFFFFF)))
                Box(Modifier.fillMaxWidth(fr.coerceIn(0f, 1f)).fillMaxHeight().background(RED))
            }
            val d = LocalDensity.current
            val thumb = if (dragging != null) 18.dp else 13.dp
            Box(Modifier.offset { IntOffset((fr.coerceIn(0f, 1f) * width - with(d) { thumb.toPx() } / 2).roundToInt(), 0) }.size(thumb).clip(CircleShape).background(RED))
        }
    }

    private var dragFraction: Float? = null

    // ------------------------------------------------------------ Watch page

    @Composable
    private fun WatchPage(p: PlayerState, meta: MetaState, modifier: Modifier, withUpNext: Boolean) {
        val ctx = LocalContext.current
        val v = p.video ?: Video()
        val m = meta.data
        val list = rememberLazyListState()
        LaunchedEffect(v.videoId) { list.scrollToItem(0) }
        LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.fillMaxWidth().clickable { sheet = PSheet.DESCRIPTION }.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp)) {
                    T(m?.title ?: titleOf(v), 18.sp, Color.White, FontWeight.SemiBold, maxLines = 3, lineHeight = 23.sp)
                    Spacer(Modifier.height(6.dp))
                    val stats = listOfNotNull(m?.viewCount?.takeIf { it.isNotBlank() } ?: LumenData.viewsOf(v), m?.publishedDate?.takeIf { it.isNotBlank() }).joinToString("  ·  ")
                    T("$stats  ·  more", 12.5.sp, DIM, maxLines = 2)
                }
            }
            item { ChannelRow(v, m, meta) }
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LikePill(meta)
                    PillButton("Share", PIcons.Share) { share(ctx, v) }
                    val dl = KlioDownloads.state(v.videoId)
                    if (v.videoId != null && !p.live) PillButton(
                        when (dl?.state) { KlioDownloads.State.DONE -> "Downloaded"; KlioDownloads.State.FAILED -> "Download failed"; null -> "Download"; else -> "Downloading ${(dl.progress * 100).toInt()}%" },
                        LumenIcons.Download, dl?.state == KlioDownloads.State.DONE,
                    ) { if (dl == null || dl.state == KlioDownloads.State.FAILED) KlioDownloads.start(ctx, v) }
                    PillButton("Save", PIcons.Save) { sheet = PSheet.SAVE }
                    if (Build.VERSION.SDK_INT >= 26) PillButton("Mini player", PIcons.Pip) { pip() }
                }
            }
            item { CommentsCard(meta) }
            if (withUpNext) upNext(meta)
        }
    }

    @Composable
    private fun ChannelRow(v: Video, m: MediaItemMetadata?, meta: MetaState) {
        val ctx = LocalContext.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable { PhoneNav.channel(ctx, Video().apply { channelId = m?.channelId ?: v.channelId; title = m?.author ?: v.author; author = title; videoId = v.videoId }) },
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(SURFACE)) { NetImage(m?.authorImageUrl, Modifier.fillMaxSize(), size = 120) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    T(m?.author ?: v.author ?: "", 15.sp, Color.White, FontWeight.SemiBold)
                    m?.subscriberCount?.takeIf { it.isNotBlank() }?.let { T(it, 12.sp, DIM) }
                }
            }
            if (m != null && LumenData.signedIn) PillButton(if (meta.subscribed) "Subscribed" else "Subscribe", on = !meta.subscribed) {
                PlaybackPresenter.instance(ctx).onButtonClicked(com.liskovsoft.smartyoutubetv2.common.R.id.action_subscribe, if (meta.subscribed) PlayerUI.BUTTON_ON else PlayerUI.BUTTON_OFF)
                meta.subscribed = !meta.subscribed
            }
        }
    }

    @Composable
    private fun LikePill(meta: MetaState) {
        val ctx = LocalContext.current
        Row(Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(SURFACE), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.fillMaxHeight().clickable {
                PlaybackPresenter.instance(ctx).onButtonClicked(com.liskovsoft.smartyoutubetv2.common.R.id.action_thumbs_up, if (meta.like == 1) PlayerUI.BUTTON_ON else PlayerUI.BUTTON_OFF)
                if (LumenData.signedIn) meta.like = if (meta.like == 1) 0 else 1
            }.padding(start = 14.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(LumenIcons.ThumbUp, 18.dp, if (meta.like == 1) Color.White else Color(0xDDFFFFFF))
                meta.likes?.let { Spacer(Modifier.width(7.dp)); T(it, 14.sp, Color.White, if (meta.like == 1) FontWeight.Bold else FontWeight.Medium) }
            }
            Box(Modifier.size(1.dp, 20.dp).background(Color(0x44FFFFFF)))
            Row(Modifier.fillMaxHeight().clickable {
                PlaybackPresenter.instance(ctx).onButtonClicked(com.liskovsoft.smartyoutubetv2.common.R.id.action_thumbs_down, if (meta.like == 2) PlayerUI.BUTTON_ON else PlayerUI.BUTTON_OFF)
                if (LumenData.signedIn) meta.like = if (meta.like == 2) 0 else 2
            }.padding(start = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(LumenIcons.ThumbDown, 18.dp, if (meta.like == 2) Color.White else Color(0xDDFFFFFF))
                meta.dislikes?.let { Spacer(Modifier.width(7.dp)); T(it, 14.sp, DIM) }
            }
        }
    }

    @Composable
    private fun CommentsCard(meta: MetaState) {
        val key = meta.data?.commentsKey ?: return
        val first = meta.comments.firstOrNull()
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(SURFACE)
            .clickable { sheet = PSheet.COMMENTS }.padding(12.dp)) {
            T("Comments", 14.sp, Color.White, FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            if (first != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(SURFACE2)) { NetImage(first.authorPhoto, Modifier.fillMaxSize(), size = 72) }
                Spacer(Modifier.width(8.dp))
                T(first.message ?: "", 13.sp, Color(0xDDFFFFFF), maxLines = 2, lineHeight = 17.sp)
            } else T(if (key.isBlank()) "Comments are off" else "Tap to read", 13.sp, DIM)
        }
    }

    private fun androidx.compose.foundation.lazy.LazyListScope.upNext(meta: MetaState) {
        meta.groups.forEach { (title, videos) ->
            item(key = "h:$title") { T(title.ifBlank { "Up next" }, 15.sp, Color.White, FontWeight.SemiBold, Modifier.padding(start = 14.dp, top = 14.dp, bottom = 6.dp)) }
            items(videos, key = { "u:" + title + ":" + (it.videoId ?: it.playlistId ?: it.channelId ?: it.title) }) { s -> VideoRow(s, onClick = { openSuggestion(s) }) }
        }
        if (meta.groups.isEmpty() && meta.loading) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() } }
    }

    @Composable
    private fun UpNextList(meta: MetaState, modifier: Modifier) {
        LazyColumn(modifier.background(BG), contentPadding = PaddingValues(vertical = 8.dp)) { upNext(meta) }
    }

    private fun openSuggestion(s: Video) {
        if (s.isChannel || (s.videoId == null && s.playlistId == null)) { PhoneNav.channel(a, s); return }
        if (s.videoId == null) { PhoneNav.playlist(a, s); return }
        PlaybackPresenter.instance(a).onSuggestionItemClicked(s)
    }

    private fun pip() {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching { a.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()) }
    }

    // ------------------------------------------------------------ Sheets

    @Composable
    private fun Sheets(p: PlayerState, meta: MetaState) {
        val ctx = LocalContext.current
        when (sheet) {
            PSheet.NONE -> {}
            PSheet.SETTINGS -> Sheet({ sheet = PSheet.NONE }) {
                SheetItem("Quality", LumenIcons.Sliders, f.videoFormat?.let { if (it.isPreset || it.height <= 0) "Auto" else "${it.height}p" } ?: "Auto") { sheet = PSheet.QUALITY }
                SheetItem("Playback speed", LumenIcons.Play, if (f.speed == 1f) "Normal" else "${f.speed}×") { sheet = PSheet.SPEED }
                SheetItem("Captions", PIcons.CC, if (p.captionsOn) f.subtitleFormat?.title?.toString() ?: "On" else "Off") { sheet = PSheet.CAPTIONS }
                if (f.audioFormats.orEmpty().size > 1) SheetItem("Audio track", LumenIcons.Speaker, f.audioFormat?.title?.toString()) { sheet = PSheet.AUDIO }
                if (Build.VERSION.SDK_INT >= 26) SheetItem("Mini player", PIcons.Pip) { sheet = PSheet.NONE; pip() }
                SheetItem("Close the video", PIcons.Close) { a.finish() }
            }
            PSheet.QUALITY -> Sheet({ sheet = PSheet.SETTINGS }) {
                T("Quality", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                val formats = f.videoFormats.orEmpty().filter { it.height > 0 }.distinctBy { "${it.height}/${it.frameRate.roundToInt()}" }.sortedWith(compareByDescending<FormatItem> { it.height }.thenByDescending { it.frameRate })
                val current = f.videoFormat
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SheetItem("Auto", detail = "Adjusts to your connection", checked = current == null || current.isPreset) { pick(FormatItem.VIDEO_AUTO) }
                    formats.forEach { fm ->
                        val fps = fm.frameRate.roundToInt()
                        SheetItem("${fm.height}p" + if (fps > 30) "$fps" else "", detail = fm.title?.toString(), checked = current != null && !current.isPreset && current.height == fm.height && abs(current.frameRate - fm.frameRate) < 1) { pick(fm) }
                    }
                }
            }
            PSheet.SPEED -> Sheet({ sheet = PSheet.SETTINGS }) {
                T("Playback speed", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { s ->
                        SheetItem(if (s == 1f) "Normal" else "$s×", checked = abs(f.speed - s) < 0.01f) {
                            f.speed = s; runCatching { PlayerData.instance(ctx).speed = s }; sheet = PSheet.NONE
                        }
                    }
                }
            }
            PSheet.CAPTIONS -> Sheet({ sheet = PSheet.SETTINGS }) {
                T("Captions", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SheetItem("Off", checked = !p.captionsOn) { pick(FormatItem.SUBTITLE_NONE) }
                    f.subtitleFormats.orEmpty().forEach { s -> SheetItem(s.title?.toString() ?: s.language ?: "Captions", checked = s.isSelected) { pick(s) } }
                    if (f.subtitleFormats.isNullOrEmpty()) T("This video has no captions.", 13.sp, DIM, modifier = Modifier.padding(20.dp))
                }
            }
            PSheet.AUDIO -> Sheet({ sheet = PSheet.SETTINGS }) {
                T("Audio track", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    f.audioFormats.orEmpty().forEach { s -> SheetItem(s.title?.toString() ?: s.language ?: "Audio", checked = s.isSelected) { pick(s) } }
                }
            }
            PSheet.COMMENTS -> Sheet({ sheet = PSheet.NONE }, full = true) { Comments(meta) }
            PSheet.DESCRIPTION -> Sheet({ sheet = PSheet.NONE }, full = true) { Description(p, meta) }
            PSheet.SAVE -> Sheet({ sheet = PSheet.NONE }) { SaveTo(p.video) }
        }
    }

    private fun pick(fm: FormatItem) {
        f.setFormat(fm)
        runCatching { PlayerData.instance(a).setFormat(fm) }
        sheet = PSheet.NONE
    }

    @Composable
    private fun Description(p: PlayerState, meta: MetaState) {
        val m = meta.data
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp)) {
            T(m?.title ?: titleOf(p.video ?: Video()), 17.sp, Color.White, FontWeight.SemiBold, maxLines = 6, lineHeight = 22.sp)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOfNotNull(meta.likes?.let { it to "Likes" }, m?.viewCount?.takeIf { it.isNotBlank() }?.let { it to "" }, m?.publishedDate?.takeIf { it.isNotBlank() }?.let { it to "" })
                    .forEach { (x, y) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(SURFACE2).padding(10.dp)) {
                            T(x, 14.sp, Color.White, FontWeight.SemiBold, maxLines = 2); if (y.isNotEmpty()) T(y, 12.sp, DIM)
                        }
                    }
            }
            Spacer(Modifier.height(14.dp))
            androidx.compose.foundation.text.selection.SelectionContainer {
                T(m?.description?.takeIf { it.isNotBlank() } ?: if (meta.loading) "Loading…" else "No description.", 14.sp, Color(0xEEFFFFFF), maxLines = Int.MAX_VALUE, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    @Composable
    private fun Comments(meta: MetaState) {
        val key = meta.data?.commentsKey
        val list = rememberLazyListState()
        val nearEnd by remember { derivedStateOf { val l = list.layoutInfo; l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: 0) >= l.totalItemsCount - 4 } }
        LaunchedEffect(nearEnd) { if (nearEnd) a.lifecycleScope.launch { meta.moreComments() } }
        T("Comments", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
        LazyColumn(Modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 20.dp)) {
            if (key.isNullOrBlank()) item { Center("Comments are turned off.") }
            items(meta.comments, key = { it.id ?: it.hashCode().toString() }) { c -> Comment(c, meta) }
            if (meta.commentsLoading) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { Spinner() } }
        }
    }

    @Composable
    private fun Comment(c: CommentItem, meta: MetaState, nested: Boolean = false) {
        var expanded by remember { mutableStateOf(false) }
        var replies by remember { mutableStateOf<List<CommentItem>?>(null) }
        Row(Modifier.fillMaxWidth().padding(start = if (nested) 54.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
            Box(Modifier.size(if (nested) 26.dp else 34.dp).clip(CircleShape).background(SURFACE2)) { NetImage(c.authorPhoto, Modifier.fillMaxSize(), size = 96) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                T(listOfNotNull(c.authorName, c.publishedDate).joinToString("  ·  "), 12.sp, DIM)
                Spacer(Modifier.height(3.dp))
                androidx.compose.foundation.text.selection.SelectionContainer {
                    T(c.message ?: "", 14.sp, Color.White, maxLines = if (expanded) Int.MAX_VALUE else 6, lineHeight = 19.sp, modifier = Modifier.clickable { expanded = !expanded })
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(LumenIcons.ThumbUp, 14.dp, DIM); c.likeCount?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.width(5.dp)); T(it, 12.sp, DIM) }
                    val nk = c.nestedCommentsKey
                    if (!nested && !nk.isNullOrBlank()) {
                        Spacer(Modifier.width(18.dp))
                        T(if (replies != null) "Hide replies" else c.replyCount?.takeIf { it.isNotBlank() }?.let { "$it replies" } ?: "Replies", 12.5.sp, Color(0xFF6EA8FF), FontWeight.SemiBold,
                            Modifier.clickable { if (replies != null) replies = null else meta.replies(nk) { replies = it } })
                    }
                }
            }
        }
        replies?.forEach { r -> Comment(r, meta, nested = true) }
    }

    @Composable
    private fun SaveTo(v: Video?) {
        val id = v?.videoId ?: return
        val lists = remember { mutableStateListOf<Pair<String, Pair<String, Boolean>>>() } // id -> (title, saved)
        var loading by remember { mutableStateOf(true) }
        LaunchedEffect(id) {
            runCatching { yt.mediaItemService.getPlaylistsInfoObserve(id).first() }.getOrNull()?.forEach { pl -> lists += pl.playlistId to (pl.title to pl.isSelected) }
            loading = false
        }
        T("Save to…", 16.sp, Color.White, FontWeight.SemiBold, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (!LumenData.signedIn) T("Sign in to save videos to your playlists.", 14.sp, DIM, maxLines = 2, modifier = Modifier.padding(20.dp))
        else if (loading) Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { Spinner() }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            lists.forEachIndexed { i, (pid, tv) ->
                SheetItem(tv.first, checked = tv.second) {
                    val on = !tv.second
                    (if (on) yt.mediaItemService.addToPlaylistObserve(pid, id) else yt.mediaItemService.removeFromPlaylistObserve(pid, id)).fire()
                    lists[i] = pid to (tv.first to on)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- State

/** What the player is doing now (read from SmartTube's player four times a second). */
private class PlayerState {
    var video by mutableStateOf<Video?>(null)
    var position by mutableStateOf(0L)
    var duration by mutableStateOf(0L)
    var playing by mutableStateOf(false)
    var loading by mutableStateOf(true)
    var buffered by mutableStateOf(0f)
    var hasCaptions by mutableStateOf(false)
    var captionsOn by mutableStateOf(false)
    var live by mutableStateOf(false)
    val fraction get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    fun poll(f: PlaybackFragment) = runCatching {
        val v = f.video
        if (v?.videoId != video?.videoId) video = v
        position = f.positionMs.coerceAtLeast(0)
        duration = f.durationMs.coerceAtLeast(0)
        playing = f.playWhenReady
        loading = f.isLoading
        live = v?.isLive == true
        val subs = f.subtitleFormats.orEmpty()
        hasCaptions = subs.isNotEmpty()
        val s = f.subtitleFormat
        captionsOn = s != null && s != FormatItem.SUBTITLE_NONE && subs.any { it.isSelected }
    }
}

/** The video's page data: YouTube's metadata (likes, channel, description, up next) and its comments. */
private class MetaState {
    var data by mutableStateOf<MediaItemMetadata?>(null)
    var loading by mutableStateOf(false)
    var like by mutableStateOf(0)
    var subscribed by mutableStateOf(false)
    var likes by mutableStateOf<String?>(null)
    var dislikes by mutableStateOf<String?>(null)
    var groups by mutableStateOf<List<Pair<String, List<Video>>>>(emptyList())
    val comments = mutableStateListOf<CommentItem>()
    var commentsLoading by mutableStateOf(false)
    private var nextKey: String? = null
    var loadedFor: String? = null; private set

    suspend fun load(v: Video?) {
        val id = v?.videoId ?: return
        if (loadedFor == id) return
        loadedFor = id
        data = null; groups = emptyList(); comments.clear(); nextKey = null; likes = null; dislikes = null; like = 0; subscribed = false
        loading = true
        // YouTube can be slow to answer (it waits for its token): each try gets 25 s, three tries, the last one plain.
        var m: MediaItemMetadata? = null
        for (attempt in 0 until 3) {
            m = kotlinx.coroutines.withTimeoutOrNull(25_000) {
                runCatching {
                    if (v.playlistId != null && attempt < 2) yt.mediaItemService.getMetadataObserve(id, v.playlistId, v.playlistIndex, v.playlistParams).first()
                    else yt.mediaItemService.getMetadataObserve(id).first()
                }.onFailure { android.util.Log.w("KlioPhone", "details for $id failed (try ${attempt + 1})", it) }.getOrNull()
            }
            if (m != null || loadedFor != id) break
            android.util.Log.w("KlioPhone", "no details for $id yet (try ${attempt + 1})")
        }
        if (loadedFor != id) return
        loading = false
        if (m == null) return
        data = m
        like = m.likeStatus; subscribed = m.isSubscribed
        likes = m.likeCount?.takeIf { it.isNotBlank() }
        groups = m.suggestions.orEmpty().mapNotNull { g ->
            val vs = runCatching { VideoGroup.from(g).videos.orEmpty() }.getOrDefault(emptyList()).filter { it != null && !it.isEmpty && it.videoId != id }
            if (vs.isEmpty()) null else (g.title ?: "") to vs
        }
        runCatching { yt.mediaItemService.getDislikeDataObserve(id).first() }.getOrNull()?.let { d ->
            if (loadedFor == id) { d.dislikeCount?.takeIf { it.isNotBlank() }?.let { dislikes = it }; if (likes == null) likes = d.likeCount }
        }
        nextKey = m.commentsKey
        moreComments()
    }

    /** (SmartTube's CommentItem.isEmpty means "has no replies", so comments are kept by their text.) */
    suspend fun moreComments() {
        val key = nextKey ?: return
        if (commentsLoading) return
        commentsLoading = true
        val g = runCatching { yt.commentsService.getCommentsObserve(key).first() }.getOrNull()
        commentsLoading = false
        if (key != nextKey) return
        nextKey = g?.nextCommentsKey?.takeIf { it != key && it.isNotBlank() }
        g?.comments.orEmpty().filter { !it.message.isNullOrBlank() }.forEach { c -> if (comments.none { it.id == c.id }) comments += c }
    }

    fun replies(key: String, done: (List<CommentItem>) -> Unit) {
        yt.commentsService.getCommentsObserve(key).subscribeOn(io.reactivex.schedulers.Schedulers.io()).observeOn(io.reactivex.android.schedulers.AndroidSchedulers.mainThread())
            .firstElement().subscribe({ g -> done(g.comments.orEmpty().filter { !it.message.isNullOrBlank() }) }, { done(emptyList()) })
    }
}

/** pointerInput that also hands the gesture its own width. */
private fun Modifier.pointerInputCompat(key: Any = Unit, block: suspend androidx.compose.ui.input.pointer.PointerInputScope.(Float) -> Unit) =
    this.pointerInput(key) { block(size.width.toFloat().coerceAtLeast(1f)) }
