// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import me.kavishdevar.librepods.data.AirPodsBase
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.*
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.theme.AndpopIcons
import me.kavishdevar.librepods.presentation.theme.AndpopType
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun ListeningTools(
    screen: Screen, store: ListeningStore, model: AirPodsViewModel, state: AirPodsUiState, connected: Boolean,
) {
    key(store) {
        when (screen) {
            Screen.Find -> key(state.isDemoMode, state.caseBattery.deviceAddress, state.actualModel) { FindNearby(model, state) }
            Screen.History -> BatteryHistory(store, state)
            Screen.Routines -> Routines(store, model, state, connected)
            else -> Unit
        }
    }
}

@Composable
private fun FindNearby(model: AirPodsViewModel, state: AirPodsUiState) {
    val p = LocalAndpopPalette.current
    var pulse by rememberSaveable { mutableStateOf(false) }
    var found by rememberSaveable { mutableStateOf(false) }
    val signal by produceState<Int?>(null, model, found) {
        value = null
        while (!found) {
            value = model.nearbySignal()
            delay(1000)
        }
    }
    AndpopDetailPage(stringResource(R.string.tool_nearby), subtitle = state.deviceName) {
        val wave = if (pulse && !found) {
            rememberInfiniteTransition(label = "Pulse").animateFloat(0f, 1f,
                infiniteRepeatable(tween(1700, easing = LinearEasing)), label = "Radius").value
        } else 0f
        val diameter = if (LocalConfiguration.current.screenHeightDp <= 700) 168.dp else 224.dp
        Box(Modifier.fillMaxWidth().height(diameter + 16.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(diameter)) {
                val radius = size.minDimension / 2
                for (i in 1..4) drawCircle(p.pri.copy(alpha = .22f), radius * i / 4, style = Stroke(1.dp.toPx()))
                if (wave > 0f) drawCircle(p.pri.copy(alpha = 1f - wave), radius * wave, style = Stroke(3.dp.toPx()))
            }
            Icon(if (found) AndpopIcons.Check else if (state.isHeadphones()) AndpopIcons.Headphones else AndpopIcons.Buds,
                null, Modifier.size(40.dp), tint = p.pri)
        }
        Text(when {
            found -> stringResource(R.string.tool_found)
            signal == null -> stringResource(R.string.tool_no_signal)
            else -> stringResource(R.string.tool_signal, signal ?: 0)
        }, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = AndpopType.title, color = p.on)
        if (!found) {
            AndpopFootnote(stringResource(if (state.isDemoMode) R.string.tool_demo_signal else R.string.tool_signal_help))
            AndpopTonalButton(stringResource(if (pulse) R.string.tool_stop_pulse else R.string.tool_pulse),
                { pulse = !pulse }, Modifier.padding(top = 16.dp))
        }
        AndpopPrimaryButton(stringResource(if (found) R.string.tool_again else R.string.tool_mark),
            { found = !found; pulse = false }, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun BatteryHistory(store: ListeningStore, state: AirPodsUiState) {
    val parts = if (state.isHeadphones() || store.readings(DeviceArtKind.Headphones).isNotEmpty()) {
        listOf(DeviceArtKind.Headphones to R.string.andpop_headphones)
    } else listOf(DeviceArtKind.Left to R.string.andpop_left, DeviceArtKind.Right to R.string.andpop_right,
        DeviceArtKind.Case to R.string.andpop_case)
    var selection by rememberSaveable(parts.size, store.inspected) {
        mutableIntStateOf(parts.indexOfFirst { it.first == store.inspected }.coerceAtLeast(0))
    }
    val selected = selection.coerceIn(parts.indices)
    var period by rememberSaveable { mutableIntStateOf(0) }
    AndpopDetailPage(stringResource(R.string.tool_battery_history), subtitle = state.deviceName) {
        if (parts.size > 1) {
            AndpopSegmentedRow(parts.map { stringResource(it.second) }, selected,
                { selection = it }, Modifier.padding(top = 16.dp))
        }
        AndpopSegmentedRow(listOf(stringResource(R.string.tool_today), stringResource(R.string.tool_week)),
            period, { period = it }, Modifier.padding(vertical = 12.dp))
        // Roll Today over at local midnight even when no new battery packet arrives.
        val now by produceState(System.currentTimeMillis()) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000L - value % 60_000L)
            }
        }
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = day.minusDays(if (period == 0) 0L else 6L).atStartOfDay(zone).toInstant().toEpochMilli()
        val part = parts[selected]
        val points = store.readings(part.first).filter { it.time >= start }
        key(selected, period) {
            if (points.isEmpty()) InfoBanner(stringResource(R.string.tool_no_history)) else ReadingChart(points, part, state.instance?.model)
        }
        AndpopFootnote(stringResource(if (state.isDemoMode) R.string.tool_demo_history else R.string.tool_history_help))
    }
}

