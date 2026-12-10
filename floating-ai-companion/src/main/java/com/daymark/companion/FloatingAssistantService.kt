package com.daymark.companion

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import org.json.JSONException
import org.json.JSONObject

internal object OverlayGeometry {
    fun windowSize(
        screenWidth: Int,
        screenHeight: Int,
        maxWidthPx: Int,
        maxHeightPx: Int,
        horizontalMarginPx: Int,
        verticalMarginPx: Int
    ): Pair<Int, Int> {
        val width = minOf(maxWidthPx, maxOf(1, screenWidth - horizontalMarginPx))
        val height = minOf(maxHeightPx, maxOf(1, screenHeight - verticalMarginPx))
        return width to height
    }

    fun clampPosition(
        x: Int,
        y: Int,
        windowWidth: Int,
        screenWidth: Int,
        screenHeight: Int,
        minVisibleWidthPx: Int,
        minVisibleHeightPx: Int
    ): Pair<Int, Int> {
        val minX = -(windowWidth - minOf(windowWidth, minVisibleWidthPx))
        val maxX = maxOf(minX, screenWidth - minVisibleWidthPx)
        val maxY = maxOf(0, screenHeight - minVisibleHeightPx)
        return x.coerceIn(minX, maxX) to y.coerceIn(0, maxY)
    }

    fun fitAboveIme(
        desiredY: Int,
        normalHeight: Int,
        screenHeight: Int,
        topInsetPx: Int,
        imeBottomInsetPx: Int,
        marginPx: Int,
        minHeightPx: Int
    ): Pair<Int, Int> {
        if (imeBottomInsetPx <= 0) {
            return desiredY to normalHeight
        }
        val safeTop = maxOf(0, topInsetPx + marginPx)
        val availableBottom = maxOf(safeTop + minHeightPx, screenHeight - imeBottomInsetPx - marginPx)
        val targetY = if (desiredY + normalHeight <= availableBottom) {
            desiredY
        } else {
            minOf(desiredY, maxOf(safeTop, availableBottom - normalHeight))
        }.coerceAtLeast(safeTop)
        val targetHeight = minOf(normalHeight, maxOf(minHeightPx, availableBottom - targetY))
        return targetY to targetHeight
    }

    /** Nearest screen side for a released bubble, and the x that rests it against that side. */
    fun snapToEdge(x: Int, bubbleWidth: Int, screenWidth: Int, marginPx: Int): Pair<EdgeSide, Int> {
        val centre = x + bubbleWidth / 2
        return if (centre < screenWidth / 2) {
            EdgeSide.LEFT to marginPx
        } else {
            EdgeSide.RIGHT to maxOf(marginPx, screenWidth - bubbleWidth - marginPx)
        }
    }

    /**
     * Returns the side a bubble has been pushed past far enough to tuck into an edge strip
     * (more than [fraction] of its width off screen), or null.
     */
    fun isTuckedPastEdge(x: Int, bubbleWidth: Int, screenWidth: Int, fraction: Float = 0.45f): EdgeSide? {
        val threshold = (bubbleWidth * fraction).toInt()
        return when {
            x < -threshold -> EdgeSide.LEFT
            x + bubbleWidth > screenWidth + threshold -> EdgeSide.RIGHT
            else -> null
        }
    }

    /** Window x/y for an edge handle of the given size centred at [verticalFraction]. */
    fun edgeHandlePosition(
        side: EdgeSide,
        verticalFraction: Float,
        handleWidth: Int,
        handleHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        topInsetPx: Int
    ): Pair<Int, Int> {
        val x = if (side == EdgeSide.LEFT) 0 else screenWidth - handleWidth
        val centreY = (screenHeight * verticalFraction.coerceIn(0f, 1f)).toInt()
        val y = (centreY - handleHeight / 2).coerceIn(topInsetPx, maxOf(topInsetPx, screenHeight - handleHeight))
        return x to y
    }

