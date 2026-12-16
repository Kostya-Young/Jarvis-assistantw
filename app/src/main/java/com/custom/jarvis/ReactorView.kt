package com.custom.jarvis

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

class ReactorView(context: Context) : View(context) {

    enum class ThemeStyle(val title: String, val primary: Int, val secondary: Int, val bg: Int, val card: Int) {
        CARBON_SILVER("Карбон / Серебро (как на фото)", Color.parseColor("#E0E6ED"), Color.parseColor("#4B5563"), Color.parseColor("#08080A"), Color.parseColor("#121316")),
        ARC_BLUE("Arc-Реактор (Неон Голубой)", Color.parseColor("#00E5FF"), Color.parseColor("#1E88E5"), Color.parseColor("#070B12"), Color.parseColor("#101826")),
        MARK_GOLD("Mark-42 (Золото / Красный)", Color.parseColor("#FFB300"), Color.parseColor("#E53935"), Color.parseColor("#100808"), Color.parseColor("#1C1010")),
        MATRIX_GREEN("Матрица (Изумруд)", Color.parseColor("#00E676"), Color.parseColor("#00897B"), Color.parseColor("#06100A"), Color.parseColor("#0E1F15"))
    }

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    var currentTheme = ThemeStyle.CARBON_SILVER
        set(value) {
            field = value
            invalidate()
        }

    var currentState = State.IDLE
        set(value) {
            field = value
            invalidate()
        }

    private var phase = 0f

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3.5f
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 4000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val speed = when (currentState) {
                State.IDLE -> 2f
                State.LISTENING -> 6f
                State.THINKING -> 9f
                State.SPEAKING -> 7f
            }
            phase = (phase + speed) % 360f
            invalidate()
        }
    }

    init {
        animator.start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(cx, cy) * 0.85f
        if (maxR <= 0f) return

        val primary = currentTheme.primary
        val pulse = (sin(Math.toRadians(phase.toDouble())).toFloat() + 1f) / 2f

        // Концентрические тонкие кольца (как на референсе)
        ringPaint.color = primary
        ringPaint.strokeWidth = 2f
        ringPaint.alpha = 45
        canvas.drawCircle(cx, cy, maxR, ringPaint)

        ringPaint.alpha = 85
        canvas.drawCircle(cx, cy, maxR * 0.78f, ringPaint)

        ringPaint.strokeWidth = 3f
        ringPaint.alpha = 150
        canvas.drawCircle(cx, cy, maxR * 0.56f, ringPaint)

        // Вращающаяся дуга активности
        ringPaint.strokeWidth = 4.5f
        ringPaint.alpha = 230
        val arcR = maxR * 0.67f
        val rect = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        canvas.drawArc(rect, phase, 75f, false, ringPaint)
        canvas.drawArc(rect, phase + 180f, 75f, false, ringPaint)

        // Горизонтальная звуковая волна через центр (как на скриншоте)
        wavePaint.color = primary
        wavePaint.alpha = 160
        val wavePath = Path()
        val waveWidth = width * 0.88f
        val startX = (width - waveWidth) / 2f
        val amp = when (currentState) {
            State.IDLE -> 5f + pulse * 4f
            State.LISTENING -> 18f + pulse * 14f
            State.THINKING -> 12f + pulse * 10f
            State.SPEAKING -> 22f + pulse * 16f
        }

        var x = 0f
        while (x <= waveWidth) {
            val norm = (x / waveWidth) * 2f - 1f // -1..1
            val envelope = (1f - norm * norm).coerceAtLeast(0f)
            val yOffset = sin(Math.toRadians((x * 1.4f + phase * 3f).toDouble())).toFloat() * amp * envelope
            if (x == 0f) {
                wavePath.moveTo(startX + x, cy + yOffset)
            } else {
                wavePath.lineTo(startX + x, cy + yOffset)
            }
            x += 6f
        }
        canvas.drawPath(wavePath, wavePaint)

        // Центральная яркая точка
        dotPaint.color = primary
        dotPaint.alpha = 240
        canvas.drawCircle(cx, cy, 7f + pulse * 2.5f, dotPaint)
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }
}
