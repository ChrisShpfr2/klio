package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.mediaserviceinterfaces.oauth.Account
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter

/** One profile choice: an account, "Add profile" or "No account". */
private sealed class Choice2 {
    data class Acc(val a: Account) : Choice2()
    object Add : Choice2()
    object Guest : Choice2()
}

private fun choices(hidden: String): List<Choice2> {
    val off = hidden.split('\n').filter { it.isNotBlank() }.toSet()
    // Settings → Profiles chooses which accounts show here; the one you're using always does.
    val shown = LumenData.accounts.filter { it.isSelected || LumenData.accountKey(it) !in off }
    return shown.map { Choice2.Acc(it) } + Choice2.Add + Choice2.Guest
}

private fun pick(ctx: android.content.Context, c: Choice2) {
    // In Klio: the whole switch (account, login, settings, a fresh start as that profile).
    val a = ctx as? LumenActivity
    if (a != null) when (c) {
        is Choice2.Acc -> { if (!c.a.isSelected) a.switchProfile(c.a, c.a.name ?: c.a.email ?: "profile"); return }
        Choice2.Guest -> { if (LumenData.signedIn) a.switchProfile(null, "No account"); return }
        Choice2.Add -> Unit
    }
    when (c) {
        is Choice2.Acc -> if (!c.a.isSelected) LumenData.selectAccount(ctx, c.a)
        Choice2.Guest -> if (LumenData.signedIn) LumenData.selectAccount(ctx, null)
        Choice2.Add -> LumenData.addAccount(ctx)
    }
}

/**
 * "Who's watching?" when Lumen starts, as Netflix and Prime Video open: your profiles (the accounts on this TV) as big
 * tiles, Add profile and No account. Settings → Profiles turns it off.
 */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val hidden = LocalConfig.current.hiddenAccounts
    val list = remember(LocalAccountTick.current, hidden) { choices(hidden) }
    val first = remember { FocusRequester() }
    DisposableEffect(Unit) { FocusGate.panelOpen = true; onDispose { FocusGate.panelOpen = false } }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(t.backdrop)).cached()) {
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.25f), Color.Transparent), radius = 1300f)))
        Column(Modifier.fillMaxSize().padding(top = 60.dp).trapFocus(), horizontalAlignment = Alignment.CenterHorizontally) {
            LumenLogo(52.dp, glow = true)
            Spacer(Modifier.height(70.dp))
            T("Who's watching?", 44.sp, t.text, FontWeight.SemiBold)
            Spacer(Modifier.height(44.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                val selectedIndex = list.indexOfFirst { it is Choice2.Acc && it.a.isSelected }.let { if (it < 0) list.lastIndex else it }
                list.forEachIndexed { i, c ->
                    ProfileTile(c, 150.dp, if (i == selectedIndex) Modifier.focusRequester(first) else Modifier) {
                        pick(ctx, c)
                        if (c !is Choice2.Add) onDone()
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            T("Turn this screen off in Settings → Profiles", 13.sp, t.textDim, modifier = Modifier.padding(bottom = 30.dp))
        }
    }
}

/** The profile switcher: OK on the account picture in a top bar opens it over the page. */
@Composable
fun ProfileSwitcher(visible: Boolean, onClose: () -> Unit) {
    val t = LocalLumen.current
    val ctx = LocalContext.current
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        val hidden = LocalConfig.current.hiddenAccounts
    val list = remember(LocalAccountTick.current, hidden) { choices(hidden) }
        val first = remember { FocusRequester() }
        DisposableEffect(Unit) { FocusGate.panelOpen = true; onDispose { FocusGate.panelOpen = false } }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(120); runCatching { first.requestFocus() } }
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.clip(RoundedCornerShape(30.dp)).background(t.surface.copy(alpha = 0.92f))
                    .background(Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x08FFFFFF))))
                    .border(1.5.dp, Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF))), RoundedCornerShape(30.dp))
                    .padding(horizontal = 40.dp, vertical = 30.dp)
                    // Focus stays in the switcher (◀ on the first profile used to land on the page behind it).
                    .trapFocus(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                T("Switch profile", 26.sp, t.text, FontWeight.SemiBold)
                T(LumenData.accountName?.let { "Watching as $it" } ?: "No account", 14.sp, t.textDim)
                Spacer(Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    val selectedIndex = list.indexOfFirst { it is Choice2.Acc && it.a.isSelected }.let { if (it < 0) list.lastIndex else it }
                    list.forEachIndexed { i, c ->
                        ProfileTile(c, 110.dp, if (i == selectedIndex) Modifier.focusRequester(first) else Modifier) {
                            pick(ctx, c)
                            onClose()
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (LumenData.signedIn) Pill("Manage accounts", false, icon = LumenIcons.Settings) { onClose(); LumenData.signIn(ctx) }
                    Pill("Close", false) { onClose() }
                }
            }
        }
    }
}

