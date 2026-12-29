package com.faouzi.tv

import com.faouzi.tv.util.NextUp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextUpTest {
    @Test fun kaamelottPlaysToTheEnd() {
        for (t in listOf("Kaamelott", "KAAMELOTT (2005)", "FR - Kaamelott")) {
            assertTrue(NextUp.playsToEnd(t))
            assertFalse(NextUp.showCountdown(t, 205_000, 210_000))
        }
    }

    @Test fun otherSeriesKeepCountdown() {
        assertTrue(NextUp.showCountdown("South Park", 1_185_000, 1_200_000))
        assertFalse(NextUp.showCountdown("South Park", 1_100_000, 1_200_000))
        assertFalse(NextUp.showCountdown("South Park", 1_200_000, 1_200_000))
        assertFalse(NextUp.showCountdown("South Park", 0, 0))
    }
}
