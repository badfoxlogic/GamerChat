package com.rokkystudio.okgamerchat

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Отображает GIF-файл как анимируемый Android Drawable с пропорциональным масштабированием.
 *
 * Movie декодирует кадры GIF на всех поддерживаемых проектом версиях Android.
 *
 * @property movie Декодированная последовательность кадров GIF.
 * @property onInvalidate Действие для перерисовки владельца Drawable, включая TextView с inline-смайлом.
 * @property pixelated Признак отрисовки кадров без фильтрации пикселей.
 */
class AnimatedGifDrawable(
    private val movie: Movie,
    private val onInvalidate: (() -> Unit)? = null,
    private val pixelated: Boolean = false
) : Drawable(), Animatable {

    private val paint = Paint(
        if (pixelated) 0 else Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
    )
    private val frameHandler = Handler(Looper.getMainLooper())
    private var startedAt = 0L
    private var running = false

    private val frameRunnable: Runnable = object : Runnable {
        /**
         * Обновляет текущий кадр GIF и планирует следующий шаг анимации.
         */
        override fun run() {
            if (!running) {
                return
            }

            invalidateSelf()
            onInvalidate?.invoke()
            frameHandler.postDelayed(this, FRAME_INTERVAL_MS)
        }
    }

    /**
     * Отрисовывает текущий кадр GIF с сохранением пропорций изображения.
     */
    override fun draw(canvas: Canvas) {
        val bounds: Rect = bounds
        if (bounds.isEmpty || movie.width() <= 0 || movie.height() <= 0) {
            return
        }

        val duration = movie.duration().takeIf { it > 0 } ?: DEFAULT_DURATION_MS
        val elapsed = if (running) {
            SystemClock.uptimeMillis() - startedAt
        } else {
            0L
        }
        val frameTime = (elapsed % duration).toInt()

        movie.setTime(frameTime)

        val scale = minOf(
            bounds.width().toFloat() / movie.width(),
            bounds.height().toFloat() / movie.height()
        )
        val drawWidth = movie.width() * scale
        val drawHeight = movie.height() * scale
        val left = bounds.left + (bounds.width() - drawWidth) / 2f
        val top = bounds.top + (bounds.height() - drawHeight) / 2f

        val saveCount = canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        movie.draw(canvas, 0f, 0f, paint)
        canvas.restoreToCount(saveCount)
    }

    /**
     * Запускает циклическое воспроизведение GIF с первого кадра.
     */
    override fun start() {
        if (running) {
            return
        }

        running = true
        startedAt = SystemClock.uptimeMillis()
        frameHandler.removeCallbacks(frameRunnable)
        frameHandler.post(frameRunnable)
        onInvalidate?.invoke()
        invalidateSelf()
    }

    /**
     * Останавливает воспроизведение GIF на первом кадре.
     */
    override fun stop() {
        if (!running) {
            return
        }

        running = false
        frameHandler.removeCallbacks(frameRunnable)
        movie.setTime(0)
        onInvalidate?.invoke()
        invalidateSelf()
    }

    /**
     * Возвращает состояние воспроизведения GIF.
     */
    override fun isRunning(): Boolean {
        return running
    }

    /**
     * Возвращает исходную ширину GIF в пикселях.
     */
    override fun getIntrinsicWidth(): Int {
        return movie.width()
    }

    /**
     * Возвращает исходную высоту GIF в пикселях.
     */
    override fun getIntrinsicHeight(): Int {
        return movie.height()
    }

    /**
     * Устанавливает прозрачность отрисовки GIF.
     */
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    /**
     * Устанавливает цветовой фильтр отрисовки GIF.
     */
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    /**
     * Возвращает тип прозрачности GIF.
     */
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int {
        return PixelFormat.TRANSLUCENT
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 40L
        const val DEFAULT_DURATION_MS = 1000
    }
}
