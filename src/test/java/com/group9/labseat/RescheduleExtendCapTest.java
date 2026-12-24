package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Moving a booking or stretching it counts against the six-hours-per-day
 * limit of the target day, so the limit cannot be sidestepped by editing
 * an existing booking instead of making a new one.
 */
class RescheduleExtendCapTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    private ReservationService freshService(SteppingClock clock) {
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        return reservations;
    }

    @Test
    void extendingPastTheDailyBudgetIsRefused() {
        ReservationService reservations = freshService(new SteppingClock(MONDAY_MORNING));
        Booking shortOne = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T11:00"));
        reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-02T12:00"), local("2026-03-02T15:00"));

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> reservations.extendBooking(shortOne.getId(), "stu1",
                        local("2026-03-02T12:30")),
                "three and a half plus three hours passes the day limit");
        assertEquals(true, refused.getMessage().contains("hours per day"));

        reservations.extendBooking(shortOne.getId(), "stu1", local("2026-03-02T12:00"));
        assertEquals(true, reservations.getBookings().stream()
                        .filter(booking -> booking.getId() == shortOne.getId())
                        .findFirst().orElseThrow().getEndMs()
                        == local("2026-03-02T12:00").atZone(java.time.ZoneId
                                .of("Africa/Addis_Ababa")).toInstant().toEpochMilli(),
                "the smaller extension goes through");
    }

    @Test
    void reschedulingIntoABiggerWindowRespectsTheDayLimit() {
        ReservationService reservations = freshService(new SteppingClock(MONDAY_MORNING));
        reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T13:00"));
        Booking evening = reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-02T14:00"), local("2026-03-02T16:00"));

        assertThrows(IllegalArgumentException.class,
                () -> reservations.rescheduleBooking(evening.getId(), "stu1",
                        local("2026-03-02T14:00"), local("2026-03-02T17:00")),
                "four plus three hours is over the day limit");

        assertDoesNotThrow(() -> reservations.rescheduleBooking(evening.getId(), "stu1",
                local("2026-03-02T15:00"), local("2026-03-02T17:00")),
                "keeping the day at exactly six hours is fine");
    }

    @Test
    void movingABookingToAnotherDayStartsAFreshBudget() {
        ReservationService reservations = freshService(new SteppingClock(MONDAY_MORNING));
        reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T13:00"));
        Booking evening = reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-02T14:00"), local("2026-03-02T16:00"));

        assertDoesNotThrow(() -> reservations.rescheduleBooking(evening.getId(), "stu1",
                local("2026-03-03T09:00"), local("2026-03-03T13:00")),
                "on the next day only four hours are booked, so four more are fine");
    }

    private static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }
}
