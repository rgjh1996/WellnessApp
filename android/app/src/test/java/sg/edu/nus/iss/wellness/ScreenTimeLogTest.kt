package sg.edu.nus.iss.wellness                               // Match the local duration calculator.

import org.junit.Assert.assertEquals                          // Verify the resulting daily durations.
import org.junit.Test                                         // Run without an emulator.

class ScreenTimeLogTest {                                     // Author: ryan. Short synthetic timestamps make boundary cases obvious.
    @Test fun splitSessionsAcrossUnequalDays() {              // Calendar days can vary in length.
        val log = ScreenTimeLog(listOf(10L, 20L, 29L, 35L))   // The last boundary is the refresh time.
        log.screenOn(5L)                                      // Start before the report window.
        log.screenOn(12L)                                     // Ignore a duplicate event.
        log.screenOff(31L)                                    // Span both local midnights.
        log.screenOn(33L)                                     // Add a second interval today.
        log.screenOff(40L)                                    // Stop counting at refresh.
        assertEquals(listOf(10L, 9L, 4L), log.totals)         // Split and clip without overlap.
    }                                                         // End boundary test.

    @Test fun ignoreUnknownIntervalsAfterReboot() {           // Android may retain incomplete history.
        val log = ScreenTimeLog(listOf(10L, 20L, 30L))        // Begin with no known sessions.
        log.screenOff(12L)                                    // A missing start cannot be inferred.
        log.screenOn(14L)                                     // The device loses power before its next screen-off event.
        log.restart()                                         // Discard that open interval.
        log.screenOn(22L)                                     // Record a session after reboot.
        log.screenOff(25L)                                    // Three time units were observed.
        assertEquals(listOf(null, 3L), log.totals)            // Do not turn missing history into zero use.
    }                                                         // End restart test.
}                                                             // End calculator tests.
