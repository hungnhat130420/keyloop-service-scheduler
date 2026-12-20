package com.servicescheduler.service;

import com.servicescheduler.domain.Dealership;
import com.servicescheduler.service.exception.BookingRuleViolationException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpeningHoursPolicyTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDate DAY = LocalDate.of(2030, 3, 4);

    private final Clock clock = Clock.fixed(Instant.parse("2030-03-01T00:00:00Z"), ZoneOffset.UTC);
    private final OpeningHoursPolicy policy = new OpeningHoursPolicy(clock);
    private final Dealership dealership =
            Dealership.of(1L, "Test", "Asia/Ho_Chi_Minh", LocalTime.of(8, 0), LocalTime.of(18, 0));

    @Test
    void acceptsSlotInsideOpeningHours() {
        assertThatCode(() -> policy.validate(dealership, at(9, 0), at(10, 0))).doesNotThrowAnyException();
    }

    @Test
    void acceptsSlotThatExactlyMatchesOpeningAndClosingTime() {
        assertThatCode(() -> policy.validate(dealership, at(8, 0), at(18, 0))).doesNotThrowAnyException();
    }

    @Test
    void rejectsSlotStartingBeforeOpening() {
        assertRule(at(7, 30), at(8, 30), "OUTSIDE_OPENING_HOURS");
    }

    @Test
    void rejectsSlotEndingAfterClosing() {
        assertRule(at(17, 0), at(19, 0), "OUTSIDE_OPENING_HOURS");
    }

    @Test
    void rejectsSlotSpanningMidnight() {
        Instant start = at(17, 0);
        Instant end = start.plusSeconds(24 * 3600);
        assertRule(start, end, "OUTSIDE_OPENING_HOURS");
    }

    @Test
    void usesDealershipTimeZoneNotUtc() {
        // 02:00 UTC is 09:00 in Ho Chi Minh City, so this is inside opening hours.
        Instant start = Instant.parse("2030-03-04T02:00:00Z");
        assertThatCode(() -> policy.validate(dealership, start, start.plusSeconds(3600))).doesNotThrowAnyException();
    }

    @Test
    void rejectsStartTimeInThePast() {
        Instant past = Instant.parse("2030-02-28T02:00:00Z");
        assertRule(past, past.plusSeconds(3600), "START_TIME_IN_PAST");
    }

    private void assertRule(Instant start, Instant end, String code) {
        assertThatThrownBy(() -> policy.validate(dealership, start, end))
                .isInstanceOf(BookingRuleViolationException.class)
                .extracting(e -> ((BookingRuleViolationException) e).getCode())
                .isEqualTo(code);
    }

    private static Instant at(int hour, int minute) {
        return ZonedDateTime.of(DAY, LocalTime.of(hour, minute), ZONE).toInstant();
    }
}
