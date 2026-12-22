package com.group9.labseat.store;

import com.group9.labseat.repo.AccountRepository;
import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.BookingRepository;
import com.group9.labseat.repo.LabRecord;
import com.group9.labseat.repo.LabRepository;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.SeatRecord;
import com.group9.labseat.repo.UserRecord;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * SQLite implementation of the repository interfaces. Writes run inside
 * IMMEDIATE transactions guarded by triggers, so simultaneous users or
 * processes can never create overlapping active bookings. The schema evolves
 * through numbered migrations tracked with PRAGMA user_version.
 */
public final class SqliteStore implements AccountRepository, LabRepository, BookingRepository,
        AutoCloseable {

    public static final int SCHEMA_VERSION = 3;
    private static final String OPEN_ENDED = String.valueOf(Long.MAX_VALUE);

    private final Connection connection;

    public SqliteStore(Path dbFile) throws SQLException {
        this.connection = DriverManager.getConnection(
                "jdbc:sqlite:" + dbFile.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA busy_timeout=5000");
            statement.execute("PRAGMA foreign_keys=ON");
        }
        migrate();
    }

    // ------------------------------------------------------------ migrations

    private void migrate() throws SQLException {
        int version = readUserVersion();
        if (version < 1) {
            applyMigration1();
        }
        if (version < 2) {
            applyMigration2();
        }
        if (version < 3) {
            applyMigration3();
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
        }
    }

    private int readUserVersion() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("PRAGMA user_version")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private void applyMigration1() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS users ("
                    + "id TEXT PRIMARY KEY,"
                    + "role TEXT NOT NULL CHECK (role IN ('STUDENT','ADMIN')),"
                    + "name TEXT NOT NULL,"
                    + "credential_hash TEXT NOT NULL,"
                    + "active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0,1)),"
                    + "must_change_password INTEGER NOT NULL DEFAULT 0,"
                    + "recovery_hashes TEXT NOT NULL DEFAULT '')");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS labs ("
                    + "id TEXT PRIMARY KEY,"
                    + "name TEXT NOT NULL,"
                    + "zone_id TEXT NOT NULL DEFAULT 'Africa/Addis_Ababa')");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS seats ("
                    + "lab_id TEXT NOT NULL REFERENCES labs(id) ON DELETE CASCADE,"
                    + "number INTEGER NOT NULL CHECK (number >= 1),"
                    + "status TEXT NOT NULL DEFAULT 'AVAILABLE'"
                    + " CHECK (status IN ('AVAILABLE','MAINTENANCE')),"
                    + "PRIMARY KEY (lab_id, number))");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS bookings ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "lab_id TEXT NOT NULL REFERENCES labs(id) ON DELETE CASCADE,"
                    + "seat_number INTEGER NOT NULL,"
                    + "student_id TEXT NOT NULL REFERENCES users(id),"
                    + "start_ms INTEGER NOT NULL,"
                    + "end_ms INTEGER,"
                    + "state TEXT NOT NULL CHECK (state IN ('RESERVED','CHECKED_IN','COMPLETED',"
                    + "'CANCELLED','LATE_CANCELLED','ADMIN_CANCELLED','NO_SHOW','WAITLISTED')),"
                    + "created_ms INTEGER NOT NULL,"
                    + "decided_ms INTEGER,"
                    + "note TEXT)");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_bookings_seat"
                    + " ON bookings (lab_id, seat_number, state)");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_bookings_student"
                    + " ON bookings (student_id, state)");
            statement.executeUpdate("CREATE TRIGGER IF NOT EXISTS trg_no_seat_overlap_insert"
                    + " BEFORE INSERT ON bookings"
                    + " WHEN NEW.state IN ('RESERVED','CHECKED_IN') AND EXISTS ("
                    + "SELECT 1 FROM bookings b WHERE b.lab_id = NEW.lab_id"
                    + " AND b.seat_number = NEW.seat_number"
                    + " AND b.state IN ('RESERVED','CHECKED_IN')"
                    + " AND b.start_ms < COALESCE(NEW.end_ms, " + OPEN_ENDED + ")"
                    + " AND NEW.start_ms < COALESCE(b.end_ms, " + OPEN_ENDED + "))"
                    + " BEGIN SELECT RAISE(ABORT, 'seat overlap'); END");
            statement.executeUpdate("CREATE TRIGGER IF NOT EXISTS trg_no_seat_overlap_update"
                    + " BEFORE UPDATE OF lab_id, seat_number, student_id, start_ms, end_ms, state"
                    + " ON bookings"
                    + " WHEN NEW.state IN ('RESERVED','CHECKED_IN') AND EXISTS ("
                    + "SELECT 1 FROM bookings b WHERE b.id <> NEW.id"
                    + " AND b.lab_id = NEW.lab_id AND b.seat_number = NEW.seat_number"
                    + " AND b.state IN ('RESERVED','CHECKED_IN')"
                    + " AND b.start_ms < COALESCE(NEW.end_ms, " + OPEN_ENDED + ")"
                    + " AND NEW.start_ms < COALESCE(b.end_ms, " + OPEN_ENDED + "))"
                    + " BEGIN SELECT RAISE(ABORT, 'seat overlap'); END");
            statement.executeUpdate("CREATE TRIGGER IF NOT EXISTS trg_no_student_overlap_insert"
                    + " BEFORE INSERT ON bookings"
                    + " WHEN NEW.state IN ('RESERVED','CHECKED_IN') AND NEW.end_ms IS NOT NULL"
                    + " AND EXISTS (SELECT 1 FROM bookings b WHERE b.student_id = NEW.student_id"
                    + " AND b.id <> NEW.id AND b.state IN ('RESERVED','CHECKED_IN')"
                    + " AND b.end_ms IS NOT NULL"
                    + " AND b.start_ms < NEW.end_ms AND NEW.start_ms < b.end_ms)"
                    + " BEGIN SELECT RAISE(ABORT, 'student overlap'); END");
            statement.executeUpdate("CREATE TRIGGER IF NOT EXISTS trg_no_student_overlap_update"
                    + " BEFORE UPDATE OF lab_id, seat_number, student_id, start_ms, end_ms, state"
                    + " ON bookings"
                    + " WHEN NEW.state IN ('RESERVED','CHECKED_IN') AND NEW.end_ms IS NOT NULL"
                    + " AND EXISTS (SELECT 1 FROM bookings b WHERE b.student_id = NEW.student_id"
                    + " AND b.id <> NEW.id AND b.state IN ('RESERVED','CHECKED_IN')"
                    + " AND b.end_ms IS NOT NULL"
                    + " AND b.start_ms < NEW.end_ms AND NEW.start_ms < b.end_ms)"
                    + " BEGIN SELECT RAISE(ABORT, 'student overlap'); END");
        }
    }

    private void applyMigration3() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE bookings ADD COLUMN recorded_at TEXT");
        }
    }

    private void applyMigration2() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS audit_log ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "actor TEXT NOT NULL, action TEXT NOT NULL,"
                    + "detail TEXT NOT NULL, at_ms INTEGER NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS notifications ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "user_id TEXT NOT NULL, message TEXT NOT NULL,"
                    + "created_ms INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS config ("
                    + "key TEXT PRIMARY KEY, value TEXT NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS blackouts ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "lab_id TEXT, reason TEXT NOT NULL,"
                    + "weekly INTEGER NOT NULL DEFAULT 0,"
                    + "day_of_week INTEGER, start_minute INTEGER, end_minute INTEGER,"
                    + "start_ms INTEGER, end_ms INTEGER,"
                    + "CHECK (weekly IN (0,1)))");
        }
    }

    /** Current schema version of the opened database file. */
    public int schemaVersion() throws SQLException {
        return readUserVersion();
    }

    // ------------------------------------------------------------ accounts

    @Override
    public List<UserRecord> findAll() throws SQLException {
        List<UserRecord> users = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT role, id, name, credential_hash, active, must_change_password,"
                             + " recovery_hashes FROM users ORDER BY rowid")) {
            while (rows.next()) {
                users.add(new UserRecord(rows.getString(1), rows.getString(2),
                        rows.getString(3), rows.getString(4), rows.getInt(5) == 1,
                        rows.getInt(6) == 1, readHashes(rows.getString(7))));
            }
        }
        return users;
    }

    @Override
    public void upsert(UserRecord user) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO users (id, role, name, credential_hash, active,"
                        + " must_change_password, recovery_hashes) VALUES (?,?,?,?,?,?,?)"
                        + " ON CONFLICT(id) DO UPDATE SET role=excluded.role,"
                        + " name=excluded.name, credential_hash=excluded.credential_hash,"
                        + " active=excluded.active,"
                        + " must_change_password=excluded.must_change_password,"
                        + " recovery_hashes=excluded.recovery_hashes")) {
            statement.setString(1, user.id());
            statement.setString(2, user.role());
            statement.setString(3, user.name());
            statement.setString(4, user.credentialHash());
            statement.setInt(5, user.active() ? 1 : 0);
            statement.setInt(6, user.mustChangePassword() ? 1 : 0);
            statement.setString(7, writeHashes(user.recoveryHashes()));
            statement.executeUpdate();
        }
    }

    @Override
    public void delete(String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM users WHERE id = ?")) {
            statement.setString(1, id);
            statement.executeUpdate();
        }
    }

    // ------------------------------------------------------------ labs

    @Override
    public List<LabRecord> findAllLabs() throws SQLException {
        List<LabRecord> labs = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT id, name, zone_id FROM labs ORDER BY id")) {
            while (rows.next()) {
                String labId = rows.getString(1);
                labs.add(new LabRecord(labId, rows.getString(2), rows.getString(3),
                        readSeats(labId)));
            }
        }
        return labs;
    }

    private List<SeatRecord> readSeats(String labId) throws SQLException {
        List<SeatRecord> seats = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT number, status FROM seats WHERE lab_id = ? ORDER BY number")) {
            statement.setString(1, labId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    seats.add(new SeatRecord(rows.getInt(1), rows.getString(2)));
                }
            }
        }
        return seats;
    }

    @Override
    public void upsert(LabRecord lab) throws SQLException {
        try {
            begin();
            upsertLabRow(lab);
            commit();
        } catch (SQLException exception) {
            rollback();
            throw exception;
        }
    }

    private void upsertLabRow(LabRecord lab) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO labs (id, name, zone_id) VALUES (?,?,?)"
                        + " ON CONFLICT(id) DO UPDATE SET name=excluded.name,"
                        + " zone_id=excluded.zone_id")) {
            statement.setString(1, lab.id());
            statement.setString(2, lab.name());
            statement.setString(3, lab.zoneId());
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO seats (lab_id, number, status) VALUES (?,?,?)"
                        + " ON CONFLICT(lab_id, number) DO UPDATE SET status=excluded.status")) {
            for (int number = 1; number <= lab.seats().size(); number++) {
                statement.setString(1, lab.id());
                statement.setInt(2, number);
                statement.setString(3, lab.seats().get(number - 1).status());
                statement.executeUpdate();
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM seats WHERE lab_id = ? AND number > ?")) {
            statement.setString(1, lab.id());
            statement.setInt(2, lab.seats().size());
            statement.executeUpdate();
        }
    }

    @Override
    public void deleteLab(String labId) throws SQLException {
        try {
            begin();
            try (PreparedStatement bookings = connection.prepareStatement(
                    "DELETE FROM bookings WHERE lab_id = ?");
                 PreparedStatement seats = connection.prepareStatement(
                    "DELETE FROM seats WHERE lab_id = ?");
                 PreparedStatement labs = connection.prepareStatement(
                    "DELETE FROM labs WHERE id = ?")) {
                bookings.setString(1, labId);
                bookings.executeUpdate();
                seats.setString(1, labId);
                seats.executeUpdate();
                labs.setString(1, labId);
                labs.executeUpdate();
            }
            commit();
        } catch (SQLException exception) {
            rollback();
            throw exception;
        }
    }

    @Override
    public void updateSeat(String labId, int seatNumber, String status) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE seats SET status = ? WHERE lab_id = ? AND number = ?")) {
            statement.setString(1, status);
            statement.setString(2, labId);
            statement.setInt(3, seatNumber);
            statement.executeUpdate();
        }
    }

    // ------------------------------------------------------------ bookings

    @Override
    public BookingRecord insert(BookingRecord booking) throws SQLException {
        try {
            begin();
            long id = insertBookingRow(booking);
            commit();
            return booking.withId(id);
        } catch (SQLException exception) {
            rollback();
            throwIfOverlap(exception);
            throw exception;
        }
    }

    private long insertBookingRow(BookingRecord booking) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO bookings (lab_id, seat_number, student_id, start_ms, end_ms,"
                        + " state, created_ms, decided_ms, note, recorded_at)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            bindBooking(statement, booking);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    @Override
    public void update(BookingRecord booking) throws SQLException {
        try {
            begin();
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE bookings SET lab_id = ?, seat_number = ?, student_id = ?,"
                            + " start_ms = ?, end_ms = ?, state = ?, decided_ms = ?, note = ?,"
                            + " recorded_at = ? WHERE id = ?")) {
                statement.setString(1, booking.labId());
                statement.setInt(2, booking.seatNumber());
                statement.setString(3, booking.studentId());
                statement.setLong(4, booking.startMs());
                if (booking.endMs() == null) {
                    statement.setNull(5, java.sql.Types.BIGINT);
                } else {
                    statement.setLong(5, booking.endMs());
                }
                statement.setString(6, booking.state());
                if (booking.decidedMs() == null) {
                    statement.setNull(7, java.sql.Types.BIGINT);
                } else {
                    statement.setLong(7, booking.decidedMs());
                }
                statement.setString(8, booking.note());
                statement.setString(9, booking.recordedAt());
                statement.setLong(10, booking.id());
                statement.executeUpdate();
            }
            commit();
        } catch (SQLException exception) {
            rollback();
            throwIfOverlap(exception);
            throw exception;
        }
    }

    @Override
    public List<BookingRecord> findAllBookings() throws SQLException {
        List<BookingRecord> bookings = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT id, lab_id, seat_number, student_id, start_ms, end_ms, state,"
                             + " created_ms, decided_ms, note, recorded_at"
                             + " FROM bookings ORDER BY id")) {
            while (rows.next()) {
                bookings.add(new BookingRecord(rows.getLong(1), rows.getString(2),
                        rows.getInt(3), rows.getString(4), rows.getLong(5),
                        rows.getObject(6) == null ? null : rows.getLong(6),
                        rows.getString(7), rows.getLong(8),
                        rows.getObject(9) == null ? null : rows.getLong(9),
                        rows.getString(10), rows.getString(11)));
            }
        }
        return bookings;
    }

    @Override
    public void deleteForLab(String labId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM bookings WHERE lab_id = ?")) {
            statement.setString(1, labId);
            statement.executeUpdate();
        }
    }

    // ------------------------------------------------------------ import

    /** Replaces every table with the given records inside one transaction. */
    public void importSnapshot(List<UserRecord> users, List<LabRecord> labs,
            List<BookingRecord> bookings) throws SQLException {
        try {
            begin();
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM bookings");
                statement.executeUpdate("DELETE FROM seats");
                statement.executeUpdate("DELETE FROM labs");
                statement.executeUpdate("DELETE FROM users");
            }
            for (UserRecord user : users) {
                upsert(user);
            }
            for (LabRecord lab : labs) {
                upsertLabRow(lab);
            }
            for (BookingRecord booking : bookings) {
                insertBookingRow(booking);
            }
            commit();
        } catch (SQLException exception) {
            rollback();
            throw exception;
        }
    }

    /** True when the store holds no users and no labs yet. */
    public boolean isEmpty() throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT (SELECT COUNT(*) FROM users) + (SELECT COUNT(*) FROM labs)")) {
            rows.next();
            return rows.getLong(1) == 0;
        }
    }

    // ------------------------------------------------------------ helpers

    private void bindBooking(PreparedStatement statement, BookingRecord booking)
            throws SQLException {
        statement.setString(1, booking.labId());
        statement.setInt(2, booking.seatNumber());
        statement.setString(3, booking.studentId());
        statement.setLong(4, booking.startMs());
        if (booking.endMs() == null) {
            statement.setNull(5, java.sql.Types.BIGINT);
        } else {
            statement.setLong(5, booking.endMs());
        }
        statement.setString(6, booking.state());
        statement.setLong(7, booking.createdMs());
        if (booking.decidedMs() == null) {
            statement.setNull(8, java.sql.Types.BIGINT);
        } else {
            statement.setLong(8, booking.decidedMs());
        }
        statement.setString(9, booking.note());
        statement.setString(10, booking.recordedAt());
    }

    /** Turns the trigger messages into OverlapConflictException; other errors stay SQLExceptions. */
    private void throwIfOverlap(SQLException exception) throws SQLException {
        String message = exception.getMessage() == null ? "" : exception.getMessage();
        if (message.contains("seat overlap")) {
            throw new OverlapConflictException("That seat is already booked for that time.");
        }
        if (message.contains("student overlap")) {
            throw new OverlapConflictException("You already have a booking for that time.");
        }
    }

    private void begin() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("BEGIN IMMEDIATE");
        }
    }

    private void commit() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("COMMIT");
        }
    }

    private void rollback() {
        try (Statement statement = connection.createStatement()) {
            statement.execute("ROLLBACK");
        } catch (SQLException ignored) {
            // the transaction is gone either way
        }
    }

    private static String writeHashes(List<String> hashes) {
        return hashes == null || hashes.isEmpty() ? "" : String.join(",", hashes);
    }

    private static List<String> readHashes(String field) {
        return field == null || field.isEmpty() ? List.of() : List.of(field.split(",", -1));
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
