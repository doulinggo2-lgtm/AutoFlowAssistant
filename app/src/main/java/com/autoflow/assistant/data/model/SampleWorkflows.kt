package com.autoflow.assistant.data.model

object SampleWorkflows {
    fun defaults(): List<Workflow> = listOf(
        Workflow(
            id = "wf_settings_scroll",
            name = "Kiểm tra cuộn Cài đặt",
            description = "Mở Cài đặt Android, chờ giao diện sẵn sàng, cuộn xuống 2 lần và quay lại.",
            targetPackage = "com.android.settings",
            fallbackDeepLink = "android.settings.SETTINGS",
            maxRetries = 3,
            steps = listOf(
                WorkflowStep(
                    id = "s1",
                    label = "Mở Cài đặt",
                    type = StepType.LAUNCH_APP,
                    packageName = "com.android.settings",
                    delayMs = 1_500L
                ),
                WorkflowStep(
                    id = "s2",
                    label = "Chờ màn hình Cài đặt",
                    type = StepType.WAIT_FOR_ELEMENT,
                    selector = NodeSelector(text = "Settings"),
                    fallbackSelectors = listOf(
                        NodeSelector(text = "Cài đặt"),
                        NodeSelector(viewId = "com.android.settings:id/search_action_bar")
                    ),
                    timeoutMs = 8_000L
                ),
                WorkflowStep(
                    id = "s3",
                    label = "Cuộn danh sách 2 lần",
                    type = StepType.SCROLL,
                    repeatCount = 2,
                    delayMs = 1_000L
                ),
                WorkflowStep(
                    id = "s4",
                    label = "Quay lại màn hình trước",
                    type = StepType.BACK,
                    delayMs = 600L
                )
            )
        ),
        Workflow(
            id = "wf_settings_search",
            name = "Kiểm thử tìm kiếm (Cài đặt)",
            description = "Mở Cài đặt, nhấn ô tìm kiếm, nhập từ khóa 'Display', cuộn và quay lại.",
            targetPackage = "com.android.settings",
            fallbackDeepLink = "android.settings.SETTINGS",
            maxRetries = 3,
            steps = listOf(
                WorkflowStep(
                    id = "s1",
                    label = "Mở Cài đặt",
                    type = StepType.LAUNCH_APP,
                    packageName = "com.android.settings",
                    delayMs = 1_500L
                ),
                WorkflowStep(
                    id = "s2",
                    label = "Nhấn thanh tìm kiếm",
                    type = StepType.CLICK,
                    selector = NodeSelector(viewId = "com.android.settings:id/search_action_bar"),
                    fallbackSelectors = listOf(
                        NodeSelector(text = "Search settings"),
                        NodeSelector(text = "Tìm kiếm trong phần cài đặt"),
                        NodeSelector(contentDescription = "Search")
                    ),
                    timeoutMs = 8_000L,
                    delayMs = 800L
                ),
                WorkflowStep(
                    id = "s3",
                    label = "Nhập từ khóa Display",
                    type = StepType.INPUT_TEXT,
                    selector = NodeSelector(viewId = "android:id/search_src_text"),
                    fallbackSelectors = listOf(
                        NodeSelector(viewId = "com.google.android.settings.intelligence:id/open_search_view_edit_text"),
                        NodeSelector(text = "Search")
                    ),
                    text = "Display",
                    submit = true,
                    timeoutMs = 8_000L,
                    delayMs = 1_200L
                ),
                WorkflowStep(
                    id = "s4",
                    label = "Cuộn xem kết quả",
                    type = StepType.SCROLL,
                    repeatCount = 1,
                    delayMs = 1_000L
                ),
                WorkflowStep(
                    id = "s5",
                    label = "Thoát tìm kiếm",
                    type = StepType.BACK,
                    delayMs = 500L
                )
            )
        ),
        Workflow(
            id = "wf_custom_template",
            name = "Mẫu JSON tùy chỉnh",
            description = "Kịch bản mẫu để chỉnh sửa packageName, selector và các bước kiểm thử của ứng dụng bạn sở hữu.",
            targetPackage = "com.example.targetapp",
            fallbackDeepLink = null,
            maxRetries = 3,
            steps = listOf(
                WorkflowStep(
                    id = "s1",
                    label = "Mở ứng dụng đích",
                    type = StepType.LAUNCH_APP,
                    packageName = "com.example.targetapp",
                    delayMs = 1_500L
                ),
                WorkflowStep(
                    id = "s2",
                    label = "Chờ nút chính",
                    type = StepType.WAIT_FOR_ELEMENT,
                    selector = NodeSelector(viewId = "com.example.targetapp:id/btn_home"),
                    fallbackSelectors = listOf(NodeSelector(text = "Home")),
                    timeoutMs = 10_000L
                ),
                WorkflowStep(
                    id = "s3",
                    label = "Nhấn mục menu",
                    type = StepType.CLICK,
                    selector = NodeSelector(text = "Continue"),
                    fallbackSelectors = listOf(NodeSelector(contentDescription = "Continue")),
                    timeoutMs = 8_000L,
                    enabled = false
                )
            )
        )
    )
}
