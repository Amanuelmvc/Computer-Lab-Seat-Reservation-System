package com.group9.labseat;

import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.WaitlistRecord;
import com.group9.labseat.store.EmbeddedStore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The schedule engine on the real embedded store: persistence across restarts,
 * store-level conflict detection, strikes and waitlist rows.
 */
class BookingScheduleEmbeddedTest {

    @TempDir
    Path tempDir;

    private static LocalDateTime local(String iso) {
        return LocalDateTime.parse(iso);
    }

    @Test
    void slotBookingsSurviveARestartAndTheStoreGuardsTheSlots() throws Exception {
        Path file = tempDir.resolve("schedule.store");
        SteppingClock clock = new SteppingClock(Instant.parse("2026-03-02T05:00:00Z"));
        ReservationService first = new ReservationService(clock, store(file), store(file),
                store(file), store(file));
        first.addLab("Main Lab", 10);
        registerStudents(store(file), clock);
        Booking booking = first.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        assertTrue(booking.getId() > 0, "the store assigned the booking id");

        // a second service instance on the same files sees the booking
        ReservationService reopened = new ReservationService(clock, store(file), store(file),
                store(file), store(file));
        reopened.loadFrom(store(file), store(file));
        reopened.loadScheduleFrom(store(file), store(file));
        assertEquals(1, reopened.getBookings().size());
        assertEquals(BookingState.RESERVED, reopened.getBookings().get(0).getState());
        assertTrue(reopened.findLab("L1").getSeats().get(0).isReserved());

        // an overlapping slot on the same seat hits the store's overlap check
        assertThrows(OverlapConflictException.class,
                () -> reopened.bookSlot("L1", 1, "stu2",
                        local("2026-03-02T09:30"), local("2026-03-02T10:30")));

        // cancelling is written through and survives another restart
        reopened.cancelBooking(booking.getId(), "stu1", false, null);
        ReservationService again = new ReservationService(clock, store(file), store(file),
                store(file), store(file));
        again.loadFrom(store(file), store(file));
        assertEquals(BookingState.CANCELLED, again.getBookings().get(0).getState());
        assertEquals(0, again.getReservedSeatCount("L1"));
    }

    @Test
    void strikesWaitlistNotificationsAndAuditPersist() throws Exception {
        Path file = tempDir.resolve("events.store");
        SteppingClock clock = new SteppingClock(Instant.parse("2026-03-02T05:00:00Z"));
        ReservationService service = new ReservationService(clock, store(file), store(file),
                store(file), store(file));
        service.addLab("Main Lab", 10);
        registerStudents(store(file), clock);
        Booking booking = service.bookSlot("L1", 1, "stu1",
                local("2026-03-02T09:00"), local("2026-03-02T10:00"));
        service.joinWaitlist("L1", "stu2", local("2026-03-02T09:00"),
                local("2026-03-02T10:00"));
        clock.set(Instant.parse("2026-03-02T06:20:00Z"));
        service.processDueEvents();

        ReservationService reopened = new ReservationService(clock, store(file), store(file),
                store(file), store(file));
        reopened.loadFrom(store(file), store(file));
        reopened.loadScheduleFrom(store(file), store(file));
        assertEquals(1, reopened.activeStrikes("stu1"));
        assertEquals(WaitlistRecord.OFFERED, reopened.getWaitlist().get(0).status(),
                "the freed window was offered to the waiting student");
        assertTrue(reopened.notificationsFor("stu1").stream()
                .anyMatch(n -> n.message().contains("released")));
        assertTrue(reopened.getAuditTrail().stream()
                .anyMatch(entry -> "book".equals(entry.action())));
        assertEquals(BookingState.NO_SHOW,
                reopened.getBookings().stream()
                        .filter(b -> b.getId() == booking.getId()).findFirst().orElseThrow()
                        .getState());
    }

    private static EmbeddedStore store(Path file) throws Exception {
        return new EmbeddedStore(file);
    }

    private static void registerStudents(EmbeddedStore store, SteppingClock clock)
            throws Exception {
        AccountService accounts = new AccountService(clock, store);
        accounts.registerStudent("stu1", "Student One", "pass1234".toCharArray());
        accounts.registerStudent("stu2", "Student Two", "pass4567".toCharArray());
    }
}
