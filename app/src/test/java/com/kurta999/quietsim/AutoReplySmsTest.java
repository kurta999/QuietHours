package com.kurta999.quietsim;

import org.junit.Test;

import java.time.LocalTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class AutoReplySmsTest {
    @Test public void overnightQuietHoursReplyWithDaytimeAvailability() {
        QuietHours schedule = new QuietHours(true, 1, LocalTime.of(22, 0), LocalTime.of(7, 0));
        assertEquals("I'm not working right now. Call me between 07:00 and 22:00.",
                AutoReplySms.message(schedule));
    }

    @Test public void daytimeQuietHoursReplyWithOvernightAvailability() {
        QuietHours schedule = new QuietHours(true, 1, LocalTime.of(10, 30), LocalTime.of(15, 45));
        assertEquals("I'm not working right now. Call me between 15:45 and 10:30.",
                AutoReplySms.message(schedule));
    }

    @Test public void allowsFormattedTelephoneNumbersAndSkipsUnsupportedAddresses() {
        assertEquals("+436501234567", AutoReplySms.recipientNumber("+43 (650) 123-4567"));
        assertEquals("5551212", AutoReplySms.recipientNumber("5551212"));
        assertNull(AutoReplySms.recipientNumber(null));
        assertNull(AutoReplySms.recipientNumber("112"));
        assertNull(AutoReplySms.recipientNumber("*5551212#"));
        assertNull(AutoReplySms.recipientNumber("5551212;ext=42"));
        assertNull(AutoReplySms.recipientNumber("++436501234567"));
    }
}
