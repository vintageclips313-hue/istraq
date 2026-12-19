package com.example.data

import com.example.domain.model.AssistantOverlayState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unifies shared runtime state across FloatingAssistantService, IstraqTileService,
 * IstraqAccessibilityService, and UI ViewModels.
 */
class OverlayStateHolder {
    private val _overlayState = MutableStateFlow<AssistantOverlayState>(AssistantOverlayState.Idle)
    val overlayState: StateFlow<AssistantOverlayState> = _overlayState.asStateFlow()

    private val _isFloatingServiceRunning = MutableStateFlow(false)
    val isFloatingServiceRunning: StateFlow<Boolean> = _isFloatingServiceRunning.asStateFlow()

    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    val isFloatingRunning: Boolean
        get() = _isFloatingServiceRunning.value

    fun updateOverlayState(state: AssistantOverlayState) {
        _overlayState.value = state
    }

    fun setFloatingServiceRunning(running: Boolean) {
        _isFloatingServiceRunning.value = running
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _isAccessibilityConnected.value = connected
    }
}