@Composable
private fun ReadingChart(points: List<Reading>, part: Pair<DeviceArtKind, Int>, model: AirPodsBase?) {
    val p = LocalAndpopPalette.current
    var index by remember(points.size) { mutableIntStateOf(points.lastIndex) }
    val date = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm").withZone(ZoneId.systemDefault())
    fun time(r: Reading) = date.format(Instant.ofEpochMilli(r.time))
    @Composable fun value(r: Reading) =
        stringResource(if (r.estimated) R.string.tool_estimate else R.string.andpop_percent_value, r.level)
    val current = points[index]
    val min = points.minBy { it.level }
    val first = points.first().time
    val span = (points.last().time - first).coerceAtLeast(1)
    fun fraction(i: Int) = if (points.size == 1) .5f else (points[i].time - first).toFloat() / span
    AndpopCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DevicePhoto(part.first, model, Modifier.size(48.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(part.second) + " · " + time(current), color = p.on2, style = AndpopType.supporting)
                    Text(value(current), color = p.on, style = AndpopType.pageTitle)
                }
            }
            val height = if (LocalConfiguration.current.screenHeightDp <= 700) 104.dp else 160.dp
            Canvas(Modifier.fillMaxWidth().height(height).padding(8.dp).pointerInput(points) {
                detectTapGestures { tap -> index = points.indices.minBy { kotlin.math.abs(fraction(it) * size.width - tap.x) } }
            }) {
                fun point(i: Int) = Offset(fraction(i) * size.width, size.height * (1f - points[i].level / 100f))
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                for (line in 0..4) {
                    val y = size.height * line / 4
                    drawLine(p.line2, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
                }
                for (i in points.indices) {
                    if (i > 0 && points[i].time - points[i - 1].time <= 30 * 60_000L) {
                        val a = point(i - 1)
                        val b = point(i)
                        drawPath(Path().apply {
                            moveTo(a.x, size.height)
                            lineTo(a.x, a.y)
                            lineTo(b.x, b.y)
                            lineTo(b.x, size.height)
                            close()
                        }, p.pri.copy(alpha = .10f))
                        drawLine(p.pri, a, b, 2.dp.toPx())
                    }
                    drawCircle(p.pri, 2.dp.toPx(), point(i))
                }
                val x = point(index).x
                drawLine(p.pri.copy(alpha = .6f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawCircle(p.on, 6.dp.toPx(), point(index))
                drawCircle(p.pc, 4.dp.toPx(), point(index))
            }
            if (points.size > 1) {
                val label = stringResource(R.string.tool_inspect)
                val reading = time(current) + ", " + value(current)
                AndpopSlider(index.toFloat(), { index = it.roundToInt() }, Modifier.semantics {
                    contentDescription = label
                    stateDescription = reading
                },
                    valueRange = 0f..points.lastIndex.toFloat(), steps = points.size - 2)
            }
        }
    }
    AndpopGroup(Modifier.padding(top = 10.dp)) {
        row { shape -> AndpopRow(shape, stringResource(R.string.tool_lowest), supporting = time(min), value = value(min), icon = AndpopIcons.Battery) }
    }
}

private fun dayLabel(index: Int, style: TextStyle = TextStyle.SHORT) =
    DayOfWeek.of(index + 1).getDisplayName(style, Locale.getDefault())

