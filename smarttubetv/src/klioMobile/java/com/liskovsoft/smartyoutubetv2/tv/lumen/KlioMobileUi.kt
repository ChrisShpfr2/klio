package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import io.reactivex.Observable
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.schedulers.Schedulers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// ---------------------------------------------------------------- The phone build's start

/** Plugs the phone screens in (called by [KlioMobileHooks.init] from the app's start, phone build only). */
object KlioMobileInit {
    @JvmStatic
    fun init(app: Application) {
        KlioMobileHooks.home = KlioMobileActivity::class.java
        KlioMobileHooks.player = { a, root, f -> KlioPhonePlayer(a, root, f) }
        // Klio's own phone screens and the player turn with the phone; SmartTube's few remaining TV screens
        // (some dialogs) stay sideways, where they fit.
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) {
                val phone = a is KlioMobileActivity || a is KlioOfflinePlayerActivity ||
                    a is com.liskovsoft.smartyoutubetv2.tv.ui.playback.PlaybackActivity
                a.requestedOrientation = if (phone) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
}

// ---------------------------------------------------------------- Look

internal val BG = Color(0xFF0F0F12)
internal val SURFACE = Color(0xFF212127)
internal val SURFACE2 = Color(0xFF2C2C33)
internal val DIM = Color(0xFFAAAAB4)
internal val RED = Color(0xFFFF2D3F)

/** Phone-sized type and spacing (the TV screens use bigger ones). */
@Composable
internal fun isTablet(): Boolean = LocalConfiguration.current.smallestScreenWidthDp >= 600

internal fun fmtTime(ms: Long): String {
    if (ms < 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Touch icons the phone screens need beyond Klio's own set. */
internal object PIcons {
    private fun line(name: String, w: Float = 2f, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()
    private fun solid(name: String, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.White), pathBuilder = block)
    }.build()

    val Play = solid("play") { moveTo(7f, 4.5f); lineTo(19.5f, 12f); lineTo(7f, 19.5f); close() }
    val Pause = solid("pause") { moveTo(6f, 4.5f); lineTo(10f, 4.5f); lineTo(10f, 19.5f); lineTo(6f, 19.5f); close(); moveTo(14f, 4.5f); lineTo(18f, 4.5f); lineTo(18f, 19.5f); lineTo(14f, 19.5f); close() }
    val Next = solid("next") { moveTo(5f, 5f); lineTo(15f, 12f); lineTo(5f, 19f); close(); moveTo(16.5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(16.5f, 19f); close() }
    val Prev = solid("prev") { moveTo(19f, 5f); lineTo(9f, 12f); lineTo(19f, 19f); close(); moveTo(5f, 5f); lineTo(7.5f, 5f); lineTo(7.5f, 19f); lineTo(5f, 19f); close() }
    val Replay = line("replay") { moveTo(5f, 12f); arcTo(7f, 7f, 0f, true, false, 7.2f, 7f); moveTo(4f, 4f); lineTo(4f, 8f); lineTo(8f, 8f) }
    val Fullscreen = line("full") { moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f); moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f); moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f); moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f) }
    val FullscreenExit = line("unfull") { moveTo(9f, 4f); lineTo(9f, 9f); lineTo(4f, 9f); moveTo(20f, 9f); lineTo(15f, 9f); lineTo(15f, 4f); moveTo(15f, 20f); lineTo(15f, 15f); lineTo(20f, 15f); moveTo(4f, 15f); lineTo(9f, 15f); lineTo(9f, 20f) }
    val Down = line("down") { moveTo(5f, 9f); lineTo(12f, 16f); lineTo(19f, 9f) }
    val Back = line("back") { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) }
    val Close = line("close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val CC = line("cc", 1.8f) {
        moveTo(5f, 5.5f); lineTo(19f, 5.5f); arcTo(2f, 2f, 0f, false, true, 21f, 7.5f); lineTo(21f, 16.5f); arcTo(2f, 2f, 0f, false, true, 19f, 18.5f)
        lineTo(5f, 18.5f); arcTo(2f, 2f, 0f, false, true, 3f, 16.5f); lineTo(3f, 7.5f); arcTo(2f, 2f, 0f, false, true, 5f, 5.5f); close()
        moveTo(10.5f, 10f); arcTo(2.2f, 2.2f, 0f, true, false, 10.5f, 14f); moveTo(17f, 10f); arcTo(2.2f, 2.2f, 0f, true, false, 17f, 14f)
    }
    val Share = line("share", 1.8f) { moveTo(13f, 5f); lineTo(20f, 11.5f); lineTo(13f, 18f); lineTo(13f, 14.5f); curveTo(8f, 14.5f, 5f, 16f, 3.5f, 19.5f); curveTo(4f, 13f, 7.5f, 9f, 13f, 8.5f); close() }
    val Comment = line("comment", 1.8f) {
        moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 16f); lineTo(9f, 16f); lineTo(5f, 20f); lineTo(5f, 16f); lineTo(4f, 16f); close()
    }
    val More = solid("more") {
        moveTo(12f, 4f); arcTo(1.8f, 1.8f, 0f, true, true, 11.99f, 4f); moveTo(12f, 10.2f); arcTo(1.8f, 1.8f, 0f, true, true, 11.99f, 10.2f)
        moveTo(12f, 16.4f); arcTo(1.8f, 1.8f, 0f, true, true, 11.99f, 16.4f)
    }
    val Gear = LumenIcons.Settings
    val Save = line("save", 1.8f) { moveTo(4f, 6f); lineTo(14f, 6f); moveTo(4f, 11f); lineTo(14f, 11f); moveTo(4f, 16f); lineTo(10f, 16f); moveTo(17f, 13f); lineTo(17f, 21f); moveTo(13f, 17f); lineTo(21f, 17f) }
    val Pip = line("pip", 1.8f) { moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(3f, 19f); close(); moveTo(12f, 12f); lineTo(18f, 12f); lineTo(18f, 16.5f); lineTo(12f, 16.5f); close() }
    val Shuffle = line("shuffle", 1.8f) { moveTo(3f, 7f); lineTo(7f, 7f); lineTo(16f, 17f); lineTo(21f, 17f); moveTo(3f, 17f); lineTo(7f, 17f); lineTo(16f, 7f); lineTo(21f, 7f); moveTo(18f, 4f); lineTo(21f, 7f); lineTo(18f, 10f); moveTo(18f, 14f); lineTo(21f, 17f); lineTo(18f, 20f) }
    val Trash = line("trash", 1.8f) { moveTo(4f, 7f); lineTo(20f, 7f); moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f); moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f) }
    val NotInterested = line("no", 1.8f) { moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f); moveTo(5.6f, 5.6f); lineTo(18.4f, 18.4f) }
}

