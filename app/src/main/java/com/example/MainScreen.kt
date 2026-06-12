package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Trigger states for camera view
    var capturePhotoTrigger by remember { mutableStateOf(0) }
    var startVideoTrigger by remember { mutableStateOf(0) }
    var stopVideoTrigger by remember { mutableStateOf(0) }
    var pauseVideoTrigger by remember { mutableStateOf(0) }
    var resumeVideoTrigger by remember { mutableStateOf(0) }

    // Speech manager initial instance
    val speechManager = remember {
        SpeechManager(
            context = context,
            viewModel = viewModel,
            onStartRecording = { startVideoTrigger++ },
            onPauseRecording = { pauseVideoTrigger++ },
            onResumeRecording = { resumeVideoTrigger++ },
            onStopRecording = { stopVideoTrigger++ },
            onCapturePhoto = { capturePhotoTrigger++ },
            onToggleCamera = { viewModel.toggleCameraFacing() },
            onToggleResolution = { viewModel.toggleResolution() }
        )
    }

    // Release triggers on dispose
    DisposableEffect(Unit) {
        onDispose {
            speechManager.release()
        }
    }

    // Check permissions initially
    LaunchedEffect(Unit) {
        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setPermissionsGranted(hasCamera && hasMic)
    }

    // Synchronize hands-free continuous Listening with the SpeechManager State
    LaunchedEffect(uiState.isHandsFreeActive) {
        if (uiState.isHandsFreeActive) {
            speechManager.startListening()
        } else {
            speechManager.stopListening()
        }
    }

    // Multi-Permission Launcher Dialog
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[Manifest.permission.CAMERA] ?: false
        val micGranted = permissions[Manifest.permission.RECORD_AUDIO] ?: false
        viewModel.setPermissionsGranted(cameraGranted && micGranted)

        if (cameraGranted && micGranted) {
            speechManager.speak("Permissions successfully granted! I'm now ready to guide you.")
        } else {
            Toast.makeText(context, "Microphone and Camera accesses are mandatory.", Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color(0xFF0E1111),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1111))
                .padding(innerPadding)
        ) {
            if (!uiState.hasPermissions) {
                // Welcoming Permissions & Privacy Onboarding Screen
                OnboardingScreen(
                    onGrantPermissions = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.CAMERA,
                                Manifest.permission.RECORD_AUDIO
                            )
                        )
                    }
                )
            } else {
                // Interactive Camera Core Layout
                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. Top Header Controls Bar
                    HeaderSection(
                        uiState = uiState,
                        onToggleResolution = { viewModel.toggleResolution() },
                        onToggleCamera = { viewModel.toggleCameraFacing() }
                    )

                    // 2. Main Rounded Viewfinder Container (flex-1)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(32.dp))
                    ) {
                        // Fullscreen Camera Viewfinder
                        CameraPreview(
                            viewModel = viewModel,
                            capturePhotoTrigger = capturePhotoTrigger,
                            startVideoTrigger = startVideoTrigger,
                            stopVideoTrigger = stopVideoTrigger,
                            pauseVideoTrigger = pauseVideoTrigger,
                            resumeVideoTrigger = resumeVideoTrigger,
                            onPhotoCaptured = { path ->
                                viewModel.addNewMedia(path, MediaType.PHOTO)
                                Toast.makeText(context, "Snapshot saved successfully!", Toast.LENGTH_SHORT).show()
                            },
                            onVideoRecorded = { path ->
                                viewModel.addNewMedia(path, MediaType.VIDEO)
                                Toast.makeText(context, "Video saved successfully!", Toast.LENGTH_SHORT).show()
                            },
                            onError = { error ->
                                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                            }
                        )

                        // Centered Visual reticle
                        ViewfinderReticleOverlay(alignmentStatus = uiState.alignmentStatus)

                        // On-Device Secure Shield Privacy Badge (overlaid top-left)
                        PrivacyBadgeOverlay()

                        // Overlaid status indicators top-right
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            contentAlignment = Alignment.TopEnd
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusBadge(
                                    icon = Icons.Default.LightMode,
                                    label = "Luma: ${uiState.averageLuma.toInt()}",
                                    contentColor = when (uiState.lightingStatus) {
                                        "Good" -> Color(0xFF34A853)
                                        "Too Dark" -> Color(0xFFFBBC05)
                                        else -> Color(0xFFEA4335)
                                    }
                                )

                                StatusBadge(
                                    icon = Icons.Default.Face,
                                    label = uiState.alignmentStatus,
                                    contentColor = if (uiState.faceDetected) {
                                        if (uiState.alignmentStatus == "Centered perfectly!") {
                                            Color(0xFF34A853)
                                        } else {
                                            Color(0xFFFBBC05)
                                        }
                                    } else {
                                        Color.White.copy(alpha = 0.6f)
                                    }
                                )
                            }
                        }

                        // Voice Assistant Overlay (overlaid bottom center of viewfinder)
                        AssistantOverlayCard(
                            transcriptText = uiState.transcriptText,
                            assistantMessage = uiState.assistantMessage,
                            isListening = uiState.isListening
                        )

                        // Bottom accent color bar (very bottom of clipped viewfinder)
                        GoogleColorsBar(
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    // 3. Bottom Controls Area (Footer)
                    FooterSection(
                        uiState = uiState,
                        speechManager = speechManager,
                        viewModel = viewModel,
                        onCaptureClick = { capturePhotoTrigger++ },
                        onVideoClick = {
                            if (uiState.isRecording) {
                                stopVideoTrigger++
                            } else {
                                startVideoTrigger++
                            }
                        },
                        onPauseClick = {
                            if (uiState.isPaused) {
                                resumeVideoTrigger++
                            } else {
                                pauseVideoTrigger++
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Onboarding Landing View for Permissions & Privacy Toggles
 */
@Composable
fun OnboardingScreen(
    onGrantPermissions: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1111))
            .padding(28.dp)
            .testTag("permissions_onboarding"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Pulse dots branding
        Row(
            modifier = Modifier.padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853)).forEach { color ->
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }

        Text(
            text = "Assistant Camera",
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            fontFamily = FontFamily.SansSerif,
            letterSpacing = (-0.5).sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Hi, I'm your on-set video & photo-taking supervisor! To hands-free frame, adjust lighting, and snap photos via voice, let's configure your hardware.",
            fontSize = 14.sp,
            color = Color(0xFF94A3B8),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(36.dp))

        // Key Features Cards Container
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A).copy(alpha = 0.5f)),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                OnboardingFeatureRow(
                    imageVector = Icons.Default.CameraAlt,
                    title = "Viewfinder & Tracking",
                    description = "Analyzes your shots in real-time to check if your face is centered."
                )

                OnboardingFeatureRow(
                    imageVector = Icons.Default.Mic,
                    title = "Natural Voice Commands",
                    description = "Start record, pause, and switch resolution completely hands-free."
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Privacy Box
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A).copy(alpha = 0.5f)),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Https,
                    contentDescription = "On-Device Secure Shield",
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = "100% Offline Processing",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "All voice recognition, speech synthesis, and face framing analysis operate locally inside your device. No media or audio data ever leaves this phone.",
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8),
                        lineHeight = 16.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(40.dp))

        Button(
            onClick = onGrantPermissions,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .height(48.dp)
                .testTag("onboard_grant_button")
        ) {
            Text(
                text = "Configure Setup & Launch",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0E1111)
            )
        }
    }
}

