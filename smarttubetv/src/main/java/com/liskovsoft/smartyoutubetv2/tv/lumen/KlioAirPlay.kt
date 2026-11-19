package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The AirPlay receiver is its own app ("Klio AirPlay", app.klio.airplay); Klio's quick settings switch it on and off
 * and show whether it's on, through its control receiver (ENABLE / DISABLE / STATUS, the status as a result code).
 */
object KlioAirPlay {
    const val PACKAGE = "app.klio.airplay"
    private const val RECEIVER = "io.github.jqssun.airplay.KlioControlReceiver"

    /** null = not known yet; true while iPhones can AirPlay to this TV. */
    var on by mutableStateOf<Boolean?>(null)

    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(PACKAGE, 0); true }.getOrDefault(false)

    private fun send(c: Context, action: String) {
        if (!installed(c)) { on = null; return }
        val i = Intent(action).setComponent(ComponentName(PACKAGE, RECEIVER))
        runCatching {
            c.sendOrderedBroadcast(i, null, object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) { on = resultCode == 1 }
            }, null, Activity.RESULT_CANCELED, null, null)
        }
    }

    fun refresh(c: Context) = send(c, "app.klio.airplay.STATUS")
    fun set(c: Context, enable: Boolean) { on = enable; send(c, if (enable) "app.klio.airplay.ENABLE" else "app.klio.airplay.DISABLE") }

    /** What the tile shows. */
    fun label(c: Context) = when {
        !installed(c) -> "Not installed"
        on == true -> "On — ready for iPhone"
        on == false -> "Off"
        else -> "…"
    }

    /** OK on the tile: on ⇄ off (or opens the app if it isn't set up yet). */
    fun toggle(c: Context): String {
        if (!installed(c)) return "Install Klio AirPlay first"
        val next = on != true
        set(c, next)
        return if (next) "AirPlay is on — choose this TV on your iPhone" else "AirPlay is off"
    }
}
