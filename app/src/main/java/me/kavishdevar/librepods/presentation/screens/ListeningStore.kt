// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.presentation.theme.LocalLandscape
import me.kavishdevar.librepods.presentation.theme.privateId
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import org.json.JSONArray
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

internal data class Routine(
    val name: String, val minute: Int, val days: Int, val profile: ListeningProfile, val enabled: Boolean,
) {
    fun matches(day: Int, time: Int) = enabled && minute == time && days and (1 shl day) != 0
    fun overlaps(other: Routine) = enabled && other.enabled && minute == other.minute && days and other.days != 0
}

internal data class Reading(val time: Long, val level: Int, val estimated: Boolean)

private const val WEEK = 7 * 86_400_000L
private const val INTERVAL = 15 * 60_000L

internal fun historyWith(readings: List<Reading>, next: Reading): List<Reading> {
    val recent = readings.filter { next.time - it.time in 0L until WEEK }
    val last = recent.lastOrNull()
    if (last != null && next.time / INTERVAL == last.time / INTERVAL) {
        if (last.level == next.level && last.estimated == next.estimated) return recent
        return recent.dropLast(1) + next
    }
    return recent + next
}

// The existing settings file is excluded from Android backup and device transfer.
// Scope every key to a profile and paired device. Demo and unpaired data stay in memory.
internal class ListeningStore(private val prefs: SharedPreferences?, private val key: String) {
    private fun <T> load(suffix: String, decode: (JSONArray) -> T): List<T> {
        val raw = prefs?.getString(key + suffix, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { runCatching { decode(array.getJSONArray(it)) }.getOrNull() }
    }

    var routines by mutableStateOf(load("rules") {
        Routine(it.getString(0), it.getInt(1), it.getInt(2), ListeningProfile.valueOf(it.getString(3)), it.getBoolean(4))
    })
        private set

    fun save(rules: List<Routine>) {
        routines = rules
        val array = JSONArray()
        rules.forEach { array.put(JSONArray().put(it.name).put(it.minute).put(it.days).put(it.profile.name).put(it.enabled)) }
        prefs?.edit()?.putString(key + "rules", array.toString())?.apply()
    }

    var inspected by mutableStateOf<DeviceArtKind?>(null)

    private val history = mutableStateMapOf<DeviceArtKind, List<Reading>>()
    fun readings(part: DeviceArtKind): List<Reading> = history.getOrPut(part) {
        val now = System.currentTimeMillis()
        load(part.name) { Reading(it.getLong(0), it.getInt(1), it.getBoolean(2)) }
            .filter { now - it.time in 0L until WEEK && it.level in 0..100 }
    }

    fun record(items: List<DashboardBattery>, now: Long) {
        for (item in items) {
            val level = item.level ?: continue
            if (item.lastSeen || level !in 0..100) continue
            val old = readings(item.art)
            val updated = historyWith(old, Reading(now, level, item.estimated))
            if (old == updated) continue
            history[item.art] = updated
            val array = JSONArray()
            updated.forEach { array.put(JSONArray().put(it.time).put(it.level).put(it.estimated)) }
            prefs?.edit()?.putString(key + item.art.name, array.toString())?.apply()
        }
    }

    private var lastRun = prefs?.getString(key + "ran", null)
    fun runDue(now: LocalDateTime, apply: (ListeningProfile) -> Boolean) {
        val stamp = now.truncatedTo(ChronoUnit.MINUTES).toString()
        if (stamp == lastRun) return
        val rule = routines.firstOrNull { it.matches(now.dayOfWeek.value - 1, now.hour * 60 + now.minute) } ?: return
        if (apply(rule.profile)) {
            lastRun = stamp
            prefs?.edit()?.putString(key + "ran", stamp)?.apply()
        }
    }
}

@Composable
internal fun rememberListeningStore(model: AirPodsViewModel, state: AirPodsUiState, connected: Boolean): ListeningStore {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    val owner = LocalLandscape.current?.owner
    val address = state.caseBattery.deviceAddress ?: if (!connected) prefs.getString("mac_address", null) else null
    val samples = remember(owner, state.isDemoMode) { mutableMapOf<String, ListeningStore>() }
    val store = remember(owner, address, state.isDemoMode, state.actualModel.takeIf { state.isDemoMode }) {
        if (state.isDemoMode) samples.getOrPut(state.actualModel) { ListeningStore(null, "sample") }
        else ListeningStore(if (owner != null && !address.isNullOrBlank()) prefs else null,
            "listening_" + owner + "_" + privateId(address.orEmpty()) + "_")
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(store, connected, lifecycle, state.caseBattery.deviceAddress) {
        if (!connected) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val current = model.uiState.value
                if (current.isLocallyConnected && current.isDemoMode == state.isDemoMode &&
                    (if (current.isDemoMode) current.actualModel == state.actualModel
                     else address != null && current.caseBattery.deviceAddress == address)) {
                    val case = current.caseBattery.current(SystemClock.elapsedRealtime())
                    store.record(dashboardBattery(current, true, current.isHeadphones(), case, case != null),
                        System.currentTimeMillis())
                    store.runDue(LocalDateTime.now()) { it.applyTo(model) }
                }
                delay(10_000L)
            }
        }
    }
    return store
}
