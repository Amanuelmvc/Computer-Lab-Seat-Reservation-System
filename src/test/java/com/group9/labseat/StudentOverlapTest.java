package com.group9.labseat;

import com.group9.labseat.repo.OverlapConflictException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One student, one time, one booking. A reservation that runs until
 * cancelled covers every later moment, so it must never be combined
 * with timed bookings in either direction. Several holds together are
 * still allowed, because the terminal flow hands out up to three.
 */
class StudentOverlapTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    private ReservationService freshService() {
        ReservationService reservations = new ReservationService(new SteppingClock(MONDAY_MORNING));
        reservations.addLab("Main Lab", 10);
        return reservations;
    }

    @Test
    void aTimedBookingCannotBeTakenWhileAHoldRuns() {
        ReservationService reservations = freshService();
        assertTrue(reservations.reserveSeat("L1", 1, "stu1"), "the hold is taken");
        assertThrows(OverlapConflictException.class, () -> reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00")));
        assertThrows(OverlapConflictException.class, () -> reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-06T09:00"), local("2026-03-06T10:00")),
                "even a booking days later overlaps a hold that never ends");
    }

    @Test
    void aHoldCannotBeTakenWhileATimedBookingIsPlanned() {
        ReservationService reservations = freshService();
        reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-03T09:00"), local("2026-03-03T10:00"));
        assertFalse(reservations.reserveSeat("L1", 2, "stu1"),
                "the hold is refused while a timed booking stands");
        assertTrue(reservations.reserveSeat("L1", 2, "stu2"),
                "another student without bookings can still hold a seat");
    }

    @Test
    void aWalkInIsRefusedWhileAHoldRuns() {
        ReservationService reservations = freshService();
        assertTrue(reservations.reserveSeat("L1", 1, "stu1"), "the hold is taken");
        assertThrows(OverlapConflictException.class,
                () -> reservations.bookNow("L1", 2, "stu1", 60));
    }

    @Test
    void cancellingTheHoldReleasesTheStudent() {
        ReservationService reservations = freshService();
        assertTrue(reservations.reserveSeat("L1", 1, "stu1"), "the hold is taken");
        assertThrows(OverlapConflictException.class, () -> reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-03T09:00"), local("2026-03-03T10:00")));
        assertTrue(reservations.cancelReservation("L1", 1, "stu1"), "the hold is cancelled");
        reservations.bookSlot("L1", 2, "stu1",
                local("2026-03-03T09:00"), local("2026-03-03T10:00"));
    }

    @Test
    void severalHoldsStillWorkTogether() {
        ReservationService reservations = freshService();
        assertTrue(reservations.reserveSeat("L1", 1, "stu1"), "the first hold is taken");
        assertTrue(reservations.reserveSeat("L1", 2, "stu1"), "the second hold is taken");
        assertTrue(reservations.reserveSeat("L1", 3, "stu1"), "the third hold is taken");
        assertTrue(reservations.reserveSeat("L1", 4, "stu2"),
                "another student can hold a seat too");
    }

    @Test
    void theConsoleExplainsWhyAHoldIsRefused() {
        ReservationService reservations = freshService();
        reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-03T09:00"), local("2026-03-03T10:00"));
        assertTrue(reservations.reservationBlocker("L1", 2, "stu1")
                        .contains("timed booking"),
                "the refusal explains the timed booking");
    }

    private static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }
}
