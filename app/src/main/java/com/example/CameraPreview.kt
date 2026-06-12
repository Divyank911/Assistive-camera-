package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@SuppressLint("RestrictedApi")
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    viewModel: CameraViewModel,
    // Triggers from outer scope (incremented on actions)
    capturePhotoTrigger: Int,
    startVideoTrigger: Int,
    stopVideoTrigger: Int,
    pauseVideoTrigger: Int,
    resumeVideoTrigger: Int,
    onPhotoCaptured: (String) -> Unit,
    onVideoRecorded: (String) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState = viewModel.uiState.value
    val isFrontCamera = uiState.isFrontCamera
    val resolution = uiState.selectedResolution

    // Executive thread for analysis
    val cameraExecutor: ExecutorService = remember { Executors.newSingleThreadExecutor() }

    // Persistent CameraX Use Cases
    val preview = remember { Preview.Builder().build() }
    val imageCapture = remember { ImageCapture.Builder().build() }
    
    // Video Recorder setup
    val videoCapture: VideoCapture<Recorder> = remember(resolution) {
        val quality = if (resolution == "1080p") Quality.FHD else Quality.HD
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(quality))
            .build()
        VideoCapture.withOutput(recorder)
    }

    // Keep track of active recording
    val activeRecordingState = remember { mutableMapOf<String, Recording?>() }

    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // Bind Preview View and analysis logic on Lifecycle & Camera selection
    LaunchedEffect(isFrontCamera, resolution) {
        val cameraProvider = ProcessCameraProvider.getInstance(context).get()
        cameraProvider.unbindAll()

        val cameraSelector = if (isFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        // Configure Frame Analyzer using local face detection
        val frameAnalyzer = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .apply {
                setAnalyzer(cameraExecutor, CameraFrameAnalyzer(object : FrameAnalysisListener {
                    override fun onAnalysisResult(
                        faceDetected: Boolean,
                        faceCount: Int,
                        alignmentStatus: String,
                        averageLuma: Double,
                        lightingStatus: String
                    ) {
                        viewModel.updateAnalysis(
                            faceDetected = faceDetected,
                            faceCount = faceCount,
                            alignment = alignmentStatus,
                            luma = averageLuma,
                            lumaStatus = lightingStatus
                        )
                    }
                }))
            }

        try {
            preview.setSurfaceProvider(previewView.surfaceProvider)
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                imageCapture,
                videoCapture,
                frameAnalyzer
            )
            Log.d("CameraPreview", "CameraSuccessfully Bound with Resolution: $resolution")
        } catch (exc: Exception) {
            Log.e("CameraPreview", "Use case binding failed", exc)
            onError("Failed to launch camera sensor.")
        }
    }

    // Handle Photo Capture Trigger
    LaunchedEffect(capturePhotoTrigger) {
        if (capturePhotoTrigger > 0) {
            val photoFile = File(
                context.cacheDir,
                "photo_${System.currentTimeMillis()}.jpg"
            )
            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

            imageCapture.takePicture(
                outputOptions,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        onPhotoCaptured(photoFile.absolutePath)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        Log.e("CameraPreview", "Photo capture failed", exception)
                        onError("Photo capture failed: ${exception.message}")
                    }
                }
            )
        }
    }

    // Handle Start Video Trigger
    LaunchedEffect(startVideoTrigger) {
        if (startVideoTrigger > 0) {
            try {
                // Cancel any pending recording
                activeRecordingState["active"]?.stop()
                
                val videoFile = File(
                    context.cacheDir,
                    "video_${System.currentTimeMillis()}.mp4"
                )
                val fileOutputOptions = FileOutputOptions.Builder(videoFile).build()

                val recording = videoCapture.output
                    .prepareRecording(context, fileOutputOptions)
                    .apply {
                        if (ActivityCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            withAudioEnabled()
                        }
                    }
                    .start(ContextCompat.getMainExecutor(context)) { recordEvent ->
                        when (recordEvent) {
                            is VideoRecordEvent.Start -> {
                                viewModel.setRecording(true)
                                viewModel.setPaused(false)
                                viewModel.updateAssistantMessage("Vocal Commands: Recording started!")
                            }
                            is VideoRecordEvent.Pause -> {
                                viewModel.setPaused(true)
                                viewModel.updateAssistantMessage("Vocal Commands: Recording paused.")
                            }
                            is VideoRecordEvent.Resume -> {
                                viewModel.setPaused(false)
                                viewModel.updateAssistantMessage("Vocal Commands: Recording resumed.")
                            }
                            is VideoRecordEvent.Finalize -> {
                                viewModel.setRecording(false)
                                viewModel.setPaused(false)
                                if (recordEvent.hasError()) {
                                    Log.e("CameraPreview", "Video Record error: ${recordEvent.error}")
                                    onError("Recording completed with status error.")
                                } else {
                                    onVideoRecorded(videoFile.absolutePath)
                                }
                                activeRecordingState["active"] = null
                            }
                        }
                    }
                activeRecordingState["active"] = recording
            } catch (e: Exception) {
                Log.e("CameraPreview", "Failed to start standard video recording", e)
                onError("Failed to start video recording.")
            }
        }
    }

    // Handle Stop Video Trigger
    LaunchedEffect(stopVideoTrigger) {
        if (stopVideoTrigger > 0) {
            activeRecordingState["active"]?.stop()
            activeRecordingState["active"] = null
        }
    }

    // Handle Pause Video Trigger
    LaunchedEffect(pauseVideoTrigger) {
        if (pauseVideoTrigger > 0) {
            activeRecordingState["active"]?.pause()
        }
    }

    // Handle Resume Video Trigger
    LaunchedEffect(resumeVideoTrigger) {
        if (resumeVideoTrigger > 0) {
            activeRecordingState["active"]?.resume()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRecordingState["active"]?.stop()
            activeRecordingState.clear()
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )
}
