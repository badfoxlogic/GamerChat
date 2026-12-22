package com.rokkystudio.okgamerchat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Отображает уровень аудиосигнала вертикальными полосами в области предпросмотра записи.
 *
 * @param context Контекст интерфейса.
 * @param barColor Цвет полос звуковой волны.
 */
class AudioWaveformView(
    context: Context,
    barColor: Int
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = barColor
        style = Paint.Style.FILL
    }
    private val levels = ArrayList<Float>()
    private var isFinished = false

    /**
     * Добавляет уровень аудиосигнала в конец отображаемой звуковой волны.
     *
     * @param level Нормализованная амплитуда от 0 до 1.
     */
    fun addLevel(level: Float) {
        levels.add(level.coerceIn(MIN_LEVEL, 1f))

        if (levels.size > MAX_LEVELS) {
            levels.removeAt(0)
        }

        invalidate()
    }

    /**
     * Удаляет все накопленные уровни сигнала.
     */
    fun clear() {
        levels.clear()
        isFinished = false
        invalidate()
    }

    /**
     * Фиксирует записанную звуковую волну и отображает весь сигнал по ширине панели.
     */
    fun finish() {
        isFinished = true
        invalidate()
    }

    /**
     * Устанавливает цвет полос звуковой волны.
     *
     * @param color Цвет полос.
     */
    fun setBarColor(color: Int) {
        paint.color = color
        invalidate()
    }

    /**
     * Рисует прокручиваемую волну во время записи и полную сжатую волну после остановки.
     *
     * @param canvas Холст текущего кадра.
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val barWidth = density * BAR_WIDTH_DP
        val barSpacing = density * BAR_SPACING_DP
        val step = barWidth + barSpacing
        val visibleCount = (width / step).toInt().coerceAtLeast(1)
        val startIndex = if (isFinished) {
            0
        } else {
            (levels.size - visibleCount).coerceAtLeast(0)
        }
        val displayedCount = if (isFinished) {
            minOf(levels.size, visibleCount)
        } else {
            levels.size - startIndex
        }
        val centerY = height / 2f
        val maximumHeight = (height - density * VERTICAL_PADDING_DP * 2f).coerceAtLeast(0f)

        for (index in 0 until displayedCount) {
            val level = if (isFinished && levels.size > displayedCount) {
                val bucketStart = index * levels.size / displayedCount
                val bucketEnd = ((index + 1) * levels.size / displayedCount)
                    .coerceAtLeast(bucketStart + 1)
                    .coerceAtMost(levels.size)
                var maximumLevel = MIN_LEVEL

                for (levelIndex in bucketStart until bucketEnd) {
                    maximumLevel = maxOf(maximumLevel, levels[levelIndex])
                }

                maximumLevel
            } else {
                levels[startIndex + index]
            }
            val barHeight = (maximumHeight * level).coerceAtLeast(density * MIN_BAR_HEIGHT_DP)
            val left = index * step
            val top = centerY - barHeight / 2f
            val right = left + barWidth
            val bottom = centerY + barHeight / 2f

            canvas.drawRoundRect(
                RectF(left, top, right, bottom),
                barWidth / 2f,
                barWidth / 2f,
                paint
            )
        }
    }

    private val density: Float
        get() = resources.displayMetrics.density

    private companion object {
        const val BAR_WIDTH_DP = 2f
        const val BAR_SPACING_DP = 2f
        const val VERTICAL_PADDING_DP = 3f
        const val MIN_BAR_HEIGHT_DP = 3f
        const val MIN_LEVEL = 0.06f
        const val MAX_LEVELS = 15000
    }
}
