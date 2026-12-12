// SPDX-License-Identifier: GPL-3.0-or-later
package me.kavishdevar.librepods

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.bluetooth.ATTHandles
import me.kavishdevar.librepods.bluetooth.AttRequests
import me.kavishdevar.librepods.bluetooth.BLEManager
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers as Command
import me.kavishdevar.librepods.data.ControlCommandRepository
import me.kavishdevar.librepods.data.CustomEq
import me.kavishdevar.librepods.data.Capability
import me.kavishdevar.librepods.presentation.navigation.AppNavGraph
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.screens.*
import me.kavishdevar.librepods.presentation.theme.*
import me.kavishdevar.librepods.presentation.viewmodel.AirPodsViewModel
import me.kavishdevar.librepods.presentation.viewmodel.demoState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

class ListeningRegressionTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun controlObserverSurvivesReconnectWithoutDuplicateOrStaleReadings() {
        val manager = AACPManager()
        val repo = ControlCommandRepository(manager)
        val mode = Command.LISTENING_MODE
        val received = mutableListOf<Int>()
        val observer = repo.observe(mode) { received.add(it.first().toInt()) }
        fun receive(value: Int) {
            val command = manager.createControlCommandPacket(mode.value, byteArrayOf(value.toByte()))
            manager.receivePacket(manager.createDataPacket(command))
        }
        receive(2)
        receive(4)
        assertArrayEquals(byteArrayOf(4), repo.getValue(mode))
        assertEquals(1, manager.controlCommandStatusList.size)
        manager.disconnected()
        assertTrue(repo.getMap().isEmpty())
        receive(3)
        repo.remove(mode, observer)
        receive(2)
        assertEquals(listOf(2, 4, 3), received)
    }

    @Test fun equalizerRoundTripsEveryStepAndIgnoresBadReadings() {
        val manager = AACPManager()
        for (step in -EQ_STEPS..EQ_STEPS) {
            val raw = eqValueFromStep(step)
            assertEquals(step, eqStepFromValue(raw))
            val eq = CustomEq(2, raw, 50, 100 - raw)
            val packet = manager.createDataPacket(eq.toPacket())
            manager.receivePacket(packet)
            assertEquals(eq, manager.customEq)
            assertEquals(eq, manager.parseCustomEqPacket(packet.copyOf(8)))
            val malformed = packet.copyOf().apply { this[6] = 9; this[lastIndex] = 42 }
            assertEquals(eq, manager.parseCustomEqPacket(malformed))
            packet[packet.lastIndex] = (-1).toByte()
            assertEquals(eq, manager.parseCustomEqPacket(packet))
        }
        manager.disconnected()
        assertFalse(manager.customEq.isEnabled())
    }

    @Test fun attOnlyAcceptsRepliesForTheCurrentSessionAndRequest() {
        val write = byteArrayOf(0x12, 0x1B, 0, 1)
        val ack = byteArrayOf(0x13)
        lateinit var session: AttRequests
        var sent = 0
        session = AttRequests { packet ->
            assertArrayEquals(write, packet)
            session.receive(byteArrayOf(0x1B, 0x1B, 0, 1))
            session.receive(byteArrayOf(0x0B, 1))
            if (sent++ == 0) session.receive(ack)
            else session.receive(byteArrayOf(1, 0x12, 0x1B, 0, 3))
        }
        assertArrayEquals(ack, session.exchange(write, 0x13, 100))
        assertNull(session.exchange(write, 0x13, 100))
        session.close()
        session.receive(ack)
        assertNull(session.exchange(write, 0x13, 100))
        assertEquals(2, sent)
        val timeout = AttRequests { }
        assertNull(timeout.exchange(write, 0x13, 1))
        timeout.receive(ack)
        assertNull(timeout.exchange(write, 0x13, 1))
    }

    @Test fun failedWritesLeaveDeviceSettingsUnchanged() {
        val model = AirPodsViewModel()
        val initial = model.uiState.value
        assertFalse(model.setName("Disconnected"))
        model.setAutomaticEarDetectionEnabled(!initial.automaticEarDetectionEnabled)
        model.setAutomaticConnectionEnabled(!initial.automaticConnectionEnabled)
        model.setDynamicEndOfCharge(!initial.dynamicEndOfCharge)
        model.setOffListeningMode(!initial.offListeningMode)
        model.setATTCharacteristicValue(ATTHandles.LOUD_SOUND_REDUCTION, byteArrayOf(1))
        model.setATTCharacteristicValue(ATTHandles.HEARING_AID, byteArrayOf(2))
        assertFalse(model.updateEqualizer(CustomEq(2, 0, 50, 100)))
        assertEquals(initial, model.uiState.value)
        model.activateDemoMode()
        assertTrue(model.setName("Demo pair"))
        model.setATTCharacteristicValue(ATTHandles.LOUD_SOUND_REDUCTION, byteArrayOf())
        assertTrue(model.uiState.value.loudSoundReductionEnabled)
        model.setATTCharacteristicValue(ATTHandles.LOUD_SOUND_REDUCTION, byteArrayOf(0))
        assertFalse(model.uiState.value.loudSoundReductionEnabled)
        model.setAutomaticEarDetectionEnabled(false)
        assertEquals("Demo pair", model.uiState.value.deviceName)
        assertFalse(model.uiState.value.automaticEarDetectionEnabled)
    }

    @Test fun chargingAndEstimateChangesRefreshEvenAtTheSameLevel() {
        val original = BLEManager.AirPodsStatus("sample", leftBattery = 50, rightBattery = 60, caseBattery = 70)
        assertFalse(original.copy(lidOpen = true).batteryChangedFrom(original))
        assertTrue(original.copy(isLeftCharging = true).batteryChangedFrom(original))
        assertTrue(original.copy(isRightCharging = true).batteryChangedFrom(original))
        assertTrue(original.copy(isCaseCharging = true).batteryChangedFrom(original))
        assertTrue(original.copy(caseBatteryEstimated = false).batteryChangedFrom(original))
    }

    @Test fun caseReportsExpireAndCannotCrossPairsOrUseFutureReadings() {
        val first = me.kavishdevar.librepods.data.CaseBatterySnapshot().startSession("one")
            .receiveDirect(demoState.battery, 1000L)
        assertNull(first.current(999L))
        assertEquals(76, first.current(30999L)?.level)
        assertNull(first.current(31000L))
        val nearby = first.receiveNearby("one", 35, false, false, 32000L)
        assertEquals(nearby, nearby.receiveNearby("one", 70, true, true, 31500L))
        assertEquals(35, nearby.current(43999L)?.level)
        assertNull(nearby.current(44000L))
        assertNull(nearby.startSession("two").lastKnown)
        assertNull(nearby.startSession("one").current(32001L))
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val sample = dashboardBattery(model.uiState.value, true, false, null, false)
        assertEquals(76, sample.single { it.art == DeviceArtKind.Case }.level)
        assertNull(dashboardBattery(demoState.copy(isDemoMode = false), true, false, null, false).last().level)
    }

    @Test fun delayedPacketsCannotRollBackTheOtherBatterySource() {
        val direct = me.kavishdevar.librepods.data.CaseBatterySnapshot().startSession("one")
            .receiveDirect(demoState.battery, 2000L)
        assertEquals(direct, direct.receiveNearby("one", 12, true, false, 1800L))
        assertEquals(direct, direct.receiveDirect(emptyList(), 1900L))
        val latest = direct.receiveNearby("one", 42, true, false, 3000L)
        assertEquals(latest, latest.receiveDirect(demoState.battery, 2500L))
        val reconnected = latest.startSession("one")
        assertEquals(reconnected, reconnected.receiveNearby("one", 24, false, false, 2800L))
        assertEquals(42, reconnected.lastKnown?.level)
        assertEquals(24, reconnected.receiveNearby("one", 24, false, false, 3500L).lastKnown?.level)
    }

    @Test fun verifiedSignalRejectsWrongDeviceDelayedAndFutureReadings() {
        val signal = BLEManager.Signal("one", -64, 100L)
        assertEquals(-64, signal.reading("one", 12_099L))
        assertNull(signal.reading("two", 101L))
        assertNull(signal.reading("one", 99L))
        assertNull(signal.reading("one", 12_100L))
        assertNull(signal.copy(rssi = 127).reading("one", 100L))
    }

    @Test fun demoPairSwitchKeepsProfilesSeparateAndNeverReportsRealSignal() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val buds = model.uiState.value
        val max = model.demoDevices().single { it.isHeadphones() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                AppNavGraph(backStack = stack, airPodsViewModel = model)
            }
        }
        compose.runOnIdle { assertTrue(ListeningProfile.Focus.applyTo(model)) }
        fun select(name: String) {
            compose.onNodeWithContentDescription(context.getString(R.string.devices_title)).performClick()
            compose.onNodeWithText(name).performScrollTo().performClick()
            compose.runOnIdle { assertEquals(listOf(Screen.Dashboard), stack.toList()) }
        }
        select(max.deviceName)
        compose.runOnIdle {
            assertTrue(model.uiState.value.isHeadphones())
            assertFalse(ListeningProfile.Commute.applyTo(model))
            assertTrue(ListeningProfile.Voices.applyTo(model))
            assertNull(model.nearbySignal())
        }
        select(buds.deviceName)
        compose.runOnIdle {
            assertTrue(ListeningProfile.Focus.matches(model.uiState.value))
            assertTrue(ListeningProfile.Voices.matches(model.demoDevices().single { it.isHeadphones() }))
            model.setDemoMode(false)
            assertTrue(model.demoDevices().isEmpty())
        }
    }

    @Test fun settingsSearchFindsDevicesAndHandlesEmptyResults() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.AppSettings)
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true) {
                me.kavishdevar.librepods.presentation.navigation.NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        compose.onNode(hasSetTextAction()).performTextReplacement("no-such-setting")
        compose.onNodeWithText(context.getString(R.string.scene_none)).assertExists()
        val title = context.getString(R.string.devices_title)
        compose.onNode(hasSetTextAction()).performTextReplacement(title)
        compose.onNode(hasText(title) and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Screen.Devices, stack.last()) }
    }

    @Test fun dockRestoresSearchAndScrollWithoutDuplicatingDestinations() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                me.kavishdevar.librepods.presentation.navigation.NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        fun tab(label: Int) = compose.onNode(hasText(context.getString(label)) and isSelectable()).performClick()
        tab(R.string.settings)
        val query = context.getString(R.string.scene_title)
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement(query)
        field.performImeAction()
        val lastScene = compose.onNodeWithText(context.getString(R.string.scene_crescent))
        lastScene.performScrollTo().assertIsDisplayed()
        tab(R.string.andpop_sound)
        compose.onNodeWithText(context.getString(R.string.tool_voices)).performScrollTo()
        tab(R.string.settings)
        lastScene.assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performScrollTo().assertTextContains(query)
        compose.onNodeWithContentDescription(context.getString(R.string.scene_clear_search)).performClick()
        compose.onNodeWithText(context.getString(R.string.andpop_appearance)).assertIsDisplayed()
        tab(R.string.andpop_sound)
        compose.onNodeWithText(context.getString(R.string.tool_voices)).assertIsDisplayed()
        tab(R.string.tool_device)
        compose.runOnIdle { assertEquals(listOf(Screen.Dashboard), stack.toList()) }
    }

    @Test fun soundOpensEqualizerAndAccessibleSlidersUpdateResetAndDisable() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.Sound)
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true) {
                me.kavishdevar.librepods.presentation.navigation.NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        fun tap(id: Int) = compose.onNodeWithText(context.getString(id)).performScrollTo().performClick()
        tap(R.string.equalizer)
        tap(R.string.custom)
        val bands = listOf(R.string.andpop_eq_low, R.string.andpop_eq_mid, R.string.andpop_eq_high)
        for ((i, label) in bands.withIndex()) {
            compose.onNodeWithContentDescription(context.getString(label)).performScrollTo()
                .assertHeightIsAtLeast(48.dp)
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) {
                    it((i + 3).toFloat())
                }
        }
        compose.runOnIdle {
            val eq = model.uiState.value.customEq
            assertTrue(eq.isEnabled())
            assertEquals(listOf(3, 4, 5), listOf(eq.low, eq.mid, eq.high).map(::eqStepFromValue))
        }
        tap(R.string.reset)
        compose.runOnIdle {
            val eq = model.uiState.value.customEq
            assertEquals(listOf(50, 50, 50), listOf(eq.low, eq.mid, eq.high))
        }
        tap(R.string.recommended)
        compose.onNodeWithContentDescription(context.getString(R.string.andpop_eq_low)).assertDoesNotExist()
        compose.runOnIdle { assertFalse(model.uiState.value.customEq.isEnabled()) }
    }

    @Test fun rejectedEqualizerWriteRestoresAllThreeBandsAfterAdjustAndReset() {
        val state = demoState.copy(customEq = CustomEq(2, 0, 50, 100))
        var attempts = 0
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                EqualizerScreen(state, {}, { _, _, _ -> attempts++; false })
            }
        }
        fun band(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
        fun verify() {
            val labels = listOf(R.string.andpop_eq_low, R.string.andpop_eq_mid, R.string.andpop_eq_high)
            labels.zip(listOf(0, 50, 100)).forEach { (label, raw) ->
                val info = band(label).fetchSemanticsNode()
                    .config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo]
                assertEquals(eqStepFromValue(raw).toFloat(), info.current, .001f)
            }
        }
        band(R.string.andpop_eq_mid).performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(4f) }
        verify()
        compose.onNodeWithText(context.getString(R.string.reset)).performScrollTo().performClick()
        verify()
        compose.runOnIdle { assertEquals(2, attempts) }
    }

    @Test fun licensesRemainAvailableThroughPrivacyOnly() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.AppSettings)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                AppNavGraph(backStack = stack, airPodsViewModel = model)
            }
        }
        fun text(label: Int) = compose.onNodeWithText(context.getString(label))
        text(R.string.andpop_credits).assertDoesNotExist()
        text(R.string.open_source_licenses).assertDoesNotExist()
        text(R.string.andpop_privacy).performScrollTo().performClick()
        text(R.string.open_source_licenses).performScrollTo().performClick()
        text(R.string.andpop_credits).assertIsDisplayed()
    }

    @Test fun findPulseFoundAndResetDoNotSimulateDistance() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.Find)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                me.kavishdevar.librepods.presentation.navigation.NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        fun tap(label: Int) = compose.onNodeWithText(context.getString(label)).performScrollTo().performClick()
        tap(R.string.tool_pulse)
        tap(R.string.tool_stop_pulse)
        tap(R.string.tool_mark)
        compose.onNodeWithText(context.getString(R.string.tool_found)).assertExists()
        tap(R.string.tool_again)
        compose.onNodeWithText(context.getString(R.string.tool_no_signal)).assertExists()
        assertNull(model.nearbySignal())
    }

    @Test fun selectedBudCarriesIntoHistoryAndBothPeriodsClearTheSystemBars() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true) {
                me.kavishdevar.librepods.presentation.navigation.NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        text(R.string.andpop_right).performScrollTo().performClick().assertIsSelected()
        text(R.string.tool_history).performScrollTo().performClick()
        text(R.string.andpop_right).assertIsSelected()
        text(R.string.tool_device).assertDoesNotExist()
        text(R.string.tool_week).performClick().assertIsSelected()
        text(R.string.andpop_case).performClick().assertIsSelected()
        // The demo pair includes a case packet. The chart and lowest value both show it.
        compose.onAllNodesWithText(context.getString(R.string.andpop_percent_value, 76)).assertCountEquals(2)
        text(R.string.tool_lowest).performScrollTo().assertIsDisplayed()
        text(R.string.tool_today).performScrollTo().performClick().assertIsSelected()
        text(R.string.tool_demo_history).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        text(R.string.tool_device).assertIsSelected()
        text(R.string.tool_restore_buds).performScrollTo().performClick()
        text(R.string.andpop_right).assertIsNotSelected()
    }

    @Test fun emptyCaseHistoryShowsNoReadingsInBothPeriods() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.History)
        val empty = ListeningStore(null, "empty")
        compose.setContent {
            LibrePodsTheme(darkTheme = false, m3eEnabled = true) {
                AppNavGraph(backStack = stack, airPodsViewModel = model, listeningStore = empty)
            }
        }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        text(R.string.andpop_case).performClick().assertIsSelected()
        text(R.string.tool_no_history).assertIsDisplayed()
        text(R.string.tool_week).performClick().assertIsSelected()
        text(R.string.tool_no_history).assertIsDisplayed()
        text(R.string.tool_lowest).assertDoesNotExist()
    }

    @Test fun routineEditorBackRunToggleAndDelete() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard, Screen.Routines)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                me.kavishdevar.librepods.presentation.navigation.NavigationRoot(backStack = stack, airPodsViewModel = model)
            }
        }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        fun click(id: Int) = text(id).performScrollTo().performClick()
        click(R.string.tool_add)
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        text(R.string.tool_test).assertExists()
        click(R.string.tool_add)
        text(R.string.andpop_save).assertIsNotEnabled()
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("Study")
        field.performImeAction()
        field.assertIsNotFocused()
        text(R.string.andpop_save).performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        field.assertDoesNotExist()
        compose.onNodeWithText("Study").performScrollTo().assertIsDisplayed()
        click(R.string.tool_run)
        compose.runOnIdle { assertTrue(ListeningProfile.Focus.matches(model.uiState.value)) }
        click(R.string.tool_enabled)
        text(R.string.tool_enabled).assertIsOff()
        compose.onNodeWithText("Study").performScrollTo().performClick()
        click(R.string.tool_delete)
        compose.onNode(hasText(context.getString(R.string.tool_delete)) and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Study").assertDoesNotExist()
    }

    @Test fun galleryHasNineImagesAndZoomCoversBothOrientations() {
        val builtIn = Scene.entries.filter { it != Scene.Photo }
        assertEquals(9, builtIn.map { it.photo }.distinct().size)
        builtIn.forEach { assertNotNull(context.getDrawable(it.photo)) }
        val bitmap = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        assertEquals(100f to 0f, overscan(bitmap, 100f, 200f, 1f))
        assertEquals(0f to 50f, overscan(bitmap, 300f, 100f, 1f))
        assertEquals(150f to 150f, overscan(bitmap, 300f, 100f, 2f))
    }

    @Test fun systemActionsRecheckConnectionAndSupportedModes() {
        val modes = me.kavishdevar.librepods.data.ListeningModeCycle
        val all = setOf(Capability.LISTENING_MODE, Capability.ADAPTIVE_AUDIO)
        assertTrue(modes.supported(false, all, true).isEmpty())
        assertTrue(modes.supported(true, emptySet(), true).isEmpty())
        assertEquals(listOf(3, 2), modes.supported(true, setOf(Capability.LISTENING_MODE), false))
        assertEquals(listOf(1, 3, 4, 2), modes.supported(true, all, true))
    }

    @Test fun profilesReflectDeviceStateAndRespectCapabilities() {
        val model = AirPodsViewModel()
        assertFalse(ListeningProfile.Focus.applyTo(model))
        model.activateDemoMode()
        for (profile in ListeningProfile.entries) {
            assertTrue(profile.applyTo(model))
            val state = model.uiState.value
            assertEquals(listOf(profile), ListeningProfile.entries.filter { it.matches(state) })
            assertEquals(profile.conversation, state.conversationEnabled())
        }
        model.setCustomEq(100, 100, 100)
        assertFalse(ListeningProfile.Voices.matches(model.uiState.value))
        val max = demoState.copy(capabilities = setOf(Capability.LISTENING_MODE))
        assertFalse(ListeningProfile.Commute.supported(max))
        assertTrue(ListeningProfile.Focus.supported(max))
        assertNull(model.nearbySignal())
    }

    @Test fun historySkipsMissingAndStaleSamplesAndGroupsByQuarterHour() {
        val store = ListeningStore(null, "demo")
        val item = DashboardBattery(DeviceArtKind.Case, R.string.andpop_case, 72, false, estimated = true)
        store.record(listOf(item.copy(lastSeen = true), item.copy(level = null)), 1L)
        assertTrue(store.readings(item.art).isEmpty())
        store.record(listOf(item), 2L)
        store.record(listOf(item.copy(level = 70)), 3L)
        store.record(listOf(item.copy(level = 69)), 900_000L)
        assertEquals(listOf(Reading(3L, 70, true), Reading(900_000L, 69, true)), store.readings(item.art))
        assertTrue(store.readings(DeviceArtKind.Left).isEmpty())
        store.record(listOf(item), 8 * 86_400_000L)
        assertEquals(1, store.readings(item.art).size)
    }

    @Test fun rulesAreScopedAndRunOnlyOncePerMatchingMinute() {
        val prefs = context.getSharedPreferences("listening_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val monday = LocalDateTime.of(2026, 12, 7, 8, 15)
        val rule = Routine("Morning", 495, 31, ListeningProfile.Commute, true)
        assertFalse(rule.matches(5, 495))
        assertFalse(rule.copy(enabled = false).matches(0, 495))
        assertTrue(rule.overlaps(rule.copy(days = 1)))
        assertFalse(rule.overlaps(rule.copy(days = 96)))
        ListeningStore(prefs, "first").save(listOf(rule))
        assertTrue(ListeningStore(prefs, "second").routines.isEmpty())
        val restored = ListeningStore(prefs, "first")
        assertEquals(listOf(rule), restored.routines)
        val calls = mutableListOf<ListeningProfile>()
        restored.runDue(monday.minusMinutes(1)) { calls.add(it) }
        restored.runDue(monday) { calls.add(it) }
        ListeningStore(prefs, "first").runDue(monday.plusSeconds(30)) { calls.add(it) }
        assertEquals(listOf(ListeningProfile.Commute), calls)
    }

    @Test fun soundTabAppliesProfileAndDisconnectReturnsToDevice() {
        val model = AirPodsViewModel().apply { activateDemoMode() }
        val stack = mutableStateListOf<Screen>(Screen.Dashboard)
        compose.setContent {
            LibrePodsTheme(darkTheme = true, m3eEnabled = true) {
                AppNavGraph(backStack = stack, airPodsViewModel = model)
            }
        }
        compose.onNodeWithText(context.getString(R.string.andpop_sound)).performClick()
        compose.onNodeWithText(context.getString(R.string.tool_focus)).performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle {
            assertEquals(listOf(Screen.Dashboard, Screen.Sound), stack.toList())
            assertTrue(ListeningProfile.Focus.matches(model.uiState.value))
            model.setDemoMode(false)
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(Screen.Dashboard), stack.toList()) }
        compose.onNodeWithText(context.getString(R.string.andpop_sound)).assertDoesNotExist()
    }
}
