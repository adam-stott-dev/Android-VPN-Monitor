package io.github.adamstottdev.vpnmonitor.display

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.RoundedCorner
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.adamstottdev.vpnmonitor.R
import io.github.adamstottdev.vpnmonitor.vpn.VpnState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a [Look]. It runs its own clock for flashing and pulsing, because many TV
 * owners turn Android's animations off to speed the TV up.
 */
@SuppressLint("ViewConstructor")
class StatusView(context: Context, private val onClose: () -> Unit) : View(context) {
    private var look = Look.default(VpnState.CONNECTED)
    private var state = VpnState.CONNECTED
    private var startedAt = SystemClock.uptimeMillis()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val path = Path()
    private val rect = RectF()
    private val nextFrame = Runnable { invalidate() }

    private val message: String
        get() = look.text.ifBlank {
            context.getString(if (state == VpnState.CONNECTED) R.string.vpn_connected else R.string.vpn_disconnected)
        }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun show(look: Look, state: VpnState) {
        if (look == this.look && state == this.state) return
        if (look.motion != this.look.motion || look.cycleMs != this.look.cycleMs || state != this.state) {
            startedAt = SystemClock.uptimeMillis()
        }
        this.look = look
        this.state = state
        contentDescription = message
        invalidate()
    }

    /** The window size this look needs, or null for the whole screen. */
    fun windowSize(look: Look, state: VpnState, shortSide: Int): Pair<Int, Int>? {
        val h = max(6, (shortSide * look.size / 1000f).roundToInt())
        return when (look.style) {
            Style.DOT -> h to h
            Style.LABEL -> {
                show(look, state)
                val height = (h * LABEL_SCALE).roundToInt()
                text.textSize = height * 0.5f
                (height * 1.55f + text.measureText(message)).roundToInt() to height
            }
            else -> null
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(nextFrame)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val elapsed = SystemClock.uptimeMillis() - startedAt
        val level = look.motion.level(elapsed, look.cycleMs)
        val opacity = look.opacityPercent / 100f
        when (look.style) {
            Style.DOT -> drawDot(canvas, level * opacity)
            Style.LABEL -> drawLabel(canvas, level, opacity)
            Style.BORDER -> drawBorder(canvas, level * opacity)
            Style.FULLSCREEN -> drawFullScreen(canvas, level, opacity)
            Style.NONE -> Unit
        }
        removeCallbacks(nextFrame)
        look.motion.nextFrameIn(elapsed, look.cycleMs)?.let { postDelayed(nextFrame, it) }
    }

    private fun tint(alpha: Float, color: Int = look.color) =
        ColorUtils.setAlphaComponent(color, (alpha * 255).roundToInt().coerceIn(0, 255))

    private fun drawDot(canvas: Canvas, alpha: Float) = drawMark(canvas, width / 2f, height / 2f, min(width, height) / 2f, alpha)

    private fun drawMark(canvas: Canvas, cx: Float, cy: Float, r: Float, alpha: Float) {
        fill.color = tint(alpha)
        when (look.shape) {
            Shape.CIRCLE -> canvas.drawCircle(cx, cy, r, fill)
            Shape.SQUARE -> canvas.drawRect(cx - r, cy - r, cx + r, cy + r, fill)
            Shape.RING -> {
                line.color = tint(alpha)
                line.strokeWidth = r * 0.4f
                canvas.drawCircle(cx, cy, r * 0.8f, line)
            }
        }
    }

    /** The words stay readable while the mark beside them flashes. */
    private fun drawLabel(canvas: Canvas, level: Float, opacity: Float) {
        val h = height.toFloat()
        rect.set(0f, 0f, width.toFloat(), h)
        fill.color = tint(0.8f * opacity, Color.BLACK)
        canvas.drawRoundRect(rect, h / 2, h / 2, fill)
        drawMark(canvas, h * 0.55f, h / 2, h * 0.22f, level * opacity)
        text.textSize = h * 0.5f
        text.textAlign = Paint.Align.LEFT
        text.color = tint(opacity, Color.WHITE)
        canvas.drawText(message, h * 1.0f, h / 2 - (text.ascent() + text.descent()) / 2, text)
    }

    private fun drawBorder(canvas: Canvas, alpha: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        val t = max(2f, min(w, h) * look.thickness / 1000f)
        val r = max(0f, screenCornerRadius() - t)
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, w, h, Path.Direction.CW)
        rect.set(t, t, w - t, h - t)
        path.addRoundRect(rect, r, r, Path.Direction.CW)
        fill.color = tint(alpha)
        canvas.drawPath(path, fill)
    }

