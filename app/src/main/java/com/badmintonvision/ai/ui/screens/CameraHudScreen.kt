package com.badmintonvision.ai.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.badmintonvision.ai.BuildConfig
import com.badmintonvision.ai.analyzer.BadmintonVisionAnalyzer
import com.badmintonvision.ai.model.LiveTelemetryState
import com.badmintonvision.ai.ui.components.AiHudCanvasOverlay
import com.badmintonvision.ai.ui.components.BadmintonCourtMap
import com.badmintonvision.ai.ui.components.OtaUpdateDialog
import com.badmintonvision.ai.ui.theme.CardGlass
import com.badmintonvision.ai.ui.theme.CardSolid
import com.badmintonvision.ai.ui.theme.CourtSurfaceGreen
import com.badmintonvision.ai.ui.theme.HairlineBorder
import com.badmintonvision.ai.ui.theme.SmashFlame
import com.badmintonvision.ai.ui.theme.TextMuted
import com.badmintonvision.ai.updater.AppUpdateManager
import com.badmintonvision.ai.updater.ReleaseUpdateInfo
import com.badmintonvision.ai.viewmodel.BadmintonViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

@Composable
fun CameraHudScreen(
    viewModel: BadmintonViewModel,
    onOpenReport: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var availableUpdate by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    // Silent startup check if GitHub repo is configured
    LaunchedEffect(Unit) {
        val manager = AppUpdateManager(context)
        if (manager.getConfiguredRepo().contains("/")) {
            manager.checkLatestRelease().onSuccess { info ->
                if (info.isNewer) {
                    availableUpdate = info
                }
            }
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    val visionAnalyzer = remember {
        BadmintonVisionAnalyzer(
            isRightHandedProvider = { viewModel.state.value.isRightHanded },
            isFrontCameraProvider = { viewModel.state.value.useFrontCamera },
            courtSpanMetersProvider = { viewModel.state.value.courtSpanMeters },
            onResult = { viewModel.onFrameAnalyzed(it) }
        )
    }

    LaunchedEffect(state.useFrontCamera) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val cameraProvider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(640, 480),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor, visionAnalyzer)
                }

            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.from(
                        Quality.HD,
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                    )
                )
                .build()
            val vidCap = VideoCapture.withOutput(recorder)
            videoCapture = vidCap

            val selector = if (state.useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    imageAnalysis,
                    vidCap
                )
            } catch (e: Exception) {
                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageAnalysis
                    )
                } catch (_: Exception) {
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            visionAnalyzer.close()
            cameraExecutor.shutdown()
        }
    }

    CameraHudContent(
        state = state,
        hasNewUpdate = availableUpdate != null,
        newUpdateTag = availableUpdate?.versionTag,
        cameraBackground = {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        },
        onAddScoreA = viewModel::addPointPlayerA,
        onMinusScoreA = viewModel::decrementScoreA,
        onAddScoreB = viewModel::addPointPlayerB,
        onMinusScoreB = viewModel::decrementScoreB,
        onToggleDemo = viewModel::toggleDemoSimulation,
        onTapMiniCourt = viewModel::addManualLandingSpot,
        onTogglePose = viewModel::togglePoseSkeleton,
        onToggleShuttle = viewModel::toggleShuttleTrail,
        onToggleMiniCourt = viewModel::toggleMiniCourt,
        onToggleCalibration = viewModel::toggleCalibrationGrid,
        onToggleHandedness = viewModel::toggleHandedness,
        onToggleCamera = viewModel::toggleCameraLens,
        onUpdateCourtSpan = viewModel::updateCourtSpanMeters,
        onOpenUpdater = { showUpdateDialog = true },
        onNewSet = {
            viewModel.saveAndResetMatch()
            Toast.makeText(context, "Đã lưu hiệp đấu & đặt lại thông số", Toast.LENGTH_SHORT).show()
        },
        onToggleRecording = {
            if (state.isRecordingVideo) {
                activeRecording?.stop()
                activeRecording = null
            } else {
                startCameraVideoRecording(
                    context = context,
                    videoCapture = videoCapture,
                    onStarted = { rec ->
                        activeRecording = rec
                        viewModel.setRecordingState(true)
                    },
                    onSaved = { title, uriStr, durSec ->
                        viewModel.setRecordingState(false)
                        viewModel.onVideoSaved(title, uriStr, durSec)
                        activeRecording = null
                        Toast.makeText(
                            context,
                            "Đã lưu video vào Movies/BadmintonVision",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onError = { msg ->
                        viewModel.setRecordingState(false)
                        activeRecording = null
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    durationProvider = { viewModel.state.value.recordingSeconds }
                )
            }
        },
        onOpenReport = onOpenReport
    )

    if (showUpdateDialog) {
        OtaUpdateDialog(
            initialReleaseInfo = availableUpdate,
            onReleaseDetected = { availableUpdate = it },
            onDismiss = { showUpdateDialog = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CameraHudContent(
    state: LiveTelemetryState,
    hasNewUpdate: Boolean = false,
    newUpdateTag: String? = null,
    cameraBackground: @Composable () -> Unit = { SimulatedArenaBackdrop() },
    onAddScoreA: () -> Unit = {},
    onMinusScoreA: () -> Unit = {},
    onAddScoreB: () -> Unit = {},
    onMinusScoreB: () -> Unit = {},
    onToggleDemo: () -> Unit = {},
    onTapMiniCourt: (Float, Float) -> Unit = { _, _ -> },
    onTogglePose: () -> Unit = {},
    onToggleShuttle: () -> Unit = {},
    onToggleMiniCourt: () -> Unit = {},
    onToggleCalibration: () -> Unit = {},
    onToggleHandedness: () -> Unit = {},
    onToggleCamera: () -> Unit = {},
    onUpdateCourtSpan: (Float) -> Unit = {},
    onOpenUpdater: () -> Unit = {},
    onNewSet: () -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onOpenReport: () -> Unit = {}
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        cameraBackground()

        AiHudCanvasOverlay(
            poseMetrics = state.poseMetrics,
            shuttleTrail = state.shuttleTrail,
            showPose = state.showPoseSkeleton,
            showShuttle = state.showShuttleTrail,
            showCourtCalibration = state.showCourtCalibrationGrid,
            isRightHanded = state.isRightHanded
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // --- TOP COMPACT TELEMETRY STRIP ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardGlass)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column {
                        Text(
                            text = "${state.playerAName} (${state.setsPlayerA})",
                            color = TextMuted,
                            fontSize = 9.5.sp,
                            maxLines = 1
                        )
                        Text(
                            text = "${state.playerBName} (${state.setsPlayerB})",
                            color = TextMuted,
                            fontSize = 9.5.sp,
                            maxLines = 1
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${state.scorePlayerA}",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.combinedClickable(
                                onClick = onAddScoreA,
                                onLongClick = onMinusScoreA
                            )
                        )
                        Text(
                            text = " : ",
                            color = TextMuted,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "${state.scorePlayerB}",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.combinedClickable(
                                onClick = onAddScoreB,
                                onLongClick = onMinusScoreB
                            )
                        )
                    }
                }

                MetricDivider()

                MetricReadout(
                    label = "TỐC ĐỘ (ĐỈNH ${state.maxSpeedKmh.roundToInt()})",
                    value = "${state.currentSpeedKmh.roundToInt()} km/h"
                )

                MetricDivider()

                MetricReadout(
                    label = "CÚ ĐÁNH · RALLY",
                    value = "${state.lastDetectedStroke.shortBadge} · ${state.rallyShots}"
                )

                MetricDivider()

                val pm = state.poseMetrics
                MetricReadout(
                    label = "KHUỶU · GỐI · ĐIỂM",
                    value = if (pm != null) {
                        "${pm.elbowAngleDeg}° · ${pm.kneeAngleDeg}° · ${pm.postureScore}"
                    } else {
                        "--° · --° · --"
                    }
                )
            }

            // --- MIDDLE ---
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 8.dp)
            ) {
                if (state.showMiniCourt) {
                    BadmintonCourtMap(
                        landingSpots = state.landingSpots,
                        onTapCourt = onTapMiniCourt,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(width = 66.dp, height = 110.dp)
                    )
                }

                if (state.showCourtCalibrationGrid) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .width(240.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardGlass)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${"%.1f".format(state.courtSpanMeters)}m",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(Modifier.width(6.dp))
                        Slider(
                            value = state.courtSpanMeters,
                            onValueChange = onUpdateCourtSpan,
                            valueRange = 5.0f..15.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // --- BOTTOM MINIMAL CAMERA BAR ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CardGlass)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(50))
                                .clickable { menuExpanded = true }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Tuỳ chọn",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = when {
                                    hasNewUpdate -> "Tuỳ chọn · Bản mới!"
                                    state.isDemoSimulation -> "Tuỳ chọn · DEMO"
                                    else -> "Tuỳ chọn"
                                },
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier.background(CardSolid)
                        ) {
                            DropdownMenuItem(
                                text = { Text("${if (state.isDemoSimulation) "✓ " else ""}Chế độ mô phỏng Demo") },
                                onClick = { onToggleDemo(); menuExpanded = false }
                            )
                            DropdownMenuItem(
                                text = { Text("${if (state.showPoseSkeleton) "✓ " else ""}Hiện khung xương tư thế") },
                                onClick = { onTogglePose() }
                            )
                            DropdownMenuItem(
                                text = { Text("${if (state.showShuttleTrail) "✓ " else ""}Hiện đường cầu bay") },
                                onClick = { onToggleShuttle() }
                            )
                            DropdownMenuItem(
                                text = { Text("${if (state.showMiniCourt) "✓ " else ""}Hiện sân cầu góc màn hình") },
                                onClick = { onToggleMiniCourt() }
                            )
                            DropdownMenuItem(
                                text = { Text("${if (state.showCourtCalibrationGrid) "✓ " else ""}Căn thước chiều rộng sân") },
                                onClick = { onToggleCalibration(); menuExpanded = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Tay thuận: ${if (state.isRightHanded) "Phải" else "Trái"}") },
                                onClick = { onToggleHandedness() }
                            )
                            HorizontalDivider(color = HairlineBorder)
                            DropdownMenuItem(
                                text = { Text("Lưu hiệp & Đặt lại thông số") },
                                onClick = { onNewSet(); menuExpanded = false }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (hasNewUpdate && newUpdateTag != null) {
                                            "Cập nhật phiên bản mới ($newUpdateTag)"
                                        } else {
                                            "Kiểm tra cập nhật (v${BuildConfig.VERSION_NAME})"
                                        }
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenUpdater()
                                }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(CardGlass)
                            .border(1.dp, HairlineBorder, CircleShape)
                            .clickable { onToggleCamera() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cameraswitch,
                            contentDescription = "Đổi camera",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Center Shutter
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color.White, CircleShape)
                            .clickable { onToggleRecording() },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (state.isRecordingVideo) 20.dp else 38.dp)
                                .clip(if (state.isRecordingVideo) RoundedCornerShape(5.dp) else CircleShape)
                                .background(SmashFlame)
                        )
                    }

                    if (state.isRecordingVideo) {
                        Text(
                            text = formatDuration(state.recordingSeconds),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(CardGlass)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                // Right Data Link
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CardGlass)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(50))
                        .clickable { onOpenReport() }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Số liệu (${state.totalShots})",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricReadout(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            color = TextMuted,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 13.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(24.dp)
            .background(HairlineBorder)
    )
}

