package com.example.miniapplock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.hypot

class PatternLockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface OnPatternListener {
        fun onPatternStarted()
        fun onPatternChanged(pattern: List<Int>)
        fun onPatternComplete(pattern: List<Int>)
        fun onPatternTooShort(pointCount: Int)
    }

    private val dots = Array(9) { PointF() }
    private val selected = BooleanArray(9)
    private val path = mutableListOf<Int>()
    private val current = PointF()

    private var dotRadius = 0f
    private var touchRadius = 0f
    private var isDrawing = false
    private var lastCompleteAt = 0L
    private var listener: OnPatternListener? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(4f)
        color = ContextCompat.getColor(context, R.color.accent)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dot_empty)
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.accent_dark)
    }

    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.accent)
    }

    init {
        setWillNotDraw(false)
        isClickable = true
    }

    fun setOnPatternListener(value: OnPatternListener?) {
        listener = value
    }

    fun clear() {
        path.clear()
        selected.fill(false)
        isDrawing = false
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)

        val side = minOf(width, height).toFloat()
        val inset = side * 0.14f
        val step = (side - inset * 2f) / 2f
        val left = (width - side) / 2f + inset
        val top = (height - side) / 2f + inset

        for (row in 0..2) {
            for (column in 0..2) {
                dots[row * 3 + column].set(left + column * step, top + row * step)
            }
        }

        dotRadius = side * 0.045f
        touchRadius = dotRadius * 2.4f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        for (index in 1 until path.size) {
            val from = dots[path[index - 1]]
            val to = dots[path[index]]
            canvas.drawLine(from.x, from.y, to.x, to.y, linePaint)
        }

        if (isDrawing && path.isNotEmpty()) {
            val last = dots[path.last()]
            canvas.drawLine(last.x, last.y, current.x, current.y, linePaint)
        }

        for (index in dots.indices) {
            val point = dots[index]
            val active = selected[index]
            canvas.drawCircle(point.x, point.y, dotRadius, if (active) activePaint else emptyPaint)
            if (active) {
                canvas.drawCircle(point.x, point.y, dotRadius * 0.32f, centerPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (SystemClock.elapsedRealtime() - lastCompleteAt < 600) {
                    return true
                }
                path.clear()
                selected.fill(false)
                isDrawing = true
                current.set(x, y)
                parent?.requestDisallowInterceptTouchEvent(true)
                hitTest(x, y).takeIf { it >= 0 }?.let { addPoint(it) }
                listener?.onPatternStarted()
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDrawing) return true
                current.set(x, y)
                hitTest(x, y).takeIf { it >= 0 }?.let { addPoint(it) }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!isDrawing) return true
                isDrawing = false
                parent?.requestDisallowInterceptTouchEvent(false)

                val result = path.toList()
                val now = SystemClock.elapsedRealtime()
                if (result.size < 4) {
                    listener?.onPatternTooShort(result.size)
                } else if (now - lastCompleteAt >= 600) {
                    lastCompleteAt = now
                    listener?.onPatternComplete(result)
                }
                clear()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isDrawing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                clear()
                return true
            }
        }

        return true
    }

    private fun addPoint(index: Int) {
        if (selected[index]) return
        selected[index] = true
        path.add(index)
        listener?.onPatternChanged(path.toList())
    }

    private fun hitTest(x: Float, y: Float): Int {
        var best = -1
        var bestDistance = touchRadius
        for (index in dots.indices) {
            if (selected[index]) continue
            val distance = hypot(x - dots[index].x, y - dots[index].y)
            if (distance <= bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return best
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    companion object {
        private const val COMPLETE_COOLDOWN_MS = 600L
    }
}