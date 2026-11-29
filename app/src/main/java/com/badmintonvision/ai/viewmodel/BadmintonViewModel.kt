package com.badmintonvision.ai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.badmintonvision.ai.analyzer.FrameAnalysisResult
import com.badmintonvision.ai.model.CourtLandingSpot
import com.badmintonvision.ai.model.LiveTelemetryState
import com.badmintonvision.ai.model.MatchSessionSummary
import com.badmintonvision.ai.model.NormalizedPoint
import com.badmintonvision.ai.model.PoseMetrics
import com.badmintonvision.ai.model.RecordedVideoItem
import com.badmintonvision.ai.model.ShuttlePoint
import com.badmintonvision.ai.model.StrokeType
import com.google.mlkit.vision.pose.PoseLandmark
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class BadmintonViewModel : ViewModel() {

    private val _state = MutableStateFlow(LiveTelemetryState())
    val state: StateFlow<LiveTelemetryState> = _state.asStateFlow()

    private var speedSum = 0f
    private var speedCount = 0
    private var postureSum = 0
    private var postureCount = 0

    private var rallyStartMs = 0L
    private var lastHitMs = 0L
    private var sessionStartMs = System.currentTimeMillis()

    private var demoJob: Job? = null
    private var recordingTimerJob: Job? = null

    init {
        // Monitor rally inactivity timeout (end rally if no hit for 3.8 seconds)
        viewModelScope.launch {
            while (isActive) {
                delay(400L)
                val now = System.currentTimeMillis()
                val cur = _state.value
                if (cur.isRallyActive && lastHitMs > 0L && (now - lastHitMs) > 3800L) {
                    _state.update { s ->
                        s.copy(
                            isRallyActive = false,
                            totalRallies = s.totalRallies + 1,
                            longestRally = max(s.longestRally, s.rallyShots)
                        )
                    }
                } else if (cur.isRallyActive && rallyStartMs > 0L) {
                    val dur = (now - rallyStartMs) / 1000f
                    _state.update { it.copy(rallyDurationSec = dur) }
                }
            }
        }
    }

    fun onFrameAnalyzed(result: FrameAnalysisResult) {
        if (_state.value.isDemoSimulation) return // Demo loop drives telemetry while enabled

        val now = System.currentTimeMillis()
        _state.update { prev ->
            // 1. Update Shuttle Trail & Speed
            val freshTrail = prev.shuttleTrail.filter { now - it.timestampMs <= 950L }.toMutableList()
            var curSpeed = prev.currentSpeedKmh * 0.92f // gentle decay between detections
            var maxSpeed = prev.maxSpeedKmh
            var avgSpeed = prev.avgSpeedKmh

            result.shuttlePoint?.let { pt ->
                freshTrail.add(pt)
                while (freshTrail.size > 20) freshTrail.removeAt(0)
                if (pt.speedKmh > 15f) {
                    curSpeed = pt.speedKmh
                    maxSpeed = max(maxSpeed, pt.speedKmh)
                    speedSum += pt.speedKmh
                    speedCount += 1
                    avgSpeed = speedSum / speedCount
                }
            }

            // 2. Update Stroke & Rally Counter
            var stroke = prev.lastDetectedStroke
            var lastStrokeSpeed = prev.lastStrokeSpeedKmh
            var lastStrokeTs = prev.lastStrokeTimestampMs
            val updatedStrokeMap = prev.strokeCounts.toMutableMap()

            var rallyShots = prev.rallyShots
            var rallyActive = prev.isRallyActive
            var totalShots = prev.totalShots
            var longest = prev.longestRally

            if (result.detectedStroke != null && result.detectedStroke != StrokeType.READY) {
                stroke = result.detectedStroke
                val estimatedStrokeSpeed = if (curSpeed > 35f) {
                    curSpeed
                } else {
                    estimateSpeedFromPose(result.detectedStroke, result.poseMetrics?.wristVelocity ?: 1.5f)
                }
                curSpeed = estimatedStrokeSpeed
                maxSpeed = max(maxSpeed, estimatedStrokeSpeed)
                speedSum += estimatedStrokeSpeed
                speedCount += 1
                avgSpeed = speedSum / speedCount

                lastStrokeSpeed = estimatedStrokeSpeed
                lastStrokeTs = now
                updatedStrokeMap[stroke] = (updatedStrokeMap[stroke] ?: 0) + 1
            }

            if (result.hitDetected) {
                if (!rallyActive) {
                    rallyActive = true
                    rallyShots = 1
                    rallyStartMs = now
                } else {
                    rallyShots += 1
                }
                totalShots += 1
                longest = max(longest, rallyShots)
                lastHitMs = now
            }

            // 3. Update Landing Spots
            val updatedLandings = if (result.landingNormalized != null) {
                val (lx, ly) = result.landingNormalized
                val spot = CourtLandingSpot(
                    courtX = lx,
                    courtY = ly,
                    strokeType = if (stroke == StrokeType.READY) StrokeType.DRIVE else stroke,
                    speedKmh = curSpeed.coerceAtLeast(45f),
                    isInBounds = lx in 0.08f..0.92f && ly in 0.06f..0.94f,
                    timestampMs = now
                )
                (prev.landingSpots + spot).takeLast(40)
            } else {
                prev.landingSpots
            }

            // 4. Accumulate Posture Score
            result.poseMetrics?.let { pm ->
                postureSum += pm.postureScore
                postureCount += 1
            }

            prev.copy(
                currentSpeedKmh = if (curSpeed < 3f) 0f else curSpeed,
                maxSpeedKmh = maxSpeed,
                avgSpeedKmh = avgSpeed,
                shuttleTrail = freshTrail,
                rallyShots = rallyShots,
                isRallyActive = rallyActive,
                longestRally = longest,
                totalShots = totalShots,
                lastDetectedStroke = stroke,
                lastStrokeSpeedKmh = lastStrokeSpeed,
                lastStrokeTimestampMs = lastStrokeTs,
                strokeCounts = updatedStrokeMap,
                poseMetrics = result.poseMetrics ?: prev.poseMetrics,
                landingSpots = updatedLandings,
                fps = result.fps
            )
        }
    }

    private fun estimateSpeedFromPose(stroke: StrokeType, wristVel: Float): Float {
        val factor = wristVel.coerceIn(0.8f, 4.2f)
        return when (stroke) {
            StrokeType.SMASH -> (155f + factor * 42f).coerceAtMost(335f)
            StrokeType.DRIVE -> (115f + factor * 30f).coerceAtMost(230f)
            StrokeType.CLEAR -> (95f + factor * 24f).coerceAtMost(185f)
            StrokeType.DROP -> (52f + factor * 16f).coerceAtMost(115f)
            StrokeType.NET -> (35f + factor * 12f).coerceAtMost(85f)
            StrokeType.READY -> 0f
        }
    }

    // --- BWF 21-Point Scoreboard Actions ---
    fun addPointPlayerA() {
        _state.update { s ->
            val nextA = s.scorePlayerA + 1
            val wonSet = isBwfSetWon(nextA, s.scorePlayerB)
            val finishedRallyRallies = if (s.isRallyActive) s.totalRallies + 1 else s.totalRallies
            if (wonSet) {
                s.copy(
                    scorePlayerA = 0,
                    scorePlayerB = 0,
                    setsPlayerA = s.setsPlayerA + 1,
                    servingPlayer = 1,
                    isRallyActive = false,
                    totalRallies = finishedRallyRallies
                )
            } else {
                s.copy(
                    scorePlayerA = nextA,
                    servingPlayer = 1,
                    isRallyActive = false,
                    totalRallies = finishedRallyRallies
                )
            }
        }
    }

    fun addPointPlayerB() {
        _state.update { s ->
            val nextB = s.scorePlayerB + 1
            val wonSet = isBwfSetWon(nextB, s.scorePlayerA)
            val finishedRallyRallies = if (s.isRallyActive) s.totalRallies + 1 else s.totalRallies
            if (wonSet) {
                s.copy(
                    scorePlayerA = 0,
                    scorePlayerB = 0,
                    setsPlayerB = s.setsPlayerB + 1,
                    servingPlayer = 2,
                    isRallyActive = false,
                    totalRallies = finishedRallyRallies
                )
            } else {
                s.copy(
                    scorePlayerB = nextB,
                    servingPlayer = 2,
                    isRallyActive = false,
                    totalRallies = finishedRallyRallies
                )
            }
        }
    }

    fun decrementScoreA() {
        _state.update { it.copy(scorePlayerA = (it.scorePlayerA - 1).coerceAtLeast(0)) }
    }

    fun decrementScoreB() {
        _state.update { it.copy(scorePlayerB = (it.scorePlayerB - 1).coerceAtLeast(0)) }
    }

    private fun isBwfSetWon(scoreWinner: Int, scoreOther: Int): Boolean {
        if (scoreWinner >= 30) return true
        return scoreWinner >= 21 && (scoreWinner - scoreOther) >= 2
    }

    fun addManualLandingSpot(courtX: Float, courtY: Float) {
        _state.update { s ->
            val stroke = if (s.lastDetectedStroke == StrokeType.READY) StrokeType.SMASH else s.lastDetectedStroke
            val spot = CourtLandingSpot(
                courtX = courtX.coerceIn(0.02f, 0.98f),
                courtY = courtY.coerceIn(0.02f, 0.98f),
                strokeType = stroke,
                speedKmh = s.currentSpeedKmh.coerceAtLeast(s.lastStrokeSpeedKmh).coerceAtLeast(85f),
                isInBounds = courtX in 0.08f..0.92f && courtY in 0.06f..0.94f
            )
            s.copy(landingSpots = (s.landingSpots + spot).takeLast(50))
        }
    }

    // --- HUD & Settings Controls ---
    fun togglePoseSkeleton() = _state.update { it.copy(showPoseSkeleton = !it.showPoseSkeleton) }
    fun toggleShuttleTrail() = _state.update { it.copy(showShuttleTrail = !it.showShuttleTrail) }
    fun toggleMiniCourt() = _state.update { it.copy(showMiniCourt = !it.showMiniCourt) }
    fun toggleCalibrationGrid() = _state.update { it.copy(showCourtCalibrationGrid = !it.showCourtCalibrationGrid) }
    fun toggleCameraLens() = _state.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    fun toggleHandedness() = _state.update { it.copy(isRightHanded = !it.isRightHanded) }

    fun updateCourtSpanMeters(meters: Float) {
        _state.update { it.copy(courtSpanMeters = meters.coerceIn(4.5f, 16.0f)) }
    }

    fun updatePlayerNames(nameA: String, nameB: String) {
        _state.update {
            it.copy(
                playerAName = nameA.ifBlank { "Người chơi A" },
                playerBName = nameB.ifBlank { "Người chơi B" }
            )
        }
    }

    // --- Video Recording State ---
    fun setRecordingState(recording: Boolean) {
        recordingTimerJob?.cancel()
        if (recording) {
            _state.update { it.copy(isRecordingVideo = true, recordingSeconds = 0) }
            recordingTimerJob = viewModelScope.launch {
                while (isActive) {
                    delay(1000L)
                    _state.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
                }
            }
        } else {
            _state.update { it.copy(isRecordingVideo = false) }
        }
    }

    fun onVideoSaved(title: String, uriString: String, durationSec: Int) {
        val item = RecordedVideoItem(
            title = title,
            uriString = uriString,
            durationSec = durationSec.coerceAtLeast(1),
            maxSpeedKmh = _state.value.maxSpeedKmh
        )
        _state.update { it.copy(recordedVideos = listOf(item) + it.recordedVideos) }
    }

    // --- Save / Snapshot Current Session & Reset ---
    fun buildCurrentSummary(): MatchSessionSummary {
        val s = _state.value
        val avgPosture = if (postureCount > 0) {
            (postureSum.toFloat() / postureCount).roundToInt()
        } else {
            s.poseMetrics?.postureScore ?: 85
        }
        val durationSec = ((System.currentTimeMillis() - sessionStartMs) / 1000L).toInt().coerceAtLeast(1)
        return MatchSessionSummary(
            playerAName = s.playerAName,
            playerBName = s.playerBName,
            scoreA = s.scorePlayerA,
            scoreB = s.scorePlayerB,
            setsA = s.setsPlayerA,
            setsB = s.setsPlayerB,
            maxSpeedKmh = s.maxSpeedKmh,
            avgSpeedKmh = s.avgSpeedKmh,
            totalShots = s.totalShots,
            totalRallies = max(s.totalRallies, if (s.totalShots > 0) 1 else 0),
            longestRally = s.longestRally,
            avgPostureScore = avgPosture,
            strokeCounts = s.strokeCounts,
            landingSpots = s.landingSpots,
            durationSec = durationSec,
            recordedVideos = s.recordedVideos
        )
    }

    fun saveAndResetMatch() {
        val summary = buildCurrentSummary()
        speedSum = 0f
        speedCount = 0
        postureSum = 0
        postureCount = 0
        rallyStartMs = 0L
        lastHitMs = 0L
        sessionStartMs = System.currentTimeMillis()

        _state.update { prev ->
            LiveTelemetryState(
                playerAName = prev.playerAName,
                playerBName = prev.playerBName,
                showPoseSkeleton = prev.showPoseSkeleton,
                showShuttleTrail = prev.showShuttleTrail,
                showMiniCourt = prev.showMiniCourt,
                isRightHanded = prev.isRightHanded,
                useFrontCamera = prev.useFrontCamera,
                courtSpanMeters = prev.courtSpanMeters,
                recordedVideos = prev.recordedVideos,
                savedSessions = listOf(summary) + prev.savedSessions
            )
        }
    }

    // --- Interactive AI Demo Simulation Mode (for testing away from court) ---
    fun toggleDemoSimulation() {
        val enable = !_state.value.isDemoSimulation
        demoJob?.cancel()
        if (!enable) {
            _state.update { it.copy(isDemoSimulation = false, shuttleTrail = emptyList()) }
            return
        }

        _state.update { it.copy(isDemoSimulation = true, isRallyActive = true, rallyShots = 1) }
        rallyStartMs = System.currentTimeMillis()

        demoJob = viewModelScope.launch {
            var tick = 0
            val strokes = listOf(
                StrokeType.SMASH,
                StrokeType.DRIVE,
                StrokeType.CLEAR,
                StrokeType.DROP,
                StrokeType.NET
            )
            var currentStroke = StrokeType.SMASH
            var targetSpeed = 264f

            while (isActive) {
                delay(45L)
                tick++
                val now = System.currentTimeMillis()
                val phase = (tick % 36) / 36f // One shuttle flight every ~1.6s
                val goingRight = (tick / 36) % 2 == 0

                val sx = if (goingRight) 0.18f + phase * 0.64f else 0.82f - phase * 0.64f
                val arcHeight = if (currentStroke == StrokeType.SMASH) 0.12f else 0.32f
                val sy = 0.56f - sin(phase * PI.toFloat()) * arcHeight + (if (currentStroke == StrokeType.SMASH) phase * 0.18f else 0f)

                val instantSpeed = (targetSpeed * (1.08f - phase * 0.42f)).coerceIn(38f, 340f)
                val pt = ShuttlePoint(sx, sy.coerceIn(0.12f, 0.88f), now, instantSpeed)

                val swingWave = sin(phase * 2f * PI.toFloat())
                val demoPose = buildDemoSkeleton(swingWave)

                val newHit = (tick % 36 == 1)
                if (newHit) {
                    currentStroke = strokes[(tick / 36) % strokes.size]
                    targetSpeed = when (currentStroke) {
                        StrokeType.SMASH -> Random.nextInt(235, 312).toFloat()
                        StrokeType.DRIVE -> Random.nextInt(155, 210).toFloat()
                        StrokeType.CLEAR -> Random.nextInt(130, 175).toFloat()
                        StrokeType.DROP -> Random.nextInt(72, 105).toFloat()
                        StrokeType.NET -> Random.nextInt(48, 78).toFloat()
                        StrokeType.READY -> 60f
                    }
                    lastHitMs = now
                }

                _state.update { prev ->
                    val trail = (prev.shuttleTrail.filter { now - it.timestampMs <= 850L } + pt).takeLast(18)
                    val updatedCounts = prev.strokeCounts.toMutableMap()
                    var shots = prev.rallyShots
                    var total = prev.totalShots
                    var landings = prev.landingSpots

                    if (newHit) {
                        updatedCounts[currentStroke] = (updatedCounts[currentStroke] ?: 0) + 1
                        shots += 1
                        total += 1
                        speedSum += targetSpeed
                        speedCount += 1
                        postureSum += demoPose.postureScore
                        postureCount += 1

                        val spot = CourtLandingSpot(
                            courtX = Random.nextDouble(0.12, 0.88).toFloat(),
                            courtY = if (goingRight) Random.nextDouble(0.10, 0.46).toFloat() else Random.nextDouble(0.54, 0.90).toFloat(),
                            strokeType = currentStroke,
                            speedKmh = targetSpeed,
                            isInBounds = Random.nextFloat() > 0.12f,
                            timestampMs = now
                        )
                        landings = (landings + spot).takeLast(40)
                    }

                    val newMax = max(prev.maxSpeedKmh, instantSpeed)
                    val newAvg = if (speedCount > 0) speedSum / speedCount else instantSpeed

                    prev.copy(
                        currentSpeedKmh = instantSpeed,
                        maxSpeedKmh = newMax,
                        avgSpeedKmh = newAvg,
                        shuttleTrail = trail,
                        rallyShots = shots,
                        isRallyActive = true,
                        rallyDurationSec = (now - rallyStartMs) / 1000f,
                        longestRally = max(prev.longestRally, shots),
                        totalShots = total,
                        lastDetectedStroke = currentStroke,
                        lastStrokeSpeedKmh = targetSpeed,
                        lastStrokeTimestampMs = if (newHit) now else prev.lastStrokeTimestampMs,
                        strokeCounts = updatedCounts,
                        poseMetrics = demoPose,
                        landingSpots = landings,
                        fps = 30
                    )
                }
            }
        }
    }

    private fun buildDemoSkeleton(swing: Float): PoseMetrics {
        val cx = 0.34f + swing * 0.03f
        val cy = 0.56f
        val armLift = abs(swing)
        val landmarks = mapOf(
            PoseLandmark.NOSE to NormalizedPoint(cx, cy - 0.22f),
            PoseLandmark.LEFT_SHOULDER to NormalizedPoint(cx - 0.06f, cy - 0.14f),
            PoseLandmark.RIGHT_SHOULDER to NormalizedPoint(cx + 0.06f, cy - 0.14f),
            PoseLandmark.LEFT_ELBOW to NormalizedPoint(cx - 0.10f, cy - 0.06f),
            PoseLandmark.RIGHT_ELBOW to NormalizedPoint(cx + 0.11f, cy - 0.16f - armLift * 0.08f),
            PoseLandmark.LEFT_WRIST to NormalizedPoint(cx - 0.12f, cy - 0.02f),
            PoseLandmark.RIGHT_WRIST to NormalizedPoint(cx + 0.15f, cy - 0.24f - armLift * 0.11f),
            PoseLandmark.LEFT_HIP to NormalizedPoint(cx - 0.05f, cy + 0.04f),
            PoseLandmark.RIGHT_HIP to NormalizedPoint(cx + 0.05f, cy + 0.04f),
            PoseLandmark.LEFT_KNEE to NormalizedPoint(cx - 0.07f, cy + 0.17f),
            PoseLandmark.RIGHT_KNEE to NormalizedPoint(cx + 0.08f, cy + 0.16f),
            PoseLandmark.LEFT_ANKLE to NormalizedPoint(cx - 0.08f, cy + 0.30f),
            PoseLandmark.RIGHT_ANKLE to NormalizedPoint(cx + 0.10f, cy + 0.30f)
        )
        val elbowDeg = (138 + armLift * 32).roundToInt()
        val shoulderDeg = (122 + armLift * 36).roundToInt()
        val kneeDeg = (134 + (1f - armLift) * 18).roundToInt()
        return PoseMetrics(
            elbowAngleDeg = elbowDeg,
            shoulderAngleDeg = shoulderDeg,
            kneeAngleDeg = kneeDeg,
            wristVelocity = 2.4f,
            postureScore = 91,
            coachTip = "Mô phỏng AI: Điểm tiếp xúc cầu cao & góc khuỷu tay chuẩn!",
            contactHeightRatio = 0.82f,
            landmarks = landmarks
        )
    }
}
