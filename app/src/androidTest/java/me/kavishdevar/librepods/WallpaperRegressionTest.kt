// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods

import android.graphics.Bitmap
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
            compose.onNodeWithText(context.getString(android.R.string.cancel)).performScrollTo().performClick()
            compose.runOnIdle { assertEquals(frame, art.crop) }
            compose.onNodeWithText(context.getString(R.string.scene_pines)).performScrollTo().performClick().assertIsSelected()
            compose.runOnIdle { assertEquals(Scene.Pines, art.scene) }
        } finally {
            art.remove()
        }
    }
}
