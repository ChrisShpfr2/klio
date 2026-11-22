package com.liskovsoft.smartyoutubetv2.tv.lumen

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/** A sidebar entry: the place and its icon. Every design's menu is built from this one list. */
data class NavEntry(val kind: NavKind, val icon: ImageVector)

val NAV_ENTRIES = listOf(
    NavEntry(NavKind.HOME, LumenIcons.Home), NavEntry(NavKind.SHORTS, LumenIcons.Shorts),
    NavEntry(NavKind.EXPLORE, LumenIcons.Explore), NavEntry(NavKind.LIVE, LumenIcons.Live),
    NavEntry(NavKind.SUBSCRIPTIONS, LumenIcons.Subscriptions), NavEntry(NavKind.HISTORY, LumenIcons.History),
    NavEntry(NavKind.YOU, LumenIcons.You), NavEntry(NavKind.LIBRARY, LumenIcons.Library),
    NavEntry(NavKind.SEARCH, LumenIcons.Search), NavEntry(NavKind.SETTINGS, LumenIcons.Settings),
)

/** The entries Settings → Navigation has on (Home and Settings always), minus [exclude]. */
@Composable
fun navEntries(exclude: Set<NavKind> = emptySet()): List<NavEntry> {
    val cfg = LocalConfig.current
    return NAV_ENTRIES.filter { it.kind !in exclude && cfg.navOn(it.kind) }.sortedBy { cfg.navIndex(it.kind) }
}

/** Whether [page] belongs to the entry [kind] (a category opened from Explore is still Explore; a channel is Home's). */
fun navSelected(page: Page, kind: NavKind) = page == kind.page || (kind == NavKind.EXPLORE && page == Page.HUB)
