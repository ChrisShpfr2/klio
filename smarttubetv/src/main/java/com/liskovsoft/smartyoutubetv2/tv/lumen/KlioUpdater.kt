package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liskovsoft.smartyoutubetv2.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Klio updates itself from the private GitHub repo's releases (every push to main builds one):
 * - On start and when you come back to Klio (at most every three hours) it asks GitHub for the latest release, with
 *   the read-only token the GitHub build put in ([BuildConfig.KLIO_UPDATE_TOKEN]); builds without one never check.
 * - A newer version (release "v3012" = version code 3012) is downloaded in the background — the APK for this TV's
 *   processor — and then offered: **Install now** opens Android's installer (one confirmation; Android doesn't allow
 *   silent installs for apps from outside a store), **Later** asks again next time.
 * - The first time, Android may ask to allow Klio to install apps (Fire TV: Settings → My Fire TV → Developer options →
 *   Install unknown apps → Klio).
 */
object KlioUpdater {
    data class Update(val code: Int, val name: String, val notes: String, val file: File)

    /** A downloaded update waiting to be installed (the prompt shows while [prompt] is true). */
    var ready by mutableStateOf<Update?>(null)
    var prompt by mutableStateOf(false)
    /** What the last check found, for Settings → About ("Up to date", "Downloading 1.5…", an error). */
    var status by mutableStateOf<String?>(null)
    @Volatile private var lastCheck = 0L
    @Volatile private var checking = false

    val currentName: String get() = BuildConfig.VERSION_NAME
    val canUpdate: Boolean get() = BuildConfig.KLIO_UPDATE_TOKEN.isNotBlank()

    /** Checks unless it did in the last three hours ([manual]: always, and says what it found). */
    suspend fun check(c: Context, manual: Boolean = false) {
        if (!canUpdate) { if (manual) status = "This copy of Klio was built without the update key, so it can't update itself"; return }
        if (checking || (!manual && System.currentTimeMillis() - lastCheck < 3 * 3600_000L)) return
        checking = true
        lastCheck = System.currentTimeMillis()
        if (manual) status = "Checking…"
        try {
            val u = withContext(Dispatchers.IO) { fetch(c, manual) }
            if (u != null) { ready = u; prompt = true; status = "Klio ${u.name} is ready to install" }
            else if (manual && ready == null) status = "Klio $currentName is up to date"
        } catch (e: Exception) {
            if (manual) status = "Couldn't check for updates: ${e.message ?: e.javaClass.simpleName}"
            android.util.Log.w("KlioUpdate", "check failed", e)
        } finally { checking = false }
    }

    private fun fetch(c: Context, manual: Boolean): Update? {
        // TVs: the latest release ("v3050"). Phones: the newest phone release ("m3050", never marked latest).
        val json = if (KlioMode.mobile) {
            val api = "https://api.github.com/repos/${BuildConfig.KLIO_REPO}/releases?per_page=30"
            val all = org.json.JSONArray(get(api, "application/vnd.github+json").use { it.bufferedReader().readText() })
            (0 until all.length()).map { all.getJSONObject(it) }
                .filter { !it.optBoolean("draft") && it.optString("tag_name").startsWith("m") }
                .maxByOrNull { it.optString("tag_name").removePrefix("m").toIntOrNull() ?: 0 } ?: return null
        } else {
            val api = "https://api.github.com/repos/${BuildConfig.KLIO_REPO}/releases/latest"
            JSONObject(get(api, "application/vnd.github+json").use { it.bufferedReader().readText() })
        }
        val code = json.optString("tag_name").removePrefix("v").removePrefix("m").toIntOrNull() ?: return null
        if (code <= BuildConfig.VERSION_CODE) return null
        val name = if (KlioMode.mobile) "1.${code - 3000}" else json.optString("name").removePrefix("Klio ").ifBlank { "1.${code - 3000}" }
        val notes = json.optString("body").lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        // The APK for this TV's processor (Fire TV Stick: armeabi-v7a), else the universal one.
        val assets = json.optJSONArray("assets") ?: return null
        val byName = (0 until assets.length()).map { assets.getJSONObject(it) }.associateBy { it.optString("name") }
        val asset = if (KlioMode.mobile) byName["klio-mobile.apk"] ?: return null
            else Build.SUPPORTED_ABIS.firstNotNullOfOrNull { byName["klio-$it.apk"] } ?: byName["klio-universal.apk"] ?: return null
        val file = File(c.cacheDir, "klio-update-$code.apk")
        c.cacheDir.listFiles { f -> f.name.startsWith("klio-update-") && f != file }?.forEach { it.delete() }
        if (!file.exists() || file.length() != asset.optLong("size")) {
            if (manual) status = "Downloading Klio $name…"
            val tmp = File(c.cacheDir, "klio-update.part")
            download(asset.optString("url"), tmp)
            if (tmp.length() < 1_000_000) { tmp.delete(); throw IllegalStateException("the download was incomplete") }
            tmp.renameTo(file)
        }
        return Update(code, name, notes, file)
    }

