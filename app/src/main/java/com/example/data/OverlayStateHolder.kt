package com.example.data

import android.content.Intent
import com.example.domain.model.AssistantOverlayState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unifies shared runtime state across FloatingAssistantService, IstraqTileService,
 * IstraqAccessibilityService, ScreenCapturePermissionActivity, and UI ViewModels.
 */
class OverlayStateHolder {
    data class MediaProjectionGrant(
        val resultCode: Int,
        val data: Intent?,
    )

    private val _overlayState = MutableStateFlow<AssistantOverlayState>(AssistantOverlayState.Idle)
    val overlayState: StateFlow<AssistantOverlayState> = _overlayState.asStateFlow()

    private val _isFloatingServiceRunning = MutableStateFlow(false)
    val isFloatingServiceRunning: StateFlow<Boolean> = _isFloatingServiceRunning.asStateFlow()

    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    private val _mediaProjectionGrants = MutableSharedFlow<MediaProjectionGrant>(extraBufferCapacity = 1)
    val mediaProjectionGrants: SharedFlow<MediaProjectionGrant> = _mediaProjectionGrants.asSharedFlow()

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

    fun deliverMediaProjectionGrant(resultCode: Int, data: Intent?) {
        _mediaProjectionGrants.tryEmit(MediaProjectionGrant(resultCode, data))
    }
}
