package com.example

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

class SpeechManager(
    private val context: Context,
    private val viewModel: CameraViewModel,
    // Callbacks to trigger actual camera events bound to CameraX
    private val onStartRecording: () -> Unit,
    private val onPauseRecording: () -> Unit,
    private val onResumeRecording: () -> Unit,
    private val onStopRecording: () -> Unit,
    private val onCapturePhoto: () -> Unit,
    private val onToggleCamera: () -> Unit,
    private val onToggleResolution: () -> Unit
) : TextToSpeech.OnInitListener {

    private val speechTag = "SpeechManager"

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var speechIntent: Intent? = null
    
    private var isTtsInitialized = false
    private var ttsIsSpeaking = false
    
    private val handler = Handler(Looper.getMainLooper())
    private var toneGenerator: ToneGenerator? = null

    // To prevent rapid restart fires
    private var isListeningSessionActive = false

    init {
        // Initialize local Text-to-Speech
        tts = TextToSpeech(context, this)
        
        // Initialize ToneGenerator for nice assistant feel
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        } catch (e: Exception) {
            Log.e(speechTag, "Failed to init ToneGenerator", e)
        }

        // Initialize SpeechRecognizer
        initializeSpeechRecognizer()
    }

    private fun initializeSpeechRecognizer() {
        handler.post {
            try {
                if (SpeechRecognizer.isRecognitionAvailable(context)) {
                    speechRecognizer?.destroy()
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
                    speechRecognizer?.setRecognitionListener(speechListener)
                    Log.d(speechTag, "SpeechRecognizer created successfully.")
                } else {
                    Log.e(speechTag, "SpeechRecognizer is NOT available on this device.")
                    viewModel.updateAssistantMessage("Vocal Commands: Speech service is unavailable on this device, but you can use the Suggestion Chips!")
                }
            } catch (e: Exception) {
                Log.e(speechTag, "Error creating speech recognizer", e)
            }
        }

        speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.let { textToSpeech ->
                val result = textToSpeech.setLanguage(Locale.getDefault())
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech.setLanguage(Locale.US)
                }
                
                isTtsInitialized = true
                textToSpeech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        ttsIsSpeaking = true
                        // Temporarily cease listening to avoid hearing itself!
                        stopListeningSilently()
                    }

                    override fun onDone(utteranceId: String?) {
                        ttsIsSpeaking = false
                        // Resume listening if hands-free is enabled
                        checkAndRestartHandsFreeWithDelay()
                    }

                    override fun onError(utteranceId: String?) {
                        ttsIsSpeaking = false
                        checkAndRestartHandsFreeWithDelay()
                    }
                })

                Log.d(speechTag, "TextToSpeech successfully initialized.")
            }
        } else {
            Log.e(speechTag, "TextToSpeech initialization failed.")
        }
    }

    /**
     * Start speech recognition listening
     */
    fun startListening() {
        if (!isTtsInitialized) return
        if (ttsIsSpeaking) return

        handler.post {
            try {
                if (speechRecognizer == null) {
                    initializeSpeechRecognizer()
                }
                
                stopListeningSilently() // ensure clean state
                
                speechRecognizer?.let { recognizer ->
                    isListeningSessionActive = true
                    playChime(ToneGenerator.TONE_PROP_BEEP)
                    recognizer.startListening(speechIntent)
                    viewModel.updateListeningState(true)
                    viewModel.updateTranscript("Listening...")
                }
            } catch (e: Exception) {
                Log.e(speechTag, "Failed to start listening", e)
                isListeningSessionActive = false
                viewModel.updateListeningState(false)
            }
        }
    }

    /**
     * Stop speech recognition listening
     */
    fun stopListening() {
        handler.post {
            try {
                isListeningSessionActive = false
                speechRecognizer?.stopListening()
                viewModel.updateListeningState(false)
            } catch (e: Exception) {
                Log.e(speechTag, "Error in stopListening", e)
            }
        }
    }

    private fun stopListeningSilently() {
        handler.post {
            try {
                speechRecognizer?.cancel()
                viewModel.updateListeningState(false)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun checkAndRestartHandsFreeWithDelay() {
        handler.postDelayed({
            val isHandsFree = viewModel.uiState.value.isHandsFreeActive
            if (isHandsFree && !ttsIsSpeaking && !isListeningSessionActive) {
                startListening()
            }
        }, 500)
    }

    /**
     * Speak text using local TTS engine
     */
    fun speak(text: String) {
        if (!isTtsInitialized) {
            viewModel.updateAssistantMessage(text)
            return
        }

        viewModel.updateAssistantMessage(text)
        
        handler.post {
            try {
                val params = Bundle().apply {
                    putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "assistant_utterance_${System.nanoTime()}")
                }
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, params.getString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID))
            } catch (e: Exception) {
                Log.e(speechTag, "Error playing TTS output", e)
                viewModel.updateAssistantMessage(text)
            }
        }
    }

    /**
     * Play physical notification sound locally
     */
    private fun playChime(toneType: Int) {
        try {
            toneGenerator?.startTone(toneType, 150)
        } catch (e: Exception) {
            // Ignore
        }
    }

    private val speechListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.d(speechTag, "onReadyForSpeech")
        }

        override fun onBeginningOfSpeech() {
            Log.d(speechTag, "onBeginningOfSpeech")
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Map rmsdB to a normalized scale [0, 1] for visual effects
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            viewModel.updateMicVolume(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            Log.d(speechTag, "onEndOfSpeech")
            viewModel.updateListeningState(false)
            isListeningSessionActive = false
        }

        override fun onError(error: Int) {
            isListeningSessionActive = false
            viewModel.updateListeningState(false)
            val errorMessage = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                SpeechRecognizer.ERROR_CLIENT -> "Client resource error"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
                SpeechRecognizer.ERROR_NETWORK -> "Network error"
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech engine busy"
                SpeechRecognizer.ERROR_SERVER -> "Server error"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input"
                else -> "Speech recognizer failure"
            }
            Log.w(speechTag, "Speech error code $error ($errorMessage)")
            
            // In case of automatic timeout, restart if Hands-free is active
            checkAndRestartHandsFreeWithDelay()
        }

        override fun onResults(results: Bundle?) {
            isListeningSessionActive = false
            viewModel.updateListeningState(false)
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!matches.isNullOrEmpty()) {
                val bestMatch = matches[0]
                executeNaturalCommand(bestMatch)
            } else {
                checkAndRestartHandsFreeWithDelay()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!matches.isNullOrEmpty()) {
                viewModel.updateTranscript(matches[0])
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    /**
     * Executes natural language vocal command parsed locally
     */
    fun executeNaturalCommand(commandRaw: String) {
        val commandClean = commandRaw.lowercase().trim()
        viewModel.updateTranscript(commandRaw)
        playChime(ToneGenerator.TONE_PROP_ACK)

        when {
            // CAMERA CAPTURE / PHOTO
            commandClean.contains("take a photo") || commandClean.contains("take photo") || 
            commandClean.contains("take picture") || commandClean.contains("cheese") || 
            commandClean.contains("capture") || commandClean.contains("snap") || 
            commandClean.contains("click photo") -> {
                speak("Taking picture, hold steady! Cheese!")
                handler.postDelayed({ onCapturePhoto() }, 1000)
            }

            // RECORD START
            commandClean.contains("start record") || commandClean.contains("start recording") || 
            commandClean.contains("record video") || commandClean.contains("begin recording") ||
            commandClean.contains("record") -> {
                if (viewModel.uiState.value.isRecording) {
                    speak("I am already recording a video.")
                } else {
                    speak("Starting video recording now. Silence on the set!")
                    onStartRecording()
                }
            }

            // RECORD PAUSE
            commandClean.contains("pause recording") || commandClean.contains("pause record") || 
            commandClean.contains("pause video") || commandClean.contains("pause") -> {
                if (!viewModel.uiState.value.isRecording) {
                    speak("There is no active video recording to pause.")
                } else if (viewModel.uiState.value.isPaused) {
                    speak("Recording is already paused.")
                } else {
                    speak("Recording paused.")
                    onPauseRecording()
                }
            }

            // RECORD RESUME
            commandClean.contains("resume recording") || commandClean.contains("resume record") || 
            commandClean.contains("resume video") || commandClean.contains("resume") ||
            commandClean.contains("unpause") || commandClean.contains("continue") -> {
                if (!viewModel.uiState.value.isRecording) {
                    speak("There is no active video to resume.")
                } else if (!viewModel.uiState.value.isPaused) {
                    speak("Recording is already running.")
                } else {
                    speak("Resuming video recording.")
                    onResumeRecording()
                }
            }

            // RECORD STOP
            commandClean.contains("stop recording") || commandClean.contains("stop record") || 
            commandClean.contains("stop video") || commandClean.contains("stop") || 
            commandClean.contains("finish video") -> {
                if (viewModel.uiState.value.isRecording) {
                    speak("Stopping. Video saved successfully to local device.")
                    onStopRecording()
                } else {
                    speak("There is no active video recording to stop.")
                }
            }

            // CAMERA SWITCH/FLIP
            commandClean.contains("switch camera") || commandClean.contains("flip camera") || 
            commandClean.contains("switch front") || commandClean.contains("switch to front") ||
            commandClean.contains("switch back") || commandClean.contains("switch to back") || 
            commandClean.contains("selfie") || commandClean.contains("change camera") -> {
                speak("Changing camera lens.")
                onToggleCamera()
            }

            // CONFIG RESOLUTIONS
            commandClean.contains("hd") || commandClean.contains("720p") || commandClean.contains("low resolution") -> {
                if (viewModel.uiState.value.selectedResolution == "720p") {
                    speak("Camera is already set to 720p HD.")
                } else {
                    speak("Adjusting resolution to 720p HD.")
                    onToggleResolution()
                }
            }
            commandClean.contains("full hd") || commandClean.contains("1080p") || commandClean.contains("high resolution") -> {
                if (viewModel.uiState.value.selectedResolution == "1080p") {
                    speak("Camera is already set to 1080p Full HD.")
                } else {
                    speak("Adjusting resolution to 1080p Full HD.")
                    onToggleResolution()
                }
            }
            commandClean.contains("resolution") || commandClean.contains("toggle quality") || commandClean.contains("resolution switch") -> {
                onToggleResolution()
                val current = viewModel.uiState.value.selectedResolution
                speak("Toggled! Current resolution is now $current.")
            }

            // FRAMING INQUIRY
            commandClean.contains("am i in") || commandClean.contains("frame") || 
            commandClean.contains("framing") || commandClean.contains("alignment") || 
            commandClean.contains("how do i look") || commandClean.contains("how am i looking") ||
            commandClean.contains("positioned") -> {
                val state = viewModel.uiState.value
                val alignment = state.alignmentStatus
                val trackingText = if (state.faceDetected) {
                    "Yes, I see you! Your alignment is: $alignment."
                } else {
                    "No faces detected in the viewport. Make sure the lens is facing you and your face is visible."
                }
                speak(trackingText)
            }

            // LIGHTING INQUIRY
            commandClean.contains("lighting") || commandClean.contains("is the light") || 
            commandClean.contains("how is the light") || commandClean.contains("brightness") ||
            commandClean.contains("dark") || commandClean.contains("bright") -> {
                val state = viewModel.uiState.value
                val lumaLevel = when (state.lightingStatus) {
                    "Good" -> "The lighting is excellent for framing your shot. Average brightness index is around ${state.averageLuma.toInt()}."
                    "Too Dark" -> "It is currently too dark in the frame. Please turn on a light or increase exposure."
                    "Too Bright" -> "It is extremely bright, you might get overexposed. Try adjusting your position."
                    else -> "Luminance looks regular."
                }
                speak(lumaLevel)
            }

            // HELP COMMAND
            commandClean.contains("help") || commandClean.contains("what can i say") || 
            commandClean.contains("options") || commandClean.contains("guide") -> {
                speakHelp()
            }

            // COMPLIMENTS / GREETINGS
            commandClean.contains("hello") || commandClean.contains("hi") || commandClean.contains("assistant") || commandClean.contains("hey google") -> {
                speak("Hello! I'm your Google-style camera director. You can ask me \"Am I in the frame?\" or tell me \"Start Recording\" entirely hands-free!")
            }

            else -> {
                speak("I heard: \"$commandRaw\", but that command is unsupported. Say \"help\" to hear valid camera directions.")
            }
        }
    }

    private fun speakHelp() {
        speak(
            "I respond to these commands: " +
            "\"Take Photo\" or \"Cheese\" to snap a picture. " +
            "\"Start Recording\" and \"Stop Recording\" for videos. " +
            "\"Pause\" and \"Resume\" to control video captures. " +
            "\"Switch Camera\" to flip front and back views. " +
            "\"720p\" or \"1080p\" to switch resolution. " +
            "And you can always ask \"Am I in the frame?\" or \"How is the lighting?\" for instant alignment checks."
        )
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            // Ignore
        }
        handler.post {
            try {
                speechRecognizer?.destroy()
            } catch (e: Exception) {
                // Ignore
            }
        }
        try {
            toneGenerator?.release()
        } catch (e: Exception) {
            // Ignore
        }
    }
}
