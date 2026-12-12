package me.kavishdevar.librepods

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.runBlocking
import me.kavishdevar.librepods.presentation.theme.Framing
import me.kavishdevar.librepods.presentation.theme.Landscape
import me.kavishdevar.librepods.presentation.theme.LocalLandscape
import me.kavishdevar.librepods.presentation.theme.privateId
import android.os.Environment
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import me.kavishdevar.librepods.presentation.navigation.HomeLayout
import me.kavishdevar.librepods.presentation.components.StyledScaffold
import me.kavishdevar.librepods.presentation.screens.CALL_ACTION_HANG_UP
import me.kavishdevar.librepods.presentation.screens.CALL_ACTION_MUTE
import me.kavishdevar.librepods.presentation.screens.onboarding.PermissionsPage
import me.kavishdevar.librepods.presentation.screens.onboarding.PrivacyPolicyPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import me.kavishdevar.librepods.presentation.navigation.NavigationRoot
import androidx.compose.ui.test.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import me.kavishdevar.librepods.presentation.overlays.ConnectionPopupCard
import me.kavishdevar.librepods.presentation.overlays.IslandCapsule
import me.kavishdevar.librepods.account.AccountPage
import me.kavishdevar.librepods.account.AccountScreen
import me.kavishdevar.librepods.account.AccountUiState
import me.kavishdevar.librepods.account.AccountViewModel
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.navigation.Screen
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers
import me.kavishdevar.librepods.data.AirPodsModels
import me.kavishdevar.librepods.data.Battery
import me.kavishdevar.librepods.data.BatteryComponent
import me.kavishdevar.librepods.data.BatteryStatus
import me.kavishdevar.librepods.data.CaseBatteryReading
import me.kavishdevar.librepods.presentation.screens.AppSettingsScreen
import me.kavishdevar.librepods.presentation.screens.DashboardContent
import me.kavishdevar.librepods.presentation.screens.EqualizerScreen
import me.kavishdevar.librepods.presentation.screens.LongPress
import me.kavishdevar.librepods.presentation.screens.onboarding.OnboardingScreen
import me.kavishdevar.librepods.presentation.theme.AndpopAppearance
import me.kavishdevar.librepods.presentation.theme.AndpopTint
import me.kavishdevar.librepods.presentation.theme.LibrePodsTheme
import me.kavishdevar.librepods.presentation.theme.LocalAndpopAppearance
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsUiState
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import me.kavishdevar.librepods.presentation.viewmodel.demoInstance
import me.kavishdevar.librepods.presentation.viewmodel.demoState
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Renders the main 2.0 screens and saves PNGs for design review. Files go to the additional test
 * output directory, which the Android Gradle plugin copies to
 * app/build/outputs/connected_android_test_additional_output after the run.
 */
class ScreenshotTour {
    @get:Rule val compose = createComposeRule()

    private val outputDir: File by lazy {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val path = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val dir = path?.let(::File)
            ?: File(instrumentation.targetContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "screens")
        dir.also { it.mkdirs() }
    }

