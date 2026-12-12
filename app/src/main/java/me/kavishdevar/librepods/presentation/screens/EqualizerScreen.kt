/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.presentation.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.AndpopCard
import me.kavishdevar.librepods.presentation.components.AndpopDetailPage
import me.kavishdevar.librepods.presentation.components.AndpopFootnote
import me.kavishdevar.librepods.presentation.components.AndpopGroup
import me.kavishdevar.librepods.presentation.components.AndpopSegmentedRow
import me.kavishdevar.librepods.presentation.components.AndpopSliderRow
import me.kavishdevar.librepods.presentation.components.AndpopTextButton
import me.kavishdevar.librepods.presentation.theme.AndpopType
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import kotlin.math.roundToInt

/** The sliders show six steps either side of flat; the AirPods store 0–100 with 50 as flat. */
internal const val EQ_STEPS = 6

internal fun eqStepFromValue(value: Int): Int = ((value.coerceIn(0, 100) - 50) * EQ_STEPS / 50f).roundToInt()

internal fun eqValueFromStep(step: Int): Int = (50 + step.coerceIn(-EQ_STEPS, EQ_STEPS) * 50f / EQ_STEPS).roundToInt()

@Composable
fun EqualizerRoute(viewModel: AirPodsViewModel) {
    val state by viewModel.uiState.collectAsState()
    EqualizerScreen(
        state = state,
        setCustomEqEnabled = viewModel::setCustomEqEnabled,
        setCustomEq = { low, mid, high ->
            viewModel.updateEqualizer(viewModel.uiState.value.customEq.copy(low = low, mid = mid, high = high))
        },
    )
}

@Composable
fun EqualizerScreen(
    state: AirPodsUiState,
    setCustomEqEnabled: (Boolean) -> Unit,
    setCustomEq: (Int, Int, Int) -> Boolean,
) {
    val eq = state.customEq
    val custom = eq.isEnabled()
    var low by remember(eq.low) { mutableIntStateOf(eqStepFromValue(eq.low)) }
    var mid by remember(eq.mid) { mutableIntStateOf(eqStepFromValue(eq.mid)) }
    var high by remember(eq.high) { mutableIntStateOf(eqStepFromValue(eq.high)) }

    fun send() {
        if (!setCustomEq(eqValueFromStep(low), eqValueFromStep(mid), eqValueFromStep(high))) {
            // A rejected write leaves the model unchanged, so remember(eq) alone cannot reset the preview.
            low = eqStepFromValue(eq.low)
            mid = eqStepFromValue(eq.mid)
            high = eqStepFromValue(eq.high)
        }
    }

    AndpopDetailPage(title = stringResource(R.string.equalizer)) {
        Spacer(Modifier.height(16.dp))
        AndpopSegmentedRow(
            options = listOf(stringResource(R.string.recommended), stringResource(R.string.custom)),
            selectedIndex = if (custom) 1 else 0,
            onSelect = { setCustomEqEnabled(it == 1) },
        )
        EqCurve(if (custom) low else 0, if (custom) mid else 0, if (custom) high else 0, Modifier.padding(top = 12.dp).alpha(if (custom) 1f else 0.55f))
        if (custom) {
            val bands = listOf(
                Triple(R.string.andpop_eq_low, low) { v: Int -> low = v },
                Triple(R.string.andpop_eq_mid, mid) { v: Int -> mid = v },
                Triple(R.string.andpop_eq_high, high) { v: Int -> high = v },
            )
            AndpopGroup(Modifier.padding(top = 12.dp)) {
                bands.forEach { (label, step, update) ->
                    row { shape ->
                        AndpopCard(shape = shape) {
                            AndpopSliderRow(
                                title = stringResource(label),
                                valueText = stringResource(R.string.andpop_eq_step, step),
                                value = step.toFloat(),
                                onValueChange = { update(it.roundToInt()) },
                                onValueChangeFinished = ::send,
                                valueRange = -EQ_STEPS.toFloat()..EQ_STEPS.toFloat(),
                                steps = EQ_STEPS * 2 - 1,
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                AndpopTextButton(
                    stringResource(R.string.reset),
                    onClick = {
                        low = 0; mid = 0; high = 0
                        send()
                    },
                    enabled = low != 0 || mid != 0 || high != 0,
                )
            }
        } else {
            AndpopFootnote(stringResource(R.string.andpop_eq_recommended_note), Modifier.padding(top = 4.dp))
        }
    }
}

/** Smooth curve through the three bands, as in the prototype. Decorative; the sliders carry the values. */
@Composable
internal fun EqCurve(low: Int, mid: Int, high: Int, modifier: Modifier = Modifier) {
    val palette = LocalAndpopPalette.current
    AndpopCard(modifier) {
        Canvas(Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 12.dp, vertical = 10.dp).clearAndSetSemantics {}) {
            val w = size.width
            val h = size.height
            fun y(step: Int) = h / 2 - step * (h / 2 - 8.dp.toPx()) / EQ_STEPS
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()))
            drawLine(palette.line2, Offset(0f, h / 2), Offset(w, h / 2), 1.dp.toPx(), pathEffect = dash)
            val edge = 9.dp.toPx()
            fun sample(fraction: Float): Offset {
                val a = if (fraction <= .5f) low else mid
                val b = if (fraction <= .5f) mid else high
                val t = if (fraction <= .5f) fraction * 2 else fraction * 2 - 1
                val smooth = t * t * (3 - 2 * t)
                return Offset(edge + (w - 2 * edge) * fraction, y(a) + (y(b) - y(a)) * smooth)
            }
            val curve = Path().apply {
                moveTo(0f, y(low))
                for (i in 0..80) {
                    val at = sample(i / 80f)
                    lineTo(at.x, at.y)
                    if (i % 2 == 0) {
                        val alpha = .12f + .24f * kotlin.math.sin(i * .335f).let { it * it }
                        drawLine(palette.pri.copy(alpha = alpha), at.copy(y = at.y + 5.dp.toPx()),
                            Offset(at.x, h), 2.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                lineTo(w, y(high))
            }
            drawPath(curve, palette.pri, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            for (point in listOf(0f, .5f, 1f)) {
                drawCircle(palette.pri, 6.dp.toPx(), sample(point))
                drawCircle(palette.s1, 3.5.dp.toPx(), sample(point))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(R.string.andpop_eq_low, R.string.andpop_eq_mid, R.string.andpop_eq_high).forEach {
                Text(stringResource(it).uppercase(), color = palette.on3, style = AndpopType.tiny)
            }
        }
    }
}
