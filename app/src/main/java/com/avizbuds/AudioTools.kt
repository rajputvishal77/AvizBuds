package com.avizbuds

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

const val NECKBAND_EQ_PACKAGE = "com.aistudio.neckbandeq.vxkqzm"

enum class DeviceKind { NECKBAND, BUDS, HEADPHONES }

data class BatteryRow(val label: String, val level: Int)

data class DeviceSnapshot(
    val address: String,
    val rawName: String,
    val displayName: String,
    val subtitle: String,
    val kind: DeviceKind,
    val isMine: Boolean,
    val connected: Boolean,
    val isActiveOutput: Boolean,
    val connectionType: String,
    val battery: Int,
    val lastKnownBattery: Int,
    val lastSeenMs: Long,
    val supportsCaseRow: Boolean
) {
    fun rows(): List<BatteryRow> = if (supportsCaseRow) {
        // Left, Right, and Case battery are never fabricated: standard Android Bluetooth does not expose them.
        listOf(
            BatteryRow("Left", -1),
            BatteryRow("Right", -1),
            BatteryRow("Case", -1)
        )
    } else {
        listOf(BatteryRow("Battery", battery))
    }
}

fun btAllowed(c: Context) = Build.VERSION.SDK_INT < 31 ||
    c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

fun isNeckbandName(name: String?): Boolean =
    name?.contains("bullets wireless z2", ignoreCase = true) == true

fun isAvizName(name: String?): Boolean =
    name?.contains("aviz", ignoreCase = true) == true

fun isMineName(name: String?): Boolean = isNeckbandName(name) || isAvizName(name)

fun displayNameFor(name: String?): String = when {
    isNeckbandName(name) -> "OnePlus Z2"
    isAvizName(name) -> "Aviz 180"
    !name.isNullOrBlank() -> name.trim()
    else -> "Bluetooth Audio"
}

fun subtitleFor(name: String?, connectionType: String): String = when {
    isNeckbandName(name) -> "Neckband · $connectionType"
    isAvizName(name) -> "Earbuds · $connectionType"
    else -> connectionType
}

fun kindFor(name: String?, d: BluetoothDevice?): DeviceKind = when {
    isNeckbandName(name) -> DeviceKind.NECKBAND
    isAvizName(name) -> DeviceKind.BUDS
    d != null && runCatching {
        val major = d.bluetoothClass?.deviceClass
        major == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
            major == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES
    }.getOrDefault(false) -> DeviceKind.HEADPHONES
    else -> DeviceKind.BUDS
}

// Hidden Android methods. Some phones may block them, so failures return a safe value.
fun readBattery(d: BluetoothDevice): Int = runCatching {
    (d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int).takeIf { it in 0..100 } ?: -1
}.getOrDefault(-1)

fun readConnected(d: BluetoothDevice): Boolean = runCatching {
    d.javaClass.getMethod("isConnected").invoke(d) as Boolean
}.getOrDefault(false)

fun formatPercent(level: Int): String = if (level in 0..100) "$level%" else "Not reported"

fun isNeckbandEqInstalled(c: Context): Boolean =
    c.packageManager.getLaunchIntentForPackage(NECKBAND_EQ_PACKAGE) != null

fun activeBluetoothOutputs(c: Context): Map<String, Pair<String, Boolean>> {
    val am = c.getSystemService(AudioManager::class.java) ?: return emptyMap()
    val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val result = linkedMapOf<String, Pair<String, Boolean>>()
    outputs.forEach { info ->
        val typeLabel = when {
            info.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "A2DP"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) -> "LE Audio"
            else -> null
        }
        if (typeLabel != null) {
            val name = info.productName?.toString()?.trim().orEmpty()
            if (name.isNotEmpty()) {
                result[name.lowercase()] = typeLabel to true
            }
        }
    }
    return result
}

