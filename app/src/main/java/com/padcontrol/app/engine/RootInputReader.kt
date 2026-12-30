package com.padcontrol.app.engine

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs

/**
 * 基于 Root (su) 直读 Linux 内核 /dev/input/eventX 的后台模拟摇杆采集引擎。
 * 彻底突破 Android 10~13 无障碍服务不支持后台 onMotionEvent 的系统限制，
 * 让已 Root 的 OPPO Reno4 SE 等机型也能享受完整模拟量双摇杆控鼠、滚轮与虚拟轮盘！
 */
class RootInputReader(
    private val scope: CoroutineScope,
    private val onStatusChanged: (active: Boolean, devicePath: String, message: String) -> Unit,
    private val onMotionFrame: (
        rawLx: Float,
        rawLy: Float,
        rawRx: Float,
        rawRy: Float,
        lt: Float,
        rt: Float,
        hatX: Float,
        hatY: Float,
        rawAxes: Map<String, Float>
    ) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var readerJob: Job? = null
    @Volatile
    private var activeProcess: Process? = null

    data class AxisRange(val min: Int, val max: Int)
    data class DiscoveredGamepad(
        val path: String,
        val name: String,
        val axes: Map<Int, AxisRange>,
        val rightIsRxRy: Boolean
    )

    fun start() {
        stop()
        readerJob = scope.launch(Dispatchers.IO) {
            val found = discoverGamepadNode()
            if (found == null) {
                notifyStatus(false, "", "未发现 Root 权限或未检测到手柄 /dev/input 节点（请确认已授权 su 且开启 OTG）")
                return@launch
            }
            notifyStatus(true, found.path, "Root 直读已连接：${found.name} (${found.path})")
            runGeteventLoop(found)
        }
    }

    fun stop() {
        readerJob?.cancel()
        readerJob = null
        activeProcess?.let { p -> runCatching { p.destroy() } }
        activeProcess = null
        notifyStatus(false, "", "Root 直读未开启")
    }

    private fun discoverGamepadNode(): DiscoveredGamepad? {
        return runCatching {
            val proc = ProcessBuilder("su", "-c", "getevent -p").redirectErrorStream(true).start()
            val text = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            proc.waitFor()
            if (text.isBlank()) return null

            val blocks = text.split(Regex("(?=add device \\d+:)"))
            var best: DiscoveredGamepad? = null
            var bestScore = -1

            for (block in blocks) {
                val pathMatch = Regex("add device \\d+:\\s*(/dev/input/event\\d+)").find(block) ?: continue
                val path = pathMatch.groupValues[1]
                val name = Regex("name:\\s*\"([^\"]*)\"").find(block)?.groupValues?.get(1) ?: "Gamepad"

                // 排除触摸屏（含 ABS_MT_POSITION_X 0035）
                if (block.contains("0035  :") || block.contains("0035 :")) continue

                val axes = mutableMapOf<Int, AxisRange>()
                val absRegex = Regex("^\\s*([0-9a-fA-F]{4})\\s*:.*min\\s+(-?\\d+),\\s*max\\s+(-?\\d+)", RegexOption.MULTILINE)
                absRegex.findAll(block).forEach { m ->
                    val code = m.groupValues[1].toInt(16)
                    val min = m.groupValues[2].toInt()
                    val max = m.groupValues[3].toInt()
                    if (max > min) axes[code] = AxisRange(min, max)
                }

                // 必须至少具备 ABS_X (0x00) 和 ABS_Y (0x01)
                if (!axes.containsKey(0x00) || !axes.containsKey(0x01)) continue

                var score = 0
                if (block.contains("0130")) score += 50 // BTN_SOUTH (A)
                if (block.contains("0131")) score += 20 // BTN_EAST (B)
                if (axes.containsKey(0x02) || axes.containsKey(0x03)) score += 20 // 右摇杆
                if (axes.containsKey(0x05) || axes.containsKey(0x04)) score += 20
                if (name.contains("GameSir", true) || name.contains("Gamepad", true) ||
                    name.contains("Controller", true) || name.contains("Xbox", true) ||
                    name.contains("Joystick", true)
                ) {
                    score += 40
                }

                if (score > bestScore) {
                    bestScore = score
                    // 如果有 ABS_RX(0x03) & ABS_RY(0x04) 且没有 ABS_Z(0x02)/ABS_RZ(0x05) 作为双轴，则优先 RX/RY
                    val hasZ = axes.containsKey(0x02) && axes.containsKey(0x05)
                    val hasRx = axes.containsKey(0x03) && axes.containsKey(0x04)
                    best = DiscoveredGamepad(path, name, axes, rightIsRxRy = (!hasZ && hasRx))
                }
            }
            if (bestScore >= 20) best else null
        }.getOrNull()
    }

    private fun runGeteventLoop(dev: DiscoveredGamepad) {
        val rawMap = mutableMapOf<Int, Int>()
        val normSigned = { code: Int ->
            val range = dev.axes[code]
            val v = rawMap[code]
            if (range == null || v == null) {
                0f
            } else {
                val mid = (range.min + range.max) * 0.5f
                val half = (range.max - range.min) * 0.5f
                if (half > 1e-3f) ((v - mid) / half).coerceIn(-1f, 1f) else 0f
            }
        }
        val normTrigger = { code: Int ->
            val range = dev.axes[code]
            val v = rawMap[code]
            if (range == null || v == null) {
                0f
            } else {
                val span = (range.max - range.min).toFloat()
                if (span > 1e-3f) ((v - range.min) / span).coerceIn(0f, 1f) else 0f
            }
        }

        try {
            val proc = ProcessBuilder("su", "-c", "getevent ${dev.path}").redirectErrorStream(true).start()
            activeProcess = proc
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            var dirty = false

            while (scope.isActive) {
                val line = reader.readLine() ?: break
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size < 3) continue
                val type = parts[0].toIntOrNull(16) ?: continue
                val code = parts[1].toIntOrNull(16) ?: continue
                // getevent 输出 32 位无符号十六进制，需转回有符号 Int（如 ffffffff -> -1）
                val value = parts[2].toLongOrNull(16)?.toInt() ?: continue

                if (type == 0x03) { // EV_ABS
                    rawMap[code] = value
                    dirty = true
                } else if (type == 0x00 && code == 0x00 && dirty) { // EV_SYN / SYN_REPORT
                    dirty = false
                    val lx = normSigned(0x00)
                    val ly = normSigned(0x01)
                    val rx = if (dev.rightIsRxRy) normSigned(0x03) else normSigned(0x02)
                    val ry = if (dev.rightIsRxRy) normSigned(0x04) else normSigned(0x05)
                    val lt = maxOf(
                        if (dev.axes.containsKey(0x0a)) normTrigger(0x0a) else 0f, // ABS_BRAKE
                        if (dev.rightIsRxRy && dev.axes.containsKey(0x02)) normTrigger(0x02) else 0f // Xbox 布局 ABS_Z=LT
                    )
                    val rt = maxOf(
                        if (dev.axes.containsKey(0x09)) normTrigger(0x09) else 0f, // ABS_GAS
                        if (dev.rightIsRxRy && dev.axes.containsKey(0x05)) normTrigger(0x05) else 0f // Xbox 布局 ABS_RZ=RT
                    )
                    val hatX = (rawMap[0x10] ?: 0).toFloat().coerceIn(-1f, 1f)
                    val hatY = (rawMap[0x11] ?: 0).toFloat().coerceIn(-1f, 1f)

                    val axesSnapshot = mapOf(
                        "ABS_X" to lx,
                        "ABS_Y" to ly,
                        "ABS_Z" to normSigned(0x02),
                        "ABS_RZ" to normSigned(0x05),
                        "ABS_RX" to normSigned(0x03),
                        "ABS_RY" to normSigned(0x04),
                        "LT" to lt,
                        "RT" to rt,
                        "HAT_X" to hatX,
                        "HAT_Y" to hatY
                    )
                    mainHandler.post {
                        onMotionFrame(lx, ly, rx, ry, lt, rt, hatX, hatY, axesSnapshot)
                    }
                }
            }
        } catch (_: Exception) {
            // 进程被主动停止或手柄拔出
        } finally {
            activeProcess = null
            notifyStatus(false, "", "Root 直读已停止")
        }
    }

    private fun notifyStatus(active: Boolean, path: String, msg: String) {
        mainHandler.post {
            onStatusChanged(active, path, msg)
        }
    }

    companion object {
        fun hasActiveStick(lx: Float, ly: Float, rx: Float, ry: Float, dz: Float): Boolean =
            abs(lx) > dz || abs(ly) > dz || abs(rx) > dz || abs(ry) > dz
    }
}