@Composable
private fun ProfileTile(c: Choice2, size: Dp, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalLumen.current
    val (name, picture, icon) = when (c) {
        is Choice2.Acc -> Triple(c.a.name ?: c.a.email ?: "Profile", c.a.avatarImageUrl, null as ImageVector?)
        Choice2.Add -> Triple("Add profile", null, LumenIcons.Plus)
        Choice2.Guest -> Triple("No account", null, LumenIcons.You)
    }
    val selected = c is Choice2.Acc && c.a.isSelected || (c is Choice2.Guest && !LumenData.signedIn)
    Focusable(modifier.width(size + 20.dp), onClick = onClick) { f ->
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier.size(size).focusLook(f, size * 0.2f, ring = false).clip(RoundedCornerShape(size * 0.2f))
                    .background(if (picture == null) Brush.linearGradient(listOf(t.accent2.copy(alpha = 0.6f), t.accent.copy(alpha = 0.6f))) else Brush.linearGradient(listOf(t.surface, t.surface)))
                    .then(if (f) Modifier.border(4.dp, Color.White, RoundedCornerShape(size * 0.2f)) else if (selected) Modifier.border(2.dp, t.accent, RoundedCornerShape(size * 0.2f)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (picture != null) NetImage(picture, Modifier.fillMaxSize(), size = 300)
                else Icon(icon ?: LumenIcons.You, size * 0.42f, Color.White)
            }
            Spacer(Modifier.height(12.dp))
            T(name, 16.sp, if (f) t.text else t.textDim, if (f) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            if (selected) T("● current", 11.sp, t.accent, FontWeight.SemiBold)
        }
    }
}

/**
 * Each profile has its own Klio: its settings, design, moods, playlist options and Klio's watch history. The files in
 * use always hold the current profile's; switching saves them under the old profile and loads the new one's (a profile
 * seen for the first time starts from the current settings). "Who's watching?" and which accounts it shows stay the
 * same for the whole TV.
 */
object ProfileSettings {
    private val FILES = listOf("lumen_config", "lumen_prefs", "lumen_playlist", "lumen_history")
    /** Kept for the whole TV, whoever is watching. */
    private val GLOBAL = setOf("welcome", "hidden_accounts")
    private fun meta(c: Context) = c.getSharedPreferences("lumen_profiles", Context.MODE_PRIVATE)

    fun currentKey(): String = LumenData.accounts.firstOrNull { it.isSelected }?.let { LumenData.accountKey(it) } ?: "guest"

    /** Makes the files hold [currentKey]'s settings. True when they changed (Klio then starts again as that profile). */
    @Synchronized
    fun sync(c: Context): Boolean {
        val now = currentKey()
        val owner = meta(c).getString("owner", null)
        if (owner == now) return false
        if (owner == null) { meta(c).edit().putString("owner", now).commit(); return false }
        for (f in FILES) {
            val live = c.getSharedPreferences(f, Context.MODE_PRIVATE)
            copy(live, c.getSharedPreferences("$f@$owner", Context.MODE_PRIVATE), keepGlobal = false)
            val saved = c.getSharedPreferences("$f@$now", Context.MODE_PRIVATE)
            if (saved.all.isNotEmpty()) copy(saved, live, keepGlobal = true)
        }
        meta(c).edit().putString("owner", now).commit()
        LumenHistory.reload()
        PlaylistPrefs.reload()
        return true
    }

    private fun copy(from: SharedPreferences, to: SharedPreferences, keepGlobal: Boolean) {
        val e = to.edit()
        to.all.keys.filter { !keepGlobal || it !in GLOBAL }.forEach { e.remove(it) }
        from.all.forEach { (k, v) ->
            if (keepGlobal && k in GLOBAL) return@forEach
            when (v) {
                is String -> e.putString(k, v); is Boolean -> e.putBoolean(k, v); is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v); is Float -> e.putFloat(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
        }
        e.commit()
    }
}

/** Keeps focus inside (a dialog over a page): moving past its edges does nothing. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.trapFocus(): Modifier = this.focusProperties { exit = { FocusRequester.Cancel } }.focusGroup()

/** "Who's watching?" is shown on the first start of each day. */
object WelcomeDay {
    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
    private fun p(c: Context) = c.getSharedPreferences("lumen_profiles", Context.MODE_PRIVATE)
    fun due(c: Context) = p(c).getString("welcome_day", null) != today()
    fun mark(c: Context) = p(c).edit().putString("welcome_day", today()).apply()
}
