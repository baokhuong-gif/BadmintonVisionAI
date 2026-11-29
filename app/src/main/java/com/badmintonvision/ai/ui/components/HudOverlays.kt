package com.badmintonvision.ai.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.badmintonvision.ai.model.CourtLandingSpot
import com.badmintonvision.ai.model.PoseMetrics
import com.badmintonvision.ai.model.ShuttlePoint
import com.badmintonvision.ai.model.StrokeType
import com.badmintonvision.ai.ui.theme.CourtSurfaceGreen
import com.badmintonvision.ai.ui.theme.HairlineBorder
import com.google.mlkit.vision.pose.PoseLandmark

private val SKELETON_BONES = listOf(
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
    PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
    PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
    PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
    PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
    PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE
)

@Composable
fun AiHudCanvasOverlay(
    poseMetrics: PoseMetrics?,
    shuttleTrail: List<ShuttlePoint>,
    showPose: Boolean,
    showShuttle: Boolean,
    showCourtCalibration: Boolean,
    isRightHanded: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // 1. Subtle Calibration Guide
        if (showCourtCalibration) {
            val topY = h * 0.36f
            val bottomY = h * 0.88f
            val courtPath = Path().apply {
                moveTo(w * 0.22f, topY)
                lineTo(w * 0.78f, topY)
                lineTo(w * 0.94f, bottomY)
                lineTo(w * 0.06f, bottomY)
                close()
            }
            drawPath(
                path = courtPath,
                color = Color.White.copy(alpha = 0.45f),
                style = Stroke(
                    width = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                )
            )
            val midY = (topY + bottomY) * 0.48f
            drawLine(
                color = Color.White.copy(alpha = 0.55f),
                start = Offset(w * 0.14f, midY),
                end = Offset(w * 0.86f, midY),
                strokeWidth = 2f
            )
        }

        // 2. Clean Minimalist White Wireframe Pose Skeleton
        if (showPose && poseMetrics != null) {
            val map = poseMetrics.landmarks

            for ((startId, endId) in SKELETON_BONES) {
                val p1 = map[startId]
                val p2 = map[endId]
                if (p1 != null && p2 != null && p1.likelihood > 0.35f && p2.likelihood > 0.35f) {
                    val o1 = Offset(p1.x * w, p1.y * h)
                    val o2 = Offset(p2.x * w, p2.y * h)
                    // Subtle dark shadow for contrast on bright backgrounds
                    drawLine(
                        color = Color.Black.copy(alpha = 0.35f),
                        start = o1,
                        end = o2,
                        strokeWidth = 5f,
                        cap = StrokeCap.Round
                    )
                    // Crisp thin white bone line
                    drawLine(
                        color = Color.White.copy(alpha = 0.88f),
                        start = o1,
                        end = o2,
                        strokeWidth = 2.6f,
                        cap = StrokeCap.Round
                    )
                }
            }

            for ((id, pt) in map) {
                if (pt.likelihood > 0.4f && id in 0..28) {
                    val center = Offset(pt.x * w, pt.y * h)
                    drawCircle(color = Color.Black.copy(alpha = 0.4f), radius = 5f, center = center)
                    drawCircle(color = Color.White, radius = 3.5f, center = center)
                }
            }

            val elbowPt = map[if (isRightHanded) PoseLandmark.RIGHT_ELBOW else PoseLandmark.LEFT_ELBOW]
            val kneePt = map[if (isRightHanded) PoseLandmark.RIGHT_KNEE else PoseLandmark.LEFT_KNEE]

            val anglePaint = Paint().apply {
                isAntiAlias = true
                color = android.graphics.Color.WHITE
                textSize = 24f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setShadowLayer(6f, 0f, 1f, android.graphics.Color.BLACK)
            }

            if (elbowPt != null && elbowPt.likelihood > 0.4f) {
                drawContext.canvas.nativeCanvas.drawText(
                    "${poseMetrics.elbowAngleDeg}°",
                    elbowPt.x * w + 12f,
                    elbowPt.y * h - 8f,
                    anglePaint
                )
            }
            if (kneePt != null && kneePt.likelihood > 0.4f) {
                drawContext.canvas.nativeCanvas.drawText(
                    "${poseMetrics.kneeAngleDeg}°",
                    kneePt.x * w + 12f,
                    kneePt.y * h,
                    anglePaint
                )
            }
        }

        // 3. Clean Tapered White Shuttlecock Trajectory & Speed Tag
        if (showShuttle && shuttleTrail.isNotEmpty()) {
            for (i in 1 until shuttleTrail.size) {
                val prev = shuttleTrail[i - 1]
                val cur = shuttleTrail[i]
                val progress = i.toFloat() / shuttleTrail.size

                drawLine(
                    color = Color.White.copy(alpha = progress * 0.78f),
                    start = Offset(prev.x * w, prev.y * h),
                    end = Offset(cur.x * w, cur.y * h),
                    strokeWidth = 1.5f + progress * 4.5f,
                    cap = StrokeCap.Round
                )
            }

            val head = shuttleTrail.last()
            val headOffset = Offset(head.x * w, head.y * h)
            drawCircle(
                color = Color.White,
                radius = 5f,
                center = headOffset
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.75f),
                radius = 12f,
                center = headOffset,
                style = Stroke(width = 1.8f)
            )

            if (head.speedKmh >= 18f) {
                val speedPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.WHITE
                    textSize = 26f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setShadowLayer(8f, 0f, 1f, android.graphics.Color.BLACK)
                }
                drawContext.canvas.nativeCanvas.drawText(
                    "${head.speedKmh.toInt()} km/h",
                    (headOffset.x + 16f).coerceAtMost(w - 140f),
                    (headOffset.y - 12f).coerceAtLeast(36f),
                    speedPaint
                )
            }
        }
    }
}