    /** Whether a dragged bubble's centre is over the dismiss target at the bottom centre. */
    fun isInDismissZone(
        centreX: Int,
        centreY: Int,
        screenWidth: Int,
        screenHeight: Int,
        targetCentreFromBottomPx: Int,
        radiusPx: Int
    ): Boolean {
        val dx = centreX - screenWidth / 2
        val dy = centreY - (screenHeight - targetCentreFromBottomPx)
        return dx.toLong() * dx + dy.toLong() * dy <= radiusPx.toLong() * radiusPx
    }

    fun verticalFraction(centreY: Int, screenHeight: Int): Float =
        if (screenHeight <= 0) 0.35f else (centreY.toFloat() / screenHeight).coerceIn(0.05f, 0.95f)
}

internal object ToolDebugSummary {
    fun isSuccessResult(resultJson: String): Boolean = try {
        JSONObject(resultJson).optBoolean("ok", false)
    } catch (_: JSONException) {
        false
    }

    fun formatHeader(
        executions: List<CompanionToolExecution>,
        expanded: Boolean,
        actionLabel: String
    ): String {
        val arrow = if (expanded) "▾" else "▸"
        val total = executions.size
        // A pending confirmation is a deliberate pause for the user's OK, not a failure.
        val failures = executions.count { !isSuccessResult(it.result) && PendingConfirmation.from(it.result) == null }
        val counts = linkedMapOf<String, Int>()
        executions.forEach { counts[it.name] = (counts[it.name] ?: 0) + 1 }
        val toolsSummary = counts.entries.joinToString(", ") { (name, count) ->
            if (count > 1) "$name ×$count" else name
        }
        val statusText = when {
            failures == 0 && total == 1 -> "1 Daymark tool ($toolsSummary)"
            failures == 0 -> "$total Daymark tools ($toolsSummary)"
            total == 1 -> "1 tool failed ($toolsSummary)"
            else -> "$failures of $total tools failed ($toolsSummary)"
        }
        return "$arrow $statusText · $actionLabel"
    }

    fun normalizeBulletLines(text: String): String =
        text.lines().joinToString("\n") { line ->
            val trimmedStart = line.trimStart()
            when {
                trimmedStart.startsWith("- ") -> "• ${trimmedStart.drop(2)}"
                trimmedStart.startsWith("* ") -> "• ${trimmedStart.drop(2)}"
                else -> line
            }
        }
}

/**
 * Foreground service that owns the companion's overlay windows. It switches between three
 * forms: the CHAT window, a draggable BUBBLE, and a thin EDGE strip. The conversation and any
 * running request survive switching forms.
 */
class FloatingAssistantService : Service() {
    private enum class Mode { CHAT, BUBBLE, EDGE }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var worker: ExecutorService
    private lateinit var actionWorker: ExecutorService
    private lateinit var windowManager: WindowManager
    private lateinit var palette: CompanionPalette
    private lateinit var fonts: CompanionTypefaces
    private var initialized = false
    private var mode: Mode? = null
    private var settings = OverlaySettings()

    private var chat: ChatPanel? = null
    private var chatParams: WindowManager.LayoutParams? = null
    private var bubble: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var edge: EdgeHandleView? = null
    private var edgeParams: WindowManager.LayoutParams? = null
    private var dismissTarget: DismissTargetView? = null
    private var snapAnimator: ValueAnimator? = null

    private var llmClient: CompanionLlmClient? = null
    private var currentConfig: CompanionConfig? = null
    private var pendingConfig: CompanionConfig? = null
    private var uiRequestSequence = 0L
    private var inFlightRequestId: Long? = null
    private var isServiceDestroyed = false
    private var unread = false

    private var chatDragOrigin: DragOrigin? = null
    private var preferredY = 0
    private var currentImeBottomInset = 0
    private var currentTopInset = 0

