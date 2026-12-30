package com.padcontrol.app.model

import android.view.KeyEvent

enum class WorkMode(val label: String, val desc: String) {
    MOUSE("鼠标模式", "左摇杆移动光标，右摇杆滚动页面，按键执行系统与触屏动作"),
    TOUCH("触控模式", "实体按键映射至屏幕固定坐标（G-Touch 风格）"),
    HYBRID("混合模式", "虚拟鼠标与固定坐标按键映射同时工作"),
    NATIVE("原生模式", "暂停全局映射，完全恢复手柄原生输入");

    fun next(): WorkMode = entries[(ordinal + 1) % entries.size]
}

enum class CursorShape(val label: String) {
    ARROW("科技指针"),
    DOT("实心圆点"),
    RING("空心圆环"),
    CROSSHAIR("精准准星")
}

enum class StickRole(val label: String, val desc: String) {
    CURSOR("控制虚拟鼠标", "推动摇杆平滑移动屏幕鼠标指针"),
    SCROLL("页面连续滚动", "上下左右滚动网页、列表或视频流"),
    TOUCH_STICK("固定坐标虚拟轮盘", "在触控/混合模式下映射为屏幕轮盘拖动"),
    DPAD_ACTIONS("四方向触发动作", "上/下/左/右推动分别触发翻页与滑动"),
    DISABLED("关闭 / 原生透传", "不拦截该摇杆输入")
}

enum class PadButton(val label: String, val keyCode: Int) {
    A("A", KeyEvent.KEYCODE_BUTTON_A),
    B("B", KeyEvent.KEYCODE_BUTTON_B),
    X("X", KeyEvent.KEYCODE_BUTTON_X),
    Y("Y", KeyEvent.KEYCODE_BUTTON_Y),
    LB("LB", KeyEvent.KEYCODE_BUTTON_L1),
    RB("RB", KeyEvent.KEYCODE_BUTTON_R1),
    LT("LT", KeyEvent.KEYCODE_BUTTON_L2),
    RT("RT", KeyEvent.KEYCODE_BUTTON_R2),
    DPAD_UP("十字键 上", KeyEvent.KEYCODE_DPAD_UP),
    DPAD_DOWN("十字键 下", KeyEvent.KEYCODE_DPAD_DOWN),
    DPAD_LEFT("十字键 左", KeyEvent.KEYCODE_DPAD_LEFT),
    DPAD_RIGHT("十字键 右", KeyEvent.KEYCODE_DPAD_RIGHT),
    L3("L3 (左摇杆按下)", KeyEvent.KEYCODE_BUTTON_THUMBL),
    R3("R3 (右摇杆按下)", KeyEvent.KEYCODE_BUTTON_THUMBR),
    VIEW("View / Select", KeyEvent.KEYCODE_BUTTON_SELECT),
    MENU("Menu / Start", KeyEvent.KEYCODE_BUTTON_START),
    LEFT_STICK("左摇杆 (LS)", -101),
    RIGHT_STICK("右摇杆 (RS)", -102);

    val isStick: Boolean get() = this == LEFT_STICK || this == RIGHT_STICK

    companion object {
        val physicalButtons: List<PadButton>
            get() = entries.filterNot { it.isStick }

        fun fromKeyCode(code: Int): PadButton? = when (code) {
            KeyEvent.KEYCODE_BACK -> null
            KeyEvent.KEYCODE_DPAD_CENTER -> A
            else -> entries.firstOrNull { !it.isStick && it.keyCode == code }
        }
    }
}

enum class PadAction(val label: String) {
    CLICK_AND_DRAG("单击 / 双击 / 长按拖动"),
    TAP_ONCE("模拟单击"),
    DOUBLE_TAP("模拟双击"),
    LONG_PRESS("模拟长按"),
    SYSTEM_BACK("系统返回"),
    SYSTEM_HOME("返回桌面"),
    SYSTEM_RECENTS("最近任务"),
    PREV_PAGE("上一页 (右滑)"),
    NEXT_PAGE("下一页 (左滑)"),
    SPEED_SLOW("降低鼠标速度 (精细)"),
    SPEED_FAST("提高鼠标速度 (快速)"),
    PAGE_UP("向上翻页"),
    PAGE_DOWN("向下翻页"),
    SWIPE_LEFT("向左滑动"),
    SWIPE_RIGHT("向右滑动"),
    CENTER_CURSOR("光标回到屏幕中心"),
    TOGGLE_CURSOR("显示/隐藏光标"),
    NOTIFICATIONS("下拉通知栏"),
    QUICK_PANEL("打开快捷控制面板"),
    SWITCH_MODE("循环切换工作模式"),
    PINCH_IN("双指缩小"),
    PINCH_OUT("双指放大"),
    NONE("不绑定 (透传/无动作)");
}

data class CursorConfig(
    val deadzone: Float = 0.12f,
    val maxSpeedPxPerSec: Float = 1800f,
    val gamma: Float = 1.6f,
    val fineMultiplier: Float = 0.25f,
    val fastMultiplier: Float = 2.0f,
    val autoHideMs: Long = 3000L,
    val doubleClickMs: Long = 250L,
    val longPressMs: Long = 500L,
    val cursorSizeDp: Float = 26f,
    val cursorColorArgb: Int = 0xFF38BDF8.toInt(),
    val cursorAlpha: Float = 0.92f,
    val cursorShape: CursorShape = CursorShape.ARROW,
    val scrollSpeed: Float = 1.0f
)

