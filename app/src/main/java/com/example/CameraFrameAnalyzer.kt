package com.example

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions

interface FrameAnalysisListener {
    fun onAnalysisResult(
        faceDetected: Boolean,
        faceCount: Int,
        alignmentStatus: String,
        averageLuma: Double,
        lightingStatus: String
    )
}

class CameraFrameAnalyzer(
    private val listener: FrameAnalysisListener
) : ImageAnalysis.Analyzer {

    private val options = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
        .build()

    private val detector = FaceDetection.getClient(options)

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        // 1. Calculate lighting/luma (Y-plane average)
        val yPlane = imageProxy.planes.getOrNull(0)
        var averageLuma = 127.0
        var lightingStatus = "Good"

        if (yPlane != null) {
            val buffer = yPlane.buffer
            val remaining = buffer.remaining()
            if (remaining > 0) {
                val data = ByteArray(remaining)
                buffer.get(data)
                
                var sum = 0L
                val step = 15 // Sample pixels to keep overhead extremely low
                var count = 0
                for (i in 0 until data.size step step) {
                    sum += data[i].toInt() and 0xFF
                    count++
                }
                
                if (count > 0) {
                    averageLuma = sum.toDouble() / count
                }
                
                lightingStatus = when {
                    averageLuma < 50.0 -> "Too Dark"
                    averageLuma > 215.0 -> "Too Bright"
                    else -> "Good"
                }
            }
        }

        // 2. Perform ML Kit Face Detection
        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
            detector.process(image)
                .addOnSuccessListener { faces ->
                    var faceDetected = false
                    var faceCount = 0
                    var alignmentStatus = "No face detected"
                    
                    if (faces.isNotEmpty()) {
                        faceDetected = true
                        faceCount = faces.size
                        val face = faces[0]
                        val bounds = face.boundingBox
                        
                        // We compare the face center to the raw image margins
                        val imageWidth = image.width
                        val imageHeight = image.height
                        
                        if (imageWidth > 0 && imageHeight > 0) {
                            val faceCenterX = bounds.centerX()
                            val faceCenterY = bounds.centerY()
                            
                            val xOffsetPct = (faceCenterX.toFloat() / imageWidth) - 0.5f
                            val yOffsetPct = (faceCenterY.toFloat() / imageHeight) - 0.5f
                            
                            // Estimate face width relative to image bounds
                            val faceWidthPct = bounds.width().toFloat() / imageWidth
                            
                            alignmentStatus = when {
                                faceWidthPct > 0.65f -> "Too close! Move back a little."
                                faceWidthPct < 0.12f -> "Too far! Come closer."
                                xOffsetPct < -0.15f -> "Go right" // Adjusted for mirroring in front camera
                                xOffsetPct > 0.15f -> "Go left"
                                yOffsetPct < -0.15f -> "Tilt down slightly"
                                yOffsetPct > 0.15f -> "Tilt up slightly"
                                else -> "Centered perfectly!"
                            }
                        }
                    }
                    
                    listener.onAnalysisResult(
                        faceDetected = faceDetected,
                        faceCount = faceCount,
                        alignmentStatus = alignmentStatus,
                        averageLuma = averageLuma,
                        lightingStatus = lightingStatus
                    )
                    imageProxy.close()
                }
                .addOnFailureListener {
                    listener.onAnalysisResult(
                        faceDetected = false,
                        faceCount = 0,
                        alignmentStatus = "Analysis Error",
                        averageLuma = averageLuma,
                        lightingStatus = lightingStatus
                    )
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }

    fun release() {
        try {
            detector.close()
        } catch (e: Exception) {
            // Ignored
        }
    }
}
