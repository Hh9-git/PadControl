package com.padcontrol.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.padcontrol.app.model.CursorConfig
import com.padcontrol.app.model.CursorShape
import kotlin.math.roundToInt

private val CURSOR_COLOR_PRESETS = listOf(
    0xFF38BDF8.toInt(), // 科技蓝
    0xFFFFFFFF.toInt(), // 纯白
    0xFF34D399.toInt(), // 薄荷绿
    0xFFFACC15.toInt(), // 霓虹黄
    0xFFFB7185.toInt(), // 珊瑚红
    0xFFA78BFA.toInt()  // 极光紫
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MouseSettingsScreen(
    config: CursorConfig,
    onUpdate: ((CursorConfig) -> CursorConfig) -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("鼠标运动曲线与光标外观", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = onReset) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("恢复默认")
            }
        }

        // 1. 运动算法参数卡片
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("摇杆运动算法（径向死区 + 非线性积分）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                ParamSlider(
                    title = "摇杆死区 (d)",
                    valueText = "%.2f".format(config.deadzone),
                    value = config.deadzone,
                    range = 0.02f..0.35f,
                    onChange = { v -> onUpdate { it.copy(deadzone = v) } }
                )
                ParamSlider(
                    title = "最大移动速度 (Vmax)",
                    valueText = "${config.maxSpeedPxPerSec.roundToInt()} px/s",
                    value = config.maxSpeedPxPerSec,
                    range = 600f..3600f,
                    onChange = { v -> onUpdate { it.copy(maxSpeedPxPerSec = v) } }
                )
                ParamSlider(
                    title = "非线性指数 (γ)",
                    valueText = "%.2f".format(config.gamma),
                    value = config.gamma,
                    range = 1.0f..3.0f,
                    onChange = { v -> onUpdate { it.copy(gamma = v) } }
                )
                ParamSlider(
                    title = "LT 精细移动倍率",
                    valueText = "%.2fx".format(config.fineMultiplier),
                    value = config.fineMultiplier,
                    range = 0.10f..0.75f,
                    onChange = { v -> onUpdate { it.copy(fineMultiplier = v) } }
                )
                ParamSlider(
                    title = "RT 快速移动倍率",
                    valueText = "%.2fx".format(config.fastMultiplier),
                    value = config.fastMultiplier,
                    range = 1.2f..3.5f,
                    onChange = { v -> onUpdate { it.copy(fastMultiplier = v) } }
                )
                ParamSlider(
                    title = "右摇杆页面滚动速率",
                    valueText = "%.2fx".format(config.scrollSpeed),
                    value = config.scrollSpeed,
                    range = 0.4f..2.5f,
                    onChange = { v -> onUpdate { it.copy(scrollSpeed = v) } }
                )
            }
        }

        // 2. 手势判定时间卡片
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("操作判定与自动隐藏", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                ParamSlider(
                    title = "光标自动隐藏时间",
                    valueText = if (config.autoHideMs <= 0L) "永不隐藏" else "%.1f s".format(config.autoHideMs / 1000f),
                    value = config.autoHideMs.toFloat(),
                    range = 0f..10000f,
                    onChange = { v -> onUpdate { it.copy(autoHideMs = (v / 500f).roundToInt() * 500L) } }
                )
                ParamSlider(
                    title = "双击判定间隔",
                    valueText = "${config.doubleClickMs} ms",
                    value = config.doubleClickMs.toFloat(),
                    range = 150f..450f,
                    onChange = { v -> onUpdate { it.copy(doubleClickMs = (v / 10f).roundToInt() * 10L) } }
                )
                ParamSlider(
                    title = "长按拖动判定时间",
                    valueText = "${config.longPressMs} ms",
                    value = config.longPressMs.toFloat(),
                    range = 250f..900f,
                    onChange = { v -> onUpdate { it.copy(longPressMs = (v / 10f).roundToInt() * 10L) } }
                )
            }
        }

        // 3. 光标外观定制卡片
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("虚拟光标外观", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CursorShape.entries.forEach { shape ->
                        FilterChip(
                            selected = config.cursorShape == shape,
                            onClick = { onUpdate { it.copy(cursorShape = shape) } },
                            label = { Text(shape.label) }
                        )
                    }
                }

                Text("光标颜色", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CURSOR_COLOR_PRESETS.forEach { argb ->
                        val selected = config.cursorColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable { onUpdate { it.copy(cursorColorArgb = argb) } }
                        )
                    }
                }

                ParamSlider(
                    title = "光标大小",
                    valueText = "${config.cursorSizeDp.roundToInt()} dp",
                    value = config.cursorSizeDp,
                    range = 16f..48f,
                    onChange = { v -> onUpdate { it.copy(cursorSizeDp = v) } }
                )
                ParamSlider(
                    title = "光标透明度",
                    valueText = "${(config.cursorAlpha * 100).roundToInt()}%",
                    value = config.cursorAlpha,
                    range = 0.25f..1.0f,
                    onChange = { v -> onUpdate { it.copy(cursorAlpha = v) } }
                )
            }
        }
    }
}

@Composable
private fun ParamSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range
        )
        Spacer(Modifier.height(2.dp))
    }
}
