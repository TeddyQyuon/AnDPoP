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

@file:OptIn(ExperimentalEncodingApi::class)

package me.kavishdevar.librepods

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import me.kavishdevar.librepods.data.ControlCommandRepository
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.data.AirPodsNotifications
import me.kavishdevar.librepods.data.Capability
import me.kavishdevar.librepods.data.ListeningModeCycle
import me.kavishdevar.librepods.data.NoiseControlMode
import me.kavishdevar.librepods.presentation.components.ControlCenterNoiseControlSegmentedButton
import me.kavishdevar.librepods.presentation.components.IconAreaSize
import me.kavishdevar.librepods.presentation.components.VerticalVolumeSlider
import me.kavishdevar.librepods.presentation.theme.AndpopIcons
import me.kavishdevar.librepods.presentation.theme.LocalAndpopPalette
import me.kavishdevar.librepods.presentation.theme.SavedAndpopTheme
import me.kavishdevar.librepods.services.AirPodsService
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

class QuickSettingsDialogActivity : ComponentActivity() {

    private var airPodsService by mutableStateOf<AirPodsService?>(null)
    private var isBound by mutableStateOf(false)
    private var isNoiseControlExpandedState by mutableStateOf(false)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            val binder = service as AirPodsService.LocalBinder
            airPodsService = binder.getService()
            isBound = true
        }

        override fun onServiceDisconnected(arg0: ComponentName) {
            isBound = false
            airPodsService = null
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.addFlags(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.setGravity(Gravity.BOTTOM)

        Intent(this, AirPodsService::class.java).also { intent ->
            bindService(intent, connection, BIND_AUTO_CREATE)
        }

        setContent {
            SavedAndpopTheme {
                DraggableDismissBox(
                    onDismiss = { finish() },
                    onlyCollapseWhenClicked = {
                        if (isNoiseControlExpandedState) {
                            isNoiseControlExpandedState = false
                            true
                        } else {
                            false
                        }
                    },
                ) {
                    if (isBound && airPodsService != null) {
                        NewControlCenterDialogContent(
                            service = airPodsService,
                            isNoiseControlExpanded = isNoiseControlExpandedState,
                            onNoiseControlExpandedChange = { isNoiseControlExpandedState = it },
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.andpop_loading),
                                color = LocalAndpopPalette.current.on,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
    }
}

@Composable
fun DraggableDismissBox(
    onDismiss: () -> Unit,
    onlyCollapseWhenClicked: () -> Boolean,
    content: @Composable () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val dismissThreshold = 400f

    val animatedOffset = remember { Animatable(0f) }
    val animatedScale = remember { Animatable(1f) }
    val animatedAlpha = remember { Animatable(1f) }

    val backgroundAlpha by animateFloatAsState(
        targetValue = if (isDragging) {
            val dragProgress = (abs(dragOffset) / 800f).coerceIn(0f, 0.8f)
            1f - dragProgress
        } else {
            1f
        },
        label = "BackgroundFade",
    )

    androidx.compose.runtime.LaunchedEffect(isDragging) {
        if (!isDragging && abs(dragOffset) < dismissThreshold) {
            val springSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessHigh,
                visibilityThreshold = 0.1f,
            )
            launch { animatedOffset.animateTo(0f, springSpec) }
            launch { animatedScale.animateTo(1f, springSpec) }
            launch { animatedAlpha.animateTo(1f, tween(100)) }
            dragOffset = 0f
        }
    }

    androidx.compose.runtime.LaunchedEffect(dragOffset, isDragging) {
        if (isDragging) {
            val dragProgress = (abs(dragOffset) / 1000f).coerceIn(0f, 0.5f)
            animatedOffset.snapTo(dragOffset)
            animatedScale.snapTo(1f - dragProgress * 0.3f)
            animatedAlpha.snapTo(1f - dragProgress * 0.7f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f * backgroundAlpha))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = {
                        isDragging = false
                        if (abs(dragOffset) > dismissThreshold) {
                            coroutineScope.launch {
                                val direction = if (dragOffset > 0) 1f else -1f
                                launch {
                                    animatedOffset.animateTo(
                                        direction * 1500f,
                                        tween(350, easing = FastOutSlowInEasing),
                                    )
                                }
                                launch { animatedScale.animateTo(0.7f, tween(350)) }
                                launch { animatedAlpha.animateTo(0f, tween(250)) }
                                delay(350)
                                onDismiss()
                            }
                        }
                    },
                    onDragCancel = { isDragging = false },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        dragOffset += dragAmount
                    },
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!onlyCollapseWhenClicked()) {
                    onDismiss()
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer(
                    translationY = animatedOffset.value,
                    scaleX = animatedScale.value,
                    scaleY = animatedScale.value,
                    alpha = animatedAlpha.value,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            content()
        }
    }
}

@SuppressLint("UnspecifiedRegisterReceiverFlag")
@Composable
fun NewControlCenterDialogContent(
    service: AirPodsService?,
    isNoiseControlExpanded: Boolean,
    onNoiseControlExpandedChange: (Boolean) -> Unit,
) {
    val palette = LocalAndpopPalette.current
    val context = LocalContext.current
    val sharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var currentAncMode by remember { mutableStateOf(NoiseControlMode.TRANSPARENCY) }
    var isConvAwarenessEnabled by remember { mutableStateOf(false) }

    val awareness = AACPManager.Companion.ControlCommandIdentifiers.CONVERSATION_DETECT_CONFIG
    var modes by remember(service) { mutableStateOf(service?.listeningModes().orEmpty()) }
    val availableModes = modes.mapNotNull { NoiseControlMode.entries.getOrNull(it - 1) }
    val supportsConversation = Capability.CONVERSATION_AWARENESS in service?.airpodsInstance?.model?.capabilities.orEmpty()

    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    var currentVolumeInt by remember { mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    val animatedVolumeFraction by animateFloatAsState(
        targetValue = currentVolumeInt.toFloat() / maxVolume.coerceAtLeast(1).toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "VolumeAnimation",
    )

    DisposableEffect(service, availableModes) {
        val repo = service?.let { ControlCommandRepository(it.aacpManager) }
        val observer = repo?.observe(awareness) { data ->
            isConvAwarenessEnabled = data.firstOrNull()?.toInt() == 1
        }
        val ancReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                modes = if (intent.action == AirPodsNotifications.AIRPODS_DISCONNECTED) emptyList()
                    else service?.listeningModes().orEmpty()
                if (intent.action == AirPodsNotifications.ANC_DATA && service != null) {
                    val newModeOrdinal = intent.getIntExtra("data", ListeningModeCycle.TRANSPARENCY) - 1
                    val newMode = NoiseControlMode.entries.getOrElse(newModeOrdinal) { NoiseControlMode.TRANSPARENCY }
                    currentAncMode = if (newMode in availableModes) newMode else NoiseControlMode.TRANSPARENCY
                }
            }
        }
        val filter = IntentFilter(AirPodsNotifications.ANC_DATA).apply {
            addAction(AirPodsNotifications.AIRPODS_DISCONNECTED)
            addAction(AirPodsNotifications.AIRPODS_INFORMATION_UPDATED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(ancReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(ancReceiver, filter)
        }

        service?.let {
            val initialModeOrdinal = it.getANC().minus(1)
            val initialMode = NoiseControlMode.entries.getOrElse(initialModeOrdinal) { NoiseControlMode.TRANSPARENCY }
            currentAncMode = if (initialMode in availableModes) initialMode else NoiseControlMode.TRANSPARENCY
            isConvAwarenessEnabled = repo?.getValue(awareness)?.firstOrNull()?.toInt() == 1
        }

        onDispose {
            if (observer != null) repo?.remove(awareness, observer)
            context.unregisterReceiver(ancReceiver)
        }
    }

    DisposableEffect(Unit) {
        val volumeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == "android.media.VOLUME_CHANGED_ACTION") {
                    val newVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    if (newVolume != currentVolumeInt) {
                        currentVolumeInt = newVolume
                    }
                }
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(volumeReceiver, filter)
        }
        onDispose {
            context.unregisterReceiver(volumeReceiver)
        }
    }

    val fallbackName = stringResource(R.string.andpop_airpods_fallback)
    val deviceName = remember(fallbackName) {
        sharedPreferences.getString("name", fallbackName)?.takeIf { it.isNotBlank() } ?: fallbackName
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .padding(horizontal = 24.dp)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (service != null && availableModes.isNotEmpty()) {
            Spacer(modifier = Modifier.weight(1f))

            Column(
                modifier = Modifier
                    .weight(2f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_stat_andpop),
                    contentDescription = null,
                    tint = palette.on.copy(alpha = 0.85f),
                    modifier = Modifier.size(44.dp),
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = deviceName,
                    color = palette.on,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )

                Spacer(modifier = Modifier.height(28.dp))

                VerticalVolumeSlider(
                    displayFraction = animatedVolumeFraction,
                    maxVolume = maxVolume,
                    onVolumeChange = { newVolume ->
                        currentVolumeInt = newVolume
                        try {
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVolume, 0)
                        } catch (e: Exception) {
                            Log.e("QSActivity", "Failed to set volume", e)
                        }
                    },
                    initialFraction = animatedVolumeFraction,
                    onDragStateChange = {},
                    baseSliderHeight = 360.dp,
                    baseSliderWidth = 145.dp,
                    baseCornerRadius = 48.dp,
                    maxStretchFactor = 1.15f,
                    minCompressionFactor = 0.875f,
                    stretchSensitivity = 0.3f,
                    compressionSensitivity = 0.3f,
                    cornerRadiusChangeFactor = -0.5f,
                    directionalStretchRatio = 0.75f,
                    modifier = Modifier
                        .width(145.dp)
                        .padding(vertical = 8.dp),
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 72.dp)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(
                    targetState = isNoiseControlExpanded,
                    animationSpec = tween(durationMillis = 300),
                    label = "NoiseControlCrossfade",
                ) { expanded ->
                    if (expanded) {
                        ControlCenterNoiseControlSegmentedButton(
                            availableModes = availableModes,
                            selectedMode = currentAncMode,
                            onModeSelected = { newMode ->
                                if (service.selectListeningMode(newMode.ordinal + 1)) currentAncMode = newMode
                            },
                            modifier = Modifier.fillMaxWidth(0.88f),
                        )
                    } else {
                        val modeId = currentAncMode.ordinal + 1
                        val modeLabel = stringResource(ListeningModeCycle.label(modeId))
                        val convLabel = stringResource(R.string.conversation_awareness)
                        Row(
                            modifier = Modifier.fillMaxWidth(0.85f),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(IconAreaSize)
                                        .clip(CircleShape)
                                        .background(if (currentAncMode == NoiseControlMode.OFF) palette.s3 else palette.pc)
                                        .clickable(
                                            onClick = { onNoiseControlExpandedChange(true) },
                                            indication = null,
                                            interactionSource = remember { MutableInteractionSource() },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(id = ListeningModeCycle.icon(modeId)),
                                        contentDescription = modeLabel,
                                        tint = if (currentAncMode == NoiseControlMode.OFF) palette.on else palette.onPc,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = modeLabel,
                                    color = palette.on,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                )
                            }

                            if (supportsConversation) {
                                Spacer(modifier = Modifier.width(24.dp))

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(IconAreaSize)
                                            .clip(CircleShape)
                                            .background(if (isConvAwarenessEnabled) palette.pc else palette.s2)
                                            .toggleable(value = isConvAwarenessEnabled, role = Role.Switch) { enabled ->
                                                if (Capability.CONVERSATION_AWARENESS in service.airpodsInstance?.model?.capabilities.orEmpty() &&
                                                    service.listeningModes().isNotEmpty()) {
                                                    service.aacpManager.sendControlCommand(awareness.value, enabled)
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = AndpopIcons.Chat,
                                            contentDescription = convLabel,
                                            tint = if (isConvAwarenessEnabled) palette.onPc else palette.on2,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = convLabel,
                                        color = palette.on,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 14.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(if (service == null) R.string.andpop_loading else R.string.andpop_not_connected), color = palette.on)
            }
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
