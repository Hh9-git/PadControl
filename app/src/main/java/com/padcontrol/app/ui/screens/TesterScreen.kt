package com.padcontrol.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.padcontrol.app.model.CalibrationConfig
import com.padcontrol.app.model.CursorConfig
import com.padcontrol.app.model.LiveGamepadState
import com.padcontrol.app.model.PadButton

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TesterScreen(
    liveState: LiveGamepadState,
    cursorConfig: CursorConfig,
    calibration: CalibrationConfig,
    onCalibrateCenter: () -> Unit,
    onUpdateCalibration: ((CalibrationConfig) -> CalibrationConfig) -> Unit,
    onResetCalibration: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 设备硬件信息卡
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("手柄硬件与事件频率", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("设备名称：${liveState.device.name}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "VID: 0x%04X   PID: 0x%04X   DeviceID: %d".format(
                        liveState.device.vendorId,
                        liveState.device.productId,
                        liveState.device.deviceId
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "事件频率：${liveState.eventHz} Hz · 死区：%.2f · 最近按键：${liveState.lastKeyName} (${liveState.lastKeyCode})".format(cursorConfig.deadzone),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // 2. 双摇杆实时可视化 + 扳机模拟量
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("左右摇杆 & 线性扳机实时监测", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StickVisualizer("左摇杆 (LS)", liveState.leftX, liveState.leftY, cursorConfig.deadzone)
                    StickVisualizer("右摇杆 (RS)", liveState.rightX, liveState.rightY, cursorConfig.deadzone)
                }
                TriggerBar("LT 扳机", liveState.lt)
                TriggerBar("RT 扳机", liveState.rt)
            }
        }

        // 3. 可视化按键高亮布局
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("实体按键按下状态高亮", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PadButton.physicalButtons.forEach { btn ->
                        val active = liveState.pressedKeyCodes.contains(btn.keyCode) ||
                            (btn == PadButton.LT && liveState.lt > calibration.triggerThreshold) ||
                            (btn == PadButton.RT && liveState.rt > calibration.triggerThreshold) ||
                            (btn == PadButton.DPAD_UP && liveState.hatY < -0.5f) ||
                            (btn == PadButton.DPAD_DOWN && liveState.hatY > 0.5f) ||
                            (btn == PadButton.DPAD_LEFT && liveState.hatX < -0.5f) ||
                            (btn == PadButton.DPAD_RIGHT && liveState.hatX > 0.5f)

                        Box(
                            modifier = Modifier
                                .background(
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = btn.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 4. 摇杆与扳机校准模块
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("摇杆与扳机校准", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "当前零点偏移：LS(%.3f, %.3f) · RS(%.3f, %.3f)".format(
                        calibration.leftOffsetX,
                        calibration.leftOffsetY,
                        calibration.rightOffsetX,
                        calibration.rightOffsetY
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onCalibrateCenter, shape = RoundedCornerShape(12.dp)) {
                        Text("采集当前位置为中心零点")
                    }
                    OutlinedButton(onClick = onResetCalibration, shape = RoundedCornerShape(12.dp)) {
                        Text("重置校准")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("右摇杆轴兼容切换 (RX/RY ↔ Z/RZ)", style = MaterialTheme.typography.bodyMedium)
                        Text("若右摇杆滚动无响应，请开启此项", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = calibration.swapRightStickAxes,
                        onCheckedChange = { v -> onUpdateCalibration { it.copy(swapRightStickAxes = v) } }
                    )
                }
                Text("扳机触发阈值：%.2f".format(calibration.triggerThreshold), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = calibration.triggerThreshold,
                    onValueChange = { v -> onUpdateCalibration { it.copy(triggerThreshold = v) } },
                    valueRange = 0.05f..0.85f
                )
            }
        }

        // 5. 原始 MotionEvent Axis 数据表
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("原始 MotionEvent Axis 数据", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (liveState.rawAxes.isEmpty()) {
                    Text("轻推摇杆或按压扳机以采集实时轴数据...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    liveState.rawAxes.forEach { (axis, value) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(axis, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            Text("%.4f".format(value), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickVisualizer(label: String, x: Float, y: Float, deadzone: Float) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Canvas(modifier = Modifier.size(120.dp)) {
            val r = size.minDimension / 2f - 4f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color = outline.copy(alpha = 0.35f), radius = r, center = center, style = Stroke(width = 3f))
            drawCircle(color = primary.copy(alpha = 0.25f), radius = r * deadzone, center = center, style = Stroke(width = 2f))
            drawLine(outline.copy(alpha = 0.25f), Offset(center.x - r, center.y), Offset(center.x + r, center.y), strokeWidth = 1.5f)
            drawLine(outline.copy(alpha = 0.25f), Offset(center.x, center.y - r), Offset(center.x, center.y + r), strokeWidth = 1.5f)

            val dot = Offset(center.x + x.coerceIn(-1f, 1f) * r, center.y + y.coerceIn(-1f, 1f) * r)
            drawLine(primary.copy(alpha = 0.6f), center, dot, strokeWidth = 3f)
            drawCircle(color = primary, radius = 9f, center = dot)
        }
        Spacer(Modifier.height(4.dp))
        Text("X:%.2f  Y:%.2f".format(x, y), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TriggerBar(label: String, value: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(64.dp))
        LinearProgressIndicator(
            progress = { value.coerceIn(0f, 1f) },
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text("%.2f".format(value), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
    }
}
