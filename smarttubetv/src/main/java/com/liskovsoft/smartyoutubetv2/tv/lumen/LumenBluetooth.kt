package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Bluetooth without the Fire TV settings: the devices paired with this TV, which are connected, and connect /
 * disconnect with OK.
 * - Connecting an already paired speaker, headphones, keyboard or controller uses Android's own (non-public) connect
 *   call on the audio / input profile. Where the TV doesn't allow it, OK opens Fire TV's "Controllers & Bluetooth
 *   Devices" directly, so it's still one press.
 * - Pairing a **new** device always happens there (it needs the TV's pairing screen).
 * - Remotes and other input devices are never disconnected from here (you could lose your remote); only connected.
 */
object LumenBluetooth {
    enum class Kind { AUDIO, INPUT, OTHER }
    data class Dev(val device: BluetoothDevice, val name: String, val connected: Boolean, val kind: Kind)

    /** Bumps when a device connects or disconnects, so lists redraw. */
    val tick = mutableIntStateOf(0)

    private const val HID_HOST = 4 // BluetoothProfile.HID_HOST (hidden constant)
    private val proxies = HashMap<Int, BluetoothProfile>()
    @Volatile private var started = false

    private val adapter: BluetoothAdapter? get() = runCatching { BluetoothAdapter.getDefaultAdapter() }.getOrNull()

    fun allowed(c: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
        c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Opens the profile connections once (they're needed to see and change what's connected). */
    @SuppressLint("MissingPermission")
    fun start(c: Context) {
        if (started || !allowed(c)) return
        val a = adapter ?: return
        started = true
        val app = c.applicationContext
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) { proxies[profile] = proxy; tick.intValue++ }
            override fun onServiceDisconnected(profile: Int) { proxies.remove(profile); tick.intValue++ }
        }
        listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, HID_HOST).forEach { runCatching { a.getProfileProxy(app, listener, it) } }
        val f = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED); addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED")
        }
        runCatching { app.registerReceiver(object : BroadcastReceiver() { override fun onReceive(ctx: Context, i: Intent) { tick.intValue++ } }, f) }
    }

    val on: Boolean @SuppressLint("MissingPermission") get() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    /** Paired devices, connected first, then audio, then the rest. */
    @SuppressLint("MissingPermission")
    fun devices(c: Context): List<Dev> {
        if (!allowed(c)) return emptyList()
        start(c)
        val a = adapter ?: return emptyList()
        val connected = proxies.values.flatMap { p -> runCatching { p.connectedDevices }.getOrDefault(emptyList()) }.map { it.address }.toSet()
        return runCatching { a.bondedDevices.orEmpty() }.getOrDefault(emptySet()).map { d ->
            val cls = runCatching { d.bluetoothClass?.majorDeviceClass }.getOrNull()
            val kind = when (cls) {
                BluetoothClass.Device.Major.AUDIO_VIDEO -> Kind.AUDIO
                BluetoothClass.Device.Major.PERIPHERAL -> Kind.INPUT
                else -> if (d.type == BluetoothDevice.DEVICE_TYPE_LE) Kind.INPUT else Kind.OTHER
            }
            Dev(d, runCatching { d.name }.getOrNull()?.ifBlank { null } ?: d.address, d.address in connected, kind)
        }.filter { !isTvRemote(it) }.sortedWith(compareBy({ !it.connected }, { it.kind != Kind.AUDIO }, { it.name.lowercase() }))
    }

    /**
     * The TV's own remote ("Amazon Fire TV Remote", "AFTxx Remote"…) is never listed, so it can't be unpaired by accident
     * (without it the TV can't be controlled).
     */
    private fun isTvRemote(d: Dev): Boolean {
        val n = d.name.lowercase()
        return (n.contains("remote") || n.contains("fernbedienung")) && (n.contains("fire tv") || n.contains("amazon") || n.startsWith("aft"))
    }

    /** What the device is, in a few words. */
    fun label(d: Dev) = when {
        d.connected -> "Connected"
        d.kind == Kind.AUDIO -> "Paired speaker / headphones"
        d.kind == Kind.INPUT -> "Paired remote / controller"
        else -> "Paired"
    }

    /**
     * OK on a device: connects it (or disconnects connected headphones / speakers). Returns a message; when the TV
     * doesn't let Klio do it, opens Fire TV's Bluetooth screen instead.
     */
    fun toggle(c: Context, d: Dev): String {
        val profile = proxies[if (d.kind == Kind.INPUT) HID_HOST else BluetoothProfile.A2DP]
        if (d.connected && d.kind == Kind.INPUT) return "${d.name} is connected"
        val method = if (d.connected) "disconnect" else "connect"
        val ok = profile != null && runCatching {
            profile.javaClass.getMethod(method, BluetoothDevice::class.java).invoke(profile, d.device) as? Boolean ?: true
        }.getOrDefault(false)
        if (ok) { tick.intValue++; return if (d.connected) "Disconnecting ${d.name}…" else "Connecting ${d.name}…" }
        openSettings(c)
        return "Opened Bluetooth settings for ${d.name}"
    }

    /** Fire TV's "Controllers & Bluetooth Devices" (or Android's Bluetooth settings on other TVs). */
    fun openSettings(c: Context) {
        val tries = listOf(
            Intent("android.settings.CONTROLLERS_SETTINGS"),
            Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS),
            Intent(android.provider.Settings.ACTION_SETTINGS),
        )
        for (i in tries) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

