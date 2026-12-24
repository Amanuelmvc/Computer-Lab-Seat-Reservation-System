package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A waitlist offer is only useful when the student can see it while it is
 * still claimable: the open offers list and its description must show the
 * window and the minutes left, and drop the entry once it expires.
 */
class WaitlistOfferViewTest {

    /** 2026-03-02T05:00Z is Monday 08:00 in the default lab zone (Addis Ababa). */
    private static final Instant MONDAY_MORNING = Instant.parse("2026-03-02T05:00:00Z");

    @Test
    void offersAreListedWithTheirWindowAndTimeLeft() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);

        Booking held = reservations.bookSlot("L1", 1, "stu1",
                java.time.LocalDateTime.parse("2026-03-02T09:00"),
                java.time.LocalDateTime.parse("2026-03-02T11:00"));
        reservations.joinWaitlist("L1", "stu2",
                java.time.LocalDateTime.parse("2026-03-02T09:30"),
                java.time.LocalDateTime.parse("2026-03-02T10:30"));
        reservations.cancelBooking(held.getId(), "stu1", false, "plans changed");

        assertEquals(1, reservations.openOffersFor("stu2").size(),
                "the waiting student sees exactly one open offer");
        assertEquals(0, reservations.openOffersFor("stu1").size(),
                "the student who cancelled has no offer");

        String text = reservations.describeWaitlistOffer(
                reservations.openOffersFor("stu2").get(0));
        assertTrue(text.contains("Main Lab"), "the offer names the lab");
        assertTrue(text.contains("9:30 AM"), "the offer shows the joined window start");
        assertTrue(text.contains("10 minutes left"), "the offer shows the claim time");
    }

    @Test
    void anExpiredOfferDisappearsFromTheList() {
        SteppingClock clock = new SteppingClock(MONDAY_MORNING);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);

        Booking held = reservations.bookSlot("L1", 1, "stu1",
                java.time.LocalDateTime.parse("2026-03-02T09:00"),
                java.time.LocalDateTime.parse("2026-03-02T11:00"));
        reservations.joinWaitlist("L1", "stu2",
                java.time.LocalDateTime.parse("2026-03-02T09:30"),
                java.time.LocalDateTime.parse("2026-03-02T10:30"));
        reservations.cancelBooking(held.getId(), "stu1", false, "plans changed");

        clock.advance(Duration.ofMinutes(11));
        assertEquals(0, reservations.openOffersFor("stu2").size(),
                "the offer is gone once its claim window passed");
    }
}
