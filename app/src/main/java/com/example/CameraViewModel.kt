package com.example

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class CameraUiState(
    val hasPermissions: Boolean = false,
    val isFrontCamera: Boolean = true,
    val selectedResolution: String = "1080p", // "1080p" (FHD) or "720p" (HD)
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val isHandsFreeActive: Boolean = false,
    val recordedVideoCount: Int = 0,
    val capturedPhotoCount: Int = 0,
    
    // Framing / Analysis
    val faceDetected: Boolean = false,
    val faceCount: Int = 0,
    val alignmentStatus: String = "No face detected",
    val averageLuma: Double = 127.0,
    val lightingStatus: String = "Good",
    
    // Assistant States
    val assistantMessage: String = "I'm your vocal director. Say \"Start Recording\", \"Take Photo\", or ask \"How's the lighting?\" to begin!",
    val transcriptText: String = "",
    val isListening: Boolean = false,
    val micVolume: Float = 0f, // 0.0 to 1.0 for the Assistant visualizer wave
    val recordingSeconds: Int = 0,
    
    // Logs / History
    val lastAction: String? = null,
    val mediaHistory: List<MediaItem> = emptyList()
)

data class MediaItem(
    val id: String,
    val type: MediaType,
    val path: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class MediaType {
    PHOTO, VIDEO
}

class CameraViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    fun setPermissionsGranted(granted: Boolean) {
        _uiState.update { state -> state.copy(hasPermissions = granted) }
    }

    fun toggleCameraFacing() {
        _uiState.update { state ->
            val newFacing = !state.isFrontCamera
            state.copy(
                isFrontCamera = newFacing,
                assistantMessage = "Switched to ${if (newFacing) "front" else "rear"} camera."
            )
        }
    }

    fun setCameraFacing(isFront: Boolean) {
        _uiState.update { state ->
            state.copy(
                isFrontCamera = isFront,
                assistantMessage = "Switched to ${if (isFront) "front" else "rear"} camera."
            )
        }
    }

    fun toggleResolution() {
        _uiState.update { state ->
            val newQuality = if (state.selectedResolution == "1080p") "720p" else "1080p"
            state.copy(
                selectedResolution = newQuality,
                assistantMessage = "Resolution adjusted to $newQuality."
            )
        }
    }

    fun setResolution(resolution: String) {
        if (resolution == "720p" || resolution == "1080p") {
            _uiState.update { state ->
                state.copy(
                    selectedResolution = resolution,
                    assistantMessage = "Resolution set to $resolution."
                )
            }
        }
    }

    fun setRecording(recording: Boolean) {
        _uiState.update { state -> state.copy(isRecording = recording, isPaused = if (!recording) false else state.isPaused) }
        
        if (recording) {
            startTimer()
        } else {
            stopTimer()
        }
    }

    fun setPaused(paused: Boolean) {
        _uiState.update { state -> state.copy(isPaused = paused) }
    }

    fun toggleHandsFree() {
        _uiState.update { state ->
            val newHandsFree = !state.isHandsFreeActive
            state.copy(
                isHandsFreeActive = newHandsFree,
                assistantMessage = if (newHandsFree) {
                    "Hands-Free Mode activated. I am listening continuously for command triggers!"
                } else {
                    "Continuous Hands-Free deactivated. Tap the microphone when you want to speak."
                }
            )
        }
    }

    fun updateAnalysis(
        faceDetected: Boolean,
        faceCount: Int,
        alignment: String,
        luma: Double,
        lumaStatus: String
    ) {
        _uiState.update { state ->
            state.copy(
                faceDetected = faceDetected,
                faceCount = faceCount,
                alignmentStatus = alignment,
                averageLuma = luma,
                lightingStatus = lumaStatus
            )
        }
    }

    fun updateTranscript(text: String) {
        _uiState.update { state -> state.copy(transcriptText = text) }
    }

    fun updateListeningState(listening: Boolean) {
        _uiState.update { state ->
            state.copy(
                isListening = listening,
                micVolume = if (listening) state.micVolume else 0f
            ) 
        }
    }

    fun updateMicVolume(volume: Float) {
        _uiState.update { state -> state.copy(micVolume = volume) }
    }

    fun updateAssistantMessage(message: String) {
        _uiState.update { state -> state.copy(assistantMessage = message, lastAction = message) }
    }

    fun addNewMedia(path: String, type: MediaType) {
        val newItem = MediaItem(
            id = System.nanoTime().toString(),
            type = type,
            path = path
        )
        _uiState.update { state ->
            val updatedHistory = listOf(newItem) + state.mediaHistory
            if (type == MediaType.PHOTO) {
                state.copy(
                    capturedPhotoCount = state.capturedPhotoCount + 1,
                    mediaHistory = updatedHistory,
                    assistantMessage = "Cheese! Photo snapped successfully."
                )
            } else {
                state.copy(
                    recordedVideoCount = state.recordedVideoCount + 1,
                    mediaHistory = updatedHistory,
                    assistantMessage = "Video file saved successfully."
                )
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        _uiState.update { state -> state.copy(recordingSeconds = 0) }
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                if (!_uiState.value.isPaused) {
                    _uiState.update { state -> state.copy(recordingSeconds = state.recordingSeconds + 1) }
                }
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    override fun onCleared() {
        super.onCleared()
        stopTimer()
    }
}
