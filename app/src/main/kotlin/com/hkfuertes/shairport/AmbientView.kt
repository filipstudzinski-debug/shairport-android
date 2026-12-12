package com.hkfuertes.shairport

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Slowly drifting pools of the artwork's colors, fading between tracks. Kept cheap for small
 * devices: three gradients, redrawn 15 times a second.
 */
class AmbientView(context: Context) : View(context) {
    private var from = AmbientColors.pick(IntArray(0))
    private var to = from
    private var changedAt = 0L
    private val paint = Paint(Paint.DITHER_FLAG)
    private val matrix = Matrix()
    private val evaluator = ArgbEvaluator()
    private var shaders: List<Shader> = emptyList()
    private var shaderColors = IntArray(0)

    var colors: IntArray
        get() = to
        set(value) {
            if (value.contentEquals(to)) return
            from = current()
            to = value
            changedAt = SystemClock.uptimeMillis()
            invalidate()
        }

    private fun current(): IntArray {
        val t = ((SystemClock.uptimeMillis() - changedAt) / FADE_MS).coerceIn(0f, 1f)
        return IntArray(to.size) { evaluator.evaluate(t, from[it], to[it]) as Int }
    }

    override fun onDraw(canvas: Canvas) {
        val now = current()
        if (!now.contentEquals(shaderColors)) {
            shaderColors = now
            shaders = now.map {
                RadialGradient(0f, 0f, 1f, it, it and 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
        }
        val base = now.last()
        canvas.drawColor(Color.rgb(Color.red(base) / 4, Color.green(base) / 4, Color.blue(base) / 4))
        val seconds = SystemClock.uptimeMillis() / 1000f
        val radius = maxOf(width, height) * 0.75f
        shaders.forEachIndexed { i, shader ->
            val angle = seconds * (0.11f + 0.04f * i) + i * 2.1f
            matrix.setScale(radius, radius)
            matrix.postTranslate(width * (0.5f + 0.4f * cos(angle)), height * (0.5f + 0.4f * sin(angle * 1.3f)))
            shader.setLocalMatrix(matrix)
            paint.shader = shader
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
        if (isShown) postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        const val FADE_MS = 1200f
        const val FRAME_MS = 66L
    }
}
