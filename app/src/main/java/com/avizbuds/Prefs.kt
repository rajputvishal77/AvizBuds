package com.avizbuds

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class PopupStyle(val id: String, val label: String) {
    BOTTOM_CARD("bottom_card", "Sheet"),
    TOP_BANNER("top_banner", "Banner"),
    MINIMAL_TOAST("minimal_toast", "Minimal");

    companion object {
        fun fromId(id: String?): PopupStyle = values().firstOrNull { it.id == id } ?: BOTTOM_CARD
    }
}

data class DeviceHistory(
    val address: String,
    val name: String,
    val lastBattery: Int,
    val lastSeenMs: Long,
    val connectionType: String
)

data class ActivityEntry(
    val name: String,
    val event: String,
    val battery: Int,
    val timestampMs: Long
)

/** Lightweight SharedPreferences store for popup settings, last-known state, and activity log. */
object Prefs {
    private const val FILE = "aviz_buds_prefs"
    private const val KEY_POPUP_STYLE = "popup_style"
    private const val KEY_POPUP_DURATION = "popup_duration_ms"
    private const val KEY_AUTO_POPUP = "auto_popup"
    private const val KEY_SHOW_ALL = "show_all_devices"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color"
    private const val KEY_HISTORY = "device_history_json"
    private const val KEY_EVENTS = "activity_events_json"
    private const val MAX_EVENTS = 8

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun popupStyle(c: Context): PopupStyle = PopupStyle.fromId(sp(c).getString(KEY_POPUP_STYLE, null))
    fun setPopupStyle(c: Context, style: PopupStyle) {
        sp(c).edit().putString(KEY_POPUP_STYLE, style.id).apply()
    }

    fun popupDurationMs(c: Context): Long = sp(c).getLong(KEY_POPUP_DURATION, 4500L)
    fun setPopupDurationMs(c: Context, ms: Long) {
        sp(c).edit().putLong(KEY_POPUP_DURATION, ms.coerceIn(2500L, 8000L)).apply()
    }

    fun autoPopup(c: Context): Boolean = sp(c).getBoolean(KEY_AUTO_POPUP, true)
    fun setAutoPopup(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_AUTO_POPUP, enabled).apply()
    }

    fun showAllDevices(c: Context): Boolean = sp(c).getBoolean(KEY_SHOW_ALL, false)
    fun setShowAllDevices(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_SHOW_ALL, enabled).apply()
    }

    fun dynamicColor(c: Context): Boolean = sp(c).getBoolean(KEY_DYNAMIC_COLOR, false)
    fun setDynamicColor(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
    }

    fun recordDevice(c: Context, address: String, name: String, battery: Int, connectionType: String) {
        if (address.isBlank()) return
        val prefs = sp(c)
        val map = runCatching { JSONObject(prefs.getString(KEY_HISTORY, "{}") ?: "{}") }
            .getOrElse { JSONObject() }
        val existing = map.optJSONObject(address)
        val keptBattery = if (battery in 0..100) battery else (existing?.optInt("bat", -1) ?: -1)
        val entry = JSONObject().apply {
            put("name", name)
            put("bat", keptBattery)
            put("ts", System.currentTimeMillis())
            put("type", connectionType)
        }
        map.put(address, entry)
        prefs.edit().putString(KEY_HISTORY, map.toString()).apply()
    }

    fun historyFor(c: Context, address: String): DeviceHistory? {
        if (address.isBlank()) return null
        val map = runCatching { JSONObject(sp(c).getString(KEY_HISTORY, "{}") ?: "{}") }.getOrNull()
            ?: return null
        val o = map.optJSONObject(address) ?: return null
        return DeviceHistory(
            address = address,
            name = o.optString("name", "Bluetooth device"),
            lastBattery = o.optInt("bat", -1),
            lastSeenMs = o.optLong("ts", 0L),
            connectionType = o.optString("type", "Bluetooth")
        )
    }

    fun recordEvent(c: Context, name: String, event: String, battery: Int) {
        val prefs = sp(c)
        val list = recentEvents(c).toMutableList()
        val now = System.currentTimeMillis()
        // Deduplicate rapid identical events within 4 seconds.
        val first = list.firstOrNull()
        if (first != null && first.name == name && first.event == event &&
            first.battery == battery && (now - first.timestampMs) < 4000L
        ) return

        list.add(0, ActivityEntry(name, event, battery, now))
        val arr = JSONArray()
        list.take(MAX_EVENTS).forEach {
            arr.put(JSONObject().apply {
                put("name", it.name)
                put("event", it.event)
                put("bat", it.battery)
                put("ts", it.timestampMs)
            })
        }
        prefs.edit().putString(KEY_EVENTS, arr.toString()).apply()
    }

    fun recentEvents(c: Context): List<ActivityEntry> {
        val raw = sp(c).getString(KEY_EVENTS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ActivityEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                ActivityEntry(
                    name = o.optString("name", "Earphones"),
                    event = o.optString("event", "Connected"),
                    battery = o.optInt("bat", -1),
                    timestampMs = o.optLong("ts", 0L)
                )
            )
        }
        return out
    }
}
