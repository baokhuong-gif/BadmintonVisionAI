package com.badmintonvision.ai.model

enum class StrokeType(
    val vietnameseName: String,
    val shortBadge: String,
    val colorHex: Long
) {
    SMASH("Đập cầu", "SMASH", 0xFFF8FAFC),
    CLEAR("Phông cầu", "CLEAR", 0xFFE2E8F0),
    DROP("Bỏ nhỏ", "DROP", 0xFFCBD5E1),
    DRIVE("Phản tạt", "DRIVE", 0xFFE2E8F0),
    NET("Trên lưới", "NET", 0xFFCBD5E1),
    READY("Chuẩn bị", "--", 0xFF94A3B8)
}

data class NormalizedPoint(
    val x: Float,
    val y: Float,
    val likelihood: Float = 1f
)

data class ShuttlePoint(
    val x: Float,
    val y: Float,
    val timestampMs: Long,
    val speedKmh: Float
)

data class CourtLandingSpot(
    val courtX: Float,
    val courtY: Float,
    val strokeType: StrokeType,
    val speedKmh: Float,
    val isInBounds: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PoseMetrics(
    val elbowAngleDeg: Int,
    val shoulderAngleDeg: Int,
    val kneeAngleDeg: Int,
    val wristVelocity: Float,
    val postureScore: Int,
    val coachTip: String,
    val contactHeightRatio: Float,
    val landmarks: Map<Int, NormalizedPoint>
)

data class RecordedVideoItem(
    val title: String,
    val uriString: String,
    val durationSec: Int,
    val maxSpeedKmh: Float,
    val timestampMs: Long = System.currentTimeMillis()
)

data class MatchSessionSummary(
    val id: Long = System.currentTimeMillis(),
    val playerAName: String,
    val playerBName: String,
    val scoreA: Int,
    val scoreB: Int,
    val setsA: Int,
    val setsB: Int,
    val maxSpeedKmh: Float,
    val avgSpeedKmh: Float,
    val totalShots: Int,
    val totalRallies: Int,
    val longestRally: Int,
    val avgPostureScore: Int,
    val strokeCounts: Map<StrokeType, Int>,
    val landingSpots: List<CourtLandingSpot>,
    val durationSec: Int,
    val recordedVideos: List<RecordedVideoItem>
)

data class LiveTelemetryState(
    val currentSpeedKmh: Float = 0f,
    val maxSpeedKmh: Float = 0f,
    val avgSpeedKmh: Float = 0f,
    val shuttleTrail: List<ShuttlePoint> = emptyList(),
    val rallyShots: Int = 0,
    val isRallyActive: Boolean = false,
    val rallyDurationSec: Float = 0f,
    val totalRallies: Int = 0,
    val longestRally: Int = 0,
    val totalShots: Int = 0,

    val lastDetectedStroke: StrokeType = StrokeType.READY,
    val lastStrokeSpeedKmh: Float = 0f,
    val lastStrokeTimestampMs: Long = 0L,
    val strokeCounts: Map<StrokeType, Int> = mapOf(
        StrokeType.SMASH to 0,
        StrokeType.CLEAR to 0,
        StrokeType.DROP to 0,
        StrokeType.DRIVE to 0,
        StrokeType.NET to 0
    ),
    val poseMetrics: PoseMetrics? = null,

    val playerAName: String = "VĐV A",
    val playerBName: String = "VĐV B",
    val scorePlayerA: Int = 0,
    val scorePlayerB: Int = 0,
    val setsPlayerA: Int = 0,
    val setsPlayerB: Int = 0,
    val servingPlayer: Int = 1,

    val landingSpots: List<CourtLandingSpot> = emptyList(),

    val showPoseSkeleton: Boolean = true,
    val showShuttleTrail: Boolean = true,
    val showMiniCourt: Boolean = true,
    val showCourtCalibrationGrid: Boolean = false,
    val isRightHanded: Boolean = true,
    val useFrontCamera: Boolean = false,
    val courtSpanMeters: Float = 9.5f,
    val isDemoSimulation: Boolean = false,
    val isRecordingVideo: Boolean = false,
    val recordingSeconds: Int = 0,
    val fps: Int = 0,

    val recordedVideos: List<RecordedVideoItem> = emptyList(),
    val savedSessions: List<MatchSessionSummary> = emptyList()
)
