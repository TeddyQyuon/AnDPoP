// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods.presentation.theme

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.account.ACTIVE_PROFILE_KEY
import me.kavishdevar.librepods.account.ProfilePreferences
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class Scene(val photo: Int, val label: Int, val accent: AndpopTint) {
    Fjord(R.drawable.scene_fjord, R.string.scene_fjord, AndpopTint.Wallpaper),
    Pines(R.drawable.scene_pines, R.string.scene_pines, AndpopTint.Sage),
    Alpenglow(R.drawable.scene_alpenglow, R.string.scene_alpenglow, AndpopTint.Apricot),
    Aurora(R.drawable.scene_aurora, R.string.scene_aurora, AndpopTint.Sage),
    Dunes(R.drawable.scene_dunes, R.string.scene_dunes, AndpopTint.Apricot),
    Tide(R.drawable.scene_tide, R.string.scene_tide, AndpopTint.Glacier),
    Clouds(R.drawable.scene_clouds, R.string.scene_clouds, AndpopTint.Sage),
    Crescent(R.drawable.scene_crater, R.string.scene_crescent, AndpopTint.Iris),
    Glacier(R.drawable.scene_glacier, R.string.scene_glacier, AndpopTint.Glacier),
    Photo(0, R.string.scene_photo, AndpopTint.Wallpaper),
}

internal fun privateId(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

internal data class Framing(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f)

// An activity can be recreated while the previous editor is finishing an AtomicFile write.
// Keep reads, writes and removals in order, including across Landscape instances.
private val photoAccess = Mutex()
internal val LocalWallpaperRatio = compositionLocalOf<Float?> { null }

internal class Landscape(context: Context, val owner: String) {
    private val prefs = context.getSharedPreferences("scene_" + owner, Context.MODE_PRIVATE)
    private val file = AtomicFile(File(context.noBackupFilesDir, "wallpaper_" + owner))
    private var revision = 0
    private fun savedScene() = Scene.entries.firstOrNull { it.name == prefs.getString("scene", "") } ?: Scene.Fjord
    private fun savedCrop() = Framing(
        prefs.getFloat("z", 1f).coerceIn(1f, 3f),
        prefs.getFloat("x", 0f).coerceIn(-1f, 1f),
        prefs.getFloat("y", 0f).coerceIn(-1f, 1f),
    )
    var scene by mutableStateOf(savedScene())
        private set
    var opacity by mutableFloatStateOf(prefs.getFloat("glass", .35f).coerceIn(.1f, .95f))
    var photo by mutableStateOf<Bitmap?>(null)
        private set
    var crop by mutableStateOf(savedCrop())
        private set
    fun select(value: Scene) {
        scene = value
        prefs.edit().putString("scene", value.name).apply()
    }
    fun saveOpacity() = prefs.edit().putFloat("glass", opacity).apply()
    suspend fun load() {
        val before = revision
        val saved = photoAccess.withLock {
            withContext(Dispatchers.IO) {
                runCatching { file.openRead().use { BitmapFactory.decodeStream(it) } }.getOrNull()
            }
        }
        if (revision != before) return
        photo = saved
        crop = if (saved == null) Framing() else savedCrop()
        scene = savedScene()
        if (saved == null && scene == Scene.Photo) select(Scene.Fjord)
    }

    suspend fun save(bitmap: Bitmap, framing: Framing) = withContext(NonCancellable) {
        photoAccess.withLock {
            if (photo !== bitmap) withContext(Dispatchers.IO) {
                val out = file.startWrite()
                try {
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 91, out))
                    file.finishWrite(out)
                } catch (e: Exception) {
                    file.failWrite(out)
                    throw e
                }
            }
            revision++
            prefs.edit().putFloat("z", framing.zoom).putFloat("x", framing.x)
                .putFloat("y", framing.y).putString("scene", Scene.Photo.name).apply()
            photo = bitmap
            crop = framing
            scene = Scene.Photo
        }
    }

    suspend fun remove() = withContext(NonCancellable) {
        photoAccess.withLock {
            revision++
            withContext(Dispatchers.IO) { file.delete() }
            val nextScene = if (scene == Scene.Photo) Scene.Fjord else scene
            prefs.edit().remove("z").remove("x").remove("y").putString("scene", nextScene.name).apply()
            // Observers must never see an active Photo scene without its bitmap.
            Snapshot.withMutableSnapshot {
                scene = nextScene
                crop = Framing()
                photo = null
            }
        }
    }
}

