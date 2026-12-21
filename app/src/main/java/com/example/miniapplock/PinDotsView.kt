package com.example.miniapplock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

class PinDotsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var total = 4
    private var filled = 0
    private var showMode: String = "pin" // "pin" or "pattern"

    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = ContextCompat.getColor(context, R.color.dot_empty)
    }

    private val filledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.accent)
    }

    init {
        setWillNotDraw(false)
    }

    fun configure(totalDots: Int, filledDots: Int, mode: String = "pin") {
        total = totalDots.coerceIn(4, 8)
        filled = filledDots.coerceIn(0, total)
        showMode = mode
        invalidate()
    }

    fun setMode(mode: String) {
        showMode = mode
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val count = total.coerceAtLeast(1)
        val size = minOf(width, height)
        val radius = size * 0.13f
        val spacing = (size - radius * 2.5f) / (count - 1)
        val startX = (width - spacing * (count - 1)) / 2f
        val startY = height / 2f

        for (index in 0 until count) {
            val x = startX + spacing * index
            canvas.drawCircle(x, startY, radius, if (index < filled) filledPaint else emptyPaint)

            // Draw number inside dot for PIN mode
            if (showMode == "pin" && index < 10) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = radius * 1.8f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText((index + 1).toString(), x, startY + radius * 0.3f, paint)
            }
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}