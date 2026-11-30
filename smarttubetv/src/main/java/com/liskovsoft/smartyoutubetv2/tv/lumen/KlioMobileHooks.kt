package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.app.Application
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.PlaybackFragment

/**
 * Where the phone build (src/klioMobile, only compiled with `-PklioMobile`) plugs in. The TV build has none of the
 * phone code: everything here stays null there and SmartTube / Klio's TV screens run as they are.
 */
object KlioMobileHooks {
    /** The phone's main screen (KlioMobileActivity); Klio's TV home hands over to it. */
    @JvmField var home: Class<*>? = null

    /** The phone's own player screen over SmartTube's player (instead of the TV controls). */
    @JvmField var player: ((ComponentActivity, ViewGroup, PlaybackFragment) -> MobilePlayerUi)? = null

    @JvmStatic
    fun init(app: Application) {
        if (!KlioMode.mobile) return
        runCatching {
            Class.forName("com.liskovsoft.smartyoutubetv2.tv.lumen.KlioMobileInit").getMethod("init", Application::class.java).invoke(null, app)
        }.onFailure { android.util.Log.e("Klio", "phone screens missing", it) }
    }
}

/** The phone player screen, as SmartTube's player fragment sees it. */
interface MobilePlayerUi {
    /** A key (Back) for the phone screen: true when it used it (closed a panel, left full screen). */
    fun onKey(event: KeyEvent): Boolean
}
