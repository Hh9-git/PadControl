package com.padcontrol.app.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.padcontrol.app.engine.CursorPhysics
import com.padcontrol.app.engine.PadRuntimeBus
import com.padcontrol.app.model.CursorConfig
import com.padcontrol.app.model.CursorShape
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 全局虚拟鼠标悬浮层管理器。
 * 使用 TYPE_ACCESSIBILITY_OVERLAY + FLAG_NOT_TOUCHABLE，完全不阻挡手指正常触摸。
 * 使用 Choreographer 帧同步（自适应 60/90/120Hz），摇杆归中时自动停止帧回调以降低 CPU 占用。
 */
class CursorOverlayManager(
    private val context: Context,
    private val onCursorMoved: (x: Float, y: Float) -> Unit
) : Choreographer.FrameCallback {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val choreographer = Choreographer.getInstance()
    private val stepOut = CursorPhysics.StepResult()

    private var config: CursorConfig = CursorConfig()
    private var cursorView: CursorView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    var screenWidth: Float = 1080f
        private set
    var screenHeight: Float = 2400f
        private set

    var cursorX: Float = 540f
        private set
    var cursorY: Float = 1200f
        private set

    private var stickX: Float = 0f
    private var stickY: Float = 0f
    private var speedMultiplier: Float = 1f
    private var frameLoopActive = false
    private var lastFrameNanos = 0L
    private var manuallyHidden = false
    private var visible = false

    private val autoHideRunnable = Runnable {
        if (!frameLoopActive) {
            setVisibleInternal(false)
        }
    }

    fun attach() {
        updateDisplayMetrics()
        cursorX = screenWidth * 0.5f
        cursorY = screenHeight * 0.5f
        if (cursorView != null) return

        val view = CursorView(context).apply {
            updateStyle(config)
        }
        val sizePx = dpToPx(config.cursorSizeDp + 16f)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cursorX - sizePx / 2f).roundToInt()
            y = (cursorY - sizePx / 2f).roundToInt()
        }

        runCatching {
            windowManager.addView(view, params)
            cursorView = view
            layoutParams = params
            setVisibleInternal(false)
        }
    }

    fun detach() {
        stopFrameLoop()
        mainHandler.removeCallbacks(autoHideRunnable)
        cursorView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        cursorView = null
        layoutParams = null
    }

    fun updateDisplayMetrics() {
        val (newW, newH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            bounds.width().coerceAtLeast(100).toFloat() to bounds.height().coerceAtLeast(100).toFloat()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(100).toFloat() to dm.heightPixels.coerceAtLeast(100).toFloat()
        }
        val rx = if (screenWidth > 0f) cursorX / screenWidth else 0.5f
        val ry = if (screenHeight > 0f) cursorY / screenHeight else 0.5f
        screenWidth = newW
        screenHeight = newH
        cursorX = (rx * screenWidth).coerceIn(0f, screenWidth)
        cursorY = (ry * screenHeight).coerceIn(0f, screenHeight)
        applyWindowPosition()
    }

    fun updateConfig(newConfig: CursorConfig) {
        config = newConfig
        val view = cursorView ?: return
        val params = layoutParams ?: return
        val sizePx = dpToPx(config.cursorSizeDp + 16f)
        params.width = sizePx
        params.height = sizePx
        view.updateStyle(config)
        applyWindowPosition()
    }

    fun updateStickInput(x: Float, y: Float, multiplier: Float) {
        stickX = x
        stickY = y
        speedMultiplier = multiplier
        val r = hypot(x.toDouble(), y.toDouble()).toFloat()
        if (r > config.deadzone) {
            if (!manuallyHidden) {
                setVisibleInternal(true)
                scheduleAutoHide()
            }
            startFrameLoop()
        } else {
            stopFrameLoop()
            scheduleAutoHide()
        }
    }

    fun setDragVisual(dragging: Boolean) {
        cursorView?.setDragging(dragging)
    }

    fun centerCursor() {
        updateDisplayMetrics()
        cursorX = screenWidth * 0.5f
        cursorY = screenHeight * 0.5f
        manuallyHidden = false
        setVisibleInternal(true)
        applyWindowPosition()
        scheduleAutoHide()
        PadRuntimeBus.updateState { it.copy(cursorX = cursorX, cursorY = cursorY, cursorVisible = true) }
    }

    fun toggleVisibility(): Boolean {
        manuallyHidden = !manuallyHidden
        setVisibleInternal(!manuallyHidden)
        if (!manuallyHidden) scheduleAutoHide()
        return !manuallyHidden
    }

    fun wakeCursor() {
        if (!manuallyHidden) {
            setVisibleInternal(true)
            scheduleAutoHide()
        }
    }

    fun hideNow() {
        stopFrameLoop()
        stickX = 0f
        stickY = 0f
        setVisibleInternal(false)
    }

    private fun startFrameLoop() {
        if (frameLoopActive) return
        frameLoopActive = true
        lastFrameNanos = 0L
        choreographer.postFrameCallback(this)
    }

    private fun stopFrameLoop() {
        if (!frameLoopActive) return
        frameLoopActive = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!frameLoopActive) return
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameTimeNanos
            choreographer.postFrameCallback(this)
            return
        }
        val dtSec = (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
        lastFrameNanos = frameTimeNanos

        CursorPhysics.computeStep(
            oldX = cursorX,
            oldY = cursorY,
            rawX = stickX,
            rawY = stickY,
            dtSec = dtSec,
            config = config,
            speedMultiplier = speedMultiplier,
            maxX = screenWidth,
            maxY = screenHeight,
            out = stepOut
        )

        if (stepOut.moved) {
            cursorX = stepOut.newX
            cursorY = stepOut.newY
            applyWindowPosition()
            onCursorMoved(cursorX, cursorY)
            PadRuntimeBus.updateState { it.copy(cursorX = cursorX, cursorY = cursorY, cursorVisible = visible) }
            scheduleAutoHide()
        }

        if (frameLoopActive) {
            choreographer.postFrameCallback(this)
        }
    }

    private fun applyWindowPosition() {
        val view = cursorView ?: return
        val params = layoutParams ?: return
        val half = params.width / 2f
        params.x = (cursorX - half).roundToInt()
        params.y = (cursorY - half).roundToInt()
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun setVisibleInternal(show: Boolean) {
        visible = show
        cursorView?.visibility = if (show) View.VISIBLE else View.GONE
        PadRuntimeBus.updateState { it.copy(cursorVisible = show) }
    }

    private fun scheduleAutoHide() {
        mainHandler.removeCallbacks(autoHideRunnable)
        if (config.autoHideMs > 0L) {
            mainHandler.postDelayed(autoHideRunnable, config.autoHideMs)
        }
    }

    private fun dpToPx(dp: Float): Int =
        (dp * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(24)

    /**
     * 高性能零分配自绘光标 View。
     */
    private class CursorView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 3f
        }
        private val dragRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#38BDF8")
            strokeWidth = 4f
        }
        private val arrowPath = Path()
        private var shape: CursorShape = CursorShape.ARROW
        private var cursorSizePx: Float = 64f
        private var isDragging = false

        fun updateStyle(cfg: CursorConfig) {
            shape = cfg.cursorShape
            cursorSizePx = cfg.cursorSizeDp * resources.displayMetrics.density
            fillPaint.color = cfg.cursorColorArgb
            alpha = cfg.cursorAlpha.coerceIn(0.15f, 1f)
            invalidate()
        }

        fun setDragging(dragging: Boolean) {
            if (isDragging != dragging) {
                isDragging = dragging
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = cursorSizePx * 0.42f

            if (isDragging) {
                canvas.drawCircle(cx, cy, r * 1.15f, dragRingPaint)
            }

            when (shape) {
                CursorShape.ARROW -> {
                    arrowPath.reset()
                    arrowPath.moveTo(cx, cy)
                    arrowPath.lineTo(cx, cy + cursorSizePx * 0.62f)
                    arrowPath.lineTo(cx + cursorSizePx * 0.19f, cy + cursorSizePx * 0.44f)
                    arrowPath.lineTo(cx + cursorSizePx * 0.34f, cy + cursorSizePx * 0.72f)
                    arrowPath.lineTo(cx + cursorSizePx * 0.44f, cy + cursorSizePx * 0.67f)
                    arrowPath.lineTo(cx + cursorSizePx * 0.29f, cy + cursorSizePx * 0.39f)
                    arrowPath.lineTo(cx + cursorSizePx * 0.52f, cy + cursorSizePx * 0.39f)
                    arrowPath.close()
                    canvas.drawPath(arrowPath, fillPaint)
                    canvas.drawPath(arrowPath, strokePaint)
                }
                CursorShape.DOT -> {
                    canvas.drawCircle(cx, cy, r, fillPaint)
                    canvas.drawCircle(cx, cy, r, strokePaint)
                }
                CursorShape.RING -> {
                    val ringPaint = Paint(fillPaint).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 6f
                    }
                    canvas.drawCircle(cx, cy, r, ringPaint)
                    canvas.drawCircle(cx, cy, 4f, fillPaint)
                }
                CursorShape.CROSSHAIR -> {
                    val linePaint = Paint(fillPaint).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 4.5f
                    }
                    canvas.drawLine(cx - r, cy, cx + r, cy, linePaint)
                    canvas.drawLine(cx, cy - r, cx, cy + r, linePaint)
                    canvas.drawCircle(cx, cy, r * 0.55f, strokePaint)
                }
            }
        }
    }
}