    /** So the border follows a phone's rounded screen instead of being cut off by it. */
    private fun screenCornerRadius(): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
        return rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
    }

    private fun drawFullScreen(canvas: Canvas, level: Float, opacity: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        val unit = min(w, h)
        // Dims rather than vanishing, so a flash isn't a full-screen strobe.
        val dimmed = ColorUtils.blendARGB(Color.BLACK, look.color, 0.55f + 0.45f * level)
        canvas.drawColor(tint(opacity, dimmed))

        val ink = if (ColorUtils.calculateLuminance(look.color) > 0.4) Color.BLACK else Color.WHITE
        drawShield(canvas, w / 2, h / 2 - unit * 0.14f, unit * 0.15f, ink)

        text.textAlign = Paint.Align.CENTER
        text.color = ink
        text.textSize = unit * 0.085f
        val widest = w * 0.9f
        val measured = text.measureText(message)
        if (measured > widest) text.textSize *= widest / measured
        canvas.drawText(message, w / 2, h / 2 + unit * 0.17f, text)

        val hint = context.getString(R.string.fullscreen_close)
        text.color = ColorUtils.setAlphaComponent(ink, 0xCC)
        text.textSize = unit * 0.034f
        canvas.drawText(hint, w / 2, h / 2 + unit * 0.26f, text)
    }

    /** A shield with a tick or a cross, so the meaning doesn't rest on colour alone. */
    private fun drawShield(canvas: Canvas, cx: Float, cy: Float, r: Float, ink: Int) {
        line.color = ink
        line.strokeWidth = r * 0.13f
        line.strokeJoin = Paint.Join.ROUND
        line.strokeCap = Paint.Cap.ROUND
        path.reset()
        path.moveTo(cx, cy - r)
        path.lineTo(cx + r * 0.8f, cy - r * 0.68f)
        path.lineTo(cx + r * 0.8f, cy)
        path.cubicTo(cx + r * 0.8f, cy + r * 0.5f, cx + r * 0.42f, cy + r * 0.84f, cx, cy + r)
        path.cubicTo(cx - r * 0.42f, cy + r * 0.84f, cx - r * 0.8f, cy + r * 0.5f, cx - r * 0.8f, cy)
        path.lineTo(cx - r * 0.8f, cy - r * 0.68f)
        path.close()
        if (state == VpnState.CONNECTED) {
            path.moveTo(cx - r * 0.34f, cy)
            path.lineTo(cx - r * 0.08f, cy + r * 0.27f)
            path.lineTo(cx + r * 0.36f, cy - r * 0.25f)
        } else {
            path.moveTo(cx - r * 0.28f, cy - r * 0.28f)
            path.lineTo(cx + r * 0.28f, cy + r * 0.28f)
            path.moveTo(cx + r * 0.28f, cy - r * 0.28f)
            path.lineTo(cx - r * 0.28f, cy + r * 0.28f)
        }
        canvas.drawPath(path, line)
        line.strokeCap = Paint.Cap.BUTT
    }

    // Only the full-screen message can receive these; the other styles let everything through.

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode !in CLOSE_KEYS) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onClose()
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) onClose()
        return true
    }

    private companion object {
        /** A label needs more height than a dot of the same "size" to be readable. */
        const val LABEL_SCALE = 1.6f
        val CLOSE_KEYS = setOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        )
    }
}
