// SPDX-License-Identifier: GPL-3.0-or-later

package me.kavishdevar.librepods.presentation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers
import me.kavishdevar.librepods.data.Capability
import me.kavishdevar.librepods.data.StemAction
import me.kavishdevar.librepods.presentation.components.AndpopGroup
import me.kavishdevar.librepods.presentation.components.AndpopRow
import me.kavishdevar.librepods.presentation.components.AndpopSectionHeader
import me.kavishdevar.librepods.presentation.components.AndpopSwitchRow
import me.kavishdevar.librepods.presentation.theme.AndpopIcons
import me.kavishdevar.librepods.presentation.theme.AndpopType
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState

internal enum class DashboardDeviceControl {
    Devices,
    Rename,
    Microphone,
    LeftStem,
    RightStem,
    Accessibility,
    Firmware,
    Advanced,
    Find,
    History,
    Routines,
}

@Composable
internal fun DashboardDeviceSettings(
    state: AirPodsUiState,
    onWearDetectionChanged: (Boolean) -> Unit,
    onConversationAwarenessChanged: (Boolean) -> Unit,
    onOpenControl: (DashboardDeviceControl) -> Unit,
) {
    val hasConversationAwareness = Capability.CONVERSATION_AWARENESS in state.capabilities && state.isPremium
    AndpopGroup(Modifier.padding(top = 14.dp)) {
        if (hasConversationAwareness) {
            row { shape ->
                AndpopSwitchRow(shape, stringResource(R.string.conversation_awareness),
                    state.conversationEnabled(), onConversationAwarenessChanged, icon = AndpopIcons.Chat)
            }
        }
        row { shape ->
            AndpopSwitchRow(shape, stringResource(R.string.andpop_ear_detection),
                state.automaticEarDetectionEnabled, onWearDetectionChanged, icon = AndpopIcons.Ear)
        }
    }

    AndpopSectionHeader(stringResource(R.string.tool_controls)) {
        androidx.compose.material3.TextButton(onClick = { onOpenControl(DashboardDeviceControl.Advanced) }) {
            Text(stringResource(R.string.tool_view_all), color = LocalAndpopPalette.current.pri)
            Icon(AndpopIcons.ChevronRight, null, Modifier.size(18.dp))
        }
    }
    val microphone = state.controlStates[ControlCommandIdentifiers.MIC_MODE]?.firstOrNull()?.toInt()
    AndpopGroup {
        if (!state.isHeadphones()) {
            row { shape ->
                AndpopRow(shape, stringResource(R.string.andpop_microphone),
                    value = stringResource(microphoneModeLabel(microphone)), icon = AndpopIcons.Mic,
                    onClick = { onOpenControl(DashboardDeviceControl.Microphone) })
            }
        }
        row { shape ->
            AndpopRow(
                shape, stringResource(R.string.accessibility), icon = AndpopIcons.Accessibility,
                onClick = { onOpenControl(DashboardDeviceControl.Accessibility) },
            )
        }
        if (Capability.STEM_CONFIG in state.capabilities) {
            row { shape ->
                AndpopRow(shape, stringResource(R.string.tool_hold_left), icon = AndpopIcons.Buds,
                    value = stemActionLabel(state.leftAction), onClick = { onOpenControl(DashboardDeviceControl.LeftStem) })
            }
            row { shape ->
                AndpopRow(shape, stringResource(R.string.tool_hold_right), icon = AndpopIcons.Buds,
                    value = stemActionLabel(state.rightAction), onClick = { onOpenControl(DashboardDeviceControl.RightStem) })
            }
        }
        if (state.version3.isNotBlank()) {
            row { shape ->
                AndpopRow(
                    shape, stringResource(R.string.andpop_firmware), value = state.version3, icon = AndpopIcons.Chip,
                    onClick = { onOpenControl(DashboardDeviceControl.Firmware) },
                )
            }
        }
    }
}

@Composable
internal fun DashboardTools(connected: Boolean, modes: Boolean, open: (DashboardDeviceControl) -> Unit) {
    val p = LocalAndpopPalette.current
    val tools = buildList {
        add(Triple(DashboardDeviceControl.Find, R.string.tool_find, AndpopIcons.Bluetooth))
        add(Triple(DashboardDeviceControl.History, R.string.tool_history, AndpopIcons.Battery))
        if (connected && modes) add(Triple(DashboardDeviceControl.Routines, R.string.tool_routines, AndpopIcons.Auto))
    }
    val large = LocalDensity.current.fontScale >= 1.3f
    @Composable fun tool(index: Int, modifier: Modifier) {
        val (target, label, icon) = tools[index]
        Row(modifier.heightIn(min = 50.dp).clickable(role = Role.Button) { open(target) }
            .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
            Icon(icon, null, Modifier.size(18.dp), tint = p.pri)
            Text(stringResource(label), style = AndpopType.label, color = p.on)
        }
    }
    val shape = RoundedCornerShape(16.dp)
    val panel = Modifier.fillMaxWidth().padding(top = 10.dp).clip(shape)
        .background(p.s1.copy(alpha = .72f)).border(1.dp, p.line2, shape)
    if (large) {
        Column(panel) { tools.indices.forEach { tool(it, Modifier.fillMaxWidth()) } }
    } else {
        Row(panel, verticalAlignment = Alignment.CenterVertically) {
            tools.indices.forEach {
                if (it != 0) Box(Modifier.size(1.dp, 18.dp).background(p.line2))
                tool(it, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun stemActionLabel(action: StemAction): String? = when (action) {
    StemAction.CYCLE_NOISE_CONTROL_MODES -> stringResource(R.string.listening_mode)
    StemAction.DIGITAL_ASSISTANT -> stringResource(R.string.digital_assistant)
    else -> null
}
