package com.jmcomic3.legacy.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * Minimal wrapping layout used for tag / history chips. It measures every
 * child with AT_MOST width and breaks rows greedily.
 */
class FlowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    private val hSpace = (8 * resources.displayMetrics.density + 0.5f).toInt()
    private val vSpace = (8 * resources.displayMetrics.density + 0.5f).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val available = if (widthMode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else widthSize - paddingLeft - paddingRight
        val childWidthSpec = if (widthMode == MeasureSpec.UNSPECIFIED) {
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        } else {
            MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST)
        }
        val childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)

        var rowWidth = 0
        var rowHeight = 0
        var totalHeight = 0
        var maxRowWidth = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            child.measure(childWidthSpec, childHeightSpec)
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            if (rowWidth > 0 && rowWidth + hSpace + childWidth > available) {
                totalHeight += rowHeight + vSpace
                maxRowWidth = maxOf(maxRowWidth, rowWidth)
                rowWidth = 0
                rowHeight = 0
            }
            if (rowWidth > 0) rowWidth += hSpace
            rowWidth += childWidth
            rowHeight = maxOf(rowHeight, childHeight)
        }
        if (rowWidth > 0) {
            totalHeight += rowHeight
            maxRowWidth = maxOf(maxRowWidth, rowWidth)
        }
        val measuredWidth = when (widthMode) {
            MeasureSpec.EXACTLY -> widthSize
            MeasureSpec.AT_MOST -> minOf(widthSize, maxRowWidth + paddingLeft + paddingRight)
            else -> maxRowWidth + paddingLeft + paddingRight
        }
        val measuredHeight = totalHeight + paddingTop + paddingBottom
        setMeasuredDimension(measuredWidth, resolveSize(measuredHeight, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val available = r - l - paddingLeft - paddingRight
        var x = paddingLeft
        var y = paddingTop
        var rowHeight = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight
            if (x > paddingLeft && x + childWidth > paddingLeft + available) {
                x = paddingLeft
                y += rowHeight + vSpace
                rowHeight = 0
            }
            child.layout(x, y, x + childWidth, y + childHeight)
            x += childWidth + hSpace
            rowHeight = maxOf(rowHeight, childHeight)
        }
    }
}