    // Root swipes may start on the dock. Check the actual last item and its bounds instead.
    private fun scrollAboveDock(label: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val item = compose.onNodeWithText(context.getString(label)).performScrollTo().assertIsDisplayed()
        val dock = compose.onNodeWithText(context.getString(R.string.tool_device))
        check(item.fetchSemanticsNode().boundsInRoot.bottom <= dock.fetchSemanticsNode().boundsInRoot.top)
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outputDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun pro2(charging: Boolean, mode: Int): AirPodsUiState {
        val model = AirPodsModels.getModelByModelNumber("A3047")!!
        return demoState.copy(
            instance = demoInstance.copy(model = model),
            deviceName = "Qyuon’s AirPods Pro",
            modelName = model.displayName,
            actualModel = "A3047",
            version3 = "8454480",
            capabilities = model.capabilities,
            offListeningMode = true,
            isPremium = true,
            battery = listOf(
                Battery(BatteryComponent.LEFT, if (charging) 92 else 82, BatteryStatus.NOT_CHARGING),
                Battery(BatteryComponent.RIGHT, if (charging) 48 else 79, if (charging) BatteryStatus.CHARGING else BatteryStatus.NOT_CHARGING),
            ),
            controlStates = mapOf(
                ControlCommandIdentifiers.LISTENING_MODE to byteArrayOf(mode.toByte()),
                ControlCommandIdentifiers.CONVERSATION_DETECT_CONFIG to byteArrayOf(1),
            ),
        )
    }

    private fun max(): AirPodsUiState {
        val model = AirPodsModels.getModelByModelNumber("A3184")!!
        return demoState.copy(
            instance = demoInstance.copy(model = model),
            deviceName = "Qyuon’s AirPods Max",
            modelName = model.displayName,
            capabilities = model.capabilities,
            isPremium = true,
            battery = listOf(Battery(BatteryComponent.HEADPHONES, 68, BatteryStatus.NOT_CHARGING)),
            controlStates = mapOf(ControlCommandIdentifiers.LISTENING_MODE to byteArrayOf(2)),
        )
    }

    @Composable
    private fun Dashboard(state: AirPodsUiState, connected: Boolean = true, caseLevel: Int? = 71, caseCharging: Boolean = true) {
        DashboardContent(
            state = state,
            connected = connected,
            caseReading = caseLevel?.let { CaseBatteryReading(it, charging = caseCharging, estimated = false, observedAt = 0) },
            caseCurrent = connected,
            refreshing = false,
            onRefresh = {},
            onOpenBluetooth = {},
            onSelectMode = {},
            onWearDetectionChanged = {},
            onConversationAwarenessChanged = {},
            onDeviceControl = {},
            onAppSettings = {},
            onTroubleshooting = {},
            onReconnect = {},
        )
    }

    @Test fun dashboardThemes() {
        var dark by mutableStateOf(true)
        var tint by mutableStateOf(AndpopTint.Glacier)
        var screen by mutableStateOf(0)
        compose.setContent {
            LibrePodsTheme(darkTheme = dark, m3eEnabled = true, tint = tint) {
                val stack = remember { mutableStateListOf<Screen>(Screen.Dashboard) }
                HomeLayout(stack, connected = screen < 3) {
                    key(screen, tint) {
                        when (screen) {
                            0 -> Dashboard(pro2(charging = true, mode = 2))
                            1 -> Dashboard(pro2(charging = false, mode = 3), caseCharging = false, caseLevel = 64)
                            2 -> Dashboard(max())
                            3 -> Dashboard(AirPodsUiState(deviceName = "Qyuon’s AirPods Pro", connectionSuccessful = true), connected = false, caseLevel = null)
                            else -> Dashboard(AirPodsUiState(), connected = false, caseLevel = null)
                        }
                    }
                }
            }
        }
        save("app-01-dashboard-glacier-dark")
        scrollAboveDock(R.string.andpop_firmware)
        save("app-02-dashboard-glacier-dark-scrolled")
        compose.runOnIdle { screen = 1; dark = false; tint = AndpopTint.Iris }
        save("app-03-dashboard-iris-light")
        compose.runOnIdle { screen = 2; dark = true; tint = AndpopTint.Guava }
        save("app-04-airpods-max-guava-dark")
        compose.runOnIdle { screen = 3; dark = true; tint = AndpopTint.Sage }
        save("app-05-disconnected-sage-dark")
        compose.runOnIdle { screen = 4; dark = false; tint = AndpopTint.Apricot }
        save("app-06-pairing-apricot-light")
        compose.runOnIdle { screen = 0; dark = true; tint = AndpopTint.Graphite }
        save("app-07-dashboard-graphite-dark")
        compose.runOnIdle { screen = 0; dark = false; tint = AndpopTint.Wallpaper }
        save("app-08-dashboard-wallpaper-light")
    }

    @Test fun listeningTour() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true, tint = AndpopTint.Wallpaper) {
                NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        save("gallery-device")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.andpop_right)).performScrollTo().performClick()
        save("gallery-device-right")
        compose.onNodeWithText(context.getString(R.string.tool_restore_buds)).performScrollTo().performClick()
        for ((screen, name) in listOf(Screen.Sound to "sound", Screen.History to "history",
            Screen.Find to "find", Screen.Routines to "routines", Screen.Devices to "devices",
            Screen.AppSettings to "settings", Screen.Equalizer to "equalizer", Screen.AirPodsSettings to "controls")) {
            compose.runOnIdle {
                if (stack.size > 1) stack.removeAt(stack.lastIndex)
                stack.add(screen)
            }
            save("gallery-" + name)
            if (screen == Screen.Sound) {
                val dock = compose.onNodeWithText(context.getString(R.string.tool_device))
                val lastProfile = compose.onNodeWithText(context.getString(R.string.tool_voices))
                lastProfile.performScrollTo().performClick().assertIsSelected()
                check(lastProfile.fetchSemanticsNode().boundsInRoot.bottom <= dock.fetchSemanticsNode().boundsInRoot.top)
                save("gallery-sound-profiles")
                val awareness = compose.onNodeWithText(context.getString(R.string.conversation_awareness))
                awareness.performScrollTo().assertIsOn().performClick().assertIsOff()
                awareness.performClick().assertIsOn()
                compose.onNodeWithText(context.getString(R.string.personalized_volume)).performScrollTo().assertIsDisplayed()
                save("gallery-sound-controls")
            }
        }
    }

    @Test fun batterySheetToHistory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true, tint = AndpopTint.Glacier) {
                NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.andpop_battery_details))
            .performScrollTo().performClick()
        val close = hasContentDescription(context.getString(R.string.andpop_close_battery))
        compose.onNode(close).assertIsDisplayed()
        // The modal has a separate window. Capturing the activity alone shows only its blurred backdrop.
        compose.waitForIdle()
        val sheet = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        File(outputDir, "gallery-battery-sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithText(context.getString(R.string.tool_battery_history)).performScrollTo().performClick()
        compose.onNode(close).assertDoesNotExist()
        compose.runOnIdle { check(stack.last() == Screen.History) }
    }

    @Test fun tabletHistory() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.History)
        // Measure the real layout at tablet width. ForcedSize shrinks the density below
        // 1 on the phone emulator and produces a 318 px image with unreadable labels.
        lateinit var capture: GraphicsLayer
        compose.setContent {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val scale = minOf(maxWidth / 960.dp, maxHeight / 680.dp, 1f)
                val layer = rememberGraphicsLayer()
                capture = layer
                Box(Modifier.requiredSize(960.dp, 680.dp).graphicsLayer(scaleX = scale, scaleY = scale)
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }) {
                    LibrePodsTheme(darkTheme = false, m3eEnabled = true, tint = AndpopTint.Glacier) {
                        NavigationRoot(backStack = stack, airPodsViewModel = model)
                    }
                }
            }
        }
        compose.waitForIdle()
        val bitmap = runBlocking { capture.toImageBitmap().asAndroidBitmap() }
        File(outputDir, "gallery-tablet-history-light.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithContentDescription(context.getString(R.string.andpop_account)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.tool_week)).assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun largeTextTabs() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.Sound)
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                LibrePodsTheme(darkTheme = true, m3eEnabled = true, tint = AndpopTint.Glacier) {
                    NavigationRoot(backStack = stack, airPodsViewModel = model)
                }
            }
        }
        save("gallery-sound-200")
        for (label in listOf(R.string.tool_device, R.string.andpop_sound, R.string.settings)) {
            compose.onNodeWithContentDescription(context.getString(label)).assertIsDisplayed()
                .assertHasClickAction().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        compose.onNodeWithContentDescription(context.getString(R.string.settings)).performClick()
        compose.onNodeWithText(context.getString(R.string.andpop_theme_dark)).performScrollTo().assertIsDisplayed()
        save("gallery-settings-200")
        compose.onNodeWithContentDescription(context.getString(R.string.tool_device)).performClick()
        save("gallery-device-200")
        compose.onNodeWithText(context.getString(R.string.andpop_right)).performScrollTo().performClick()
        save("gallery-battery-200")
    }

    @Test fun wallpaperAndRoutineTour() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.AppSettings)
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true, tint = AndpopTint.Sage) {
                NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        text(R.string.scene_crescent).performScrollTo()
        save("gallery-wallpapers-light")
        // Search for the actual control. Positioning an unrelated row below it can
        // scroll the preview off small displays or leave the labels below the dock.
        val search = compose.onNode(hasSetTextAction()).performScrollTo()
        search.performTextReplacement(context.getString(R.string.scene_opacity_label))
        search.performImeAction()
        text(R.string.scene_clear).performScrollTo().assertIsDisplayed()
        text(R.string.scene_frosted).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.scene_opacity_label)).assertIsDisplayed()
        save("gallery-opacity-light")
        compose.onNodeWithContentDescription(context.getString(R.string.scene_clear_search)).performScrollTo().performClick()
        text(R.string.tool_routines).performScrollTo().performClick()
        text(R.string.tool_add).performScrollTo().performClick()
        save("gallery-routine-editor")
        text(android.R.string.cancel).performScrollTo().performClick()
        text(R.string.tool_test).performScrollTo().performClick()
        save("gallery-schedule-preview")
    }

    @Test fun customPhotoEditor() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val art = Landscape(context, privateId("gallery-tour-photo"))
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        try {
            val source = requireNotNull(BitmapFactory.decodeResource(context.resources, R.drawable.scene_aurora))
            runBlocking { art.save(source, Framing(1.5f, .2f, -.3f)) }
            compose.setContent {
                LibrePodsTheme(darkTheme = true, m3eEnabled = true, tint = AndpopTint.Sage) {
                    CompositionLocalProvider(LocalLandscape provides art) {
                        NavigationRoot(backStack = stack, airPodsViewModel = model)
                    }
                }
            }
            save("gallery-private-photo")
            compose.onNodeWithText(context.getString(R.string.settings)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.scene_edit)).performScrollTo().performClick()
            val editor = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
            File(outputDir, "gallery-crop.png").outputStream().use { editor.compress(Bitmap.CompressFormat.PNG, 100, it) }
            compose.onNodeWithContentDescription(context.getString(android.R.string.cancel)).performScrollTo().performClick()
        } finally {
            runBlocking { art.remove() }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun largeTextWallpaperActionsStayReachable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val art = Landscape(context, privateId("gallery-tour-large-editor"))
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.AppSettings)
        try {
            runBlocking { art.save(requireNotNull(BitmapFactory.decodeResource(context.resources, R.drawable.scene_fjord)), Framing()) }
            compose.setContent {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                    LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                        CompositionLocalProvider(LocalLandscape provides art) {
                            NavigationRoot(backStack = stack, airPodsViewModel = model)
                        }
                    }
                }
            }
            compose.onNodeWithContentDescription(context.getString(R.string.scene_edit)).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.scene_position)).performScrollTo().performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.scene_pan_y)).performScrollTo().assertIsDisplayed()
            for (label in listOf(R.string.reset, R.string.scene_use)) {
                compose.onNodeWithText(context.getString(label)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            }
            val editor = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
            File(outputDir, "gallery-crop-200.png").outputStream().use { editor.compress(Bitmap.CompressFormat.PNG, 100, it) }
            compose.onNodeWithContentDescription(context.getString(android.R.string.cancel)).performScrollTo().performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
        } finally {
            runBlocking { art.remove() }
        }
    }

    @Test fun deviceDetails() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.Accessibility)
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true, tint = AndpopTint.Iris) {
                NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        save("detail-accessibility")
        val pages = buildList<Pair<Screen, String>> {
            add(Screen.MicrophoneSettings to "microphone")
            add(Screen.LongPress("Right") to "right-stem")
            add(Screen.AdaptiveStrength to "adaptive")
            add(Screen.CallControl(CALL_ACTION_MUTE) to "mute")
            add(Screen.CallControl(CALL_ACTION_HANG_UP) to "hang-up")
            add(Screen.VersionInfo to "firmware")
            add(Screen.HearingProtection to "protection")
            if (!BuildConfig.PLAY_BUILD) {
                add(Screen.TransparencyCustomization to "transparency")
                add(Screen.HearingAid to "hearing")
                add(Screen.HearingAidAdjustments to "adjustments")
                add(Screen.UpdateHearingTest to "hearing-test")
            }
            add(Screen.HeadTracking to "head-tracking")
            add(Screen.Troubleshooting to "troubleshooting")
            add(Screen.OpenSourceLicenses to "licenses")
            add(Screen.Rename to "rename")
        }
        for ((page, name) in pages) {
            compose.runOnIdle { stack[1] = page }
            save("detail-$name")
            compose.runOnIdle { check(stack.last() == page) }
        }
    }

    @Test fun settingsScreen() {
        var dark by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalAndpopAppearance provides AndpopAppearance.Dark) {
                LibrePodsTheme(darkTheme = dark, m3eEnabled = true, tint = AndpopTint.Glacier) {
                    val stack = remember { mutableStateListOf<Screen>(Screen.Dashboard, Screen.AppSettings) }
                    HomeLayout(stack, connected = true) {
                        AppSettingsScreen(navigateToTroubleshooting = {}, navigateToOpenSourceLicenses = {})
                    }
                }
            }
        }
        save("app-09-settings-glacier-dark")
        scrollAboveDock(R.string.andpop_trademark)
        save("app-10-settings-glacier-dark-scrolled")
        compose.runOnIdle { dark = false }
        save("app-11-settings-glacier-light-scrolled")
    }

    @Test fun onboardingPages() {
        var page by mutableStateOf(0)
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true) {
                if (page == 0) OnboardingScreen {}
                else Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if (page == 1) PrivacyPolicyPage(onForward = {})
                    else PermissionsPage(onBackward = {}, onForward = {})
                }
            }
        }
        save("app-12-onboarding-welcome")
        compose.runOnIdle { page = 1 }
        save("setup-privacy")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.andpop_continue)).performScrollTo()
            .assertIsDisplayed().assertHasClickAction()
        save("setup-privacy-continue")
        compose.runOnIdle { page = 2 }
        save("setup-permissions")
    }

    @Test fun guestAndAccountForms() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as android.app.Application
        var page by mutableStateOf(AccountPage.Profile)
        val model = compose.runOnIdle { AccountViewModel(app) }
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true, tint = AndpopTint.Sage) {
                AccountScreen(AccountUiState(page = page, busy = false, entered = true), model, null)
            }
        }
        save("account-guest")
        for (form in listOf(AccountPage.Login, AccountPage.SignUp, AccountPage.Forgot)) {
            compose.runOnIdle { page = form }
            save("account-" + form.name.lowercase())
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun connectionSurfaces() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var page by mutableStateOf(0)
        var opened = 0
        var closed = 0
        var undone = 0
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(if (page == 1) 2f else 1f)) {
                LibrePodsTheme(darkTheme = true, m3eEnabled = true, tint = AndpopTint.Glacier) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
                        if (page <= 1) ConnectionPopupCard(demoState.deviceName, demoState.battery,
                            onOpenApp = { opened++ }, onClose = { closed++ })
                        else IslandCapsule(demoState.deviceName, context.getString(R.string.island_connected_text),
                            18, showUndo = page == 3, isMax = false, onOpenApp = { opened++ }, onUndo = { undone++ })
                    }
                }
            }
        }
        save("overlay-popup")
        compose.onNodeWithContentDescription(context.getString(R.string.andpop_account_close)).performClick()
        compose.runOnIdle { page = 1 }
        save("overlay-popup-200")
        compose.onNodeWithText(context.getString(R.string.andpop_popup_open_app)).performScrollTo().performClick()
        compose.runOnIdle { page = 2 }
        save("overlay-island")
        compose.onNodeWithText(demoState.deviceName).performClick()
        compose.runOnIdle { page = 3 }
        compose.onNodeWithText(context.getString(R.string.andpop_undo)).performClick()
        compose.runOnIdle { check(opened == 2 && closed == 1 && undone == 1) }
    }

    @Test fun detailScreensForStore() {
        var page by mutableStateOf(0)
        val demoModel = AirPodsViewModel().apply { setDemoMode(true) }
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true, tint = AndpopTint.Glacier) {
                val title = androidx.compose.ui.res.stringResource(if (page == 0) R.string.andpop_left_bud else R.string.equalizer)
                StyledScaffold(title = title, showBackButton = true) {
                    when (page) {
                        0 -> LongPress(viewModel = demoModel, name = "Left")
                        else -> EqualizerScreen(
                            state = demoState,
                            setCustomEqEnabled = {},
                            setCustomEq = { _, _, _ -> true },
                        )
                    }
                }
            }
        }
        save("app-13-press-and-hold-left")
        compose.runOnIdle { page = 1 }
        save("app-14-equalizer-custom")
    }
}
