package com.group9.labseat;

import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.WaitlistRecord;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The schedule-aware behaviours, all on an injected clock: slots, open hours,
 * check-in and no-shows, strikes, the waitlist, blocks and maintenance.
 */
class BookingScheduleTest {

    private static final Instant START = Instant.parse("2026-03-02T05:00:00Z"); // 08:00 local

    private static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }

    @Test
    void slotBookingStoresUtcTimesAndKeepsTheSeatCache() {
        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        assertEquals(Instant.parse("2026-03-02T06:00:00Z").toEpochMilli(),
                booking.getStartMs());
        assertEquals(BookingState.RESERVED, booking.getState());
        assertTrue(reservations.findLab("L1").getSeats().get(0).isReserved());
        assertEquals(1, reservations.getReservedSeatCount("L1"));
    }

    @Test
    void pastStartsClosedHoursHolidaysAndLimitsAreRejected() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-02T07:00"), local("2026-03-02T08:00")),
                "start before now");
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-02T21:00"), local("2026-03-02T22:00")),
                "lab closes at 21:00");
        reservations.findLab("L1").setSchedule(8 * 60, 21 * 60, "", "2026-03-03");
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-03T09:00"), local("2026-03-03T10:00")), "holiday");
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-02T09:10"), local("2026-03-02T10:10")),
                "start not on the 30-minute step");
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-02T09:00"), local("2026-03-02T09:20")),
                "shorter than the minimum");
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-16T09:00"), local("2026-03-16T10:00")),
                "beyond the advance limit");
    }

    @Test
    void weekendClosingIsRespected() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        reservations.findLab("L1").setSchedule(8 * 60, 21 * 60, "SUNDAY", "");
        // 2026-03-08 is a Sunday
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-08T09:00"), local("2026-03-08T10:00")));
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-09T09:00"), local("2026-03-09T10:00"));
        assertEquals(BookingState.RESERVED, booking.getState());
    }

    @Test
    void backToBackSlotsShareASeatButOverlapsAreRefused() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        reservations.bookSlot("L1", 1, "stu1", local("2026-03-02T09:00"),
                local("2026-03-02T10:00"));
        assertThrows(OverlapConflictException.class, () -> reservations.bookSlot("L1", 1,
                "stu2", local("2026-03-02T09:30"), local("2026-03-02T10:30")));
        reservations.bookSlot("L1", 1, "stu2", local("2026-03-02T10:00"),
                local("2026-03-02T11:00"));
        assertEquals(2, reservations.getBookings().size());
    }

    @Test
    void studentSlotsCannotOverlapAcrossLabs() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 5);
        reservations.bookSlot("L1", 1, "stu1", local("2026-03-02T09:00"),
                local("2026-03-02T10:00"));
        assertThrows(OverlapConflictException.class, () -> reservations.bookSlot("L2", 2,
                "stu1", local("2026-03-02T09:30"), local("2026-03-02T10:30")));
        reservations.bookSlot("L2", 2, "stu2", local("2026-03-02T09:30"),
                local("2026-03-02T10:30"));
    }

    @Test
    void rescheduleIsAtomicAndRejectsTheSameSlot() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        assertThrows(IllegalArgumentException.class, () -> reservations.rescheduleBooking(
                booking.getId(), "stu1", local("2026-03-02T09:00"),
                local("2026-03-02T10:00")), "no-op self move");
        reservations.bookSlot("L1", 1, "stu2", local("2026-03-02T10:00"),
                local("2026-03-02T11:00"));
        assertThrows(OverlapConflictException.class, () -> reservations.rescheduleBooking(
                booking.getId(), "stu1", local("2026-03-02T10:30"),
                local("2026-03-02T11:30")), "the following slot is taken");
        assertEquals(Instant.parse("2026-03-02T06:00:00Z").toEpochMilli(),
                booking.getStartMs(), "a failed reschedule keeps the old slot");
        reservations.rescheduleBooking(booking.getId(), "stu1",
                local("2026-03-02T11:00"), local("2026-03-02T12:00"));
        assertEquals(Instant.parse("2026-03-02T08:00:00Z").toEpochMilli(),
                booking.getStartMs());
    }

    @Test
    void extendNeedsAFreeFollowingSlotAndShortenFreesTheTail() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        Booking first = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        reservations.extendBooking(first.getId(), "stu1", local("2026-03-02T11:00"));
        assertEquals(Instant.parse("2026-03-02T08:00:00Z").toEpochMilli(),
                first.getEndMs());
        Booking second = reservations.bookSlot("L1", 1, "stu2",
                local("2026-03-02T11:00"), local("2026-03-02T12:00"));
        assertThrows(OverlapConflictException.class, () -> reservations.extendBooking(
                first.getId(), "stu1", local("2026-03-02T12:30")),
                "the following slot belongs to another student");
        reservations.shortenBooking(first.getId(), "stu1", local("2026-03-02T09:30"));
        assertEquals(Instant.parse("2026-03-02T06:30:00Z").toEpochMilli(),
                first.getEndMs());
    }

    @Test
    void earlyAndLateCancellationsGetDifferentStates() {
        SteppingClock earlyClock = new SteppingClock(Instant.parse("2026-03-01T05:00:00Z"));
        ReservationService earlyService = new ReservationService(earlyClock);
        earlyService.addLab("Main Lab", 10);
        Booking early = earlyService.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        earlyService.cancelBooking(early.getId(), "stu1", false, null);
        assertEquals(BookingState.CANCELLED, early.getState());
        assertTrue(early.getNote().contains("early"));

        SteppingClock lateClock = new SteppingClock(Instant.parse("2026-03-02T05:40:00Z"));
        ReservationService lateService = new ReservationService(lateClock);
        lateService.addLab("Main Lab", 10);
        Booking late = lateService.bookSlot("L1", 2, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        lateService.cancelBooking(late.getId(), "stu1", false, null);
        assertEquals(BookingState.LATE_CANCELLED, late.getState());

        SteppingClock adminClock = new SteppingClock(START);
        ReservationService adminService = new ReservationService(adminClock);
        adminService.addLab("Main Lab", 10);
        Booking adminCase = adminService.bookSlot("L1", 3, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        adminService.cancelBooking(adminCase.getId(), "stu1", true, "lab needed");
        assertEquals(BookingState.ADMIN_CANCELLED, adminCase.getState());
        assertEquals(0, adminService.activeStrikes("stu1"), "no penalty for admin cancels");
    }

    @Test
    void checkInEarlyCheckOutFreesTheSeat() {
        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        assertThrows(IllegalArgumentException.class,
                () -> reservations.checkIn(booking.getId(), "stu1"), "check-in opens at start");
        clock.set(Instant.parse("2026-03-02T06:05:00Z")); // 09:05 local
        reservations.checkIn(booking.getId(), "stu1");
        assertEquals(BookingState.CHECKED_IN, booking.getState());
        reservations.checkOut(booking.getId(), "stu1");
        assertEquals(BookingState.COMPLETED, booking.getState());
        assertTrue(booking.getNote().contains("early"), "checked out before the end");
        assertFalse(reservations.findLab("L1").getSeats().get(0).isReserved(),
                "the seat is free again");
    }

    @Test
    void pastTheGracePeriodWithoutCheckInBecomesANoShow() {
        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        clock.set(Instant.parse("2026-03-02T06:20:00Z")); // 09:20 local, grace ends 09:15
        reservations.processDueEvents();
        assertEquals(BookingState.NO_SHOW, booking.getState());
        assertEquals(1, reservations.activeStrikes("stu1"));
        assertFalse(reservations.findLab("L1").getSeats().get(0).isReserved(),
                "the no-show seat is released");
        assertTrue(reservations.notificationsFor("stu1").stream()
                .anyMatch(n -> n.message().contains("released")));
    }

    @Test
    void strikesPauseBookingsUntilAnAdminResetsThem() {
        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        for (int day = 0; day < 3; day++) {
            clock.set(START.plusSeconds(day * 86_400L));
            Booking booking = reservations.bookSlot("L1", 1 + day, "stu1",
                    local("2026-03-0" + (2 + day) + "T09:00"),
                    local("2026-03-0" + (2 + day) + "T10:00"));
            clock.set(START.plusSeconds(day * 86_400L + 4800));
            reservations.processDueEvents();
            assertEquals(BookingState.NO_SHOW, booking.getState());
        }
        assertEquals(3, reservations.activeStrikes("stu1"));
        assertTrue(reservations.bookingPaused("stu1"));
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 5,
                "stu1", local("2026-03-05T09:00"), local("2026-03-05T10:00")),
                "paused accounts cannot book");
        assertFalse(reservations.reserveSeat("L1", 5, "stu1"),
                "paused accounts cannot walk in either");
        reservations.waiveStrikes("stu1");
        assertFalse(reservations.bookingPaused("stu1"));
    }

    @Test
    void checkedInBookingsCompleteAtTheirEnd() {
        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        clock.set(Instant.parse("2026-03-02T06:05:00Z"));
        reservations.checkIn(booking.getId(), "stu1");
        clock.set(Instant.parse("2026-03-02T10:05:00Z"));
        reservations.processDueEvents();
        assertEquals(BookingState.COMPLETED, booking.getState());
    }

    @Test
    void waitlistOffersFreeWindowsAndClaimsThem() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        Booking booked = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        long entry = reservations.joinWaitlist("L1", "stu2",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        assertEquals(entry, reservations.joinWaitlist("L1", "stu2",
                local("2026-03-02T09:00"), local("2026-03-02T10:00")),
                "joining twice dedupes");
        reservations.cancelBooking(booked.getId(), "stu1", false, null);
        assertEquals(WaitlistRecord.OFFERED, reservations.getWaitlist().get(0).status());
        assertTrue(reservations.notificationsFor("stu2").get(0).message().contains("free"));
        String confirmation = reservations.claimWaitlistOffer(entry, "stu2", 0);
        assertTrue(confirmation.contains("Seat"));
        assertEquals(WaitlistRecord.CLAIMED, reservations.getWaitlist().get(0).status());
        assertEquals(1, reservations.getReservationCount("stu2"));
    }

    @Test
    void expiredOffersPassTheWindowToTheNextStudent() {
        SteppingClock clock = new SteppingClock(START);
        ReservationService reservations = new ReservationService(clock);
        reservations.addLab("Main Lab", 10);
        Booking booked = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        reservations.joinWaitlist("L1", "stu1", local("2026-03-02T09:00"),
                local("2026-03-02T10:00"));
        long second = reservations.joinWaitlist("L1", "stu2", local("2026-03-02T09:00"),
                local("2026-03-02T10:00"));
        reservations.cancelBooking(booked.getId(), "stu1", false, null);
        assertEquals(WaitlistRecord.OFFERED, reservations.getWaitlist().get(0).status());
        clock.set(Instant.parse("2026-03-02T05:11:00Z")); // past the 10-minute claim window
        reservations.processDueEvents();
        assertEquals(WaitlistRecord.EXPIRED, reservations.getWaitlist().get(0).status());
        assertEquals(WaitlistRecord.OFFERED, reservations.getWaitlist().get(1).status(),
                "the next student gets the offer");
        String confirmation = reservations.claimWaitlistOffer(second, "stu2", 0);
        assertTrue(confirmation.contains("Seat"));
    }

    @Test
    void weeklyBlocksAndEmergencyClosuresBlockAndCancelWithoutPenalty() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        reservations.addRecurringBlock(null, "CS2010 class", DayOfWeek.WEDNESDAY,
                8 * 60, 10 * 60);
        // 2026-03-04 is a Wednesday
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu1", local("2026-03-04T09:00"), local("2026-03-04T10:00")));

        SteppingClock clock = new SteppingClock(START);
        ReservationService closureService = new ReservationService(clock);
        closureService.addLab("Main Lab", 10);
        Booking booking = closureService.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        closureService.addClosure("L1", "burst pipe",
                Instant.parse("2026-03-02T06:00:00Z"), Instant.parse("2026-03-02T09:00:00Z"));
        assertEquals(BookingState.ADMIN_CANCELLED, booking.getState());
        assertTrue(booking.getNote().contains("burst pipe"));
        assertEquals(0, closureService.activeStrikes("stu1"));
        assertTrue(closureService.notificationsFor("stu1").get(0).message()
                .contains("without penalty"));
        clock.set(Instant.parse("2026-03-02T06:30:00Z")); // inside the closure
        assertThrows(IllegalArgumentException.class, () -> closureService.bookNow("L1", 2,
                "stu2", 30), "the lab is closed right now");
    }

    @Test
    void reportingABrokenSeatFreesItAndSuggestsAnother() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        String answer = reservations.reportSeatProblem("L1", 1, "stu1", "burnt smell");
        assertTrue(answer.contains("free seat"), answer);
        assertTrue(reservations.findLab("L1").getSeats().get(0).isUnderMaintenance());
        assertEquals(BookingState.ADMIN_CANCELLED, booking.getState());
        assertTrue(reservations.notificationsFor("stu1").get(0).message()
                .contains("maintenance"));
        assertThrows(IllegalArgumentException.class, () -> reservations.bookSlot("L1", 1,
                "stu2", local("2026-03-02T09:00"), local("2026-03-02T10:00")),
                "a maintenance seat cannot be booked");
        reservations.clearMaintenance("L1", 1);
        assertFalse(reservations.findLab("L1").getSeats().get(0).isUnderMaintenance());
    }

    @Test
    void walkInBookNowRespectsClosedHoursAndPolicy() {
        ReservationService reservations = new ReservationService(new SteppingClock(START));
        reservations.addLab("Main Lab", 10);
        Booking booking = reservations.bookNow("L1", 1, "stu1", 60);
        assertEquals(BookingState.RESERVED, booking.getState());
        assertThrows(IllegalArgumentException.class,
                () -> reservations.bookNow("L1", 2, "stu2", 20), "below the minimum slot");
        assertThrows(IllegalArgumentException.class,
                () -> reservations.bookNow("L1", 2, "stu2", 300), "above the maximum slot");
    }

    @Test
    void policyLimitsPersistThroughTheConfigRepository() throws Exception {
        com.group9.labseat.store.EmbeddedStore store = new com.group9.labseat.store.EmbeddedStore(
                java.nio.file.Files.createTempFile("policy", ".store"));
        try {
            ReservationService saved = new ReservationService(new SteppingClock(START),
                    null, null, store, store);
            saved.policy().setMaxSlotMinutes(120);
            saved.persistPolicy();
            ReservationService reloaded = new ReservationService(new SteppingClock(START),
                    null, null, store, store);
            reloaded.loadScheduleFrom(store, store);
            assertEquals(120, reloaded.policy().getMaxSlotMinutes());
        } finally {
            store.close();
        }
    }
}
