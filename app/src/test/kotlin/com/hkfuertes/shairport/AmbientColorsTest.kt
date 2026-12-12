package com.hkfuertes.shairport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientColorsTest {
    private fun channels(color: Int) = Triple(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF)

    @Test fun mostCommonHueComesFirstAndIsDimmed() {
        val pixels = IntArray(100) { if (it < 70) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }
        val colors = AmbientColors.pick(pixels)
        assertEquals(Triple(150, 0, 0), channels(colors[0]))
        assertEquals(Triple(0, 0, 150), channels(colors[1]))
        assertEquals(AmbientColors.COUNT, colors.size)
    }

    @Test fun greyArtworkStaysGrey() {
        for (color in AmbientColors.pick(IntArray(10) { 0xFFFFFFFF.toInt() })) {
            val (r, g, b) = channels(color)
            assertTrue(r == g && g == b && r <= 150)
        }
    }

    @Test fun noPixelsGivesTheNeutralBackground() {
        assertEquals(AmbientColors.COUNT, AmbientColors.pick(IntArray(0)).size)
    }
}
