package com.daymark.companion

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * Round launcher bubble: accent disc with a glyph, an unread dot, and a spinning ring while a
 * request is running. Touch handling lives in the service, which owns the window.
 */
@SuppressLint("ViewConstructor")
internal class BubbleView(
    context: Context,
    private val palette: CompanionPalette,
    fonts: CompanionTypefaces
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val ring = RingView(context, palette.primary)
    private val badge = View(context).apply {
        background = palette.roundedBox(palette.toolErrorInk, palette.canvas, dp(6f), dp(2f).toInt())
        visibility = GONE
    }

    init {
        val size = BUBBLE_DP.dp()
        clipChildren = false
        addView(ring, LayoutParams(size, size, Gravity.CENTER))
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_companion_orb)
            scaleType = ImageView.ScaleType.FIT_CENTER
            outlineProvider = ViewOutlineProvider.BACKGROUND
            background = palette.roundedBox(palette.canvas, palette.canvas, (DISC_DP / 2f).dp().toFloat(), dp(2f).toInt())
            setPadding(dp(2f).toInt(), dp(2f).toInt(), dp(2f).toInt(), dp(2f).toInt())
            // Keep the shadow inside the 60dp window; a larger one is clipped into a visible box.
            elevation = dp(3f)
        }, LayoutParams(DISC_DP.dp(), DISC_DP.dp(), Gravity.CENTER))
        addView(badge, LayoutParams(12.dp(), 12.dp(), Gravity.TOP or Gravity.END).apply {
            topMargin = 4.dp()
            marginEnd = 4.dp()
        })
        contentDescription = context.getString(R.string.bubble_description)
    }

    fun setUnread(unread: Boolean) {
        badge.visibility = if (unread) VISIBLE else GONE
    }

    fun setBusy(busy: Boolean) = ring.setSpinning(busy)

    private fun Int.dp(): Int = (this * density).toInt()
    private fun Float.dp(): Int = (this * density).toInt()
    private fun dp(value: Float): Float = value * density

    companion object {
        const val BUBBLE_DP = 60
        private const val DISC_DP = 50
    }
}

/** Thin accent strip on the screen border; its window is wider than the visible strip for touch. */
@SuppressLint("ViewConstructor")
internal class EdgeHandleView(
    context: Context,
    private val palette: CompanionPalette
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val strip = View(context)
    private var pulse: ValueAnimator? = null
    private var unread = false

    init {
        contentDescription = context.getString(R.string.edge_description)
        addView(strip)
        setSide(EdgeSide.RIGHT)
        render()
    }

    fun setSide(side: EdgeSide) {
        strip.layoutParams = LayoutParams((STRIP_DP * density).toInt(), LayoutParams.MATCH_PARENT,
            if (side == EdgeSide.LEFT) Gravity.START else Gravity.END)
        strip.background = palette.roundedBox(palette.primary, null, STRIP_DP * density, 0)
        requestLayout()
    }

    fun setUnread(value: Boolean) {
        unread = value
        render()
    }

    fun setBusy(busy: Boolean) {
        pulse?.cancel()
        pulse = null
        if (busy) {
            pulse = ValueAnimator.ofFloat(1f, 0.35f).apply {
                duration = 700
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { strip.alpha = it.animatedValue as Float }
                start()
            }
        } else {
            render()
        }
    }

    private fun render() {
        // Idle strip is subtle; unread replies make it fully opaque.
        strip.alpha = if (unread) 1f else 0.55f
    }

    override fun onDetachedFromWindow() {
        pulse?.cancel()
        super.onDetachedFromWindow()
    }

    companion object {
        const val STRIP_DP = 5f
        const val TOUCH_WIDTH_DP = 22
        const val HEIGHT_DP = 84
    }
}

/** Bottom-centre "drop here to close" target shown while dragging the bubble. */
@SuppressLint("ViewConstructor")
internal class DismissTargetView(
    context: Context,
    private val palette: CompanionPalette
) : TextView(context) {
    init {
        text = "✕"
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(palette.ink)
        setHighlighted(false)
    }

    fun setHighlighted(highlighted: Boolean) {
        val density = resources.displayMetrics.density
        background = palette.roundedBox(
            if (highlighted) palette.toolErrorBg else palette.surface,
            if (highlighted) palette.toolErrorInk else palette.outline,
            SIZE_DP * density / 2f,
            (2 * density).toInt()
        )
        animate().scaleX(if (highlighted) 1.18f else 1f).scaleY(if (highlighted) 1.18f else 1f).setDuration(90).start()
    }

    companion object {
        const val SIZE_DP = 56
        const val BOTTOM_OFFSET_DP = 96
    }
}

/** Arc that spins around the bubble while a request is in flight. */
internal class RingView(context: Context, color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        this.color = color
    }
    private val bounds = RectF()
    private var spinner: ValueAnimator? = null
    private var sweepStart = 0f

    fun setSpinning(spinning: Boolean) {
        spinner?.cancel()
        spinner = null
        visibility = if (spinning) VISIBLE else INVISIBLE
        if (spinning) {
            spinner = ValueAnimator.ofFloat(0f, 360f).apply {
                duration = 900
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    sweepStart = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    init {
        visibility = INVISIBLE
    }

    override fun onDraw(canvas: Canvas) {
        val inset = paint.strokeWidth
        bounds.set(inset, inset, width - inset, height - inset)
        canvas.drawArc(bounds, sweepStart, 110f, false, paint)
    }

    override fun onDetachedFromWindow() {
        spinner?.cancel()
        super.onDetachedFromWindow()
    }
}
