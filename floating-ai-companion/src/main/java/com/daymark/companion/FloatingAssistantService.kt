package com.daymark.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.json.JSONException
import org.json.JSONObject

class FloatingAssistantService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var worker: ExecutorService
    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var llmClient: CompanionLlmClient? = null
    private var messagesContainer: LinearLayout? = null
    private var messagesScroll: ScrollView? = null
    private var statusLabel: TextView? = null
    private var sendButton: Button? = null
    private var promptField: EditText? = null
    private var dragOrigin: DragOrigin? = null

    override fun onCreate() {
        super.onCreate()
        worker = Executors.newSingleThreadExecutor()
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
            if (overlayView == null) createOverlay()
        } catch (error: Exception) {
            Toast.makeText(
                this,
                error.message ?: "Could not start the floating assistant.",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        llmClient?.cancel()
        worker.shutdownNow()
        removeOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createOverlay() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            throw SecurityException("Allow display over other apps to use the floating assistant.")
        }
        val config = CompanionPreferences.read(this)
        if (config.daymarkToken.isBlank()) {
            throw IOException("Open Companion settings and add your Daymark bearer token.")
        }
        llmClient = CompanionLlmClient(config) {
            DaymarkBridgeClient(this, config.daymarkToken)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(250, 250, 255))
                cornerRadius = dp(20).toFloat()
            }
            clipToOutline = true
            elevation = dp(12).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        val title = TextView(this).apply {
            text = getString(R.string.assistant_title)
            textSize = 17f
            setTextColor(Color.rgb(41, 43, 74))
            setPadding(dp(4), dp(7), dp(4), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            setOnTouchListener(::onHeaderTouch)
        }
        val closeButton = Button(this).apply {
            text = getString(R.string.close)
            minWidth = 0
            setOnClickListener { stopSelf() }
        }
        header.addView(title)
        header.addView(closeButton)
        root.addView(header)

        statusLabel = TextView(this).apply {
            text = getString(R.string.assistant_ready)
            textSize = 12f
            setTextColor(Color.rgb(93, 95, 119))
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        root.addView(statusLabel)

        messagesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(8))
        }
        messagesScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(
                messagesContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        root.addView(
            messagesScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        promptField = EditText(this).apply {
            hint = getString(R.string.prompt_hint)
            textSize = 15f
            minHeight = dp(48)
            maxLines = 4
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitPrompt()
                    true
                } else {
                    false
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        sendButton = Button(this).apply {
            text = getString(R.string.send)
            setOnClickListener { submitPrompt() }
        }
        composer.addView(promptField)
        composer.addView(sendButton)
        root.addView(composer)

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        overlayParams = WindowManager.LayoutParams(
            minOf(dp(390), screenWidth - dp(24)),
            minOf(dp(620), screenHeight - dp(96)),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(80)
        }
        windowManager.addView(root, overlayParams)
        overlayView = root
        addAssistantMessage(getString(R.string.assistant_greeting))
    }

    private fun submitPrompt() {
        val prompt = promptField?.text?.toString()?.trim().orEmpty()
        if (prompt.isBlank() || sendButton?.isEnabled == false) return
        promptField?.text?.clear()
        addUserMessage(prompt)
        statusLabel?.text = getString(R.string.thinking)
        sendButton?.isEnabled = false
        worker.execute {
            val result = runCatching {
                llmClient?.send(prompt) { execution ->
                    mainHandler.post {
                        if (overlayView != null) addToolExecution(execution)
                    }
                } ?: throw IOException("The assistant is not ready.")
            }
            mainHandler.post {
                if (overlayView == null) return@post
                sendButton?.isEnabled = true
                result.onSuccess { response ->
                    addAssistantMessage(response)
                    statusLabel?.text = getString(R.string.ready)
                }.onFailure { error ->
                    addAssistantMessage(error.message ?: "The request failed.")
                    statusLabel?.text = getString(R.string.request_failed)
                }
                promptField?.requestFocus()
            }
        }
    }

    private fun addUserMessage(text: String) {
        addMessageBubble(getString(R.string.user_label), text, Color.rgb(229, 232, 255), Gravity.END)
    }

    private fun addAssistantMessage(text: String) {
        addMessageBubble(getString(R.string.assistant_label), text, Color.WHITE, Gravity.START)
    }

    private fun addToolExecution(execution: CompanionToolExecution) {
        val prettyResult = try {
            JSONObject(execution.result).toString(2)
        } catch (_: JSONException) {
            execution.result
        }
        val body = getString(R.string.tool_result, execution.arguments, prettyResult)
        addMessageBubble(
            getString(R.string.tool_title, execution.name),
            body,
            Color.rgb(235, 246, 239),
            Gravity.START
        )
    }

    private fun addMessageBubble(title: String, body: String, color: Int, gravity: Int) {
        val container = messagesContainer ?: return
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        bubble.addView(
            TextView(this).apply {
                text = title
                textSize = 12f
                setTextColor(Color.rgb(83, 86, 116))
            }
        )
        bubble.addView(
            TextView(this).apply {
                text = body
                textSize = 14f
                setTextColor(Color.rgb(34, 36, 52))
                setTextIsSelectable(true)
                setPadding(0, dp(3), 0, 0)
            }
        )
        val row = LinearLayout(this).apply {
            this.gravity = gravity
            addView(
                bubble,
                LinearLayout.LayoutParams(
                    (resources.displayMetrics.widthPixels * 0.78f).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        container.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        )
        messagesScroll?.post { messagesScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun onHeaderTouch(view: View, event: MotionEvent): Boolean {
        val params = overlayParams ?: return false
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                dragOrigin = DragOrigin(event.rawX.toInt(), event.rawY.toInt(), params.x, params.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val origin = dragOrigin ?: return false
                params.x = origin.windowX + event.rawX.toInt() - origin.touchX
                params.y = origin.windowY + event.rawY.toInt() - origin.touchY
                val viewToMove = overlayView ?: return false
                windowManager.updateViewLayout(viewToMove, params)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragOrigin = null
                return true
            }
        }
        return false
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        if (view.isAttachedToWindow) windowManager.removeView(view)
        overlayView = null
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingAssistantService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, NOTIFICATION_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_description))
            .setContentIntent(openIntent)
            .setOngoing(true)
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
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL,
            "Floating assistant",
            NotificationManager.IMPORTANCE_LOW
        )
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private data class DragOrigin(
        val touchX: Int,
        val touchY: Int,
        val windowX: Int,
        val windowY: Int
    )

    companion object {
        const val ACTION_SHOW = "com.daymark.companion.action.SHOW"
        const val ACTION_STOP = "com.daymark.companion.action.STOP"
        private const val NOTIFICATION_CHANNEL = "floating_assistant"
        private const val NOTIFICATION_ID = 5101
    }
}
