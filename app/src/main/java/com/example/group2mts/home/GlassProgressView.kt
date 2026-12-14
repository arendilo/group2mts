package com.example.group2mts.home

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.example.group2mts.R
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A plain glass that fills with today's drinks. Each drink is a flat layer of its own colour,
 * stacked in the order it was drunk, and the otter floats on the surface.
 * The glass has no outline: it is only a soft background shape.
 */
class GlassProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class Segment(val color: Int, val ml: Int)

    private var segments: List<Segment> = emptyList()
    private var goalMl = 2000
    private var shownFill = 0f
    private var fillAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val glassPath = Path()
    private val layerPath = Path()
    private val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.unit_track)
    }
    private val otter = ContextCompat.getDrawable(context, R.drawable.img_otter_swim)

    // With "Remove animations" on, everything stays still
    private val reduceMotion = Settings.Global.getFloat(
        context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
    ) == 0f

    private var cx = 0f
    private var glassTop = 0f
    private var glassBottom = 0f
    private var topHalf = 0f

    fun setData(items: List<Segment>, goal: Int) {
        // Neighbouring drinks of the same colour read better as one layer
        val merged = ArrayList<Segment>()
        for (s in items) {
            if (s.ml <= 0) continue
            val last = merged.lastOrNull()
            if (last != null && last.color == s.color) {
                merged[merged.size - 1] = Segment(s.color, last.ml + s.ml)
            } else {
                merged.add(s)
            }
        }
        val safeGoal = max(goal, 1)
        if (merged == segments && safeGoal == goalMl) return
        segments = merged
        goalMl = safeGoal

        val total = merged.sumOf { it.ml }
        contentDescription = String.format(Locale.US, "Today: %,d of %,d ml", total, safeGoal)

        val target = if (total == 0) 0f else min(total.toFloat() / safeGoal, 1f)
        fillAnimator?.cancel()
        if (reduceMotion) {
            shownFill = target
        } else {
            fillAnimator = ValueAnimator.ofFloat(shownFill, target).apply {
                duration = 700
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    shownFill = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        glassTop = dp(10f)
        glassBottom = h - dp(10f)
        topHalf = min(dp(92f), w / 2f - dp(8f))
        val bottomHalf = topHalf * 0.78f
        val r = dp(20f)
        glassPath.reset()
        glassPath.moveTo(cx - topHalf, glassTop)
        glassPath.lineTo(cx - bottomHalf, glassBottom - r)
        glassPath.quadTo(cx - bottomHalf, glassBottom, cx - bottomHalf + r, glassBottom)
        glassPath.lineTo(cx + bottomHalf - r, glassBottom)
        glassPath.quadTo(cx + bottomHalf, glassBottom, cx + bottomHalf, glassBottom - r)
        glassPath.lineTo(cx + topHalf, glassTop)
        glassPath.close()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) invalidate()
    }

    override fun onDetachedFromWindow() {
        fillAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        val t = if (reduceMotion) 0f else (SystemClock.uptimeMillis() % 1_000_000L) / 1000f
        val usable = glassBottom - glassTop

        canvas.drawPath(glassPath, glassPaint)

        val total = segments.sumOf { it.ml }
        // A very small drink still shows as a thin layer instead of nothing
        val fill = if (total > 0) max(shownFill, dp(6f) / usable) else 0f

        canvas.save()
        canvas.clipPath(glassPath)

        var surfaceY = glassBottom
        if (total > 0) {
            // Every layer runs from its own wavy top down to the bottom of the glass.
            // The top layer is drawn first and the lower ones over it, so there are no seams.
            var cum = total
            for (i in segments.indices.reversed()) {
                val y = glassBottom - (cum.toFloat() / total) * fill * usable
                if (i == segments.lastIndex) surfaceY = y
                layerPaint.color = segments[i].color
                buildWave(y, t * 1.1f + i * 1.9f)
                canvas.drawPath(layerPath, layerPaint)
                cum -= segments[i].ml
            }
        }
        canvas.restore()

        drawOtter(canvas, surfaceY, t, resting = total == 0)

        if (!reduceMotion && isShown) postInvalidateOnAnimation()
    }

    // A gentle sine wave along the top edge, filled down past the bottom of the glass
    private fun buildWave(y: Float, phase: Float) {
        val amp = dp(2.2f)
        val k = (2 * PI / (topHalf * 2f * 0.9f)).toFloat()
        val left = cx - topHalf - dp(4f)
        val right = cx + topHalf + dp(4f)
        val step = dp(3f)
        layerPath.reset()
        var x = left
        layerPath.moveTo(x, y + amp * sin(k * x + phase))
        while (x < right) {
            x = min(x + step, right)
            layerPath.lineTo(x, y + amp * sin(k * x + phase))
        }
        layerPath.lineTo(right, glassBottom + dp(4f))
        layerPath.lineTo(left, glassBottom + dp(4f))
        layerPath.close()
    }

    private fun drawOtter(canvas: Canvas, surfaceY: Float, t: Float, resting: Boolean) {
        val d = otter ?: return
        // Proportions of the artwork inside its PNG (the picture has transparent margins)
        val ow = dp(112f)
        val oh = ow * (320f / 326f)
        val contentH = oh * 0.572f
        val contentBottom = oh * 0.806f
        val contentCenterX = ow * 0.5475f

        // No drinks yet: the otter sits still on the bottom of the empty glass.
        // Otherwise it floats a little below the surface and bobs.
        val bob: Float
        val rot: Float
        var top: Float
        if (resting) {
            bob = 0f
            rot = 0f
            top = glassBottom - dp(3f) - contentBottom
        } else {
            bob = (sin(t * 2 * PI / 2.8) * dp(3f)).toFloat()
            rot = (sin(t * 2 * PI / 2.8 + 0.8) * 1.5).toFloat()
            val surface = min(surfaceY, glassBottom - contentH * 0.45f)
            top = surface + contentH * 0.22f - contentBottom + bob
        }
        top = max(top, dp(2f) - oh * 0.234f)
        val left = cx - contentCenterX

        d.setBounds(0, 0, ow.toInt(), oh.toInt())
        canvas.save()
        canvas.translate(left, top)
        canvas.rotate(rot, contentCenterX, oh * 0.52f)
        d.draw(canvas)
        canvas.restore()
    }
}