@Composable
fun SimulatedArenaBackdrop() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF14181F),
                    Color(0xFF1B222C),
                    Color(0xFF151E1B)
                )
            )
        )
        val courtFloor = Path().apply {
            moveTo(w * 0.16f, h * 0.48f)
            lineTo(w * 0.84f, h * 0.48f)
            lineTo(w * 0.98f, h * 0.96f)
            lineTo(w * 0.02f, h * 0.96f)
            close()
        }
        drawPath(courtFloor, color = CourtSurfaceGreen.copy(alpha = 0.55f))
        drawPath(courtFloor, color = Color.White.copy(alpha = 0.40f), style = Stroke(width = 2f))

        drawLine(
            color = Color.White.copy(alpha = 0.30f),
            start = Offset(w * 0.5f, h * 0.48f),
            end = Offset(w * 0.5f, h * 0.96f),
            strokeWidth = 1.8f
        )
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(w * 0.12f, h * 0.58f),
            end = Offset(w * 0.88f, h * 0.58f),
            strokeWidth = 2.5f
        )
    }
}

@SuppressLint("MissingPermission")
private fun startCameraVideoRecording(
    context: Context,
    videoCapture: VideoCapture<Recorder>?,
    onStarted: (Recording) -> Unit,
    onSaved: (String, String, Int) -> Unit,
    onError: (String) -> Unit,
    durationProvider: () -> Int
) {
    if (videoCapture == null) {
        onError("Thiết bị này không hỗ trợ quay video đồng thời khi đang bật phân tích AI.")
        return
    }

    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val displayTitle = "BadmintonAI_$stamp"
    val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, displayTitle)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/BadmintonVision")
        }
    }

    val outputOptions = MediaStoreOutputOptions.Builder(
        context.contentResolver,
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    ).setContentValues(contentValues).build()

    val hasAudioPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    val pending = videoCapture.output.prepareRecording(context, outputOptions).let {
        if (hasAudioPermission) it.withAudioEnabled() else it
    }

    var recordingRef: Recording? = null
    recordingRef = pending.start(ContextCompat.getMainExecutor(context)) { event ->
        when (event) {
            is VideoRecordEvent.Start -> {
                recordingRef?.let(onStarted)
            }
            is VideoRecordEvent.Finalize -> {
                val dur = durationProvider()
                if (!event.hasError()) {
                    onSaved(displayTitle, event.outputResults.outputUri.toString(), dur)
                } else {
                    onError("Không thể lưu video (Mã lỗi: ${event.error})")
                }
            }
        }
    }
}

private fun formatDuration(sec: Int): String {
    val m = sec / 60
    val s = sec % 60
    return "%02d:%02d".format(m, s)
}
