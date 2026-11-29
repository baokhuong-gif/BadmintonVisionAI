package com.badmintonvision.ai.analyzer

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.badmintonvision.ai.model.NormalizedPoint
import com.badmintonvision.ai.model.PoseMetrics
import com.badmintonvision.ai.model.ShuttlePoint
import com.badmintonvision.ai.model.StrokeType
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class FrameAnalysisResult(
    val poseMetrics: PoseMetrics?,
    val detectedStroke: StrokeType?,
    val shuttlePoint: ShuttlePoint?,
    val hitDetected: Boolean,
    val landingNormalized: Pair<Float, Float>?,
    val fps: Int
)

class BadmintonVisionAnalyzer(
    private val isRightHandedProvider: () -> Boolean,
    private val isFrontCameraProvider: () -> Boolean,
    private val courtSpanMetersProvider: () -> Float,
    private val onResult: (FrameAnalysisResult) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = PoseDetectorOptions.Builder()
        .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
        .build()

    private val poseDetector = PoseDetection.getClient(options)
    private val isBusy = AtomicBoolean(false)

    // Downsampled luminance grid for high-speed shuttlecock motion + bright peak detection
    private val gridW = 96
    private val gridH = 72
    private var prevLumaGrid: IntArray? = null

    // Temporal tracking state
    private var lastFrameTimeMs = 0L
    private var smoothedFps = 30f

    private var prevWristPoint: NormalizedPoint? = null
    private var prevWristTimeMs = 0L
    private var lastStrokeTriggerMs = 0L

    private var lastShuttlePoint: ShuttlePoint? = null
    private var prevShuttleVelX = 0f
    private var prevShuttleVelY = 0f
    private var lastHitTriggerMs = 0L

    // Latest body bounding box (in normalized coordinates) to avoid confusing white shoes/shirt with shuttlecock
    @Volatile
    private var bodyBox: FloatArray? = null // [minX, minY, maxX, maxY]

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        if (!isBusy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        val nowMs = System.currentTimeMillis()
        val dtSec = if (lastFrameTimeMs > 0L) {
            ((nowMs - lastFrameTimeMs).coerceIn(8L, 250L)) / 1000f
        } else {
            1f / 30f
        }
        lastFrameTimeMs = nowMs
        val instantFps = 1f / dtSec
        smoothedFps = smoothedFps * 0.85f + instantFps * 0.15f

        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val mirrorX = isFrontCameraProvider()

        // 1. Fast synchronous shuttlecock motion extraction from Y-plane before passing image to ML Kit
        val shuttleDetection = detectShuttleFromYPlane(
            yPlane = mediaImage.planes[0].buffer,
            rowStride = mediaImage.planes[0].rowStride,
            srcW = imageProxy.width,
            srcH = imageProxy.height,
            rotationDegrees = rotationDegrees,
            mirrorX = mirrorX,
            nowMs = nowMs
        )

        // 2. ML Kit Pose Detection on the frame
        val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)
        val rotatedW = if (rotationDegrees == 90 || rotationDegrees == 270) imageProxy.height else imageProxy.width
        val rotatedH = if (rotationDegrees == 90 || rotationDegrees == 270) imageProxy.width else imageProxy.height

        poseDetector.process(inputImage)
            .addOnSuccessListener { pose ->
                val (poseMetrics, strokeFromPose) = analyzePoseAndStroke(
                    pose = pose,
                    frameW = rotatedW.toFloat().coerceAtLeast(1f),
                    frameH = rotatedH.toFloat().coerceAtLeast(1f),
                    mirrorX = mirrorX,
                    nowMs = nowMs
                )

                onResult(
                    FrameAnalysisResult(
                        poseMetrics = poseMetrics,
                        detectedStroke = strokeFromPose,
                        shuttlePoint = shuttleDetection.point,
                        hitDetected = shuttleDetection.hitDetected || strokeFromPose != null,
                        landingNormalized = shuttleDetection.landingSpot,
                        fps = smoothedFps.roundToInt().coerceIn(1, 60)
                    )
                )
            }
            .addOnFailureListener {
                onResult(
                    FrameAnalysisResult(
                        poseMetrics = null,
                        detectedStroke = null,
                        shuttlePoint = shuttleDetection.point,
                        hitDetected = shuttleDetection.hitDetected,
                        landingNormalized = shuttleDetection.landingSpot,
                        fps = smoothedFps.roundToInt().coerceIn(1, 60)
                    )
                )
            }
            .addOnCompleteListener {
                imageProxy.close()
                isBusy.set(false)
            }
    }

    private data class ShuttleTrackOutput(
        val point: ShuttlePoint?,
        val hitDetected: Boolean,
        val landingSpot: Pair<Float, Float>?
    )

    private fun detectShuttleFromYPlane(
        yPlane: ByteBuffer,
        rowStride: Int,
        srcW: Int,
        srcH: Int,
        rotationDegrees: Int,
        mirrorX: Boolean,
        nowMs: Long
    ): ShuttleTrackOutput {
        yPlane.rewind()
        val limit = yPlane.limit()
        val currentGrid = IntArray(gridW * gridH)

        for (gy in 0 until gridH) {
            val normY = (gy + 0.5f) / gridH
            for (gx in 0 until gridW) {
                val normX = (gx + 0.5f) / gridW
                val (u, v) = mapDisplayToSensor(normX, normY, rotationDegrees, mirrorX)
                val sx = (u * (srcW - 1)).toInt().coerceIn(0, srcW - 1)
                val sy = (v * (srcH - 1)).toInt().coerceIn(0, srcH - 1)
                val idx = sy * rowStride + sx
                val luma = if (idx in 0 until limit) (yPlane.get(idx).toInt() and 0xFF) else 0
                currentGrid[gy * gridW + gx] = luma
            }
        }

        val prevGrid = prevLumaGrid
        prevLumaGrid = currentGrid
        if (prevGrid == null) {
            return ShuttleTrackOutput(null, false, null)
        }

        val activeBodyBox = bodyBox
        var bestScore = 0f
        var bestGx = -1
        var bestGy = -1

        // Search for compact bright fast-moving peak (characteristic of white/neon-yellow shuttlecock)
        for (gy in 2 until gridH - 2) {
            val ny = (gy + 0.5f) / gridH
            for (gx in 2 until gridW - 2) {
                val nx = (gx + 0.5f) / gridW

                // Skip interior of player torso to avoid tracking shirt/shoes as shuttlecock
                if (activeBodyBox != null) {
                    if (nx > activeBodyBox[0] && nx < activeBodyBox[2] &&
                        ny > activeBodyBox[1] && ny < activeBodyBox[3]
                    ) {
                        continue
                    }
                }

                val centerIdx = gy * gridW + gx
                val luma = currentGrid[centerIdx]
                if (luma < 155) continue // Shuttlecock is bright

                val temporalDiff = luma - prevGrid[centerIdx]
                if (temporalDiff < 24) continue // Must have freshly moved into this cell

                // Check local compactness (brighter than outer 2-cell ring)
                val ringMean = (
                    currentGrid[(gy - 2) * gridW + gx] +
                        currentGrid[(gy + 2) * gridW + gx] +
                        currentGrid[gy * gridW + (gx - 2)] +
                        currentGrid[gy * gridW + (gx + 2)]
                    ) * 0.25f
                val localContrast = luma - ringMean
                if (localContrast < 18f) continue

                // Reject large moving walls/arms by checking that outer ring didn't all move uniformly
                val ringDiff = (
                    abs(currentGrid[(gy - 2) * gridW + gx] - prevGrid[(gy - 2) * gridW + gx]) +
                        abs(currentGrid[(gy + 2) * gridW + gx] - prevGrid[(gy + 2) * gridW + gx])
                    ) * 0.5f
                if (ringDiff > temporalDiff * 0.85f) continue

                var candidateScore = temporalDiff * 1.4f + localContrast * 1.2f

                // Continuity bonus if near previous shuttle position
                lastShuttlePoint?.let { prevPt ->
                    if (nowMs - prevPt.timestampMs < 350L) {
                        val dist = hypot(nx - prevPt.x, ny - prevPt.y)
                        if (dist < 0.28f) {
                            candidateScore *= (1.45f - dist)
                        } else if (dist > 0.55f) {
                            candidateScore *= 0.55f
                        }
                    }
                }

                if (candidateScore > bestScore) {
                    bestScore = candidateScore
                    bestGx = gx
                    bestGy = gy
                }
            }
        }

        if (bestGx < 0 || bestScore < 62f) {
            return ShuttleTrackOutput(null, false, null)
        }

        val rawX = (bestGx + 0.5f) / gridW
        val rawY = (bestGy + 0.5f) / gridH

        val prev = lastShuttlePoint
        var speedKmh = 0f
        var hitDetected = false
        var landingSpot: Pair<Float, Float>? = null

        val smoothedX: Float
        val smoothedY: Float

        if (prev != null && (nowMs - prev.timestampMs) in 8L..400L) {
            val elapsedSec = (nowMs - prev.timestampMs) / 1000f
            smoothedX = prev.x * 0.25f + rawX * 0.75f
            smoothedY = prev.y * 0.25f + rawY * 0.75f

            val dx = smoothedX - prev.x
            val dy = smoothedY - prev.y
            val normDist = hypot(dx, dy)

            // Convert normalized screen travel to real-world meters using calibrated court span
            val metersMoved = normDist * courtSpanMetersProvider()
            // Perspective & drag compensation factor for shuttle peak deceleration
            val rawKmh = (metersMoved / elapsedSec) * 3.6f * 1.35f
            speedKmh = rawKmh.coerceIn(12f, 420f)

            val vx = dx / elapsedSec
            val vy = dy / elapsedSec

            // Detect racket contact / direction reversal or sharp speed surge
            val dotDir = vx * prevShuttleVelX + vy * prevShuttleVelY
            val speedSurge = speedKmh > prev.speedKmh * 1.55f && speedKmh > 55f
            if ((dotDir < -0.15f || speedSurge) && (nowMs - lastHitTriggerMs > 480L)) {
                hitDetected = true
                lastHitTriggerMs = nowMs
            }

            // Detect court floor landing when shuttle reaches lower court zone and slows/bounces
            if (smoothedY > 0.78f && vy > 0.15f && prev.y <= 0.78f) {
                landingSpot = Pair(smoothedX.coerceIn(0.05f, 0.95f), smoothedY.coerceIn(0.15f, 0.95f))
            }

            prevShuttleVelX = vx
            prevShuttleVelY = vy
        } else {
            smoothedX = rawX
            smoothedY = rawY
            prevShuttleVelX = 0f
            prevShuttleVelY = 0f
        }

        val point = ShuttlePoint(
            x = smoothedX,
            y = smoothedY,
            timestampMs = nowMs,
            speedKmh = speedKmh
        )
        lastShuttlePoint = point
        return ShuttleTrackOutput(point, hitDetected, landingSpot)
    }

    private fun mapDisplayToSensor(
        nx: Float,
        ny: Float,
        rotationDegrees: Int,
        mirrorX: Boolean
    ): Pair<Float, Float> {
        val x = if (mirrorX) 1f - nx else nx
        val y = ny
        return when (rotationDegrees) {
            90 -> Pair(y, 1f - x)
            180 -> Pair(1f - x, 1f - y)
            270 -> Pair(1f - y, x)
            else -> Pair(x, y)
        }
    }

    private fun analyzePoseAndStroke(
        pose: Pose,
        frameW: Float,
        frameH: Float,
        mirrorX: Boolean,
        nowMs: Long
    ): Pair<PoseMetrics?, StrokeType?> {
        val allLandmarks = pose.allPoseLandmarks
        if (allLandmarks.isEmpty()) {
            bodyBox = null
            return Pair(null, null)
        }

        val map = HashMap<Int, NormalizedPoint>(allLandmarks.size)
        var minX = 1f
        var minY = 1f
        var maxX = 0f
        var maxY = 0f

        for (lm in allLandmarks) {
            val rawNx = (lm.position.x / frameW).coerceIn(0f, 1f)
            val nx = if (mirrorX) 1f - rawNx else rawNx
            val ny = (lm.position.y / frameH).coerceIn(0f, 1f)
            map[lm.landmarkType] = NormalizedPoint(nx, ny, lm.inFrameLikelihood)
            if (lm.inFrameLikelihood > 0.45f) {
                minX = min(minX, nx)
                minY = min(minY, ny)
                maxX = max(maxX, nx)
                maxY = max(maxY, ny)
            }
        }

        if (minX < maxX && minY < maxY) {
            // Shrink torso box slightly so shuttle near racket hand is still tracked!
            val padX = (maxX - minX) * 0.15f
            val padY = (maxY - minY) * 0.12f
            bodyBox = floatArrayOf(minX + padX, minY + padY, maxX - padX, maxY - padY)
        }

        val rightHanded = isRightHandedProvider()
        val shoulder = map[if (rightHanded) PoseLandmark.RIGHT_SHOULDER else PoseLandmark.LEFT_SHOULDER]
        val elbow = map[if (rightHanded) PoseLandmark.RIGHT_ELBOW else PoseLandmark.LEFT_ELBOW]
        val wrist = map[if (rightHanded) PoseLandmark.RIGHT_WRIST else PoseLandmark.LEFT_WRIST]
        val hip = map[if (rightHanded) PoseLandmark.RIGHT_HIP else PoseLandmark.LEFT_HIP]
        val knee = map[if (rightHanded) PoseLandmark.RIGHT_KNEE else PoseLandmark.LEFT_KNEE]
        val ankle = map[if (rightHanded) PoseLandmark.RIGHT_ANKLE else PoseLandmark.LEFT_ANKLE]
        val nose = map[PoseLandmark.NOSE]

        if (shoulder == null || elbow == null || wrist == null || hip == null) {
            return Pair(null, null)
        }

        val elbowAngle = computeAngleDeg(shoulder, elbow, wrist)
        val shoulderAngle = computeAngleDeg(hip, shoulder, elbow)
        val kneeAngle = if (knee != null && ankle != null) {
            computeAngleDeg(hip, knee, ankle)
        } else {
            160
        }

        // Wrist swing velocity (normalized units / second)
        var wristVel = 0f
        var wristVelY = 0f
        prevWristPoint?.let { prevW ->
            val dt = ((nowMs - prevWristTimeMs).coerceAtLeast(10L)) / 1000f
            if (dt < 0.35f) {
                val dx = wrist.x - prevW.x
                val dy = wrist.y - prevW.y
                wristVel = hypot(dx, dy) / dt
                wristVelY = dy / dt // Positive = downward snap, negative = upward lift
            }
        }
        prevWristPoint = wrist
        prevWristTimeMs = nowMs

        val headY = nose?.y ?: (shoulder.y - 0.10f)
        val isOverhead = wrist.y < headY + 0.04f || elbow.y < shoulder.y

        // Stroke classification with 650ms debounce
        var detectedStroke: StrokeType? = null
        if (nowMs - lastStrokeTriggerMs > 650L && wrist.likelihood > 0.5f) {
            detectedStroke = when {
                // Overhead fast downward snap + strong arm extension -> SMASH
                isOverhead && wristVel > 1.85f && wristVelY > 0.55f && elbowAngle >= 135 -> {
                    StrokeType.SMASH
                }
                // Overhead high swing with upward/high finish -> CLEAR
                isOverhead && wristVel > 1.35f && wristVelY <= 0.55f && shoulderAngle >= 115 -> {
                    StrokeType.CLEAR
                }
                // Overhead controlled moderate swing -> DROP SHOT
                isOverhead && wristVel in 0.75f..1.35f && shoulderAngle >= 105 -> {
                    StrokeType.DROP
                }
                // Fast flat horizontal swing at chest/shoulder height -> DRIVE
                !isOverhead && wristVel > 1.55f && abs(wrist.y - shoulder.y) < 0.22f -> {
                    StrokeType.DRIVE
                }
                // Deep lunge (knee bent < 132°) with extended racket forward -> NET SHOT
                !isOverhead && kneeAngle < 132 && elbowAngle > 138 && wristVel > 0.65f -> {
                    StrokeType.NET
                }
                else -> null
            }

            if (detectedStroke != null) {
                lastStrokeTriggerMs = nowMs
            }
        }

        // Calculate technical posture score & live Vietnamese coaching cue
        val (score, tip) = evaluatePostureCoach(
            elbowAngle = elbowAngle,
            shoulderAngle = shoulderAngle,
            kneeAngle = kneeAngle,
            isOverhead = isOverhead,
            stroke = detectedStroke
        )

        val metrics = PoseMetrics(
            elbowAngleDeg = elbowAngle,
            shoulderAngleDeg = shoulderAngle,
            kneeAngleDeg = kneeAngle,
            wristVelocity = wristVel,
            postureScore = score,
            coachTip = tip,
            contactHeightRatio = if (headY > 0.01f) wrist.y / headY else 1f,
            landmarks = map
        )

        return Pair(metrics, detectedStroke)
    }

    private fun evaluatePostureCoach(
        elbowAngle: Int,
        shoulderAngle: Int,
        kneeAngle: Int,
        isOverhead: Boolean,
        stroke: StrokeType?
    ): Pair<Int, String> {
        var score = 78
        val tip: String

        if (stroke == StrokeType.SMASH || isOverhead) {
            if (elbowAngle >= 150 && shoulderAngle >= 135) {
                score += 16
                tip = "Điểm tiếp xúc cầu cao, tay vươn thẳng rất tốt!"
            } else if (elbowAngle < 120) {
                score -= 10
                tip = "Mở rộng góc khuỷu tay thêm khi vung vợt trên cao"
            } else {
                score += 8
                tip = "Giữ vai mở và xoay hông tạo lực đập cầu"
            }
        } else if (kneeAngle in 105..145) {
            score += 14
            tip = "Trọng tâm bộ chân vững vàng, sẵn sàng bứt tốc!"
        } else if (kneeAngle > 168) {
            score -= 8
            tip = "Hạ thấp đầu gối nhẹ để vào thế thủ linh hoạt hơn"
        } else {
            score += 6
            tip = "Giữ vợt trước ngực để phản tạt & bắt lưới nhanh"
        }

        return Pair(score.coerceIn(45, 99), tip)
    }

    private fun computeAngleDeg(a: NormalizedPoint, b: NormalizedPoint, c: NormalizedPoint): Int {
        val abx = a.x - b.x
        val aby = a.y - b.y
        val cbx = c.x - b.x
        val cby = c.y - b.y
        val magAB = sqrt(abx * abx + aby * aby)
        val magCB = sqrt(cbx * cbx + cby * cby)
        if (magAB < 1e-4f || magCB < 1e-4f) return 180
        val cosTheta = ((abx * cbx + aby * cby) / (magAB * magCB)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cosTheta.toDouble())).roundToInt()
    }

    fun close() {
        poseDetector.close()
    }
}
