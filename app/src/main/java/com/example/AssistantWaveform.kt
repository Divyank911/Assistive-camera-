package com.example

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

@Composable
fun AssistantWaveform(
    modifier: Modifier = Modifier,
    isListening: Boolean,
    micVolume: Float // value from 0.0 to 1.0 representing microphone volume activity
) {
    // Standard signature Google colors
    val googleBlue = Color(0xFF4285F4)
    val googleRed = Color(0xFFEA4335)
    val googleYellow = Color(0xFFFBBC05)
    val googleGreen = Color(0xFF34A853)
    val waveColors = listOf(googleBlue, googleRed, googleYellow, googleGreen)

    val infiniteTransition = rememberInfiniteTransition(label = "assistant_waves")

    // Custom offset frequencies for organic assistant waves
    val wavePulsations = waveColors.indices.map { i ->
        infiniteTransition.animateFloat(
            initialValue = 0.1f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 350 + (i * 90),
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wave_pulsation_$i"
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        val width = size.width
        val height = size.height
        val centerY = height / 2f
        val dotCount = 4
        val spacing = 36f // horizontal spacing between wave nodes
        val strokeWidth = 14f // diameter of dot or thickness of wave capsule
        
        // Compute starting X position to center block of dots
        val totalWidth = (dotCount - 1) * spacing
        val startX = (width - totalWidth) / 2f

        for (i in 0 until dotCount) {
            val cx = startX + (i * spacing)
            
            // Base radius or capsule stroke endpoint
            val color = waveColors[i]
            
            if (isListening) {
                // Determine heights based on infinite waveloop, accented by micVolume coefficient
                val volumeScale = 0.15f + (micVolume * 1.5f)
                val waveAmplitude = 12f + (height - 24f) * wavePulsations[i].value * volumeScale
                val halfLen = waveAmplitude / 2f
                
                // Draw vertical capsules/wave line
                drawLine(
                    color = color,
                    start = Offset(cx, centerY - halfLen),
                    end = Offset(cx, centerY + halfLen),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            } else {
                // Draw standard resting spherical dots
                drawCircle(
                    color = color,
                    radius = strokeWidth / 2f,
                    center = Offset(cx, centerY)
                )
            }
        }
    }
}
