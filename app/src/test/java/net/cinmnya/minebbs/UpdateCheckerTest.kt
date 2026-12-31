package net.cinmnya.minebbs

import net.cinmnya.minebbs.data.UpdateChecker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun comparesVersions() {
        assertTrue(UpdateChecker.isNewerVersion("v0.9.0", "0.8.0"))
        assertTrue(UpdateChecker.isNewerVersion("0.10.0", "0.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("1.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewerVersion("0.9.0", "0.9.0"))
        assertFalse(UpdateChecker.isNewerVersion("0.8.0", "0.8.1"))
        assertFalse(UpdateChecker.isNewerVersion("0.9.0", "0.10.0"))
        assertFalse(UpdateChecker.isNewerVersion("", "0.9.0"))
    }
}
