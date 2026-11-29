package com.badmintonvision.ai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.badmintonvision.ai.ui.screens.CameraHudScreen
import com.badmintonvision.ai.ui.screens.SessionReportScreen
import com.badmintonvision.ai.ui.theme.BadmintonVisionTheme
import com.badmintonvision.ai.ui.theme.CardSolid
import com.badmintonvision.ai.ui.theme.CourtEmerald
import com.badmintonvision.ai.ui.theme.CyberCyan
import com.badmintonvision.ai.ui.theme.StadiumDark
import com.badmintonvision.ai.viewmodel.BadmintonViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BadmintonVisionTheme {
                BadmintonVisionApp()
            }
        }
    }
}

@Composable
private fun BadmintonVisionApp() {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPermission = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.RECORD_AUDIO
                )
            )
        }
    }

    if (!hasCameraPermission) {
        PermissionWelcomeScreen(
            onGrantClick = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.CAMERA,
                        Manifest.permission.RECORD_AUDIO
                    )
                )
            }
        )
    } else {
        val badmintonViewModel: BadmintonViewModel = viewModel()
        var showingReport by rememberSaveable { mutableStateOf(false) }

        if (showingReport) {
            SessionReportScreen(
                viewModel = badmintonViewModel,
                onBackToCamera = { showingReport = false }
            )
        } else {
            CameraHudScreen(
                viewModel = badmintonViewModel,
                onOpenReport = { showingReport = true }
            )
        }
    }
}

@Composable
private fun PermissionWelcomeScreen(onGrantClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StadiumDark)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CardSolid)
                .border(1.5.dp, CourtEmerald.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Videocam,
                contentDescription = null,
                tint = CourtEmerald,
                modifier = Modifier.size(56.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "BadmintonVision AI",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Ứng dụng cần quyền truy cập Camera và Micro để:\n• Phân tích khung xương tư thế & góc vung vợt trực tiếp\n• Theo dõi quỹ đạo, tốc độ cầu (km/h) & đếm chạm cầu\n• Quay video trận đấu kèm bảng điểm & thống kê sân cầu",
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(containerColor = CourtEmerald),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text(
                    text = "CẤP QUYỀN CAMERA & BẮT ĐẦU",
                    color = Color(0xFF00210E),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Mọi xử lý AI đều chạy trực tiếp trên điện thoại, không cần mạng Internet.",
                color = CyberCyan,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}