    /** GitHub's API, with the read-only token. */
    private fun get(url: String, accept: String): java.io.InputStream {
        val con = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "Bearer ${BuildConfig.KLIO_UPDATE_TOKEN}")
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connectTimeout = 15000; readTimeout = 30000
        }
        if (con.responseCode != 200) throw IllegalStateException("GitHub answered ${con.responseCode}")
        return con.inputStream
    }

    /**
     * A release file: the API answers with a redirect to a signed download link, which must be fetched *without* the
     * token (the storage server refuses requests carrying a second way of signing in).
     */
    private fun download(assetApiUrl: String, to: File) {
        val first = (URL(assetApiUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer ${BuildConfig.KLIO_UPDATE_TOKEN}")
            setRequestProperty("Accept", "application/octet-stream")
            connectTimeout = 15000; readTimeout = 60000
        }
        val stream = when (first.responseCode) {
            in 300..399 -> (URL(first.getHeaderField("Location")).openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 60000 }.inputStream
            200 -> first.inputStream
            else -> throw IllegalStateException("download failed (${first.responseCode})")
        }
        stream.use { input -> to.outputStream().use { input.copyTo(it) } }
    }

    /** Opens Android's installer (or first the "allow Klio to install apps" screen). */
    fun install(c: Context) {
        val u = ready ?: return
        if (Build.VERSION.SDK_INT >= 26 && !c.packageManager.canRequestPackageInstalls()) {
            status = "Allow Klio to install apps, then choose Install again"
            runCatching { c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        com.liskovsoft.sharedutils.helpers.Helpers.installPackage(c, u.file.absolutePath)
    }
}

/**
 * "Klio 1.5 is ready": Install now / Later, over the page. Focus can't leave it (the arrows stay on the two buttons,
 * Back does nothing, and focus is pulled back if anything behind takes it): only Install now or Later close it.
 */
@Composable
fun UpdatePrompt() {
    val t = LocalLumen.current
    val ctx = LocalContext.current
    val u = KlioUpdater.ready
    AnimatedVisibility(KlioUpdater.prompt && u != null, enter = fadeIn(), exit = fadeOut()) {
        val first = remember { FocusRequester() }
        DisposableEffect(Unit) { FocusGate.panelOpen = true; onDispose { FocusGate.panelOpen = false } }
        var inside by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(150); runCatching { first.requestFocus() }
            while (true) { kotlinx.coroutines.delay(400); if (!inside) runCatching { first.requestFocus() } }
        }
        Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(560.dp).clip(RoundedCornerShape(28.dp)).background(t.surface.copy(alpha = 0.96f))
                    .background(Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x08FFFFFF))))
                    .border(1.5.dp, Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF))), RoundedCornerShape(28.dp))
                    .padding(horizontal = 36.dp, vertical = 30.dp)
                    .onFocusChanged { inside = it.hasFocus }
                    .trapFocus(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KlioMark(44.dp, glow = true)
                Spacer(Modifier.height(18.dp))
                T("Klio ${u?.name ?: ""} is ready", 26.sp, t.text, FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                T(u?.notes?.take(140) ?: "", 14.sp, t.textDim, maxLines = 3)
                Spacer(Modifier.height(6.dp))
                T("You're on ${KlioUpdater.currentName}", 12.sp, t.textDim)
                KlioUpdater.status?.takeIf { it.startsWith("Allow") }?.let { T(it, 13.sp, t.accent, FontWeight.Medium, modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(22.dp))
                Row(Modifier.loopFocus(vertical = false), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("Install now", true, Modifier.focusRequester(first), icon = LumenIcons.Play) { KlioUpdater.install(ctx) }
                    Pill("Later", false) { KlioUpdater.prompt = false }
                }
            }
        }
    }
}
