package com.padcontrol.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditLocationAlt
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.padcontrol.app.engine.ServiceCommand
import com.padcontrol.app.model.AppSettings
import com.padcontrol.app.model.PadAction
import com.padcontrol.app.model.PadButton
import com.padcontrol.app.model.StickRole
import com.padcontrol.app.model.TouchProfile

@Composable
fun MappingScreen(
    buttonMap: Map<PadButton, PadAction>,
    touchProfiles: List<TouchProfile>,
    settings: AppSettings,
    serviceRunning: Boolean,
    onUpdateButtonAction: (PadButton, PadAction) -> Unit,
    onResetButtonMap: () -> Unit,
    onSetLeftStickRole: (StickRole) -> Unit,
    onSetRightStickRole: (StickRole) -> Unit,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (String, String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleAutoSwitch: (Boolean) -> Unit,
    onSendCommand: (ServiceCommand) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingButton by remember { mutableStateOf<PadButton?>(null) }
    var editingStickIsLeft by remember { mutableStateOf<Boolean?>(null) }
    var showAddProfileDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("全局按键映射") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("固定坐标方案 (G-Touch)") })
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("左右摇杆与全部按键均可自由映射（不限顺序）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = onResetButtonMap) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("恢复默认")
                        }
                    }
                }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingStickIsLeft = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("左摇杆 (LS)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(settings.leftStickRole.desc, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(settings.leftStickRole.label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingStickIsLeft = false }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("右摇杆 (RS)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(settings.rightStickRole.desc, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(settings.rightStickRole.label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                items(PadButton.physicalButtons) { btn ->
                    val currentAction = buttonMap[btn] ?: PadAction.NONE
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingButton = btn }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(btn.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("KeyCode: ${btn.keyCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = currentAction.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("按前台应用自动切换方案", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("进入抖音、B站等已绑定包名的应用时自动加载对应坐标", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = settings.autoSwitchProfileByApp, onCheckedChange = onToggleAutoSwitch)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onSendCommand(ServiceCommand.OpenTouchEditor(settings.activeProfileId)) },
                                    enabled = serviceRunning,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.EditLocationAlt, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("悬浮坐标编辑器")
                                }
                                OutlinedButton(
                                    onClick = { showAddProfileDialog = true },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("新建方案")
                                }
                            }
                        }
                    }
                }

                items(touchProfiles, key = { it.id }) { profile ->
                    val selected = profile.id == settings.activeProfileId
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectProfile(profile.id) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = { onSelectProfile(profile.id) })
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(profile.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = (if (profile.packageName.isBlank()) "全局通用" else "绑定包名：${profile.packageName}") +
                                        " · 共 ${profile.mappings.size} 个触控点",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (profile.id != "default") {
                                IconButton(onClick = { onDeleteProfile(profile.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "删除方案")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 选择摇杆映射角色弹窗
    editingStickIsLeft?.let { isLeft ->
        val curRole = if (isLeft) settings.leftStickRole else settings.rightStickRole
        AlertDialog(
            onDismissRequest = { editingStickIsLeft = null },
            title = { Text(if (isLeft) "自定义左摇杆 (LS) 功能" else "自定义右摇杆 (RS) 功能") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StickRole.entries.forEach { role ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isLeft) onSetLeftStickRole(role) else onSetRightStickRole(role)
                                    editingStickIsLeft = null
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = role == curRole, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(role.label, fontWeight = FontWeight.SemiBold)
                                Text(role.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingStickIsLeft = null }) { Text("关闭") }
            }
        )
    }

    // 选择按键动作弹窗
    editingButton?.let { btn ->
        val currentAction = buttonMap[btn] ?: PadAction.NONE
        AlertDialog(
            onDismissRequest = { editingButton = null },
            title = { Text("自定义按键：${btn.label}") },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp)) {
                    items(PadAction.entries) { action ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateButtonAction(btn, action)
                                    editingButton = null
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = action == currentAction, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(action.label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingButton = null }) { Text("关闭") }
            }
        )
    }

    // 新建固定坐标方案弹窗
    if (showAddProfileDialog) {
        var name by remember { mutableStateOf("") }
        var pkg by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddProfileDialog = false },
            title = { Text("新建固定坐标方案") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("方案名称（如：小红书/原神）") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = pkg,
                        onValueChange = { pkg = it },
                        label = { Text("关联应用包名（选填，留空为手动切换）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onAddProfile(name.trim(), pkg.trim())
                            showAddProfileDialog = false
                        }
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showAddProfileDialog = false }) { Text("取消") }
            }
        )
    }
}
