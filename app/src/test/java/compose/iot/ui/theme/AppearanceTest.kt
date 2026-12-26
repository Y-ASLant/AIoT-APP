package compose.iot.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test
    fun glassTurnsOnBothEffectsButDoesNotTrapTheUserThere() {
        val fixed = Appearance(floating = false)
        val glass = fixed.changeTo(fixed.copy(glass = true), dynamicColor = true, effects = true)
        assertTrue(glass.glass && glass.blur && glass.floating)
        val blurred = glass.changeTo(glass.copy(floating = false), dynamicColor = true, effects = true)
        assertTrue(blurred.blur && !blurred.floating && !blurred.glass)
        val solid = glass.changeTo(glass.copy(blur = false), dynamicColor = true, effects = true)
        assertTrue(solid.floating && !solid.glass && !solid.blur)
    }

    @Test
    fun olderDeviceRestoresPreferencesWithoutUnavailableGraphics() {
        val restored = Appearance(monet = true, hue = 332, glass = true, blur = true, scale = 115, mode = ThemeMode.DARK)
        val noShader = restored.forDevice(dynamicColor = true, effects = false)
        assertEquals(restored.copy(glass = false, blur = false), noShader)
        val preMonet = restored.forDevice(dynamicColor = false, effects = false)
        assertFalse(preMonet.monet)
        assertEquals(332, preMonet.hue)
        assertEquals(115, preMonet.scale)
        assertEquals(ThemeMode.DARK, preMonet.mode)
    }

    @Test
    fun invalidStoredValuesDoNotBreakDensityOrColorRendering() {
        val small = Appearance(hue = 360, scale = 0).forDevice(dynamicColor = true, effects = true)
        assertEquals(85, small.scale)
        assertEquals(-1, small.hue)
        val large = Appearance(hue = 359, scale = 200).forDevice(dynamicColor = true, effects = true)
        assertEquals(120, large.scale)
        assertEquals(359, large.hue)
    }
}