@SuppressLint("MissingPermission")
fun snapshotForDevice(c: Context, d: BluetoothDevice, activeOutputs: Map<String, Pair<String, Boolean>> = activeBluetoothOutputs(c)): DeviceSnapshot {
    val rawName = runCatching { d.name }.getOrNull().orEmpty()
    val match = activeOutputs[rawName.lowercase()]
    val isConnected = readConnected(d) || match != null
    val connType = match?.first ?: "Bluetooth"
    val bat = readBattery(d)
    val addr = runCatching { d.address }.getOrNull().orEmpty()
    val mine = isMineName(rawName)
    val hist = Prefs.historyFor(c, addr)
    if (isConnected && addr.isNotBlank()) {
        Prefs.recordDevice(c, addr, displayNameFor(rawName), bat, connType)
    }
    return DeviceSnapshot(
        address = addr,
        rawName = rawName,
        displayName = displayNameFor(rawName),
        subtitle = subtitleFor(rawName, connType),
        kind = kindFor(rawName, d),
        isMine = mine,
        connected = isConnected,
        isActiveOutput = match?.second == true,
        connectionType = connType,
        battery = bat,
        lastKnownBattery = if (bat in 0..100) bat else (hist?.lastBattery ?: -1),
        lastSeenMs = if (isConnected) System.currentTimeMillis() else (hist?.lastSeenMs ?: 0L),
        supportsCaseRow = isAvizName(rawName)
    )
}

@SuppressLint("MissingPermission")
fun loadDevices(c: Context, includeAll: Boolean): List<DeviceSnapshot> {
    val activeOutputs = activeBluetoothOutputs(c)
    val snapshots = mutableListOf<DeviceSnapshot>()
    val seenNames = mutableSetOf<String>()

    if (btAllowed(c)) {
        val adapter = c.getSystemService(BluetoothManager::class.java)?.adapter
        val bonded = adapter?.bondedDevices.orEmpty()
        bonded.forEach { d ->
            val rawName = runCatching { d.name }.getOrNull().orEmpty()
            val mine = isMineName(rawName)
            val isAudio = mine || isLikelyAudioDevice(d)
            if (includeAll && isAudio || mine) {
                val snap = snapshotForDevice(c, d, activeOutputs)
                snapshots += snap
                seenNames += rawName.lowercase()
            }
        }
    }

    // Zero-permission fallback from Earphones_1.0: detect active A2DP/LE Audio outputs directly via AudioManager.
    activeOutputs.forEach { (lowerName, pair) ->
        if (lowerName !in seenNames && (includeAll || isMineName(lowerName))) {
            val disp = displayNameFor(lowerName)
            snapshots += DeviceSnapshot(
                address = lowerName,
                rawName = lowerName,
                displayName = disp,
                subtitle = subtitleFor(lowerName, pair.first),
                kind = kindFor(lowerName, null),
                isMine = isMineName(lowerName),
                connected = true,
                isActiveOutput = true,
                connectionType = pair.first,
                battery = -1,
                lastKnownBattery = -1,
                lastSeenMs = System.currentTimeMillis(),
                supportsCaseRow = isAvizName(lowerName)
            )
        }
    }

    return snapshots.sortedWith(
        compareByDescending<DeviceSnapshot> { it.connected }
            .thenByDescending { it.isMine }
            .thenBy { it.displayName }
    )
}

@SuppressLint("MissingPermission")
private fun isLikelyAudioDevice(d: BluetoothDevice): Boolean = runCatching {
    val major = d.bluetoothClass?.majorDeviceClass
    major == BluetoothClass.Device.Major.AUDIO_VIDEO
}.getOrDefault(false)

fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Not seen yet"
    val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val sec = diff / 1000L
    return when {
        sec < 60L -> "Just now"
        sec < 3600L -> "${sec / 60L}m ago"
        sec < 86400L -> "${sec / 3600L}h ago"
        else -> "${sec / 86400L}d ago"
    }
}