@Composable
fun BadmintonCourtMap(
    landingSpots: List<CourtLandingSpot>,
    onTapCourt: ((Float, Float) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xAD12161C))
            .border(1.dp, HairlineBorder, shape)
            .then(
                if (onTapCourt != null) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { offset ->
                            if (size.width > 0 && size.height > 0) {
                                onTapCourt(
                                    offset.x / size.width.toFloat(),
                                    offset.y / size.height.toFloat()
                                )
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = size.width * 0.09f
            val padY = size.height * 0.07f
            val cw = size.width - padX * 2f
            val ch = size.height - padY * 2f

            drawRect(
                color = CourtSurfaceGreen.copy(alpha = 0.65f),
                topLeft = Offset(padX, padY),
                size = Size(cw, ch)
            )

            val lineColor = Color.White.copy(alpha = 0.55f)
            val lineW = 1.3f

            drawRect(
                color = lineColor,
                topLeft = Offset(padX, padY),
                size = Size(cw, ch),
                style = Stroke(width = lineW)
            )

            val singlesInset = cw * 0.075f
            drawLine(lineColor, Offset(padX + singlesInset, padY), Offset(padX + singlesInset, padY + ch), lineW)
            drawLine(lineColor, Offset(padX + cw - singlesInset, padY), Offset(padX + cw - singlesInset, padY + ch), lineW)

            val netY = padY + ch * 0.5f
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = Offset(padX - 2f, netY),
                end = Offset(padX + cw + 2f, netY),
                strokeWidth = 1.8f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))
            )

            val shortServiceOffset = ch * 0.148f
            val topShortY = netY - shortServiceOffset
            val botShortY = netY + shortServiceOffset
            drawLine(lineColor, Offset(padX, topShortY), Offset(padX + cw, topShortY), lineW)
            drawLine(lineColor, Offset(padX, botShortY), Offset(padX + cw, botShortY), lineW)

            val midX = padX + cw * 0.5f
            drawLine(lineColor, Offset(midX, padY), Offset(midX, topShortY), lineW)
            drawLine(lineColor, Offset(midX, botShortY), Offset(midX, padY + ch), lineW)

            for (spot in landingSpots) {
                val sx = spot.courtX * size.width
                val sy = spot.courtY * size.height
                val isSmash = spot.strokeType == StrokeType.SMASH
                val dotColor = if (isSmash) Color(0xFFF87171) else Color.White
                drawCircle(
                    color = dotColor.copy(alpha = 0.30f),
                    radius = 7f,
                    center = Offset(sx, sy)
                )
                drawCircle(
                    color = dotColor,
                    radius = 3.2f,
                    center = Offset(sx, sy)
                )
            }
        }
    }
}
