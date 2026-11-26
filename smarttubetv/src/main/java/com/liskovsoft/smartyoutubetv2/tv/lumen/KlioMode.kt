package com.liskovsoft.smartyoutubetv2.tv.lumen

/**
 * The phone build (`./gradlew … -PklioMobile`): the same Klio for an Android phone, held sideways, driven by touch.
 * No quick settings (they're the TV's accessibility overlay) and no BTC window; no self-update (it would fetch the TV
 * build). Its own app id (app.lumentv.tv.mobile), so it never replaces the TV app.
 */
object KlioMode {
    @JvmField
    val mobile: Boolean = com.liskovsoft.smartyoutubetv2.tv.BuildConfig.KLIO_MOBILE
}
