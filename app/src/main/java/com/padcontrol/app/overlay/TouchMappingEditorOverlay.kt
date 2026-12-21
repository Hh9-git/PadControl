package com.padcontrol.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.padcontrol.app.model.PadButton
import com.padcontrol.app.model.SwipeDirection
import com.padcontrol.app.model.TouchActionType
import com.padcontrol.app.model.TouchPointMapping
import com.padcontrol.app.model.TouchProfile
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 仿盖世小鸡 G-Touch 的自由悬浮坐标映射编辑器。
 * - 支持自由任选实体按键或左/右摇杆（LS/RS），不按固定顺序；
 * - 点击任意已放置映射点，可自由修改绑定按键、动作类型、滑动方向、触发时长/轮盘半径或删除；
 * - 按横竖屏独立归一化保存坐标。
 */
class TouchMappingEditorOverlay(
    private val context: Context,
    private val onSaveProfile: (TouchProfile) -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootLayout: FrameLayout? = null
    private var modalOverlay: FrameLayout? = null
    private var currentProfile: TouchProfile? = null
    private val editingMappings = mutableListOf<TouchPointMapping>()

    val isShowing: Boolean get() = rootLayout != null

    @SuppressLint("ClickableViewAccessibility")
    fun show(profile: TouchProfile) {
        dismiss()
        currentProfile = profile
        editingMappings.clear()
        editingMappings.addAll(profile.mappings)

        val dp = context.resources.displayMetrics.density
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val root = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#55000000"))
        }

        val badgesLayer = FrameLayout(context)
        root.addView(badgesLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val modalLayer = FrameLayout(context).apply { visibility = View.GONE }
        modalOverlay = modalLayer

        fun screenBounds(): Pair<Float, Float> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.maximumWindowMetrics.bounds
            b.width().toFloat().coerceAtLeast(100f) to b.height().toFloat().coerceAtLeast(100f)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.toFloat().coerceAtLeast(100f) to dm.heightPixels.toFloat().coerceAtLeast(100f)
        }

        lateinit var renderBadges: () -> Unit

        fun closeModal() {
            modalLayer.removeAllViews()
            modalLayer.visibility = View.GONE
        }

        fun makeBtn(label: String, bgHex: String, onClick: () -> Unit): Button = Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 11.5f
            setTextColor(Color.WHITE)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding((10 * dp).toInt(), (7 * dp).toInt(), (10 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 10 * dp
            }
            setOnClickListener { onClick() }
        }

        fun showButtonPickerModal(onPick: (PadButton) -> Unit) {
            modalLayer.removeAllViews()
            modalLayer.visibility = View.VISIBLE
            modalLayer.setBackgroundColor(Color.parseColor("#88000000"))

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F50F172A"))
                    cornerRadius = 18 * dp
                    setStroke((1.5f * dp).toInt(), Color.parseColor("#38BDF8"))
                }
            }
            card.addView(TextView(context).apply {
                text = "自由选择要映射的按键或摇杆"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(0, 0, 0, (10 * dp).toInt())
            })

            val usedButtons = editingMappings.filter { it.isLandscape == isLandscape }.map { it.button }.toSet()
            val grid = GridLayout(context).apply { columnCount = 3 }
            PadButton.entries.forEach { btn ->
                val isUsed = btn in usedButtons
                val bg = when {
                    btn.isStick -> "#0E7490"
                    isUsed -> "#334155"
                    else -> "#1E293B"
                }
                val b = makeBtn(if (isUsed) "${btn.label} ✓" else btn.label, bg) {
                    closeModal()
                    onPick(btn)
                }
                val glp = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt())
                }
                grid.addView(b, glp)
            }
            val scroll = ScrollView(context).apply { addView(grid) }
            card.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (260 * dp).toInt()))
            card.addView(
                makeBtn("取消", "#475569") { closeModal() },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (10 * dp).toInt()
                }
            )
            modalLayer.addView(
                card,
                FrameLayout.LayoutParams((320 * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.CENTER
                }
            )
        }

        fun showPointEditModal(mappingId: String) {
            val idx = editingMappings.indexOfFirst { it.id == mappingId }
            if (idx < 0) return
            var cur = editingMappings[idx]

            modalLayer.removeAllViews()
            modalLayer.visibility = View.VISIBLE
            modalLayer.setBackgroundColor(Color.parseColor("#88000000"))

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F50F172A"))
                    cornerRadius = 18 * dp
                    setStroke((1.5f * dp).toInt(), Color.parseColor("#38BDF8"))
                }
            }

            val header = TextView(context).apply {
                text = "编辑映射点：${cur.button.label}"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(0, 0, 0, (8 * dp).toInt())
            }
            card.addView(header)

            // 1. 自由重选按键/摇杆
            card.addView(
                makeBtn("更换绑定按键 / 摇杆（当前：${cur.button.label}）", "#1E293B") {
                    showButtonPickerModal { picked ->
                        val nextType = if (picked.isStick) TouchActionType.VIRTUAL_STICK else if (cur.actionType == TouchActionType.VIRTUAL_STICK) TouchActionType.TAP else cur.actionType
                        editingMappings[idx] = cur.copy(button = picked, label = picked.label, actionType = nextType)
                        renderBadges()
                        showPointEditModal(mappingId)
                    }
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (8 * dp).toInt()
                }
            )

            // 2. 自由选择动作类型
            card.addView(TextView(context).apply {
                text = "动作类型（自由点选）"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 11.5f
            })
            val typeGrid = GridLayout(context).apply { columnCount = 3 }
            TouchActionType.entries.forEach { t ->
                val b = makeBtn(t.label, if (cur.actionType == t) "#0284C7" else "#1E293B") {
                    cur = cur.copy(actionType = t)
                    editingMappings[idx] = cur
                    renderBadges()
                    showPointEditModal(mappingId)
                }
                typeGrid.addView(b, GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((3 * dp).toInt(), (4 * dp).toInt(), (3 * dp).toInt(), (4 * dp).toInt())
                })
            }
            card.addView(typeGrid)

            // 3. 若为滑动，自由选方向
            if (cur.actionType == TouchActionType.SWIPE) {
                card.addView(TextView(context).apply {
                    text = "滑动方向"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 11.5f
                    setPadding(0, (6 * dp).toInt(), 0, 0)
                })
                val dirRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                SwipeDirection.entries.forEach { d ->
                    dirRow.addView(
                        makeBtn(d.label, if (cur.swipeDirection == d) "#0284C7" else "#1E293B") {
                            cur = cur.copy(swipeDirection = d)
                            editingMappings[idx] = cur
                            renderBadges()
                            showPointEditModal(mappingId)
                        },
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            setMargins((3 * dp).toInt(), (4 * dp).toInt(), (3 * dp).toInt(), 0)
                        }
                    )
                }
                card.addView(dirRow)
            }

            // 4. 参数微调（摇杆半径或触发时长）
            val paramRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
            }
            if (cur.actionType == TouchActionType.VIRTUAL_STICK) {
                val lbl = TextView(context).apply {
                    text = "轮盘半径：${(cur.radiusNorm * 100).roundToInt()}%"
                    setTextColor(Color.WHITE)
                    textSize = 12f
                }
                paramRow.addView(lbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                paramRow.addView(makeBtn("－", "#334155") {
                    cur = cur.copy(radiusNorm = (cur.radiusNorm - 0.02f).coerceIn(0.06f, 0.32f))
                    editingMappings[idx] = cur
                    renderBadges()
                    showPointEditModal(mappingId)
                })
                paramRow.addView(makeBtn("＋", "#334155") {
                    cur = cur.copy(radiusNorm = (cur.radiusNorm + 0.02f).coerceIn(0.06f, 0.32f))
                    editingMappings[idx] = cur
                    renderBadges()
                    showPointEditModal(mappingId)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = (6 * dp).toInt()
                    }
                })
            } else {
                val lbl = TextView(context).apply {
                    text = "触发时长：${cur.durationMs} ms"
                    setTextColor(Color.WHITE)
                    textSize = 12f
                }
                paramRow.addView(lbl, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                paramRow.addView(makeBtn("-40", "#334155") {
                    cur = cur.copy(durationMs = (cur.durationMs - 40L).coerceIn(30L, 2000L))
                    editingMappings[idx] = cur
                    showPointEditModal(mappingId)
                })
                paramRow.addView(makeBtn("+40", "#334155") {
                    cur = cur.copy(durationMs = (cur.durationMs + 40L).coerceIn(30L, 2000L))
                    editingMappings[idx] = cur
                    showPointEditModal(mappingId)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = (6 * dp).toInt()
                    }
                })
            }
            card.addView(paramRow)

            // 5. 底部删除与完成按钮
            val footRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            footRow.addView(
                makeBtn("删除此点", "#EF4444") {
                    editingMappings.removeAt(idx)
                    closeModal()
                    renderBadges()
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (6 * dp).toInt() }
            )
            footRow.addView(
                makeBtn("完成", "#10B981") { closeModal() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            card.addView(footRow)

            modalLayer.addView(
                card,
                FrameLayout.LayoutParams((320 * dp).toInt(), FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.CENTER
                }
            )
        }

        renderBadges = {
            badgesLayer.removeAllViews()
            val (sw, sh) = screenBounds()

            editingMappings.filter { it.isLandscape == isLandscape }.forEach { mapping ->
                val isStickWheel = mapping.actionType == TouchActionType.VIRTUAL_STICK || mapping.button.isStick
                val badgeSize = if (isStickWheel) {
                    (mapping.radiusNorm * minOf(sw, sh) * 2f).roundToInt().coerceIn((78 * dp).toInt(), (190 * dp).toInt())
                } else {
                    (58 * dp).roundToInt()
                }

                val badge = TextView(context).apply {
                    text = if (isStickWheel) "${mapping.button.label}\n轮盘" else "${mapping.button.name}\n${mapping.actionType.label.take(2)}"
                    gravity = Gravity.CENTER
                    textSize = if (isStickWheel) 12f else 11f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor(if (isStickWheel) "#550EA5E9" else "#CC0284C7"))
                        setStroke((2 * dp).toInt(), Color.WHITE)
                    }
                }
                val lp = FrameLayout.LayoutParams(badgeSize, badgeSize).apply {
                    leftMargin = (mapping.xNorm * sw - badgeSize / 2f).roundToInt().coerceIn(0, (sw - badgeSize).toInt().coerceAtLeast(0))
                    topMargin = (mapping.yNorm * sh - badgeSize / 2f).roundToInt().coerceIn(0, (sh - badgeSize).toInt().coerceAtLeast(0))
                }

                var downRawX = 0f
                var downRawY = 0f
                var startLeft = 0
                var startTop = 0
                var moved = false

                badge.setOnTouchListener { v, event ->
                    val params = v.layoutParams as FrameLayout.LayoutParams
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downRawX = event.rawX
                            downRawY = event.rawY
                            startLeft = params.leftMargin
                            startTop = params.topMargin
                            moved = false
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.rawX - downRawX
                            val dy = event.rawY - downRawY
                            if (hypot(dx.toDouble(), dy.toDouble()) > 6 * dp) moved = true
                            params.leftMargin = (startLeft + dx).roundToInt().coerceIn(0, (sw - badgeSize).toInt().coerceAtLeast(0))
                            params.topMargin = (startTop + dy).roundToInt().coerceIn(0, (sh - badgeSize).toInt().coerceAtLeast(0))
                            v.layoutParams = params
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val idx = editingMappings.indexOfFirst { it.id == mapping.id }
                            if (idx >= 0) {
                                if (moved) {
                                    val nx = ((params.leftMargin + badgeSize / 2f) / sw).coerceIn(0.02f, 0.98f)
                                    val ny = ((params.topMargin + badgeSize / 2f) / sh).coerceIn(0.02f, 0.98f)
                                    editingMappings[idx] = editingMappings[idx].copy(xNorm = nx, yNorm = ny)
                                } else {
                                    showPointEditModal(mapping.id)
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }
                badgesLayer.addView(badge, lp)
            }
        }

        // 顶部工具栏
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE0F172A"))
                cornerRadius = 16 * dp
            }
        }

        topBar.addView(
            TextView(context).apply {
                text = "${profile.name} · ${if (isLandscape) "横屏" else "竖屏"}"
                setTextColor(Color.WHITE)
                textSize = 13f
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        fun addBarBtn(label: String, colorHex: String, onClick: () -> Unit) {
            topBar.addView(
                makeBtn(label, colorHex, onClick),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = (6 * dp).toInt()
                }
            )
        }

        addBarBtn("＋ 添加", "#0284C7") {
            showButtonPickerModal { picked ->
                val isStick = picked.isStick
                editingMappings.add(
                    TouchPointMapping(
                        id = "pt_${System.currentTimeMillis()}",
                        button = picked,
                        label = picked.label,
                        xNorm = if (picked == PadButton.LEFT_STICK) 0.22f else if (picked == PadButton.RIGHT_STICK) 0.78f else 0.50f,
                        yNorm = if (isStick) 0.72f else 0.50f,
                        actionType = if (isStick) TouchActionType.VIRTUAL_STICK else TouchActionType.TAP,
                        radiusNorm = 0.14f,
                        isLandscape = isLandscape
                    )
                )
                renderBadges()
            }
        }

        addBarBtn("保存", "#10B981") {
            val saved = profile.copy(mappings = editingMappings.toList())
            onSaveProfile(saved)
            dismiss()
        }

        addBarBtn("取消", "#475569") { dismiss() }

        root.addView(
            topBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP
                setMargins((12 * dp).toInt(), (36 * dp).toInt(), (12 * dp).toInt(), 0)
            }
        )
        root.addView(modalLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            windowManager.addView(root, params)
            rootLayout = root
            renderBadges()
        }
    }

    fun dismiss() {
        modalOverlay = null
        rootLayout?.let { v -> runCatching { windowManager.removeView(v) } }
        rootLayout = null
    }
}
