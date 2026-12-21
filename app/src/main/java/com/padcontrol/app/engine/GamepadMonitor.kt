package com.padcontrol.app.engine

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import com.padcontrol.app.model.GamepadDeviceInfo

/**
 * 监听 USB / 蓝牙外接手柄热插拔，识别标准 Android HID 游戏手柄（如 GameSir X5 Lite）。
 */
class GamepadMonitor(
    context: Context,
    private val onDeviceChanged: (GamepadDeviceInfo) -> Unit,
    private val onDeviceDisconnected: (Int) -> Unit
) : InputManager.InputDeviceListener {

    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private var activeDeviceId: Int = -1
    private var registered = false

    fun start() {
        if (registered) return
        registered = true
        inputManager.registerInputDeviceListener(this, Handler(Looper.getMainLooper()))
        refreshConnectedDevice()
    }

    fun stop() {
        if (!registered) return
        registered = false
        inputManager.unregisterInputDeviceListener(this)
    }

    fun isGamepadDevice(device: InputDevice?): Boolean {
        if (device == null || device.isVirtual) return false
        val sources = device.sources
        val hasGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        val hasJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        return hasGamepad || hasJoystick
    }

    fun refreshConnectedDevice(): GamepadDeviceInfo {
        val ids = inputManager.inputDeviceIds
        val devices = ids.asList().mapNotNull { inputManager.getInputDevice(it) }.filter { isGamepadDevice(it) }
        // 优先选择同时具备 GAMEPAD + JOYSTICK 的设备（例如 GameSir X5 Lite USB HID）
        val best = devices.firstOrNull {
            (it.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD &&
                (it.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        } ?: devices.firstOrNull()

        val info = if (best != null) {
            activeDeviceId = best.id
            GamepadDeviceInfo(
                deviceId = best.id,
                name = best.name ?: "USB 游戏手柄",
                vendorId = best.vendorId,
                productId = best.productId,
                connected = true
            )
        } else {
            val prevId = activeDeviceId
            activeDeviceId = -1
            if (prevId != -1) onDeviceDisconnected(prevId)
            GamepadDeviceInfo()
        }
        onDeviceChanged(info)
        return info
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        refreshConnectedDevice()
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        if (deviceId == activeDeviceId) {
            activeDeviceId = -1
            onDeviceDisconnected(deviceId)
        }
        refreshConnectedDevice()
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        refreshConnectedDevice()
    }
}
