package com.custom.jarvis

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

class ReactorView(context: Context) : View(context) {

    enum class ThemeStyle(val title: String, val primary: Int, val secondary: Int, val bg: Int, val card: Int) {
        ARC_BLUE("Arc-Реактор (Голубой)", Color.parseColor("#00E5FF"), Color.parseColor("#1E88E5"), Color.parseColor("#070B12"), Color.parseColor("#101826")),
        MARK_GOLD("Mark-42 (Золото / Красный)", Color.parseColor("#FFB300"), Color.parseColor("#E53935"), Color.parseColor("#120909"), Color.parseColor("#211111")),
        MATRIX_GREEN("Матрица (Изумруд)", Color.parseColor("#00E676"), Color.parseColor("#00897B"), Color.parseColor("#06110B"), Color.parseColor("#0E2217"))
    }

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    var currentTheme = ThemeStyle.ARC_BLUE
        set(value) {
            field = value
            updateColors()
            invalidate()
        }

    var currentState = State.IDLE
        set(value) {
            field = value
            invalidate()
        }

    private var angle = 0f
    private var pulse = 0f

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val speed = when (currentState) {
                State.IDLE -> 1f
                State.LISTENING -> 2.5f
                State.THINKING -> 4f
                State.SPEAKING -> 2f
            }
            angle = (angle + speed) % 360f
            pulse = (sin(Math.toRadians((angle * 4).toDouble())).toFloat() + 1f) / 2f
            invalidate()
        }
    }

    init {
        updateColors()
        animator.start()
    }

    private fun updateColors() {
        corePaint.color = currentTheme.primary
        ringPaint.color = currentTheme.primary
        glowPaint.color = currentTheme.secondary
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(cx, cy) * 0.88f
        if (maxR <= 0f) return

        // Мягкое фоновое свечение
        glowPaint.alpha = (40 + pulse * 45).toInt()
        val extraPulse = if (currentState == State.LISTENING || currentState == State.SPEAKING) pulse * 14f else pulse * 5f
        canvas.drawCircle(cx, cy, maxR * 0.65f + extraPulse, glowPaint)

        // Внешнее прерывистое кольцо
        ringPaint.strokeWidth = 5f
        ringPaint.alpha = 180
        val rect1 = RectF(cx - maxR, cy - maxR, cx + maxR, cy + maxR)
        for (i in 0 until 6) {
            canvas.drawArc(rect1, angle + i * 60f, 38f, false, ringPaint)
        }

        // Среднее кольцо (вращается в обратную сторону)
        ringPaint.strokeWidth = 8f
        ringPaint.alpha = 230
        val r2 = maxR * 0.74f
        val rect2 = RectF(cx - r2, cy - r2, cx + r2, cy + r2)
        for (i in 0 until 3) {
            canvas.drawArc(rect2, -angle * 1.5f + i * 120f, 85f, false, ringPaint)
        }

        // Внутреннее тонкое кольцо с делениями
        ringPaint.strokeWidth = 3f
        ringPaint.alpha = 150
        val r3 = maxR * 0.52f
        canvas.drawCircle(cx, cy, r3, ringPaint)
        for (i in 0 until 12) {
            val rad = Math.toRadians((angle * 0.5f + i * 30f).toDouble())
            val x1 = cx + cos(rad).toFloat() * (r3 - 8f)
            val y1 = cy + sin(rad).toFloat() * (r3 - 8f)
            val x2 = cx + cos(rad).toFloat() * (r3 + 8f)
            val y2 = cy + sin(rad).toFloat() * (r3 + 8f)
            canvas.drawLine(x1, y1, x2, y2, ringPaint)
        }

        // Центральное ядро
        corePaint.alpha = 220
        val coreR = maxR * 0.28f + (extraPulse * 0.4f)
        canvas.drawCircle(cx, cy, coreR, corePaint)

        corePaint.color = Color.WHITE
        corePaint.alpha = (160 + pulse * 95).toInt()
        canvas.drawCircle(cx, cy, coreR * 0.48f, corePaint)
        corePaint.color = currentTheme.primary
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
