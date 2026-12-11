package com.kurta999.quietsim;

import java.time.LocalTime;

record QuietHours(boolean enabled, int simSlot, LocalTime start, LocalTime end) {
    boolean includes(LocalTime time) {
        if (!enabled || start.equals(end)) {
            return false;
        }
        if (start.isBefore(end)) {
            return !time.isBefore(start) && time.isBefore(end);
        }
        return !time.isBefore(start) || time.isBefore(end);
    }

    boolean silences(int callSlot, LocalTime time) {
        return callSlot >= 0 && callSlot == simSlot && includes(time);
    }
}
