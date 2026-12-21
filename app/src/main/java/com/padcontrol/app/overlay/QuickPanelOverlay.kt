package com.padcontrol.app.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.padcontrol.app.model.WorkMode

/**
 * 悬浮快捷控制面板（Menu 键或 App 内一键唤起），随时切换模式、暂停映射、打开固定坐标编辑器或紧急退出。
 */
class QuickPanelOverlay(
    private val context: Context,
    private val onSelectMode: (WorkMode) -> Unit,
    private val onToggleMapping: () -> Unit,
    private val onOpenEditor: () -> Unit,
    private val onCenterCursor: () -> Unit,
    private val onEmergencyStop: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: View? = null

    val isShowing: Boolean get() = rootView != null

    fun toggle(currentMode: WorkMode, mappingEnabled: Boolean) {
        if (isShowing) dismiss() else show(currentMode, mappingEnabled)
    }

    fun show(currentMode: WorkMode, mappingEnabled: Boolean) {
        dismiss()
        val dp = context.resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0F172A"))
                cornerRadius = 20 * dp
                setStroke((1.5f * dp).toInt(), Color.parseColor("#38BDF8"))
            }
        }

        val title = TextView(context).apply {
            text = "PadControl 快捷控制面板"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 0, 0, (10 * dp).toInt())
        }
        container.addView(title)

        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        WorkMode.entries.forEach { mode ->
            val btn = makePillButton(mode.label, mode == currentMode, dp) {
                onSelectMode(mode)
                dismiss()
            }
            modeRow.addView(btn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), (8 * dp).toInt())
            })
        }
        container.addView(modeRow)

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        actionRow.addView(
            makePillButton(if (mappingEnabled) "暂停映射" else "恢复映射", !mappingEnabled, dp) {
                onToggleMapping()
                dismiss()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), (8 * dp).toInt())
            }
        )
        actionRow.addView(
            makePillButton("编辑固定坐标", false, dp) {
                dismiss()
                onOpenEditor()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), (8 * dp).toInt())
            }
        )
        container.addView(actionRow)

        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottomRow.addView(
            makePillButton("光标居中", false, dp) {
                onCenterCursor()
                dismiss()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), 0)
            }
        )
        bottomRow.addView(
            makePillButton("紧急停止", false, dp, accentColor = "#EF4444") {
                onEmergencyStop()
                dismiss()
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), 0)
            }
        )
        bottomRow.addView(
            makePillButton("关闭", false, dp, accentColor = "#475569") { dismiss() },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f).apply {
                setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), 0)
            }
        )
        container.addView(bottomRow)

        val params = WindowManager.LayoutParams(
            (320 * dp).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        runCatching {
            windowManager.addView(container, params)
            rootView = container
        }
    }

    fun dismiss() {
        rootView?.let { v -> runCatching { windowManager.removeView(v) } }
        rootView = null
    }

    private fun makePillButton(
        text: String,
        selected: Boolean,
        dp: Float,
        accentColor: String? = null,
        onClick: () -> Unit
    ): Button = Button(context).apply {
        this.text = text
        isAllCaps = false
        textSize = 12f
        setTextColor(Color.WHITE)
        setPadding((6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt())
        minHeight = 0
        minimumHeight = 0
        background = GradientDrawable().apply {
            val bg = when {
                accentColor != null -> Color.parseColor(accentColor)
                selected -> Color.parseColor("#0284C7")
                else -> Color.parseColor("#1E293B")
            }
            setColor(bg)
            cornerRadius = 12 * dp
        }
        setOnClickListener { onClick() }
    }
}
