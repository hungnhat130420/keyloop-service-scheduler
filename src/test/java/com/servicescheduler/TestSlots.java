package com.servicescheduler;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;

/** Builds future slot times in the seeded dealerships' time zone (Asia/Ho_Chi_Minh). */
public final class TestSlots {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private TestSlots() {
    }

    /** A Monday at least a week ahead, at the given local time. */
    public static OffsetDateTime nextWeek(int hour, int minute) {
        LocalDate day = LocalDate.now(ZONE).plusWeeks(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        return ZonedDateTime.of(day, LocalTime.of(hour, minute), ZONE).toOffsetDateTime();
    }

    public static OffsetDateTime yesterday(int hour) {
        return ZonedDateTime.of(LocalDate.now(ZONE).minusDays(1), LocalTime.of(hour, 0), ZONE).toOffsetDateTime();
    }
}
