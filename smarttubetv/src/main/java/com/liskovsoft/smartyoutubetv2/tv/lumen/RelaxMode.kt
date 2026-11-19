package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter

/**
 * Relax mode (new in Lumen TV): calm music (LoFi, sleep or focus mixes) that stops by itself after the time you pick,
 * and the player closes, so the TV can go to sleep.
 */
object RelaxMode {
    private val handler = Handler(Looper.getMainLooper())
    private var stop: Runnable? = null
    var endsAt: Long = 0
        private set

    enum class Mood(val label: String, val hub: Hub) { RELAX("Relax", Hub.RELAX), SLEEP("Sleep", Hub.SLEEP), FOCUS("Focus", Hub.FOCUS) }

    /** Plays the first video of [mood]'s feed (when it's loaded) and stops after [minutes]. */
    fun start(c: Context, mood: Mood, minutes: Int, first: com.liskovsoft.smartyoutubetv2.common.app.models.data.Video?) {
        if (first == null) { Toast.makeText(c, "Still loading ${mood.label} — try again in a moment", Toast.LENGTH_SHORT).show(); return }
        cancel()
        LumenData.play(c, first)
        val app = c.applicationContext
        stop = Runnable { runCatching { PlaybackPresenter.instance(app).forceFinish() }; endsAt = 0 }
        endsAt = System.currentTimeMillis() + minutes * 60_000L
        handler.postDelayed(stop!!, minutes * 60_000L)
        LumenPrefs.setRelaxTimerMin(c, minutes)
        Toast.makeText(c, "${mood.label} mode: stops in $minutes min", Toast.LENGTH_LONG).show()
    }

    fun cancel() { stop?.let(handler::removeCallbacks); stop = null; endsAt = 0 }

    /** Only the timer (the quick settings' Sleep): whatever plays stops after [minutes]. */
    fun startTimer(c: Context, minutes: Int) {
        cancel()
        val app = c.applicationContext
        stop = Runnable { runCatching { PlaybackPresenter.instance(app).forceFinish() }; endsAt = 0 }
        endsAt = System.currentTimeMillis() + minutes * 60_000L
        handler.postDelayed(stop!!, minutes * 60_000L)
    }
}

/** The Relax mode buttons, for the Explore hubs. */
@Composable
fun RelaxButtons() {
    val s = LocalState.current
    val t = LocalLumen.current
    val ctx = LocalContext.current
    Column {
        T("Relax mode", 16.sp, t.text, FontWeight.SemiBold)
        T("Calm music that stops by itself: 30 / 60 / 90 min", 12.sp, t.textDim, maxLines = 2)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RelaxMode.Mood.values().forEach { m ->
                val f = s.feed("hub:" + m.hub.name) { LumenData.hub(m.hub) }
                val minutes = when (m) { RelaxMode.Mood.SLEEP -> 60; RelaxMode.Mood.FOCUS -> 90; else -> 30 }
                Pill(m.label, false) {
                    RelaxMode.start(ctx, m, minutes, f.rows.value.firstOrNull()?.videos?.firstOrNull())
                }
            }
        }
    }
}
