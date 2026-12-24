package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Claiming a waitlist offer books a real seat, so the six-hours-per-day
 * limit has to apply at claim time exactly as it does when booking.
 */
class WaitlistClaimCapTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    @Test
    void claimingOverTheDailyBudgetIsRefusedAndRetriedLater() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);

        // stu2 fills the whole six-hour budget without touching the window below.
        reservations.bookSlot("L1", 2, "stu2",
                local("2026-03-02T08:00"), local("2026-03-02T10:00"));
        reservations.bookSlot("L1", 3, "stu2",
                local("2026-03-02T12:00"), local("2026-03-02T16:00"));

        // stu1 holds the seat whose freeing will trigger the offer.
        Booking held = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T12:00"));
        long entryId = reservations.joinWaitlist("L1", "stu2",
                local("2026-03-02T10:00"), local("2026-03-02T11:00"));

        reservations.cancelBooking(held.getId(), "stu1", false, "plans changed");

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> reservations.claimWaitlistOffer(entryId, "stu2", 0),
                "six hours are already booked, so one more is refused");
        assertTrue(refused.getMessage().contains("hours per day"),
                "the refusal explains the daily limit");

        // Freeing two hours makes the same offer claimable again.
        Booking morning = reservations.getBookings().stream()
                .filter(booking -> booking.isActive() && booking.getSeatNumber() == 2)
                .findFirst().orElseThrow();
        reservations.cancelBooking(morning.getId(), "stu2", false, "schedule freed up");
        String confirmation = reservations.claimWaitlistOffer(entryId, "stu2", 0);
        assertTrue(confirmation.contains("Seat 1 is yours"),
                "the claim books the seat that became free");
    }

    private static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }
}
