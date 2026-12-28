package com.autoflow.assistant.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.autoflow.assistant.ui.PermissionStatus
import com.autoflow.assistant.ui.PermissionUtils

@Composable
fun OnboardingScreen(
    permissions: PermissionStatus,
    accessibilityConnected: Boolean,
    overlayRunning: Boolean,
    onRefresh: () -> Unit,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { onRefresh() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Thiết lập quyền hệ thống",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "AutoFlow Assistant cần 2 quyền bắt buộc để hiển thị bảng điều khiển nổi và đọc/thao tác giao diện theo kịch bản kiểm thử của bạn (không cần root).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        PermissionCard(
            title = "1. Hiển thị trên ứng dụng khác",
            subtitle = "SYSTEM_ALERT_WINDOW — Cho phép hiện nút nổi kéo thả và bảng điều khiển mini trên mọi màn hình.",
            granted = permissions.overlayGranted,
            actionLabel = if (permissions.overlayGranted) "Quản lý Overlay" else "Mở Cài đặt Overlay",
            onAction = { PermissionUtils.openOverlaySettings(context) }
        )

        PermissionCard(
            title = "2. Dịch vụ hỗ trợ tiếp cận",
            subtitle = if (permissions.accessibilityGranted && !accessibilityConnected) {
                "AccessibilityService đã bật trong Cài đặt nhưng chưa kết nối — hãy thử tắt rồi bật lại nếu cần."
            } else {
                "AccessibilityService — Đọc cây giao diện (UI hierarchy) và thực hiện chạm/vuốt qua dispatchGesture()."
            },
            granted = permissions.accessibilityGranted,
            actionLabel = if (permissions.accessibilityGranted) "Mở Cài đặt" else "Bật Accessibility",
            onAction = { PermissionUtils.openAccessibilitySettings(context) }
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionCard(
                title = "3. Thông báo (Android 13+)",
                subtitle = "POST_NOTIFICATIONS — Hiển thị thông báo trạng thái khi ForegroundService đang chạy.",
                granted = permissions.notificationGranted,
                actionLabel = if (permissions.notificationGranted) "Quản lý" else "Cấp quyền",
                onAction = {
                    if (permissions.notificationGranted) {
                        PermissionUtils.openAppNotificationSettings(context)
                    } else {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Kiểm tra lại")
            }

            if (overlayRunning) {
                Button(
                    onClick = onStopOverlay,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tắt nút nổi")
                }
            } else {
                Button(
                    onClick = onStartOverlay,
                    enabled = permissions.requiredGranted,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bật nút nổi")
                }
            }
        }

        if (!permissions.requiredGranted) {
            Text(
                text = "Lưu ý: Vui lòng cấp đủ 2 quyền bắt buộc ở trên để bật bảng điều khiển nổi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val badgeBg = if (granted) Color(0xFFDCFCE7) else Color(0xFFFEF3C7)
    val badgeFg = if (granted) Color(0xFF166534) else Color(0xFF92400E)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(color = badgeBg, shape = MaterialTheme.shapes.small) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (granted) "Đã cấp" else "Chưa cấp",
                            color = badgeFg,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(onClick = onAction) {
                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}
