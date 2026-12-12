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

package me.kavishdevar.librepods.presentation.viewmodel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.bluetooth.AACPManager
import me.kavishdevar.librepods.bluetooth.AACPManager.Companion.ControlCommandIdentifiers
import me.kavishdevar.librepods.bluetooth.ATTCCCDHandles
import me.kavishdevar.librepods.bluetooth.ATTHandles
import me.kavishdevar.librepods.bluetooth.BluetoothConnectionManager
import me.kavishdevar.librepods.data.AirPodsInstance
import me.kavishdevar.librepods.data.AirPodsModels
import me.kavishdevar.librepods.data.AirPodsNotifications
import me.kavishdevar.librepods.data.Battery
import me.kavishdevar.librepods.data.BatteryComponent
import me.kavishdevar.librepods.data.BatteryStatus
import me.kavishdevar.librepods.data.Capability
import me.kavishdevar.librepods.data.CaseBatterySnapshot
import me.kavishdevar.librepods.data.ControlCommandRepository
import me.kavishdevar.librepods.data.CustomEq
import me.kavishdevar.librepods.data.StemAction
import me.kavishdevar.librepods.data.XposedRemotePrefProvider
import me.kavishdevar.librepods.services.AirPodsService

@Suppress("ArrayInDataClass")
data class AirPodsUiState(
    val deviceName: String = "AirPods",

    val isLocallyConnected: Boolean = false,

    val instance: AirPodsInstance? = null,
    val capabilities: Set<Capability> = emptySet(),

    val controlStates: Map<ControlCommandIdentifiers, ByteArray> = emptyMap(),
    val offListeningMode: Boolean = true,

    val battery: List<Battery> = emptyList(),
    val caseBattery: CaseBatterySnapshot = CaseBatterySnapshot(),
    val ancMode: Int = 3,

    val modelName: String = "",
    val actualModel: String = "",
    val serialNumbers: List<String> = emptyList(),
    val version1: String = "",
    val version2: String = "",
    val version3: String = "",

    val headTrackingActive: Boolean = false,
    val headGesturesEnabled: Boolean = true,

    val eqData: FloatArray = floatArrayOf(),

    val automaticEarDetectionEnabled: Boolean = true,
    val automaticConnectionEnabled: Boolean = true,

    val leftAction: StemAction = StemAction.CYCLE_NOISE_CONTROL_MODES,
    val rightAction: StemAction = StemAction.CYCLE_NOISE_CONTROL_MODES,

    val loudSoundReductionEnabled: Boolean = false,
    val transparencyData: ByteArray = byteArrayOf(),
    val hearingAidData: ByteArray = byteArrayOf(),

    val isPremium: Boolean = true,
    val vendorIdHook: Boolean = false,

    val dynamicEndOfCharge: Boolean = false,

    val connectionSuccessful: Boolean = false,
    val isDemoMode: Boolean = false,

    val customEq: CustomEq = CustomEq(1, 50, 50, 50) // disabled
)

val demoInstance = AirPodsInstance(
    name = "[DEMO] AirPods Pro",
    model = AirPodsModels.getModelByModelNumber("A3064")!!,
    actualModelNumber = "A3064",
    serialNumber = "JXF9Q94A40",
    leftSerialNumber = "L-DEMO",
    rightSerialNumber = "R-DEMO",
    version1 = "90.3388000000000000.1786",
    version2 = "90.3388000000000000.1786",
    version3 = "9441861",
)

