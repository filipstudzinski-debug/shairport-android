package com.hkfuertes.shairport

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/**
 * A progress bar that redraws every screen frame while moving. It is anti-aliased, so its end can
 * sit between pixels; ProgressBar steps a whole pixel at a time, which shows on a slow song.
 */
class ProgressLine(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** How far along the track is, 0 to 1; asked again for every frame. */
    var fraction: () -> Float = { 0f }
    var moving = false
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        paint.color = 0x55FFFFFF
        canvas.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, paint)
        paint.color = -1 // white
        canvas.drawRoundRect(0f, 0f, width * fraction().coerceIn(0f, 1f), h, h / 2, h / 2, paint)
        if (moving && isShown) postInvalidateOnAnimation()
    }
}
