package com.padcontrol.app

import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import com.padcontrol.app.engine.GamepadMonitor
import com.padcontrol.app.engine.PadRuntimeBus
import com.padcontrol.app.ui.MainViewModel
import com.padcontrol.app.ui.screens.HomeScreen
import com.padcontrol.app.ui.screens.MappingScreen
import com.padcontrol.app.ui.screens.MouseSettingsScreen
import com.padcontrol.app.ui.screens.SettingsScreen
import com.padcontrol.app.ui.screens.TesterScreen
import com.padcontrol.app.ui.theme.PadControlTheme

class MainActivity : ComponentActivity() {

    private var foregroundMonitor: GamepadMonitor? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        foregroundMonitor = GamepadMonitor(
            context = this,
            onDeviceChanged = { info ->
                PadRuntimeBus.updateState { it.copy(device = info) }
            },
            onDeviceDisconnected = {}
        ).apply { start() }

        setContent {
            PadControlRoot()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        foregroundMonitor?.stop()
    }

    /**
     * 当无障碍服务尚未开启时，前台测试页依然可以直接读取 USB 手柄按键和摇杆，方便首次连接检测。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dev = event.device
        if (dev != null && foregroundMonitor?.isGamepadDevice(dev) == true && !PadRuntimeBus.liveState.value.serviceRunning) {
            val isDown = event.action == KeyEvent.ACTION_DOWN
            val isUp = event.action == KeyEvent.ACTION_UP
            PadRuntimeBus.updateState { st ->
                val next = st.pressedKeyCodes.toMutableSet()
                if (isDown) next.add(event.keyCode) else if (isUp) next.remove(event.keyCode)
                st.copy(
                    pressedKeyCodes = next,
                    lastKeyCode = event.keyCode,
                    lastKeyName = KeyEvent.keyCodeToString(event.keyCode)
                )
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val dev = event.device
        if (dev != null &&
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            !PadRuntimeBus.liveState.value.serviceRunning
        ) {
            val lx = event.getAxisValue(MotionEvent.AXIS_X)
            val ly = event.getAxisValue(MotionEvent.AXIS_Y)
            val rx = event.getAxisValue(MotionEvent.AXIS_Z)
            val ry = event.getAxisValue(MotionEvent.AXIS_RZ)
            val lt = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rt = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)

            PadRuntimeBus.updateState {
                it.copy(
                    leftX = lx,
                    leftY = ly,
                    rightX = rx,
                    rightY = ry,
                    lt = lt,
                    rt = rt,
                    hatX = hatX,
                    hatY = hatY,
                    rawAxes = mapOf(
                        "AXIS_X" to lx,
                        "AXIS_Y" to ly,
                        "AXIS_Z" to rx,
                        "AXIS_RZ" to ry,
                        "AXIS_RX" to event.getAxisValue(MotionEvent.AXIS_RX),
                        "AXIS_RY" to event.getAxisValue(MotionEvent.AXIS_RY),
                        "AXIS_LTRIGGER" to lt,
                        "AXIS_RTRIGGER" to rt,
                        "AXIS_HAT_X" to hatX,
                        "AXIS_HAT_Y" to hatY
                    )
                )
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PadControlRoot(vm: MainViewModel = viewModel()) {
    val liveState by vm.liveState.collectAsState()
    val appSettings by vm.appSettings.collectAsState()
    val cursorConfig by vm.cursorConfig.collectAsState()
    val buttonMap by vm.buttonMap.collectAsState()
    val touchProfiles by vm.touchProfiles.collectAsState()
    val calibration by vm.calibration.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        NavTab("首页", Icons.Rounded.Home),
        NavTab("按键映射", Icons.Rounded.TouchApp),
        NavTab("鼠标设置", Icons.Rounded.Mouse),
        NavTab("设备测试", Icons.Rounded.Gamepad),
        NavTab("设置", Icons.Rounded.Settings)
    )

    PadControlTheme(darkThemeMode = appSettings.darkThemeMode) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("PadControl 手柄助手", fontWeight = FontWeight.Bold) }
                )
            },
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedTab) {
                    0 -> HomeScreen(
                        liveState = liveState,
                        settings = appSettings,
                        onToggleMapping = vm::setMappingEnabled,
                        onSelectMode = vm::setWorkMode,
                        onToggleDpadFallback = vm::setDpadCursorFallback,
                        onToggleRootJoystick = vm::setUseRootJoystick,
                        onSendCommand = vm::sendServiceCommand
                    )
                    1 -> MappingScreen(
                        buttonMap = buttonMap,
                        touchProfiles = touchProfiles,
                        settings = appSettings,
                        serviceRunning = liveState.serviceRunning,
                        onUpdateButtonAction = vm::updateButtonAction,
                        onResetButtonMap = vm::resetButtonMap,
                        onSetLeftStickRole = vm::setLeftStickRole,
                        onSetRightStickRole = vm::setRightStickRole,
                        onSelectProfile = vm::setActiveProfile,
                        onAddProfile = vm::addTouchProfile,
                        onDeleteProfile = vm::deleteTouchProfile,
                        onToggleAutoSwitch = vm::setAutoSwitchByApp,
                        onSendCommand = vm::sendServiceCommand
                    )
                    2 -> MouseSettingsScreen(
                        config = cursorConfig,
                        onUpdate = vm::updateCursorConfig,
                        onReset = vm::resetCursorConfig
                    )
                    3 -> TesterScreen(
                        liveState = liveState,
                        cursorConfig = cursorConfig,
                        calibration = calibration,
                        onCalibrateCenter = vm::calibrateCenterFromCurrent,
                        onUpdateCalibration = vm::updateCalibration,
                        onResetCalibration = vm::resetCalibration
                    )
                    4 -> SettingsScreen(
                        settings = appSettings,
                        onSetDarkThemeMode = vm::setDarkThemeMode,
                        onSetBootAutoPrompt = vm::setBootAutoPrompt,
                        onExportJson = vm::exportJson,
                        onImportJson = vm::importJson,
                        onResetAll = vm::resetAllData
                    )
                }
            }
        }
    }
}
