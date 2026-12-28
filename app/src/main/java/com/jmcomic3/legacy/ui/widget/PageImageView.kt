package com.jmcomic3.legacy.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView

/**
 * Page view used by the reader. In vertical mode it resizes itself to the
 * bitmap aspect ratio as soon as a page finishes decoding, so the scroll
 * extent is correct before and after loading.
 */
class PageImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    var autoHeight: Boolean = true
    var containerWidth: Int = 0

    override fun setImageBitmap(bm: Bitmap?) {
        super.setImageBitmap(bm)
        if (bm != null && autoHeight && bm.width > 0 && bm.height > 0) {
            val width = if (containerWidth > 0) containerWidth else resources.displayMetrics.widthPixels
            val targetHeight = (width.toLong() * bm.height / bm.width).toInt().coerceAtLeast(1)
            val lp = layoutParams
            if (lp != null && lp.height != targetHeight) {
                lp.height = targetHeight
                layoutParams = lp
            }
        }
    }
}