private fun clock(minute: Int) = LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
private fun Routines(store: ListeningStore, model: AirPodsViewModel, state: AirPodsUiState, connected: Boolean) {
    val profiles = ListeningProfile.entries.filter { it.supported(state) }
    val rules = store.routines
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var conflict by remember { mutableStateOf(false) }
    val edit = editing
    val close = { editing = null; preview = false; conflict = false }
    BackHandler(edit != null || preview, onBack = close)
    if (!connected || profiles.isEmpty()) {
        AndpopDetailPage(stringResource(R.string.tool_routines)) { InfoBanner(stringResource(R.string.tool_connect)) }
        return
    }
    if (edit != null || preview) {
        RoutineForm(rules, edit, profiles, close, store::save) { it.applyTo(model) }
        return
    }
    AndpopDetailPage(stringResource(R.string.tool_routines), subtitle = state.deviceName) {
        val current = profiles.firstOrNull { it.matches(state) }
        AndpopGroup(Modifier.padding(top = 12.dp)) {
            row { shape -> AndpopRow(shape, stringResource(R.string.tool_current),
                value = stringResource(current?.title ?: R.string.custom), icon = AndpopIcons.Equalizer) }
        }
        AndpopFootnote(stringResource(R.string.tool_schedule_help))
        AndpopPrimaryButton(stringResource(R.string.tool_add), { editing = -1 },
            Modifier.padding(top = 16.dp), icon = AndpopIcons.Plus)
        if (conflict) InfoBanner(stringResource(R.string.tool_conflict))
        rules.forEachIndexed { i, rule ->
            val days = (0..6).filter { rule.days and (1 shl it) != 0 }.joinToString { dayLabel(it) }
            AndpopGroup(Modifier.padding(top = 12.dp)) {
                row { shape ->
                    AndpopRow(shape, rule.name, supporting = clock(rule.minute) + " · " + days,
                        icon = AndpopIcons.Edit, onClick = { editing = i })
                }
                row { shape ->
                    AndpopSwitchRow(shape, stringResource(R.string.tool_enabled), rule.enabled, { enabled ->
                        val changed = rule.copy(enabled = enabled)
                        conflict = rules.indices.any { it != i && rules[it].overlaps(changed) }
                        if (!conflict) store.save(rules.toMutableList().apply { set(i, changed) })
                    })
                }
                row { shape ->
                    AndpopRow(shape, stringResource(R.string.tool_run), icon = AndpopIcons.Play,
                        value = stringResource(rule.profile.title), enabled = rule.profile in profiles,
                        onClick = { rule.profile.applyTo(model) })
                }
            }
        }
        AndpopTonalButton(stringResource(R.string.tool_test), { preview = true }, Modifier.padding(top = 12.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineForm(
    rules: List<Routine>, edit: Int?, profiles: List<ListeningProfile>, close: () -> Unit,
    save: (List<Routine>) -> Unit, run: (ListeningProfile) -> Boolean,
) {
    val preview = edit == null
    val old = rules.getOrNull(edit ?: -1)
    val context = LocalContext.current
    val p = LocalAndpopPalette.current
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var minute by rememberSaveable { mutableIntStateOf(old?.minute ?: 540) }
    var enabled by rememberSaveable { mutableStateOf(old?.enabled ?: true) }
    var days by rememberSaveable { mutableIntStateOf(old?.days ?: if (preview) 1 else 31) }
    var profile by rememberSaveable { mutableStateOf(old?.profile ?: ListeningProfile.Focus) }
    var deleting by remember { mutableStateOf(false) }
    val draft = Routine(name.trim(), minute, days, profile, enabled)
    val conflict = rules.indices.any { it != edit && rules[it].overlaps(draft) }
    val title = when {
        preview -> R.string.tool_test
        old != null -> R.string.tool_edit
        else -> R.string.tool_add
    }
    AndpopDetailPage(stringResource(title), modifier = Modifier.imePadding()) {
        if (!preview) {
            val focus = LocalFocusManager.current
            AndpopTextField(
                name, { name = it.take(32) }, stringResource(R.string.name), Modifier.padding(top = 12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            )
        }
        AndpopGroup(Modifier.padding(top = 12.dp)) {
            if (!preview) row { shape ->
                AndpopSwitchRow(shape, stringResource(R.string.tool_enabled), enabled, { enabled = it })
            }
            row { shape ->
                AndpopRow(shape, stringResource(R.string.tool_time), value = clock(minute), icon = AndpopIcons.Clock,
                    onClick = {
                        TimePickerDialog(context, { _, h, m -> minute = h * 60 + m },
                            minute / 60, minute % 60, DateFormat.is24HourFormat(context)).show()
                    })
            }
        }
        AndpopSectionHeader(stringResource(if (preview) R.string.tool_day else R.string.tool_repeat))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0..6) {
                val mask = 1 shl i
                val selected = days and mask != 0
                val label = dayLabel(i, TextStyle.FULL)
                Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (selected) p.pc else p.s1)
                    .toggleable(selected, role = if (preview) Role.RadioButton else Role.Checkbox) {
                        days = if (preview) mask else days xor mask
                    }.semantics { contentDescription = label }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text(dayLabel(i), style = AndpopType.label, color = if (selected) p.onPc else p.on2)
                }
            }
        }
        if (preview) {
            val match = rules.firstOrNull { it.matches(Integer.numberOfTrailingZeros(days), minute) }
            AndpopFootnote(match?.let { it.name + " · " + stringResource(it.profile.title) }
                ?: stringResource(R.string.tool_none))
            if (match != null && match.profile in profiles) {
                AndpopPrimaryButton(stringResource(R.string.tool_run), { if (run(match.profile)) close() })
            }
        } else {
            AndpopSectionHeader(stringResource(R.string.tool_profiles))
            AndpopGroup {
                profiles.forEach { item ->
                    row { shape -> AndpopRadioRow(shape, stringResource(item.title), profile == item, { profile = item }) }
                }
            }
            if (conflict) InfoBanner(stringResource(R.string.tool_conflict))
            AndpopPrimaryButton(stringResource(R.string.andpop_save), {
                val updated = rules.toMutableList()
                if (old == null) updated.add(draft) else updated[requireNotNull(edit)] = draft
                save(updated)
                close()
            }, Modifier.padding(top = 16.dp), enabled = !conflict && days != 0 && draft.name.isNotBlank() && profile in profiles)
            if (old != null) AndpopTextButton(stringResource(R.string.tool_delete), { deleting = true })
        }
        AndpopTextButton(stringResource(android.R.string.cancel), close)
        if (deleting) AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.tool_delete_question, old?.name.orEmpty())) },
            confirmButton = { TextButton(onClick = { save(rules.filterIndexed { i, _ -> i != edit }); close() }) {
                Text(stringResource(R.string.tool_delete))
            } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
