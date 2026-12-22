package com.group9.labseat.store;

import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.LabRecord;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.SeatRecord;
import com.group9.labseat.repo.UserRecord;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** SQLite store: schema migrations, round trips, overlap triggers, atomic import. */
class SqliteStoreTest {

    @TempDir
    Path tempDir;

    private SqliteStore store(String name) throws Exception {
        return new SqliteStore(tempDir.resolve(name));
    }

    private static void seedPeople(SqliteStore store) throws Exception {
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
    void freshDatabaseMigratesToTheCurrentSchema() throws Exception {
        try (SqliteStore ignored = store("fresh.db")) {
            assertEquals(SqliteStore.SCHEMA_VERSION, ignored.schemaVersion());
        }
    }

    @Test
    void usersAndLabsRoundTrip() throws Exception {
        try (SqliteStore store = store("roundtrip.db")) {
            seedPeople(store);
            List<UserRecord> users = store.findAll();
            assertEquals(3, users.size());
            assertTrue(users.stream().anyMatch(u -> "ADMIN".equals(u.role())));
            List<LabRecord> labs = store.findAllLabs();
            assertEquals("MAINTENANCE", labs.stream().filter(l -> l.id().equals("L1")).findFirst()
                    .orElseThrow().seats().stream().filter(s -> s.number() == 2).findFirst()
                    .orElseThrow().status());
        }
    }

    @Test
    void overlappingSlotOnTheSameSeatIsRejectedEvenAcrossConnections() throws Exception {
        Path db = tempDir.resolve("race.db");
        try (SqliteStore first = new SqliteStore(db);
             SqliteStore second = new SqliteStore(db)) {
            seedPeople(first);
            first.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            assertThrows(OverlapConflictException.class,
                    () -> second.insert(slot("L1", 1, "stuB", "2026-02-01T10:30:00Z", 60)));
        }
    }

    @Test
    void backToBackSlotsOnOneSeatAreAllowed() throws Exception {
        try (SqliteStore store = store("backtoback.db")) {
            seedPeople(store);
            store.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            store.insert(slot("L1", 1, "stuB", "2026-02-01T11:00:00Z", 60));
            assertEquals(2, store.findAllBookings().size());
        }
    }

    @Test
    void studentCannotOverlapSlotsAcrossLabs() throws Exception {
        try (SqliteStore store = store("studentoverlap.db")) {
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
        try (SqliteStore store = store("walkin.db")) {
            seedPeople(store);
            store.insert(walkIn("L1", 1, "stuA", "2026-02-01T09:00:00Z"));
            store.insert(walkIn("L1", 2, "stuA", "2026-02-01T09:00:00Z"));
            assertThrows(OverlapConflictException.class,
                    () -> store.insert(walkIn("L1", 1, "stuB", "2026-02-01T09:00:00Z")),
                    "a second walk-in on the same seat must be refused");
            store.insert(slot("L2", 1, "stuA", "2026-02-01T14:00:00Z", 60));
            assertEquals(3, store.findAllBookings().size());
        }
    }

    @Test
    void cancelledBookingsFreeTheSeat() throws Exception {
        try (SqliteStore store = store("cancel.db")) {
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
        try (SqliteStore store = store("atomic.db")) {
            seedPeople(store);
            List<UserRecord> users = store.findAll();
            List<LabRecord> labs = store.findAllLabs();
            BookingRecord ghost = slot("L1", 1, "ghost", "2026-02-01T08:00:00Z", 30);
            assertThrows(SQLException.class, () -> store.importSnapshot(users, labs,
                    List.of(ghost)));
            assertEquals(3, store.findAll().size(), "previous users must survive");
            assertEquals(0, store.findAllBookings().size(), "no partial booking may appear");
        }
    }

    @Test
    void deletedLabsTakeTheirSeatsAndBookingsWithThem() throws Exception {
        try (SqliteStore store = store("deletelab.db")) {
            seedPeople(store);
            store.insert(slot("L1", 1, "stuA", "2026-02-01T10:00:00Z", 60));
            store.deleteLab("L1");
            assertEquals(1, store.findAllLabs().size());
            assertEquals(0, store.findAllBookings().size());
        }
    }

    @Test
    void anEmptyStoreLooksEmpty() throws Exception {
        try (SqliteStore store = store("empty.db")) {
            assertTrue(store.isEmpty());
            seedPeople(store);
            assertFalse(store.isEmpty());
        }
    }
}
