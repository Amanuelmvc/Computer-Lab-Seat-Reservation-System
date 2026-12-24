package com.group9.labseat;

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
import com.group9.labseat.repo.WaitlistRecord;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Labs, seats and bookings with their business rules. The booking list is the
 * source of truth; every seat carries a small cache (owner and time) derived
 * from the active bookings so the front ends can render seat maps cheaply.
 * When repositories are supplied, every change is mirrored to them at once,
 * and the store-level overlap checks turn double-booking races into a single winner.
 */
public class ReservationService {

    public static final int MAX_SEATS_PER_LAB = 100;
    public static final int MAX_RESERVATIONS_PER_STUDENT = 3;

    private final List<Lab> labs = new ArrayList<>();
    private final List<Booking> bookings = new ArrayList<>();
    private final List<ScheduleBlock> blocks = new ArrayList<>();
    private final List<StrikeRecord> strikes = new ArrayList<>();
    private final List<WaitlistRecord> waitlist = new ArrayList<>();
    private final List<NotificationRecord> notifications = new ArrayList<>();
    private final List<AuditRecord> auditTrail = new ArrayList<>();
    private final Clock clock;
    private final LabRepository labRepository;
    private final BookingRepository bookingRepository;
    private final ScheduleRepository scheduleRepository;
    private final ConfigRepository configRepository;
    private final BookingPolicy policy = new BookingPolicy();
    private long memoryIdSequence;
    private long blockSequence;
    private long strikeSequence;
    private long waitlistSequence;
    private long notificationSequence;
    private long auditSequence;

    public ReservationService() {
        this(Clock.systemUTC());
    }

    public ReservationService(Clock clock) {
        this(clock, null, null, null, null);
    }

    public ReservationService(Clock clock, LabRepository labRepository,
            BookingRepository bookingRepository) {
        this(clock, labRepository, bookingRepository, null, null);
    }

