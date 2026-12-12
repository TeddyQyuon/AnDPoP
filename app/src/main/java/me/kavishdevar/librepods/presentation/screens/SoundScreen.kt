// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import me.kavishdevar.librepods.presentation.theme.AndpopType
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers as Command
import me.kavishdevar.librepods.data.BatteryComponent
import me.kavishdevar.librepods.data.Capability
import me.kavishdevar.librepods.data.CustomEq
import me.kavishdevar.librepods.data.NoiseControlMode
import me.kavishdevar.librepods.presentation.components.*
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.theme.AndpopIcons
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel

internal fun AirPodsUiState.isHeadphones() = modelName.startsWith("AirPods Max") ||
    battery.any { it.component == BatteryComponent.HEADPHONES }

internal fun AirPodsUiState.conversationEnabled() =
    controlStates[Command.CONVERSATION_DETECT_CONFIG]?.firstOrNull()?.toInt() == 1

private fun AirPodsUiState.hasConversation() = isPremium && Capability.CONVERSATION_AWARENESS in capabilities

internal enum class ListeningProfile(
    val title: Int, val description: Int, val mode: NoiseControlMode, val conversation: Boolean,
    val low: Int, val mid: Int, val high: Int,
) {
    Balanced(R.string.tool_balanced, R.string.tool_everyday, NoiseControlMode.NOISE_CANCELLATION, true, 0, 0, 0),
    Focus(R.string.tool_focus, R.string.tool_reduce, NoiseControlMode.NOISE_CANCELLATION, false, 3, -1, 2),
    Commute(R.string.tool_commute, R.string.tool_street, NoiseControlMode.ADAPTIVE, true, 3, 1, 2),
    Voices(R.string.tool_voices, R.string.tool_speech, NoiseControlMode.TRANSPARENCY, true, -2, 3, 1);

    fun supported(state: AirPodsUiState) = Capability.LISTENING_MODE in state.capabilities &&
        (mode != NoiseControlMode.ADAPTIVE || Capability.ADAPTIVE_AUDIO in state.capabilities)

    fun matches(state: AirPodsUiState): Boolean {
        val eq = state.customEq
        return supported(state) && state.controlStates[Command.LISTENING_MODE]?.firstOrNull()?.toInt() == mode.ordinal + 1 &&
            (!state.hasConversation() || state.conversationEnabled() == conversation) &&
            (if (!eq.isEnabled()) this == Balanced else
                eqStepFromValue(eq.low) == low && eqStepFromValue(eq.mid) == mid && eqStepFromValue(eq.high) == high)
    }

    fun applyTo(model: AirPodsViewModel): Boolean {
        val state = model.uiState.value
        if (!state.isLocallyConnected || (!model.isReady && !state.isDemoMode) || !supported(state)) return false
        if (!model.writeControl(Command.LISTENING_MODE, byteArrayOf((mode.ordinal + 1).toByte()))) return false
        if (state.hasConversation() &&
            !model.writeControl(Command.CONVERSATION_DETECT_CONFIG, if (conversation) byteArrayOf(1) else byteArrayOf(2))
        ) return false
        return model.updateEqualizer(CustomEq(if (this == Balanced) 1 else 2,
            eqValueFromStep(low), eqValueFromStep(mid), eqValueFromStep(high)))
    }
}

