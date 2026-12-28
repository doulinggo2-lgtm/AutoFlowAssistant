package com.autoflow.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.autoflow.assistant.AutoFlowApp
import com.autoflow.assistant.R
import com.autoflow.assistant.data.model.EngineSnapshot
import com.autoflow.assistant.data.model.EngineState
import com.autoflow.assistant.data.model.LogLevel
import com.autoflow.assistant.data.model.Workflow
import com.autoflow.assistant.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

class FloatingControlService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var app: AutoFlowApp
    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams

    private var rootContainer: FrameLayout? = null
    private var bubbleView: TextView? = null
    private var panelView: LinearLayout? = null
    private var stateBadge: TextView? = null
    private var workflowSelectorText: TextView? = null
    private var workflowListContainer: LinearLayout? = null
    private var workflowListScroll: ScrollView? = null
    private var metricsText: TextView? = null
    private var logText: TextView? = null
    private var startBtn: Button? = null
    private var pauseBtn: Button? = null
    private var stopBtn: Button? = null

    private var overlayAttached = false
    private var isExpanded = false
    private var isWorkflowPickerOpen = false

    override fun onCreate() {
        super.onCreate()
        app = application as AutoFlowApp
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            app.workflowEngine.stop("Đã tắt bảng điều khiển nổi")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundCompat(buildNotification())

        if (!Settings.canDrawOverlays(this)) {
            app.logRepository.add(
                LogLevel.ERROR,
                TAG,
                "Thiếu quyền SYSTEM_ALERT_WINDOW, không thể hiển thị bảng điều khiển nổi."
            )
            stopSelf()
            return START_NOT_STICKY
        }

        intent?.getStringExtra(EXTRA_WORKFLOW_ID)?.let { wfId ->
            app.workflowRepository.selectWorkflow(wfId)
        }

        if (!overlayAttached) {
            attachOverlay()
            observeState()
        }

        _running.value = true
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _running.value = false
        serviceScope.cancel()
        if (overlayAttached) {
            rootContainer?.let { view ->
                runCatching { windowManager.removeView(view) }
            }
            overlayAttached = false
        }
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingControlService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Tắt dịch vụ", stopIntent)
            .build()
    }

    private fun attachOverlay() {
        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(140)
        }

        val container = FrameLayout(this)
        val bubble = buildBubbleView()
        val panel = buildPanelView()
        panel.visibility = View.GONE

        container.addView(bubble)
        container.addView(panel)

        rootContainer = container
        bubbleView = bubble
        panelView = panel

        windowManager.addView(container, layoutParams)
        overlayAttached = true
    }

    private fun buildBubbleView(): TextView {
        val size = dp(56)
        return TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(size, size)
            text = "AF"
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            elevation = dp(6).toFloat()
            background = circleDrawable(Color.parseColor("#1565C0"))
            contentDescription = "Mở bảng điều khiển AutoFlow"
            attachDragListener(this, onClick = { setExpanded(true) })
        }
    }

    private fun buildPanelView(): LinearLayout {
        val panelWidth = dp(286)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(panelWidth, FrameLayout.LayoutParams.WRAP_CONTENT)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(8).toFloat()
            background = roundedRectDrawable(
                fillColor = Color.parseColor("#F0182232"),
                radiusDp = 16,
                strokeColor = Color.parseColor("#475569")
            )
        }

        // Header bar (also acts as drag handle).
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        val title = TextView(this).apply {
            text = "AutoFlow"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val badge = TextView(this).apply {
            text = "IDLE"
            setTextColor(Color.WHITE)
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = roundedRectDrawable(Color.parseColor("#475569"), 10)
        }
        val collapseBtn = headerIconButton("—", "Thu gọn bảng điều khiển") {
            setExpanded(false)
        }
        val closeBtn = headerIconButton("✕", "Tắt hoàn toàn dịch vụ nổi") {
            app.workflowEngine.stop("Đã tắt dịch vụ từ bảng điều khiển nổi")
            stopSelf()
        }
        header.addView(title)
        header.addView(badge)
        header.addView(collapseBtn)
        header.addView(closeBtn)
        attachDragListener(header)
        panel.addView(header)

        // Inline workflow selector (avoids Spinner BadTokenException in overlay windows).
        val selectorRow = TextView(this).apply {
            text = "Chọn kịch bản ▼"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedRectDrawable(Color.parseColor("#293548"), 8, Color.parseColor("#3B82F6"))
            setOnClickListener { toggleWorkflowPicker() }
        }
        panel.addView(selectorRow, matchWidthLp(bottomMarginDp = 6))

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val listScroll = ScrollView(this).apply {
            visibility = View.GONE
            background = roundedRectDrawable(Color.parseColor("#1E293B"), 8, Color.parseColor("#475569"))
            addView(listContainer)
        }
        panel.addView(
            listScroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(116)).apply {
                bottomMargin = dp(6)
            }
        )

        // Real-time counters & last log.
        val metrics = TextView(this).apply {
            text = "Bước: 0/0  •  00:00  •  Thử lại: 0/3"
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 11f
        }
        panel.addView(metrics, matchWidthLp(bottomMarginDp = 4))

        val log = TextView(this).apply {
            text = "Sẵn sàng"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        panel.addView(log, matchWidthLp(bottomMarginDp = 8))

        // Start / Pause / Stop buttons.
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val start = actionButton("Start", Color.parseColor("#16A34A")) {
            val selected = app.workflowRepository.selectedWorkflow()
            if (selected != null) {
                app.workflowEngine.start(selected)
            } else {
                app.logRepository.add(LogLevel.WARN, TAG, "Chưa có kịch bản nào để chạy")
            }
        }
        val pause = actionButton("Pause", Color.parseColor("#D97706")) {
            app.workflowEngine.togglePause()
        }
        val stop = actionButton("Stop", Color.parseColor("#DC2626")) {
            app.workflowEngine.stop("Đã dừng từ bảng điều khiển nổi")
        }
        actions.addView(start, weightLp(endMarginDp = 4))
        actions.addView(pause, weightLp(endMarginDp = 4))
        actions.addView(stop, weightLp(endMarginDp = 0))
        panel.addView(actions)

        stateBadge = badge
        workflowSelectorText = selectorRow
        workflowListContainer = listContainer
        workflowListScroll = listScroll
        metricsText = metrics
        logText = log
        startBtn = start
        pauseBtn = pause
        stopBtn = stop

        return panel
    }

    private fun observeState() {
        serviceScope.launch {
            combine(
                app.workflowRepository.workflows,
                app.workflowRepository.selectedWorkflowId
            ) { workflows, selectedId -> workflows to selectedId }
                .collect { (workflows, selectedId) ->
                    renderWorkflowSelector(workflows, selectedId)
                }
        }

        serviceScope.launch {
            app.workflowEngine.snapshot.collect { snap ->
                renderSnapshot(snap)
            }
        }
    }

    private fun renderWorkflowSelector(workflows: List<Workflow>, selectedId: String?) {
        val selected = workflows.firstOrNull { it.id == selectedId } ?: workflows.firstOrNull()
        val arrow = if (isWorkflowPickerOpen) "▲" else "▼"
        workflowSelectorText?.text = "${selected?.name ?: "Chưa có kịch bản"}  $arrow"

        val container = workflowListContainer ?: return
        container.removeAllViews()
        workflows.forEach { wf ->
            val isCurrent = wf.id == selected?.id
            val row = TextView(this).apply {
                text = if (isCurrent) "● ${wf.name}" else wf.name
                setTextColor(if (isCurrent) Color.parseColor("#93C5FD") else Color.WHITE)
                textSize = 12f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setBackgroundColor(if (isCurrent) Color.parseColor("#334155") else Color.TRANSPARENT)
                setOnClickListener {
                    app.workflowRepository.selectWorkflow(wf.id)
                    isWorkflowPickerOpen = false
                    workflowListScroll?.visibility = View.GONE
                    workflowSelectorText?.text = "${wf.name}  ▼"
                }
            }
            container.addView(row, matchWidthLp(bottomMarginDp = 0))
        }
    }

    private fun renderSnapshot(snap: EngineSnapshot) {
        val badgeColor = when (snap.state) {
            EngineState.IDLE -> Color.parseColor("#475569")
            EngineState.LAUNCHING_APP,
            EngineState.DETECTING_SCREEN,
            EngineState.EXECUTING_STEP -> Color.parseColor("#16A34A")
            EngineState.RECOVERING,
            EngineState.PAUSED -> Color.parseColor("#D97706")
            EngineState.STOPPED -> if (snap.errorMessage != null) {
                Color.parseColor("#DC2626")
            } else {
                Color.parseColor("#2563EB")
            }
        }

        stateBadge?.text = snap.state.name
        stateBadge?.background = roundedRectDrawable(badgeColor, 10)
        bubbleView?.background = circleDrawable(badgeColor)

        val elapsed = formatElapsed(snap.elapsedMs)
        metricsText?.text = "Bước: ${snap.currentStepIndex}/${snap.totalSteps}  •  $elapsed  •  Thử lại: ${snap.retryCount}/${snap.maxRetries}"
        logText?.text = snap.errorMessage ?: snap.lastLog

        val active = snap.state != EngineState.IDLE && snap.state != EngineState.STOPPED
        startBtn?.isEnabled = !active
        startBtn?.alpha = if (!active) 1f else 0.45f
        pauseBtn?.isEnabled = active
        pauseBtn?.alpha = if (active) 1f else 0.45f
        pauseBtn?.text = if (snap.state == EngineState.PAUSED) "Resume" else "Pause"
        stopBtn?.isEnabled = active
        stopBtn?.alpha = if (active) 1f else 0.45f
    }

    private fun toggleWorkflowPicker() {
        isWorkflowPickerOpen = !isWorkflowPickerOpen
        workflowListScroll?.visibility = if (isWorkflowPickerOpen) View.VISIBLE else View.GONE
        val currentName = app.workflowRepository.selectedWorkflow()?.name ?: "Chưa có kịch bản"
        workflowSelectorText?.text = "$currentName  ${if (isWorkflowPickerOpen) "▲" else "▼"}"
    }

    private fun setExpanded(expanded: Boolean) {
        isExpanded = expanded
        if (!expanded) {
            isWorkflowPickerOpen = false
            workflowListScroll?.visibility = View.GONE
        }
        bubbleView?.visibility = if (expanded) View.GONE else View.VISIBLE
        panelView?.visibility = if (expanded) View.VISIBLE else View.GONE
        clampToScreen()
        rootContainer?.post { clampToScreen() }
    }

    private fun attachDragListener(target: View, onClick: (() -> Unit)? = null) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var downX = 0f
        var downY = 0f
        var dragged = false

        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    downX = event.rawX
                    downY = event.rawY
                    dragged = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (!dragged && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragged = true
                    }
                    if (dragged) {
                        layoutParams.x = initialX + dx
                        layoutParams.y = initialY + dy
                        clampToScreen()
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        onClick?.invoke()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun clampToScreen() {
        val view = rootContainer ?: return
        if (!overlayAttached) return
        val metrics = resources.displayMetrics
        val viewW = if (isExpanded) dp(286) else dp(56)
        val viewH = if (view.height > 0) view.height else dp(56)
        val maxX = (metrics.widthPixels - viewW).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - viewH).coerceAtLeast(0)
        layoutParams.x = layoutParams.x.coerceIn(0, maxX)
        layoutParams.y = layoutParams.y.coerceIn(0, maxY)
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    private fun headerIconButton(symbol: String, desc: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = symbol
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            gravity = Gravity.CENTER
            contentDescription = desc
            setPadding(dp(10), dp(4), dp(6), dp(4))
            setOnClickListener { onClick() }
        }

    private fun actionButton(label: String, color: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.WHITE)
            minimumHeight = 0
            minHeight = 0
            minimumWidth = 0
            minWidth = 0
            setPadding(dp(4), dp(8), dp(4), dp(8))
            background = roundedRectDrawable(color, 8)
            setOnClickListener { onClick() }
        }

    private fun circleDrawable(fillColor: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            setStroke(dp(2), Color.WHITE)
        }

    private fun roundedRectDrawable(
        fillColor: Int,
        radiusDp: Int,
        strokeColor: Int? = null
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(fillColor)
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    private fun matchWidthLp(bottomMarginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(bottomMarginDp)
        }

    private fun weightLp(endMarginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(endMarginDp)
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun formatElapsed(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        val minutes = totalSec / 60L
        val seconds = totalSec % 60L
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    companion object {
        private const val TAG = "FloatingControl"
        private const val CHANNEL_ID = "autoflow_control_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP = "com.autoflow.assistant.ACTION_STOP"
        private const val EXTRA_WORKFLOW_ID = "extra_workflow_id"

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        fun start(context: Context, workflowId: String? = null) {
            val intent = Intent(context, FloatingControlService::class.java).apply {
                if (!workflowId.isNullOrBlank()) putExtra(EXTRA_WORKFLOW_ID, workflowId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (_running.value) {
                context.stopService(Intent(context, FloatingControlService::class.java))
            }
        }
    }
}