val demoState = AirPodsUiState(
    deviceName = demoInstance.name,
    instance = demoInstance,

    isLocallyConnected = true,

    capabilities = demoInstance.model.capabilities,

    battery = listOf(
        Battery(BatteryComponent.LEFT, 80, BatteryStatus.OPTIMIZED_CHARGING),
        Battery(BatteryComponent.RIGHT, 18, BatteryStatus.CHARGING),
        Battery(BatteryComponent.CASE, 76, BatteryStatus.NOT_CHARGING)
    ),

    ancMode = 3,
    offListeningMode = false,

    modelName = demoInstance.model.displayName,
    actualModel = demoInstance.actualModelNumber,
    serialNumbers =  listOf(
        demoInstance.serialNumber?: "",
        demoInstance.leftSerialNumber?: "",
        demoInstance.rightSerialNumber?: ""
    ),

    version1 = demoInstance.version1?: "",
    version2 = demoInstance.version2?: "",
    version3 = demoInstance.version3?: "",

    headTrackingActive = true,
    headGesturesEnabled = true,

    automaticEarDetectionEnabled = true,
    automaticConnectionEnabled = true,

    leftAction = StemAction.CYCLE_NOISE_CONTROL_MODES,
    rightAction = StemAction.DIGITAL_ASSISTANT,

    loudSoundReductionEnabled = true,

    isPremium = true,
    vendorIdHook = true,

    dynamicEndOfCharge = true,

    customEq = CustomEq(state = 2, low = 65, mid = 50, high = 70),

    controlStates = mapOf(
        ControlCommandIdentifiers.CONVERSATION_DETECT_CONFIG to byteArrayOf(0x01),
        ControlCommandIdentifiers.STEM_CONFIG to byteArrayOf(0x00),
        ControlCommandIdentifiers.CLICK_HOLD_INTERVAL to byteArrayOf(0x00),
        ControlCommandIdentifiers.DOUBLE_CLICK_INTERVAL to byteArrayOf(0x00),
        ControlCommandIdentifiers.VOLUME_SWIPE_INTERVAL to byteArrayOf(0x00),
        ControlCommandIdentifiers.VOLUME_SWIPE_MODE to byteArrayOf(0x01),
        ControlCommandIdentifiers.CALL_MANAGEMENT_CONFIG to byteArrayOf(0x00, 0x03),
        ControlCommandIdentifiers.CHIME_VOLUME to byteArrayOf(0x46, 0x50),
        ControlCommandIdentifiers.ADAPTIVE_VOLUME_CONFIG to byteArrayOf(0x01),
        ControlCommandIdentifiers.HEARING_AID to byteArrayOf(0x01, 0x02),
        ControlCommandIdentifiers.HPS_GAIN_SWIPE to byteArrayOf(0x01),
        ControlCommandIdentifiers.HEARING_ASSIST_CONFIG to byteArrayOf(0x02),
        ControlCommandIdentifiers.HRM_STATE to byteArrayOf(0x01),
        ControlCommandIdentifiers.AUTO_ANC_STRENGTH to byteArrayOf(0x45),
        ControlCommandIdentifiers.ONE_BUD_ANC_MODE to byteArrayOf(0x01),
        ControlCommandIdentifiers.SLEEP_DETECTION_CONFIG to byteArrayOf(0x01),
        ControlCommandIdentifiers.PPE_TOGGLE_CONFIG to byteArrayOf(0x01),
        ControlCommandIdentifiers.PPE_CAP_LEVEL_CONFIG to byteArrayOf(0x52),
        ControlCommandIdentifiers.DYNAMIC_END_OF_CHARGE to byteArrayOf(0x01),
        ControlCommandIdentifiers.LISTENING_MODE_CONFIGS to byteArrayOf(0x0e),
        ControlCommandIdentifiers.LISTENING_MODE to byteArrayOf(0x04)
    )
)