fun samplePreviewDevice(kind: DeviceKind = DeviceKind.BUDS): DeviceSnapshot = when (kind) {
    DeviceKind.NECKBAND -> DeviceSnapshot(
        address = "preview-z2",
        rawName = "OnePlus Bullets Wireless Z2",
        displayName = "OnePlus Z2",
        subtitle = "Neckband · A2DP",
        kind = DeviceKind.NECKBAND,
        isMine = true,
        connected = true,
        isActiveOutput = true,
        connectionType = "A2DP",
        battery = 82,
        lastKnownBattery = 82,
        lastSeenMs = System.currentTimeMillis(),
        supportsCaseRow = false
    )
    else -> DeviceSnapshot(
        address = "preview-aviz",
        rawName = "Aviz 180",
        displayName = "Aviz 180",
        subtitle = "Earbuds · A2DP",
        kind = DeviceKind.BUDS,
        isMine = true,
        connected = true,
        isActiveOutput = true,
        connectionType = "A2DP",
        battery = 76,
        lastKnownBattery = 76,
        lastSeenMs = System.currentTimeMillis(),
        supportsCaseRow = true
    )
}

enum class PhaseMode(val label: String) {
    LEFT("Left"),
    RIGHT("Right"),
    IN_PHASE("In-Phase"),
    OUT_OF_PHASE("Out-of-Phase")
}

/** Pure-Kotlin stereo L/R and 80 Hz phase check tone generator adapted from Earphones_1.0. */
class PhaseTestPlayer(private val onStateChanged: (PhaseMode?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val playing = AtomicBoolean(false)
    @Volatile var currentMode: PhaseMode? = null
        private set
    private var thread: Thread? = null

    fun toggle(mode: PhaseMode) {
        if (currentMode == mode) {
            stop()
            return
        }
        stop()
        currentMode = mode
        playing.set(true)
        onStateChanged(mode)

        val t = Thread({
            val sampleRate = 48000
            val durationSec = 3.0
            val freq = if (mode == PhaseMode.LEFT || mode == PhaseMode.RIGHT) 440.0 else 80.0
            val totalFrames = (sampleRate * durationSec).toInt()
            val fadeFrames = (sampleRate * 0.04).toInt()
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull()

            if (track == null) {
                playing.set(false)
                currentMode = null
                main.post { onStateChanged(null) }
                return@Thread
            }

            try {
                track.play()
                val chunkFrames = 1024
                val buffer = ShortArray(chunkFrames * 2)
                var frame = 0
                val amp = 0.28 * Short.MAX_VALUE

                while (playing.get() && frame < totalFrames) {
                    val count = minOf(chunkFrames, totalFrames - frame)
                    for (i in 0 until count) {
                        val idx = frame + i
                        val env = when {
                            idx < fadeFrames -> idx.toFloat() / fadeFrames
                            idx > totalFrames - fadeFrames -> (totalFrames - idx).toFloat() / fadeFrames
                            else -> 1f
                        }.coerceIn(0f, 1f)
                        val sample = sin(2.0 * PI * freq * idx / sampleRate) * amp * env
                        val s = sample.toInt().toShort()
                        val neg = (-sample).toInt().toShort()
                        when (mode) {
                            PhaseMode.LEFT -> {
                                buffer[i * 2] = s
                                buffer[i * 2 + 1] = 0
                            }
                            PhaseMode.RIGHT -> {
                                buffer[i * 2] = 0
                                buffer[i * 2 + 1] = s
                            }
                            PhaseMode.IN_PHASE -> {
                                buffer[i * 2] = s
                                buffer[i * 2 + 1] = s
                            }
                            PhaseMode.OUT_OF_PHASE -> {
                                buffer[i * 2] = s
                                buffer[i * 2 + 1] = neg
                            }
                        }
                    }
                    track.write(buffer, 0, count * 2)
                    frame += count
                }
            } catch (_: Throwable) {
                // Ignored on interrupted playback
            } finally {
                runCatching { track.pause(); track.flush(); track.stop(); track.release() }
                if (currentMode == mode) {
                    playing.set(false)
                    currentMode = null
                    main.post { onStateChanged(null) }
                }
            }
        }, "AvizPhaseTest")
        thread = t
        t.start()
    }

    fun stop() {
        playing.set(false)
        currentMode = null
        thread?.interrupt()
        thread = null
        onStateChanged(null)
    }
}
