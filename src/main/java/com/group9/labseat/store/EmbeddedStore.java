package com.group9.labseat.store;

import com.group9.labseat.repo.AccountRepository;
import com.group9.labseat.repo.AuditRecord;
import com.group9.labseat.repo.BlockRecord;
import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.BookingRepository;
import com.group9.labseat.repo.ConfigRepository;
import com.group9.labseat.repo.LabRecord;
import com.group9.labseat.repo.LabRepository;
import com.group9.labseat.repo.NotificationRecord;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.ScheduleRepository;
import com.group9.labseat.repo.SeatRecord;
import com.group9.labseat.repo.StrikeRecord;
import com.group9.labseat.repo.UserRecord;
import com.group9.labseat.repo.WaitlistRecord;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * A 100% Java embedded data store: plain Java SE, no native libraries, no
 * external driver. It implements the same repository interfaces as a SQL
 * store would, so either implementation can be plugged in without touching
 * the services or the front ends.
 *
 * <p>The content lives in one small text file ({@code labseat.store}) that is
 * rewritten atomically (backup, temporary file, rename) after every change,
 * exactly like the legacy text store. Writes are serialized by a lock file,
 * so two instances - or two whole programs - on the same data directory can
 * never create overlapping active bookings: the same rules a database would
 * enforce with triggers are checked here before every insert and update.</p>
 */
