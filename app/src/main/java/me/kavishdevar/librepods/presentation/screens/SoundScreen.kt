// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import androidx.compose.foundation.clickable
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
        model.setControlCommandInt(Command.LISTENING_MODE, mode.ordinal + 1)
        if (state.hasConversation()) model.setControlCommandBoolean(Command.CONVERSATION_DETECT_CONFIG, conversation)
        model.updateEqualizer(CustomEq(if (this == Balanced) 1 else 2,
            eqValueFromStep(low), eqValueFromStep(mid), eqValueFromStep(high)))
        return true
    }
}

@Composable
internal fun SoundScreen(model: AirPodsViewModel, state: AirPodsUiState, navigate: (Screen) -> Unit) {
    val eq = state.customEq
    val profiles = ListeningProfile.entries.filter { it.supported(state) }
    val openEq = { navigate(Screen.Equalizer) }
    AndpopDetailPage(stringResource(R.string.andpop_sound), subtitle = state.deviceName) {
        AndpopGroup(Modifier.padding(top = 12.dp)) {
            row { shape ->
                AndpopRow(shape, stringResource(R.string.equalizer), icon = AndpopIcons.Equalizer,
                    value = stringResource(if (eq.isEnabled()) R.string.custom else R.string.recommended), onClick = openEq)
            }
        }
        fun step(value: Int) = if (eq.isEnabled()) eqStepFromValue(value) else 0
        EqCurve(step(eq.low), step(eq.mid), step(eq.high), Modifier.padding(top = 4.dp)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.equalizer), onClick = openEq))
        if (profiles.isNotEmpty()) {
            AndpopSectionHeader(stringResource(R.string.tool_profiles))
            AndpopFootnote(stringResource(R.string.tool_replace))
            AndpopGroup(Modifier.padding(top = 12.dp)) {
                profiles.forEach { profile ->
                    row { shape ->
                        AndpopRadioRow(shape, stringResource(profile.title), profile.matches(state),
                            onClick = { profile.applyTo(model) }, supporting = stringResource(profile.description),
                            icon = when (profile) {
                                ListeningProfile.Balanced -> AndpopIcons.ModeNoiseCancellation
                                ListeningProfile.Focus -> AndpopIcons.Moon
                                ListeningProfile.Commute -> AndpopIcons.ModeAdaptive
                                ListeningProfile.Voices -> AndpopIcons.Chat
                            })
                    }
                }
                row { shape ->
                    AndpopRow(shape, stringResource(R.string.tool_routines), icon = AndpopIcons.Auto,
                        onClick = { navigate(Screen.Routines) })
                }
            }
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