@Composable
fun OnboardingFeatureRow(
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color(0xFF60A5FA),
            modifier = Modifier
                .size(28.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                color = Color(0xFF94A3B8),
                fontSize = 13.sp,
                lineHeight = 16.sp
            )
        }
    }
}

/**
 * Top Overlaid HUD Controls Bar
 */
@Composable
fun TopControlsColumn(
    uiState: CameraUiState,
    onToggleResolution: () -> Unit,
    onToggleCamera: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        // Red Recording node if active
        if (uiState.isRecording) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Pulsing red indicator
                val infiniteTransition = rememberInfiniteTransition(label = "pulse_rec")
                val alpha by infiniteTransition.animateFloat(
                    initialValue = 0.2f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(1000, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "alpha_rec"
                )
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.Red.copy(alpha = alpha))
                )
                Text(
                    text = String.format("%02d:%02d", uiState.recordingSeconds / 60, uiState.recordingSeconds % 60) + if (uiState.isPaused) " (PAUSED)" else "",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            // Display static visual app name
            Text(
                text = "Assistant Camera",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .background(Color.Black.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Resolution Switch capsule
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .clickable { onToggleResolution() }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (uiState.selectedResolution == "1080p") "1080p FHD" else "720p HD",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFFBBC05)
            )
        }

        // Camera flip lens button
        IconButton(
            onClick = onToggleCamera,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.Default.FlipCameraAndroid,
                contentDescription = "Switch Camera Front/Back",
                tint = Color.White
            )
        }
    }
}

