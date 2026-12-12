// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import me.kavishdevar.librepods.presentation.theme.AndpopType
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
            val shape = RoundedCornerShape(23.dp)
            val wideText = LocalDensity.current.fontScale >= 1.4f
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 112.dp)
                .clip(shape).background(if (current) p.pc else p.s1.copy(alpha = .82f))
                .border(1.dp, if (current) p.pri else p.line2, shape)
                .semantics { selected = current }
                .clickable(role = Role.Button) {
                    if (pair.isDemoMode) model.chooseDemoDevice(pair.actualModel)
                    dashboard()
                }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val size = if (wideText) 48.dp else 74.dp
                if (pair.isHeadphones()) {
                    DevicePhoto(DeviceArtKind.Headphones, pair.instance?.model, Modifier.size(size))
                } else {
                    Row(Modifier.size(size), verticalAlignment = Alignment.CenterVertically) {
                        DevicePhoto(DeviceArtKind.Left, pair.instance?.model, Modifier.weight(1f).height(size * .75f).rotate(-12f))
                        DevicePhoto(DeviceArtKind.Right, pair.instance?.model, Modifier.weight(1f).height(size * .75f).rotate(12f))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(pair.deviceName, style = AndpopType.titleSmall, color = if (current) p.onPc else p.on)
                    Text(listOfNotNull(compactModelName(pair.instance?.model), stringResource(profile?.title ?: R.string.custom))
                        .joinToString(" · "), style = AndpopType.supporting, color = if (current) p.onPc else p.on2)
                    Text(stringResource(if (current) R.string.andpop_connected else R.string.devices_select),
                        style = AndpopType.label, color = if (current) p.onPc else p.pri)
                }
                Icon(if (current) AndpopIcons.Check else AndpopIcons.ChevronRight, null, Modifier.size(20.dp),
                    tint = if (current) p.onPc else p.on2)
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
                row { shape -> AndpopRow(shape, stringResource(R.string.tool_nearby), icon = AndpopIcons.Radar,
                    onClick = { navigate(Screen.Find) }) }
                row { shape -> AndpopRow(shape, stringResource(R.string.andpop_all_device_settings), icon = AndpopIcons.Tune,
                    onClick = { navigate(Screen.AirPodsSettings) }) }
            }
        }
    }
}