// ---------------------------------------------------------------- Data helpers

internal val yt get() = com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance()

/** The first answer of a SmartTube call, off the main thread. */
internal suspend fun <T> Observable<T>.first(): T = suspendCancellableCoroutine { c ->
    val d = subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).firstElement()
        .subscribe({ c.resume(it) }, { c.resumeWithException(it) }, { c.resumeWithException(NoSuchElementException("empty")) })
    c.invokeOnCancellation { d.dispose() }
}

/** Fires a SmartTube call that answers with nothing (like, subscribe, save). */
internal fun Observable<*>.fire(done: (Boolean) -> Unit = {}) {
    subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread()).subscribe({}, { done(false) }, { done(true) })
}

internal fun share(c: Context, v: Video) {
    val url = when {
        v.videoId != null -> "https://youtu.be/${v.videoId}"
        v.playlistId != null -> "https://www.youtube.com/playlist?list=${v.playlistId}"
        v.channelId != null -> "https://www.youtube.com/channel/${v.channelId}"
        else -> return
    }
    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun titleOf(v: Video) = runCatching { v.getTitleFull() }.getOrNull() ?: v.title ?: ""

/**
 * What the phone screens open: a video plays in Klio's player; a channel or playlist opens the phone's own page
 * (in [KlioMobileActivity], also from the player).
 */
object PhoneNav {
    fun open(c: Context, v: Video) {
        when {
            v.isChannel || (v.videoId == null && v.playlistId == null && v.channelId != null) -> channel(c, v)
            v.videoId == null && v.playlistId != null -> playlist(c, v)
            else -> LumenData.play(c, v)
        }
    }
    fun channel(c: Context, v: Video) = c.startActivity(Intent(c, KlioMobileActivity::class.java).putExtra("open", "channel").putExtra("video", v.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun playlist(c: Context, v: Video) = c.startActivity(Intent(c, KlioMobileActivity::class.java).putExtra("open", "playlist").putExtra("video", v.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// ---------------------------------------------------------------- Pieces

@Composable
internal fun Tap(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.clickable(onClick = onClick), contentAlignment = Alignment.Center, content = content)

/** A round icon button (48 dp touch target). */
@Composable
internal fun IconTap(icon: ImageVector, size: Dp = 24.dp, tint: Color = Color.White, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, size, tint) }

/** A pill button: icon + label (the watch page's action row, sheets). */
@Composable
internal fun PillButton(label: String, icon: ImageVector? = null, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(36.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else SURFACE).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, 18.dp, if (on) Color.Black else Color.White); Spacer(Modifier.width(7.dp)) }
        T(label, 14.sp, if (on) Color.Black else Color.White, FontWeight.Medium)
    }
}

/** A bottom sheet over the screen; a tap outside or Back closes it. */
@Composable
internal fun Sheet(onClose: () -> Unit, full: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().then(if (full) Modifier.fillMaxHeight(0.86f) else Modifier.heightIn(max = 620.dp))
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(SURFACE)
                .clickable(remember { MutableInteractionSource() }, null) {}.navigationBarsPadding(),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF)))
            }
            content()
        }
    }
}