internal suspend fun importImage(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val size = info.size
        val down = max(size.width, size.height).coerceAtLeast(2304) / 2304f
        decoder.setTargetSize((size.width / down).roundToInt().coerceAtLeast(1),
            (size.height / down).roundToInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}

internal val LocalLandscape = staticCompositionLocalOf<Landscape?> { null }

@Composable
internal fun rememberLandscape(): Landscape {
    val app = LocalContext.current.applicationContext
    val settings = remember(app) { app.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    fun owner() = privateId(ProfilePreferences(settings).active)
    var profile by remember(settings) { mutableStateOf(owner()) }
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == ACTIVE_PROFILE_KEY) profile = owner()
        }
        settings.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val landscape = remember(profile) { Landscape(app, profile) }
    LaunchedEffect(landscape) { landscape.load() }
    return landscape
}

// x and y are fractions of the available overscan, so rotation never reveals empty edges.
internal fun overscan(bitmap: Bitmap, width: Float, height: Float, zoom: Float): Pair<Float,Float> {
    val scale = max(width / bitmap.width, height / bitmap.height) * zoom
    return max(0f, (bitmap.width * scale - width) / 2) to max(0f, (bitmap.height * scale - height) / 2)
}

// Keep the point under the fingers stationary as magnification changes.
// Each offset is normalized to the available overflow for that axis.
internal fun Framing.transform(
    bitmap: Bitmap, width: Float, height: Float,
    focusX: Float, focusY: Float, panX: Float, panY: Float, scale: Float,
): Framing {
    val next = (zoom * scale).coerceIn(1f, 3f)
    val factor = next / zoom
    val (oldX, oldY) = overscan(bitmap, width, height, zoom)
    val (newX, newY) = overscan(bitmap, width, height, next)
    fun axis(value: Float, before: Float, after: Float, focus: Float, pan: Float): Float {
        if (after <= .5f) return 0f
        val offset = value * before * factor + focus * (1f - factor) + pan
        return (offset / after).coerceIn(-1f, 1f)
    }
    return Framing(next,
        axis(x, oldX, newX, focusX - width / 2, panX),
        axis(y, oldY, newY, focusY - height / 2, panY))
}

@Composable
internal fun FramedPhoto(bitmap: Bitmap, framing: Framing, modifier: Modifier) {
    Box(modifier.clipToBounds()) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val (dx,dy) = overscan(bitmap, size.width, size.height, framing.zoom)
            drawImage(bitmap.asImageBitmap(),
                dstOffset = androidx.compose.ui.unit.IntOffset(((framing.x - 1) * dx).roundToInt(), ((framing.y - 1) * dy).roundToInt()),
                dstSize = androidx.compose.ui.unit.IntSize((size.width + dx * 2).roundToInt(), (size.height + dy * 2).roundToInt()),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
        }
    }
}

@Composable
internal fun LandscapeLayer(hero: Boolean = false, scroll: Int = 0) {
    val landscape = LocalLandscape.current
    val palette = LocalAndpopPalette.current
    val photo = landscape?.photo
    val custom = landscape?.scene == Scene.Photo && photo != null
    val scene = landscape?.scene?.takeUnless { it == Scene.Photo } ?: Scene.Fjord
    val dim = (scroll / 280f).coerceIn(0f, 1f)
    val wash = when {
        !hero -> if (palette.dark) .84f else .89f
        custom || !palette.dark -> .78f
        else -> .60f
    }
    Box(Modifier.fillMaxSize().clipToBounds().background(palette.bg)) {
        if (custom && photo != null && landscape != null) {
            FramedPhoto(photo, landscape.crop, Modifier.fillMaxSize())
        } else {
            Image(painterResource(scene.photo), null, Modifier.fillMaxSize().graphicsLayer {
                if (hero) translationY = -size.height * .04f
            }, contentScale = ContentScale.Crop)
        }
        val bg = palette.bg
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to bg.copy(alpha = wash), .30f to bg.copy(alpha = wash),
            .46f to bg.copy(alpha = if (hero && !custom) .24f else wash),
            .56f to bg.copy(alpha = if (hero && !custom) wash * .76f else wash),
            .72f to bg.copy(alpha = max(.70f, wash)),
            1f to bg,
        )).background(bg.copy(alpha = dim * .68f)))
    }
}
