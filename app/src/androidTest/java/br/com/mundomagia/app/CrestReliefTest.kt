package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** A flat drawing leaves as a lit piece: golden frame, raised figure, shadow behind. */
@RunWith(AndroidJUnit4::class)
class CrestReliefTest {
    private val side = 200
    private val red = 0xFF8C1018.toInt()
    private val light = 0xFFEEC050.toInt()
    private val flat = IntArray(side * side) { val x = it % side; val y = it / side; if (x !in 20..179 || y !in 10..169) 0 else if (x in 75..124 && y in 60..119) light else red }
    private fun red(color: Int) = color shr 16 and 255
    private fun blue(color: Int) = color and 255

    @Test fun theFlatDrawingGainsFrameReliefAndShadow() {
        val piece = checkNotNull(CrestRelief.sculpt(flat, side))
        fun at(x: Int, y: Int) = piece[y * side + x]
        assertEquals("Nothing far from the piece", 0, at(2, 2) ushr 24)
        assertEquals("The drawing stays solid", 255, at(100, 90) ushr 24)
        val frame = at(100, 13); assertTrue("Golden frame", red(frame) > blue(frame) + 60)
        assertTrue("The enamel swells: lit above and on the left, darker below and on the right", red(at(36, 90)) > red(at(66, 90)))
        assertTrue("The frame has a side below it", at(100, 175) ushr 24 == 255)
        assertTrue("And a shadow on the wall", at(100, 185) ushr 24 in 1..254)
    }

    @Test fun anEmptyDrawingIsLeftAlone() = assertNull(CrestRelief.sculpt(IntArray(side * side), side))
}
