# PadControl（手柄助手）

一款面向 **Android 14 ~ Android 17（含小米澎湃 OS）** 的免 Root、离线全局游戏手柄触控映射应用，专为 **GameSir X5 Lite（USB Type-C 原生 HID 模式）** 等标准游戏手柄打造，可将手柄转换为全局虚拟鼠标与自定义触屏映射器。

---

## 核心功能
1. **后台全局手柄监听（Android 14+ / API 34+）**
   - 基于 `AccessibilityService.onKeyEvent` + `AccessibilityServiceInfo.setMotionEventSources(SOURCE_JOYSTICK | SOURCE_GAMEPAD)` + `AccessibilityService.onMotionEvent`，应用切入后台后仍可在系统桌面、微信、浏览器、抖音、哔哩哔哩等任意普通应用中读取摇杆与按键。
2. **全局虚拟鼠标**
   - 径向死区 + 非线性速度曲线 + 基于时间增量 $\Delta t$ 的运动积分算法（默认死区 `0.12`、最大速度 `1800 px/s`、指数 `1.6`、LT `0.25x` 精细、RT `2.0x` 快速）。
   - 使用 `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_NOT_TOUCHABLE` 渲染，绝不阻挡手指正常触摸。
   - `Choreographer` 帧同步（自适应 60/90/120Hz），摇杆归中时自动停止帧回调省电；空闲 3 秒自动隐藏。
3. **全手势模拟与连续拖动**
   - 支持单击、双击（250ms）、长按（500ms）、**按住 A 键配合左摇杆连续拖动**（`StrokeDescription.continueStroke` + 手势队列防取消保护）、右摇杆连续滚动、十字键翻页/滑动、双指缩放。
4. **固定坐标映射（仿 G-Touch）**
   - 支持在任意普通应用上层唤起悬浮编辑器，拖拽虚拟按键至屏幕指定位置，按横竖屏归一化坐标保存，并支持按前台应用包名自动切换方案。
5. **四种工作模式**
   - `鼠标模式`、`触控模式`、`混合模式`、`原生模式`；支持 `Menu` 键唤起悬浮快捷控制面板，以及 **`LB + RB` 长按** 随时一键开关全局映射。
6. **手柄实时检测与校准**
   - 展示设备名、VID/PID、Device ID、事件频率（Hz）、双摇杆实时坐标、LT/RT 模拟量、按键高亮布局、原始 Axis 数据，支持一键中心零点校准与右摇杆轴兼容切换（`Z/RZ ↔ RX/RY`）。

---

## 小米澎湃 OS 首次使用指南
1. 安装 `PadControl` APK 并插入 USB Type-C 手柄（确保手柄处于 **Android 原生 HID 模式**）。
2. 打开 App，在「首页」点击 **前往开启无障碍服务**，在系统「无障碍 → 已下载的应用」中开启 **PadControl 手柄全局触控服务**。
3. **澎湃 OS 后台保活建议**：
   - 在系统「应用设置 → PadControl」中开启 **自启动**；
   - 将 **省电策略** 设为 **无限制**；
   - 在多任务卡片中下拉锁定 PadControl，避免休眠后被杀。

---

## 本地编译与安装说明

### 1. Android Studio 打开编译
直接用 Android Studio 打开 `PadControl` 目录，等待 Gradle Sync 完成后点击 **Run** 或 **Build → Build APK(s)**。

### 2. 命令行编译 Debug APK
```powershell
cd PadControl
$env:JAVA_HOME = "D:\STM32CubeMX\jre"
$env:ANDROID_HOME = "D:\RC2027_main_project\MC02\build\android-sdk-std"
.\gradlew.bat testDebugUnitTest assembleDebug
```
编译产物路径：`app/build/outputs/apk/debug/app-debug.apk`

### 3. 安装到手机
- 直接将 `app-debug.apk` 发送到手机安装，或使用 ADB 安装：
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

---

## 系统限制与未经过真机验证项说明
- **系统安全限制**：Android 系统禁止无障碍手势操作受 `FLAG_SECURE` 或安全密码键盘保护的界面（如银行 App、支付密码输入框），属于系统级安全机制，遇到此类界面请使用手指操作。
- **未经过真机实测项（需在你的小米澎湃 OS + GameSir X5 Lite 上实机确认）**：
  1. Android 17 / 澎湃 OS 上 `AccessibilityService.setMotionEventSources(SOURCE_JOYSTICK)` 的实际后台事件分发延迟与 60/90/120Hz 实测帧率数据（代码中已内置手势延迟 `ms` 与事件频率 `Hz` 实时显示，装机后可在首页与设备测试页直接读取真实数值）。
  2. GameSir X5 Lite 在 Android 原生 HID 模式下右摇杆默认上报 `AXIS_Z/RZ` 还是 `AXIS_RX/RY`（已在「设备测试」页提供一键轴兼容切换与原始 Axis 实时查看）。
  3. 部分系统或应用对 `StrokeDescription.continueStroke` 连续拖动的灵敏度表现。