class AirPodsViewModel(

) : ViewModel() {
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var appContext: Context
    private lateinit var service: AirPodsService
    private lateinit var controlRepo: ControlCommandRepository

    var isReady by mutableStateOf(false)
        private set

    fun init(service: AirPodsService, controlRepo: ControlCommandRepository, sharedPreferences: SharedPreferences, appContext: Context) {
        if (isReady && this.service === service) return
        if (isReady) detachService()
        this.service = service
        this.controlRepo = controlRepo
        this.sharedPreferences = sharedPreferences
        this.appContext = appContext

        val preview = _uiState.value.takeIf { isDemoMode }
        observeBroadcasts()
        loadName()
        loadInstance()
        loadSharedPreferences()
        observeAACP()
        loadCurrentStatus()
        loadEq()
        observeATT()
        loadATT()
        observeSharedPreferences()
        caseBatteryJob = viewModelScope.launch {
            service.caseBattery.collect { snapshot ->
                if (!isDemoMode) _uiState.update { it.copy(caseBattery = snapshot) }
            }
        }
        if (preview != null) _uiState.value = preview
        isReady = true
    }

    private val _uiState = MutableStateFlow(AirPodsUiState())

    val uiState: StateFlow<AirPodsUiState> = _uiState

    @Volatile private var isDemoMode = false
    private val demoPairs = mutableMapOf<String, AirPodsUiState>()

    internal fun demoDevices(): List<AirPodsUiState> {
        if (!isDemoMode) return emptyList()
        val active = uiState.value
        return demoPairs.map { (number, sample) -> if (number == active.actualModel) active else sample }
    }

    internal fun chooseDemoDevice(number: String) {
        if (!isDemoMode) return
        val active = uiState.value
        if (active.actualModel == number) return
        val next = demoPairs[number] ?: return
        demoPairs[active.actualModel] = active
        _uiState.value = next
    }

    private fun startDemo() {
        val pro = requireNotNull(AirPodsModels.getModelByModelNumber("A3047"))
        val buds = demoState.copy(isDemoMode = true, actualModel = "A3047", modelName = pro.displayName,
            instance = demoInstance.copy(model = pro, actualModelNumber = "A3047"), capabilities = pro.capabilities)
        val max = requireNotNull(AirPodsModels.getModelByModelNumber("A3184"))
        val title = "[DEMO] " + max.displayName
        demoPairs[buds.actualModel] = buds
        demoPairs["A3184"] = buds.copy(
            deviceName = title, modelName = max.displayName, actualModel = "A3184",
            instance = demoInstance.copy(model = max, name = title, actualModelNumber = "A3184",
                leftSerialNumber = null, rightSerialNumber = null),
            capabilities = max.capabilities, serialNumbers = emptyList(),
            battery = listOf(Battery(BatteryComponent.HEADPHONES, 68, BatteryStatus.NOT_CHARGING)),
            controlStates = mapOf(ControlCommandIdentifiers.LISTENING_MODE to byteArrayOf(2)),
            customEq = CustomEq(1, 50, 50, 50),
        )
        _uiState.value = buds
    }

    private val listeners =
        mutableMapOf<ControlCommandIdentifiers, AACPManager.ControlCommandListener>()

    private val xposedRemotePref = XposedRemotePrefProvider.create()

    private lateinit var broadcastReceiver: BroadcastReceiver
    private var settingsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var caseBatteryJob: kotlinx.coroutines.Job? = null

//    private val _cameraAction = MutableStateFlow(
//        sharedPreferences.getString("camera_action", null)
//            ?.let { value -> AACPManager.Companion.StemPressType.entries.find { it.name == value } })
//
//    val cameraAction: StateFlow<AACPManager.Companion.StemPressType?> = _cameraAction
//
//    fun setCameraAction(action: AACPManager.Companion.StemPressType?) {
//        sharedPreferences.edit {
//            if (action == null) remove("camera_action")
//            else putString("camera_action", action.name)
//        }
//        _cameraAction.value = action
//    }

    fun setCustomEq(low: Int, mid: Int, high: Int) {
        updateEqualizer(_uiState.value.customEq.copy(low = low, mid = mid, high = high))
    }

    internal fun updateEqualizer(updatedEq: CustomEq): Boolean {
        val (_, low, mid, high) = updatedEq
        require(low in 0..100)
        require(mid in 0..100)
        require(high in 0..100)
        if (!isDemoMode && (!isReady || !service.aacpManager.sendCustomEqPacket(updatedEq))) return writeFailed()
        _uiState.update { it.copy(customEq = updatedEq) }
        return true
    }

    fun setCustomEqEnabled(enabled: Boolean) {
        val updated = _uiState.value.customEq.copy(state = if (enabled) 2 else 1)
        updateEqualizer(updated)
    }

    internal fun nearbySignal(): Int? {
        if (!isReady || isDemoMode) return null
        val address = _uiState.value.caseBattery.deviceAddress ?: return null
        return service.bleManager.signalFor(address)
    }

    override fun onCleared() {
        detachService()
    }

    fun detachService() {
        if (!isReady) return
        listeners.forEach { (id, listener) ->
            controlRepo.remove(id, listener)
        }
        listeners.clear()
        settingsListener?.let(sharedPreferences::unregisterOnSharedPreferenceChangeListener)
        settingsListener = null
        caseBatteryJob?.cancel()
        caseBatteryJob = null
        service.aacpManager.customEqCallback = null
        service.attManager.setOnNotificationReceived(null)
        attLoad?.cancel()
        appContext.unregisterReceiver(broadcastReceiver)
        isReady = false
        if (!isDemoMode) _uiState.update {
            it.copy(isLocallyConnected = false, battery = emptyList(), caseBattery = CaseBatterySnapshot(),
                loudSoundReductionEnabled = false, hearingAidData = byteArrayOf(), transparencyData = byteArrayOf(),
                controlStates = emptyMap(), customEq = CustomEq(1, 50, 50, 50))
        }
    }

    private fun loadName() {
        val name = sharedPreferences.getString("name", "AirPods Pro")!!
        _uiState.update { it.copy(deviceName = name) }
    }

    private fun observeSharedPreferences() {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (isDemoMode) return@OnSharedPreferenceChangeListener
            when (key) {
                "name" -> loadName()
                "off_listening_mode", "automatic_ear_detection", "automatic_connection_ctrl_cmd",
                "head_gestures", "left_long_press_action", "right_long_press_action",
                "dynamic_end_of_charge", "connection_successful" -> loadSharedPreferences()
            }
        }
        settingsListener = listener
        sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun observeBroadcasts() {
        broadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                if (!isDemoMode) when (action) {
                    AirPodsNotifications.AIRPODS_L2CAP_CONNECTED -> {
                        // A2DP discovery and the ready socket share this broadcast action.
                        // Only expose controls after the local command socket has connected.
                        if (BluetoothConnectionManager.aacpSocket?.isConnected == true) {
                            loadCurrentStatus()
                            loadEq()
                            loadInstance()
                            loadATT()
                        }
                    }

                    AirPodsNotifications.AIRPODS_DISCONNECTED -> {
                        attLoad?.cancel()
                        _uiState.update {
                            it.copy(isLocallyConnected = false, battery = emptyList(), controlStates = emptyMap(),
                                loudSoundReductionEnabled = false, hearingAidData = byteArrayOf(), transparencyData = byteArrayOf(),
                                customEq = CustomEq(1, 50, 50, 50))
                        }
                    }

                    AirPodsNotifications.BATTERY_DATA -> {
                        _uiState.update {
                            if (it.isLocallyConnected) it.copy(battery = service.getBattery()) else it
                        }
                    }

                    AirPodsNotifications.EQ_DATA -> {
                        val data = intent.getFloatArrayExtra("eqData") ?: floatArrayOf()

                        _uiState.update {
                            it.copy(eqData = data)
                        }
                    }

                    AirPodsNotifications.AIRPODS_INFORMATION_UPDATED -> {
                        loadInstance()
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(AirPodsNotifications.AIRPODS_CONNECTED)
            addAction(AirPodsNotifications.AIRPODS_DISCONNECTED)
            addAction(AirPodsNotifications.BATTERY_DATA)
            addAction(AirPodsNotifications.EQ_DATA)
            addAction(AirPodsNotifications.AIRPODS_INFORMATION_UPDATED)
        }

        appContext.registerReceiver(
            broadcastReceiver, filter, Context.RECEIVER_NOT_EXPORTED
        )
    }

    fun setControlCommandValue(
        identifier: ControlCommandIdentifiers, value: ByteArray
    ) {
        writeControl(identifier, value)
    }

    private fun writeFailed(): Boolean {
        if (isReady) Toast.makeText(appContext, me.kavishdevar.librepods.R.string.tool_send_failed, Toast.LENGTH_SHORT).show()
        return false
    }

    internal fun writeControl(identifier: ControlCommandIdentifiers, value: ByteArray): Boolean {
        if (!isDemoMode) {
            if (!isReady || !controlRepo.setValue(identifier, value)) return writeFailed()
            // Observed commands are updated synchronously by the manager. A later device
            // response must win over a provisional local value.
            if (identifier in listeners) return true
        }
        _uiState.update { it.copy(controlStates = it.controlStates + (identifier to value)) }
        return true
    }

    private fun writeSwitch(identifier: ControlCommandIdentifiers, enabled: Boolean) =
        writeControl(identifier, if (enabled) byteArrayOf(0x01) else byteArrayOf(0x02))

    fun setControlCommandBoolean(identifier: ControlCommandIdentifiers, enabled: Boolean) {
        writeSwitch(identifier, enabled)
    }

    fun setControlCommandInt(
        identifier: ControlCommandIdentifiers, value: Int
    ) {
        setControlCommandValue(identifier, byteArrayOf(value.toByte()))
    }

    fun setControlCommandByte(
        identifier: ControlCommandIdentifiers, value: Byte
    ) {
        setControlCommandValue(identifier, byteArrayOf(value))
    }

    fun observeControl(identifier: ControlCommandIdentifiers) {
        val listener = controlRepo.observe(identifier) { value ->
            _uiState.update { state ->
                val current = state.controlStates[identifier]
                if (state.isDemoMode || value.isEmpty() || current?.contentEquals(value) == true) return@update state

                if (identifier == ControlCommandIdentifiers.DYNAMIC_END_OF_CHARGE) {
                    state.copy(
                        dynamicEndOfCharge = value[0] == 0x01.toByte(),
                        controlStates = state.controlStates + (identifier to value)
                    )
                } else {
                    state.copy(
                        controlStates = state.controlStates + (identifier to value)
                    )
                }
            }
        }

        listeners[identifier] = listener
    }

    // I'm lazy, sorry.
    fun observeAACP() {
        val identifiersList = listOf(
            ControlCommandIdentifiers.MIC_MODE,
            ControlCommandIdentifiers.DOUBLE_CLICK_INTERVAL,
            ControlCommandIdentifiers.CLICK_HOLD_INTERVAL,
            ControlCommandIdentifiers.LISTENING_MODE_CONFIGS,
            ControlCommandIdentifiers.ONE_BUD_ANC_MODE,
            ControlCommandIdentifiers.LISTENING_MODE,
            ControlCommandIdentifiers.AUTO_ANSWER_MODE,
            ControlCommandIdentifiers.CHIME_VOLUME,
            ControlCommandIdentifiers.VOLUME_SWIPE_INTERVAL,
            ControlCommandIdentifiers.CALL_MANAGEMENT_CONFIG,
            ControlCommandIdentifiers.VOLUME_SWIPE_MODE,
            ControlCommandIdentifiers.ADAPTIVE_VOLUME_CONFIG,
            ControlCommandIdentifiers.CONVERSATION_DETECT_CONFIG,
            ControlCommandIdentifiers.HEARING_AID,
            ControlCommandIdentifiers.AUTO_ANC_STRENGTH,
            ControlCommandIdentifiers.HPS_GAIN_SWIPE,
            ControlCommandIdentifiers.HEARING_ASSIST_CONFIG,
            ControlCommandIdentifiers.ALLOW_OFF_OPTION,
            ControlCommandIdentifiers.STEM_CONFIG,
            ControlCommandIdentifiers.SLEEP_DETECTION_CONFIG,
            ControlCommandIdentifiers.ALLOW_AUTO_CONNECT,
            ControlCommandIdentifiers.EAR_DETECTION_CONFIG,
            ControlCommandIdentifiers.AUTOMATIC_CONNECTION_CONFIG,
            ControlCommandIdentifiers.OWNS_CONNECTION,
            ControlCommandIdentifiers.PPE_TOGGLE_CONFIG,
            ControlCommandIdentifiers.DYNAMIC_END_OF_CHARGE
        )
        for (identifier in identifiersList) {
            observeControl(identifier)
        }
        service.aacpManager.customEqCallback = { customEq ->
            _uiState.update { if (it.isDemoMode) it else it.copy(customEq = customEq) }
        }
    }

    fun loadCurrentStatus() {
        if (isDemoMode) return
        service.let { service ->
            _uiState.update {
                it.copy(
                    isLocallyConnected = BluetoothConnectionManager.aacpSocket?.isConnected == true,
                    battery = service.getBattery(),
                    caseBattery = service.caseBattery.value,
                    ancMode = controlRepo.getValue(ControlCommandIdentifiers.LISTENING_MODE)?.get(0)?.toInt() ?: 1,
                    controlStates = controlRepo.getMap()
                )
            }
        }
    }

    private fun loadSharedPreferences() {
        val offListeningModeEnabled = sharedPreferences.getBoolean("off_listening_mode", true)
        val automaticEarDetectionEnabled =
            sharedPreferences.getBoolean("automatic_ear_detection", true)
        val automaticConnectionEnabled =
            sharedPreferences.getBoolean("automatic_connection_ctrl_cmd", true)
        val headGesturesEnabled = sharedPreferences.getBoolean("head_gestures", true)
        val leftAction = StemAction.valueOf(
            sharedPreferences.getString(
                "left_long_press_action",
                "CYCLE_NOISE_CONTROL_MODES"
            ) ?: "CYCLE_NOISE_CONTROL_MODES"
        )
        val rightAction = StemAction.valueOf(
            sharedPreferences.getString(
                "right_long_press_action",
                "CYCLE_NOISE_CONTROL_MODES"
            ) ?: "CYCLE_NOISE_CONTROL_MODES"
        )
        val vendorIdHook = xposedRemotePref.getBoolean("vendor_id_hook", false)
        val dynamicEndOfCharge = sharedPreferences.getBoolean("dynamic_end_of_charge", false)

        val connectionSuccessful = sharedPreferences.getBoolean("connection_successful", false)

        _uiState.update {
            it.copy(
                offListeningMode = offListeningModeEnabled,
                automaticEarDetectionEnabled = automaticEarDetectionEnabled,
                automaticConnectionEnabled = automaticConnectionEnabled,
                headGesturesEnabled = headGesturesEnabled,
                leftAction = leftAction,
                rightAction = rightAction,
                vendorIdHook = vendorIdHook,
                dynamicEndOfCharge = dynamicEndOfCharge,
                connectionSuccessful = connectionSuccessful,
            )
        }
    }

    fun setOffListeningMode(enabled: Boolean) {
        if (!writeSwitch(ControlCommandIdentifiers.ALLOW_OFF_OPTION, enabled)) return
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putBoolean("off_listening_mode", enabled) }
        _uiState.update {
            it.copy(offListeningMode = enabled)
        }
    }

    fun setHeadGesturesEnabled(enabled: Boolean) {
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putBoolean("head_gestures", enabled) }
        _uiState.update {
            it.copy(headGesturesEnabled = enabled)
        }
    }

    fun setDynamicEndOfCharge(enabled: Boolean) {
        if (!writeSwitch(ControlCommandIdentifiers.DYNAMIC_END_OF_CHARGE, enabled)) return
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putBoolean("dynamic_end_of_charge", enabled) }
        _uiState.update {
            it.copy(dynamicEndOfCharge = enabled)
        }
    }

    private fun loadEq() {
        _uiState.update {
            it.copy(
                customEq = service.aacpManager.customEq
            )
        }
    }

    private fun loadInstance() {
        val instance = service.airpodsInstance
        if (instance == null) {
            // An unidentified device must not inherit the previous pair's controls.
            _uiState.update {
                it.copy(instance = null, capabilities = emptySet(), actualModel = "", modelName = "",
                    serialNumbers = emptyList(), version1 = "", version2 = "", version3 = "")
            }
            return
        }

        _uiState.update {
            it.copy(
                capabilities = instance.model.capabilities,
                instance = instance,
                modelName = instance.model.displayName,
                actualModel = instance.actualModelNumber,
                serialNumbers = listOf(
                    instance.serialNumber ?: "",
                    instance.leftSerialNumber ?: "",
                    instance.rightSerialNumber ?: ""
                ),
                version1 = instance.version1 ?: "",
                version2 = instance.version2 ?: "",
                version3 = instance.version3 ?: ""
            )
        }
    }

    fun refreshBattery() {
        if (!isReady || isDemoMode) return
        viewModelScope.launch(Dispatchers.IO) { service.requestBatteryUpdate() }
    }

    fun reconnectFromSavedMac() {
        if (!isReady || isDemoMode || uiState.value.isLocallyConnected) return
        try {
            service.reconnectFromSavedMac()
        } catch (_: SecurityException) {
            Toast.makeText(appContext, me.kavishdevar.librepods.R.string.devices_permission, Toast.LENGTH_LONG).show()
        }
    }

    fun setName(name: String): Boolean {
        if (!isDemoMode && (!isReady || !service.setName(name))) return writeFailed()
        _uiState.update { it.copy(deviceName = name) }
        return true
    }

    fun startHeadTracking() {
        if (!isDemoMode && isReady) service.startHeadTracking()
        _uiState.update { it.copy(headTrackingActive = true) }
    }

    fun stopHeadTracking() {
        if (!isDemoMode && isReady) service.stopHeadTracking()
        _uiState.update { it.copy(headTrackingActive = false) }
    }

    private val attAccess = Mutex()
    private var attLoad: kotlinx.coroutines.Job? = null

    private fun applyCharacteristic(handle: ATTHandles, value: ByteArray) {
        if (value.isEmpty()) return
        _uiState.update { state ->
            when (handle) {
                ATTHandles.LOUD_SOUND_REDUCTION -> state.copy(loudSoundReductionEnabled = value[0].toInt() == 1)
                ATTHandles.HEARING_AID -> state.copy(hearingAidData = value)
                ATTHandles.TRANSPARENCY -> state.copy(transparencyData = value)
            }
        }
    }

    fun setATTCharacteristicValue(handle: ATTHandles, value: ByteArray) {
        if (value.isEmpty()) return
        val data = value.copyOf()
        if (isDemoMode) return applyCharacteristic(handle, data)
        val socket = BluetoothConnectionManager.attSocket
        if (!isReady || socket == null || !_uiState.value.isLocallyConnected) {
            writeFailed()
            return
        }
        val manager = service.attManager
        fun current() = isReady && !isDemoMode && manager === service.attManager &&
            socket === BluetoothConnectionManager.attSocket && _uiState.value.isLocallyConnected
        viewModelScope.launch {
            attAccess.withLock {
                if (!current()) return@withLock
                val ok = withContext(Dispatchers.IO) { manager.writeCharacteristic(handle, data, expectedSocket = socket) }
                if (!current()) return@withLock
                if (ok) applyCharacteristic(handle, data) else writeFailed()
            }
        }
    }

    private fun loadATT() {
        attLoad?.cancel()
        if (isDemoMode) return
        val socket = BluetoothConnectionManager.attSocket ?: return
        val manager = service.attManager
        attLoad = viewModelScope.launch {
            attAccess.withLock {
                fun current() = !isDemoMode && socket === BluetoothConnectionManager.attSocket
                for (handle in listOf(ATTHandles.LOUD_SOUND_REDUCTION, ATTHandles.TRANSPARENCY, ATTHandles.HEARING_AID)) {
                    if (!current()) return@withLock
                    val data = withContext(Dispatchers.IO) { manager.getCharacteristic(handle, socket) } ?: continue
                    if (current()) applyCharacteristic(handle, data)
                }
                for (handle in listOf(ATTCCCDHandles.HEARING_AID, ATTCCCDHandles.TRANSPARENCY)) {
                    if (!current()) return@withLock
                    withContext(Dispatchers.IO) { manager.enableNotification(handle, socket) }
                }
            }
        }
    }

    private fun observeATT() {
        val manager = service.attManager
        manager.setOnNotificationReceived { id, data ->
            val handle = ATTHandles.entries.firstOrNull { it.value.toByte() == id } ?: return@setOnNotificationReceived
            val socket = BluetoothConnectionManager.attSocket ?: return@setOnNotificationReceived
            viewModelScope.launch {
                if (isReady && !isDemoMode && manager === service.attManager && socket === BluetoothConnectionManager.attSocket) {
                    applyCharacteristic(handle, data)
                }
            }
        }
    }

    fun setAutomaticEarDetectionEnabled(enabled: Boolean) {
        if (!writeSwitch(ControlCommandIdentifiers.EAR_DETECTION_CONFIG, enabled)) return
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putBoolean("automatic_ear_detection", enabled) }
        _uiState.update {
            it.copy(
                automaticEarDetectionEnabled = enabled
            )
        }
    }

    fun setAutomaticConnectionEnabled(enabled: Boolean) {
        if (!writeSwitch(ControlCommandIdentifiers.AUTOMATIC_CONNECTION_CONFIG, enabled)) return
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putBoolean("automatic_connection_ctrl_cmd", enabled) }
        _uiState.update {
            it.copy(
                automaticConnectionEnabled = enabled
            )
        }
    }

    fun activateDemoMode() = setDemoMode(true)

    fun setDemoMode(enabled: Boolean) {
        if (enabled == isDemoMode) return
        demoPairs.clear()
        isDemoMode = enabled
        if (enabled) {
            startDemo()
        } else if (isReady) {
            _uiState.update { AirPodsUiState(isDemoMode = false) }
            loadName()
            loadInstance()
            loadSharedPreferences()
            loadCurrentStatus()
            loadEq()
            loadATT()
        } else {
            _uiState.update { AirPodsUiState(isDemoMode = false) }
        }
    }

    fun sendPhoneMediaEQ(eq: FloatArray, phoneByte: Byte, mediaByte: Byte) {
        if (!isDemoMode && isReady) service.aacpManager.sendPhoneMediaEQ(eq, phoneByte, mediaByte)
    }

    fun setLongPressAction(side: String, action: StemAction) {
        val prefKey = if (side.lowercase() == "left") "left_long_press_action" else "right_long_press_action"
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putString(prefKey, action.name) }
        _uiState.update {
            if (side.lowercase() == "left") it.copy(leftAction = action) else it.copy(rightAction = action)
        }
    }

    private fun countEnabledModes(byteValue: Int): Int {
        var count = 0
        if ((byteValue and 0x01) != 0) count++
        if ((byteValue and 0x02) != 0) count++
        if ((byteValue and 0x04) != 0) count++
        if ((byteValue and 0x08) != 0) count++
        return count
    }

    fun toggleListeningMode(modeBit: Int) {
        val currentByte = uiState.value.controlStates[ControlCommandIdentifiers.LISTENING_MODE_CONFIGS]?.get(0)?.toInt() ?: 0
        val newValue = if ((currentByte and modeBit) != 0) {
            val temp = currentByte and modeBit.inv()
            if (countEnabledModes(temp) >= 2) temp else currentByte
        } else {
            currentByte or modeBit
        }
        setControlCommandByte(ControlCommandIdentifiers.LISTENING_MODE_CONFIGS, newValue.toByte())
        if (!isDemoMode && ::sharedPreferences.isInitialized) sharedPreferences.edit { putInt("long_press_byte", newValue) }
    }

    fun disconnect() {
        if (isDemoMode) {
            setDemoMode(false)
        } else if (isReady) {
            service.disconnectAirPods()
            if (::appContext.isInitialized &&
                appContext.checkSelfPermission("android.permission.BLUETOOTH_PRIVILEGED") != PackageManager.PERMISSION_GRANTED
            ) {
                Toast.makeText(
                    appContext,
                    appContext.getString(me.kavishdevar.librepods.R.string.andpop_disconnect_fallback_toast),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
}
