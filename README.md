# AutoFlow Assistant

Ứng dụng Android (Kotlin, Jetpack Compose, Min SDK 26, Target SDK 34) hỗ trợ tự động hóa thao tác giao diện (UI Automation) hợp lệ phục vụ kiểm thử và tự động hóa quy trình trên điện thoại, **không yêu cầu root**.

## Kiến trúc thư mục

```text
app/src/main/java/com/autoflow/assistant/
├── AutoFlowApp.kt                       # Khởi tạo repository và WorkflowEngine
├── data/
│   ├── model/
│   │   ├── WorkflowModels.kt            # Model kịch bản JSON, EngineState, LogEntry
│   │   └── SampleWorkflows.kt           # Các kịch bản kiểm thử mẫu
│   └── repository/
│       ├── WorkflowRepository.kt        # Lưu/đọc workflows.json, kiểm tra JSON
│       └── LogRepository.kt             # Lưu lịch sử log và xuất plain-text
├── engine/
│   ├── AccessibilityBridge.kt           # Interface tách Engine khỏi Android SDK (dễ test)
│   ├── ScreenInspector.kt               # Tìm node theo viewId/text/desc + fallback + mở app/deep link
│   ├── GestureController.kt             # dispatchGesture(): tap, swipe, scrollForward, back, setText
│   └── WorkflowEngine.kt                # State Machine (Coroutines) + Watchdog & Recovery (maxRetries=3)
├── service/
│   ├── AutoFlowAccessibilityService.kt  # Dịch vụ AccessibilityService
│   └── FloatingControlService.kt        # ForegroundService (SPECIAL_USE) + nút nổi WindowManager
└── ui/
    ├── MainActivity.kt                  # Navigation 3 tab: Quyền, Kịch bản, Nhật ký
    ├── MainViewModel.kt                 # MVVM ViewModel
    ├── PermissionUtils.kt               # Kiểm tra quyền theo thời gian thực & mở Cài đặt
    ├── theme/Theme.kt
    └── screens/
        ├── OnboardingScreen.kt
        ├── WorkflowEditorScreen.kt      # Chỉnh sửa Biểu mẫu & JSON, bật/tắt từng bước
        └── LogViewerScreen.kt           # Xem log, xóa, xuất file .txt hoặc chia sẻ
```

## Yêu cầu môi trường build

- **JDK 17** (hoặc JDK 21; Android Studio JBR đi kèm là dùng được ngay). Lưu ý: JDK 25 không tương thích với Gradle 8.9 / AGP 8.7.3.
- **Android SDK** với **Platform API 34** và **Build-Tools 34.0.0**.
- **Gradle Wrapper**: dự án đã kèm `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.9). Khi mở bằng Android Studio lần đầu, IDE sẽ tự đồng bộ Gradle. Nếu build qua CLI và chưa có `gradlew`/`gradle-wrapper.jar`, hãy chạy một lần:
  ```bash
  gradle wrapper --gradle-version 8.9
  ```

## Build APK Debug

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

File APK xuất ra tại:
```text
app/build/outputs/apk/debug/app-debug.apk
```

Cài trực tiếp lên thiết bị đang bật USB Debugging:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Ký và build APK Release

1. Tạo keystore ký ứng dụng (chỉ làm một lần, **không commit file `.jks` lên Git**):
   ```bash
   keytool -genkeypair -v -keystore autoflow-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias autoflow
   ```

2. Thiết lập biến môi trường và build:
   - **macOS / Linux:**
     ```bash
     export KEYSTORE_PATH=/duong/dan/autoflow-release.jks
     export KEYSTORE_PASSWORD="mat_khau_keystore"
     export KEY_ALIAS="autoflow"
     export KEY_PASSWORD="mat_khau_key"
     ./gradlew assembleRelease
     ```
   - **Windows PowerShell:**
     ```powershell
     $env:KEYSTORE_PATH="C:\duong\dan\autoflow-release.jks"
     $env:KEYSTORE_PASSWORD="mat_khau_keystore"
     $env:KEY_ALIAS="autoflow"
     $env:KEY_PASSWORD="mat_khau_key"
     .\gradlew.bat assembleRelease
     ```

File APK đã ký và tối ưu R8 nằm tại:
```text
app/build/outputs/apk/release/app-release.apk
```

3. Kiểm tra chữ ký APK (tùy chọn):
   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```

## Hướng dẫn sử dụng nhanh

1. Mở ứng dụng, vào tab **Quyền** và cấp đủ 2 quyền bắt buộc:
   - **Hiển thị trên ứng dụng khác** (`SYSTEM_ALERT_WINDOW`)
   - **Dịch vụ hỗ trợ tiếp cận** (`AccessibilityService` → chọn **AutoFlow Assistant**)
   *(Android 13+ nên cấp thêm quyền Thông báo để thấy thanh trạng thái dịch vụ).*
2. Trên Android 13/14, nếu cài từ file APK (sideload) và nút bật Accessibility bị làm mờ ("Restricted setting"), hãy vào **Cài đặt → Ứng dụng → AutoFlow Assistant → ⋮ → Cho phép cài đặt bị hạn chế (Allow restricted settings)** rồi quay lại bật Accessibility.
3. Vào tab **Kịch bản** để chọn kịch bản mẫu, bật/tắt từng bước, hoặc bấm **Sửa** → chuyển sang tab **JSON** để cấu hình `packageName`, `fallbackDeepLink`, `selector`, `fallbackSelectors`, `expectedScreenMarker`, `timeoutMs`, `maxRetries`.
4. Bấm **Mở nút nổi** → kéo bong bóng **AF** đến vị trí thuận tiện → chạm để mở bảng điều khiển mini (**Start / Pause / Stop**, chọn kịch bản, xem bước hiện tại, thời gian chạy, số lần thử lại và log mới nhất).
5. Vào tab **Nhật ký** để xem lịch sử và bấm **Xuất file** (`.txt`) hoặc **Chia sẻ nhanh**.

## Ghi chú về giới hạn

- Các ứng dụng sử dụng Flutter/Canvas/WebView không gắn `viewIdResourceName` có thể cần selector theo `text`/`contentDescription` hoặc `fallbackSelectors`.
- `ACTION_IME_ENTER` chỉ hoạt động trên Android 11+ (API 30+); trên Android 8–10, nếu cần gửi form hãy cấu hình `submitSelector` để nhấn nút Gửi/Tìm kiếm trực tiếp.
- Android có thể giới hạn chạy nền trên một số hãng máy (MIUI/ColorOS/OneUI); hãy tắt tối ưu pin cho AutoFlow Assistant nếu dịch vụ nổi bị hệ thống thu hồi.
