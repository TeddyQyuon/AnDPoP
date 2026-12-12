// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import me.kavishdevar.librepods.account.AccountViewModel
import me.kavishdevar.librepods.presentation.navigation.AppNavGraph
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.screens.CALL_ACTION_HANG_UP
import me.kavishdevar.librepods.presentation.screens.CALL_ACTION_MUTE
import me.kavishdevar.librepods.presentation.theme.LibrePodsTheme
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Opens every destination in demo mode, the way a Play reviewer or a new user without AirPods
 * would, and checks that it renders without crashing and that back returns to the dashboard.
 * Destinations that the Play build hides must send the user straight back instead.
 */
@RunWith(Parameterized::class)
class EveryScreenOpensTest(private val name: String, private val screen: Screen) {
    companion object {
        private val playHidden = setOf(
            Screen.DeveloperOptions,
            Screen.TransparencyCustomization,
            Screen.HearingAid,
            Screen.HearingAidAdjustments,
            Screen.UpdateHearingTest,
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun screens(): List<Array<Any>> = listOf(
            Screen.Dashboard,
            Screen.Account(loginFirst = false),
            Screen.Account(loginFirst = true),
            Screen.AirPodsSettings,
            Screen.Rename,
            Screen.AppSettings,
            Screen.Devices,
            Screen.Sound,
            Screen.Find,
            Screen.History,
            Screen.Routines,
            Screen.DeveloperOptions,
            Screen.Troubleshooting,
            Screen.HeadTracking,
            Screen.Accessibility,
            Screen.TransparencyCustomization,
            Screen.HearingAid,
            Screen.HearingAidAdjustments,
            Screen.AdaptiveStrength,
            Screen.OpenSourceLicenses,
            Screen.UpdateHearingTest,
            Screen.VersionInfo,
            Screen.HearingProtection,
            Screen.Equalizer,
            Screen.LongPress("Left"),
            Screen.LongPress("Right"),
            Screen.CallControl(CALL_ACTION_MUTE),
            Screen.CallControl(CALL_ACTION_HANG_UP),
            Screen.MicrophoneSettings,
            Screen.ReleaseNotes,
        ).map { arrayOf(it.toString(), it) }
    }

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun opensInDemoModeAndBackReturnsToDashboard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        if (screen != Screen.Dashboard) stack.add(screen)
        val model = AirPodsViewModel().apply { setDemoMode(true) }
        val accountModel = AccountViewModel(context.applicationContext as Application)
        var backDispatcher: OnBackPressedDispatcher? = null

        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                AppNavGraph(
                    backStack = stack,
                    airPodsViewModel = model,
                    accountViewModel = accountModel,
                )
            }
        }
        compose.waitUntil(5_000) { !accountModel.state.value.busy }
        compose.waitForIdle()
        compose.onRoot().assertExists()

        if (screen == Screen.Dashboard) return
        if (BuildConfig.PLAY_BUILD && screen in playHidden) {
            compose.runOnIdle { assertEquals("$name should close in the Play build", listOf(Screen.Dashboard), stack.toList()) }
            return
        }

        compose.runOnIdle { assertEquals("$name should be showing", screen, stack.last()) }
        // Some screens step back inside themselves first (the log-in page returns to the profile).
        repeat(3) {
            if (stack.size > 1) {
                compose.runOnIdle { backDispatcher!!.onBackPressed() }
                compose.waitForIdle()
            }
        }
        compose.onRoot().assertExists()
        compose.runOnIdle { assertEquals("Back from $name", listOf(Screen.Dashboard), stack.toList()) }
    }
}
