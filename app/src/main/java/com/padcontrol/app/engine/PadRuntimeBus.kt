package com.padcontrol.app.engine

import com.padcontrol.app.model.LiveGamepadState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed class ServiceCommand {
    data object ToggleQuickPanel : ServiceCommand()
    data class OpenTouchEditor(val profileId: String) : ServiceCommand()
    data object CloseTouchEditor : ServiceCommand()
    data object CenterCursor : ServiceCommand()
    data object EmergencyStop : ServiceCommand()
}

/**
 * AccessibilityService 与 Compose UI 之间的轻量级响应式通信总线。
 */
object PadRuntimeBus {
    private val _liveState = MutableStateFlow(LiveGamepadState())
    val liveState: StateFlow<LiveGamepadState> = _liveState.asStateFlow()

    private val _commands = MutableSharedFlow<ServiceCommand>(extraBufferCapacity = 16)
    val commands: SharedFlow<ServiceCommand> = _commands.asSharedFlow()

    fun updateState(transform: (LiveGamepadState) -> LiveGamepadState) {
        _liveState.update(transform)
    }

    fun sendCommand(cmd: ServiceCommand) {
        _commands.tryEmit(cmd)
    }
}