@Composable
internal fun SoundScreen(
    model: AirPodsViewModel,
    state: AirPodsUiState,
    navigate: (Screen) -> Unit,
    scrollState: androidx.compose.foundation.ScrollState = androidx.compose.foundation.rememberScrollState(),
) {
    val eq = state.customEq
    val profiles = ListeningProfile.entries.filter { it.supported(state) }
    val openEq = { navigate(Screen.Equalizer) }
    AndpopDetailPage(stringResource(R.string.andpop_sound), subtitle = state.deviceName, scrollState = scrollState) {
        val p = LocalAndpopPalette.current
        fun step(value: Int) = if (eq.isEnabled()) eqStepFromValue(value) else 0
        val summary = stringResource(R.string.tool_eq_summary, step(eq.low), step(eq.mid), step(eq.high))
        AndpopCard(Modifier.padding(top = 12.dp).clickable(role = Role.Button, onClick = openEq)
            .semantics { stateDescription = summary }) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.equalizer), Modifier.weight(1f), color = p.on, style = AndpopType.titleSmall)
                Icon(AndpopIcons.ChevronRight, null, Modifier.size(20.dp), tint = p.on2)
            }
            EqCurve(step(eq.low), step(eq.mid), step(eq.high))
        }
        if (profiles.isNotEmpty()) {
            val large = LocalDensity.current.fontScale >= 1.3f
            AndpopSectionHeader(stringResource(R.string.tool_profiles)) {
                if (!large) AndpopTextButton(stringResource(R.string.tool_routines), { navigate(Screen.Routines) })
            }
            if (large) AndpopTonalButton(stringResource(R.string.tool_routines), { navigate(Screen.Routines) })
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { profile ->
                    val selected = profile.matches(state)
                    val icon = when (profile) {
                        ListeningProfile.Balanced -> AndpopIcons.ModeNoiseCancellation
                        ListeningProfile.Focus -> AndpopIcons.Moon
                        ListeningProfile.Commute -> AndpopIcons.ModeAdaptive
                        ListeningProfile.Voices -> AndpopIcons.Chat
                    }
                    val shape = RoundedCornerShape(24.dp)
                    AndpopCard(Modifier.clip(shape).border(1.dp, if (selected) p.pri else p.line2, shape)
                        .selectable(selected, role = Role.RadioButton) { profile.applyTo(model) },
                        shape = shape, color = if (selected) p.pc else p.s1.copy(alpha = .80f)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (!large) Icon(icon, null, Modifier.size(23.dp), tint = if (selected) p.onPc else p.pri)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(profile.title), color = if (selected) p.onPc else p.on, style = AndpopType.titleSmall)
                                Text(stringResource(profile.description), color = if (selected) p.onPc else p.on2, style = AndpopType.supporting)
                            }
                            if (selected) Icon(AndpopIcons.Check, null, tint = p.onPc)
                        }
                    }
                }
            }
            AndpopFootnote(stringResource(R.string.tool_replace))
            DashboardListeningModes(state) { model.setControlCommandInt(Command.LISTENING_MODE, it.ordinal + 1) }
        }
        if (state.hasConversation() || Capability.ADAPTIVE_VOLUME in state.capabilities ||
            Capability.ADAPTIVE_AUDIO in state.capabilities) {
            AndpopSectionHeader(stringResource(R.string.tool_personalize))
            AndpopGroup {
                if (state.hasConversation()) row { shape ->
                    AndpopSwitchRow(shape, stringResource(R.string.conversation_awareness), state.conversationEnabled(),
                        { model.setControlCommandBoolean(Command.CONVERSATION_DETECT_CONFIG, it) }, icon = AndpopIcons.Chat)
                }
                if (Capability.ADAPTIVE_VOLUME in state.capabilities) row { shape ->
                    AndpopSwitchRow(shape, stringResource(R.string.personalized_volume),
                        state.controlStates[Command.ADAPTIVE_VOLUME_CONFIG]?.firstOrNull()?.toInt() == 1,
                        { model.setControlCommandBoolean(Command.ADAPTIVE_VOLUME_CONFIG, it) }, icon = AndpopIcons.SpeakerHigh)
                }
                if (Capability.ADAPTIVE_AUDIO in state.capabilities) row { shape ->
                    AndpopRow(shape, stringResource(R.string.adaptive_audio), icon = AndpopIcons.ModeAdaptive,
                        onClick = { navigate(Screen.AdaptiveStrength) })
                }
            }
        }
    }
}
