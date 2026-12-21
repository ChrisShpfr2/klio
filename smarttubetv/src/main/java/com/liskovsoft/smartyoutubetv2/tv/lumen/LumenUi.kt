package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import com.bumptech.glide.load.DecodeFormat
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video

// ---------------------------------------------------------------- Text

@Composable
fun T(
    text: String, size: TextUnit = 16.sp, color: Color = LocalLumen.current.text, weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier, maxLines: Int = 1, lineHeight: TextUnit = TextUnit.Unspecified,
) = BasicText(
    KlioLang.tr(text), modifier, style = TextStyle(color = color, fontSize = size, fontWeight = weight, lineHeight = lineHeight),
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

// ---------------------------------------------------------------- Images (Glide, which SmartTube already uses)

@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, size: Int = 480) {
    val context = LocalContext.current
    var bmp by remember(url) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(url) {
        val target = object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) { bmp = resource }
            override fun onLoadCleared(placeholder: Drawable?) {}
        }
        if (!url.isNullOrBlank()) runCatching {
            val req = Glide.with(context.applicationContext).asBitmap().load(url).gpu()
            (if (size > 0) req.override(size) else req).into(target)
        }
        onDispose { runCatching { Glide.with(context.applicationContext).clear(target) } }
    }
    val img = remember(bmp) { bmp?.asImageBitmap() }
    Box(modifier) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = contentScale) }
    }
}

/**
 * Pictures decode straight into GPU memory (hardware bitmaps, Android 8+): scrolling then never stalls on uploading a
 * picture to the GPU, which measured as the main cause of jank on a Fire TV.
 */
fun <T> com.bumptech.glide.RequestBuilder<T>.gpu(): com.bumptech.glide.RequestBuilder<T> =
    format(DecodeFormat.PREFER_ARGB_8888).set(com.bumptech.glide.load.resource.bitmap.Downsampler.ALLOW_HARDWARE_CONFIG, true).dontAnimate()

/**
 * Static layers (backgrounds, gradients) drawn once into a texture and reused each frame, instead of every gradient
 * being painted over the whole screen on every frame of a scroll.
 */
fun Modifier.cached(): Modifier = this.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }

/** Which of a video's HD pictures exists (so the 404s are tried once per video, not on every visit). */
private val bestUrl = android.util.LruCache<String, String>(400)

/**
 * The sharpest picture YouTube has for a video, tried in order: maxresdefault (1280×720 or more), hq720, sddefault
 * (640×480), then what the feed gave. YouTube answers a missing maxres with a 120×90 grey picture, which is skipped.
 */
fun hiResUrls(v: Video?): List<String> {
    v ?: return emptyList()
    val id = v.videoId
    id?.let { bestUrl.get(it) }?.let { return listOf(it) }
    val base = if (id != null) listOf("https://i.ytimg.com/vi/$id/maxresdefault.jpg", "https://i.ytimg.com/vi/$id/hq720.jpg") else emptyList()
    return (base + listOfNotNull(v.bgImageUrl, v.cardImageUrl)).distinct()
}

/** Loads the first of [urls] that gives a real picture (wider than 200 px), for heroes and big cards. */
@Composable
fun NetImageBest(urls: List<String>, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, size: Int = 1280) {
    val context = LocalContext.current
    val key = urls.firstOrNull()
    var bmp by remember(key) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(key) {
        var index = 0
        var target: CustomTarget<Bitmap>? = null
        fun next() {
            val url = urls.getOrNull(index++) ?: return
            target = object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    if (resource.width > 200 || index >= urls.size) { bmp = resource; idOf(url)?.let { bestUrl.put(it, url) } } else next()
                }
                override fun onLoadFailed(errorDrawable: Drawable?) { next() }
                override fun onLoadCleared(placeholder: Drawable?) {}
            }
            runCatching { Glide.with(context.applicationContext).asBitmap().load(url).gpu().override(size).into(target!!) }
        }
        next()
        onDispose { target?.let { t -> runCatching { Glide.with(context.applicationContext).clear(t) } } }
    }
    val img = remember(bmp) { bmp?.asImageBitmap() }
    Box(modifier) { img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = contentScale) } }
}

private fun idOf(url: String): String? = Regex("/vi/([^/]+)/(maxresdefault|hq720)").find(url)?.groupValues?.get(1)

// ---------------------------------------------------------------- Focus and keys

/**
 * Anything the remote can land on: OK clicks, holding OK (or the menu key) opens SmartTube's menu for the item.
 * [content] gets whether it has focus.
 */
@Composable
fun Focusable(
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Menus: picking happens by landing on the item (after [SELECT_DELAY], so scrolling past doesn't load pages). */
    selectOnFocus: Boolean = false,
    onClick: () -> Unit,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    // What you opened, so focus can come back to it (after the minimized player, after playback).
    val me = remember { androidx.compose.ui.focus.FocusRequester() }
    if (selectOnFocus && focused) androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(SELECT_DELAY); FocusGate.byMenu(); onClick() }
    Box(
        modifier
            .onFocusChanged { f -> focused = f.isFocused; if (f.isFocused) onFocus?.invoke() }
            .onKeyEvent { e ->
                val k = e.nativeKeyEvent
                val ok = k.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == KeyEvent.KEYCODE_ENTER || k.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || k.keyCode == KeyEvent.KEYCODE_BUTTON_A
                when {
                    ok && k.action == KeyEvent.ACTION_DOWN -> {
                        if (k.repeatCount == 0) longFired = false
                        if ((k.isLongPress || k.repeatCount > 8) && !longFired && onLongClick != null) { longFired = true; onLongClick() }
                        true
                    }
                    ok && k.action == KeyEvent.ACTION_UP -> { if (!longFired) { FocusGate.byClick(); LastOpened.req = me; onClick() }; longFired = false; true }
                    else -> false
                }
            }
            // Touch (the phone build, or a TV with a touchscreen): a tap focuses and opens, a long press is the long OK.
            // A touch that moves (a swipe through a row or page) is never a tap.
            .pointerInput(onClick, onLongClick) {
                val long = onLongClick
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = false
                    var lifted = false
                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop || c.isConsumed) moved = true
                            if (!c.pressed) { lifted = true; break }
                        }
                    }
                    if (lifted) {
                        if (!moved) { runCatching { me.requestFocus() }; FocusGate.byClick(); LastOpened.req = me; onClick() }
                    } else if (!moved && long != null) {
                        long()
                        do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                    }
                }
            }
            .focusRequester(me)
            .focusable(),
    ) { content(focused) }
}