    public ReservationService(Clock clock, LabRepository labRepository,
            BookingRepository bookingRepository, ScheduleRepository scheduleRepository,
            ConfigRepository configRepository) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.labRepository = labRepository;
        this.bookingRepository = bookingRepository;
        this.scheduleRepository = scheduleRepository;
        this.configRepository = configRepository;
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
        if (holdsTimedBooking(studentId)) {
            return "You already have a timed booking. A seat held until cancelled cannot"
                    + " be combined with timed bookings - cancel that booking first.";
        }
        if (lab.findSeat(seatNumber).isUnderMaintenance()) {
            return "That seat is under maintenance.";
        }
        if (findActiveBooking(lab.getId(), seatNumber) != null) {
            return "That seat is already reserved.";
        }
        return null;
    }

    /** First seat with no active booking overlapping the given local window. */
    public synchronized int findFirstFreeSeatForWindow(String labId, LocalDateTime startLocal,
            LocalDateTime endLocal) {
        Lab lab = findLab(labId);
        if (lab == null) {
            return 0;
        }
        return firstSeatFreeInWindow(lab, toInstant(lab, startLocal).toEpochMilli(),
                toInstant(lab, endLocal).toEpochMilli());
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
                || findActiveBooking(lab.getId(), seatNumber) != null
                || bookingPaused(studentId)) {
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
                    + (reservedAt == null ? "" : ", reserved " + friendlyRecorded(reservedAt));
        }

        /** "2026-03-02T09:00" becomes "2026-03-02 9:00 AM"; odd input stays as-is. */
        private static String friendlyRecorded(String recordedAt) {
            try {
                return TimeFormat.friendlyDateTime(
                        java.time.LocalDateTime.parse(recordedAt));
            } catch (RuntimeException exception) {
                return recordedAt.replace('T', ' ');
            }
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


    // ------------------------------------------------- schedule-aware engine

    public BookingPolicy policy() {
        return policy;
    }

    /**
     * The next calendar date on the given weekday, in the lab's own time zone.
     * Today counts when its weekday matches, so a picked day always resolves
     * to a concrete bookable date between today and six days ahead.
     */
    public synchronized LocalDate nextDateForDayOfWeek(String labId, DayOfWeek day) {
        Lab lab = findLab(labId);
        ZoneId zone = ZoneId.of(lab == null ? ZoneId.systemDefault().getId()
                : lab.getZoneId());
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        int daysAhead = (day.getValue() - today.getDayOfWeek().getValue() + 7) % 7;
        return today.plusDays(daysAhead);
    }

    /**
     * Reads a weekday from free text such as "Monday", "tue" or "SUNDAY"
     * (case does not matter). Returns null when the text is not a weekday.
     */
    public static DayOfWeek parseDayOfWeek(String text) {
        if (text == null) {
            return null;
        }
        String value = text.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case "monday", "mon", "mo":
                return DayOfWeek.MONDAY;
            case "tuesday", "tues", "tue", "tu":
                return DayOfWeek.TUESDAY;
            case "wednesday", "weds", "wed", "we":
                return DayOfWeek.WEDNESDAY;
            case "thursday", "thurs", "thur", "thu", "th":
                return DayOfWeek.THURSDAY;
            case "friday", "fri", "fr":
                return DayOfWeek.FRIDAY;
            case "saturday", "sat", "sa":
                return DayOfWeek.SATURDAY;
            case "sunday", "sun", "su":
                return DayOfWeek.SUNDAY;
            default:
                return null;
        }
    }

    /** Walk-in booking with an exact duration that starts right now. */
    public synchronized Booking bookNow(String labId, int seatNumber, String studentId,
            int minutes) {
        Lab lab = requireLab(labId);
        requireSeat(lab, seatNumber);
        requireBookableStudent(studentId);
        if (minutes < policy.getMinSlotMinutes() || minutes > policy.getMaxSlotMinutes()) {
            throw new IllegalArgumentException("A booking lasts " + policy.getMinSlotMinutes()
                    + " to " + policy.getMaxSlotMinutes() + " minutes.");
        }
        Instant start = clock.instant();
        Instant end = start.plusSeconds(minutes * 60L);
        if (!lab.windowFitsOpeningHours(start, end)) {
            throw new IllegalArgumentException("The lab is closed right now.");
        }
        if (windowBlocked(lab.getId(), start, end)) {
            throw new IllegalArgumentException("That time is blocked on the schedule.");
        }
        requireUpcomingCapacity(studentId);
        requireHoursPerDay(studentId, lab, start, minutes);
        return createSlotBooking(lab, seatNumber, studentId, start, end);
    }

    /** Future booking with a date, start and end time in the lab's local time. */
    public synchronized Booking bookSlot(String labId, int seatNumber, String studentId,
            LocalDateTime startLocal, LocalDateTime endLocal) {
        Lab lab = requireLab(labId);
        requireSeat(lab, seatNumber);
        requireBookableStudent(studentId);
        Instant start = toInstant(lab, startLocal);
        Instant end = toInstant(lab, endLocal);
        validateWindow(lab, start, end, true);
        requireUpcomingCapacity(studentId);
        requireHoursPerDay(studentId, lab, start, Duration.between(start, end).toMinutes());
        return createSlotBooking(lab, seatNumber, studentId, start, end);
    }

    private Booking createSlotBooking(Lab lab, int seatNumber, String studentId,
            Instant start, Instant end) {
        long now = clock.instant().toEpochMilli();
        Booking booking = new Booking(nextId(), lab.getId(), seatNumber, studentId.trim(),
                start.toEpochMilli(), end.toEpochMilli(), BookingState.RESERVED, now);
        booking.setRecordedAt(formatTimestamp(now));
        addBooking(booking);
        audit(studentId.trim(), "book", lab.getId() + " seat " + seatNumber);
        return booking;
    }

    private void validateWindow(Lab lab, Instant start, Instant end, boolean requireFuture) {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("The end must be after the start.");
        }
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes < policy.getMinSlotMinutes()) {
            throw new IllegalArgumentException("The shortest booking is "
                    + policy.getMinSlotMinutes() + " minutes.");
        }
        if (minutes > policy.getMaxSlotMinutes()) {
            throw new IllegalArgumentException("The longest booking is "
                    + policy.getMaxSlotMinutes() + " minutes.");
        }
        ZonedDateTime startLocal = start.atZone(ZoneId.of(lab.getZoneId()));
        int minuteOfDay = startLocal.getHour() * 60 + startLocal.getMinute();
        if (minuteOfDay % policy.getSlotStepMinutes() != 0) {
            throw new IllegalArgumentException("Start times move in "
                    + policy.getSlotStepMinutes() + "-minute steps.");
        }
        Instant now = clock.instant();
        if (requireFuture && start.isBefore(now)) {
            throw new IllegalArgumentException("That time is in the past.");
        }
        if (start.isAfter(now.plusSeconds(policy.getMaxAdvanceDays() * 86_400L))) {
            throw new IllegalArgumentException("You can book at most "
                    + policy.getMaxAdvanceDays() + " days ahead.");
        }
        if (!lab.windowFitsOpeningHours(start, end)) {
            throw new IllegalArgumentException("The lab is closed during part of that time.");
        }
        if (windowBlocked(lab.getId(), start, end)) {
            throw new IllegalArgumentException("That time is blocked on the schedule.");
        }
    }

    private void requireBookableStudent(String studentId) {
        if (studentId == null || studentId.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter a student ID.");
        }
        if (bookingPaused(studentId)) {
            throw new IllegalArgumentException("Bookings are paused for this account because"
                    + " of repeated no-shows. Ask an administrator to reset the strikes.");
        }
    }

    private void requireUpcomingCapacity(String studentId) {
        if (getReservationCount(studentId) >= policy.getMaxUpcomingBookings()) {
            throw new IllegalArgumentException("You already hold the maximum of "
                    + policy.getMaxUpcomingBookings() + " upcoming bookings.");
        }
    }

    private void requireHoursPerDay(String studentId, Lab lab, Instant start, long minutes) {
        requireHoursPerDayExcluding(studentId, lab, start, minutes, 0);
    }

    /** Same as above, but one booking (by id) can be left out of the count. */
    private void requireHoursPerDayExcluding(String studentId, Lab lab, Instant start,
            long minutes, long ignoreId) {
        ZonedDateTime dayStart = start.atZone(ZoneId.of(lab.getZoneId())).toLocalDate()
                .atStartOfDay(ZoneId.of(lab.getZoneId()));
        long dayStartMs = dayStart.toInstant().toEpochMilli();
        long dayEndMs = dayStartMs + 86_400_000L;
        long booked = 0;
        for (Booking booking : bookings) {
            if (!booking.isActive()
                    || !booking.getStudentId().equalsIgnoreCase(studentId)
                    || booking.getEndMs() == null
                    || booking.getId() == ignoreId
                    || booking.getStartMs() < dayStartMs
                    || booking.getStartMs() >= dayEndMs) {
                continue;
            }
            booked += (booking.getEndMs() - booking.getStartMs()) / 60_000L;
        }
        if (booked + minutes > policy.getMaxHoursPerDay() * 60L) {
            throw new IllegalArgumentException("You can book at most "
                    + policy.getMaxHoursPerDay() + " hours per day.");
        }
    }

    /** Moves an active booking to a new time on its own seat, atomically. */
    public synchronized void rescheduleBooking(long bookingId, String studentId,
            LocalDateTime newStartLocal, LocalDateTime newEndLocal) {
        Booking booking = requireOwnedActiveBooking(bookingId, studentId);
        Lab lab = requireLab(booking.getLabId());
        Instant newStart = toInstant(lab, newStartLocal);
        Instant newEnd = toInstant(lab, newEndLocal);
        if (newStart.toEpochMilli() == booking.getStartMs()
                && newEnd.toEpochMilli() == booking.getEndMs()) {
            throw new IllegalArgumentException("That is already the booked time - pick another.");
        }
        validateWindow(lab, newStart, newEnd, true);
        requireHoursPerDayExcluding(studentId, lab, newStart,
                Duration.between(newStart, newEnd).toMinutes(), booking.getId());
        long oldStart = booking.getStartMs();
        Long oldEnd = booking.getEndMs();
        booking.setTimes(newStart.toEpochMilli(), newEnd.toEpochMilli());
        try {
            checkSeatConflict(booking, booking.getId());
            checkStudentConflict(booking, booking.getId());
            saveBooking(booking);
        } catch (RuntimeException conflict) {
            booking.setTimes(oldStart, oldEnd);
            throw conflict;
        }
        audit(studentId, "reschedule", lab.getId() + " seat " + booking.getSeatNumber());
    }

    /** Extends an active booking into the following slot, only when it is free. */
    public synchronized void extendBooking(long bookingId, String studentId,
            LocalDateTime newEndLocal) {
        Booking booking = requireOwnedActiveBooking(bookingId, studentId);
        if (booking.getEndMs() == null) {
            throw new IllegalArgumentException("A walk-in reservation runs until you cancel it.");
        }
        Lab lab = requireLab(booking.getLabId());
        Instant newEnd = toInstant(lab, newEndLocal);
        if (newEnd.toEpochMilli() <= booking.getEndMs()) {
            throw new IllegalArgumentException("The new end must be later than the current end.");
        }
        Instant tailStart = Instant.ofEpochMilli(booking.getEndMs());
        if (!lab.windowFitsOpeningHours(tailStart, newEnd)) {
            throw new IllegalArgumentException("The lab is closed during part of that time.");
        }
        if (windowBlocked(lab.getId(), tailStart, newEnd)) {
            throw new IllegalArgumentException("That time is blocked on the schedule.");
        }
        requireHoursPerDayExcluding(studentId, lab,
                Instant.ofEpochMilli(booking.getStartMs()),
                Duration.between(Instant.ofEpochMilli(booking.getStartMs()), newEnd).toMinutes(),
                booking.getId());
        long oldEnd = booking.getEndMs();
        booking.setEndMs(newEnd.toEpochMilli());
        try {
            checkSeatConflict(booking, booking.getId());
            checkStudentConflict(booking, booking.getId());
            saveBooking(booking);
        } catch (RuntimeException conflict) {
            booking.setEndMs(oldEnd);
            throw conflict;
        }
    }

    /** Shortens an active booking; the freed tail becomes available again. */
    public synchronized void shortenBooking(long bookingId, String studentId,
            LocalDateTime newEndLocal) {
        Booking booking = requireOwnedActiveBooking(bookingId, studentId);
        Lab lab = requireLab(booking.getLabId());
        Instant newEnd = toInstant(lab, newEndLocal);
        if (newEnd.toEpochMilli() <= booking.getStartMs()) {
            throw new IllegalArgumentException("The booking must keep its start time.");
        }
        if (booking.getEndMs() != null && newEnd.toEpochMilli() >= booking.getEndMs()) {
            throw new IllegalArgumentException("The new end must be earlier than the current end.");
        }
        booking.setEndMs(newEnd.toEpochMilli());
        saveBooking(booking);
    }

    /** Cancels with a state that tells early, late, and administrator apart. */
    public synchronized void cancelBooking(long bookingId, String studentId, boolean byAdmin,
            String reason) {
        Booking booking = bookingById(bookingId);
        if (booking == null || !booking.isActive()) {
            throw new IllegalArgumentException("That booking is not active.");
        }
        if (!byAdmin && (studentId == null
                || !booking.getStudentId().equalsIgnoreCase(studentId))) {
            throw new IllegalArgumentException("That booking belongs to another student.");
        }
        if (booking.getState() == BookingState.CHECKED_IN) {
            throw new IllegalArgumentException("Use check-out for a booking you already started.");
        }
        Instant now = clock.instant();
        BookingState state;
        String note;
        if (byAdmin) {
            state = BookingState.ADMIN_CANCELLED;
            note = reason == null || reason.isEmpty()
                    ? "cancelled by the administrator" : "cancelled by the administrator: " + reason;
        } else if (booking.getEndMs() != null && now.toEpochMilli() > booking.getStartMs()
                - policy.getLateCancelCutoffMinutes() * 60_000L) {
            state = BookingState.LATE_CANCELLED;
            note = "cancelled inside the late window";
        } else {
            state = BookingState.CANCELLED;
            note = "cancelled early";
        }
        booking.setState(state, now.toEpochMilli());
        booking.setNote(note);
        saveBooking(booking);
        refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
        String labLabel = booking.getLabId();
        notifyUser(booking.getStudentId(), "Booking " + labLabel + " seat "
                + booking.getSeatNumber() + ": " + note + ".");
        if (booking.getEndMs() != null) {
            offerWindowToWaitlist(booking.getLabId(), booking.getStartMs(), booking.getEndMs());
        }
        audit(byAdmin ? "admin" : studentId, "cancel", labLabel + " seat "
                + booking.getSeatNumber());
    }

    /** Check-in inside the grace period, counted from the slot start. */
    public synchronized void checkIn(long bookingId, String studentId) {
        Booking booking = requireOwnedActiveBooking(bookingId, studentId);
        if (booking.getState() == BookingState.CHECKED_IN) {
            throw new IllegalArgumentException("You are already checked in.");
        }
        Instant now = clock.instant();
        if (now.toEpochMilli() < booking.getStartMs()) {
            throw new IllegalArgumentException("Check-in opens when the slot starts.");
        }
        if (now.toEpochMilli() > checkInDeadline(booking)) {
            throw new IllegalArgumentException("The check-in window is over.");
        }
        booking.setState(BookingState.CHECKED_IN, now.toEpochMilli());
        saveBooking(booking);
    }

    /** One-time hold that stretches the check-in deadline. */
    public synchronized void holdAsRunningLate(long bookingId, String studentId) {
        Booking booking = requireOwnedActiveBooking(bookingId, studentId);
        if (booking.getNote() != null && booking.getNote().contains("late-hold")) {
            throw new IllegalArgumentException("The running-late hold was already used.");
        }
        Instant now = clock.instant();
        if (now.toEpochMilli() > checkInDeadline(booking)) {
            throw new IllegalArgumentException("It is too late to hold the seat.");
        }
        booking.setNote((booking.getNote() == null ? "" : booking.getNote() + "; ")
                + "late-hold " + policy.getLateHoldMinutes() + "m");
        saveBooking(booking);
    }

    /** Early check-out ends the booking and frees the remaining time. */
    public synchronized void checkOut(long bookingId, String studentId) {
        Booking booking = requireOwnedActiveBooking(bookingId, studentId);
        if (booking.getState() != BookingState.CHECKED_IN) {
            throw new IllegalArgumentException("Check in before checking out.");
        }
        Instant now = clock.instant();
        boolean early = booking.getEndMs() != null && now.toEpochMilli() < booking.getEndMs();
        booking.setState(BookingState.COMPLETED, now.toEpochMilli());
        booking.setNote(early ? "checked out early" : "checked out");
        saveBooking(booking);
        refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
        if (booking.getEndMs() != null) {
            offerWindowToWaitlist(booking.getLabId(), booking.getStartMs(), booking.getEndMs());
        }
    }

    /** Background pass: no-shows, completions, waitlist offers. Returns changes made. */
    public synchronized int processDueEvents() {
        Instant now = clock.instant();
        int changed = 0;
        for (Booking booking : new ArrayList<>(bookings)) {
            if (booking.getState() == BookingState.RESERVED
                    && now.toEpochMilli() > checkInDeadline(booking)) {
                booking.setState(BookingState.NO_SHOW, now.toEpochMilli());
                booking.setNote("no-show: never checked in");
                saveBooking(booking);
                refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
                addStrike(booking.getStudentId(), "no-show at seat "
                        + booking.getSeatNumber());
                notifyUser(booking.getStudentId(), "Your booking in " + booking.getLabId()
                        + " was released because you did not check in.");
                if (booking.getEndMs() != null) {
                    offerWindowToWaitlist(booking.getLabId(), booking.getStartMs(),
                            booking.getEndMs());
                }
                changed++;
            } else if (booking.getState() == BookingState.CHECKED_IN
                    && booking.getEndMs() != null
                    && now.toEpochMilli() >= booking.getEndMs()) {
                booking.setState(BookingState.COMPLETED, now.toEpochMilli());
                booking.setNote("completed");
                saveBooking(booking);
                refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
                offerWindowToWaitlist(booking.getLabId(), booking.getStartMs(),
                        booking.getEndMs());
                changed++;
            }
        }
        changed += expireWaitlistOffers(now);
        return changed;
    }

    private long checkInDeadline(Booking booking) {
        long deadline = booking.getStartMs() + policy.getCheckInGraceMinutes() * 60_000L;
        if (booking.getNote() != null && booking.getNote().contains("late-hold")) {
            deadline += policy.getLateHoldMinutes() * 60_000L;
        }
        return deadline;
    }

    // ------------------------------------------------------------- strikes

    private void addStrike(String studentId, String reason) {
        long now = clock.instant().toEpochMilli();
        StrikeRecord record = new StrikeRecord(++strikeSequence, studentId, now, reason, false);
        strikes.add(record);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.insertStrike(studentId, now, reason);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the strike.", exception);
            }
        }
        notifyUser(studentId, "You received a strike: " + reason + ".");
        if (bookingPaused(studentId)) {
            notifyUser(studentId, "Bookings are paused for your account until an"
                    + " administrator resets your strikes.");
        }
    }

    public synchronized int activeStrikes(String studentId) {
        long cutoff = clock.instant().toEpochMilli()
                - policy.getStrikeWindowDays() * 86_400_000L;
        int count = 0;
        for (StrikeRecord strike : strikes) {
            if (!strike.waived() && strike.studentId().equalsIgnoreCase(studentId)
                    && strike.atMs() >= cutoff) {
                count++;
            }
        }
        return count;
    }

    public synchronized boolean bookingPaused(String studentId) {
        return activeStrikes(studentId) >= policy.getMaxStrikes();
    }

    public synchronized void waiveStrikes(String studentId) {
        for (int index = 0; index < strikes.size(); index++) {
            StrikeRecord strike = strikes.get(index);
            if (strike.studentId().equalsIgnoreCase(studentId) && !strike.waived()) {
                strikes.set(index, new StrikeRecord(strike.id(), strike.studentId(),
                        strike.atMs(), strike.reason(), true));
            }
        }
        if (scheduleRepository != null) {
            try {
                scheduleRepository.waiveStrikes(studentId);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the strikes.", exception);
            }
        }
        notifyUser(studentId, "An administrator reset your strikes.");
    }

    // ------------------------------------------------------------ waitlist

    public synchronized long joinWaitlist(String labId, String studentId,
            LocalDateTime startLocal, LocalDateTime endLocal) {
        Lab lab = requireLab(labId);
        long start = toInstant(lab, startLocal).toEpochMilli();
        long end = toInstant(lab, endLocal).toEpochMilli();
        for (WaitlistRecord entry : waitlist) {
            if (entry.labId().equalsIgnoreCase(lab.getId())
                    && entry.studentId().equalsIgnoreCase(studentId)
                    && entry.startMs() == start && entry.endMs() == end
                    && (WaitlistRecord.WAITING.equals(entry.status())
                        || WaitlistRecord.OFFERED.equals(entry.status()))) {
                return entry.id();
            }
        }
        WaitlistRecord entry = new WaitlistRecord(++waitlistSequence, lab.getId(),
                studentId.trim(), start, end, clock.instant().toEpochMilli(),
                WaitlistRecord.WAITING, null);
        waitlist.add(entry);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.insertWaitlist(entry);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not join the waitlist.", exception);
            }
        }
        return entry.id();
    }

    public synchronized void leaveWaitlist(long entryId, String studentId) {
        WaitlistRecord entry = waitlistEntry(entryId);
        if (entry == null || !entry.studentId().equalsIgnoreCase(studentId)) {
            throw new IllegalArgumentException("That waitlist entry was not found.");
        }
        updateWaitlistEntry(new WaitlistRecord(entry.id(), entry.labId(), entry.studentId(),
                entry.startMs(), entry.endMs(), entry.joinedMs(), WaitlistRecord.CANCELLED,
                null));
    }

    /** Claims an open offer for a free seat in the offered window. */
    public synchronized String claimWaitlistOffer(long entryId, String studentId,
            int preferredSeat) {
        WaitlistRecord entry = waitlistEntry(entryId);
        if (entry == null || !entry.studentId().equalsIgnoreCase(studentId)
                || !WaitlistRecord.OFFERED.equals(entry.status())) {
            throw new IllegalArgumentException("There is no open offer for you.");
        }
        if (clock.instant().toEpochMilli() > entry.offerUntilMs()) {
            expireOneWaitlistEntry(entry);
            throw new IllegalArgumentException("The offer expired.");
        }
        Lab lab = requireLab(entry.labId());
        requireBookableStudent(studentId);
        int seat = preferredSeat;
        if (seat <= 0) {
            seat = firstSeatFreeInWindow(lab, entry.startMs(), entry.endMs());
            if (seat == 0) {
                throw new IllegalArgumentException("No seat is free for that window any more.");
            }
        } else {
            requireSeat(lab, seat);
        }
        Instant start = Instant.ofEpochMilli(entry.startMs());
        Instant end = Instant.ofEpochMilli(entry.endMs());
        validateWindow(lab, start, end, false);
        requireUpcomingCapacity(studentId);
        requireHoursPerDay(studentId, lab, start,
                Duration.between(start, end).toMinutes());
        Booking booking = createSlotBooking(lab, seat, studentId, start, end);
        updateWaitlistEntry(new WaitlistRecord(entry.id(), entry.labId(), entry.studentId(),
                entry.startMs(), entry.endMs(), entry.joinedMs(), WaitlistRecord.CLAIMED,
                entry.offerUntilMs()));
        return "Seat " + seat + " is yours for that window (booking " + booking.getId() + ").";
    }

    private int firstSeatFreeInWindow(Lab lab, long startMs, long endMs) {
        for (Seat seat : lab.getSeats()) {
            if (seat.isUnderMaintenance()) {
                continue;
            }
            boolean taken = false;
            for (Booking booking : bookings) {
                if (booking.isActive() && booking.getLabId().equalsIgnoreCase(lab.getId())
                        && booking.getSeatNumber() == seat.getNumber()
                        && booking.getStartMs() < endMs && startMs < booking.getEndMs()) {
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                return seat.getNumber();
            }
        }
        return 0;
    }

    private void offerWindowToWaitlist(String labId, long startMs, long endMs) {
        WaitlistRecord next = null;
        for (WaitlistRecord entry : waitlist) {
            if (WaitlistRecord.WAITING.equals(entry.status())
                    && entry.labId().equalsIgnoreCase(labId)
                    && entry.startMs() < endMs && startMs < entry.endMs()) {
                if (next == null || entry.joinedMs() < next.joinedMs()) {
                    next = entry;
                }
            }
        }
        if (next == null) {
            return;
        }
        long until = clock.instant().toEpochMilli() + policy.getClaimMinutes() * 60_000L;
        updateWaitlistEntry(new WaitlistRecord(next.id(), next.labId(), next.studentId(),
                next.startMs(), next.endMs(), next.joinedMs(), WaitlistRecord.OFFERED, until));
        Lab offerLab = findLab(labId);
        String place = offerLab == null ? labId
                : offerLab.getName() + " (" + offerLab.getId() + ")";
        notifyUser(next.studentId(), "A seat in " + place + " became free for your window."
                + " Claim it within " + policy.getClaimMinutes() + " minutes"
                + " from the menu (Claim a waitlist offer).");
    }

    private int expireWaitlistOffers(Instant now) {
        int expired = 0;
        for (WaitlistRecord entry : new ArrayList<>(waitlist)) {
            if (WaitlistRecord.OFFERED.equals(entry.status())
                    && entry.offerUntilMs() != null && now.toEpochMilli() > entry.offerUntilMs()) {
                expireOneWaitlistEntry(entry);
                expired++;
            }
        }
        return expired;
    }

    private void expireOneWaitlistEntry(WaitlistRecord entry) {
        updateWaitlistEntry(new WaitlistRecord(entry.id(), entry.labId(), entry.studentId(),
                entry.startMs(), entry.endMs(), entry.joinedMs(), WaitlistRecord.EXPIRED, null));
        notifyUser(entry.studentId(), "Your claim window for " + entry.labId() + " expired.");
        offerWindowToWaitlist(entry.labId(), entry.startMs(), entry.endMs());
    }

    private WaitlistRecord waitlistEntry(long id) {
        for (WaitlistRecord entry : waitlist) {
            if (entry.id() == id) {
                return entry;
            }
        }
        return null;
    }

    public synchronized List<WaitlistRecord> getWaitlist() {
        return Collections.unmodifiableList(waitlist);
    }

    /** The open, unexpired offers a student can still claim, in join order. */
    public synchronized List<WaitlistRecord> openOffersFor(String studentId) {
        List<WaitlistRecord> offers = new ArrayList<>();
        long now = clock.instant().toEpochMilli();
        for (WaitlistRecord entry : waitlist) {
            if (WaitlistRecord.OFFERED.equals(entry.status())
                    && entry.studentId().equalsIgnoreCase(studentId)
                    && entry.offerUntilMs() != null && now <= entry.offerUntilMs()) {
                offers.add(entry);
            }
        }
        return offers;
    }

    /** Friendly one-line text for an open offer, ending with the minutes left. */
    public synchronized String describeWaitlistOffer(WaitlistRecord offer) {
        Lab lab = findLab(offer.labId());
        ZoneId zone = ZoneId.of(lab == null ? ZoneId.systemDefault().getId()
                : lab.getZoneId());
        String labName = lab == null ? offer.labId() : lab.getName();
        LocalDateTime start = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(offer.startMs()), zone).withNano(0);
        LocalDateTime end = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(offer.endMs()), zone).withNano(0);
        long minutesLeft = Math.max(0L,
                (offer.offerUntilMs() - clock.instant().toEpochMilli()) / 60_000L);
        return labName + ", " + TimeFormat.friendlyDateTime(start) + " to "
                + TimeFormat.friendlyDateTime(end) + " (" + minutesLeft + " minutes left)";
    }

    // -------------------------------------------------- blocks and closures

    /** Weekly recurring block (class, exam, workshop) on one weekday. */
    public synchronized void addRecurringBlock(String labId, String reason, DayOfWeek day,
            int startMinute, int endMinute) {
        ScheduleBlock block = new ScheduleBlock(++blockSequence, labId, reason, true, day,
                startMinute, endMinute, null, null);
        blocks.add(block);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.insertBlock(labId, reason, true, day.name(), startMinute,
                        endMinute, null, null);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the block.", exception);
            }
        }
        cancelConflictingFutureBookings(block, reason);
    }

    /** One-off closure (for example an emergency lab closure). */
    public synchronized void addClosure(String labId, String reason, Instant start,
            Instant end) {
        ScheduleBlock block = new ScheduleBlock(++blockSequence, labId, reason, false, null,
                0, 0, start.toEpochMilli(), end.toEpochMilli());
        blocks.add(block);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.insertBlock(labId, reason, false, null, null, null,
                        start.toEpochMilli(), end.toEpochMilli());
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the closure.", exception);
            }
        }
        cancelConflictingFutureBookings(block, reason);
    }

    public synchronized void removeBlock(long id) {
        blocks.removeIf(block -> block.getId() == id);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.deleteBlock(id);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not remove the block.", exception);
            }
        }
    }

    public synchronized List<ScheduleBlock> getBlocks() {
        return Collections.unmodifiableList(blocks);
    }

    public synchronized boolean windowBlocked(String labId, Instant start, Instant end) {
        ScheduleBlock.ZoneResolver zones = id -> ZoneId.of(requireLab(id).getZoneId());
        Instant cursor = start;
        while (cursor.isBefore(end)) {
            for (ScheduleBlock block : blocks) {
                if (block.covers(labId, cursor, zones)) {
                    return true;
                }
            }
            cursor = cursor.plusSeconds(30 * 60L);
        }
        for (ScheduleBlock block : blocks) {
            if (block.covers(labId, end.minusSeconds(1), zones)) {
                return true;
            }
        }
        return false;
    }

    /** Cancels future conflicting bookings with zero penalty and notifies the students. */
    private void cancelConflictingFutureBookings(ScheduleBlock block, String reason) {
        Instant now = clock.instant();
        ScheduleBlock.ZoneResolver zones = id -> ZoneId.of(requireLab(id).getZoneId());
        for (Booking booking : new ArrayList<>(bookings)) {
            if (!booking.isActive() || booking.getEndMs() == null
                    || booking.getStartMs() < now.toEpochMilli()) {
                continue;
            }
            Instant slotStart = Instant.ofEpochMilli(booking.getStartMs());
            Instant slotEnd = Instant.ofEpochMilli(booking.getEndMs());
            Instant cursor = slotStart;
            boolean conflicts = false;
            while (!cursor.isAfter(slotEnd) && !conflicts) {
                conflicts = block.covers(booking.getLabId(), cursor, zones);
                cursor = cursor.plusSeconds(15 * 60L);
            }
            if (conflicts) {
                booking.setState(BookingState.ADMIN_CANCELLED, now.toEpochMilli());
                booking.setNote("cancelled without penalty: " + reason);
                saveBooking(booking);
                refreshSeatCache(booking.getLabId(), booking.getSeatNumber());
                notifyUser(booking.getStudentId(), "Your booking in " + booking.getLabId()
                        + " was cancelled without penalty: " + reason + ".");
                offerWindowToWaitlist(booking.getLabId(), booking.getStartMs(),
                        booking.getEndMs());
            }
        }
    }

    // --------------------------------------------------------- maintenance

    /** Student flow: flag a broken seat, free it, and suggest another seat. */
    public synchronized String reportSeatProblem(String labId, int seatNumber,
            String studentId, String description) {
        Lab lab = requireLab(labId);
        requireSeat(lab, seatNumber);
        Seat seat = lab.findSeat(seatNumber);
        seat.setMaintenance(true);
        if (labRepository != null) {
            try {
                labRepository.updateSeat(lab.getId(), seatNumber, SeatRecord.MAINTENANCE);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the maintenance.", exception);
            }
        }
        Booking active = findActiveBooking(lab.getId(), seatNumber);
        if (active != null) {
            active.setState(BookingState.ADMIN_CANCELLED, clock.instant().toEpochMilli());
            active.setNote("seat taken out of service: " + description);
            saveBooking(active);
            notifyUser(active.getStudentId(), "Seat " + seatNumber + " in " + lab.getId()
                    + " was taken out for maintenance. Pick another free seat.");
            refreshSeatCache(lab.getId(), seatNumber);
            if (active.getEndMs() != null) {
                offerWindowToWaitlist(lab.getId(), active.getStartMs(), active.getEndMs());
            }
        }
        audit(studentId, "report seat problem", lab.getId() + " seat " + seatNumber);
        int suggestion = findFirstAvailableSeat(lab.getId());
        if (suggestion > 0) {
            return "Seat " + seatNumber + " was taken out of service. A free seat: "
                    + suggestion + ".";
        }
        return "Seat " + seatNumber + " was taken out of service.";
    }

    public synchronized void clearMaintenance(String labId, int seatNumber) {
        Lab lab = requireLab(labId);
        if (seatNumber < 1 || seatNumber > lab.getSeatCount()) {
            throw new IllegalArgumentException("Seat numbers go from 1 to "
                    + lab.getSeatCount() + ".");
        }
        lab.findSeat(seatNumber).setMaintenance(false);
        if (labRepository != null) {
            try {
                labRepository.updateSeat(lab.getId(), seatNumber, SeatRecord.AVAILABLE);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the maintenance.", exception);
            }
        }
        audit("admin", "maintenance cleared", lab.getId() + " seat " + seatNumber);
    }

    // --------------------------------------------- notifications and audit

    public synchronized void notifyUser(String userId, String message) {
        if (userId == null) {
            return;
        }
        NotificationRecord record = new NotificationRecord(++notificationSequence, userId,
                message, clock.instant().toEpochMilli(), false);
        notifications.add(record);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.appendNotification(userId, message, record.atMs());
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the notification.", exception);
            }
        }
    }

    public synchronized List<NotificationRecord> notificationsFor(String userId) {
        if (scheduleRepository != null) {
            try {
                return Collections.unmodifiableList(scheduleRepository.findNotifications(userId));
            } catch (Exception exception) {
                throw new IllegalStateException("Could not read the notifications.", exception);
            }
        }
        List<NotificationRecord> mine = new ArrayList<>();
        for (NotificationRecord record : notifications) {
            if (record.userId().equalsIgnoreCase(userId)) {
                mine.add(record);
            }
        }
        return Collections.unmodifiableList(mine);
    }

    public synchronized List<AuditRecord> getAuditTrail() {
        if (scheduleRepository != null) {
            try {
                return Collections.unmodifiableList(scheduleRepository.findAudit());
            } catch (Exception exception) {
                throw new IllegalStateException("Could not read the audit log.", exception);
            }
        }
        return Collections.unmodifiableList(auditTrail);
    }

    private void audit(String actor, String action, String detail) {
        AuditRecord record = new AuditRecord(++auditSequence, actor, action, detail,
                clock.instant().toEpochMilli());
        auditTrail.add(record);
        if (scheduleRepository != null) {
            try {
                scheduleRepository.appendAudit(actor, action, detail, record.atMs());
            } catch (Exception exception) {
                throw new IllegalStateException("Could not append to the audit log.", exception);
            }
        }
    }

    // ------------------------------------------------------ policy storage

    /** Persists the current policy limits into the config table. */
    public synchronized void persistPolicy() {
        if (configRepository == null) {
            return;
        }
        try {
            configRepository.putConfig("policy.minSlotMinutes",
                    String.valueOf(policy.getMinSlotMinutes()));
            configRepository.putConfig("policy.maxSlotMinutes",
                    String.valueOf(policy.getMaxSlotMinutes()));
            configRepository.putConfig("policy.slotStepMinutes",
                    String.valueOf(policy.getSlotStepMinutes()));
            configRepository.putConfig("policy.maxAdvanceDays",
                    String.valueOf(policy.getMaxAdvanceDays()));
            configRepository.putConfig("policy.maxUpcomingBookings",
                    String.valueOf(policy.getMaxUpcomingBookings()));
            configRepository.putConfig("policy.maxHoursPerDay",
                    String.valueOf(policy.getMaxHoursPerDay()));
            configRepository.putConfig("policy.checkInGraceMinutes",
                    String.valueOf(policy.getCheckInGraceMinutes()));
            configRepository.putConfig("policy.lateHoldMinutes",
                    String.valueOf(policy.getLateHoldMinutes()));
            configRepository.putConfig("policy.lateCancelCutoffMinutes",
                    String.valueOf(policy.getLateCancelCutoffMinutes()));
            configRepository.putConfig("policy.claimMinutes",
                    String.valueOf(policy.getClaimMinutes()));
            configRepository.putConfig("policy.strikeWindowDays",
                    String.valueOf(policy.getStrikeWindowDays()));
            configRepository.putConfig("policy.maxStrikes",
                    String.valueOf(policy.getMaxStrikes()));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not save the policy.", exception);
        }
    }

    private void loadPolicy(ConfigRepository repository) throws Exception {
        if (repository == null) {
            return;
        }
        applyConfig(repository.getConfig("policy.minSlotMinutes"), policy::setMinSlotMinutes);
        applyConfig(repository.getConfig("policy.maxSlotMinutes"), policy::setMaxSlotMinutes);
        applyConfig(repository.getConfig("policy.slotStepMinutes"), policy::setSlotStepMinutes);
        applyConfig(repository.getConfig("policy.maxAdvanceDays"), policy::setMaxAdvanceDays);
        applyConfig(repository.getConfig("policy.maxUpcomingBookings"),
                policy::setMaxUpcomingBookings);
        applyConfig(repository.getConfig("policy.maxHoursPerDay"), policy::setMaxHoursPerDay);
        applyConfig(repository.getConfig("policy.checkInGraceMinutes"),
                policy::setCheckInGraceMinutes);
        applyConfig(repository.getConfig("policy.lateHoldMinutes"), policy::setLateHoldMinutes);
        applyConfig(repository.getConfig("policy.lateCancelCutoffMinutes"),
                policy::setLateCancelCutoffMinutes);
        applyConfig(repository.getConfig("policy.claimMinutes"), policy::setClaimMinutes);
        applyConfig(repository.getConfig("policy.strikeWindowDays"),
                policy::setStrikeWindowDays);
        applyConfig(repository.getConfig("policy.maxStrikes"), policy::setMaxStrikes);
    }

    private void applyConfig(String value, java.util.function.IntConsumer setter) {
        if (value != null && !value.isBlank()) {
            try {
                setter.accept(Integer.parseInt(value.trim()));
            } catch (NumberFormatException ignored) {
                // keep the default
            }
        }
    }

    // ------------------------------------------------------------- helpers

    private void saveBooking(Booking booking) {
        if (bookingRepository == null) {
            return;
        }
        try {
            bookingRepository.update(toRecord(booking));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not save the booking.", exception);
        }
    }

    private void updateWaitlistEntry(WaitlistRecord entry) {
        for (int index = 0; index < waitlist.size(); index++) {
            if (waitlist.get(index).id() == entry.id()) {
                waitlist.set(index, entry);
                break;
            }
        }
        if (scheduleRepository != null) {
            try {
                scheduleRepository.updateWaitlist(entry);
            } catch (Exception exception) {
                throw new IllegalStateException("Could not save the waitlist.", exception);
            }
        }
    }

    private Booking requireOwnedActiveBooking(long bookingId, String studentId) {
        Booking booking = bookingById(bookingId);
        if (booking == null || !booking.isActive()) {
            throw new IllegalArgumentException("That booking is not active.");
        }
        if (studentId == null || !booking.getStudentId().equalsIgnoreCase(studentId)) {
            throw new IllegalArgumentException("That booking belongs to another student.");
        }
        return booking;
    }

    private Booking bookingById(long id) {
        for (Booking booking : bookings) {
            if (booking.getId() == id) {
                return booking;
            }
        }
        return null;
    }

    private Seat requireSeat(Lab lab, int seatNumber) {
        if (seatNumber < 1 || seatNumber > lab.getSeatCount()) {
            throw new IllegalArgumentException("Seat numbers go from 1 to "
                    + lab.getSeatCount() + ".");
        }
        Seat seat = lab.findSeat(seatNumber);
        if (seat.isUnderMaintenance()) {
            throw new IllegalArgumentException("That seat is under maintenance.");
        }
        return seat;
    }

    private Instant toInstant(Lab lab, LocalDateTime local) {
        return local.atZone(ZoneId.of(lab.getZoneId())).toInstant();
    }

    /** Loads blocks, strikes, waitlist and policy from the repositories. */
    public synchronized void loadScheduleFrom(ScheduleRepository scheduleRepo,
            ConfigRepository configRepo) throws Exception {
        blocks.clear();
        strikes.clear();
        waitlist.clear();
        notifications.clear();
        auditTrail.clear();
        blockSequence = 0;
        strikeSequence = 0;
        waitlistSequence = 0;
        notificationSequence = 0;
        auditSequence = 0;
        for (BlockRecord record : scheduleRepo.findBlocks()) {
            blocks.add(new ScheduleBlock(record.id(), record.labId(), record.reason(),
                    record.weekly(), record.day(), record.startMinute(), record.endMinute(),
                    record.startMs(), record.endMs()));
            if (record.id() > blockSequence) {
                blockSequence = record.id();
            }
        }
        for (StrikeRecord record : scheduleRepo.findStrikes()) {
            strikes.add(record);
            if (record.id() > strikeSequence) {
                strikeSequence = record.id();
            }
        }
        for (WaitlistRecord record : scheduleRepo.findWaitlist()) {
            waitlist.add(record);
            if (record.id() > waitlistSequence) {
                waitlistSequence = record.id();
            }
        }
        loadPolicy(configRepo);
    }

    /** Human-readable one-line description of a booking in the lab's local time. */
    public synchronized String describeBooking(Booking booking) {
        Lab lab = findLab(booking.getLabId());
        ZoneId zone = ZoneId.of(lab == null ? ZoneId.systemDefault().getId()
                : lab.getZoneId());
        String labName = lab == null ? booking.getLabId() : lab.getName();
        LocalDateTime start = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(booking.getStartMs()), zone).withNano(0);
        String window;
        if (booking.getEndMs() == null) {
            window = "since " + TimeFormat.friendlyDateTime(start) + ", until cancelled";
        } else {
            LocalDateTime end = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(booking.getEndMs()), zone).withNano(0);
            window = start.toLocalDate().equals(end.toLocalDate())
                    ? TimeFormat.friendlyDate(start.toLocalDate()) + ", " + TimeFormat.range(
                            start.getHour() * 60 + start.getMinute(),
                            end.getHour() * 60 + end.getMinute())
                    : "from " + TimeFormat.friendlyDate(start.toLocalDate()) + " "
                            + TimeFormat.label(start.getHour() * 60 + start.getMinute())
                            + " to " + TimeFormat.friendlyDate(end.toLocalDate()) + " "
                            + TimeFormat.label(end.getHour() * 60 + end.getMinute());
        }
        return "seat " + booking.getSeatNumber() + " in " + labName + " (" + booking.getLabId()
                + "), " + window + " [" + booking.getState() + ", booking " + booking.getId()
                + "]";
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
            lab.setSchedule(record.schedule().openMinute(), record.schedule().closeMinute(),
                    record.schedule().closedDays(), record.schedule().holidays());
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

    public synchronized List<Booking> getBookings() {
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

    /**
     * One student, one time, one booking: two timed bookings may not overlap,
     * and a reservation that runs until cancelled covers every later moment,
     * so it excludes timed bookings in both directions. Several open-ended
     * holds stay allowed, because the terminal flow hands out up to three.
     */
    private void checkStudentConflict(Booking candidate, long ignoreId) {
        boolean candidateIsHold = candidate.getEndMs() == null;
        for (Booking existing : bookings) {
            if (existing.getId() == ignoreId || !existing.isActive()) {
                continue;
            }
            if (!existing.getStudentId().equalsIgnoreCase(candidate.getStudentId())) {
                continue;
            }
            if (candidateIsHold && existing.getEndMs() == null) {
                continue;
            }
            if (existing.overlapsInTime(candidate)) {
                throw new OverlapConflictException(candidateIsHold
                        ? "You already have a timed booking - cancel it before holding"
                                + " a seat until cancelled."
                        : "You already have a booking for that time.");
            }
        }
    }

    /** True when the student holds at least one active booking with an end time. */
    private boolean holdsTimedBooking(String studentId) {
        for (Booking booking : bookings) {
            if (booking.isActive() && booking.getEndMs() != null
                    && booking.getStudentId().equalsIgnoreCase(studentId)) {
                return true;
            }
        }
        return false;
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
        return new LabRecord(lab.getId(), lab.getName(), lab.getZoneId(), seats,
                lab.schedule());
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
