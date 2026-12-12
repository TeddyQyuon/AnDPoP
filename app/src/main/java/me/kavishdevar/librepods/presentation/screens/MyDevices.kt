// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.*
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.theme.AndpopIcons
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel

private data class PairInfo(val address: String, val name: String)

// Match the service's AirPods UUID. Never start discovery or infer a connection from a bond.
private fun bondedPairs(context: Context): List<PairInfo>? {
    if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return null
    val service = ParcelUuid.fromString("74ec2172-0bad-4d01-8f77-997b2be0722a")
    return try {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        adapter?.bondedDevices.orEmpty().mapNotNull { pair ->
            if (pair.uuids?.contains(service) == true)
                PairInfo(pair.address, pair.name ?: context.getString(R.string.andpop_airpods_fallback))
            else null
        }.sortedBy { it.name }
    } catch (_: SecurityException) {
        null
    }
}

@Composable
internal fun MyDevices(
    model: AirPodsViewModel, state: AirPodsUiState, connected: Boolean,
    navigate: (Screen) -> Unit, dashboard: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pairs by produceState<List<PairInfo>?>(emptyList(), lifecycle, state.isDemoMode, connected) {
        if (!state.isDemoMode) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            value = withContext(Dispatchers.IO) { bondedPairs(context) }
        }
    }
    val openSettings = {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }
    val p = LocalAndpopPalette.current
    val active = state.caseBattery.deviceAddress
    val choices = if (state.isDemoMode) model.demoDevices() else listOfNotNull(state.takeIf { connected })
    AndpopDetailPage(stringResource(R.string.devices_title)) {
        AndpopFootnote(stringResource(if (state.isDemoMode) R.string.devices_samples else R.string.devices_system))
        choices.forEach { pair ->
            val current = pair.actualModel == state.actualModel
            val profile = ListeningProfile.entries.firstOrNull { it.matches(pair) }
            AndpopGroup(Modifier.padding(top = 12.dp)) {
                row { shape ->
                    val summary = listOfNotNull(
                        pair.instance?.model?.name,
                        if (profile != null) stringResource(profile.title) else stringResource(R.string.custom),
                        if (current) stringResource(R.string.andpop_connected) else null,
                    ).joinToString(" · ")
                    AndpopRow(shape, pair.deviceName, modifier = Modifier.semantics { selected = current },
                        supporting = summary, icon = if (pair.isHeadphones()) AndpopIcons.Headphones else AndpopIcons.Buds,
                        iconChip = true, showChevron = !current,
                        onClick = {
                            if (pair.isDemoMode) model.chooseDemoDevice(pair.actualModel)
                            dashboard()
                        }) {
                        if (current) Icon(AndpopIcons.Check, null, Modifier.size(22.dp), tint = p.pri)
                    }
                }
            }
        }
        if (!state.isDemoMode) {
            val others = pairs.orEmpty().filterNot { connected && it.address == active }
            if (pairs == null) InfoBanner(stringResource(R.string.devices_permission))
            else if (!connected && others.isEmpty()) InfoBanner(stringResource(R.string.devices_empty))
            AndpopGroup(Modifier.padding(top = 12.dp)) {
                others.forEach { pair ->
                    row { shape ->
                        AndpopRow(shape, pair.name, supporting = stringResource(R.string.devices_switch),
                            icon = AndpopIcons.Bluetooth, onClick = openSettings)
                    }
                }
            }
            if (!connected && model.isReady && state.connectionSuccessful && pairs != null) {
                AndpopTonalButton(stringResource(R.string.reconnect_to_last_device),
                    { model.reconnectFromSavedMac(); dashboard() }, Modifier.padding(top = 12.dp))
            }
            AndpopTonalButton(stringResource(R.string.andpop_bluetooth_settings), openSettings, Modifier.padding(top = 12.dp))
        }
        if (connected) {
            AndpopSectionHeader(stringResource(R.string.devices_current))
            AndpopGroup {
                row { shape -> AndpopRow(shape, stringResource(R.string.devices_rename), icon = AndpopIcons.Edit,
                    onClick = { navigate(Screen.Rename) }) }
                row { shape -> AndpopRow(shape, stringResource(R.string.tool_nearby), icon = AndpopIcons.Bluetooth,
                    onClick = { navigate(Screen.Find) }) }
                row { shape -> AndpopRow(shape, stringResource(R.string.andpop_all_device_settings), icon = AndpopIcons.Tune,
                    onClick = { navigate(Screen.AirPodsSettings) }) }
            }
        }
    }
}
