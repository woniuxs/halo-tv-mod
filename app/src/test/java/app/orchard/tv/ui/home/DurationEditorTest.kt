package app.orchard.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DurationEditorTest {
    @Test fun customDurationRespectsEachFieldsUnitsAndLimit() {
        for (limit in listOf(120, 1440, 10080)) {
            assertEquals(limit, durationValue(limit.toString(), false, limit))
            assertNull(durationValue((limit + 1).toString(), false, limit))
        }
        for (s in listOf("", "0", "-1", "1.2", "9999999999999999999")) {
            assertNull(durationValue(s, false, 1440))
        }
    }

    @Test fun cutoffParsesHoursAndMinutesButDoesNotAcceptMidnightAsUnlimited() {
        assertEquals(1, durationValue("0001", true, 1440))
        assertEquals(565, durationValue("925", true, 1440))
        assertEquals(1439, durationValue("2359", true, 1440))
        for (s in listOf("", "00", "0000", "1560", "2400", "10000")) {
            assertNull(durationValue(s, true, 1440))
        }
    }
}
