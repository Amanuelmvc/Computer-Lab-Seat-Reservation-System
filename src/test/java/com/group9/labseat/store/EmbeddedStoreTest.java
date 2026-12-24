package com.group9.labseat.store;

import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.LabRecord;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.SeatRecord;
import com.group9.labseat.repo.UserRecord;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Embedded store: file round trips, overlap rules, two instances, atomic import. */
class EmbeddedStoreTest {

    @TempDir
    Path tempDir;

    private EmbeddedStore store(String name) throws Exception {
        return new EmbeddedStore(tempDir.resolve(name));
    }

    private static void seedPeople(EmbeddedStore store) throws Exception {
        store.upsert(new UserRecord("ADMIN", "admin1", "Admin One", "hash1", true, false, List.of()));
        store.upsert(new UserRecord("STUDENT", "stuA", "Student A", "hash2", true, false, List.of()));
        store.upsert(new UserRecord("STUDENT", "stuB", "Student B", "hash3", true, false, List.of()));
        store.upsert(new LabRecord("L1", "Main Lab", "Africa/Addis_Ababa", List.of(
                new SeatRecord(1, SeatRecord.AVAILABLE),
                new SeatRecord(2, SeatRecord.MAINTENANCE))));
        store.upsert(new LabRecord("L2", "Second Lab", "Africa/Addis_Ababa", List.of(
                new SeatRecord(1, SeatRecord.AVAILABLE))));
    }

    private static BookingRecord slot(String lab, int seat, String student,
            String startIso, int minutes) {
        long start = Instant.parse(startIso).toEpochMilli();
        return new BookingRecord(0, lab, seat, student, start, start + minutes * 60_000L,
                "RESERVED", start, null, null);
    }

    private static BookingRecord walkIn(String lab, int seat, String student, String startIso) {
        long start = Instant.parse(startIso).toEpochMilli();
        return new BookingRecord(0, lab, seat, student, start, null, "RESERVED", start, null, null);
    }

    @Test
    void freshStoreUsesTheCurrentFormat() throws Exception {
        try (EmbeddedStore ignored = store("fresh.store")) {
            assertEquals(EmbeddedStore.SCHEMA_VERSION, ignored.schemaVersion());
        }
    }

    @Test
    void usersAndLabsRoundTripThroughTheFile() throws Exception {
        EmbeddedStore store = store("roundtrip.store");
        seedPeople(store);
        store.close();
        // a brand new instance must read the same records back from the file
        try (EmbeddedStore reopened = store("roundtrip.store")) {
            List<UserRecord> users = reopened.findAll();
            assertEquals(3, users.size());
            assertTrue(users.stream().anyMatch(u -> "ADMIN".equals(u.role())));
            List<LabRecord> labs = reopened.findAllLabs();
            assertEquals("MAINTENANCE", labs.stream().filter(l -> l.id().equals("L1")).findFirst()
                    .orElseThrow().seats().stream().filter(s -> s.number() == 2).findFirst()
                    .orElseThrow().status());
        }
    }

    @Test
    void overlappingSlotOnTheSameSeatIsRejectedEvenAcrossInstances() throws Exception {
        Path file = tempDir.resolve("race.store");
        try (EmbeddedStore first = new EmbeddedStore(file);
             EmbeddedStore second = new EmbeddedStore(file)) {
            seedPeople(first);
            first.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            assertThrows(OverlapConflictException.class,
                    () -> second.insert(slot("L1", 1, "stuB", "2026-02-01T10:30:00Z", 60)));
        }
    }

    @Test
    void backToBackSlotsOnOneSeatAreAllowed() throws Exception {
        try (EmbeddedStore store = store("backtoback.store")) {
            seedPeople(store);
            store.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            store.insert(slot("L1", 1, "stuB", "2026-02-01T11:00:00Z", 60));
            assertEquals(2, store.findAllBookings().size());
        }
    }

    @Test
    void studentCannotOverlapSlotsAcrossLabs() throws Exception {
        try (EmbeddedStore store = store("studentoverlap.store")) {
            seedPeople(store);
            store.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            assertThrows(OverlapConflictException.class,
                    () -> store.insert(slot("L2", 1, "stuA", "2026-02-01T10:30:00Z", 60)));
            store.insert(slot("L2", 1, "stuB", "2026-02-01T10:30:00Z", 60));
            store.insert(slot("L2", 1, "stuA", "2026-02-01T12:00:00Z", 30));
            assertEquals(3, store.findAllBookings().size());
        }
    }

    @Test
    void openEndedWalkInsBehaveLikeLegacyReservations() throws Exception {
        try (EmbeddedStore store = store("walkin.store")) {
            seedPeople(store);
            store.insert(walkIn("L1", 1, "stuA", "2026-02-01T09:00:00Z"));
            store.insert(walkIn("L1", 2, "stuA", "2026-02-01T09:00:00Z"));
            assertThrows(OverlapConflictException.class,
                    () -> store.insert(walkIn("L1", 1, "stuB", "2026-02-01T09:00:00Z")),
                    "a second walk-in on the same seat must be refused");
            assertThrows(OverlapConflictException.class,
                    () -> store.insert(slot("L2", 1, "stuA", "2026-02-01T14:00:00Z", 60)),
                    "a timed slot is refused while the student holds a walk-in");
            store.insert(slot("L2", 1, "stuB", "2026-02-01T14:00:00Z", 60));
            assertEquals(3, store.findAllBookings().size());
        }
    }

    @Test
    void cancelledBookingsFreeTheSeat() throws Exception {
        try (EmbeddedStore store = store("cancel.store")) {
            seedPeople(store);
            BookingRecord booking = store.insert(slot("L1", 1, "stuA",
                    "2026-02-01T10:00:00Z", 60));
            store.update(booking.withState("CANCELLED", booking.startMs(), null));
            store.insert(slot("L1", 1, "stuB", "2026-02-01T10:30:00Z", 30));
            assertEquals(2, store.findAllBookings().size());
        }
    }

    @Test
    void importSnapshotIsAtomicWhenARowViolatesConstraints() throws Exception {
        try (EmbeddedStore store = store("atomic.store")) {
            seedPeople(store);
            List<UserRecord> users = store.findAll();
            List<LabRecord> labs = store.findAllLabs();
            BookingRecord ghost = slot("L1", 1, "ghost", "2026-02-01T08:00:00Z", 30);
            assertThrows(IllegalArgumentException.class, () -> store.importSnapshot(users, labs,
                    List.of(ghost)));
            assertEquals(3, store.findAll().size(), "previous users must survive");
            assertEquals(0, store.findAllBookings().size(), "no partial booking may appear");
        }
    }

    @Test
    void deletedLabsTakeTheirSeatsAndBookingsWithThem() throws Exception {
        try (EmbeddedStore store = store("deletelab.store")) {
            seedPeople(store);
            store.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            store.deleteLab("L1");
            assertEquals(1, store.findAllLabs().size());
            assertEquals(0, store.findAllBookings().size());
        }
    }

    @Test
    void anEmptyStoreLooksEmpty() throws Exception {
        try (EmbeddedStore store = store("empty.store")) {
            assertTrue(store.isEmpty());
            seedPeople(store);
            assertFalse(store.isEmpty());
        }
    }
}
