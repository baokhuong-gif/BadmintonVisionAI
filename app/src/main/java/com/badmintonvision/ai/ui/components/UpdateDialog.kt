package com.badmintonvision.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.badmintonvision.ai.BuildConfig
import com.badmintonvision.ai.ui.theme.CardSolid
import com.badmintonvision.ai.ui.theme.TextMuted
import com.badmintonvision.ai.updater.AppUpdateManager
import com.badmintonvision.ai.updater.ReleaseUpdateInfo
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun OtaUpdateDialog(
    initialReleaseInfo: ReleaseUpdateInfo?,
    onReleaseDetected: (ReleaseUpdateInfo?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val updateManager = remember { AppUpdateManager(context) }
    val scope = rememberCoroutineScope()

    var repoSlug by remember { mutableStateOf(updateManager.getConfiguredRepo()) }
    var isChecking by remember { mutableStateOf(false) }
    var releaseInfo by remember { mutableStateOf(initialReleaseInfo) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var isDownloading by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableIntStateOf(0) }
    var downloadedMb by remember { mutableLongStateOf(0L) }
    var totalMb by remember { mutableLongStateOf(0L) }
    var pendingApkFile by remember { mutableStateOf<File?>(null) }

    // Auto-check on open if repo is already configured and we don't have release info yet
    LaunchedEffect(Unit) {
        if (releaseInfo == null && repoSlug.contains("/")) {
            isChecking = true
            statusMessage = "Đang kiểm tra phiên bản mới trên GitHub..."
            updateManager.checkLatestRelease(repoSlug)
                .onSuccess { info ->
                    releaseInfo = info
                    onReleaseDetected(if (info.isNewer) info else null)
                    statusMessage = if (info.isNewer) {
                        "Phát hiện bản cập nhật mới ${info.versionTag}!"
                    } else {
                        "Bạn đang dùng phiên bản mới nhất (v${BuildConfig.VERSION_NAME})."
                    }
                }
                .onFailure { err ->
                    statusMessage = err.message ?: "Không thể kiểm tra bản cập nhật."
                }
            isChecking = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        containerColor = CardSolid,
        title = {
            Column {
                Text(
                    text = "Cập nhật ứng dụng (OTA)",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Phiên bản hiện tại: v${BuildConfig.VERSION_NAME}",
                    color = TextMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = repoSlug,
                    onValueChange = { repoSlug = it },
                    enabled = !isDownloading && !isChecking,
                    singleLine = true,
                    label = { Text("Kho GitHub (username/BadmintonVisionAI)", fontSize = 11.sp) },
                    placeholder = { Text("vd: baokhuong/BadmintonVisionAI", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth()
                )

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.5.sp
                    )
                }

                releaseInfo?.let { info ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = info.releaseTitle,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (info.apkSizeBytes > 0) {
                                Text(
                                    text = "${info.apkSizeBytes / (1024 * 1024)} MB",
                                    color = TextMuted,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        Text(
                            text = info.changelog,
                            color = TextMuted,
                            fontSize = 12.sp,
                            maxLines = 5
                        )
                    }
                }

                if (isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Đang tải gói cập nhật...",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                            Text(
                                text = if (downloadPercent >= 0) {
                                    "$downloadPercent% ($downloadedMb/$totalMb MB)"
                                } else {
                                    "$downloadedMb MB"
                                },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(
                                        fraction = (downloadPercent.coerceIn(2, 100)) / 100f
                                    )
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }

                if (pendingApkFile != null && !updateManager.canInstallUnknownApps()) {
                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = { updateManager.openInstallPermissionSettings() },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("1. Cho phép quyền Cài đặt bản cập nhật", color = Color.Black, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { pendingApkFile?.let { updateManager.launchApkInstaller(it) } },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("2. Tiến hành cài đặt bản mới", color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            val info = releaseInfo
            if (info != null && !isDownloading) {
                Button(
                    onClick = {
                        isDownloading = true
                        statusMessage = null
                        scope.launch {
                            updateManager.downloadApk(info.apkDownloadUrl) { dl, total, pct ->
                                downloadedMb = dl / (1024 * 1024)
                                totalMb = (total / (1024 * 1024)).coerceAtLeast(1L)
                                downloadPercent = pct
                            }.onSuccess { apkFile ->
                                isDownloading = false
                                pendingApkFile = apkFile
                                if (updateManager.canInstallUnknownApps()) {
                                    updateManager.launchApkInstaller(apkFile)
                                } else {
                                    statusMessage = "Đã tải xong! Hãy cấp quyền cài đặt bên dưới để hoàn tất nâng cấp."
                                }
                            }.onFailure { err ->
                                isDownloading = false
                                statusMessage = err.message ?: "Lỗi khi tải file APK."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White)
                ) {
                    Text(
                        text = if (info.isNewer) "Tải & Cập nhật (${info.versionTag})" else "Tải cài lại (${info.versionTag})",
                        color = Color.Black,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (!isDownloading) {
                TextButton(
                    enabled = !isChecking,
                    onClick = {
                        updateManager.saveConfiguredRepo(repoSlug)
                        isChecking = true
                        statusMessage = "Đang kiểm tra trên GitHub..."
                        scope.launch {
                            updateManager.checkLatestRelease(repoSlug)
                                .onSuccess { res ->
                                    releaseInfo = res
                                    onReleaseDetected(if (res.isNewer) res else null)
                                    statusMessage = if (res.isNewer) {
                                        "Đã tìm thấy bản cập nhật mới ${res.versionTag}!"
                                    } else {
                                        "Ứng dụng đang ở bản mới nhất (${res.versionTag})."
                                    }
                                }
                                .onFailure { err ->
                                    releaseInfo = null
                                    statusMessage = err.message ?: "Không thể kiểm tra."
                                }
                            isChecking = false
                        }
                    }
                ) {
                    Text(
                        text = if (isChecking) "Đang kiểm tra..." else "Kiểm tra ngay",
                        color = Color.White
                    )
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", color = TextMuted)
                }
            }
        }
    )
}