data class CalibrationConfig(
    val leftOffsetX: Float = 0f,
    val leftOffsetY: Float = 0f,
    val rightOffsetX: Float = 0f,
    val rightOffsetY: Float = 0f,
    val triggerThreshold: Float = 0.25f,
    val swapRightStickAxes: Boolean = false
)

enum class TouchActionType(val label: String) {
    TAP("单点点击"),
    LONG_PRESS("长按"),
    RAPID_TAP("连续点击"),
    SWIPE("固定滑动"),
    VIRTUAL_STICK("摇杆轮盘")
}

enum class SwipeDirection(val label: String) {
    UP("向上"),
    DOWN("向下"),
    LEFT("向左"),
    RIGHT("向右")
}

data class TouchPointMapping(
    val id: String,
    val button: PadButton,
    val label: String,
    val xNorm: Float,
    val yNorm: Float,
    val actionType: TouchActionType = TouchActionType.TAP,
    val durationMs: Long = 60L,
    val swipeDistanceNorm: Float = 0.18f,
    val swipeDirection: SwipeDirection = SwipeDirection.UP,
    val rapidIntervalMs: Long = 120L,
    val radiusNorm: Float = 0.14f,
    val isLandscape: Boolean = false
)

data class TouchProfile(
    val id: String,
    val name: String,
    val packageName: String = "",
    val mappings: List<TouchPointMapping> = emptyList()
)

data class AppSettings(
    val mappingEnabled: Boolean = true,
    val workMode: WorkMode = WorkMode.MOUSE,
    val bootAutoPrompt: Boolean = true,
    val targetDeviceId: Int = -1,
    val activeProfileId: String = "default",
    val autoSwitchProfileByApp: Boolean = true,
    val darkThemeMode: Int = 0, // 0=跟随系统, 1=浅色, 2=深色
    val dpadCursorFallback: Boolean = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
    val leftStickRole: StickRole = StickRole.CURSOR,
    val rightStickRole: StickRole = StickRole.SCROLL,
    val useRootJoystick: Boolean = false
)

object DefaultMappings {
    fun defaultButtonMap(): Map<PadButton, PadAction> = mapOf(
        PadButton.A to PadAction.CLICK_AND_DRAG,
        PadButton.B to PadAction.SYSTEM_BACK,
        PadButton.X to PadAction.SYSTEM_HOME,
        PadButton.Y to PadAction.SYSTEM_RECENTS,
        PadButton.LB to PadAction.PREV_PAGE,
        PadButton.RB to PadAction.NEXT_PAGE,
        PadButton.LT to PadAction.SPEED_SLOW,
        PadButton.RT to PadAction.SPEED_FAST,
        PadButton.DPAD_UP to PadAction.PAGE_UP,
        PadButton.DPAD_DOWN to PadAction.PAGE_DOWN,
        PadButton.DPAD_LEFT to PadAction.SWIPE_LEFT,
        PadButton.DPAD_RIGHT to PadAction.SWIPE_RIGHT,
        PadButton.L3 to PadAction.CENTER_CURSOR,
        PadButton.R3 to PadAction.TOGGLE_CURSOR,
        PadButton.VIEW to PadAction.NOTIFICATIONS,
        PadButton.MENU to PadAction.QUICK_PANEL
    )

    fun defaultTouchProfiles(): List<TouchProfile> = listOf(
        TouchProfile(
            id = "default",
            name = "通用全局方案",
            packageName = "",
            mappings = listOf(
                TouchPointMapping("p1", PadButton.A, "中心点击", 0.50f, 0.55f, TouchActionType.TAP, 60L),
                TouchPointMapping("p2", PadButton.Y, "点赞/互动", 0.90f, 0.56f, TouchActionType.TAP, 60L),
                TouchPointMapping("p3", PadButton.DPAD_UP, "上划切视频", 0.50f, 0.72f, TouchActionType.SWIPE, 220L, 0.42f, SwipeDirection.UP),
                TouchPointMapping("p4", PadButton.DPAD_DOWN, "下划切视频", 0.50f, 0.28f, TouchActionType.SWIPE, 220L, 0.42f, SwipeDirection.DOWN)
            )
        ),
        TouchProfile(
            id = "douyin",
            name = "抖音刷视频方案",
            packageName = "com.ss.android.ugc.aweme",
            mappings = listOf(
                TouchPointMapping("dy1", PadButton.DPAD_DOWN, "下一个视频", 0.50f, 0.75f, TouchActionType.SWIPE, 200L, 0.48f, SwipeDirection.UP),
                TouchPointMapping("dy2", PadButton.DPAD_UP, "上一个视频", 0.50f, 0.25f, TouchActionType.SWIPE, 200L, 0.48f, SwipeDirection.DOWN),
                TouchPointMapping("dy3", PadButton.A, "暂停/播放", 0.50f, 0.50f, TouchActionType.TAP, 50L),
                TouchPointMapping("dy4", PadButton.Y, "点赞", 0.91f, 0.58f, TouchActionType.TAP, 50L)
            )
        ),
        TouchProfile(
            id = "bilibili",
            name = "哔哩哔哩看番方案",
            packageName = "tv.danmaku.bili",
            mappings = listOf(
                TouchPointMapping("bl1", PadButton.A, "播放/暂停", 0.50f, 0.30f, TouchActionType.TAP, 50L),
                TouchPointMapping("bl2", PadButton.RB, "快进双击", 0.78f, 0.30f, TouchActionType.RAPID_TAP, 50L),
                TouchPointMapping("bl3", PadButton.LB, "快退双击", 0.22f, 0.30f, TouchActionType.RAPID_TAP, 50L)
            )
        )
    )
}
