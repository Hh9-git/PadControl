package com.padcontrol.app.model

data class GamepadDeviceInfo(
    val deviceId: Int = -1,
    val name: String = "未检测到手柄",
    val vendorId: Int = 0,
    val productId: Int = 0,
    val connected: Boolean = false
)

data class LiveGamepadState(
    val device: GamepadDeviceInfo = GamepadDeviceInfo(),
    val leftX: Float = 0f,
    val leftY: Float = 0f,
    val rightX: Float = 0f,
    val rightY: Float = 0f,
    val lt: Float = 0f,
    val rt: Float = 0f,
    val hatX: Float = 0f,
    val hatY: Float = 0f,
    val pressedKeyCodes: Set<Int> = emptySet(),
    val lastKeyCode: Int = 0,
    val lastKeyName: String = "--",
    val rawAxes: Map<String, Float> = emptyMap(),
    val eventHz: Int = 0,
    val serviceRunning: Boolean = false,
    val globalMotionApiSupported: Boolean = false,
    val foregroundPackage: String = "",
    val cursorX: Float = 0f,
    val cursorY: Float = 0f,
    val cursorVisible: Boolean = false,
    val isDragging: Boolean = false,
    val lastGestureLatencyMs: Float = 0f,
    val rootReaderActive: Boolean = false,
    val rootStatusText: String = "未开启"
)
