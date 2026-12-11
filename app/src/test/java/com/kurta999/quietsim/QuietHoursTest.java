package com.kurta999.quietsim;

import org.junit.Test;

import java.time.LocalTime;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuietHoursTest {
    @Test public void overnightSilencesOnlySelectedSim() {
        QuietHours hours = schedule(true, 1, "22:00", "07:00");
        assertFalse(hours.silences(1, LocalTime.parse("21:59")));
        assertTrue(hours.silences(1, LocalTime.parse("22:00")));
        assertTrue(hours.silences(1, LocalTime.MIDNIGHT));
        assertTrue(hours.silences(1, LocalTime.parse("06:59:59")));
        assertFalse(hours.silences(1, LocalTime.parse("07:00")));
        assertFalse(hours.silences(0, LocalTime.MIDNIGHT));
        assertFalse(hours.silences(-1, LocalTime.MIDNIGHT));
    }

    @Test public void daytimeWindowCanUseFirstSim() {
        QuietHours hours = schedule(true, 0, "10:00", "15:00");
        assertFalse(hours.silences(0, LocalTime.parse("09:59")));
        assertTrue(hours.silences(0, LocalTime.parse("10:00")));
        assertFalse(hours.silences(0, LocalTime.parse("15:00")));
        assertFalse(hours.silences(1, LocalTime.NOON));
    }

    @Test public void disabledAndEqualTimesNeverSilence() {
        assertFalse(schedule(false, 1, "22:00", "07:00").silences(1, LocalTime.MIDNIGHT));
        assertFalse(schedule(true, 1, "00:00", "00:00").silences(1, LocalTime.MIDNIGHT));
    }

    private static QuietHours schedule(boolean enabled, int slot, String start, String end) {
        return new QuietHours(enabled, slot, LocalTime.parse(start), LocalTime.parse(end));
    }
}
