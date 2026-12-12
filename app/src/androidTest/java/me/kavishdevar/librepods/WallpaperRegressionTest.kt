// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import me.kavishdevar.librepods.presentation.screens.WallpaperPicker
import me.kavishdevar.librepods.presentation.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WallpaperRegressionTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val frame = Framing(1.75f, -.25f, .5f)
    private fun bitmap() = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)

    @Test fun photoCropAndOpacitySurviveReloadAndRemovalIsProfileLocal() = runBlocking {
        val a = privateId("gallery-test-a")
        val b = privateId("gallery-test-b")
        val first = Landscape(context, a)
        val other = Landscape(context, b)
        try {
            first.save(bitmap(), frame)
            first.opacity = .65f
            first.saveOpacity()
            other.save(bitmap(), Framing())
            other.select(Scene.Tide)
            val restored = Landscape(context, a).also { it.load() }
            assertEquals(Scene.Photo, restored.scene)
            assertEquals(120, restored.photo!!.width)
            assertEquals(frame, restored.crop)
            assertEquals(.65f, restored.opacity, .001f)
            restored.remove()
            val cleared = Landscape(context, a).also { it.load() }
            assertNull(cleared.photo)
            assertEquals(Framing(), cleared.crop)
            assertEquals(Scene.Fjord, cleared.scene)
            val second = Landscape(context, b).also { it.load() }
            assertNotNull(second.photo)
            assertEquals(Scene.Tide, second.scene)
        } finally {
            first.remove()
            other.remove()
        }
    }

    @Test fun reloadedEditorUsesLatestPhotoAndKeepsASwitchedSceneOnRemoval() = runBlocking {
        val owner = privateId("gallery-test-recreate")
        val writer = Landscape(context, owner)
        val recreated = Landscape(context, owner)
        try {
            writer.save(bitmap(), frame)
            recreated.load()
            assertEquals(frame, recreated.crop)
            assertEquals(Scene.Photo, recreated.scene)
            recreated.save(recreated.photo!!, Framing(3f, 1f, -1f))
            val again = Landscape(context, owner).also { it.load() }
            assertEquals(Framing(3f, 1f, -1f), again.crop)
            again.select(Scene.Crescent)
            again.remove()
            val cold = Landscape(context, owner).also { it.load() }
            assertNull(cold.photo)
            assertEquals(Scene.Crescent, cold.scene)
            assertEquals(Framing(), cold.crop)
        } finally {
            writer.remove()
        }
    }

    @Test fun pickerCancellationImportAndRemovalUseOnlyThePrivateCopy() {
        val art = Landscape(context, privateId("gallery-test-result"))
        var result: Uri? = null
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>,
                    input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, result)
                }
            }
        }
        val input = java.io.File.createTempFile("picker", ".png", context.cacheDir)
        try {
            input.outputStream().use { bitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
            art.select(Scene.Tide)
            compose.setContent {
                LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                    CompositionLocalProvider(LocalLandscape provides art, LocalActivityResultRegistryOwner provides owner) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { WallpaperPicker() }
                    }
                }
            }
            fun tap(id: Int) = compose.onNodeWithText(context.getString(id)).performScrollTo().performClick()
            tap(R.string.scene_choose)
            compose.runOnIdle {
                assertEquals(Scene.Tide, art.scene)
                assertNull(art.photo)
                result = Uri.fromFile(input)
            }
            tap(R.string.scene_choose)
            compose.waitUntil(10_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(context.getString(R.string.scene_use)).assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { art.scene == Scene.Photo }
            compose.onNodeWithContentDescription(context.getString(R.string.scene_remove)).performScrollTo().performClick()
            compose.onNode(hasText(context.getString(R.string.scene_remove)) and hasClickAction()).performClick()
            compose.waitUntil(10_000) { art.photo == null }
            assertEquals(Scene.Fjord, art.scene)
            assertEquals(Framing(), art.crop)
            val reopened = Landscape(context, art.owner)
            assertEquals(Scene.Fjord, reopened.scene)
            runBlocking { reopened.load() }
            assertNull(reopened.photo)
            assertTrue(input.length() > 0)
        } finally {
            runBlocking { art.remove() }
            input.delete()
        }
    }

    @Test fun pinchKeepsTheAnchorAndClampsAtTheEdges() {
        val photo = bitmap()
        val zoomed = Framing().transform(photo, 120f, 80f, 90f, 20f, 0f, 0f, 2f)
        assertEquals(Framing(2f, -.5f, .5f), zoomed)
        assertEquals(Framing(), zoomed.transform(photo, 120f, 80f, 90f, 20f, 0f, 0f, .5f))
        assertEquals(Framing(3f, 1f, -1f), zoomed.transform(photo, 120f, 80f, 60f, 40f, 800f, -600f, 4f))
    }

    @Test fun cropRestoresAfterRecreationAndCancelDoesNotOverwriteSavedPhoto() {
        val art = Landscape(context, privateId("gallery-test-editor"))
        runBlocking { art.save(bitmap(), frame) }
        try {
            val restore = StateRestorationTester(compose)
            restore.setContent {
                LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                    CompositionLocalProvider(LocalLandscape provides art) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { WallpaperPicker() }
                    }
                }
            }
            compose.onNodeWithContentDescription(context.getString(R.string.scene_edit)).performClick()
            val zoom = context.getString(R.string.scene_zoom)
            compose.onNodeWithContentDescription(zoom).performSemanticsAction(SemanticsActions.SetProgress) { it(2.5f) }
            restore.emulateSavedInstanceStateRestore()
            val range = compose.onNodeWithContentDescription(zoom).fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo]
            assertEquals(2.5f, range.current, .001f)
            compose.onNodeWithText(context.getString(R.string.scene_position)).performScrollTo().performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.scene_pan_y))
                .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(-.6f) }
            compose.onNodeWithText(context.getString(R.string.scene_use)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.reset)).assertIsDisplayed().performClick()
            val reset = compose.onNodeWithContentDescription(zoom).fetchSemanticsNode()
            assertEquals(1f, reset.config[SemanticsProperties.ProgressBarRangeInfo].current, .001f)
            compose.onNodeWithContentDescription(context.getString(android.R.string.cancel)).performScrollTo().performClick()
            compose.runOnIdle { assertEquals(frame, art.crop) }
            compose.onNodeWithText(context.getString(R.string.scene_pines)).performScrollTo().performClick().assertIsSelected()
            compose.runOnIdle { assertEquals(Scene.Pines, art.scene) }
        } finally {
            runBlocking { art.remove() }
        }
    }
}
