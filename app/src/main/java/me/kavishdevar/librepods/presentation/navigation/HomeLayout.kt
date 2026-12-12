// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import me.kavishdevar.librepods.presentation.theme.LocalWallpaperRatio
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.screens.DashboardDeviceControl
import me.kavishdevar.librepods.presentation.theme.AndpopIcons
import me.kavishdevar.librepods.presentation.theme.AndpopType
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette

internal fun DashboardDeviceControl.destination(): Screen = when (this) {
    DashboardDeviceControl.Devices -> Screen.Devices
    DashboardDeviceControl.Rename -> Screen.Rename
    DashboardDeviceControl.Microphone -> Screen.MicrophoneSettings
    DashboardDeviceControl.LeftStem -> Screen.LongPress("Left")
    DashboardDeviceControl.RightStem -> Screen.LongPress("Right")
    DashboardDeviceControl.Accessibility -> Screen.Accessibility
    DashboardDeviceControl.Firmware -> Screen.VersionInfo
    DashboardDeviceControl.Advanced -> Screen.AirPodsSettings
    DashboardDeviceControl.Find -> Screen.Find
    DashboardDeviceControl.History -> Screen.History
    DashboardDeviceControl.Routines -> Screen.Routines
}

internal val homeTabs = listOf(Screen.Dashboard, Screen.Sound, Screen.AppSettings)

@Composable
internal fun HomeLayout(stack: SnapshotStateList<Screen>, connected: Boolean, content: @Composable () -> Unit) {
    val current = stack.last()
    val p = LocalAndpopPalette.current
    // Reserve the system bars once for all three tabs. Detail pages use StyledScaffold.
    val tabInsets = if (current in homeTabs) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier
    Column(Modifier.fillMaxSize().background(p.bg).then(tabInsets), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Settings is capped at 560 dp. Preview the Device viewport, including the dock.
            val full = LocalConfiguration.current.screenWidthDp.coerceAtMost(1200).dp
            val width = if (maxWidth == 560.dp && full > maxWidth) full else maxWidth
            val ratio = if (maxHeight > 0.dp) width / maxHeight else null
            CompositionLocalProvider(LocalWallpaperRatio provides ratio) { content() }
        }
        if (current in homeTabs) {
            val tabs = buildList {
                add(Triple(Screen.Dashboard, R.string.tool_device, AndpopIcons.Buds))
                if (connected) add(Triple(Screen.Sound, R.string.andpop_sound, AndpopIcons.ModeAdaptive))
                add(Triple(Screen.AppSettings, R.string.settings, AndpopIcons.Settings))
            }
            val shape = RoundedCornerShape(40.dp)
            Row(
                Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .padding(horizontal = 15.dp, vertical = 5.dp)
                    .clip(shape).background(p.s1).border(1.dp, p.line2, shape).padding(5.dp).selectableGroup(),
            ) {
                tabs.forEach { (target, label, icon) ->
                    val active = current == target
                    val tint = animateColorAsState(if (active) p.onPc else p.on2, label = "Tab ink").value
                    val fill = animateColorAsState(if (active) p.pc else p.s1, label = "Tab fill").value
                    Column(
                        Modifier.weight(1f).heightIn(min = 54.dp).clip(shape)
                            .background(fill)
                            .selectable(active, role = Role.Tab) {
                                if (current != target && stack.last() == current) {
                                    if (current != Screen.Dashboard && stack.size > 1) stack.removeAt(stack.lastIndex)
                                    if (stack.last() != target) stack.add(target)
                                }
                            }.padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icon, if (LocalDensity.current.fontScale >= 1.6f) stringResource(label) else null,
                            Modifier.size(22.dp), tint = tint)
                        if (LocalDensity.current.fontScale < 1.6f) {
                            Text(stringResource(label), color = tint, style = AndpopType.caption, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
