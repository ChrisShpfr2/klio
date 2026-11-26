package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** How big the price window is. */
/** What the price window shows. */
enum class TickerStyle(override val label: String) : Choice { CHART("Price and chart"), PRICE("Price only") }

enum class TickerSize(override val label: String, val scale: Float) : Choice { S("Small", 0.8f), M("Medium", 1f), L("Large", 1.25f) }

/**
 * The BTCUSDT.P price window (Binance USDⓈ-M perpetual): the last price, the 24 h change and the last hour as a line
 * (1 minute candles), in liquid glass at the top right — over Klio and, through the quick-settings service, over every
 * app. Off until turned on (quick settings, or Settings → TV). Size and see-through are for the whole TV.
 *
 * Data: public REST, no key — `/fapi/v1/klines` (60 × 1m, every 5 s, weight 1) and `/fapi/v1/ticker/24hr` (every
 * 30 s, weight 1); nothing is polled while it's off. On HTTP 418/429 it waits (Binance bans IPs that keep asking).
 */
object BtcTicker {
    private const val FILE = "lumen_quick"
    private fun p(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var on by mutableStateOf(false); private set
    var size by mutableStateOf(TickerSize.M); private set
    var style by mutableStateOf(TickerStyle.CHART); private set
    /** How solid the glass is (0.25 = very see-through, 0.9 = nearly solid). */
    var opacity by mutableFloatStateOf(0.72f); private set

    var price by mutableStateOf<Double?>(null); private set
    var change by mutableStateOf<Double?>(null); private set
    var closes by mutableStateOf<List<Double>>(emptyList()); private set
    var error by mutableStateOf(false); private set

    private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun load(c: Context) {
        if (loaded) return; loaded = true
        if (KlioMode.mobile) return // no BTC window on the phone
        val s = p(c)
        on = s.getBoolean("btc_on", false)
        size = runCatching { TickerSize.valueOf(s.getString("btc_size", null)!!) }.getOrDefault(TickerSize.M)
        opacity = s.getFloat("btc_opacity", 0.72f)
        style = runCatching { TickerStyle.valueOf(s.getString("btc_style", null)!!) }.getOrDefault(TickerStyle.CHART)
        if (on) start()
    }

    fun setOn(c: Context, v: Boolean) {
        load(c); on = v; p(c).edit().putBoolean("btc_on", v).apply()
        if (v) start() else stop()
        LumenQuickService.instance?.updateTicker()
    }
    fun toggle(c: Context) = setOn(c, !on).let { if (on) "BTC price on" else "BTC price off" }
    fun setStyle(c: Context, v: TickerStyle) { style = v; p(c).edit().putString("btc_style", v.name).apply() }
    fun setSize(c: Context, v: TickerSize) { size = v; p(c).edit().putString("btc_size", v.name).apply() }
    fun setOpacity(c: Context, v: Float) { opacity = v.coerceIn(0.25f, 0.9f); p(c).edit().putFloat("btc_opacity", opacity).apply() }

    private fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            var n = 0
            while (isActive) {
                var wait = 5_000L
                runCatching {
                    val k = JSONArray(get("https://fapi.binance.com/fapi/v1/klines?symbol=BTCUSDT&interval=1m&limit=60"))
                    val list = (0 until k.length()).map { k.getJSONArray(it).getString(4).toDouble() }
                    if (list.isNotEmpty()) { closes = list; price = list.last() }
                    if (n % 6 == 0) change = JSONObject(get("https://fapi.binance.com/fapi/v1/ticker/24hr?symbol=BTCUSDT")).getString("priceChangePercent").toDouble()
                    error = false
                }.onFailure { e ->
                    error = true
                    if (e is Banned) wait = e.waitMs
                }
                n++
                delay(wait)
            }
        }
    }

    private fun stop() { job?.cancel(); job = null }

    private class Banned(val waitMs: Long) : Exception()

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 6000
        try {
            val code = c.responseCode
            if (code == 418 || code == 429) {
                val retry = c.getHeaderField("Retry-After")?.toLongOrNull()?.times(1000)
                throw Banned(retry ?: if (code == 418) 600_000L else 60_000L)
            }
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    fun priceText(): String = price?.let { String.format(Locale.US, "%,.1f", it) } ?: "—"
    fun changeText(): String = change?.let { String.format(Locale.US, "%+.2f%%", it) } ?: ""
}

private val UP = Color(0xFF2BD98A)
private val DOWN = Color(0xFFFF5A5F)

/** The price window itself (drawn by Klio, or by the quick-settings service over other apps). */
@Composable
fun BtcTickerCard(modifier: Modifier = Modifier) {
    val k = BtcTicker
    val sc = k.size.scale
    val line = k.closes
    val upDay = (k.change ?: 0.0) >= 0
    val upHour = line.size < 2 || line.last() >= line.first()
    val shape = RoundedCornerShape(22.dp * sc)
    Column(
        modifier.width((if (k.style == TickerStyle.PRICE) 210.dp else 250.dp) * sc).clip(shape)
            // Liquid glass: a dark tint (how solid is adjustable), a sheen from the top, a bright rim.
            .background(Color(0xFF14121C).copy(alpha = k.opacity))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f * (0.5f + k.opacity)), Color.White.copy(alpha = 0.04f))))
            .border(1.2.dp, Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x22FFFFFF))), shape)
            .padding(horizontal = 16.dp * sc, vertical = 12.dp * sc),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp * sc).clip(CircleShape).background(if (k.error) Color(0xFFFFB648) else UP))
            Spacer(Modifier.width(7.dp * sc))
            T("BTCUSDT.P", 12.sp * sc, Color(0xE6FFFFFF), FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            T(if (k.style == TickerStyle.PRICE) "Binance" else "Binance · 1h", 11.sp * sc, Color(0x99FFFFFF))
        }
        Spacer(Modifier.height(4.dp * sc))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp * sc)) {
            T(k.priceText(), 24.sp * sc, Color.White, FontWeight.Bold)
            T(k.changeText(), 13.sp * sc, if (upDay) UP else DOWN, FontWeight.SemiBold, modifier = Modifier.padding(bottom = 3.dp * sc))
        }
        // Price only: no chart (an if, not an early return — that crashes Compose here).
        if (k.style != TickerStyle.PRICE) {
            Spacer(Modifier.height(6.dp * sc))
            val color = if (upHour) UP else DOWN
            Canvas(Modifier.fillMaxWidth().height(54.dp * sc)) {
                if (line.size < 2) return@Canvas
                val lo = line.min(); val hi = line.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
                fun pt(i: Int) = Offset(size.width * i / (line.size - 1), (size.height * (1 - (line[i] - lo) / span)).toFloat())
                val path = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until line.size) lineTo(pt(i).x, pt(i).y) }
                val fill = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
                drawPath(path, color, style = Stroke(2.dp.toPx() * sc, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(color, 3.dp.toPx() * sc, pt(line.size - 1))
            }
        }
    }
}
