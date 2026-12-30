package com.padcontrol.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.padcontrol.app.PadControlApp
import com.padcontrol.app.engine.PadRuntimeBus
import com.padcontrol.app.engine.ServiceCommand
import com.padcontrol.app.model.AppSettings
import com.padcontrol.app.model.CalibrationConfig
import com.padcontrol.app.model.CursorConfig
import com.padcontrol.app.model.DefaultMappings
import com.padcontrol.app.model.LiveGamepadState
import com.padcontrol.app.model.PadAction
import com.padcontrol.app.model.PadButton
import com.padcontrol.app.model.StickRole
import com.padcontrol.app.model.TouchProfile
import com.padcontrol.app.model.WorkMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel : ViewModel() {

    private val repo = PadControlApp.instance.repository

    val liveState: StateFlow<LiveGamepadState> = PadRuntimeBus.liveState

    val appSettings: StateFlow<AppSettings> = repo.appSettingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val cursorConfig: StateFlow<CursorConfig> = repo.cursorConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CursorConfig())

    val buttonMap: StateFlow<Map<PadButton, PadAction>> = repo.buttonMapFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultMappings.defaultButtonMap())

    val touchProfiles: StateFlow<List<TouchProfile>> = repo.touchProfilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultMappings.defaultTouchProfiles())

    val calibration: StateFlow<CalibrationConfig> = repo.calibrationFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalibrationConfig())

    fun setMappingEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(mappingEnabled = enabled) } }
    }

    fun setWorkMode(mode: WorkMode) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(workMode = mode) } }
    }

    fun setActiveProfile(profileId: String) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(activeProfileId = profileId) } }
    }

    fun setAutoSwitchByApp(enabled: Boolean) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(autoSwitchProfileByApp = enabled) } }
    }

    fun setBootAutoPrompt(enabled: Boolean) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(bootAutoPrompt = enabled) } }
    }

    fun setDarkThemeMode(mode: Int) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(darkThemeMode = mode) } }
    }

    fun setDpadCursorFallback(enabled: Boolean) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(dpadCursorFallback = enabled) } }
    }

    fun setLeftStickRole(role: StickRole) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(leftStickRole = role) } }
    }

    fun setRightStickRole(role: StickRole) {
        viewModelScope.launch { repo.updateAppSettings { it.copy(rightStickRole = role) } }
    }

    fun setUseRootJoystick(enabled: Boolean) {
        viewModelScope.launch {
            repo.updateAppSettings {
                it.copy(
                    useRootJoystick = enabled,
                    // 开启 Root 满血双摇杆后，自动关闭十字键代替控鼠，让十字键恢复翻页/滑动
                    dpadCursorFallback = if (enabled) false else it.dpadCursorFallback
                )
            }
        }
    }

    fun updateCursorConfig(transform: (CursorConfig) -> CursorConfig) {
        viewModelScope.launch { repo.updateCursorConfig(transform) }
    }

    fun resetCursorConfig() {
        viewModelScope.launch { repo.resetCursorConfig() }
    }

    fun updateButtonAction(button: PadButton, action: PadAction) {
        viewModelScope.launch { repo.updateButtonAction(button, action) }
    }

    fun resetButtonMap() {
        viewModelScope.launch { repo.resetButtonMap() }
    }

    fun addTouchProfile(name: String, pkg: String) {
        val id = "prof_${System.currentTimeMillis()}"
        viewModelScope.launch {
            repo.upsertTouchProfile(TouchProfile(id = id, name = name, packageName = pkg))
            repo.updateAppSettings { it.copy(activeProfileId = id) }
        }
    }

    fun deleteTouchProfile(profileId: String) {
        viewModelScope.launch {
            repo.deleteTouchProfile(profileId)
            if (appSettings.value.activeProfileId == profileId) {
                repo.updateAppSettings { it.copy(activeProfileId = "default") }
            }
        }
    }

    fun calibrateCenterFromCurrent() {
        val raw = liveState.value.rawAxes
        val lx = raw["AXIS_X"] ?: 0f
        val ly = raw["AXIS_Y"] ?: 0f
        val swap = calibration.value.swapRightStickAxes
        val rx = if (swap) (raw["AXIS_RX"] ?: 0f) else (raw["AXIS_Z"] ?: 0f)
        val ry = if (swap) (raw["AXIS_RY"] ?: 0f) else (raw["AXIS_RZ"] ?: 0f)
        viewModelScope.launch {
            repo.updateCalibration {
                it.copy(leftOffsetX = lx, leftOffsetY = ly, rightOffsetX = rx, rightOffsetY = ry)
            }
        }
    }

    fun updateCalibration(transform: (CalibrationConfig) -> CalibrationConfig) {
        viewModelScope.launch { repo.updateCalibration(transform) }
    }

    fun resetCalibration() {
        viewModelScope.launch { repo.updateCalibration { CalibrationConfig() } }
    }

    fun sendServiceCommand(cmd: ServiceCommand) {
        PadRuntimeBus.sendCommand(cmd)
    }

    suspend fun exportJson(): String = repo.exportAllToJson()

    suspend fun importJson(json: String): Result<Unit> = repo.importAllFromJson(json)

    fun resetAllData() {
        viewModelScope.launch { repo.resetAll() }
    }
}
