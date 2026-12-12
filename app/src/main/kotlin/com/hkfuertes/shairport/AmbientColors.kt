package com.hkfuertes.shairport

/** Picks the background's colors from artwork pixels (ARGB ints). No Android classes: unit tested. */
object AmbientColors {
    const val COUNT = 3
    private const val HUES = 12
    private val NEUTRAL = intArrayOf(0xFF2A2D34.toInt(), 0xFF1E2128.toInt(), 0xFF33313A.toInt())

    /**
     * The [COUNT] most prominent hues, colorful pixels counting for more, each dimmed so white
     * text stays readable. Greyscale artwork gives greys of its own brightness.
     */
    fun pick(pixels: IntArray): IntArray {
        if (pixels.isEmpty()) return NEUTRAL.copyOf()
        val weight = DoubleArray(HUES)
        val red = DoubleArray(HUES)
        val green = DoubleArray(HUES)
        val blue = DoubleArray(HUES)
        var grey = 0L
        for (pixel in pixels) {
            val r = pixel shr 16 and 0xFF
            val g = pixel shr 8 and 0xFF
            val b = pixel and 0xFF
            val max = maxOf(r, g, b)
            val chroma = max - minOf(r, g, b)
            grey += (r + g + b) / 3
            if (chroma < 24 || max < 40) continue
            val hue = when (max) {
                r -> ((g - b).toFloat() / chroma + 6f) % 6f
                g -> (b - r).toFloat() / chroma + 2f
                else -> (r - g).toFloat() / chroma + 4f
            }
            val bucket = (hue * HUES / 6f).toInt().coerceIn(0, HUES - 1)
            val w = chroma / 255.0
            weight[bucket] += w
            red[bucket] += r * w
            green[bucket] += g * w
            blue[bucket] += b * w
        }
        val colors = (0 until HUES)
            .filter { weight[it] > pixels.size * 0.005 }
            .sortedByDescending { weight[it] }
            .take(COUNT)
            .map { dim((red[it] / weight[it]).toInt(), (green[it] / weight[it]).toInt(), (blue[it] / weight[it]).toInt()) }
        if (colors.isEmpty()) {
            val level = (grey / pixels.size).toInt().coerceIn(40, 120)
            return intArrayOf(dim(level, level, level), dim(level / 2, level / 2, level / 2), dim(level, level, level))
        }
        return IntArray(COUNT) { colors[it % colors.size] }
    }

    /** Scales a color so its brightest channel is at most 150 of 255. */
    private fun dim(r: Int, g: Int, b: Int): Int {
        val scale = minOf(1f, 150f / maxOf(r, g, b, 1))
        return (0xFF shl 24) or ((r * scale).toInt() shl 16) or ((g * scale).toInt() shl 8) or (b * scale).toInt()
    }
}