@Composable
internal fun SheetItem(label: String, icon: ImageVector? = null, detail: String? = null, checked: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, 22.dp, Color.White); Spacer(Modifier.width(18.dp)) }
        Column(Modifier.weight(1f)) {
            T(label, 15.sp, Color.White)
            if (detail != null) T(detail, 12.5.sp, DIM)
        }
        if (checked) Icon(LumenIcons.Check, 20.dp, Color.White)
    }
}

/** A video as a compact row (watch page "Up next", playlists, history): picture left, text right. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoRow(v: Video, index: Int? = null, onMenu: ((Video) -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { onClick?.invoke() ?: PhoneNav.open(ctx, v) }, onLongClick = { onMenu?.invoke(v) })
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        if (index != null) Box(Modifier.width(24.dp).padding(top = 30.dp), contentAlignment = Alignment.TopCenter) { T("$index", 12.sp, DIM) }
        Box(Modifier.width(if (isTablet()) 210.dp else 164.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(SURFACE)) {
            NetImage(v.cardImageUrl, Modifier.fillMaxSize(), size = 480)
            Badge(v)
            Progress(v)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            T(titleOf(v), 14.sp, Color.White, FontWeight.Medium, maxLines = 2, lineHeight = 18.sp)
            Spacer(Modifier.height(4.dp))
            T(listOfNotNull(v.author?.takeIf { it.isNotBlank() }, LumenData.viewsOf(v)).joinToString(" · "), 12.sp, DIM, maxLines = 2, lineHeight = 16.sp)
        }
        if (onMenu != null) Box(Modifier.size(36.dp).clip(CircleShape).clickable { onMenu(v) }, contentAlignment = Alignment.Center) { Icon(PIcons.More, 18.dp, DIM) }
    }
}

@Composable
internal fun BoxScope.Badge(v: Video) {
    val live = LumenData.isLiveNow(v)
    val b = if (live) "LIVE" else v.badge?.takeIf { it.isNotBlank() } ?: return
    Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(4.dp)).background(if (live) RED else Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp)) {
        T(b, 11.sp, Color.White, FontWeight.SemiBold)
    }
}

@Composable
internal fun BoxScope.Progress(v: Video) {
    val p = LumenData.progress(v) / 100f
    if (p > 0.01f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(RED))
    }
}

@Composable
internal fun Center(text: String) = Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { T(text, 15.sp, DIM, maxLines = 4) }

@Composable
internal fun Spinner(modifier: Modifier = Modifier) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
    val a by t.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "a")
    androidx.compose.foundation.Canvas(modifier.size(40.dp)) {
        drawArc(Color.White, a, 270f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = StrokeCap.Round))
    }
}

