// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.screens

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalConfiguration
import android.net.Uri
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.AndpopCard
import me.kavishdevar.librepods.presentation.components.AndpopSlider
import me.kavishdevar.librepods.presentation.components.AndpopSliderRow
import me.kavishdevar.librepods.presentation.theme.*
import kotlin.math.roundToInt

@Composable
internal fun WallpaperPicker() {
    val art = LocalLandscape.current ?: return
    key(art.owner) { ProfilePicker(art) }
}

@Composable
internal fun WallpaperOpacity() {
    val art = LocalLandscape.current ?: return
    // Preview the same glass finish as the dashboard directly over the chosen photo.
    AndpopCard {
        Box(Modifier.fillMaxWidth()) {
            val bitmap = art.photo
            if (art.scene == Scene.Photo && bitmap != null) {
                FramedPhoto(bitmap, art.crop, Modifier.matchParentSize())
            } else {
                val scene = art.scene.takeUnless { it == Scene.Photo } ?: Scene.Fjord
                Image(painterResource(scene.photo), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            }
            Box(Modifier.matchParentSize().background(LocalAndpopPalette.current.bg.copy(alpha = .35f)))
            AndpopSliderRow(
                modifier = Modifier.padding(12.dp).batteryGlass(),
                title = stringResource(R.string.scene_opacity_label),
                valueText = stringResource(R.string.andpop_percent_value, (art.opacity * 100).roundToInt()),
                value = art.opacity,
                onValueChange = { art.opacity = it },
                valueRange = .10f.. .95f,
                steps = 16,
                onValueChangeFinished = art::saveOpacity,
                startLabel = stringResource(R.string.scene_clear),
                endLabel = stringResource(R.string.scene_frosted),
            )
        }
    }
}

private val frameSaver = listSaver<Framing, Float>(
    save = { listOf(it.zoom, it.x, it.y) },
    restore = { Framing(it[0], it[1], it[2]) },
)

@Composable
private fun ProfilePicker(art: Landscape) {
    val p = LocalAndpopPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Persist only a temporary picker reference and numeric crop, never bitmap bytes.
    var launchedBy by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var framing by rememberSaveable(stateSaver = frameSaver) { mutableStateOf(Framing()) }
    var decoded by remember(source) { mutableStateOf<Bitmap?>(null) }
    val draft = if (editing) art.photo else decoded
    fun close() {
        editing = false
        source = null
        decoded = null
    }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember(art) { mutableStateOf(false) }
    fun process(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { Toast.makeText(context, R.string.scene_error, Toast.LENGTH_LONG).show() }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null && launchedBy == art.owner) {
            framing = Framing()
            source = uri.toString()
        }
        launchedBy = null
    }
    LaunchedEffect(source) {
        val uri = source ?: return@LaunchedEffect
        try {
            decoded = importImage(context, Uri.parse(uri))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            close()
            Toast.makeText(context, R.string.scene_error, Toast.LENGTH_LONG).show()
        }
    }
    val loading = busy || (source != null && decoded == null)
    fun choose(scene: Scene) { if (!loading) art.select(scene) }
    FilledTonalButton(
        onClick = { launchedBy = art.owner; picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        enabled = !loading, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Icon(AndpopIcons.Grid, null)
        Text(stringResource(R.string.scene_choose), Modifier.weight(1f).padding(horizontal = 12.dp))
        Icon(AndpopIcons.Plus, null)
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    art.photo?.let { bitmap ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).selectable(art.scene == Scene.Photo) { choose(Scene.Photo) }.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FramedPhoto(bitmap, art.crop, Modifier.size(40.dp, 54.dp).clip(RoundedCornerShape(9.dp)))
                Text(stringResource(R.string.scene_photo), Modifier.weight(1f).padding(start = 8.dp), style = AndpopType.bodySmall)
                if (art.scene == Scene.Photo) Icon(AndpopIcons.Check, null, tint = p.pri)
            }
            IconButton(onClick = { framing = art.crop; editing = true }, enabled = !loading) {
                Icon(AndpopIcons.Tune, stringResource(R.string.scene_edit))
            }
            IconButton(onClick = { confirm = true }, enabled = !loading) {
                Icon(AndpopIcons.Trash, stringResource(R.string.scene_remove))
            }
        }
    }
    Text(stringResource(R.string.scene_private), Modifier.padding(vertical = 9.dp), style = AndpopType.caption, color = p.on2)
    val columns = if (LocalDensity.current.fontScale > 1.4f) 2 else 3
    Scene.entries.filter { it.photo != 0 }.chunked(columns).forEach { scenes ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            scenes.forEach { scene ->
                val selected = art.scene == scene
                val thumbnail by produceState<Bitmap?>(null, scene) {
                    value = withContext(Dispatchers.IO) {
                        android.graphics.BitmapFactory.decodeResource(context.resources, scene.photo,
                            android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
                    }
                }
                Column(Modifier.weight(1f).selectable(selected) { choose(scene) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val shape = RoundedCornerShape(16.dp)
                    Box(Modifier.fillMaxWidth().aspectRatio(.85f)
                        .then(if (selected) Modifier.border(2.dp, p.pri, shape) else Modifier)
                        .padding(4.dp).clip(RoundedCornerShape(12.dp)).background(p.s2)) {
                        thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (selected) Icon(AndpopIcons.Check, null, Modifier.align(Alignment.BottomEnd)
                            .padding(6.dp).size(24.dp).background(p.pri, CircleShape).padding(4.dp), tint = p.onPri)
                    }
                    Text(stringResource(scene.label), color = if (selected) p.pri else p.on, style = AndpopType.label)
                }
            }
            repeat(columns - scenes.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.scene_remove)) },
        text = { Text(stringResource(R.string.scene_original)) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { confirm = false; process { art.remove() } }) {
                Text(stringResource(R.string.scene_remove))
            }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) } })
    draft?.let { bitmap ->
        val config = LocalConfiguration.current
        val ratio = LocalWallpaperRatio.current
            ?: (config.screenWidthDp.toFloat() / config.screenHeightDp.coerceAtLeast(1))
        val zoomLabel = stringResource(R.string.scene_zoom)
        var positionControls by rememberSaveable(bitmap) { mutableStateOf(false) }
        Dialog(onDismissRequest = { if (!busy) close() }) {
            Surface(shape = RoundedCornerShape(26.dp), color = p.s1) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    // The preview and fine controls can scroll independently of the action bar.
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.scene_edit), Modifier.weight(1f), style = AndpopType.title)
                            IconButton(onClick = { close() }, enabled = !busy) {
                                Icon(AndpopIcons.Close, stringResource(android.R.string.cancel))
                            }
                        }
                        Text(stringResource(R.string.scene_drag), Modifier.padding(bottom = 12.dp), style = AndpopType.bodySmall)
                        FramedPhoto(bitmap, framing, Modifier.widthIn(max = 340.dp)
                            .heightIn(max = (config.screenHeightDp * .37f).dp.coerceIn(128.dp, 340.dp))
                            .aspectRatio(ratio.coerceIn(.3f, 3f)).clip(RoundedCornerShape(19.dp))
                            .pointerInput(bitmap, busy) {
                                if (!busy) detectTransformGestures { center, pan, scale, _ ->
                                    framing = framing.transform(bitmap, size.width.toFloat(), size.height.toFloat(),
                                        center.x, center.y, pan.x, pan.y, scale)
                                }
                            })
                        val percent = stringResource(R.string.andpop_percent_value, (framing.zoom * 100).roundToInt())
                        Text("$zoomLabel · $percent", Modifier.padding(top = 10.dp), style = AndpopType.caption)
                        AndpopSlider(modifier = Modifier.semantics {
                            contentDescription = zoomLabel
                            stateDescription = percent
                        }, value = framing.zoom, enabled = !busy,
                            onValueChange = { framing = framing.copy(zoom = it) }, valueRange = 1f..3f)
                        TextButton(enabled = !busy, onClick = { positionControls = !positionControls },
                            modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(AndpopIcons.Tune, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(if (positionControls) R.string.scene_hide_position else R.string.scene_position))
                        }
                        if (positionControls) {
                            val axes = listOf(R.string.scene_pan_x to framing.x, R.string.scene_pan_y to framing.y)
                            axes.forEachIndexed { i, (label, position) ->
                                val title = stringResource(label)
                                Text(title, style = AndpopType.caption)
                                AndpopSlider(position, { framing = if (i == 0) framing.copy(x = it) else framing.copy(y = it) },
                                    Modifier.semantics { contentDescription = title }, enabled = !busy, valueRange = -1f..1f)
                            }
                        }
                    }
                    HorizontalDivider(color = p.line2)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            onClick = { framing = Framing() }) { Text(stringResource(R.string.reset)) }
                        Button(enabled = !busy, modifier = Modifier.weight(1.6f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(8.dp),
                            onClick = { process { art.save(bitmap, framing); close() } }) {
                            Text(stringResource(R.string.scene_use))
                        }
                    }
                }
            }
        }
    }
}