/** Klio's ≡ panel, Bluetooth page: the paired devices (OK connects / disconnects) and "Pair a new device". */
@Composable
fun BluetoothList(onMessage: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val t = LumenBluetooth.tick.intValue
    val first = androidx.compose.runtime.remember { FocusRequester() }
    LaunchedEffect(Unit) { LumenBluetooth.start(ctx); kotlinx.coroutines.delay(100); runCatching { first.requestFocus() } }
    val devices = LumenBluetooth.devices(ctx)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(LumenIcons.Bluetooth, 22.dp, Color.White); Spacer(Modifier.width(10.dp))
            T("Bluetooth", 20.sp, Color.White, FontWeight.SemiBold, modifier = Modifier.weight(1f))
            T(if (LumenBluetooth.on) "On" else "Off", 13.sp, Color(0xB3FFFFFF))
        }
        if (!LumenBluetooth.allowed(ctx)) T("Allow Klio to use Bluetooth (Android asks when you open this).", 13.sp, Color(0xB3FFFFFF))
        else if (devices.isEmpty()) T("No paired devices yet.", 13.sp, Color(0xB3FFFFFF))
        devices.forEachIndexed { i, d ->
            Focusable(if (i == 0) Modifier.focusRequester(first) else Modifier, onClick = { onMessage(LumenBluetooth.toggle(ctx, d)) }) { f ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (f) Color.White else Color(0x26FFFFFF)).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (d.kind == LumenBluetooth.Kind.AUDIO) LumenIcons.Speaker else LumenIcons.Bluetooth, 18.dp, if (f) Color.Black else Color.White)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        T(d.name, 15.sp, if (f) Color.Black else Color.White, FontWeight.SemiBold, maxLines = 1)
                        T(LumenBluetooth.label(d), 12.sp, if (f) Color(0x99000000) else if (d.connected) Color(0xFF7CE38B) else Color(0xB3FFFFFF))
                    }
                    if (f && !(d.connected && d.kind == LumenBluetooth.Kind.INPUT)) T(if (d.connected) "Disconnect" else "Connect", 12.sp, Color.Black, FontWeight.Bold)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Pair a new device", false, if (devices.isEmpty()) Modifier.focusRequester(first) else Modifier, icon = LumenIcons.Plus) { LumenBluetooth.openSettings(ctx) }
            Pill("Back", false) { onBack() }
        }
    }
}
