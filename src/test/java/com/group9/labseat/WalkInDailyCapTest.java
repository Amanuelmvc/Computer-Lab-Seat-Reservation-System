package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The six-hours-per-day limit applies to walk-ins too, not only to bookings
 * made for a chosen date. Walk-ins start immediately, so the limit is
 * checked against everything else the student already booked that day.
 */
class WalkInDailyCapTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    private ReservationService serviceWithClock(SteppingClock clock) {
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        return reservations;
    }

    @Test
    void walkInsShareTheDailyHourBudget() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = serviceWithClock(clock);
        assertNotNull(reservations.bookNow("L1", 1, "stu1", 240));
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> reservations.bookNow("L1", 2, "stu1", 180),
                "four hours plus three hours is over the six-hour day limit");
        assertEquals(true, refused.getMessage().contains("hours per day"));
    }

    @Test
    void aWalkInCountsAgainstSlotsBookedForTheSameDay() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = serviceWithClock(clock);
        assertNotNull(reservations.bookNow("L1", 1, "stu1", 240));
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-02T12:00"), local("2026-03-02T16:00")),
                "a four-hour slot on top of a four-hour walk-in is refused");
    }

    @Test
    void theBudgetIsBackTheNextMorning() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = serviceWithClock(clock);
        assertNotNull(reservations.bookNow("L1", 1, "stu1", 240));
        clock.advance(Duration.ofHours(24));
        assertNotNull(reservations.bookNow("L1", 2, "stu1", 240),
                "a walk-in on the next day starts a fresh budget");
    }

    @Test
    void cancellingAWalkInReturnsItsHours() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = serviceWithClock(clock);
        Booking first = reservations.bookNow("L1", 1, "stu1", 240);
        assertThrows(IllegalArgumentException.class,
                () -> reservations.bookNow("L1", 2, "stu1", 240));
        reservations.cancelBooking(first.getId(), "stu1", false, "plans changed");
        assertNotNull(reservations.bookNow("L1", 2, "stu1", 240),
                "after cancelling, the hours are free again");
    }

    private static java.time.LocalDateTime local(String iso) {
        return java.time.LocalDateTime.parse(iso);
    }
}