    override fun onCreate() {
        super.onCreate()
        running = true
        worker = Executors.newSingleThreadExecutor()
        actionWorker = Executors.newSingleThreadExecutor()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
            if (!initialized) initialize() else refreshConfig()
            settings = OverlayPreferences.read(this)
            when {
                intent?.action == ACTION_COLLAPSE -> collapse()
                intent?.getBooleanExtra(EXTRA_START_COLLAPSED, false) == true && mode == null -> collapse()
                intent?.getBooleanExtra(EXTRA_START_COLLAPSED, false) == true -> refreshCollapsedForm()
                else -> expand()
            }
        } catch (error: Exception) {
            Toast.makeText(this, error.message ?: "Could not start the floating assistant.", Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateChatLayoutForDisplay()
        when (mode) {
            Mode.BUBBLE -> bubbleParams?.let { params ->
                val (x, y) = bubbleRestingPosition()
                params.x = x
                params.y = y
                updateWindow(bubble, params)
            }
            Mode.EDGE -> positionEdge()
            else -> Unit
        }
    }

    override fun onDestroy() {
        running = false
        isServiceDestroyed = true
        inFlightRequestId = null
        snapAnimator?.cancel()
        val clientToCancel = llmClient
        llmClient = null
        if (clientToCancel != null) Thread { clientToCancel.cancel() }.start()
        worker.shutdownNow()
        actionWorker.shutdownNow()
        removeWindow(chat?.root)
        removeWindow(bubble)
        removeWindow(edge)
        removeWindow(dismissTarget)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ---- Setup -------------------------------------------------------------------------------

    private fun initialize() {
        if (!Settings.canDrawOverlays(this)) {
            throw SecurityException("Allow display over other apps to use the floating assistant.")
        }
        val config = CompanionPreferences.read(this)
        if (config.daymarkToken.isBlank()) {
            throw IOException("Open Companion settings and add your Daymark bearer token.")
        }
        currentConfig = config
        llmClient = createClient(config)
        if (CompanionStyleStore.read(this) == CompanionThemeStyle.MATCH_DAYMARK) {
            // Opens with the cached look; picks up Daymark theme changes for the next open.
            actionWorker.execute { runCatching { DaymarkAppearanceStore.refresh(applicationContext, config) } }
        }
        palette = CompanionPalette.forContext(this)
        fonts = CompanionTypefaces.forContext(this)
        settings = OverlayPreferences.read(this)
        chat = ChatPanel(this, palette, fonts, PanelCallbacks()).also { panel ->
            panel.reset(getString(R.string.assistant_greeting))
            installImeListener(panel)
        }
        initialized = true
    }

    private fun createClient(config: CompanionConfig): CompanionLlmClient =
        CompanionLlmClient(config) { DaymarkBridgeClient.forConfig(applicationContext, config) }

    private fun refreshConfig() {
        val latest = CompanionPreferences.read(this)
        if (latest.daymarkToken.isBlank()) {
            throw IOException("Open Companion settings and add your Daymark bearer token.")
        }
        if (latest != currentConfig) {
            if (inFlightRequestId == null) {
                currentConfig = latest
                llmClient = createClient(latest)
                chat?.setStatus(getString(R.string.assistant_ready))
            } else {
                pendingConfig = latest
            }
        }
    }

    private fun applyPendingConfigIfIdle() {
        if (inFlightRequestId != null) return
        val next = pendingConfig ?: return
        pendingConfig = null
        currentConfig = next
        llmClient = createClient(next)
    }

    // ---- Mode switching ----------------------------------------------------------------------

    private fun expand() {
        val panel = chat ?: return
        removeWindow(bubble)
        removeWindow(edge)
        hideDismissTarget()
        if (!panel.root.isAttachedToWindow) {
            val (width, height) = chatWindowSize()
            val bounds = screenBounds()
            val margin = dp(12)
            val x = if (settings.side == EdgeSide.LEFT) margin else bounds.width() - width - margin
            val anchorY = (bounds.height() * settings.verticalFraction).toInt() - dp(60)
            val (clampedX, clampedY) = clampChatPosition(x, anchorY, width)
            preferredY = clampedY
            val params = chatParams ?: WindowManager.LayoutParams(
                width,
                height,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
            params.width = width
            params.height = height
            params.x = clampedX
            params.y = clampedY
            chatParams = params
            windowManager.addView(panel.root, params)
            panel.root.alpha = 0f
            panel.root.scaleX = 0.96f
            panel.root.scaleY = 0.96f
            panel.root.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(OVERLAY_ANIM_MS).setInterpolator(DecelerateInterpolator()).start()
        }
        mode = Mode.CHAT
        setUnread(false)
        panel.focusPrompt()
    }

    private fun collapse() {
        val panel = chat
        if (panel != null && panel.root.isAttachedToWindow) {
            panel.root.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(120L)
                .withEndAction { if (mode != Mode.CHAT) removeWindow(panel.root) }
                .start()
        }
        currentImeBottomInset = 0
        settings = OverlayPreferences.read(this)
        showIdleForm()
    }

    private fun refreshCollapsedForm() {
        if (mode == Mode.BUBBLE || mode == Mode.EDGE) showIdleForm()
    }

    private fun showIdleForm() {
        if (settings.idleStyle == IdleStyle.EDGE) showEdge() else showBubble()
        updateIndicators()
    }

    private fun switchIdleStyle(style: IdleStyle, side: EdgeSide = settings.side) {
        settings = OverlayPreferences.update(this) { it.copy(idleStyle = style, side = side) }
        if (mode != Mode.CHAT) showIdleForm()
    }

    // ---- Bubble ------------------------------------------------------------------------------

    private fun showBubble() {
        removeWindow(edge)
        val view = bubble ?: BubbleView(this, palette, fonts).also { created ->
            created.setOnTouchListener(BubbleTouchListener())
            bubble = created
        }
        val size = dp(BubbleView.BUBBLE_DP)
        val (x, y) = bubbleRestingPosition()
        val params = bubbleParams ?: collapsedParams(size, size).also { bubbleParams = it }
        params.x = x
        params.y = y
        if (!view.isAttachedToWindow) {
            windowManager.addView(view, params)
            view.scaleX = 0.6f
            view.scaleY = 0.6f
            view.alpha = 0f
            view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(OVERLAY_ANIM_MS)
                .setInterpolator(DecelerateInterpolator()).start()
        } else {
            updateWindow(view, params)
        }
        mode = Mode.BUBBLE
    }

    private fun bubbleRestingPosition(): Pair<Int, Int> {
        val bounds = screenBounds()
        val size = dp(BubbleView.BUBBLE_DP)
        val margin = dp(6)
        val x = if (settings.side == EdgeSide.LEFT) margin else bounds.width() - size - margin
        val centreY = (bounds.height() * settings.verticalFraction).toInt()
        val y = (centreY - size / 2).coerceIn(currentTopInset, maxOf(currentTopInset, bounds.height() - size))
        return x to y
    }

    private inner class BubbleTouchListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private val touchSlop = ViewConfiguration.get(this@FloatingAssistantService).scaledTouchSlop

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val params = bubbleParams ?: return false
            val bounds = screenBounds()
            val size = dp(BubbleView.BUBBLE_DP)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && hypot(dx, dy) > touchSlop) {
                        dragging = true
                        showDismissTarget()
                    }
                    if (dragging) {
                        params.x = startX + dx.toInt()
                        params.y = (startY + dy.toInt()).coerceIn(0, maxOf(0, bounds.height() - size))
                        updateWindow(view, params)
                        dismissTarget?.setHighlighted(isOverDismiss(params, size))
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    if (!dragging) {
                        if (event.actionMasked == MotionEvent.ACTION_UP) expand()
                        return true
                    }
                    val overDismiss = isOverDismiss(params, size)
                    hideDismissTarget()
                    val fraction = OverlayGeometry.verticalFraction(params.y + size / 2, bounds.height())
                    if (overDismiss && event.actionMasked == MotionEvent.ACTION_UP) {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        settings = OverlayPreferences.update(this@FloatingAssistantService) { it.copy(verticalFraction = fraction) }
                        stopSelf()
                        return true
                    }
                    val tuckedSide = OverlayGeometry.isTuckedPastEdge(params.x, size, bounds.width())
                    if (tuckedSide != null) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        settings = OverlayPreferences.update(this@FloatingAssistantService) { it.copy(verticalFraction = fraction) }
                        switchIdleStyle(IdleStyle.EDGE, tuckedSide)
                        return true
                    }
                    val (side, targetX) = OverlayGeometry.snapToEdge(params.x, size, bounds.width(), dp(6))
                    settings = OverlayPreferences.update(this@FloatingAssistantService) {
                        it.copy(side = side, verticalFraction = fraction)
                    }
                    animateBubbleX(view, params, targetX)
                }
            }
            return true
        }
    }

    private fun animateBubbleX(view: View, params: WindowManager.LayoutParams, targetX: Int) {
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = SNAP_ANIM_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                params.x = it.animatedValue as Int
                updateWindow(view, params)
            }
            start()
        }
    }

    private fun isOverDismiss(params: WindowManager.LayoutParams, size: Int): Boolean {
        val bounds = screenBounds()
        return OverlayGeometry.isInDismissZone(
            centreX = params.x + size / 2,
            centreY = params.y + size / 2,
            screenWidth = bounds.width(),
            screenHeight = bounds.height(),
            targetCentreFromBottomPx = dp(DismissTargetView.BOTTOM_OFFSET_DP),
            radiusPx = dp(DISMISS_RADIUS_DP)
        )
    }

    private fun showDismissTarget() {
        val bounds = screenBounds()
        val size = dp(DismissTargetView.SIZE_DP)
        val view = dismissTarget ?: DismissTargetView(this, palette).also { dismissTarget = it }
        if (view.isAttachedToWindow) return
        val params = collapsedParams(size, size).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            x = (bounds.width() - size) / 2
            y = bounds.height() - dp(DismissTargetView.BOTTOM_OFFSET_DP) - size / 2
        }
        windowManager.addView(view, params)
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(120).start()
    }

    private fun hideDismissTarget() {
        dismissTarget?.let { target ->
            target.setHighlighted(false)
            removeWindow(target)
        }
    }

    // ---- Edge strip ----------------------------------------------------------------------------

    private fun showEdge() {
        removeWindow(bubble)
        val view = edge ?: EdgeHandleView(this, palette).also { created ->
            created.setOnTouchListener(EdgeTouchListener())
            edge = created
        }
        view.setSide(settings.side)
        if (edgeParams == null) {
            edgeParams = collapsedParams(dp(EdgeHandleView.TOUCH_WIDTH_DP), dp(EdgeHandleView.HEIGHT_DP))
        }
        positionEdge()
        if (!view.isAttachedToWindow) {
            windowManager.addView(view, edgeParams)
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(OVERLAY_ANIM_MS).start()
        }
        mode = Mode.EDGE
    }

    private fun positionEdge() {
        val params = edgeParams ?: return
        val bounds = screenBounds()
        val (x, y) = OverlayGeometry.edgeHandlePosition(
            side = settings.side,
            verticalFraction = settings.verticalFraction,
            handleWidth = params.width,
            handleHeight = params.height,
            screenWidth = bounds.width(),
            screenHeight = bounds.height(),
            topInsetPx = currentTopInset
        )
        params.x = x
        params.y = y
        edge?.setSide(settings.side)
        updateWindow(edge, params)
    }

    private inner class EdgeTouchListener : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startY = 0
        private var verticalDrag = false
        private var handled = false
        private val touchSlop = ViewConfiguration.get(this@FloatingAssistantService).scaledTouchSlop
        private val longPress = Runnable {
            handled = true
            edge?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            switchIdleStyle(IdleStyle.BUBBLE)
        }

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val params = edgeParams ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startY = params.y
                    verticalDrag = false
                    handled = false
                    mainHandler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (handled) return true
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    val inward = if (settings.side == EdgeSide.LEFT) dx else -dx
                    if (!verticalDrag && inward > dp(SWIPE_OPEN_DP)) {
                        mainHandler.removeCallbacks(longPress)
                        handled = true
                        expand()
                    } else if (verticalDrag || (abs(dy) > touchSlop && abs(dy) > abs(dx))) {
                        if (!verticalDrag) mainHandler.removeCallbacks(longPress)
                        verticalDrag = true
                        val bounds = screenBounds()
                        params.y = (startY + dy.toInt()).coerceIn(currentTopInset, maxOf(currentTopInset, bounds.height() - params.height))
                        updateWindow(view, params)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPress)
                    if (verticalDrag) {
                        val fraction = OverlayGeometry.verticalFraction(params.y + params.height / 2, screenBounds().height())
                        settings = OverlayPreferences.update(this@FloatingAssistantService) { it.copy(verticalFraction = fraction) }
                    } else if (!handled && event.actionMasked == MotionEvent.ACTION_UP) {
                        expand()
                    }
                }
            }
            return true
        }
    }

    // ---- Chat window geometry ------------------------------------------------------------------

    private fun chatWindowSize(): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        return OverlayGeometry.windowSize(
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
            maxWidthPx = dp(390),
            maxHeightPx = dp(490),
            horizontalMarginPx = dp(24),
            verticalMarginPx = dp(120)
        )
    }

    private fun clampChatPosition(x: Int, y: Int, windowWidth: Int): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        return OverlayGeometry.clampPosition(
            x = x,
            y = y,
            windowWidth = windowWidth,
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
            minVisibleWidthPx = dp(96),
            minVisibleHeightPx = dp(72)
        )
    }

    private fun updateChatLayoutForDisplay() {
        val view = chat?.root ?: return
        val params = chatParams ?: return
        if (!view.isAttachedToWindow) return
        val (windowWidth, windowHeight) = chatWindowSize()
        val (clampedX, clampedY) = clampChatPosition(params.x, preferredY, windowWidth)
        val (fittedY, fittedHeight) = OverlayGeometry.fitAboveIme(
            desiredY = clampedY,
            normalHeight = windowHeight,
            screenHeight = resources.displayMetrics.heightPixels,
            topInsetPx = currentTopInset,
            imeBottomInsetPx = currentImeBottomInset,
            marginPx = dp(8),
            minHeightPx = dp(240)
        )
        if (params.width != windowWidth || params.height != fittedHeight || params.x != clampedX || params.y != fittedY) {
            params.width = windowWidth
            params.height = fittedHeight
            params.x = clampedX
            params.y = fittedY
            windowManager.updateViewLayout(view, params)
        }
    }

    private fun installImeListener(panel: ChatPanel) {
        val root = panel.root
        root.setOnApplyWindowInsetsListener { _, insets ->
            val topInset: Int
            val imeBottom: Int
            val visibleFrame = Rect()
            root.getWindowVisibleDisplayFrame(visibleFrame)
            val screenHeight = resources.displayMetrics.heightPixels
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                topInset = insets.getInsets(WindowInsets.Type.statusBars()).top
                val imeVisible = insets.isVisible(WindowInsets.Type.ime())
                val imeInsets = insets.getInsets(WindowInsets.Type.ime()).bottom
                val frameIme = (screenHeight - visibleFrame.bottom).takeIf { it > dp(100) } ?: 0
                val windowBottom = (chatParams?.y ?: 0) + (chatParams?.height ?: 0)
                val screenImeFromWindow = if (imeInsets > 0) maxOf(0, screenHeight - (windowBottom - imeInsets)) else 0
                imeBottom = if (imeVisible) maxOf(currentImeBottomInset, screenImeFromWindow, frameIme) else 0
            } else {
                @Suppress("DEPRECATION")
                topInset = insets.systemWindowInsetTop
                val diff = screenHeight - visibleFrame.bottom
                imeBottom = if (diff > dp(100)) diff else 0
            }
            if (imeBottom != currentImeBottomInset || topInset != currentTopInset) {
                currentImeBottomInset = imeBottom
                currentTopInset = topInset
                root.post { updateChatLayoutForDisplay() }
            }
            insets
        }
    }

    // ---- ChatPanel.Listener --------------------------------------------------------------------

    /** Receives ChatPanel callbacks; kept private so the internal panel types stay internal. */
    private inner class PanelCallbacks : ChatPanel.Listener {

        override fun onSend(prompt: String) {
            if (inFlightRequestId != null) return
            val client = llmClient ?: return
            val panel = chat ?: return
            panel.addUserMessage(prompt)
            val requestId = ++uiRequestSequence
            inFlightRequestId = requestId
            panel.setStatus(getString(R.string.thinking))
            panel.setBusy(true)
            updateIndicators()

            // Confirmation cards are shown after the model's reply so it reads "tap the button below".
            val pendingConfirmations = mutableListOf<PendingConfirmation>()
            worker.execute {
                val result = runCatching {
                    client.send(prompt) { execution ->
                        mainHandler.post {
                            if (isServiceDestroyed || inFlightRequestId != requestId) return@post
                            panel.addToolExecution(execution)
                            PendingConfirmation.from(execution.result)?.let(pendingConfirmations::add)
                        }
                    }
                }
                mainHandler.post {
                    if (isServiceDestroyed || inFlightRequestId != requestId) return@post
                    inFlightRequestId = null
                    panel.setBusy(false)
                    applyPendingConfigIfIdle()
                    result.onSuccess { response ->
                        panel.addAssistantMessage(response)
                        panel.setStatus(getString(R.string.ready))
                    }.onFailure { error ->
                        if (error is CompanionCancelledException) {
                            panel.setStatus(getString(R.string.request_cancelled))
                        } else {
                            panel.addAssistantMessage(error.message ?: "The request failed.")
                            panel.setStatus(getString(R.string.request_failed))
                        }
                    }
                    pendingConfirmations.forEach(panel::addConfirmation)
                    if (mode != Mode.CHAT) setUnread(true)
                    updateIndicators()
                    if (mode == Mode.CHAT) panel.focusPrompt()
                }
            }
        }

        override fun onCancelRequest() {
            if (inFlightRequestId == null) return
            inFlightRequestId = null
            chat?.setBusy(false)
            chat?.setStatus(getString(R.string.request_cancelled))
            llmClient?.let { client -> Thread { client.cancel() }.start() }
            applyPendingConfigIfIdle()
            updateIndicators()
        }

        override fun onClear() {
            if (inFlightRequestId != null) onCancelRequest()
            llmClient?.clearHistory()
            chat?.reset(getString(R.string.assistant_greeting))
        }

        override fun onMinimize() = collapse()

        override fun onStop() {
            val view = chat?.root
            if (view == null || !view.isAttachedToWindow) {
                stopSelf()
                return
            }
            view.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(120L)
                .withEndAction { if (!isServiceDestroyed) stopSelf() }
                .start()
        }

        override fun onOutsideTouch() {
            // Taps on the keyboard also arrive as outside touches; only collapse when it's hidden.
            if (mode == Mode.CHAT && currentImeBottomInset == 0) collapse()
        }

        override fun onHeaderTouch(view: View, event: MotionEvent): Boolean {
            val params = chatParams ?: return false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    chatDragOrigin = DragOrigin(event.rawX.toInt(), event.rawY.toInt(), params.x, params.y)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val origin = chatDragOrigin ?: return false
                    val targetX = origin.windowX + event.rawX.toInt() - origin.touchX
                    val targetY = origin.windowY + event.rawY.toInt() - origin.touchY
                    val (clampedX, clampedY) = clampChatPosition(targetX, targetY, params.width)
                    preferredY = clampedY
                    params.x = clampedX
                    params.y = clampedY
                    updateWindow(chat?.root, params)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    chatDragOrigin = null
                    return true
                }
            }
            return false
        }

        override fun onResolveConfirmation(card: ChatPanel.ConfirmationCard, approve: Boolean) {
            val client = llmClient ?: return
            card.showWorking()
            actionWorker.execute {
                val raw = client.resolveConfirmation(card.confirmation.confirmationId, approve)
                val json = runCatching { JSONObject(raw) }.getOrNull()
                val ok = json?.optBoolean("ok") == true
                if (approve && ok) client.recordUserAction("I confirmed: ${card.confirmation.summary} (done)")
                if (!approve) client.recordUserAction("I cancelled: ${card.confirmation.summary}")
                mainHandler.post {
                    if (isServiceDestroyed) return@post
                    when {
                        !approve -> card.showOutcome(getString(R.string.confirmation_cancelled), isError = false, offerUndo = false)
                        ok -> card.showOutcome(getString(R.string.confirmation_done), isError = false, offerUndo = json?.optBoolean("undoAvailable") == true)
                        else -> card.showOutcome(json?.optString("message")?.takeIf(String::isNotBlank) ?: getString(R.string.request_failed), isError = true, offerUndo = false)
                    }
                }
            }
        }

        override fun onUndo(card: ChatPanel.ConfirmationCard) {
            val client = llmClient ?: return
            card.showWorking()
            actionWorker.execute {
                val raw = client.undoLastAction()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                val ok = json?.optBoolean("ok") == true
                if (ok) client.recordUserAction("I undid: ${card.confirmation.summary}")
                mainHandler.post {
                    if (isServiceDestroyed) return@post
                    if (ok) {
                        card.showOutcome(getString(R.string.undo_done), isError = false, offerUndo = false)
                    } else {
                        card.showOutcome(json?.optString("message")?.takeIf(String::isNotBlank) ?: getString(R.string.request_failed), isError = true, offerUndo = false)
                    }
                }
            }
        }
    }

    // ---- Indicators & windows ------------------------------------------------------------------

    private fun setUnread(value: Boolean) {
        unread = value
        updateIndicators()
    }

    private fun updateIndicators() {
        val busy = inFlightRequestId != null
        bubble?.setUnread(unread)
        bubble?.setBusy(busy)
        edge?.setUnread(unread)
        edge?.setBusy(busy)
    }

    private fun collapsedParams(width: Int, height: Int) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun screenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            val metrics = resources.displayMetrics
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }

    private fun updateWindow(view: View?, params: WindowManager.LayoutParams) {
        if (view != null && view.isAttachedToWindow) windowManager.updateViewLayout(view, params)
    }

    private fun removeWindow(view: View?) {
        if (view != null && view.isAttachedToWindow) {
            view.animate().cancel()
            windowManager.removeViewImmediate(view)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingAssistantService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showIntent = PendingIntent.getService(
            this, 3,
            Intent(this, FloatingAssistantService::class.java).setAction(ACTION_SHOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val settingsIntent = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, NOTIFICATION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_companion)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_description))
            .setContentIntent(showIntent)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_edit),
                    getString(R.string.open_chat),
                    showIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_preferences),
                    getString(R.string.settings_label),
                    settingsIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    getString(R.string.stop_floating_assistant),
                    stopIntent
                ).build()
            )
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(NOTIFICATION_CHANNEL, "Floating assistant", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class DragOrigin(val touchX: Int, val touchY: Int, val windowX: Int, val windowY: Int)

    companion object {
        /** True while the overlay service is alive; read by the settings screen. */
        @Volatile
        var running: Boolean = false
            private set

        const val ACTION_SHOW = "com.daymark.companion.action.SHOW"
        const val ACTION_COLLAPSE = "com.daymark.companion.action.COLLAPSE"
        const val ACTION_STOP = "com.daymark.companion.action.STOP"
        /** Boolean extra: start (or stay) in the bubble/edge form instead of opening the chat. */
        const val EXTRA_START_COLLAPSED = "com.daymark.companion.extra.START_COLLAPSED"
        private const val NOTIFICATION_CHANNEL = "floating_assistant"
        private const val NOTIFICATION_ID = 5101
        private const val OVERLAY_ANIM_MS = 160L
        private const val SNAP_ANIM_MS = 220L
        private const val DISMISS_RADIUS_DP = 64
        private const val SWIPE_OPEN_DP = 24
    }
}