public final class EmbeddedStore implements AccountRepository, LabRepository, BookingRepository,
        ScheduleRepository, ConfigRepository, AutoCloseable {

    /** Version of the on-disk store format. */
    public static final int SCHEMA_VERSION = 4;

    private static final String MAGIC = "LABSEATSTORE";
    private static final String NULL = "-";
    private static final long OPEN_ENDED = Long.MAX_VALUE;
    private static final Set<String> ACTIVE_STATES = Set.of("RESERVED", "CHECKED_IN");
    private static final Set<String> BOOKING_STATES = Set.of("RESERVED", "CHECKED_IN",
            "COMPLETED", "CANCELLED", "LATE_CANCELLED", "ADMIN_CANCELLED", "NO_SHOW",
            "WAITLISTED");
    private static final Set<String> WAITLIST_STATES = Set.of(WaitlistRecord.WAITING,
            WaitlistRecord.OFFERED, WaitlistRecord.CLAIMED, WaitlistRecord.CANCELLED,
            WaitlistRecord.EXPIRED);
    private static final long LOCK_TIMEOUT_MS = 5_000;

    private final Path file;
    private final Path lockFile;
    private final Object mutex = new Object();
    private FileChannel lockChannel;

    private final Map<String, UserRecord> users = new LinkedHashMap<>();
    private final TreeMap<String, LabRow> labs = new TreeMap<>();
    private final List<BookingRecord> bookings = new ArrayList<>();
    private final List<AuditRecord> auditLog = new ArrayList<>();
    private final List<NotificationRecord> notifications = new ArrayList<>();
    private final List<StrikeRecord> strikes = new ArrayList<>();
    private final List<WaitlistRecord> waitlist = new ArrayList<>();
    private final List<BlockRecord> blocks = new ArrayList<>();
    private final Map<String, String> config = new HashMap<>();
    private String stamp = "";

    private static final class LabRow {
        private String id;
        private String name;
        private String zoneId;
        private int openMinute = 480;
        private int closeMinute = 1320;
        private String closedDays = "";
        private String holidays = "";
        private final TreeMap<Integer, String> seats = new TreeMap<>();
    }

    public EmbeddedStore(Path dataFile) throws IOException {
        this.file = dataFile.toAbsolutePath().normalize();
        this.lockFile = file.resolveSibling(file.getFileName() + ".lock");
        this.lockChannel = FileChannel.open(lockFile, StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
        synchronized (mutex) {
            if (Files.exists(file) && Files.size(file) > 0) {
                loadFromDisk();
            }
        }
    }

    /** Version of the store format this class writes. */
    public int schemaVersion() {
        return SCHEMA_VERSION;
    }

    // ------------------------------------------------------------ accounts

    @Override
    public List<UserRecord> findAll() {
        return readOp(() -> new ArrayList<>(users.values()));
    }

    @Override
    public void upsert(UserRecord user) {
        requireText(user.id(), "user id");
        requireRole(user.role());
        requireText(user.name(), "user name");
        requireText(user.credentialHash(), "credential hash");
        writeOp(() -> {
            users.put(user.id(), new UserRecord(user.role(), user.id(), user.name(),
                    user.credentialHash(), user.active(), user.mustChangePassword(),
                    user.recoveryHashes() == null ? List.of() : List.copyOf(user.recoveryHashes())));
            return null;
        });
    }

    @Override
    public void delete(String id) {
        writeOp(() -> {
            for (BookingRecord booking : bookings) {
                if (booking.studentId().equalsIgnoreCase(id)) {
                    throw new IllegalArgumentException("That account still has bookings.");
                }
            }
            users.remove(id);
            return null;
        });
    }

    // ------------------------------------------------------------ labs

    @Override
    public List<LabRecord> findAllLabs() {
        return readOp(() -> {
            List<LabRecord> result = new ArrayList<>();
            for (LabRow row : labs.values()) {
                result.add(toLabRecord(row));
            }
            return result;
        });
    }

    @Override
    public void upsert(LabRecord lab) {
        requireText(lab.id(), "lab id");
        requireText(lab.name(), "lab name");
        requireText(lab.zoneId(), "lab zone");
        writeOp(() -> {
            LabRow row = labs.computeIfAbsent(lab.id(), id -> new LabRow());
            row.id = lab.id();
            row.name = lab.name();
            row.zoneId = lab.zoneId();
            row.openMinute = lab.schedule().openMinute();
            row.closeMinute = lab.schedule().closeMinute();
            row.closedDays = lab.schedule().closedDays();
            row.holidays = lab.schedule().holidays();
            row.seats.clear();
            for (SeatRecord seat : lab.seats()) {
                row.seats.put(seat.number(), seat.status());
            }
            return null;
        });
    }

    @Override
    public void deleteLab(String labId) {
        writeOp(() -> {
            bookings.removeIf(booking -> booking.labId().equalsIgnoreCase(labId));
            labs.remove(labId);
            return null;
        });
    }

    @Override
    public void updateSeat(String labId, int seatNumber, String status) {
        writeOp(() -> {
            LabRow row = labs.get(labId);
            if (row != null && row.seats.containsKey(seatNumber)) {
                row.seats.put(seatNumber, status);
            }
            return null;
        });
    }

    // ------------------------------------------------------------ bookings

    @Override
    public BookingRecord insert(BookingRecord booking) {
        return writeOp(() -> {
            validateBooking(booking);
            checkSeatOverlap(booking, 0);
            checkStudentOverlap(booking, 0);
            BookingRecord stored = booking.withId(nextBookingId() + 1);
            bookings.add(stored);
            return stored;
        });
    }

    @Override
    public void update(BookingRecord booking) {
        writeOp(() -> {
            int index = indexOfBooking(booking.id());
            if (index < 0) {
                return null; // a database UPDATE of a missing row is a no-op too
            }
            validateBooking(booking);
            checkSeatOverlap(booking, booking.id());
            checkStudentOverlap(booking, booking.id());
            bookings.set(index, booking);
            return null;
        });
    }

    @Override
    public List<BookingRecord> findAllBookings() {
        return readOp(() -> new ArrayList<>(bookings));
    }

    @Override
    public void deleteForLab(String labId) {
        writeOp(() -> {
            bookings.removeIf(booking -> booking.labId().equalsIgnoreCase(labId));
            return null;
        });
    }

    // ------------------------------------------------ schedule + config

    @Override
    public void appendAudit(String actor, String action, String detail, long atMs) {
        writeOp(() -> {
            auditLog.add(new AuditRecord(nextAuditId() + 1, actor, action, detail, atMs));
            return null;
        });
    }

    @Override
    public List<AuditRecord> findAudit() {
        return readOp(() -> new ArrayList<>(auditLog));
    }

    @Override
    public void appendNotification(String userId, String message, long atMs) {
        writeOp(() -> {
            notifications.add(new NotificationRecord(nextNotificationId() + 1, userId, message,
                    atMs, false));
            return null;
        });
    }

    @Override
    public List<NotificationRecord> findNotifications(String userId) {
        return readOp(() -> {
            List<NotificationRecord> mine = new ArrayList<>();
            for (NotificationRecord record : notifications) {
                if (record.userId().equalsIgnoreCase(userId)) {
                    mine.add(record);
                }
            }
            return mine;
        });
    }

    @Override
    public void markNotificationRead(long id) {
        writeOp(() -> {
            for (int index = 0; index < notifications.size(); index++) {
                NotificationRecord record = notifications.get(index);
                if (record.id() == id) {
                    notifications.set(index, new NotificationRecord(record.id(), record.userId(),
                            record.message(), record.atMs(), true));
                }
            }
            return null;
        });
    }

    @Override
    public void insertStrike(String studentId, long atMs, String reason) {
        writeOp(() -> {
            strikes.add(new StrikeRecord(nextStrikeId() + 1, studentId, atMs, reason, false));
            return null;
        });
    }

    @Override
    public List<StrikeRecord> findStrikes() {
        return readOp(() -> new ArrayList<>(strikes));
    }

    @Override
    public void waiveStrikes(String studentId) {
        writeOp(() -> {
            for (int index = 0; index < strikes.size(); index++) {
                StrikeRecord strike = strikes.get(index);
                if (strike.studentId().equalsIgnoreCase(studentId) && !strike.waived()) {
                    strikes.set(index, new StrikeRecord(strike.id(), strike.studentId(),
                            strike.atMs(), strike.reason(), true));
                }
            }
            return null;
        });
    }

    @Override
    public void insertWaitlist(WaitlistRecord entry) {
        writeOp(() -> {
            if (!WAITLIST_STATES.contains(entry.status())) {
                throw new IllegalArgumentException("Unknown waitlist status.");
            }
            waitlist.add(new WaitlistRecord(nextWaitlistId() + 1, entry.labId(), entry.studentId(),
                    entry.startMs(), entry.endMs(), entry.joinedMs(), entry.status(),
                    entry.offerUntilMs()));
            return null;
        });
    }

    @Override
    public List<WaitlistRecord> findWaitlist() {
        return readOp(() -> new ArrayList<>(waitlist));
    }

    @Override
    public void updateWaitlist(WaitlistRecord entry) {
        writeOp(() -> {
            for (int index = 0; index < waitlist.size(); index++) {
                WaitlistRecord existing = waitlist.get(index);
                if (existing.id() == entry.id()) {
                    waitlist.set(index, new WaitlistRecord(existing.id(), existing.labId(),
                            existing.studentId(), existing.startMs(), existing.endMs(),
                            existing.joinedMs(), entry.status(), entry.offerUntilMs()));
                    return null;
                }
            }
            return null;
        });
    }

    @Override
    public void insertBlock(String labId, String reason, boolean weekly, String day,
            Integer startMinute, Integer endMinute, Long startMs, Long endMs) {
        writeOp(() -> {
            blocks.add(new BlockRecord(nextBlockId() + 1, labId, reason, weekly,
                    day == null ? null : DayOfWeek.valueOf(day), startMinute, endMinute,
                    startMs, endMs));
            return null;
        });
    }

    @Override
    public List<BlockRecord> findBlocks() {
        return readOp(() -> new ArrayList<>(blocks));
    }

    @Override
    public void deleteBlock(long id) {
        writeOp(() -> {
            blocks.removeIf(block -> block.id() == id);
            return null;
        });
    }

    @Override
    public String getConfig(String key) {
        return readOp(() -> config.get(key));
    }

    @Override
    public void putConfig(String key, String value) {
        writeOp(() -> {
            config.put(key, value);
            return null;
        });
    }

    // ------------------------------------------------------------ import

    /** Replaces users, labs and bookings after validating the whole snapshot. */
    public void importSnapshot(List<UserRecord> newUsers, List<LabRecord> newLabs,
            List<BookingRecord> newBookings) {
        List<BookingRecord> renumbered = validateSnapshot(newUsers, newLabs, newBookings);
        writeOp(() -> {
            users.clear();
            for (UserRecord user : newUsers) {
                users.put(user.id(), user);
            }
            labs.clear();
            for (LabRecord lab : newLabs) {
                LabRow row = new LabRow();
                row.id = lab.id();
                row.name = lab.name();
                row.zoneId = lab.zoneId();
                row.openMinute = lab.schedule().openMinute();
                row.closeMinute = lab.schedule().closeMinute();
                row.closedDays = lab.schedule().closedDays();
                row.holidays = lab.schedule().holidays();
                for (SeatRecord seat : lab.seats()) {
                    row.seats.put(seat.number(), seat.status());
                }
                labs.put(row.id, row);
            }
            bookings.clear();
            bookings.addAll(renumbered);
            return null;
        });
    }

    /** True when the store holds no users and no labs yet. */
    public boolean isEmpty() {
        return readOp(() -> users.isEmpty() && labs.isEmpty());
    }

    @Override
    public void close() throws IOException {
        synchronized (mutex) {
            if (lockChannel != null) {
                lockChannel.close();
                lockChannel = null;
            }
        }
    }

    // ------------------------------------------------------------ validation

    private void validateBooking(BookingRecord booking) {
        if (!BOOKING_STATES.contains(booking.state())) {
            throw new IllegalArgumentException("Unknown booking state: " + booking.state());
        }
        if (!labs.containsKey(booking.labId())) {
            throw new IllegalArgumentException("Unknown lab: " + booking.labId());
        }
        if (!users.containsKey(booking.studentId())) {
            throw new IllegalArgumentException("Unknown student: " + booking.studentId());
        }
    }

    private void checkSeatOverlap(BookingRecord candidate, long ignoreId) {
        if (!ACTIVE_STATES.contains(candidate.state())) {
            return;
        }
        long candidateEnd = candidate.endMs() == null ? OPEN_ENDED : candidate.endMs();
        for (BookingRecord existing : bookings) {
            if (existing.id() == ignoreId || !ACTIVE_STATES.contains(existing.state())) {
                continue;
            }
            if (!existing.labId().equalsIgnoreCase(candidate.labId())
                    || existing.seatNumber() != candidate.seatNumber()) {
                continue;
            }
            long existingEnd = existing.endMs() == null ? OPEN_ENDED : existing.endMs();
            if (existing.startMs() < candidateEnd && candidate.startMs() < existingEnd) {
                throw new OverlapConflictException("That seat is already booked for that time.");
            }
        }
    }

    /**
     * Mirrors the service rule: a hold that runs until cancelled covers every
     * later moment, so it never mixes with timed bookings of the same student,
     * while several holds together stay allowed.
     */
    private void checkStudentOverlap(BookingRecord candidate, long ignoreId) {
        if (!ACTIVE_STATES.contains(candidate.state())) {
            return;
        }
        boolean candidateIsHold = candidate.endMs() == null;
        long candidateEnd = candidateIsHold ? OPEN_ENDED : candidate.endMs();
        for (BookingRecord existing : bookings) {
            if (existing.id() == ignoreId || !ACTIVE_STATES.contains(existing.state())) {
                continue;
            }
            if (!existing.studentId().equalsIgnoreCase(candidate.studentId())) {
                continue;
            }
            if (candidateIsHold && existing.endMs() == null) {
                continue;
            }
            long existingEnd = existing.endMs() == null ? OPEN_ENDED : existing.endMs();
            if (existing.startMs() < candidateEnd && candidate.startMs() < existingEnd) {
                throw new OverlapConflictException(candidateIsHold
                        ? "You already have a timed booking - cancel it before holding"
                                + " a seat until cancelled."
                        : "You already have a booking for that time.");
            }
        }
    }

    private List<BookingRecord> validateSnapshot(List<UserRecord> newUsers,
            List<LabRecord> newLabs, List<BookingRecord> newBookings) {
        Map<String, UserRecord> stagedUsers = new LinkedHashMap<>();
        for (UserRecord user : newUsers) {
            requireText(user.id(), "user id");
            requireRole(user.role());
            if (stagedUsers.containsKey(user.id())) {
                throw new IllegalArgumentException("Duplicate account in the snapshot: "
                        + user.id());
            }
            stagedUsers.put(user.id(), user);
        }
        Map<String, LabRecord> stagedLabs = new LinkedHashMap<>();
        for (LabRecord lab : newLabs) {
            requireText(lab.id(), "lab id");
            if (stagedLabs.containsKey(lab.id())) {
                throw new IllegalArgumentException("Duplicate lab in the snapshot: " + lab.id());
            }
            stagedLabs.put(lab.id(), lab);
        }
        List<BookingRecord> stagedBookings = new ArrayList<>();
        long sequence = 0;
        for (BookingRecord booking : newBookings) {
            if (!BOOKING_STATES.contains(booking.state())) {
                throw new IllegalArgumentException("Unknown booking state: " + booking.state());
            }
            if (!stagedLabs.containsKey(booking.labId())) {
                throw new IllegalArgumentException("Unknown lab: " + booking.labId());
            }
            if (!stagedUsers.containsKey(booking.studentId())) {
                throw new IllegalArgumentException("Unknown student: " + booking.studentId());
            }
            BookingRecord candidate = booking.withId(++sequence);
            checkStagedSeatOverlap(candidate, stagedBookings);
            checkStagedStudentOverlap(candidate, stagedBookings);
            stagedBookings.add(candidate);
        }
        return stagedBookings;
    }

    /** Snapshot rows only conflict with each other: the import first empties the tables. */
    private static void checkStagedSeatOverlap(BookingRecord candidate,
            List<BookingRecord> staged) {
        if (!ACTIVE_STATES.contains(candidate.state())) {
            return;
        }
        long candidateEnd = candidate.endMs() == null ? OPEN_ENDED : candidate.endMs();
        for (BookingRecord existing : staged) {
            if (!ACTIVE_STATES.contains(existing.state())) {
                continue;
            }
            if (!existing.labId().equalsIgnoreCase(candidate.labId())
                    || existing.seatNumber() != candidate.seatNumber()) {
                continue;
            }
            long existingEnd = existing.endMs() == null ? OPEN_ENDED : existing.endMs();
            if (existing.startMs() < candidateEnd && candidate.startMs() < existingEnd) {
                throw new OverlapConflictException("That seat is already booked for that time.");
            }
        }
    }

    private static void checkStagedStudentOverlap(BookingRecord candidate,
            List<BookingRecord> staged) {
        if (!ACTIVE_STATES.contains(candidate.state()) || candidate.endMs() == null) {
            return;
        }
        for (BookingRecord existing : staged) {
            if (!ACTIVE_STATES.contains(existing.state()) || existing.endMs() == null) {
                continue;
            }
            if (existing.studentId().equalsIgnoreCase(candidate.studentId())
                    && existing.startMs() < candidate.endMs()
                    && candidate.startMs() < existing.endMs()) {
                throw new OverlapConflictException("You already have a booking for that time.");
            }
        }
    }

    private void requireText(String value, String what) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("The " + what + " must not be empty.");
        }
    }

    private void requireRole(String role) {
        if (!"STUDENT".equals(role) && !"ADMIN".equals(role)) {
            throw new IllegalArgumentException("Unknown account role: " + role);
        }
    }

    private int indexOfBooking(long id) {
        for (int index = 0; index < bookings.size(); index++) {
            if (bookings.get(index).id() == id) {
                return index;
            }
        }
        return -1;
    }

    private LabRecord toLabRecord(LabRow row) {
        List<SeatRecord> seats = new ArrayList<>();
        for (Map.Entry<Integer, String> seat : row.seats.entrySet()) {
            seats.add(new SeatRecord(seat.getKey(), seat.getValue()));
        }
        return new LabRecord(row.id, row.name, row.zoneId, seats,
                new LabRecord.ScheduleSpec(row.openMinute, row.closeMinute, row.closedDays,
                        row.holidays));
    }

    private long nextBookingId() {
        long max = 0;
        for (BookingRecord booking : bookings) {
            max = Math.max(max, booking.id());
        }
        return max;
    }

    private long nextAuditId() {
        return auditLog.isEmpty() ? 0 : auditLog.get(auditLog.size() - 1).id();
    }

    private long nextNotificationId() {
        return notifications.isEmpty() ? 0 : notifications.get(notifications.size() - 1).id();
    }

    private long nextStrikeId() {
        return strikes.isEmpty() ? 0 : strikes.get(strikes.size() - 1).id();
    }

    private long nextWaitlistId() {
        return waitlist.isEmpty() ? 0 : waitlist.get(waitlist.size() - 1).id();
    }

    private long nextBlockId() {
        return blocks.isEmpty() ? 0 : blocks.get(blocks.size() - 1).id();
    }

    // ------------------------------------------------- read/write protocol

    private <T> T readOp(Supplier<T> operation) {
        synchronized (mutex) {
            FileLock lock = acquireLock();
            try {
                refreshIfChangedOnDisk();
                return operation.get();
            } finally {
                releaseLock(lock);
            }
        }
    }

    private <T> T writeOp(Supplier<T> operation) {
        synchronized (mutex) {
            FileLock lock = acquireLock();
            try {
                refreshIfChangedOnDisk();
                T result = operation.get();
                writeSnapshotToDisk();
                return result;
            } finally {
                releaseLock(lock);
            }
        }
    }

    private FileLock acquireLock() {
        if (lockChannel == null) {
            throw new IllegalStateException("The store is closed.");
        }
        long deadline = System.currentTimeMillis() + LOCK_TIMEOUT_MS;
        while (true) {
            try {
                FileLock lock = lockChannel.tryLock();
                if (lock != null) {
                    return lock;
                }
            } catch (OverlappingFileLockException ignored) {
                // another thread of this process holds it; retry until the deadline
            } catch (IOException exception) {
                throw new UncheckedIOException("Could not lock the data file.", exception);
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("The data file stayed locked for "
                        + (LOCK_TIMEOUT_MS / 1000) + " seconds.");
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for the data file.",
                        interrupted);
            }
        }
    }

    private void releaseLock(FileLock lock) {
        try {
            lock.close();
        } catch (IOException ignored) {
            // the lock dies with the process anyway
        }
    }

    private void refreshIfChangedOnDisk() {
        try {
            boolean absent = !Files.exists(file);
            boolean empty = !absent && Files.size(file) == 0;
            String current = absent ? "" : stampOf();
            if (current.equals(stamp)) {
                return;
            }
            clearMemory();
            if (empty) {
                stamp = current; // a zero-byte file behaves like an empty new store
            } else if (absent) {
                stamp = "";
            } else {
                loadFromDisk();
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not read the data file.", exception);
        }
    }

    private String stampOf() throws IOException {
        return Files.size(file) + ":" + Files.getLastModifiedTime(file).toMillis();
    }

    private void clearMemory() {
        users.clear();
        labs.clear();
        bookings.clear();
        auditLog.clear();
        notifications.clear();
        strikes.clear();
        waitlist.clear();
        blocks.clear();
        config.clear();
    }

    private void writeSnapshotToDisk() {
        List<String> lines = new ArrayList<>();
        lines.add(MAGIC + "\t" + SCHEMA_VERSION);
        for (UserRecord user : users.values()) {
            lines.add("U\t" + user.role() + "\t" + enc(user.id()) + "\t" + enc(user.name())
                    + "\t" + enc(user.credentialHash()) + "\t"
                    + (user.active() ? "ACTIVE" : "INACTIVE") + "\t"
                    + (user.mustChangePassword() ? "MUSTCHANGE" : "OK") + "\t"
                    + (user.recoveryHashes().isEmpty() ? NULL
                        : String.join(",", user.recoveryHashes())));
        }
        for (LabRow row : labs.values()) {
            lines.add("L\t" + enc(row.id) + "\t" + enc(row.name) + "\t" + enc(row.zoneId)
                    + "\t" + row.openMinute + "\t" + row.closeMinute + "\t"
                    + orNull(row.closedDays == null ? null : enc(row.closedDays)) + "\t"
                    + orNull(row.holidays == null ? null : enc(row.holidays)));
            for (Map.Entry<Integer, String> seat : row.seats.entrySet()) {
                lines.add("S\t" + enc(row.id) + "\t" + seat.getKey() + "\t" + seat.getValue());
            }
        }
        for (BookingRecord booking : bookings) {
            lines.add("B\t" + booking.id() + "\t" + enc(booking.labId()) + "\t"
                    + booking.seatNumber() + "\t" + enc(booking.studentId()) + "\t"
                    + booking.startMs() + "\t" + orNull(booking.endMs()) + "\t"
                    + booking.state() + "\t" + booking.createdMs() + "\t"
                    + orNull(booking.decidedMs()) + "\t"
                    + orNull(booking.note() == null ? null : enc(booking.note())) + "\t"
                    + orNull(booking.recordedAt() == null ? null : enc(booking.recordedAt())));
        }
        for (AuditRecord entry : auditLog) {
            lines.add("A\t" + entry.id() + "\t" + enc(entry.actor()) + "\t" + enc(entry.action())
                    + "\t" + enc(entry.detail()) + "\t" + entry.atMs());
        }
        for (NotificationRecord record : notifications) {
            lines.add("N\t" + record.id() + "\t" + enc(record.userId()) + "\t"
                    + enc(record.message()) + "\t" + record.atMs() + "\t"
                    + (record.read() ? "READ" : "UNREAD"));
        }
        for (StrikeRecord strike : strikes) {
            lines.add("K\t" + strike.id() + "\t" + enc(strike.studentId()) + "\t"
                    + strike.atMs() + "\t" + enc(strike.reason()) + "\t"
                    + (strike.waived() ? "WAIVED" : "ACTIVE"));
        }
        for (WaitlistRecord entry : waitlist) {
            lines.add("W\t" + entry.id() + "\t" + enc(entry.labId()) + "\t"
                    + enc(entry.studentId()) + "\t" + entry.startMs() + "\t" + entry.endMs()
                    + "\t" + entry.joinedMs() + "\t" + entry.status() + "\t"
                    + orNull(entry.offerUntilMs()));
        }
        for (BlockRecord block : blocks) {
            lines.add("D\t" + block.id() + "\t"
                    + orNull(block.labId() == null ? null : enc(block.labId())) + "\t"
                    + enc(block.reason()) + "\t" + (block.weekly() ? "WEEKLY" : "ONCE") + "\t"
                    + orNull(block.day() == null ? null : block.day().name()) + "\t"
                    + orNull(block.startMinute()) + "\t" + orNull(block.endMinute()) + "\t"
                    + orNull(block.startMs()) + "\t" + orNull(block.endMs()));
        }
        for (Map.Entry<String, String> entry : config.entrySet()) {
            lines.add("C\t" + enc(entry.getKey()) + "\t" + enc(entry.getValue()));
        }
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path backup = file.resolveSibling(file.getFileName() + ".bak");
            if (Files.exists(file) && Files.size(file) > 0) {
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            }
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            stamp = stampOf();
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not save the data file.", exception);
        }
    }

    private void loadFromDisk() throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        Map<String, UserRecord> loadedUsers = new LinkedHashMap<>();
        Map<String, LabRow> loadedLabs = new TreeMap<>();
        List<BookingRecord> loadedBookings = new ArrayList<>();
        List<AuditRecord> loadedAudit = new ArrayList<>();
        List<NotificationRecord> loadedNotifications = new ArrayList<>();
        List<StrikeRecord> loadedStrikes = new ArrayList<>();
        List<WaitlistRecord> loadedWaitlist = new ArrayList<>();
        List<BlockRecord> loadedBlocks = new ArrayList<>();
        Map<String, String> loadedConfig = new HashMap<>();
        if (lines.isEmpty() || !MAGIC.equals(lines.get(0).split("\t", -1)[0])) {
            throw new IOException("The data file is not a lab seat store: " + file);
        }
        String[] header = lines.get(0).split("\t", -1);
        if (header.length != 2 || Integer.parseInt(header[1]) != SCHEMA_VERSION) {
            throw new IOException("The data file uses an unsupported store version: " + file);
        }
        for (int index = 1; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.trim().isEmpty()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            String kind = fields[0];
            try {
                switch (kind) {
                    case "U" -> requireLength(fields, 8, index + 1);
                    case "L" -> requireLength(fields, 8, index + 1);
                    case "S" -> requireLength(fields, 4, index + 1);
                    case "B" -> requireLength(fields, 12, index + 1);
                    case "A" -> requireLength(fields, 6, index + 1);
                    case "N" -> requireLength(fields, 6, index + 1);
                    case "K" -> requireLength(fields, 6, index + 1);
                    case "W" -> requireLength(fields, 9, index + 1);
                    case "D" -> requireLength(fields, 10, index + 1);
                    case "C" -> requireLength(fields, 3, index + 1);
                    default -> throw new IllegalArgumentException(
                            "Unknown record type: " + kind);
                }
                switch (kind) {
                    case "U" -> loadedUsers.put(dec(fields[2]), new UserRecord(fields[1],
                            dec(fields[2]), dec(fields[3]), dec(fields[4]),
                            "ACTIVE".equals(fields[5]), "MUSTCHANGE".equals(fields[6]),
                            readHashes(fields[7])));
                    case "L" -> {
                        LabRow row = new LabRow();
                        row.id = dec(fields[1]);
                        row.name = dec(fields[2]);
                        row.zoneId = dec(fields[3]);
                        row.openMinute = Integer.parseInt(fields[4]);
                        row.closeMinute = Integer.parseInt(fields[5]);
                        row.closedDays = orEmpty(decOrNull(fields[6]));
                        row.holidays = orEmpty(decOrNull(fields[7]));
                        loadedLabs.put(row.id, row);
                    }
                    case "S" -> {
                        LabRow row = loadedLabs.get(dec(fields[1]));
                        if (row != null) {
                            row.seats.put(Integer.parseInt(fields[2]), fields[3]);
                        }
                    }
                    case "B" -> loadedBookings.add(new BookingRecord(
                            Long.parseLong(fields[1]), dec(fields[2]),
                            Integer.parseInt(fields[3]), dec(fields[4]),
                            Long.parseLong(fields[5]), longOrNull(fields[6]), fields[7],
                            Long.parseLong(fields[8]), longOrNull(fields[9]),
                            decOrNull(fields[10]), decOrNull(fields[11])));
                    case "A" -> loadedAudit.add(new AuditRecord(Long.parseLong(fields[1]),
                            dec(fields[2]), dec(fields[3]), dec(fields[4]),
                            Long.parseLong(fields[5])));
                    case "N" -> loadedNotifications.add(new NotificationRecord(
                            Long.parseLong(fields[1]), dec(fields[2]), dec(fields[3]),
                            Long.parseLong(fields[4]), "READ".equals(fields[5])));
                    case "K" -> loadedStrikes.add(new StrikeRecord(Long.parseLong(fields[1]),
                            dec(fields[2]), Long.parseLong(fields[3]), dec(fields[4]),
                            "WAIVED".equals(fields[5])));
                    case "W" -> loadedWaitlist.add(new WaitlistRecord(
                            Long.parseLong(fields[1]), dec(fields[2]), dec(fields[3]),
                            Long.parseLong(fields[4]), Long.parseLong(fields[5]),
                            Long.parseLong(fields[6]), fields[7], longOrNull(fields[8])));
                    case "D" -> loadedBlocks.add(new BlockRecord(Long.parseLong(fields[1]),
                            decOrNull(fields[2]), dec(fields[3]), "WEEKLY".equals(fields[4]),
                            fields[5].equals(NULL) ? null : DayOfWeek.valueOf(fields[5]),
                            intOrNull(fields[6]), intOrNull(fields[7]),
                            longOrNull(fields[8]), longOrNull(fields[9])));
                    case "C" -> loadedConfig.put(dec(fields[1]), dec(fields[2]));
                    default -> { /* handled above */ }
                }
            } catch (RuntimeException exception) {
                throw new IOException("Invalid store record on line " + (index + 1) + ".",
                        exception);
            }
        }
        users.clear();
        users.putAll(loadedUsers);
        labs.clear();
        labs.putAll(loadedLabs);
        bookings.clear();
        bookings.addAll(loadedBookings);
        auditLog.clear();
        auditLog.addAll(loadedAudit);
        notifications.clear();
        notifications.addAll(loadedNotifications);
        strikes.clear();
        strikes.addAll(loadedStrikes);
        waitlist.clear();
        waitlist.addAll(loadedWaitlist);
        blocks.clear();
        blocks.addAll(loadedBlocks);
        config.clear();
        config.putAll(loadedConfig);
        stamp = stampOf();
    }

    private static void requireLength(String[] fields, int expected, int line) {
        if (fields.length != expected) {
            throw new IllegalArgumentException("Expected " + expected + " fields, found "
                    + fields.length);
        }
    }

    private static List<String> readHashes(String field) {
        return field == null || field.isEmpty() || NULL.equals(field)
                ? List.of() : List.of(field.split(",", -1));
    }

    private static String orNull(Long value) {
        return value == null ? NULL : String.valueOf(value);
    }

    private static String orNull(Integer value) {
        return value == null ? NULL : String.valueOf(value);
    }

    private static String orNull(String value) {
        return value == null ? NULL : value;
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private static Long longOrNull(String field) {
        return NULL.equals(field) ? null : Long.parseLong(field);
    }

    private static Integer intOrNull(String field) {
        return NULL.equals(field) ? null : Integer.parseInt(field);
    }

    private static String enc(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String dec(String field) {
        return new String(Base64.getUrlDecoder().decode(field), StandardCharsets.UTF_8);
    }

    private static String decOrNull(String field) {
        return NULL.equals(field) ? null : dec(field);
    }
}