/**
 * Where a focused card grows from: its centre, or (the first card of a row or grid) its left edge — so it never
 * spills over the sidebar or gets cut off at the page's edge.
 */
val LocalGrowFrom = androidx.compose.runtime.compositionLocalOf { androidx.compose.ui.graphics.TransformOrigin.Center }
val GROW_FROM_LEFT = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)

/** Gives [content] (the first card of a row or grid column) a left-edge grow. */
@Composable
fun GrowFromLeft(on: Boolean, content: @Composable () -> Unit) =
    if (on) androidx.compose.runtime.CompositionLocalProvider(LocalGrowFrom provides GROW_FROM_LEFT, content = content) else content()

/** Grows a little and lights up when focused, as each design's focus treatment says. */
@Composable
fun Modifier.focusLook(focused: Boolean, corner: Dp, ring: Boolean = true): Modifier {
    val t = LocalLumen.current
    val s = animateFloatAsState(if (focused) t.focusScale else 1f, tween(if (LocalConfig.current.animations) 140 else 0), label = "focus")
    val shape = RoundedCornerShape(corner)
    val origin = LocalGrowFrom.current
    return this.graphicsLayer { scaleX = s.value; scaleY = s.value; transformOrigin = origin }.then(
        if (focused && ring) Modifier.border(if (t.design == Design.NEON) 3.dp else 2.5.dp, t.focusBrush, shape) else Modifier,
    )
}

// ---------------------------------------------------------------- Video cards

enum class CardStyle { OVERLAY, BELOW, LIVE, POSTER }

private fun Video.durationText(): String? = badge?.takeIf { it.isNotBlank() && !LumenData.isLiveNow(this) }
/** "Channel • 1.2M views • 3 days ago": the channel once (no @handle or repeat), so the date isn't cut off. */
private fun Video.meta(): String {
    val a = author?.trim()?.takeIf { it.isNotBlank() }
    val parts = secondTitle?.toString()?.split("•", "·")?.map { it.trim() }.orEmpty()
        .filter { p -> p.isNotBlank() && !p.startsWith("@") && !p.equals(a, true) }.distinct()
    return (listOfNotNull(a) + parts).joinToString(" • ")
}

/** When the video came out, on its picture (always: the most useful thing to know about a video). */
@Composable
fun ThumbAge(v: Video, modifier: Modifier = Modifier) {
    if (v.videoId == null || LumenData.isLiveNow(v)) return
    val own = remember(v.videoId) { LumenData.ageOf(v) }
    var fetched by remember(v.videoId) { mutableStateOf(if (own == null) LumenData.cachedDate(v.videoId) else null) }
    if (own == null && fetched == null) androidx.compose.runtime.LaunchedEffect(v.videoId) { kotlinx.coroutines.delay(500); fetched = LumenData.publishedDate(v) }
    val text = own ?: fetched ?: return
    Badge(text, modifier = modifier)
}

