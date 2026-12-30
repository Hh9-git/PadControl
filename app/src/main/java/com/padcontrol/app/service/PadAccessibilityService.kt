package com.padcontrol.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.padcontrol.app.PadControlApp
import com.padcontrol.app.engine.GamepadMonitor
import com.padcontrol.app.engine.GestureExecutor
import com.padcontrol.app.engine.PadRuntimeBus
import com.padcontrol.app.engine.RootInputReader
import com.padcontrol.app.engine.ServiceCommand
import com.padcontrol.app.model.AppSettings
import com.padcontrol.app.model.CalibrationConfig
import com.padcontrol.app.model.CursorConfig
import com.padcontrol.app.model.DefaultMappings
import com.padcontrol.app.model.PadAction
import com.padcontrol.app.model.PadButton
import com.padcontrol.app.model.StickRole
import com.padcontrol.app.model.TouchProfile
import com.padcontrol.app.model.WorkMode
import com.padcontrol.app.overlay.CursorOverlayManager
import com.padcontrol.app.overlay.QuickPanelOverlay
import com.padcontrol.app.overlay.TouchMappingEditorOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/**
 * PadControl 全局无障碍核心服务。
 *
 * P0 关键能力：
 * - Android 14+ (API 34 ~ Android 17)：通过 serviceInfo.setMotionEventSources(SOURCE_JOYSTICK | SOURCE_GAMEPAD)
 *   + 重写 onMotionEvent() 实现真正后台全局摇杆读取。
 * - 重写 onKeyEvent() 实现全局手柄按键拦截与防原生冲突。
 */
class PadAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var gestureExecutor: GestureExecutor
    private lateinit var cursorOverlay: CursorOverlayManager
    private lateinit var quickPanel: QuickPanelOverlay
    private lateinit var touchEditor: TouchMappingEditorOverlay
    private lateinit var gamepadMonitor: GamepadMonitor
    private lateinit var rootInputReader: RootInputReader
    private var lastRootSetting = false

    private var appSettings = AppSettings()
    private var cursorConfig = CursorConfig()
    private var calibration = CalibrationConfig()
    private var buttonMap: Map<PadButton, PadAction> = DefaultMappings.defaultButtonMap()
    private var touchProfiles: List<TouchProfile> = DefaultMappings.defaultTouchProfiles()

    private val pressedKeys = mutableSetOf<Int>()
    private var ltValue = 0f
    private var rtValue = 0f
    private var ltHeldDigital = false
    private var rtHeldDigital = false

    // A 键单击 / 双击 / 长按拖动状态机
    private var aDownTimeMs = 0L
    private var lastATapUpMs = 0L
    private var aDragTriggered = false
    private val aLongPressRunnable = Runnable {
        if (pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_A) && !aDragTriggered) {
            aDragTriggered = true
            cursorOverlay.setDragVisual(true)
            gestureExecutor.startDrag(cursorOverlay.cursorX, cursorOverlay.cursorY)
        }
    }

    // LB + RB 长按 600ms 开关全局映射
    private var comboTriggered = false
    private val comboToggleRunnable = Runnable {
        if (pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_L1) && pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_R1)) {
            comboTriggered = true
            toggleGlobalMapping()
        }
    }

    // 右摇杆连续滚动节流 & 摇杆四方向触发防抖 & 虚拟轮盘拖动状态
    private var lastScrollTimeMs = 0L
    private var prevHatX = 0f
    private var prevHatY = 0f
    private var lastStickDpadMs = 0L
    private var activeVirtualStickBtn: PadButton? = null

    // 事件频率统计 (Hz)
    private var eventCountWindow = 0
    private var eventWindowStartMs = SystemClock.uptimeMillis()

    override fun onServiceConnected() {
        super.onServiceConnected()
        val repo = PadControlApp.instance.repository

        // 配置 Android 14+ (API 34 ~ 17) 全局摇杆 MotionEvent 监听
        val globalMotionSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            if (globalMotionSupported) {
                setMotionEventSources(InputDevice.SOURCE_JOYSTICK or InputDevice.SOURCE_GAMEPAD)
            }
        }

        gestureExecutor = GestureExecutor(this)
        cursorOverlay = CursorOverlayManager(this) { x, y ->
            if (gestureExecutor.isDragging) {
                gestureExecutor.moveDrag(x, y)
            }
        }.apply { attach() }

        quickPanel = QuickPanelOverlay(
            context = this,
            onSelectMode = { mode ->
                scope.launch { repo.updateAppSettings { it.copy(workMode = mode) } }
                showToast("已切换至：${mode.label}")
            },
            onToggleMapping = { toggleGlobalMapping() },
            onOpenEditor = { openTouchEditorForCurrentProfile() },
            onCenterCursor = { cursorOverlay.centerCursor() },
            onEmergencyStop = { emergencyStop() }
        )

        touchEditor = TouchMappingEditorOverlay(this) { updated ->
            scope.launch { repo.upsertTouchProfile(updated) }
            showToast("已保存固定坐标方案：${updated.name}")
        }

        rootInputReader = RootInputReader(
            scope = scope,
            onStatusChanged = { active, _, msg ->
                PadRuntimeBus.updateState {
                    it.copy(rootReaderActive = active, rootStatusText = msg)
                }
            },
            onMotionFrame = { rawLx, rawLy, rawRx, rawRy, lt, rt, hatX, hatY, rawAxes ->
                processAnalogFrame(rawLx, rawLy, rawRx, rawRy, lt, rt, hatX, hatY, rawAxes)
            }
        )

        gamepadMonitor = GamepadMonitor(
            context = this,
            onDeviceChanged = { info ->
                PadRuntimeBus.updateState { it.copy(device = info) }
                if (info.connected && appSettings.useRootJoystick && !PadRuntimeBus.liveState.value.rootReaderActive) {
                    rootInputReader.start()
                }
            },
            onDeviceDisconnected = {
                // 手柄拔出立即停止映射、释放正在执行的触摸动作
                rootInputReader.stop()
                cancelAllActiveInputs()
                showToast("手柄已断开，已安全释放触控状态")
            }
        ).apply { start() }

        PadRuntimeBus.updateState {
            it.copy(
                serviceRunning = true,
                globalMotionApiSupported = globalMotionSupported
            )
        }

        // 订阅配置流
        scope.launch { repo.appSettingsFlow.collect { appSettings = it; onSettingsUpdated() } }
        scope.launch { repo.cursorConfigFlow.collect { cursorConfig = it; cursorOverlay.updateConfig(it) } }
        scope.launch { repo.buttonMapFlow.collect { buttonMap = it } }
        scope.launch { repo.touchProfilesFlow.collect { touchProfiles = it } }
        scope.launch { repo.calibrationFlow.collect { calibration = it } }
        scope.launch {
            PadRuntimeBus.commands.collect { cmd ->
                when (cmd) {
                    ServiceCommand.ToggleQuickPanel -> quickPanel.toggle(appSettings.workMode, appSettings.mappingEnabled)
                    is ServiceCommand.OpenTouchEditor -> {
                        val p = touchProfiles.firstOrNull { it.id == cmd.profileId } ?: touchProfiles.first()
                        touchEditor.show(p)
                    }
                    ServiceCommand.CloseTouchEditor -> touchEditor.dismiss()
                    ServiceCommand.CenterCursor -> cursorOverlay.centerCursor()
                    ServiceCommand.EmergencyStop -> emergencyStop()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::cursorOverlay.isInitialized) {
            cursorOverlay.updateDisplayMetrics()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg == packageName) return
            PadRuntimeBus.updateState { it.copy(foregroundPackage = pkg) }
            if (appSettings.autoSwitchProfileByApp) {
                val matched = touchProfiles.firstOrNull { it.packageName.isNotBlank() && it.packageName == pkg }
                if (matched != null && matched.id != appSettings.activeProfileId) {
                    scope.launch {
                        PadControlApp.instance.repository.updateAppSettings { it.copy(activeProfileId = matched.id) }
                    }
                }
            }
        }
    }

    override fun onInterrupt() {
        cancelAllActiveInputs()
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelAllActiveInputs()
        if (::rootInputReader.isInitialized) rootInputReader.stop()
        if (::gamepadMonitor.isInitialized) gamepadMonitor.stop()
        if (::cursorOverlay.isInitialized) cursorOverlay.detach()
        if (::quickPanel.isInitialized) quickPanel.dismiss()
        if (::touchEditor.isInitialized) touchEditor.dismiss()
        PadRuntimeBus.updateState { it.copy(serviceRunning = false, cursorVisible = false, isDragging = false) }
        scope.cancel()
    }

    // ==================== 全局手柄按键监听 ====================

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val device = event.device
        if (!gamepadMonitor.isGamepadDevice(device)) return false
        if (appSettings.targetDeviceId != -1 && device.id != appSettings.targetDeviceId) return false

        recordEventHz()
        val keyCode = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUp = event.action == KeyEvent.ACTION_UP

        if (isDown) pressedKeys.add(keyCode) else if (isUp) pressedKeys.remove(keyCode)

        PadRuntimeBus.updateState {
            it.copy(
                pressedKeyCodes = pressedKeys.toSet(),
                lastKeyCode = keyCode,
                lastKeyName = KeyEvent.keyCodeToString(keyCode)
            )
        }

        // LB + RB 长按随时开关全局映射（即使在原生/暂停状态下也生效）
        if (keyCode == KeyEvent.KEYCODE_BUTTON_L1 || keyCode == KeyEvent.KEYCODE_BUTTON_R1) {
            if (isDown && pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_L1) && pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_R1)) {
                comboTriggered = false
                mainHandler.removeCallbacks(comboToggleRunnable)
                mainHandler.postDelayed(comboToggleRunnable, 600L)
                return true
            } else if (isUp) {
                mainHandler.removeCallbacks(comboToggleRunnable)
                if (comboTriggered) {
                    if (!pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_L1) && !pressedKeys.contains(KeyEvent.KEYCODE_BUTTON_R1)) {
                        comboTriggered = false
                    }
                    return true
                }
            }
        }

        if (!appSettings.mappingEnabled || appSettings.workMode == WorkMode.NATIVE) {
            return false
        }

        val button = PadButton.fromKeyCode(keyCode) ?: return false

        // 触控模式或混合模式：先检查固定坐标映射
        if (appSettings.workMode == WorkMode.TOUCH || appSettings.workMode == WorkMode.HYBRID) {
            val touchMapping = findTouchMappingForButton(button)
            if (touchMapping != null) {
                if (isDown && event.repeatCount == 0) {
                    gestureExecutor.executeTouchMappingDown(touchMapping, cursorOverlay.screenWidth, cursorOverlay.screenHeight)
                } else if (isUp) {
                    gestureExecutor.executeTouchMappingUp(touchMapping)
                }
                return true
            }
            if (appSettings.workMode == WorkMode.TOUCH) {
                // 触控模式下仅 Menu 键保留呼出快捷面板能力，其余未绑定按键透传
                if (button == PadButton.MENU && isDown && event.repeatCount == 0) {
                    quickPanel.toggle(appSettings.workMode, appSettings.mappingEnabled)
                    return true
                }
                return false
            }
        }

        // Android 10~13 兼容模式（如 OPPO Reno4 SE）：十字键 / 左摇杆方向键平滑驱动虚拟鼠标
        if (appSettings.dpadCursorFallback &&
            (appSettings.workMode == WorkMode.MOUSE || appSettings.workMode == WorkMode.HYBRID) &&
            button in setOf(PadButton.DPAD_UP, PadButton.DPAD_DOWN, PadButton.DPAD_LEFT, PadButton.DPAD_RIGHT)
        ) {
            updateDpadCursorVelocity()
            return true
        }

        val action = buttonMap[button] ?: PadAction.NONE
        if (action == PadAction.NONE) return false

        // 速率调节按键（按下生效，松开恢复）
        if (action == PadAction.SPEED_SLOW) {
            ltHeldDigital = isDown
            if (appSettings.dpadCursorFallback) updateDpadCursorVelocity()
            return true
        }
        if (action == PadAction.SPEED_FAST) {
            rtHeldDigital = isDown
            if (appSettings.dpadCursorFallback) updateDpadCursorVelocity()
            return true
        }

        // 单击 / 双击 / 长按拖动
        if (action == PadAction.CLICK_AND_DRAG) {
            handleClickAndDragKey(isDown, isUp, event.repeatCount)
            return true
        }

        if (isDown && event.repeatCount == 0) {
            executePadAction(action)
        }
        return true
    }

    // ==================== 全局手柄摇杆/扳机监听 (Android 14 ~ 17) ====================

    override fun onMotionEvent(event: MotionEvent) {
        val device = event.device
        if (!gamepadMonitor.isGamepadDevice(device)) return
        if (appSettings.targetDeviceId != -1 && device.id != appSettings.targetDeviceId) return

        val rawLx = event.getAxisValue(MotionEvent.AXIS_X)
        val rawLy = event.getAxisValue(MotionEvent.AXIS_Y)
        val rawRx = if (calibration.swapRightStickAxes) event.getAxisValue(MotionEvent.AXIS_RX) else event.getAxisValue(MotionEvent.AXIS_Z)
        val rawRy = if (calibration.swapRightStickAxes) event.getAxisValue(MotionEvent.AXIS_RY) else event.getAxisValue(MotionEvent.AXIS_RZ)
        val lt = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
        val rt = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)

        val rawAxes = mapOf(
            "AXIS_X" to rawLx,
            "AXIS_Y" to rawLy,
            "AXIS_Z" to event.getAxisValue(MotionEvent.AXIS_Z),
            "AXIS_RZ" to event.getAxisValue(MotionEvent.AXIS_RZ),
            "AXIS_RX" to event.getAxisValue(MotionEvent.AXIS_RX),
            "AXIS_RY" to event.getAxisValue(MotionEvent.AXIS_RY),
            "AXIS_LTRIGGER" to lt,
            "AXIS_RTRIGGER" to rt,
            "AXIS_HAT_X" to hatX,
            "AXIS_HAT_Y" to hatY
        )
        processAnalogFrame(rawLx, rawLy, rawRx, rawRy, lt, rt, hatX, hatY, rawAxes)
    }

    private fun processAnalogFrame(
        rawLx: Float,
        rawLy: Float,
        rawRx: Float,
        rawRy: Float,
        lt: Float,
        rt: Float,
        hatX: Float,
        hatY: Float,
        rawAxes: Map<String, Float>
    ) {
        recordEventHz()

        val lx = (rawLx - calibration.leftOffsetX).coerceIn(-1f, 1f)
        val ly = (rawLy - calibration.leftOffsetY).coerceIn(-1f, 1f)
        val rx = (rawRx - calibration.rightOffsetX).coerceIn(-1f, 1f)
        val ry = (rawRy - calibration.rightOffsetY).coerceIn(-1f, 1f)
        ltValue = lt
        rtValue = rt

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
                rawAxes = rawAxes
            )
        }

        if (!appSettings.mappingEnabled || appSettings.workMode == WorkMode.NATIVE) return

        // 处理部分手柄通过 AXIS_HAT_X / AXIS_HAT_Y 上报的十字键
        handleHatAsDpad(hatX, hatY)

        // 双摇杆自由映射：支持独立配置左摇杆与右摇杆角色（鼠标 / 滚动 / 虚拟轮盘 / 四方向动作 / 关闭）
        handleMappedStick(PadButton.LEFT_STICK, lx, ly, appSettings.leftStickRole)
        handleMappedStick(PadButton.RIGHT_STICK, rx, ry, appSettings.rightStickRole)
    }

    private fun handleMappedStick(stickBtn: PadButton, x: Float, y: Float, role: StickRole) {
        // 1. 触控模式或混合模式：若当前方案绑定了该摇杆的虚拟轮盘，优先执行屏幕轮盘拖动
        if (appSettings.workMode == WorkMode.TOUCH || appSettings.workMode == WorkMode.HYBRID) {
            val stickMapping = findTouchMappingForButton(stickBtn)
            if (stickMapping != null) {
                driveVirtualTouchStick(stickBtn, x, y, stickMapping.xNorm, stickMapping.yNorm, stickMapping.radiusNorm)
                return
            }
            if (appSettings.workMode == WorkMode.TOUCH) return
        }

        // 2. 按用户自由分配的摇杆功能执行
        when (role) {
            StickRole.CURSOR -> {
                if (appSettings.workMode == WorkMode.MOUSE || appSettings.workMode == WorkMode.HYBRID) {
                    cursorOverlay.updateStickInput(x, y, currentSpeedMultiplier())
                }
            }
            StickRole.SCROLL -> {
                if (appSettings.workMode == WorkMode.MOUSE || appSettings.workMode == WorkMode.HYBRID) {
                    handleRightStickScroll(x, y)
                }
            }
            StickRole.TOUCH_STICK -> {
                val stickMapping = findTouchMappingForButton(stickBtn)
                if (stickMapping != null) {
                    driveVirtualTouchStick(stickBtn, x, y, stickMapping.xNorm, stickMapping.yNorm, stickMapping.radiusNorm)
                }
            }
            StickRole.DPAD_ACTIONS -> {
                val mag = hypot(x.toDouble(), y.toDouble()).toFloat()
                if (mag > 0.65f) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastStickDpadMs >= 260L) {
                        lastStickDpadMs = now
                        val dirBtn = if (abs(y) >= abs(x)) {
                            if (y < 0f) PadButton.DPAD_UP else PadButton.DPAD_DOWN
                        } else {
                            if (x < 0f) PadButton.DPAD_LEFT else PadButton.DPAD_RIGHT
                        }
                        triggerDpadButton(dirBtn)
                    }
                }
            }
            StickRole.DISABLED -> Unit
        }
    }

    private fun driveVirtualTouchStick(
        stickBtn: PadButton,
        x: Float,
        y: Float,
        cxNorm: Float,
        cyNorm: Float,
        radiusNorm: Float
    ) {
        val sw = cursorOverlay.screenWidth
        val sh = cursorOverlay.screenHeight
        val cx = (cxNorm * sw).coerceIn(10f, sw - 10f)
        val cy = (cyNorm * sh).coerceIn(10f, sh - 10f)
        val radiusPx = (radiusNorm * minOf(sw, sh)).coerceIn(40f, minOf(sw, sh) * 0.42f)
        val mag = hypot(x.toDouble(), y.toDouble()).toFloat()

        if (mag > cursorConfig.deadzone) {
            val tx = (cx + x.coerceIn(-1f, 1f) * radiusPx).coerceIn(4f, sw - 4f)
            val ty = (cy + y.coerceIn(-1f, 1f) * radiusPx).coerceIn(4f, sh - 4f)
            if (activeVirtualStickBtn == null) {
                activeVirtualStickBtn = stickBtn
                gestureExecutor.startDrag(cx, cy)
                gestureExecutor.moveDrag(tx, ty)
            } else if (activeVirtualStickBtn == stickBtn) {
                gestureExecutor.moveDrag(tx, ty)
            }
        } else if (activeVirtualStickBtn == stickBtn) {
            activeVirtualStickBtn = null
            gestureExecutor.endDrag(cx, cy)
        }
    }

    private fun updateDpadCursorVelocity() {
        var dx = 0f
        var dy = 0f
        if (pressedKeys.contains(KeyEvent.KEYCODE_DPAD_LEFT)) dx -= 1f
        if (pressedKeys.contains(KeyEvent.KEYCODE_DPAD_RIGHT)) dx += 1f
        if (pressedKeys.contains(KeyEvent.KEYCODE_DPAD_UP)) dy -= 1f
        if (pressedKeys.contains(KeyEvent.KEYCODE_DPAD_DOWN)) dy += 1f
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (len > 1e-4f) {
            // 归一化并乘以 0.68 适中推杆幅度，配合 LT 精细 / RT 快速手感非常顺滑
            val nx = (dx / len) * 0.68f
            val ny = (dy / len) * 0.68f
            cursorOverlay.updateStickInput(nx, ny, currentSpeedMultiplier())
        } else {
            cursorOverlay.updateStickInput(0f, 0f, 1f)
        }
    }

    private fun currentSpeedMultiplier(): Float {
        val slow = ltHeldDigital || ltValue >= calibration.triggerThreshold
        val fast = rtHeldDigital || rtValue >= calibration.triggerThreshold
        return when {
            slow && !fast -> cursorConfig.fineMultiplier
            fast && !slow -> cursorConfig.fastMultiplier
            else -> 1f
        }
    }

    private fun handleClickAndDragKey(isDown: Boolean, isUp: Boolean, repeatCount: Int) {
        if (isDown && repeatCount == 0) {
            cursorOverlay.wakeCursor()
            aDownTimeMs = SystemClock.uptimeMillis()
            aDragTriggered = false
            mainHandler.removeCallbacks(aLongPressRunnable)
            mainHandler.postDelayed(aLongPressRunnable, cursorConfig.longPressMs)
        } else if (isUp) {
            mainHandler.removeCallbacks(aLongPressRunnable)
            if (aDragTriggered) {
                aDragTriggered = false
                cursorOverlay.setDragVisual(false)
                gestureExecutor.endDrag(cursorOverlay.cursorX, cursorOverlay.cursorY)
            } else {
                val now = SystemClock.uptimeMillis()
                if (now - lastATapUpMs <= cursorConfig.doubleClickMs) {
                    lastATapUpMs = 0L
                    gestureExecutor.doubleTap(cursorOverlay.cursorX, cursorOverlay.cursorY)
                } else {
                    lastATapUpMs = now
                    gestureExecutor.tap(cursorOverlay.cursorX, cursorOverlay.cursorY)
                }
            }
        }
    }

    private fun handleHatAsDpad(hatX: Float, hatY: Float) {
        if (hatY < -0.5f && prevHatY >= -0.5f) triggerDpadButton(PadButton.DPAD_UP)
        if (hatY > 0.5f && prevHatY <= 0.5f) triggerDpadButton(PadButton.DPAD_DOWN)
        if (hatX < -0.5f && prevHatX >= -0.5f) triggerDpadButton(PadButton.DPAD_LEFT)
        if (hatX > 0.5f && prevHatX <= 0.5f) triggerDpadButton(PadButton.DPAD_RIGHT)
        prevHatX = hatX
        prevHatY = hatY
    }

    private fun triggerDpadButton(btn: PadButton) {
        if (appSettings.workMode == WorkMode.TOUCH || appSettings.workMode == WorkMode.HYBRID) {
            val tm = findTouchMappingForButton(btn)
            if (tm != null) {
                gestureExecutor.executeTouchMappingDown(tm, cursorOverlay.screenWidth, cursorOverlay.screenHeight)
                return
            }
        }
        val act = buttonMap[btn] ?: return
        if (act != PadAction.NONE) executePadAction(act)
    }

    private fun handleRightStickScroll(rx: Float, ry: Float) {
        val mag = hypot(rx.toDouble(), ry.toDouble()).toFloat()
        if (mag <= cursorConfig.deadzone + 0.08f) return
        val now = SystemClock.uptimeMillis()
        if (now - lastScrollTimeMs < 190L) return
        lastScrollTimeMs = now

        val sw = cursorOverlay.screenWidth
        val sh = cursorOverlay.screenHeight
        val cx = cursorOverlay.cursorX.coerceIn(sw * 0.15f, sw * 0.85f)
        val cy = cursorOverlay.cursorY.coerceIn(sh * 0.18f, sh * 0.82f)
        val dist = (260f * cursorConfig.scrollSpeed * mag).coerceIn(110f, minOf(sw, sh) * 0.45f)

        if (abs(ry) >= abs(rx)) {
            // 右摇杆下推(ry > 0) = 页面向下滚动 = 手指从下往上滑
            val y2 = (cy - ry * dist).coerceIn(20f, sh - 20f)
            gestureExecutor.swipe(cx, cy, cx, y2, 155L, allowSkipIfBusy = true)
        } else {
            val x2 = (cx - rx * dist).coerceIn(20f, sw - 20f)
            gestureExecutor.swipe(cx, cy, x2, cy, 155L, allowSkipIfBusy = true)
        }
    }

    private fun executePadAction(action: PadAction) {
        val sw = cursorOverlay.screenWidth
        val sh = cursorOverlay.screenHeight
        val cx = cursorOverlay.cursorX
        val cy = cursorOverlay.cursorY

        when (action) {
            PadAction.TAP_ONCE -> {
                cursorOverlay.wakeCursor()
                gestureExecutor.tap(cx, cy)
            }
            PadAction.DOUBLE_TAP -> {
                cursorOverlay.wakeCursor()
                gestureExecutor.doubleTap(cx, cy)
            }
            PadAction.LONG_PRESS -> {
                cursorOverlay.wakeCursor()
                gestureExecutor.longPress(cx, cy, cursorConfig.longPressMs)
            }
            PadAction.SYSTEM_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            PadAction.SYSTEM_HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            PadAction.SYSTEM_RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            PadAction.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            PadAction.PREV_PAGE -> gestureExecutor.swipe(sw * 0.18f, sh * 0.5f, sw * 0.82f, sh * 0.5f, 180L)
            PadAction.NEXT_PAGE -> gestureExecutor.swipe(sw * 0.82f, sh * 0.5f, sw * 0.18f, sh * 0.5f, 180L)
            PadAction.PAGE_UP -> gestureExecutor.swipe(sw * 0.5f, sh * 0.30f, sw * 0.5f, sh * 0.78f, 200L)
            PadAction.PAGE_DOWN -> gestureExecutor.swipe(sw * 0.5f, sh * 0.78f, sw * 0.5f, sh * 0.25f, 200L)
            PadAction.SWIPE_LEFT -> gestureExecutor.swipe(sw * 0.78f, sh * 0.5f, sw * 0.22f, sh * 0.5f, 180L)
            PadAction.SWIPE_RIGHT -> gestureExecutor.swipe(sw * 0.22f, sh * 0.5f, sw * 0.78f, sh * 0.5f, 180L)
            PadAction.CENTER_CURSOR -> cursorOverlay.centerCursor()
            PadAction.TOGGLE_CURSOR -> cursorOverlay.toggleVisibility()
            PadAction.QUICK_PANEL -> quickPanel.toggle(appSettings.workMode, appSettings.mappingEnabled)
            PadAction.SWITCH_MODE -> {
                val next = appSettings.workMode.next()
                scope.launch { PadControlApp.instance.repository.updateAppSettings { it.copy(workMode = next) } }
                showToast("工作模式：${next.label}")
            }
            PadAction.PINCH_IN -> gestureExecutor.pinch(cx, cy, zoomOut = false)
            PadAction.PINCH_OUT -> gestureExecutor.pinch(cx, cy, zoomOut = true)
            else -> Unit
        }
    }

    private fun findTouchMappingForButton(button: PadButton) =
        touchProfiles
            .firstOrNull { it.id == appSettings.activeProfileId }
            ?.mappings
            ?.firstOrNull {
                val isLand = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                it.button == button && it.isLandscape == isLand
            }

    private fun onSettingsUpdated() {
        if (::rootInputReader.isInitialized && appSettings.useRootJoystick != lastRootSetting) {
            lastRootSetting = appSettings.useRootJoystick
            if (appSettings.useRootJoystick) {
                rootInputReader.start()
            } else {
                rootInputReader.stop()
            }
        }
        if (!appSettings.mappingEnabled || appSettings.workMode == WorkMode.NATIVE || appSettings.workMode == WorkMode.TOUCH) {
            cursorOverlay.hideNow()
            gestureExecutor.cancelAll()
        }
    }

    private fun toggleGlobalMapping() {
        val next = !appSettings.mappingEnabled
        scope.launch {
            PadControlApp.instance.repository.updateAppSettings { it.copy(mappingEnabled = next) }
        }
        if (!next) cancelAllActiveInputs()
        showToast(if (next) "PadControl 全局映射已开启" else "PadControl 全局映射已暂停")
    }

    private fun openTouchEditorForCurrentProfile() {
        val p = touchProfiles.firstOrNull { it.id == appSettings.activeProfileId } ?: touchProfiles.first()
        touchEditor.show(p)
    }

    private fun emergencyStop() {
        cancelAllActiveInputs()
        scope.launch {
            PadControlApp.instance.repository.updateAppSettings { it.copy(mappingEnabled = false) }
        }
        showToast("已触发紧急停止：所有映射与触摸已释放")
    }

    private fun cancelAllActiveInputs() {
        mainHandler.removeCallbacks(aLongPressRunnable)
        mainHandler.removeCallbacks(comboToggleRunnable)
        aDragTriggered = false
        activeVirtualStickBtn = null
        ltHeldDigital = false
        rtHeldDigital = false
        pressedKeys.clear()
        if (::cursorOverlay.isInitialized) {
            cursorOverlay.setDragVisual(false)
            cursorOverlay.hideNow()
        }
        if (::gestureExecutor.isInitialized) {
            gestureExecutor.cancelAll()
        }
        PadRuntimeBus.updateState {
            it.copy(
                leftX = 0f,
                leftY = 0f,
                rightX = 0f,
                rightY = 0f,
                lt = 0f,
                rt = 0f,
                pressedKeyCodes = emptySet(),
                isDragging = false
            )
        }
    }

    private fun recordEventHz() {
        eventCountWindow++
        val now = SystemClock.uptimeMillis()
        val elapsed = now - eventWindowStartMs
        if (elapsed >= 500L) {
            val hz = ((eventCountWindow * 1000L) / elapsed).toInt()
            eventCountWindow = 0
            eventWindowStartMs = now
            PadRuntimeBus.updateState { it.copy(eventHz = hz) }
        }
    }

    private fun showToast(msg: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
        }
    }
}
