package com.group9.labseat;

import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.BookingRepository;
import com.group9.labseat.repo.LabRecord;
import com.group9.labseat.repo.LabRepository;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.SeatRecord;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Labs, seats and bookings with their business rules. The booking list is the
 * source of truth; every seat carries a small cache (owner and time) derived
 * from the active bookings so the front ends can render seat maps cheaply.
 * When repositories are supplied, every change is mirrored to them at once,
 * and the SQLite triggers turn double-booking races into a single winner.
 */
public class ReservationService {

    public static final int MAX_SEATS_PER_LAB = 100;
    public static final int MAX_RESERVATIONS_PER_STUDENT = 3;

    private final List<Lab> labs = new ArrayList<>();
    private final List<Booking> bookings = new ArrayList<>();
    private final Clock clock;
    private final LabRepository labRepository;
    private final BookingRepository bookingRepository;
    private long memoryIdSequence;

    public ReservationService() {
        this(Clock.systemUTC());
    }

    public ReservationService(Clock clock) {
        this(clock, null, null);
    }

    public ReservationService(Clock clock, LabRepository labRepository,
            BookingRepository bookingRepository) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.labRepository = labRepository;
        this.bookingRepository = bookingRepository;
    }

    // ---------------------------------------------------------------- labs

    public synchronized List<Lab> getLabs() {
        return Collections.unmodifiableList(labs);
    }

    public synchronized Lab findLab(String labId) {
        if (labId == null) {
            return null;
        }
        for (Lab lab : labs) {
            if (lab.getId().equalsIgnoreCase(labId.trim())) {
                return lab;
            }
        }
        return null;
    }

    public synchronized Lab addLab(String name, int seatCount) {
        validateLab(name, seatCount);
        int nextId = 1;
        while (findLab("L" + nextId) != null) {
            nextId++;
        }
        Lab lab = loadLab("L" + nextId, name.trim(), seatCount);
        mirrorLab(lab);
        return lab;
    }

    public synchronized Lab renameLab(String labId, String newName) {
        Lab lab = findLab(labId);
        if (lab == null) {
            throw new IllegalArgumentException("That lab was not found.");
        }
        validateLabName(newName);
        String trimmedName = newName.trim();
        for (Lab other : labs) {
            if (other != lab && other.getName().equalsIgnoreCase(trimmedName)) {
                throw new IllegalArgumentException("A lab with that name already exists.");
            }
        }
        lab.setName(trimmedName);
        mirrorLab(lab);
        return lab;
    }

    public synchronized boolean removeLab(String labId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            throw new IllegalArgumentException("That lab was not found.");
        }
        if (labs.size() == 1) {
            throw new IllegalArgumentException("The program needs at least one lab.");
        }
        if (activeBookingCountForLab(lab.getId()) > 0) {
            return false;
        }
        if (labRepository != null) {
            try {
                labRepository.deleteLab(lab.getId());
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the lab change.", exception);
            }
        }
        bookings.removeIf(booking -> booking.getLabId().equalsIgnoreCase(lab.getId()));
        labs.remove(lab);
        return true;
    }

    public synchronized Lab addSeats(String labId, int count) {
        Lab lab = requireLab(labId);
        if (count < 1 || lab.getSeatCount() + count > MAX_SEATS_PER_LAB) {
            throw new IllegalArgumentException("A lab can hold 1 to " + MAX_SEATS_PER_LAB
                    + " seats in total.");
        }
        lab.addSeats(count);
        mirrorLab(lab);
        return lab;
    }

    public synchronized boolean removeSeats(String labId, int count) {
        Lab lab = requireLab(labId);
        if (count < 1 || lab.getSeatCount() - count < 1) {
            throw new IllegalArgumentException("A lab must keep at least one seat.");
        }
        if (!lab.lastSeatsFree(count)) {
            return false;
        }
        lab.removeLastSeats(count);
        mirrorLab(lab);
        return true;
    }

    // ------------------------------------------------------------- booking

    public synchronized String reservationBlocker(String labId, int seatNumber,
            String studentId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            return "That lab was not found.";
        }
        if (seatNumber < 1 || seatNumber > lab.getSeatCount()) {
            return "Seat numbers go from 1 to " + lab.getSeatCount() + ".";
        }
        if (studentId == null || studentId.trim().isEmpty()) {
            return "Enter a student ID.";
        }
        if (getReservationCount(studentId) >= MAX_RESERVATIONS_PER_STUDENT) {
            return "You already hold the maximum of " + MAX_RESERVATIONS_PER_STUDENT
                    + " reservations.";
        }
        if (lab.findSeat(seatNumber).isUnderMaintenance()) {
            return "That seat is under maintenance.";
        }
        if (findActiveBooking(lab.getId(), seatNumber) != null) {
            return "That seat is already reserved.";
        }
        return null;
    }

    public synchronized int findFirstAvailableSeat(String labId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            return 0;
        }
        for (Seat seat : lab.getSeats()) {
            if (!seat.isUnderMaintenance() && findActiveBooking(lab.getId(), seat.getNumber()) == null) {
                return seat.getNumber();
            }
        }
        return 0;
    }

    /** Walk-in booking: the seat stays held until it is cancelled. */
    public synchronized boolean reserveSeat(String labId, int seatNumber, String studentId) {
        Lab lab = findLab(labId);
        Seat seat = lab == null ? null : lab.findSeat(seatNumber);
        if (lab == null || seat == null || studentId == null) {
            return false;
        }
        if (seat.isUnderMaintenance()
                || getReservationCount(studentId) >= MAX_RESERVATIONS_PER_STUDENT
                || findActiveBooking(lab.getId(), seatNumber) != null) {
            return false;
        }
        long now = clock.instant().toEpochMilli();
        Booking booking = new Booking(nextId(), lab.getId(), seatNumber, studentId.trim(),
                now, null, BookingState.RESERVED, now);
        booking.setRecordedAt(formatTimestamp(now));
        try {
            addBooking(booking);
        } catch (OverlapConflictException conflict) {
            return false;
        }
        return true;
    }

    public synchronized boolean changeReservation(String currentLabId, int currentSeatNumber,
            String newLabId, int newSeatNumber, String studentId) {
        if (studentId == null) {
            return false;
        }
        Booking current = findActiveBooking(currentLabId, currentSeatNumber);
        if (current == null || !current.getStudentId().equalsIgnoreCase(studentId)) {
            return false;
        }
        if (current.getLabId().equalsIgnoreCase(newLabId)
                && current.getSeatNumber() == newSeatNumber) {
            return true;
        }
        Lab newLab = findLab(newLabId);
        Seat newSeat = newLab == null ? null : newLab.findSeat(newSeatNumber);
        if (newLab == null || newSeat == null || newSeat.isUnderMaintenance()
                || findActiveBooking(newLab.getId(), newSeatNumber) != null) {
            return false;
        }
        String fromLab = current.getLabId();
        int fromSeat = current.getSeatNumber();
        current.moveTo(newLab.getId(), newSeatNumber);
        if (bookingRepository != null) {
            try {
                bookingRepository.update(toRecord(current));
            } catch (OverlapConflictException conflict) {
                current.moveTo(fromLab, fromSeat);
                return false;
            } catch (Exception exception) {
                current.moveTo(fromLab, fromSeat);
                throw new IllegalStateException("Could not save the move.", exception);
            }
        }
        refreshSeatCache(newLab.getId(), newSeatNumber);
        refreshSeatCache(fromLab, fromSeat);
        return true;
    }

    public synchronized boolean cancelReservation(String labId, int seatNumber,
            String studentId) {
        Booking booking = findActiveBooking(labId, seatNumber);
        if (booking == null || studentId == null
                || !booking.getStudentId().equalsIgnoreCase(studentId)) {
            return false;
        }
        cancel(booking, BookingState.CANCELLED);
        return true;
    }

    public synchronized boolean cancelAnyReservation(String labId, int seatNumber) {
        Booking booking = findActiveBooking(labId, seatNumber);
        if (booking == null) {
            return false;
        }
        cancel(booking, BookingState.ADMIN_CANCELLED);
        return true;
    }

    public synchronized int cancelAllForStudent(String studentId) {
        if (studentId == null) {
            return 0;
        }
        int cancelled = 0;
        for (Booking booking : new ArrayList<>(bookings)) {
            if (booking.isActive() && booking.getStudentId().equalsIgnoreCase(studentId)) {
                cancel(booking, BookingState.CANCELLED);
                cancelled++;
            }
        }
        return cancelled;
    }

    public record ReservationView(String labId, String labName, int seatNumber,
            String reservedAt) {
        public String describe() {
            return labName + " (" + labId + "), seat " + seatNumber
                    + (reservedAt == null ? "" : ", reserved " + reservedAt.replace('T', ' '));
        }
    }

    public synchronized List<ReservationView> findReservationsFor(String studentId) {
        List<ReservationView> views = new ArrayList<>();
        if (studentId == null) {
            return views;
        }
        for (Booking booking : bookings) {
            if (!booking.isActive()
                    || !booking.getStudentId().equalsIgnoreCase(studentId)) {
                continue;
            }
            Lab lab = findLab(booking.getLabId());
            views.add(new ReservationView(booking.getLabId(),
                    lab == null ? booking.getLabId() : lab.getName(),
                    booking.getSeatNumber(), booking.getRecordedAt()));
        }
        return views;
    }

    // -------------------------------------------------------------- counts

    public synchronized int getReservedSeatCount() {
        int reserved = 0;
        for (Lab lab : labs) {
            reserved += getReservedSeatCount(lab.getId());
        }
        return reserved;
    }

    public synchronized int getReservedSeatCount(String labId) {
        return activeBookingCountForLab(labId);
    }

    public synchronized int getReservationCount(String studentId) {
        if (studentId == null) {
            return 0;
        }
        int count = 0;
        for (Booking booking : bookings) {
            if (booking.isActive() && booking.getStudentId().equalsIgnoreCase(studentId)) {
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------- persistence support

    /** Replaces the in-memory state with the content of the repositories. */
    public synchronized void loadFrom(LabRepository labRepo, BookingRepository bookingRepo)
            throws Exception {
        labs.clear();
        bookings.clear();
        memoryIdSequence = 0;
        for (LabRecord record : labRepo.findAllLabs()) {
            Lab lab = new Lab(record.id(), record.name(), record.seats().size());
            lab.setZoneId(record.zoneId());
            for (SeatRecord seat : record.seats()) {
                if (SeatRecord.MAINTENANCE.equals(seat.status())) {
                    lab.findSeat(seat.number()).setMaintenance(true);
                }
            }
            labs.add(lab);
        }
        for (BookingRecord record : bookingRepo.findAllBookings()) {
            Booking booking = new Booking(record.id(), record.labId(), record.seatNumber(),
                    record.studentId(), record.startMs(), record.endMs(),
                    BookingState.valueOf(record.state()), record.createdMs());
            booking.setState(booking.getState(), record.decidedMs());
            booking.setNote(record.note());
            booking.setRecordedAt(record.recordedAt());
            bookings.add(booking);
            if (record.id() > memoryIdSequence) {
                memoryIdSequence = record.id();
            }
        }
        for (Lab lab : labs) {
            for (Seat seat : lab.getSeats()) {
                refreshSeatCache(lab.getId(), seat.getNumber());
            }
        }
    }

    List<Booking> getBookings() {
        return Collections.unmodifiableList(bookings);
    }

    // -------------------------------------------------------------- internals

    private void addBooking(Booking booking) {
        checkSeatConflict(booking, booking.getId());
        checkStudentConflict(booking, booking.getId());
        if (bookingRepository != null) {
            try {
                BookingRecord saved = bookingRepository.insert(toRecord(booking));
                booking.setId(saved.id());
            } catch (OverlapConflictException conflict) {
                throw conflict;
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the booking.", exception);
            }
        }
        bookings.add(booking);
        refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
    }

    private void cancel(Booking booking, BookingState state) {
        booking.setState(state, clock.instant().toEpochMilli());
        if (bookingRepository != null) {
            try {
                bookingRepository.update(toRecord(booking));
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the cancellation.", exception);
            }
        }
        refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
    }

    private void checkSeatConflict(Booking candidate, long ignoreId) {
        for (Booking existing : bookings) {
            if (existing.getId() == ignoreId || !existing.isActive()) {
                continue;
            }
            if (existing.getLabId().equalsIgnoreCase(candidate.getLabId())
                    && existing.getSeatNumber() == candidate.getSeatNumber()
                    && existing.overlapsInTime(candidate)) {
                throw new OverlapConflictException("That seat is already booked for that time.");
            }
        }
    }

    private void checkStudentConflict(Booking candidate, long ignoreId) {
        if (candidate.getEndMs() == null) {
            return;
        }
        for (Booking existing : bookings) {
            if (existing.getId() == ignoreId || !existing.isActive()
                    || existing.getEndMs() == null) {
                continue;
            }
            if (existing.getStudentId().equalsIgnoreCase(candidate.getStudentId())
                    && existing.overlapsInTime(candidate)) {
                throw new OverlapConflictException("You already have a booking for that time.");
            }
        }
    }

    private Booking findActiveBooking(String labId, int seatNumber) {
        if (labId == null) {
            return null;
        }
        Booking latest = null;
        for (Booking booking : bookings) {
            if (booking.isActive() && booking.getLabId().equalsIgnoreCase(labId)
                    && booking.getSeatNumber() == seatNumber) {
                if (latest == null || booking.getCreatedMs() >= latest.getCreatedMs()) {
                    latest = booking;
                }
            }
        }
        return latest;
    }

    private int activeBookingCountForLab(String labId) {
        int count = 0;
        for (Booking booking : bookings) {
            if (booking.isActive() && booking.getLabId().equalsIgnoreCase(labId)) {
                count++;
            }
        }
        return count;
    }

    private void refreshSeatCache(String labId, int seatNumber) {
        Lab lab = findLab(labId);
        Seat seat = lab == null ? null : lab.findSeat(seatNumber);
        if (seat == null) {
            return;
        }
        Booking active = findActiveBooking(labId, seatNumber);
        if (active != null) {
            seat.syncCache(active.getStudentId(), active.getRecordedAt());
        } else {
            seat.clearCache();
        }
    }

    private String formatTimestamp(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), clock.getZone())
                .withNano(0).toString();
    }

    private long parseTimestamp(String value) {
        if (value == null || value.isEmpty()) {
            return clock.instant().toEpochMilli();
        }
        try {
            return LocalDateTime.parse(value).atZone(clock.getZone()).toInstant().toEpochMilli();
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid reservation time.");
        }
    }

    private long nextId() {
        return ++memoryIdSequence;
    }

    private BookingRecord toRecord(Booking booking) {
        return new BookingRecord(booking.getId(), booking.getLabId(), booking.getSeatNumber(),
                booking.getStudentId(), booking.getStartMs(), booking.getEndMs(),
                booking.getState().name(), booking.getCreatedMs(), booking.getDecidedMs(),
                booking.getNote(), booking.getRecordedAt());
    }

    private void mirrorLab(Lab lab) {
        if (labRepository == null) {
            return;
        }
        try {
            labRepository.upsert(toLabRecord(lab));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not save the lab change.", exception);
        }
    }

    private LabRecord toLabRecord(Lab lab) {
        List<SeatRecord> seats = new ArrayList<>();
        for (Seat seat : lab.getSeats()) {
            seats.add(new SeatRecord(seat.getNumber(), seat.isUnderMaintenance()
                    ? SeatRecord.MAINTENANCE : SeatRecord.AVAILABLE));
        }
        return new LabRecord(lab.getId(), lab.getName(), lab.getZoneId(), seats);
    }

    private Lab requireLab(String labId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            throw new IllegalArgumentException("That lab was not found.");
        }
        return lab;
    }

    Lab loadLab(String id, String name, int seatCount) {
        validateLab(name, seatCount);
        if (id == null || id.trim().isEmpty() || findLab(id) != null) {
            throw new IllegalArgumentException("Invalid or duplicate lab ID.");
        }
        for (Lab lab : labs) {
            if (lab.getName().equalsIgnoreCase(name.trim())) {
                throw new IllegalArgumentException("A lab with that name already exists.");
            }
        }
        Lab lab = new Lab(id.trim(), name.trim(), seatCount);
        labs.add(lab);
        return lab;
    }

    void loadReservation(String labId, int seatNumber, String studentId) {
        loadReservation(labId, seatNumber, studentId, null);
    }

    void loadReservation(String labId, int seatNumber, String studentId, String reservedAt) {
        Lab lab = findLab(labId);
        Seat seat = lab == null ? null : lab.findSeat(seatNumber);
        if (lab == null || seat == null || studentId == null
                || getReservationCount(studentId) >= MAX_RESERVATIONS_PER_STUDENT
                || findActiveBooking(lab.getId(), seatNumber) != null) {
            throw new IllegalArgumentException("Invalid or duplicate seat reservation.");
        }
        long created = parseTimestamp(reservedAt);
        Booking booking = new Booking(nextId(), lab.getId(), seatNumber, studentId,
                created, null, BookingState.RESERVED, created);
        booking.setRecordedAt(reservedAt == null || reservedAt.isEmpty() ? null : reservedAt);
        bookings.add(booking);
        refreshSeatCache(lab.getId(), seatNumber);
    }

    private void validateLab(String name, int seatCount) {
        validateLabName(name);
        if (seatCount < 1 || seatCount > MAX_SEATS_PER_LAB) {
            throw new IllegalArgumentException("Enter a lab name and 1 to "
                    + MAX_SEATS_PER_LAB + " seats.");
        }
    }

    private void validateLabName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter a lab name.");
        }
        if (name.trim().length() > 60) {
            throw new IllegalArgumentException("Use at most 60 characters for the lab name.");
        }
    }
}
