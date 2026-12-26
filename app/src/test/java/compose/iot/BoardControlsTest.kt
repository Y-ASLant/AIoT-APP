package compose.iot

import compose.iot.ui.components.SliderScale
import compose.iot.ui.v2.motionValue
import compose.iot.ui.v2.padVector
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardControlsTest {
    @Test
    fun sliderStepsStartAtNegativeMinimumAndReachPartialLastInterval() {
        val scale = SliderScale(-0.3f, 0.8f, 0.2f)
        assertEquals("-0.1", scale.nearest(-0.16f))
        assertEquals("0.1", scale.nearest(0f))
        assertEquals("0.7", scale.nearest(0.74f))
        assertEquals("0.8", scale.nearest(0.76f))
    }

    @Test
    fun joystickLimitsDiagonalTravelAndStopsInDeadZoneOrOutsidePad() {
        fun command(
            x: Float,
            y: Float,
        ) = motionValue(padVector(x, y, false), false)
        assertEquals("71,-71", command(1f, -1f))
        assertEquals("-60,20", command(-0.6f, 0.2f))
        assertEquals("0,0", command(0.06f, -0.05f))
        assertEquals("0,0", command(0.7f, 1.01f))
    }

    @Test
    fun crossingDirectionKeyCornersOrCenterIssuesStopInsteadOfAnotherMove() {
        fun command(
            x: Float,
            y: Float,
        ) = motionValue(padVector(x, y, true), true)
        assertEquals("left", command(-0.75f, 0.2f))
        assertEquals("stop", command(-0.75f, 0.75f))
        assertEquals("up", command(0.2f, 0.75f))
        assertEquals("stop", command(0.2f, 0.2f))
        assertEquals("down", command(0.2f, -0.75f))
    }
}
