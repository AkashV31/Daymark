package com.daymark.companion

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONException
import org.json.JSONObject

/**
 * The floating chat window's view tree. Owns no networking or window state: the service
 * drives it and receives user intents through [Listener].
 */
@SuppressLint("ViewConstructor")
internal class ChatPanel(
    context: Context,
    private val palette: CompanionPalette,
    private val fonts: CompanionTypefaces,
    private val listener: Listener
) {
    interface Listener {
        fun onSend(prompt: String)
        fun onCancelRequest()
        fun onClear()
        fun onMinimize()
        fun onStop()
        fun onHeaderTouch(view: View, event: MotionEvent): Boolean
        fun onOutsideTouch()
        fun onResolveConfirmation(card: ConfirmationCard, approve: Boolean)
        fun onUndo(card: ConfirmationCard)
    }

    /** Handle to one confirmation card so the service can update it when Daymark answers. */
    inner class ConfirmationCard internal constructor(
        val confirmation: PendingConfirmation,
        private val statusText: TextView,
        private val actions: LinearLayout,
        private val progress: ProgressBar
    ) {
        fun showWorking() {
            actions.visibility = View.GONE
            progress.visibility = View.VISIBLE
        }

        fun showOutcome(message: String, isError: Boolean, offerUndo: Boolean) {
            progress.visibility = View.GONE
            statusText.visibility = View.VISIBLE
            statusText.text = message
            statusText.setTextColor(if (isError) palette.toolErrorInk else palette.mutedInk)
            actions.removeAllViews()
            if (offerUndo) {
                actions.addView(smallButton(context.getString(R.string.undo), primary = false) { listener.onUndo(this) })
                actions.visibility = View.VISIBLE
            } else {
                actions.visibility = View.GONE
            }
        }
    }

    private val context: Context = context
    private val messagesContainer: LinearLayout
    private val messagesScroll: ScrollView
    private val statusLabel: TextView
    private val sendButton: Button
    private val promptField: EditText
    private var starterRow: View? = null
    private var activeToolGroup: ToolDebugGroup? = null
    var isBusy: Boolean = false
        private set

    /** Root view to add to the WindowManager. Intercepts Back to minimize and outside taps. */
    val root: LinearLayout = object : LinearLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) listener.onMinimize()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                listener.onOutsideTouch()
                return true
            }
            return super.dispatchTouchEvent(event)
        }
    }

    init {
        root.apply {
            orientation = LinearLayout.VERTICAL
            background = palette.roundedBox(palette.canvas, palette.outline, dp(palette.radius(22)).toFloat(), dp(1))
            clipToOutline = true
            elevation = dp(10).toFloat()
            setPadding(dp(14), dp(8), dp(14), dp(12))
            isFocusableInTouchMode = true
        }

        // Drag handle pill
        root.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, dp(6))
            setOnTouchListener(listener::onHeaderTouch)
            addView(View(context).apply {
                background = palette.roundedBox(palette.outline, null, dp(2).toFloat(), 0)
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(4))
            })
        })

        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        header.addView(TextView(context).apply {
            text = context.getString(R.string.assistant_title)
            textSize = 19f
            typeface = fonts.display
            setTextColor(palette.ink)
            setPadding(dp(2), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            setOnTouchListener(listener::onHeaderTouch)
        })
        header.addView(headerIcon(R.drawable.ic_chat_new, R.string.new_chat) { listener.onClear() })
        header.addView(headerIcon(R.drawable.ic_chat_minimize, R.string.minimize) { listener.onMinimize() })
        header.addView(headerIcon(R.drawable.ic_chat_close, R.string.close_assistant, last = true) { listener.onStop() })
        root.addView(header)

        statusLabel = TextView(context).apply {
            text = context.getString(R.string.assistant_ready)
            textSize = 11.5f
            typeface = fonts.regular
            setTextColor(palette.mutedInk)
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        root.addView(statusLabel)
        root.addView(divider(bottomMargin = 0))

        messagesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(10), dp(2), dp(8))
        }
        messagesScroll = ScrollView(context).apply {
            isFillViewport = true
            addView(messagesContainer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(messagesScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(divider(bottomMargin = dp(8)))

        val composer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(16)).toFloat(), dp(1))
            setPadding(dp(10), dp(4), dp(6), dp(4))
        }
        promptField = EditText(context).apply {
            hint = context.getString(R.string.prompt_hint)
            setHintTextColor(palette.mutedInk)
            setTextColor(palette.ink)
            textSize = 14.5f
            typeface = fonts.regular
            background = null
            minHeight = dp(42)
            maxLines = 4
            setPadding(dp(4), dp(8), dp(8), dp(8))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND && !isBusy) {
                    submit()
                    true
                } else {
                    false
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        sendButton = Button(context).apply {
            text = context.getString(R.string.send)
            isAllCaps = false
            textSize = 13f
            typeface = fonts.semiBold
            setTextColor(palette.onPrimary)
            background = palette.roundedBox(palette.primary, null, dp(palette.radius(12)).toFloat(), 0)
            stateListAnimator = null
            minWidth = 0
            minimumWidth = 0
            minHeight = dp(38)
            minimumHeight = dp(38)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener { if (isBusy) listener.onCancelRequest() else submit() }
        }
        composer.addView(promptField)
        composer.addView(sendButton)
        root.addView(composer)
    }

    // ---- State -----------------------------------------------------------------------------

    fun setBusy(busy: Boolean) {
        isBusy = busy
        sendButton.text = context.getString(if (busy) R.string.cancel else R.string.send)
        if (!busy) activeToolGroup = null
    }

    fun setStatus(text: String) {
        statusLabel.text = text
    }

    fun focusPrompt() {
        promptField.requestFocus()
    }

    fun reset(greeting: String) {
        activeToolGroup = null
        messagesContainer.removeAllViews()
        starterRow = null
        setStatus(context.getString(R.string.assistant_ready))
        addAssistantMessage(greeting)
        addStarterChips()
    }

    private fun submit() {
        val prompt = promptField.text?.toString()?.trim().orEmpty()
        if (prompt.isBlank() || isBusy) return
        promptField.text?.clear()
        starterRow?.let(messagesContainer::removeView)
        starterRow = null
        activeToolGroup = null
        listener.onSend(prompt)
    }

    // ---- Messages --------------------------------------------------------------------------

    fun addUserMessage(text: String) = addMessageBubble(
        title = context.getString(R.string.user_label),
        body = text,
        fillColor = palette.userBubble,
        borderColor = palette.userBubbleBorder,
        gravity = Gravity.END
    )

    fun addAssistantMessage(text: String) = addMessageBubble(
        title = context.getString(R.string.assistant_label),
        body = formatAssistantText(text),
        fillColor = palette.assistantBubble,
        borderColor = palette.outline,
        gravity = Gravity.START
    )

    fun addToolExecution(execution: CompanionToolExecution) {
        val group = activeToolGroup ?: createToolDebugGroup().also { activeToolGroup = it }
        group.executions += execution
        val succeeded = ToolDebugSummary.isSuccessResult(execution.result)
        val entry = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(2))
        }
        entry.addView(TextView(context).apply {
            text = context.getString(R.string.tool_entry_header, if (succeeded) "✓" else "✕", execution.name)
            textSize = 12f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(if (succeeded) palette.toolSuccessInk else palette.toolErrorInk)
        })
        entry.addView(TextView(context).apply {
            text = context.getString(R.string.tool_result, formatJson(execution.arguments), formatJson(execution.result))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(palette.ink)
            setTextIsSelectable(true)
            setPadding(0, dp(2), 0, 0)
        })
        group.detailsContainer.addView(entry)
        updateToolDebugGroupHeader(group)
        scrollToBottom()
    }

    fun addConfirmation(confirmation: PendingConfirmation): ConfirmationCard {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = palette.roundedBox(palette.surface, palette.primary, dp(palette.radius(14)).toFloat(), dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        card.addView(TextView(context).apply {
            text = context.getString(R.string.needs_your_ok).uppercase()
            textSize = 10.5f
            letterSpacing = 0.08f
            typeface = fonts.semiBold
            setTextColor(palette.primary)
        })
        card.addView(TextView(context).apply {
            text = confirmation.summary
            textSize = 14f
            typeface = fonts.regular
            setTextColor(palette.ink)
            setPadding(0, dp(4), 0, dp(8))
        })
        val status = TextView(context).apply {
            textSize = 12.5f
            typeface = fonts.regular
            visibility = View.GONE
        }
        val progress = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        card.addView(status)
        card.addView(progress)
        card.addView(actions)
        val handle = ConfirmationCard(confirmation, status, actions, progress)
        actions.addView(smallButton(context.getString(R.string.confirm), primary = true) {
            listener.onResolveConfirmation(handle, approve = true)
        })
        actions.addView(smallButton(context.getString(R.string.cancel), primary = false) {
            listener.onResolveConfirmation(handle, approve = false)
        })
        addRow(card, Gravity.START)
        return handle
    }

    fun addStarterChips() {
        starterRow?.let(messagesContainer::removeView)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(8))
        }
        listOf(R.string.prompt_chip_today, R.string.prompt_chip_week).forEach { labelRes ->
            row.addView(starterChip(context.getString(labelRes)) {
                promptField.setText(context.getString(labelRes))
                submit()
            }, chipParams())
        }
        row.addView(starterChip(context.getString(R.string.prompt_chip_add).trim()) {
            promptField.setText(context.getString(R.string.prompt_chip_add))
            promptField.setSelection(promptField.text?.length ?: 0)
            promptField.requestFocus()
        })
        messagesContainer.addView(row)
        animateEntrance(row)
        starterRow = row
    }

    // ---- View helpers ----------------------------------------------------------------------

    private fun addMessageBubble(title: String, body: CharSequence, fillColor: Int, borderColor: Int, gravity: Int) {
        val bubble = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = palette.roundedBox(fillColor, borderColor, dp(palette.radius(16)).toFloat(), dp(1))
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        bubble.addView(TextView(context).apply {
            text = title.uppercase()
            textSize = 10.5f
            letterSpacing = 0.08f
            typeface = fonts.semiBold
            setTextColor(if (gravity == Gravity.START) palette.primary else palette.mutedInk)
        })
        bubble.addView(TextView(context).apply {
            text = body
            textSize = 14f
            typeface = fonts.regular
            setLineSpacing(dp(2).toFloat(), 1f)
            setTextColor(palette.ink)
            setTextIsSelectable(true)
            setPadding(0, dp(4), 0, 0)
        })
        addRow(bubble, gravity)
    }

    private fun addRow(content: View, gravity: Int) {
        val row = LinearLayout(context).apply {
            this.gravity = gravity
            addView(content, LinearLayout.LayoutParams((context.resources.displayMetrics.widthPixels * 0.72f).toInt().coerceAtMost(dp(320)), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        messagesContainer.addView(
            row,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        )
        animateEntrance(row)
        scrollToBottom()
    }

    private fun createToolDebugGroup(): ToolDebugGroup {
        lateinit var group: ToolDebugGroup
        val cardBackground = palette.roundedBox(palette.toolSuccessBg, palette.toolSuccessBorder, dp(palette.radius(12)).toFloat(), dp(1))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground
            setPadding(dp(11), dp(6), dp(11), dp(6))
        }
        val header = TextView(context).apply {
            textSize = 12f
            typeface = fonts.medium
            setTextColor(palette.toolSuccessInk)
            minHeight = dp(30)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                group.expanded = !group.expanded
                if (group.expanded) {
                    group.detailsContainer.visibility = View.VISIBLE
                    group.detailsContainer.alpha = 0f
                    group.detailsContainer.animate().alpha(1f).setDuration(ITEM_ANIM_MS).setInterpolator(DecelerateInterpolator()).start()
                } else {
                    group.detailsContainer.animate().cancel()
                    group.detailsContainer.visibility = View.GONE
                }
                updateToolDebugGroupHeader(group)
            }
        }
        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        card.addView(header)
        card.addView(details)
        addRow(card, Gravity.START)
        group = ToolDebugGroup(cardBackground, header, details)
        return group
    }

    private fun updateToolDebugGroupHeader(group: ToolDebugGroup) {
        val hasFailures = group.executions.any { !ToolDebugSummary.isSuccessResult(it.result) && PendingConfirmation.from(it.result) == null }
        group.background.setColor(if (hasFailures) palette.toolErrorBg else palette.toolSuccessBg)
        group.background.setStroke(dp(1), if (hasFailures) palette.toolErrorBorder else palette.toolSuccessBorder)
        group.headerView.setTextColor(if (hasFailures) palette.toolErrorInk else palette.toolSuccessInk)
        val actionLabel = context.getString(if (group.expanded) R.string.tool_debug_hide else R.string.tool_debug_show)
        group.headerView.text = ToolDebugSummary.formatHeader(group.executions, group.expanded, actionLabel)
    }

    /** A 40dp round icon button; the label is read by TalkBack and shown on long-press. */
    private fun headerIcon(iconRes: Int, labelRes: Int, last: Boolean = false, onClick: () -> Unit) =
        android.widget.ImageButton(context).apply {
            setImageResource(iconRes)
            imageTintList = android.content.res.ColorStateList.valueOf(palette.mutedInk)
            background = palette.roundedBox(palette.surfaceVariant, null, dp(20).toFloat(), 0)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            val label = context.getString(labelRes)
            contentDescription = label
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) tooltipText = label
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { if (!last) marginEnd = dp(6) }
        }

    private fun smallButton(label: String, primary: Boolean, onClick: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        textSize = 12.5f
        typeface = fonts.semiBold
        setTextColor(if (primary) palette.onPrimary else palette.ink)
        background = if (primary) palette.roundedBox(palette.primary, null, dp(palette.radius(10)).toFloat(), 0)
        else palette.roundedBox(palette.surfaceVariant, palette.outline, dp(palette.radius(10)).toFloat(), dp(1))
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = dp(34)
        minimumHeight = dp(34)
        setPadding(dp(14), dp(4), dp(14), dp(4))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(8) }
    }

    private fun starterChip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 12f
        typeface = fonts.medium
        setTextColor(palette.primary)
        background = palette.roundedBox(palette.surface, palette.outline, dp(palette.radius(18)).toFloat(), dp(1))
        setPadding(dp(11), dp(7), dp(11), dp(7))
        setOnClickListener { onClick() }
    }

    private fun chipParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { marginEnd = dp(6) }

    private fun divider(bottomMargin: Int) = View(context).apply {
        setBackgroundColor(palette.outline)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { this.bottomMargin = bottomMargin }
    }

    private fun animateEntrance(view: View) {
        view.alpha = 0f
        view.translationY = dp(6).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(ITEM_ANIM_MS).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun scrollToBottom() {
        messagesScroll.post { messagesScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun formatJson(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "{}"
        return try {
            JSONObject(trimmed).toString(2)
        } catch (_: JSONException) {
            raw
        }
    }

    private fun formatAssistantText(raw: String): CharSequence {
        val normalized = ToolDebugSummary.normalizeBulletLines(raw.trim())
        val builder = SpannableStringBuilder()
        var index = 0
        while (index < normalized.length) {
            val open = normalized.indexOf("**", index)
            if (open < 0) {
                builder.append(normalized.substring(index))
                break
            }
            val close = normalized.indexOf("**", open + 2)
            if (close < 0) {
                builder.append(normalized.substring(index))
                break
            }
            builder.append(normalized.substring(index, open))
            val start = builder.length
            builder.append(normalized.substring(open + 2, close))
            if (builder.length > start) {
                builder.setSpan(StyleSpan(Typeface.BOLD), start, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            index = close + 2
        }
        return builder
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private data class ToolDebugGroup(
        val background: GradientDrawable,
        val headerView: TextView,
        val detailsContainer: LinearLayout,
        val executions: MutableList<CompanionToolExecution> = mutableListOf(),
        var expanded: Boolean = false
    )

    private companion object {
        const val ITEM_ANIM_MS = 150L
    }
}