/**
 * Centered HUD reticle indicating visual feedback of positioning
 */
@Composable
fun ViewfinderReticleOverlay(
    alignmentStatus: String
) {
    val isCentered = alignmentStatus == "Centered perfectly!"
    val isNoFace = alignmentStatus == "No face detected"
    
    val reticleColor = when {
        isCentered -> Color(0xFF34A853)
        isNoFace -> Color.White.copy(alpha = 0.4f)
        else -> Color(0xFFFBBC05)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 180.dp), // offset downwards slightly for visual gravity
        contentAlignment = Alignment.Center
    ) {
        // Draw thin central circular target frame
        val infiniteTransition = rememberInfiniteTransition(label = "pulse_reticle")
        val strokeScale by infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = LinearOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "scale_reticle"
        )
        
        Canvas(
            modifier = Modifier
                .size(160.dp)
        ) {
            val r = (this.size.minDimension / 2f) * if (!isNoFace) strokeScale else 1f
            // Outer dashed rings
            drawCircle(
                color = reticleColor,
                radius = r,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(15f, 15f), 0f)
                ),
                alpha = if (isCentered) 1.0f else 0.6f
            )
            // Center focal dot
            drawCircle(
                color = reticleColor,
                radius = 4.dp.toPx()
            )
        }

        // Draw overlay directional warning arrows
        AnimatedVisibility(
            visible = !isCentered && !isNoFace,
            enter = fadeIn() + expandIn(),
            exit = fadeOut() + shrinkOut()
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.75f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val directionIcon = when {
                        alignmentStatus.contains("left") -> Icons.Default.TrendingFlat
                        alignmentStatus.contains("right") -> Icons.Default.TrendingFlat
                        alignmentStatus.contains("down") -> Icons.Default.ArrowDownward
                        else -> Icons.Default.ArrowUpward
                    }
                    Icon(
                        imageVector = directionIcon,
                        contentDescription = null,
                        tint = Color(0xFFFBBC05),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = alignmentStatus,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Modern Google Assistant Bottom Drawer panel & shutter controls
 */
@Composable
fun AssistantPanelSheet(
    uiState: CameraUiState,
    speechManager: SpeechManager,
    viewModel: CameraViewModel,
    onCaptureClick: () -> Unit,
    onVideoClick: () -> Unit,
    onPauseClick: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(Color(0xFF141414))
            .padding(top = 16.dp, bottom = 12.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Drag Handle
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.2f))
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Google Assistant Title bar and hands-free toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Colored assistant bulb dot
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            if (uiState.isListening) Color(0xFF4285F4)
                            else Color.White.copy(alpha = 0.3f)
                        )
                )
                Text(
                    text = if (uiState.isListening) "Google Assistant (Listening)" else "Google Assistant",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }

            // Continuous Hands-Free toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Hands-Free mic",
                    fontSize = 11.sp,
                    color = if (uiState.isHandsFreeActive) Color(0xFF4285F4) else Color.White.copy(alpha = 0.4f)
                )
                Switch(
                    checked = uiState.isHandsFreeActive,
                    onCheckedChange = { viewModel.toggleHandsFree() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF4285F4),
                        uncheckedThumbColor = Color.Gray,
                        uncheckedTrackColor = Color.DarkGray
                    ),
                    modifier = Modifier.scale(0.75f)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Dynamic Text Transcript box
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .animateContentSize()
            ) {
                Text(
                    text = if (uiState.transcriptText.isEmpty()) "Say a command..." else "You spoke: \"${uiState.transcriptText}\"",
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (uiState.transcriptText.isEmpty()) Color.White.copy(alpha = 0.3f) else Color(0xFFFBBC05)
                )
                
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = uiState.assistantMessage,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier.testTag("assistant_message_box")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Pulsing Google color wave canvas
        AssistantWaveform(
            isListening = uiState.isListening,
            micVolume = uiState.micVolume,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Suggestion Chips list
        val suggestionChips = listOf(
            "Am I in the frame?",
            "How is the lighting?",
            "📸 Take Photo",
            "📹 Start Recording",
            "⏱️ Stop Recording",
            "🔄 Switch Camera"
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(suggestionChips) { chip ->
                SuggestionChipItem(
                    label = chip,
                    onClick = {
                        val commandText = when {
                            chip.contains("Take Photo") -> "take photo"
                            chip.contains("Start Recording") -> "start recording"
                            chip.contains("Stop Recording") -> "stop recording"
                            chip.contains("Switch Camera") -> "switch camera"
                            else -> chip
                        }
                        speechManager.executeNaturalCommand(commandText)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Primary Hardware Camera Action Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Manual Trigger mic tap
            IconButton(
                onClick = {
                    if (uiState.isListening) {
                        speechManager.stopListening()
                    } else {
                        speechManager.startListening()
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        if (uiState.isListening) Color(0xFF4285F4)
                        else Color(0xFF2C2C2C),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = if (uiState.isListening) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = "Trigger Assistant Speech Capture",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Snap photo shutter button
            IconButton(
                onClick = onCaptureClick,
                modifier = Modifier
                    .size(72.dp)
                    .background(Color.White, CircleShape)
                    .padding(4.dp)
                    .testTag("snap_photo_button")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color(0xFF141414))
                        .padding(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }

            // Record/Pause video shutter button
            IconButton(
                onClick = onVideoClick,
                modifier = Modifier
                    .size(56.dp)
                    .background(Color(0xFF2C2C2C), CircleShape)
                    .testTag("record_video_button")
            ) {
                Icon(
                    imageVector = if (uiState.isRecording) Icons.Default.Stop else Icons.Default.Videocam,
                    contentDescription = "Video Capture Toggle",
                    tint = if (uiState.isRecording) Color.Red else Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }

            // Pause/Resume video recording button
            if (uiState.isRecording) {
                IconButton(
                    onClick = onPauseClick,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF2C2C2C), CircleShape)
                ) {
                    Icon(
                        imageVector = if (uiState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "Recording pause toggle",
                        tint = Color.White
                    )
                }
            } else {
                // Display Gallery thumbnail of the most recent item captured
                val lastItem = uiState.mediaHistory.firstOrNull()
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF222222))
                        .clickable {
                            if (lastItem != null) {
                                Toast.makeText(context, "Local file cached at:\n${lastItem.path}", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "No items in live roll yet.", Toast.LENGTH_SHORT).show()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (lastItem != null) {
                        Icon(
                            imageVector = if (lastItem.type == MediaType.PHOTO) Icons.Outlined.Photo else Icons.Outlined.Videocam,
                            contentDescription = "Recent roll thumbnail",
                            tint = Color(0xFFFBBC05),
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.PermMedia,
                            contentDescription = "Empty Roll",
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SuggestionChipItem(
    label: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2E2E2E)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
        modifier = Modifier.clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = Color.White,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun StatusBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentColor: Color
) {
    Row(
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun HeaderSection(
    uiState: CameraUiState,
    onToggleResolution: () -> Unit,
    onToggleCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Red badge and resolution label
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                .border(0.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
                .clickable { onToggleResolution() }
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            // Pulsing dot
            val infiniteTransition = rememberInfiniteTransition(label = "pulse_red_dot")
            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(800, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alpha_dot"
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444).copy(alpha = alpha))
            )
            Text(
                text = if (uiState.selectedResolution == "1080p") "FHD • 60" else "HD • 60",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        // Right quick button controllers
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Resolution switch icon key
            IconButton(
                onClick = onToggleResolution,
                modifier = Modifier
                    .size(40.dp)
                    .background(Color.White.copy(alpha = 0.08f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Toggle Resolution Quality Settings",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Switch camera facing lens button
            IconButton(
                onClick = onToggleCamera,
                modifier = Modifier
                    .size(40.dp)
                    .background(Color.White.copy(alpha = 0.08f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.FlipCameraAndroid,
                    contentDescription = "Switch Camera Front/Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun PrivacyBadgeOverlay(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.TopStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .background(Color(0xFF10B981).copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                .border(0.5.dp, Color(0xFF10B981).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            // Pulse emerald light
            val infiniteTransition = rememberInfiniteTransition(label = "pulse_green")
            val alpha by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "alpha_green"
            )
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF34D399).copy(alpha = alpha))
            )
            Text(
                text = "LOCAL AI SECURE",
                color = Color(0xFF34D399),
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
fun AssistantOverlayCard(
    transcriptText: String,
    assistantMessage: String,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.55f)),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .animateContentSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Tracking upper tag
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isListening) Color(0xFF3B82F6) else Color.White.copy(alpha = 0.4f))
                    )
                    Text(
                        text = if (isListening) "ASSISTANT ACTIVE" else "ASSISTANT STANDBY",
                        color = if (isListening) Color(0xFF93C5FD) else Color.White.copy(alpha = 0.5f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Beautiful large message
                Text(
                    text = assistantMessage.ifEmpty { "Frame your shot or ask: Am I in the frame?" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp,
                    modifier = Modifier.testTag("assistant_message_box")
                )

                if (transcriptText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "\"$transcriptText\"",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFFBBC05),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun GoogleColorsBar(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFF4285F4)))
        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFFEA4335)))
        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFFFBBC05)))
        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFF34A853)))
    }
}

@Composable
fun FooterSection(
    uiState: CameraUiState,
    speechManager: SpeechManager,
    viewModel: CameraViewModel,
    onCaptureClick: () -> Unit,
    onVideoClick: () -> Unit,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeMode by remember { mutableStateOf("VIDEO") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(top = 8.dp, bottom = 12.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Subtle hands-free mic bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (uiState.isListening) Color(0xFF3B82F6) else Color.White.copy(alpha = 0.2f))
                )
                Text(
                    text = if (uiState.isListening) "Mic Active" else "Assistant Ready",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }

            // Continuous Hands-Free toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Hands-free trigger",
                    fontSize = 11.sp,
                    color = if (uiState.isHandsFreeActive) Color(0xFF3B82F6) else Color.White.copy(alpha = 0.4f),
                    fontWeight = FontWeight.Medium
                )
                Switch(
                    checked = uiState.isHandsFreeActive,
                    onCheckedChange = { viewModel.toggleHandsFree() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF3B82F6),
                        uncheckedThumbColor = Color.Gray,
                        uncheckedTrackColor = Color.DarkGray
                    ),
                    modifier = Modifier.scale(0.7f)
                )
            }
        }

        // Assistant Waveform pulsing visualizer
        AssistantWaveform(
            isListening = uiState.isListening,
            micVolume = uiState.micVolume,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        // Suggestion Chips list
        val suggestionChips = listOf(
            "Am I in the frame?",
            "How is the lighting?",
            "📸 Take Photo",
            "📹 Start Recording",
            "⏱️ Stop Recording",
            "🔄 Switch Camera"
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(suggestionChips) { chip ->
                SuggestionChipItem(
                    label = chip,
                    onClick = {
                        val commandText = when {
                            chip.contains("Take Photo") -> "take photo"
                            chip.contains("Start Recording") -> "start recording"
                            chip.contains("Stop Recording") -> "stop recording"
                            chip.contains("Switch Camera") -> "switch camera"
                            else -> chip
                        }
                        speechManager.executeNaturalCommand(commandText)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Mode Selector: PHOTO, VIDEO, CINEMATIC, PORTRAIT
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("PHOTO", "VIDEO", "CINEMATIC", "PORTRAIT").forEach { mode ->
                val isSelected = activeMode == mode
                Box(
                    modifier = Modifier
                        .clickable {
                            activeMode = mode
                            if (mode == "CINEMATIC" || mode == "PORTRAIT") {
                                Toast.makeText(context, "$mode style selected", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = mode,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.4f)
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(2.dp)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Main Shutter / Action Controls Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Gallery Thumbnail (Indigo/Purple fallback, dynamic actual)
            val lastItem = uiState.mediaHistory.firstOrNull()
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF6366F1), Color(0xFFA855F7))
                        )
                    )
                    .border(2.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                    .clickable {
                        if (lastItem != null) {
                            Toast.makeText(context, "File located at:\n${lastItem.path}", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "Your media library is empty.", Toast.LENGTH_SHORT).show()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (lastItem != null) {
                    Icon(
                        imageVector = if (lastItem.type == MediaType.PHOTO) Icons.Outlined.Photo else Icons.Outlined.Videocam,
                        contentDescription = "Dynamic preview thumbnail",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Box(modifier = Modifier.size(20.dp))
                }
            }

            // Second left: Manual Microphone capture trigger button
            IconButton(
                onClick = {
                    if (uiState.isListening) {
                        speechManager.stopListening()
                    } else {
                        speechManager.startListening()
                    }
                },
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        if (uiState.isListening) Color(0xFF3B82F6)
                        else Color.White.copy(alpha = 0.1f),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = if (uiState.isListening) Icons.Default.MicOff else Icons.Default.Mic,
                    contentDescription = "Microphone Speech Switch",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Center: Master Shutter (white halo + center response)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(80.dp)
            ) {
                // Outer subtle halo ring
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(2.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                )

                // Shutter button inside the halo
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            if (activeMode == "PHOTO") {
                                onCaptureClick()
                            } else {
                                onVideoClick()
                            }
                        }
                        .testTag(if (activeMode == "PHOTO") "snap_photo_button" else "record_video_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (activeMode == "VIDEO") {
                        // Standard red center for video recording
                        if (uiState.isRecording) {
                            // Recording red square
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .background(Color(0xFFDC2626), RoundedCornerShape(4.dp))
                            )
                        } else {
                            // Inactive red circle
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFDC2626))
                            )
                        }
                    } else {
                        // Standard inner circle for photo capture
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.15f))
                        )
                    }
                }
            }

            // Second Right: Video Record Pause/Resume controller button if active
            if (uiState.isRecording) {
                IconButton(
                    onClick = onPauseClick,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color.White.copy(alpha = 0.1f), CircleShape)
                ) {
                    Icon(
                        imageVector = if (uiState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "Recording pause switch",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(44.dp))
            }

            // Right: Flip primary camera lens switch
            IconButton(
                onClick = { viewModel.toggleCameraFacing() },
                modifier = Modifier
                    .size(44.dp)
                    .background(Color.White.copy(alpha = 0.1f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.FlipCameraAndroid,
                    contentDescription = "Flip Lens Position",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Center voice prompt message
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = null,
                tint = Color(0xFF60A5FA),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "Say \"Start Recording\" or \"Take Photo\" for voice directive",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
