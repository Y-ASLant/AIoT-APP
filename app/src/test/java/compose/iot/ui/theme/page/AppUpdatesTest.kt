package compose.iot.ui.theme.page

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class AppUpdatesTest {
    private val tags = "https://github.com/Y-ASLant/AIoT-APP/releases/tag"

    @Test
    fun comparesNumericPartsAndOpensTheCheckedRelease() {
        assertEquals(Release("2.10.0", "$tags/v2.10.0"), newerRelease("2.9.9", "$tags/v2.10.0"))
        assertNull(newerRelease("2.0.0", "$tags/v1.5.0"))
        assertNull(newerRelease("2.0", "$tags/v2.0.0"))
    }

    @Test
    fun invalidAndForeignRedirectsAreNotUpdates() {
        assertThrows(IOException::class.java) { newerRelease("2.0", "$tags/v3.0-beta") }
        assertThrows(IOException::class.java) { newerRelease("2.0", "https://example.org/releases/tag/v3.0") }
    }
}
