package com.padcontrol.app.engine

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.padcontrol.app.model.SwipeDirection
import com.padcontrol.app.model.TouchActionType
import com.padcontrol.app.model.TouchPointMapping
import kotlin.math.hypot

/**
 * 基于 AccessibilityService.dispatchGesture 的触屏手势执行引擎。
 * 重点解决：
 * 1. 连续按住拖动（StrokeDescription.continueStroke）不中断；
 * 2. 防止高频事件取消上一次尚未完成的手势；
 * 3. 手柄断连或急停时立即释放按住状态。
 */
class GestureExecutor(private val service: AccessibilityService) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var gestureInFlight = false

    @Volatile
    private var dragging = false

    private var activeStroke: GestureDescription.StrokeDescription? = null
    private var lastDragX = 0f
    private var lastDragY = 0f
    private var pendingDragX = Float.NaN
    private var pendingDragY = Float.NaN
    private var pendingDragEnd = false

    private var rapidTapRunnable: Runnable? = null

    val isDragging: Boolean get() = dragging

    fun tap(x: Float, y: Float, durationMs: Long = 45L) {
        if (dragging) return
        val startNs = SystemClock.elapsedRealtimeNanos()
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(20L, 400L))
        dispatchSafe(GestureDescription.Builder().addStroke(stroke).build(), startNs)
    }

    fun doubleTap(x: Float, y: Float, intervalMs: Long = 110L) {
        if (dragging) return
        val startNs = SystemClock.elapsedRealtimeNanos()
        val p1 = Path().apply { moveTo(x, y) }
        val p2 = Path().apply { moveTo(x, y) }
        val s1 = GestureDescription.StrokeDescription(p1, 0L, 40L)
        val s2 = GestureDescription.StrokeDescription(p2, 40L + intervalMs.coerceIn(60L, 250L), 40L)
        val desc = GestureDescription.Builder().addStroke(s1).addStroke(s2).build()
        dispatchSafe(desc, startNs)
    }

    fun longPress(x: Float, y: Float, durationMs: Long = 550L) {
        if (dragging) return
        val startNs = SystemClock.elapsedRealtimeNanos()
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(300L, 2000L))
        dispatchSafe(GestureDescription.Builder().addStroke(stroke).build(), startNs)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 180L, allowSkipIfBusy: Boolean = false) {
        if (dragging) return
        if (allowSkipIfBusy && gestureInFlight) return
        val startNs = SystemClock.elapsedRealtimeNanos()
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(60L, 800L))
        dispatchSafe(GestureDescription.Builder().addStroke(stroke).build(), startNs)
    }

    fun pinch(cx: Float, cy: Float, zoomOut: Boolean, spanPx: Float = 260f, durationMs: Long = 260L) {
        if (dragging || gestureInFlight) return
        val startNs = SystemClock.elapsedRealtimeNanos()
        val startOffset = if (zoomOut) spanPx * 0.25f else spanPx * 0.85f
        val endOffset = if (zoomOut) spanPx * 0.85f else spanPx * 0.25f

        val p1 = Path().apply {
            moveTo(cx - startOffset, cy)
            lineTo(cx - endOffset, cy)
        }
        val p2 = Path().apply {
            moveTo(cx + startOffset, cy)
            lineTo(cx + endOffset, cy)
        }
        val desc = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p1, 0L, durationMs))
            .addStroke(GestureDescription.StrokeDescription(p2, 0L, durationMs))
            .build()
        dispatchSafe(desc, startNs)
    }

    /**
     * 开始连续拖动（按下不抬起，使用 willContinue = true）。
     */
    fun startDrag(x: Float, y: Float) {
        if (dragging) return
        dragging = true
        lastDragX = x
        lastDragY = y
        pendingDragX = Float.NaN
        pendingDragY = Float.NaN
        pendingDragEnd = false

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L, true)
        activeStroke = stroke
        PadRuntimeBus.updateState { it.copy(isDragging = true) }
        dispatchDragStroke(stroke)
    }

    /**
     * 拖动过程中跟随摇杆更新位置（带缓冲，不会取消正在进行的手势段）。
     */
    fun moveDrag(x: Float, y: Float) {
        if (!dragging) return
        if (gestureInFlight) {
            pendingDragX = x
            pendingDragY = y
            return
        }
        val prev = activeStroke ?: return
        if (hypot((x - lastDragX).toDouble(), (y - lastDragY).toDouble()) < 1.5) return

        val path = Path().apply {
            moveTo(lastDragX, lastDragY)
            lineTo(x, y)
        }
        lastDragX = x
        lastDragY = y
        val next = prev.continueStroke(path, 0L, 32L, true)
        activeStroke = next
        dispatchDragStroke(next)
    }

    /**
     * 抬起手指结束拖动。
     */
    fun endDrag(x: Float = lastDragX, y: Float = lastDragY) {
        if (!dragging) return
        if (gestureInFlight) {
            pendingDragX = x
            pendingDragY = y
            pendingDragEnd = true
            return
        }
        finishDragNow(x, y)
    }

    fun cancelAll() {
        stopRapidTap()
        if (dragging) {
            finishDragNow(lastDragX, lastDragY)
        }
        gestureInFlight = false
        pendingDragEnd = false
        pendingDragX = Float.NaN
        pendingDragY = Float.NaN
    }

    fun executeTouchMappingDown(mapping: TouchPointMapping, screenW: Float, screenH: Float) {
        val x = (mapping.xNorm * screenW).coerceIn(2f, screenW - 2f)
        val y = (mapping.yNorm * screenH).coerceIn(2f, screenH - 2f)
        when (mapping.actionType) {
            TouchActionType.TAP -> tap(x, y, mapping.durationMs)
            TouchActionType.LONG_PRESS -> longPress(x, y, mapping.durationMs.coerceAtLeast(400L))
            TouchActionType.RAPID_TAP -> startRapidTap(x, y, mapping.rapidIntervalMs)
            TouchActionType.SWIPE -> {
                val dist = mapping.swipeDistanceNorm * minOf(screenW, screenH)
                val (x2, y2) = when (mapping.swipeDirection) {
                    SwipeDirection.UP -> x to (y - dist).coerceAtLeast(4f)
                    SwipeDirection.DOWN -> x to (y + dist).coerceAtMost(screenH - 4f)
                    SwipeDirection.LEFT -> (x - dist).coerceAtLeast(4f) to y
                    SwipeDirection.RIGHT -> (x + dist).coerceAtMost(screenW - 4f) to y
                }
                swipe(x, y, x2, y2, mapping.durationMs.coerceAtLeast(100L))
            }
            TouchActionType.VIRTUAL_STICK -> Unit
        }
    }

    fun executeTouchMappingUp(mapping: TouchPointMapping) {
        if (mapping.actionType == TouchActionType.RAPID_TAP) {
            stopRapidTap()
        }
    }

    private fun startRapidTap(x: Float, y: Float, intervalMs: Long) {
        stopRapidTap()
        val interval = intervalMs.coerceIn(70L, 1000L)
        val r = object : Runnable {
            override fun run() {
                tap(x, y, 35L)
                mainHandler.postDelayed(this, interval)
            }
        }
        rapidTapRunnable = r
        mainHandler.post(r)
    }

    private fun stopRapidTap() {
        rapidTapRunnable?.let { mainHandler.removeCallbacks(it) }
        rapidTapRunnable = null
    }

    private fun finishDragNow(x: Float, y: Float) {
        val prev = activeStroke
        dragging = false
        activeStroke = null
        pendingDragEnd = false
        PadRuntimeBus.updateState { it.copy(isDragging = false) }
        if (prev != null) {
            val path = Path().apply {
                moveTo(lastDragX, lastDragY)
                lineTo(x, y)
            }
            val finalStroke = prev.continueStroke(path, 0L, 20L, false)
            dispatchSafe(GestureDescription.Builder().addStroke(finalStroke).build(), SystemClock.elapsedRealtimeNanos())
        }
    }

    private fun dispatchDragStroke(stroke: GestureDescription.StrokeDescription) {
        gestureInFlight = true
        val desc = GestureDescription.Builder().addStroke(stroke).build()
        val accepted = service.dispatchGesture(
            desc,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    if (pendingDragEnd) {
                        val tx = if (pendingDragX.isNaN()) lastDragX else pendingDragX
                        val ty = if (pendingDragY.isNaN()) lastDragY else pendingDragY
                        finishDragNow(tx, ty)
                    } else if (!pendingDragX.isNaN() && !pendingDragY.isNaN() && dragging) {
                        val tx = pendingDragX
                        val ty = pendingDragY
                        pendingDragX = Float.NaN
                        pendingDragY = Float.NaN
                        moveDrag(tx, ty)
                    }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    dragging = false
                    activeStroke = null
                    pendingDragEnd = false
                    PadRuntimeBus.updateState { it.copy(isDragging = false) }
                }
            },
            mainHandler
        )
        if (!accepted) {
            gestureInFlight = false
            dragging = false
            activeStroke = null
            PadRuntimeBus.updateState { it.copy(isDragging = false) }
        }
    }

    private fun dispatchSafe(desc: GestureDescription, startNs: Long) {
        gestureInFlight = true
        val accepted = service.dispatchGesture(
            desc,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    val latencyMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000f
                    PadRuntimeBus.updateState { it.copy(lastGestureLatencyMs = latencyMs) }
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                }
            },
            mainHandler
        )
        if (!accepted) {
            gestureInFlight = false
        }
    }
}
