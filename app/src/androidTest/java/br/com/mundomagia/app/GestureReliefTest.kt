package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.LabGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The movement in relief: it follows the same line, and the finger only moves the light. */
@RunWith(AndroidJUnit4::class)
class GestureReliefTest {
    @get:Rule val compose = screenRule()

    @Test fun theLightGoesToWhereTheFingerIs() {
        val line = List(11) { Offset(it * 10f, 0f) }
        assertEquals(0f, nearestFraction(line, Offset(-30f, 5f)), 0f)
        assertEquals(.5f, nearestFraction(line, Offset(51f, 40f)), 0f)
        assertEquals(1f, nearestFraction(line, Offset(400f, 0f)), 0f)
        assertEquals(0f, nearestFraction(emptyList(), Offset.Zero), 0f)
    }

    @Test fun curvesAreSmoothAndTheZigzagKeepsItsCorners() {
        val center = Offset(500f, 500f)
        for (gesture in LabGesture.entries) {
            val points = gesturePoints(gesture, center, 400f)
            val measure = PathMeasure().apply { setPath(smoothPath(points), false) }
            assertTrue((measure.getPosition(0f) - points.first()).getDistance() < 1f)
            assertTrue((measure.getPosition(measure.length) - points.last()).getDistance() < 1f)
            val drawn = List(401) { measure.getPosition(measure.length * it / 400f) }
            // The child follows the metal: it can never leave the line that the recognizer expects.
            for (p in points) assertTrue("$gesture", drawn.minOf { (it - p).getDistance() } < 8f)
        }
    }

    @Test fun touchingTheReliefNeverTakesTheTouchAndLetsGoOfTheLight() {
        lateinit var touch: ReliefTouch
        compose.setContent {
            touch = rememberReliefTouch()
            Column {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(120.dp).leaningRelief(touch, true))
                SpellGestureSymbol(listOf(LabGesture.CIRCLE, LabGesture.ZIGZAG), Modifier.fillMaxWidth().height(160.dp), motion = true)
            }
        }
        val symbol = compose.onNode(hasContentDescription("Movimento: ", substring = true))
        symbol.performTouchInput { down(Offset(width * .25f, height * .4f)); moveTo(Offset(width * .75f, height * .4f)); up() }
        symbol.assertExists()
        val plate = compose.onRoot()
        plate.performTouchInput { down(Offset(width * .5f, 20f)) }
        compose.waitForIdle()
        assertTrue(touch.finger != null)
        plate.performTouchInput { up() }
        compose.waitForIdle()
        assertNull(touch.finger)
    }
}
