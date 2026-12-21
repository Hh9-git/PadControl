package com.padcontrol.app.engine

import com.padcontrol.app.model.CursorConfig
import kotlin.math.hypot
import kotlin.math.pow

/**
 * 零分配、低延迟径向死区 + 非线性速度曲线 + 基于时间的鼠标运动积分算法。
 *
 * 算法公式：
 * - r = sqrt(x^2 + y^2)
 * - r' = clamp((r - d) / (1 - d), 0, 1)
 * - v = V_max * multiplier * (r')^gamma
 * - X_new = X_old + v * (x / r) * dt
 * - Y_new = Y_old + v * (y / r) * dt
 * 当 r == 0 或 r <= d 时速度直接置零，避免除零错误。
 */
object CursorPhysics {

    class StepResult {
        var newX: Float = 0f
        var newY: Float = 0f
        var speedPxPerSec: Float = 0f
        var moved: Boolean = false
    }

    fun computeStep(
        oldX: Float,
        oldY: Float,
        rawX: Float,
        rawY: Float,
        dtSec: Float,
        config: CursorConfig,
        speedMultiplier: Float,
        maxX: Float,
        maxY: Float,
        out: StepResult
    ) {
        val x = rawX.coerceIn(-1f, 1f)
        val y = rawY.coerceIn(-1f, 1f)
        val r = hypot(x.toDouble(), y.toDouble()).toFloat()
        val d = config.deadzone.coerceIn(0f, 0.9f)

        if (r <= 1e-6f || r <= d || dtSec <= 0f) {
            out.newX = oldX.coerceIn(0f, maxX)
            out.newY = oldY.coerceIn(0f, maxY)
            out.speedPxPerSec = 0f
            out.moved = false
            return
        }

        val rNorm = ((r - d) / (1f - d)).coerceIn(0f, 1f)
        val curved = rNorm.toDouble().pow(config.gamma.toDouble()).toFloat()
        val v = config.maxSpeedPxPerSec * speedMultiplier * curved
        val clampedDt = dtSec.coerceAtMost(0.05f) // 防止卡顿帧单步跳变过大

        val nx = (oldX + v * (x / r) * clampedDt).coerceIn(0f, maxX)
        val ny = (oldY + v * (y / r) * clampedDt).coerceIn(0f, maxY)

        out.newX = nx
        out.newY = ny
        out.speedPxPerSec = v
        out.moved = (nx != oldX || ny != oldY)
    }
}