@Composable
fun Badge(text: String, live: Boolean = false, modifier: Modifier = Modifier) {
    val t = LocalLumen.current
    Row(
        modifier.clip(RoundedCornerShape(6.dp)).background(if (live) t.live else Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (live) { T("▶ ", 10.sp, Color.White, FontWeight.Bold) }
        T(text, 11.sp, Color.White, FontWeight.SemiBold)
    }
}

/**
 * A video as each design draws it: the title over the picture (Glass), under it (Cinematic, Neon), or a live card
 * with LIVE and how many are watching.
 */
@Composable
fun VideoCard(
    v: Video, width: Dp, style: CardStyle, modifier: Modifier = Modifier, aspect: Float = 16f / 9f,
    big: Boolean = false, onFocus: ((Video) -> Unit)? = null, showMeta: Boolean = false, onClick: (() -> Unit)? = null,
) {
    val t = LocalLumen.current
    val cfg = LocalConfig.current
    val ctx = LocalContext.current
    val corner = t.cardCorner
    // Settings → Cards → Title: the design's own place, or always on / below the picture.
    val st = when (cfg.titlePlace) {
        TitlePlace.ON_PICTURE -> if (style == CardStyle.LIVE) style else CardStyle.OVERLAY
        TitlePlace.BELOW -> if (style == CardStyle.OVERLAY || style == CardStyle.POSTER) CardStyle.BELOW else style
        else -> style
    }
    Focusable(modifier.width(width), onFocus = { onFocus?.invoke(v) }, onLongClick = { LumenData.menu(ctx, v) }, onClick = { onClick?.invoke() ?: LumenData.open(ctx, v) }) { focused ->
        Column(Modifier.focusLook(focused, corner, ring = false)) {
            Box(Modifier.fillMaxWidth().aspectRatio(aspect).focusGlow(focused, corner)) {
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(corner)).background(t.surface)
                        .then(if (focused && cfg.focusStyle != FocusStyle.SCALE && cfg.focusStyle != FocusStyle.GLOW) Modifier.border(if (t.design == Design.NEON) 3.dp else 2.5.dp, t.focusBrush, RoundedCornerShape(corner)) else Modifier),
                ) {
                    if (big && cfg.hdPictures) NetImageBest(hiResUrls(v), Modifier.fillMaxSize(), size = 960) else NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 480)
                    // Posters (Orbit): a clean picture; the title shows on the card you're on.
                    if (st == CardStyle.OVERLAY || (st == CardStyle.POSTER && focused)) {
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xE6000000))))
                        Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 56.dp, bottom = 10.dp)) {
                            T(v.title ?: "", if (big) 26.sp else 15.sp, Color.White, FontWeight.SemiBold, maxLines = 2, lineHeight = if (big) 28.sp else 17.sp)
                            // The date always (the channel too when there's room for it).
                            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                ThumbAge(v)
                                if ((showMeta || big) && cfg.cardChannel) T(v.author ?: "", 11.sp, Color(0xD9FFFFFF), modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                    // Views, likes and dislikes right on the thumbnail.
                    ThumbStats(v, Modifier.align(Alignment.TopStart).padding(7.dp))
                    if (LumenData.isLiveNow(v)) Badge("LIVE", live = true, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                    else if (st != CardStyle.OVERLAY && !(st == CardStyle.POSTER && focused)) ThumbAge(v, Modifier.align(Alignment.BottomStart).padding(8.dp))
                    if (cfg.cardDuration) v.durationText()?.let { Badge(it, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
                    if (v.isLive && st == CardStyle.LIVE) v.secondTitle?.toString()?.let { s ->
                        Regex("([\\d.,]+[KMB]?)\\s*watching", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.let { Badge("● $it watching", modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) }
                    }
                    // How far you got (YouTube's mark or what this TV saved), updated after watching.
                    val watched = remember(v.videoId, LumenHistory.tick.intValue, LumenData.progressTick.intValue) { LumenData.progress(v) }
                    if (cfg.cardProgress && watched > 0.5f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                        Box(Modifier.fillMaxWidth((watched / 100f).coerceIn(0f, 1f)).height(3.dp).background(t.accent))
                    }
                }
            }
            if (st != CardStyle.OVERLAY && st != CardStyle.POSTER) {
                Spacer(Modifier.height(8.dp))
                T(v.title ?: "", if (big) 20.sp else 15.sp, t.text, FontWeight.SemiBold, maxLines = 2, lineHeight = if (big) 23.sp else 18.sp)
                if (cfg.cardChannel) T(if (st == CardStyle.LIVE) v.author ?: "" else v.meta(), 12.sp, t.textDim, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                if (big) VideoStats(v, Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** The design's glow under a focused card (Settings → Look → Focus: Glow, or Ring and glow). */
@Composable
fun Modifier.focusGlow(focused: Boolean, corner: Dp): Modifier {
    val cfg = LocalConfig.current
    val t = LocalLumen.current
    if (!focused || (cfg.focusStyle != FocusStyle.GLOW && cfg.focusStyle != FocusStyle.RING_GLOW)) return this
    return this.shadow(22.dp, RoundedCornerShape(corner), ambientColor = t.accent, spotColor = t.accent2)
}

/**
 * Views, likes and dislikes on a thumbnail (Settings → Cards). They come from Return YouTube Dislike, a few cards at a
 * time, and stay cached.
 */
@Composable
fun ThumbStats(v: Video, modifier: Modifier = Modifier) {
    val cfg = LocalConfig.current
    if (!cfg.cardViews && !cfg.cardLikes && !cfg.cardDislikes) return
    if (v.videoId == null || v.isLive) return
    var st by remember(v.videoId) { mutableStateOf(LumenData.cachedStats(v.videoId)) }
    // Fetched once the card has stayed on screen a moment, so fast scrolling doesn't fire requests.
    androidx.compose.runtime.LaunchedEffect(v.videoId) { if (st == null && (cfg.cardLikes || cfg.cardDislikes)) { kotlinx.coroutines.delay(700); st = LumenData.quickStats(v) } }
    val views = st?.views ?: LumenData.viewsOf(v)?.substringBefore(" ")
    val parts = listOfNotNull(
        views?.takeIf { cfg.cardViews }?.let { LumenIcons.Eye to it },
        st?.likes?.takeIf { cfg.cardLikes }?.let { LumenIcons.ThumbUp to it },
        st?.dislikes?.takeIf { cfg.cardDislikes }?.let { LumenIcons.ThumbDown to it },
    )
    if (parts.isEmpty()) return
    Row(modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xB3000000)).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { i, (icon, text) ->
            if (i > 0) Spacer(Modifier.width(7.dp))
            Icon(icon, 11.dp, Color.White); Spacer(Modifier.width(3.dp)); T(text, 10.sp, Color.White, FontWeight.SemiBold)
        }
    }
}

/** A Short: tall, title over the bottom. */
@Composable
fun ShortCard(v: Video, width: Dp, onFocus: ((Video) -> Unit)? = null, aspect: Float = 9f / 14f, modifier: Modifier = Modifier) {
    val t = LocalLumen.current
    val ctx = LocalContext.current
    Focusable(modifier.width(width), onFocus = { onFocus?.invoke(v) }, onLongClick = { LumenData.menu(ctx, v) }, onClick = { LumenData.open(ctx, v) }) { focused ->
        Box(
            Modifier.focusLook(focused, t.cardCorner).fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(t.cardCorner)).background(t.surface),
        ) {
            NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 400)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xCC000000))))
            ThumbStats(v, Modifier.align(Alignment.TopStart).padding(6.dp))
            T(v.title ?: "", 12.sp, Color.White, FontWeight.SemiBold, maxLines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
    }
}

/** A row of cards with its heading ("See all" on the right where the design has it). */
@Composable
fun CardRow(
    title: String, videos: List<Video>, cardWidth: Dp, style: CardStyle, modifier: Modifier = Modifier,
    titleIcon: String? = null, seeAll: (() -> Unit)? = null, shorts: Boolean = false, titleSize: TextUnit = 20.sp,
    startPad: Dp = 0.dp, onFocus: ((Video) -> Unit)? = null, onEnd: (() -> Unit)? = null,
    /** Focus lands on the first card when the row first shows (the start of a page). */
    initialFocus: Boolean = false,
    aspect: Float = 16f / 9f, showMeta: Boolean = false, endArrow: Boolean = false, shortAspect: Float = 9f / 14f,
    titleWeight: FontWeight = FontWeight.SemiBold,
    /** Where Up goes from this row's cards (e.g. the top tab bar), and a handle on its first card. */
    upFocus: androidx.compose.ui.focus.FocusRequester? = null, firstFocus: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val cfg = LocalConfig.current
    val videos = remember(videos, cfg.filterKey()) { cfg.keep(videos) }
    // Nothing left after Settings → What's shown: no row at all (not a title over nothing).
    if (videos.isEmpty()) return
    val seeAll = seeAll.takeIf { cfg.seeAllButtons }
    val title = if (cfg.rowTitles) title else ""
    val w = cardWidth * cfg.cardSize.scale
    val sAspect = if (shorts && cfg.shortsSquare) shortAspect else if (shorts) 9f / 14f else shortAspect
    val first = firstFocus ?: remember { androidx.compose.ui.focus.FocusRequester() }
    if (initialFocus && videos.isNotEmpty()) androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150); if (FocusGate.auto) runCatching { first.requestFocus() }
    }
    val t = LocalLumen.current
    Column(modifier) {
        if (title.isNotBlank() || seeAll != null) Row(Modifier.fillMaxWidth().padding(start = startPad, end = Space.page, bottom = Space.title), verticalAlignment = Alignment.CenterVertically) {
            if (titleIcon != null) T(titleIcon + " ", titleSize, t.live, FontWeight.Bold)
            T(title, titleSize, t.text, titleWeight, modifier = Modifier.weight(1f))
            if (seeAll != null) Focusable(onClick = seeAll) { f ->
                Row(Modifier.clip(CircleShape).background(if (f) t.selectedNavBg else t.glass).padding(horizontal = 14.dp, vertical = 6.dp)) {
                    T("See all  ›", 13.sp, if (f) t.selectedNavText else t.text, FontWeight.Medium)
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(start = startPad, end = 48.dp, top = 8.dp, bottom = cfg.rowSpacing.bottom), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            itemsIndexed(videos, key = { i, v -> (v.videoId ?: v.channelId ?: v.title ?: "") + i }, contentType = { _, v -> if (shorts || v.isShorts) 1 else 0 }) { i, v ->
                if (i >= videos.size - 4) onEnd?.let { DisposableEffect(videos.size) { it(); onDispose {} } }
                val up = upFocus
                val m = (if (i == 0) Modifier.focusRequester(first) else Modifier)
                    .then(if (up != null) Modifier.focusProperties { this.up = up } else Modifier)
                GrowFromLeft(i == 0) {
                    if (shorts || v.isShorts) ShortCard(v, if (sAspect >= 0.9f) w * 0.45f else w * 0.55f, onFocus, sAspect, m)
                    else VideoCard(v, w, style, m, aspect = aspect, onFocus = onFocus, showMeta = showMeta)
                }
            }
            if (endArrow && videos.size > 3) item(key = "arrow") {
                Box(Modifier.width(56.dp).aspectRatio(0.5f), contentAlignment = Alignment.Center) {
                    Focusable(onClick = { onEnd?.invoke() }) { f ->
                        Box(Modifier.size(44.dp).clip(CircleShape).background(if (f) t.selectedNavBg else Color(0x40FFFFFF)), contentAlignment = Alignment.Center) {
                            Icon(LumenIcons.Chevron, 22.dp, if (f) t.selectedNavText else Color.White)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Pills, chips, nav items

@Composable
fun Pill(label: String, selected: Boolean, modifier: Modifier = Modifier, icon: ImageVector? = null, onFocusSelect: Boolean = false, iconTurn: Float = 0f, onClick: () -> Unit) {
    val t = LocalLumen.current
    // Picked by landing on it (tabs): that's moving through a menu, so no page grabs focus when it opens.
    Focusable(modifier, onFocus = { if (onFocusSelect) { FocusGate.byMenu(); onClick() } }, onClick = onClick) { f ->
        Row(
            Modifier.clip(CircleShape)
                .background(if (selected || f) t.selectedNavBg else t.glass)
                .then(if (f && !selected) Modifier.border(2.dp, t.focusBrush, CircleShape) else Modifier)
                .padding(horizontal = 18.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) { Icon(icon, 16.dp, if (selected || f) t.selectedNavText else t.text, Modifier.graphicsLayer { rotationZ = iconTurn }); Spacer(Modifier.width(8.dp)) }
            T(label, 15.sp, if (selected || f) t.selectedNavText else t.text, if (selected) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}

@Composable
fun Icon(v: ImageVector, size: Dp, tint: Color, modifier: Modifier = Modifier) =
    Image(rememberVectorPainter(v), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/** The round account picture (or initial) at the top right. */
@Composable
fun Avatar(size: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val t = LocalLumen.current
    val tick = LocalAccountTick.current
    val url = remember(tick) { LumenData.accountAvatar }
    @Composable fun pic(f: Boolean) = Box(
        modifier.size(size).focusLook(f, size / 2, ring = false).clip(CircleShape).background(Brush.linearGradient(listOf(t.accent2, t.accent)))
            .then(if (f) Modifier.border(3.dp, t.focusBrush, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) NetImage(url, Modifier.fillMaxSize(), size = 200)
        else Icon(LumenIcons.You, size * 0.55f, Color.White)
    }
    if (onClick == null) pic(false) else Focusable(onClick = onClick) { f -> pic(f) }
}

/** The account picture in a top bar: OK opens the profile switcher. */
@Composable
fun ProfileButton(size: Dp = 42.dp) {
    val s = LocalState.current
    val me = remember { androidx.compose.ui.focus.FocusRequester() }
    var was by remember { mutableStateOf(false) }
    // Closing the switcher brings focus back to the picture.
    androidx.compose.runtime.LaunchedEffect(s.profilesOpen) {
        if (s.profilesOpen) was = true else if (was) { was = false; kotlinx.coroutines.delay(150); runCatching { me.requestFocus() } }
    }
    Avatar(size, Modifier.focusRequester(me), onClick = { s.profilesOpen = true })
}

// ---------------------------------------------------------------- Icons (outline, 24-unit grid)

object LumenIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()
    private fun filled(name: String, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.White), pathBuilder = block)
    }.build()

    val Home = icon("home") { moveTo(4f, 10.5f); lineTo(12f, 4f); lineTo(20f, 10.5f); lineTo(20f, 20f); lineTo(14.5f, 20f); lineTo(14.5f, 14f); lineTo(9.5f, 14f); lineTo(9.5f, 20f); lineTo(4f, 20f); close() }
    val Shorts = icon("shorts") {
        moveTo(14.5f, 3.5f); lineTo(7.5f, 7.6f); arcTo(3.6f, 3.6f, 0f, false, false, 8.2f, 14f); lineTo(9.6f, 14.6f); lineTo(8.3f, 15.4f)
        arcTo(3.6f, 3.6f, 0f, false, false, 11.9f, 21.6f); lineTo(16.5f, 18.9f); arcTo(3.6f, 3.6f, 0f, false, false, 15.8f, 12.5f)
        lineTo(14.4f, 11.9f); lineTo(15.7f, 11.1f); arcTo(3.6f, 3.6f, 0f, false, false, 14.5f, 3.5f); close()
        moveTo(10.6f, 10.4f); lineTo(14f, 12.4f); lineTo(10.6f, 14.4f); close()
    }
    val Subscriptions = icon("subs") {
        moveTo(5.5f, 8f); lineTo(18.5f, 8f); arcTo(2f, 2f, 0f, false, true, 20.5f, 10f); lineTo(20.5f, 18.5f); arcTo(2f, 2f, 0f, false, true, 18.5f, 20.5f)
        lineTo(5.5f, 20.5f); arcTo(2f, 2f, 0f, false, true, 3.5f, 18.5f); lineTo(3.5f, 10f); arcTo(2f, 2f, 0f, false, true, 5.5f, 8f); close()
        moveTo(6f, 5f); lineTo(18f, 5f); moveTo(8f, 2.5f); lineTo(16f, 2.5f)
        moveTo(10.5f, 11.5f); lineTo(14.5f, 14.25f); lineTo(10.5f, 17f); close()
    }
    val You = icon("you") { moveTo(12f, 4f); arcTo(4f, 4f, 0f, true, true, 11.99f, 4f); moveTo(4.5f, 20.5f); curveTo(5.5f, 15.5f, 18.5f, 15.5f, 19.5f, 20.5f) }
    val Explore = icon("explore") { moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f); moveTo(15.5f, 8.5f); lineTo(13.5f, 13.5f); lineTo(8.5f, 15.5f); lineTo(10.5f, 10.5f); close() }
    val Watchlist = icon("watchlist") { moveTo(6.5f, 3.5f); lineTo(17.5f, 3.5f); lineTo(17.5f, 20.5f); lineTo(12f, 16.5f); lineTo(6.5f, 20.5f); close() }
    val Download = icon("download") { moveTo(12f, 4f); lineTo(12f, 15f); moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f); moveTo(5f, 19.5f); lineTo(19f, 19.5f) }
    val Settings = icon("settings") {
        moveTo(12f, 9f); arcTo(3f, 3f, 0f, true, true, 11.99f, 9f)
        moveTo(12f, 2.8f); lineTo(13.6f, 5.1f); lineTo(16.4f, 4.4f); lineTo(16.9f, 7.2f); lineTo(19.6f, 8.3f); lineTo(18.6f, 11f); lineTo(20.2f, 13.3f)
        lineTo(17.9f, 14.9f); lineTo(18.1f, 17.7f); lineTo(15.3f, 17.9f); lineTo(13.9f, 20.4f); lineTo(11.3f, 19.2f); lineTo(8.8f, 20.6f); lineTo(7.6f, 18f)
        lineTo(4.8f, 17.5f); lineTo(5.3f, 14.7f); lineTo(3.4f, 12.6f); lineTo(5.3f, 10.5f); lineTo(4.6f, 7.7f); lineTo(7.4f, 7f); lineTo(8.4f, 4.3f); lineTo(11f, 5.2f); close()
    }
    val Search = icon("search") { moveTo(10.5f, 4f); arcTo(6.5f, 6.5f, 0f, true, true, 10.49f, 4f); moveTo(15.3f, 15.3f); lineTo(20f, 20f) }
    val Live = icon("live") {
        moveTo(8.5f, 8.5f); curveTo(6.6f, 10.4f, 6.6f, 13.6f, 8.5f, 15.5f); moveTo(15.5f, 8.5f); curveTo(17.4f, 10.4f, 17.4f, 13.6f, 15.5f, 15.5f)
        moveTo(5.6f, 5.6f); curveTo(2.1f, 9.1f, 2.1f, 14.9f, 5.6f, 18.4f); moveTo(18.4f, 5.6f); curveTo(21.9f, 9.1f, 21.9f, 14.9f, 18.4f, 18.4f)
        moveTo(12f, 10.5f); arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 10.5f)
    }
    val Library = icon("library") { moveTo(4.5f, 4f); lineTo(4.5f, 20f); moveTo(9f, 4f); lineTo(9f, 20f); moveTo(13f, 5f); lineTo(18.5f, 19.5f) }
    val Mic = icon("mic") {
        moveTo(12f, 3f); arcTo(3f, 3f, 0f, false, true, 15f, 6f); lineTo(15f, 11.5f); arcTo(3f, 3f, 0f, false, true, 9f, 11.5f); lineTo(9f, 6f); arcTo(3f, 3f, 0f, false, true, 12f, 3f); close()
        moveTo(5.5f, 11f); curveTo(5.5f, 18.5f, 18.5f, 18.5f, 18.5f, 11f); moveTo(12f, 17.5f); lineTo(12f, 21f)
    }
    val Bell = icon("bell") { moveTo(6f, 16.5f); lineTo(6f, 11f); curveTo(6f, 4.5f, 18f, 4.5f, 18f, 11f); lineTo(18f, 16.5f); lineTo(19.5f, 18f); lineTo(4.5f, 18f); close(); moveTo(10f, 20.5f); lineTo(14f, 20.5f) }
    val Play = filled("play") { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
    val Sparkle = icon("sparkle") { moveTo(12f, 3f); curveTo(12.8f, 9f, 15f, 11.2f, 21f, 12f); curveTo(15f, 12.8f, 12.8f, 15f, 12f, 21f); curveTo(11.2f, 15f, 9f, 12.8f, 3f, 12f); curveTo(9f, 11.2f, 11.2f, 9f, 12f, 3f); close() }
    val Groups = icon("groups") {
        moveTo(9f, 5f); arcTo(3f, 3f, 0f, true, true, 8.99f, 5f); moveTo(3f, 19.5f); curveTo(3.5f, 14f, 14.5f, 14f, 15f, 19.5f)
        moveTo(16f, 6f); arcTo(2.5f, 2.5f, 0f, true, true, 15.99f, 6f); moveTo(16.5f, 14f); curveTo(19f, 14f, 21f, 15.5f, 21f, 19f)
    }
    val History = icon("history") { moveTo(4f, 12f); arcTo(8f, 8f, 0f, true, false, 6.4f, 6.3f); moveTo(4f, 4.5f); lineTo(4f, 8.5f); lineTo(8f, 8.5f); moveTo(12f, 8f); lineTo(12f, 12.5f); lineTo(15f, 14.5f) }
    val Heart = icon("heart") { moveTo(12f, 20f); curveTo(4f, 14.5f, 2f, 10f, 4.5f, 6.5f); curveTo(7f, 3.5f, 10.5f, 4.5f, 12f, 7f); curveTo(13.5f, 4.5f, 17f, 3.5f, 19.5f, 6.5f); curveTo(22f, 10f, 20f, 14.5f, 12f, 20f); close() }
    /** Three sliders: the quick settings. */
    val Sliders = icon("sliders") {
        moveTo(4f, 7f); lineTo(20f, 7f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 17f); lineTo(20f, 17f)
        moveTo(9f, 5f); lineTo(9f, 9f); moveTo(15f, 10f); lineTo(15f, 14f); moveTo(7f, 15f); lineTo(7f, 19f)
    }
    val Speaker = icon("speaker") {
        moveTo(4f, 9.5f); lineTo(8f, 9.5f); lineTo(12.5f, 5.5f); lineTo(12.5f, 18.5f); lineTo(8f, 14.5f); lineTo(4f, 14.5f); close()
        moveTo(15.5f, 9f); curveTo(17f, 10.5f, 17f, 13.5f, 15.5f, 15f); moveTo(18f, 6.5f); curveTo(21f, 9.5f, 21f, 14.5f, 18f, 17.5f)
    }
    val Refresh = icon("refresh") { moveTo(19.5f, 12f); arcTo(7.5f, 7.5f, 0f, true, true, 17.3f, 6.7f); moveTo(19.5f, 3.5f); lineTo(19.5f, 8f); lineTo(15f, 8f) }
    val Filter = icon("filter") { moveTo(4f, 6f); lineTo(20f, 6f); moveTo(7f, 12f); lineTo(17f, 12f); moveTo(10f, 18f); lineTo(14f, 18f) }
    val Bluetooth = icon("bluetooth") { moveTo(7f, 7.5f); lineTo(16.5f, 16f); lineTo(12f, 20f); lineTo(12f, 4f); lineTo(16.5f, 8f); lineTo(7f, 16.5f) }
    val AirPlay = icon("airplay") { moveTo(7f, 17f); lineTo(4f, 17f); lineTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 17f); lineTo(17f, 17f); moveTo(12f, 14f); lineTo(16.5f, 20f); lineTo(7.5f, 20f); close() }
    val Chart = icon("chart") { moveTo(3.5f, 17f); lineTo(9f, 11f); lineTo(13f, 14.5f); lineTo(20.5f, 6.5f); moveTo(15.5f, 6.5f); lineTo(20.5f, 6.5f); lineTo(20.5f, 11.5f) }
    val Check = icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    val Plus = icon("plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Moon = icon("moon") { moveTo(20f, 14.5f); arcTo(8.5f, 8.5f, 0f, true, true, 9.5f, 4f); arcTo(6.5f, 6.5f, 0f, false, false, 20f, 14.5f); close() }
    val Sun = icon("sun") {
        moveTo(12f, 8f); arcTo(4f, 4f, 0f, true, true, 11.99f, 8f)
        moveTo(12f, 2.5f); lineTo(12f, 4.5f); moveTo(12f, 19.5f); lineTo(12f, 21.5f); moveTo(2.5f, 12f); lineTo(4.5f, 12f); moveTo(19.5f, 12f); lineTo(21.5f, 12f)
        moveTo(5.3f, 5.3f); lineTo(6.7f, 6.7f); moveTo(17.3f, 17.3f); lineTo(18.7f, 18.7f); moveTo(5.3f, 18.7f); lineTo(6.7f, 17.3f); moveTo(17.3f, 6.7f); lineTo(18.7f, 5.3f)
    }
    val Chevron = icon("chevron") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val ThumbUp = icon("thumbUp") { moveTo(7f, 10.5f); lineTo(7f, 20f); lineTo(4f, 20f); lineTo(4f, 10.5f); close(); moveTo(7f, 10.5f); lineTo(11f, 3.5f); curveTo(12.8f, 3.5f, 13.6f, 4.8f, 13f, 6.8f); lineTo(12.3f, 9.5f); lineTo(18.5f, 9.5f); curveTo(19.8f, 9.5f, 20.6f, 10.8f, 20.2f, 12f); lineTo(18.2f, 18.6f); curveTo(17.9f, 19.5f, 17.1f, 20f, 16.2f, 20f); lineTo(7f, 20f) }
    val ThumbDown = icon("thumbDown") { moveTo(17f, 13.5f); lineTo(17f, 4f); lineTo(20f, 4f); lineTo(20f, 13.5f); close(); moveTo(17f, 13.5f); lineTo(13f, 20.5f); curveTo(11.2f, 20.5f, 10.4f, 19.2f, 11f, 17.2f); lineTo(11.7f, 14.5f); lineTo(5.5f, 14.5f); curveTo(4.2f, 14.5f, 3.4f, 13.2f, 3.8f, 12f); lineTo(5.8f, 5.4f); curveTo(6.1f, 4.5f, 6.9f, 4f, 7.8f, 4f); lineTo(17f, 4f) }
    val Eye = icon("eye") { moveTo(2.5f, 12f); curveTo(5.5f, 6f, 18.5f, 6f, 21.5f, 12f); curveTo(18.5f, 18f, 5.5f, 18f, 2.5f, 12f); close(); moveTo(12f, 9.5f); arcTo(2.5f, 2.5f, 0f, true, true, 11.99f, 9.5f) }
}


/**
 * A video's views, likes and dislikes (YouTube's views; likes and dislikes from Return YouTube Dislike, as SmartTube's
 * player shows them). Asked for a moment after the video is focused, then kept.
 */
@Composable
fun VideoStats(v: Video?, modifier: Modifier = Modifier, size: TextUnit = 14.sp) {
    val t = LocalLumen.current
    if (v == null) return
    var st by remember(v.videoId) { mutableStateOf(LumenData.cachedStats(v.videoId)) }
    androidx.compose.runtime.LaunchedEffect(v.videoId) {
        if (st == null) { kotlinx.coroutines.delay(450); st = LumenData.stats(v) }
    }
    val views = st?.views ?: LumenData.viewsOf(v)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (views != null) { Icon(LumenIcons.Eye, size.value.dp, t.textDim); Spacer(Modifier.width(6.dp)); T(views, size, t.textDim); Spacer(Modifier.width(16.dp)) }
        st?.likes?.let { Icon(LumenIcons.ThumbUp, size.value.dp, t.textDim); Spacer(Modifier.width(6.dp)); T(it, size, t.textDim); Spacer(Modifier.width(16.dp)) }
        st?.dislikes?.let { Icon(LumenIcons.ThumbDown, size.value.dp, t.textDim); Spacer(Modifier.width(6.dp)); T(it, size, t.textDim) }
    }
}


/** When something in this item gets focus (coming back up), the list scrolls all the way to its top. */
fun Modifier.scrollTopOnFocus(list: androidx.compose.foundation.lazy.LazyListState, scope: kotlinx.coroutines.CoroutineScope): Modifier =
    this.onFocusChanged { f ->
        if (f.hasFocus && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(0) }
    }


// ---------------------------------------------------------------- Focus routing

/** How long the remote has to rest on a menu entry before its page opens (scrolling past doesn't load each page). */
const val SELECT_DELAY = 280L

/**
 * Whether a page that just opened may take focus for itself. Opened by landing on a menu entry, focus stays in the menu
 * (you're still choosing); opened with OK, the page takes it.
 */
/** The last thing you pressed OK on (focus returns there when Klio comes back to the front). */
object LastOpened {
    var req: androidx.compose.ui.focus.FocusRequester? = null
    fun restore() { req?.let { r -> runCatching { r.requestFocus() } } }
}

object FocusGate {
    private var byUser = true
    /** The quick settings are open: nothing behind them takes focus. */
    var panelOpen = false
    val auto get() = byUser && !panelOpen
    fun byMenu() { byUser = false }
    fun byClick() { byUser = true }
}

/**
 * Left at the left edge of the content (nothing more to the left) calls [onEdge] — the designs open the sidebar there,
 * from any row and any page.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.leftEdge(onEdge: () -> Unit): Modifier {
    val fm = LocalFocusManager.current
    val s = LocalState.current
    // While the main menu (sidebar / tabs) has focus, the page behind it dims: you always see where you are, and ▼
    // in the menu never looks like scrolling the page.
    val dim by androidx.compose.animation.core.animateFloatAsState(if (s.navFocused) 0.5f else 0f, androidx.compose.animation.core.tween(160), label = "navDim")
    // The page as one place to go: Right in the sidebar comes here even when nothing is right beside the entry.
    val content = remember { androidx.compose.ui.focus.FocusRequester() }
    DisposableEffect(content) {
        val go: () -> Boolean = { runCatching { content.requestFocus() }.isSuccess }
        s.focusContent = go
        onDispose { if (s.focusContent === go) s.focusContent = null }
    }
    return this.focusRequester(content).focusGroup().drawWithContent { drawContent(); if (dim > 0f) drawRect(Color.Black.copy(alpha = dim)) }.onKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.keyCode != KeyEvent.KEYCODE_DPAD_LEFT) false
        else if (k.action != KeyEvent.ACTION_DOWN) false
        else { if (!fm.moveFocus(FocusDirection.Left)) onEdge(); true }
    }
}

/**
 * A menu (sidebar, top tabs, settings sections): focus coming in from outside lands on the entry you're on, not on
 * whichever entry happens to be nearest — so entering never switches the page.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Modifier.menuEnter(current: androidx.compose.ui.focus.FocusRequester, nav: Boolean = false, backTarget: Boolean = nav, side: Boolean = false): Modifier {
    var had by remember { mutableStateOf(false) }
    val fm = LocalFocusManager.current
    val st = LocalState.current
    // The design's main menu also tells the app whether you're in it (the page dims; Back knows where to go), and Back
    // from a page brings you here.
    if (nav && backTarget) DisposableEffect(current) {
        st.focusNav = { runCatching { current.requestFocus() } }
        onDispose { if (st.navFocused) st.navFocused = false }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // A focus group (moving between its entries never reads as leaving and coming back) whose way in is the current
    // entry; if the TV's focus search still picks another, focus moves to the current one a frame later.
    // A sidebar: Right always goes into the page (to what's beside you, else to the page's start).
    val right = if (side) Modifier.onKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT || k.action != KeyEvent.ACTION_DOWN) false
        else { if (!fm.moveFocus(FocusDirection.Right)) st.focusContent?.invoke(); true }
    } else Modifier
    return this.then(right).onFocusChanged { f ->
        if (nav) st.navFocused = f.hasFocus
        if (f.hasFocus && !had) {
            had = true
            scope.launch { androidx.compose.runtime.withFrameNanos { }; runCatching { current.requestFocus() } }
        } else if (!f.hasFocus) had = false
    }.focusProperties { enter = { current } }.focusGroup()
}


/**
 * Up inside a scrolled list moves up through its rows, one at a time, all the way to the top — and only then leaves
 * the list (to the tabs or the hero above it). Without this, a TV's focus search jumps from a row straight to the
 * always-visible top tabs, because the rows above it are scrolled away (not on screen to be found).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Modifier.upWithinList(list: androidx.compose.foundation.gestures.ScrollableState, upTo: androidx.compose.ui.focus.FocusRequester? = null): Modifier {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val fm = LocalFocusManager.current
    return this.focusProperties {
        exit = { d ->
            if (d == FocusDirection.Up && list.canScrollBackward) {
                scope.launch {
                    list.animateScrollBy(-320f)
                    androidx.compose.runtime.withFrameNanos { }
                    fm.moveFocus(FocusDirection.Up)
                }
                androidx.compose.ui.focus.FocusRequester.Cancel
            } else if (d == FocusDirection.Up && upTo != null) upTo
            else androidx.compose.ui.focus.FocusRequester.Default
        }
    }.focusGroup()
}


/** One spacing system for every page: the page margin, the gap between rows, the space under a row's title. */
object Space {
    val page = 48.dp
    val rowGap = 26.dp
    val title = 10.dp
}

/**
 * A menu that goes round: past its last entry (▶ in a bar, ▼ in a list) you're on its first, and before its first you're
 * on its last — whatever the entries are (tabs, icons, the profile picture). It never leaves the menu sideways (along
 * its own direction); the other directions work as before.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun Modifier.loopFocus(vertical: Boolean): Modifier {
    val fm = LocalFocusManager.current
    return this.onKeyEvent { e ->
        val k = e.nativeKeyEvent
        if (k.action != KeyEvent.ACTION_DOWN) return@onKeyEvent false
        val dir = when (k.keyCode) {
            if (vertical) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_RIGHT -> if (vertical) FocusDirection.Down else FocusDirection.Right
            if (vertical) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_LEFT -> if (vertical) FocusDirection.Up else FocusDirection.Left
            else -> return@onKeyEvent false
        }
        val back = when (dir) { FocusDirection.Down -> FocusDirection.Up; FocusDirection.Up -> FocusDirection.Down; FocusDirection.Right -> FocusDirection.Left; else -> FocusDirection.Right }
        // The menu can't be left along its own direction (see below), so a failed move means "at the end":
        // walk to the other end.
        if (!fm.moveFocus(dir)) for (i in 0 until 40) { if (!fm.moveFocus(back)) break }
        true
    }.focusProperties {
        exit = { d ->
            val along = if (vertical) d == FocusDirection.Up || d == FocusDirection.Down else d == FocusDirection.Left || d == FocusDirection.Right
            if (along) androidx.compose.ui.focus.FocusRequester.Cancel else androidx.compose.ui.focus.FocusRequester.Default
        }
    }.focusGroup()
}
