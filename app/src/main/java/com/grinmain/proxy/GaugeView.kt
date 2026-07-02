package com.grinmain.proxy

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.*

class GaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var pingMs: Float = -1f
    private val maxMs = 500f

    // paints
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 24f
        strokeCap = Paint.Cap.ROUND
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeCap = Paint.Cap.ROUND
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.parseColor("#888EA0")
    }

    fun setPing(ms: Long) {
        pingMs = if (ms < 0) -1f else ms.toFloat().coerceIn(0f, maxMs)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height * 0.75f
        val radius = (width.coerceAtMost(height * 2) / 2f) * 0.80f
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        // background arc zones (dim)
        val zones = listOf(
            Triple(0f, 100f, Color.parseColor("#3DDC84")),
            Triple(100f, 250f, Color.parseColor("#FFC107")),
            Triple(250f, 500f, Color.parseColor("#FF5252"))
        )
        for ((start, end, color) in zones) {
            arcPaint.color = Color.argb(50, Color.red(color), Color.green(color), Color.blue(color))
            val sa = 180f + (start / maxMs) * 180f
            val sw = ((end - start) / maxMs) * 180f
            canvas.drawArc(oval, sa, sw, false, arcPaint)
        }

        // filled arc + needle if we have a ping
        if (pingMs >= 0f) {
            val frac = pingMs / maxMs
            val color = when {
                pingMs < 100f -> Color.parseColor("#3DDC84")
                pingMs < 250f -> Color.parseColor("#FFC107")
                else -> Color.parseColor("#FF5252")
            }
            arcPaint.color = color
            canvas.drawArc(oval, 180f, frac * 180f, false, arcPaint)

            // needle
            val angle = Math.toRadians(180.0 + frac * 180.0)
            val nx = (cx + (radius - 12f) * cos(angle)).toFloat()
            val ny = (cy + (radius - 12f) * sin(angle)).toFloat()
            needlePaint.color = color
            canvas.drawLine(cx, cy, nx, ny, needlePaint)
        }

        // center dot
        val dotP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, 7f, dotP)

        // value text
        valuePaint.textSize = radius * 0.42f
        val valText = if (pingMs < 0f) "—" else "${pingMs.toInt()}"
        canvas.drawText(valText, cx, cy - radius * 0.10f, valuePaint)

        labelPaint.textSize = radius * 0.20f
        canvas.drawText("ms", cx, cy + radius * 0.14f, labelPaint)

        // tick labels: 0, 250, 500
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#555D70"); textAlign = Paint.Align.CENTER
        }
        tickPaint.textSize = radius * 0.16f
        for (ms in listOf(0f, 250f, 500f)) {
            val a = Math.toRadians(180.0 + (ms / maxMs) * 180.0)
            val tx = (cx + (radius + 18f) * cos(a)).toFloat()
            val ty = (cy + (radius + 18f) * sin(a)).toFloat() + 4f
            canvas.drawText("${ms.toInt()}", tx, ty, tickPaint)
        }
    }
}
