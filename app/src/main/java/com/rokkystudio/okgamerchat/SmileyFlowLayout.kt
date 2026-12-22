package com.rokkystudio.okgamerchat

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * Располагает дочерние элементы последовательно и переносит их на следующую строку при нехватке ширины.
 *
 * @property horizontalSpacing Горизонтальный интервал между соседними элементами в пикселях.
 * @property verticalSpacing Вертикальный интервал между строками в пикселях.
 */
class SmileyFlowLayout(
    context: Context,
    private val horizontalSpacing: Int,
    private val verticalSpacing: Int
) : ViewGroup(context) {

    /**
     * Измеряет элементы с учётом переноса строк и максимальной ширины контейнера.
     *
     * @param widthMeasureSpec Ограничение ширины контейнера.
     * @param heightMeasureSpec Ограничение высоты контейнера.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val availableWidth = if (widthMode == MeasureSpec.UNSPECIFIED) {
            Int.MAX_VALUE
        } else {
            (widthSize - paddingLeft - paddingRight).coerceAtLeast(0)
        }

        var rowWidth = 0
        var rowHeight = 0
        var contentWidth = 0
        var contentHeight = 0

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) {
                continue
            }

            measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0)

            val params = child.layoutParams as MarginLayoutParams
            val childWidth = child.measuredWidth + params.leftMargin + params.rightMargin
            val childHeight = child.measuredHeight + params.topMargin + params.bottomMargin
            val nextWidth = if (rowWidth == 0) childWidth else rowWidth + horizontalSpacing + childWidth

            if (rowWidth > 0 && nextWidth > availableWidth) {
                contentWidth = maxOf(contentWidth, rowWidth)
                contentHeight += rowHeight + verticalSpacing
                rowWidth = childWidth
                rowHeight = childHeight
            } else {
                rowWidth = nextWidth
                rowHeight = maxOf(rowHeight, childHeight)
            }
        }

        if (rowWidth > 0) {
            contentWidth = maxOf(contentWidth, rowWidth)
            contentHeight += rowHeight
        }

        val measuredWidth = contentWidth + paddingLeft + paddingRight
        val measuredHeight = contentHeight + paddingTop + paddingBottom

        setMeasuredDimension(
            resolveSize(measuredWidth, widthMeasureSpec),
            resolveSize(measuredHeight, heightMeasureSpec)
        )
    }

    /**
     * Размещает элементы по строкам с переносом при достижении правой границы контейнера.
     *
     * @param changed Признак изменения размеров или положения контейнера.
     * @param left Левая граница контейнера.
     * @param top Верхняя граница контейнера.
     * @param right Правая граница контейнера.
     * @param bottom Нижняя граница контейнера.
     */
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val availableWidth = (right - left - paddingLeft - paddingRight).coerceAtLeast(0)
        var rowLeft = paddingLeft
        var rowTop = paddingTop
        var rowHeight = 0

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) {
                continue
            }

            val params = child.layoutParams as MarginLayoutParams
            val childWidth = child.measuredWidth + params.leftMargin + params.rightMargin
            val childHeight = child.measuredHeight + params.topMargin + params.bottomMargin
            if (rowLeft > paddingLeft && rowLeft - paddingLeft + childWidth > availableWidth) {
                rowLeft = paddingLeft
                rowTop += rowHeight + verticalSpacing
                rowHeight = 0
            }

            val childLeft = rowLeft + params.leftMargin
            val childTop = rowTop + params.topMargin

            child.layout(
                childLeft,
                childTop,
                childLeft + child.measuredWidth,
                childTop + child.measuredHeight
            )

            rowLeft += params.leftMargin + child.measuredWidth + params.rightMargin + horizontalSpacing
            rowHeight = maxOf(rowHeight, childHeight)
        }
    }

    /**
     * Создаёт параметры дочерних элементов с размерами по содержимому.
     */
    override fun generateDefaultLayoutParams(): LayoutParams {
        return MarginLayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT
        )
    }

    /**
     * Создаёт параметры дочернего элемента из XML-атрибутов.
     *
     * @param attrs XML-атрибуты дочернего элемента.
     */
    override fun generateLayoutParams(attrs: AttributeSet): LayoutParams {
        return MarginLayoutParams(context, attrs)
    }

    /**
     * Создаёт параметры дочернего элемента на основе существующих параметров.
     *
     * @param params Параметры исходного элемента.
     */
    override fun generateLayoutParams(params: ViewGroup.LayoutParams): LayoutParams {
        return MarginLayoutParams(params)
    }

    /**
     * Проверяет тип параметров дочернего элемента.
     *
     * @param params Проверяемые параметры.
     */
    override fun checkLayoutParams(params: ViewGroup.LayoutParams): Boolean {
        return params is MarginLayoutParams
    }
}
