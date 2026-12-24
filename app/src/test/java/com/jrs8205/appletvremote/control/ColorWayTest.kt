package com.jrs8205.appletvremote.control

import com.jrs8205.appletvremote.data.ColorWay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ColorWayTest {

    private fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val c = (rgb shr shift and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private fun contrast(a: Int, b: Int): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun everythingIsReadableInEveryColorWay() {
        for (way in ColorWay.entries) {
            val p = way.palette ?: continue
            for (behind in listOf(p.top, p.bottom)) {
                assertTrue("$way text", contrast(p.text, behind) >= 7.0)
                assertTrue("$way muted ${contrast(p.muted, behind)}", contrast(p.muted, behind) >= 4.5)
            }
            for (behind in listOf(p.button, p.pad)) {
                assertTrue("$way text on buttons", contrast(p.onButton, behind) >= 7.0)
                assertTrue("$way muted on buttons ${contrast(p.onButtonMuted, behind)}", contrast(p.onButtonMuted, behind) >= 4.5)
                assertTrue("$way highlight ${contrast(p.highlight, behind)}", contrast(p.highlight, behind) >= 3.0)
            }
            assertTrue("$way accent", contrast(p.onAccent, p.accent) >= 4.5)
            assertTrue("$way accent on background", contrast(p.accent, p.bottom) >= 3.0)
        }
    }

    @Test
    fun unknownNamesFallBack() {
        assertEquals(ColorWay.DEFAULT, ColorWay.fromName(null))
        assertEquals(ColorWay.DEFAULT, ColorWay.fromName("PUCE"))
        assertEquals(ColorWay.PINE, ColorWay.fromName("PINE"))
    }
}
