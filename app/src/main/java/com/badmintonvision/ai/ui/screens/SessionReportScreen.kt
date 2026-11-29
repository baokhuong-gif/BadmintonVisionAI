package com.badmintonvision.ai.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.badmintonvision.ai.model.MatchSessionSummary
import com.badmintonvision.ai.model.RecordedVideoItem
import com.badmintonvision.ai.model.StrokeType
import com.badmintonvision.ai.ui.components.BadmintonCourtMap
import com.badmintonvision.ai.ui.theme.CardSolid
import com.badmintonvision.ai.ui.theme.HairlineBorder
import com.badmintonvision.ai.ui.theme.StadiumDark
import com.badmintonvision.ai.ui.theme.TextMuted
import com.badmintonvision.ai.viewmodel.BadmintonViewModel
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun SessionReportScreen(
    viewModel: BadmintonViewModel,
    onBackToCamera: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val summary = remember(state) { viewModel.buildCurrentSummary() }
    val context = LocalContext.current
    var showEditNamesDialog by remember { mutableStateOf(false) }

    SessionReportContent(
        summary = summary,
        savedSessions = state.savedSessions,
        onBackToCamera = onBackToCamera,
        onEditNames = { showEditNamesDialog = true },
        onTapCourt = viewModel::addManualLandingSpot,
        onPlayVideo = { vid ->
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(vid.uriString), "video/mp4")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, "Video lưu tại Movies/BadmintonVision", Toast.LENGTH_SHORT).show()
            }
        }
    )

    if (showEditNamesDialog) {
        var nameA by remember { mutableStateOf(state.playerAName) }
        var nameB by remember { mutableStateOf(state.playerBName) }
        AlertDialog(
            onDismissRequest = { showEditNamesDialog = false },
            title = { Text("Tên người chơi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameA,
                        onValueChange = { nameA = it },
                        label = { Text("VĐV A") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = nameB,
                        onValueChange = { nameB = it },
                        label = { Text("VĐV B") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updatePlayerNames(nameA, nameB)
                    showEditNamesDialog = false
                }) {
                    Text("Lưu", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNamesDialog = false }) {
                    Text("Hủy", color = TextMuted)
                }
            }
        )
    }
}

@Composable
fun SessionReportContent(
    summary: MatchSessionSummary,
    savedSessions: List<MatchSessionSummary> = emptyList(),
    onBackToCamera: () -> Unit = {},
    onEditNames: () -> Unit = {},
    onTapCourt: (Float, Float) -> Unit = { _, _ -> },
    onPlayVideo: (RecordedVideoItem) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StadiumDark)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Minimal Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackToCamera) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Quay lại",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Thông số phiên tập",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            IconButton(onClick = onEditNames) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Đổi tên",
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Clean Score Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSolid)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .padding(vertical = 14.dp, horizontal = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(summary.playerAName, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Set: ${summary.setsA}", color = TextMuted, fontSize = 11.sp)
            }
            Text(
                text = "${summary.scoreA} : ${summary.scoreB}",
                color = Color.White,
                fontSize = 26.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(summary.playerBName, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Set: ${summary.setsB}", color = TextMuted, fontSize = 11.sp)
            }
        }

        // Key Metrics Grid (Monochrome Tabular)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MinimalStatBox(
                title = "Tốc độ đỉnh",
                value = "${summary.maxSpeedKmh.roundToInt()} km/h",
                sub = "TB ${summary.avgSpeedKmh.roundToInt()} km/h",
                modifier = Modifier.weight(1f)
            )
            MinimalStatBox(
                title = "Chạm cầu",
                value = "${summary.totalShots}",
                sub = "Dài nhất ${summary.longestRally} chạm",
                modifier = Modifier.weight(1f)
            )
            MinimalStatBox(
                title = "Tư thế TB",
                value = "${summary.avgPostureScore}/100",
                sub = "${summary.totalRallies} pha cầu",
                modifier = Modifier.weight(1f)
            )
        }

        // Stroke Breakdown + Court Map Side-by-Side or Clean Stack
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CardSolid)
                .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "PHÂN LOẠI CÚ ĐÁNH",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                val totalClassified = max(1, summary.strokeCounts.values.sum())
                listOf(
                    StrokeType.SMASH,
                    StrokeType.CLEAR,
                    StrokeType.DRIVE,
                    StrokeType.DROP,
                    StrokeType.NET
                ).forEach { type ->
                    val count = summary.strokeCounts[type] ?: 0
                    val ratio = count.toFloat() / totalClassified
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(type.vietnameseName, color = Color.White, fontSize = 12.sp)
                            Text(
                                text = "$count (${(ratio * 100).roundToInt()}%)",
                                color = TextMuted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction = ratio.coerceIn(0.02f, 1f))
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.78f))
                            )
                        }
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "ĐIỂM RƠI",
                    color = TextMuted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                BadmintonCourtMap(
                    landingSpots = summary.landingSpots,
                    onTapCourt = onTapCourt,
                    modifier = Modifier
                        .width(108.dp)
                        .height(176.dp)
                )
            }
        }

        // Recorded Videos (Minimal List)
        if (summary.recordedVideos.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSolid)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "VIDEO ĐÃ LƯU (${summary.recordedVideos.size})",
                    color = TextMuted,
                    fontSize = 11.sp
                )
                summary.recordedVideos.forEach { vid ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .clickable { onPlayVideo(vid) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(vid.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            Text(
                                text = "${vid.durationSec}s · Đỉnh ${vid.maxSpeedKmh.roundToInt()} km/h",
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Phát",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalStatBox(
    title: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CardSolid)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = TextMuted, fontSize = 10.5.sp)
        Text(
            text = value,
            color = Color.White,
            fontSize = 17.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Text(sub, color = TextMuted, fontSize = 10.sp)
    }
}
