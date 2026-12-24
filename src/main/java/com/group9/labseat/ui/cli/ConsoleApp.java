package com.group9.labseat.ui.cli;

import com.group9.labseat.*;

import com.group9.labseat.repo.AccountRepository;
import com.group9.labseat.repo.AuditRecord;
import com.group9.labseat.repo.NotificationRecord;
import com.group9.labseat.repo.OverlapConflictException;
import com.group9.labseat.repo.WaitlistRecord;

import java.io.EOFException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class ConsoleApp {
    private static final int SEATS_PER_ROW = 10;

    private final Scanner scanner;
    private final AccountService accounts;
    private final ReservationService reservations;
    private final DataStore dataStore;

    ConsoleApp(Scanner scanner, Path dataFile) throws IOException {
        this(scanner, Persistence.Handle.forText(dataFile));
    }

    ConsoleApp(Scanner scanner, Persistence.Handle handle) throws IOException {
        this.scanner = scanner;
        if (handle.isEmbedded()) {
            accounts = new AccountService(Clock.systemUTC(), handle.embedded());
            reservations = new ReservationService(Clock.systemUTC(), handle.embedded(),
                    handle.embedded());
            loadFromStore(handle);
            dataStore = null;
        } else {
            accounts = new AccountService();
            reservations = new ReservationService();
            dataStore = new DataStore(handle.textFile());
            dataStore.load(accounts, reservations);
        }
        Bootstrap.ensureDefaultLab(accounts, reservations, this::saveData);
    }

    private void loadFromStore(Persistence.Handle handle) throws IOException {
        try {
            accounts.loadFrom(handle.embedded());
            reservations.loadFrom(handle.embedded(), handle.embedded());
        } catch (IOException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IOException("Could not read the saved data: " + exception.getMessage(),
                    exception);
        }
    }

    public static void main(String[] args) {
        Persistence.Handle handle = openHandle(args);
        try (Scanner scanner = new Scanner(System.in)) {
            new ConsoleApp(scanner, handle).run();
        } catch (UncheckedIOException exception) {
            System.out.println();
            System.out.println("Goodbye.");
        } catch (IOException exception) {
            System.err.println("Could not read or save project data: " + exception.getMessage());
            System.exit(1);
        }
    }

    /** A ".txt" argument selects the legacy text file; anything else is a data folder. */
    static Persistence.Handle openHandle(String[] args) {
        if (args.length > 0) {
            Path given = Path.of(args[0]);
            if (given.getFileName() != null
                    && given.getFileName().toString().endsWith(".txt")) {
                return Persistence.Handle.forText(given);
            }
            return Persistence.open(given, given.resolve("computer-lab-data.txt"));
        }
        Path dataDir = Path.of("data");
        return Persistence.open(dataDir, dataDir.resolve("computer-lab-data.txt"));
    }

    void run() throws IOException {
        createFirstAdminIfNeeded();
        Scheduler scheduler = new Scheduler(reservations, 30);
        try {
            runMenuLoop();
        } finally {
            scheduler.stop();
        }
    }

    private void runMenuLoop() throws IOException {
        boolean running = true;
        while (running) {
            System.out.println("\nComputer Lab Seat Reservation");
            System.out.println("1. Register student");
            System.out.println("2. Log in");
            System.out.println("3. Exit");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    registerStudent();
                    break;
                case "2":
                    logIn();
                    break;
                case "3":
                    running = false;
                    break;
                default:
                    System.out.println("Please choose 1, 2, or 3.");
            }
        }
        System.out.println("Goodbye.");
    }

    private void createFirstAdminIfNeeded() throws IOException {
        if (accounts.hasAdmin()) {
            return;
        }

        System.out.println("First run: create the administrator account.");
        while (!accounts.hasAdmin()) {
            String id = readLine("Administrator ID: ");
            String name = readLine("Administrator name: ");
            char[] password = readLine("Password (at least 8 characters, letters and digits): ").toCharArray();
            try {
                accounts.createAdmin(id, name, password);
                saveData();
                System.out.println("Administrator account created.");
            } catch (IllegalArgumentException exception) {
                System.out.println(exception.getMessage());
            }
        }
    }

    private void registerStudent() throws IOException {
        String id = readLine("Student ID: ");
        String name = readLine("Student name: ");
        char[] password = readLine("Password (at least 8 characters, letters and digits): ").toCharArray();
        try {
            accounts.registerStudent(id, name, password);
            saveData();
            System.out.println("Student account created.");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void logIn() throws IOException {
        String id = readLine("ID: ");
        char[] password = readLine("Password: ").toCharArray();
        LoginResult result = accounts.login(id, password);
        if (!result.isSuccess()) {
            if (result.getStatus() == LoginResult.Status.INACTIVE_ACCOUNT) {
                System.out.println("This account is deactivated. Ask an administrator to reactivate it.");
            } else {
                System.out.println("ID or password is not correct.");
            }
            return;
        }

        User user = result.getUser();
        System.out.println("Welcome, " + user.getName() + ".");
        if (result.needsPasswordChange()) {
            System.out.println("An administrator set your password. Choose a new one now.");
            changePassword(user);
        }
        if (user instanceof Admin admin) {
            adminMenu(admin);
        } else {
            studentMenu((Student) user);
        }
    }

    private void studentMenu(Student student) throws IOException {
        boolean loggedIn = true;
        while (loggedIn) {
            System.out.println("\nStudent menu");
            System.out.println("1. View labs");
            System.out.println("2. View seats in a lab");
            System.out.println("3. Book a seat for a date and time");
            System.out.println("4. Book now (walk-in)");
            System.out.println("5. My bookings");
            System.out.println("6. Reschedule or extend a booking");
            System.out.println("7. Cancel a booking");
            System.out.println("8. Check in / check out");
            System.out.println("9. Join the waitlist");
            System.out.println("10. Claim a waitlist offer");
            System.out.println("11. My notifications");
            System.out.println("12. Change password");
            System.out.println("13. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1" -> showLabs();
                case "2" -> showSeats(false);
                case "3" -> bookSlotFlow(student);
                case "4" -> bookNowFlow(student);
                case "5" -> myBookings(student);
                case "6" -> rescheduleOrExtendFlow(student);
                case "7" -> cancelBookingFlow(student);
                case "8" -> checkInOutFlow(student);
                case "9" -> waitlistFlow(student);
                case "10" -> claimWaitlistFlow(student);
                case "11" -> myNotifications(student);
                case "12" -> changePassword(student);
                case "13" -> loggedIn = false;
                default -> System.out.println("Please choose a number from 1 to 13.");
            }
        }
    }

    private void bookSlotFlow(Student student) throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        printSeatMap(lab, accounts, false);
        int seatNumber = readInteger("Seat number (1-" + lab.getSeatCount()
                + ", or 0 for the first free seat): ");
        LocalDate date = readDate("Date (YYYY-MM-DD or a weekday, e.g. Monday): ",
                lab.getId());
        LocalTime start = readTime("Start (e.g. 7:30 PM): ");
        LocalTime end = readTime("End (e.g. 10:00 PM): ");
        try {
            if (seatNumber == 0) {
                seatNumber = reservations.findFirstFreeSeatForWindow(lab.getId(),
                        date.atTime(start), date.atTime(end));
                if (seatNumber == 0) {
                    System.out.println("No seat is free for that window.");
                    return;
                }
                System.out.println("First free seat for that window: " + seatNumber);
            }
            Booking booking = reservations.bookSlot(lab.getId(), seatNumber, student.getId(),
                    date.atTime(start), date.atTime(end));
            saveData();
            System.out.println("Booked " + describeBooking(booking));
        } catch (IllegalArgumentException | OverlapConflictException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void bookNowFlow(Student student) throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        printSeatMap(lab, accounts, false);
        int seatNumber = readInteger("Seat number (1-" + lab.getSeatCount()
                + ", or 0 for the first free seat): ");
        int minutes = readInteger("Duration in minutes (" + reservations.policy().getMinSlotMinutes()
                + "-" + reservations.policy().getMaxSlotMinutes() + "): ");
        try {
            if (seatNumber == 0) {
                seatNumber = reservations.findFirstAvailableSeat(lab.getId());
                if (seatNumber == 0) {
                    System.out.println("No seat is free.");
                    return;
                }
                System.out.println("First free seat: " + seatNumber);
            }
            Booking booking = reservations.bookNow(lab.getId(), seatNumber, student.getId(),
                    minutes);
            saveData();
            System.out.println("Booked " + describeBooking(booking));
        } catch (IllegalArgumentException | OverlapConflictException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void myBookings(Student student) {
        List<Booking> mine = myActiveBookings(student);
        if (mine.isEmpty()) {
            System.out.println("You have no active booking.");
            return;
        }
        for (Booking booking : mine) {
            System.out.println(describeBooking(booking));
        }
    }

    private void rescheduleOrExtendFlow(Student student) throws IOException {
        Booking booking = pickMyActiveBooking(student);
        if (booking == null) {
            return;
        }
        System.out.println("1. Reschedule (new date and time)");
        System.out.println("2. Extend (new end time)");
        System.out.println("3. Shorten (new end time)");
        String choice = readLine("Choose an option: ");
        try {
            switch (choice) {
                case "1" -> {
                    LocalDate date = readDate(
                            "New date (YYYY-MM-DD or a weekday, e.g. Monday): ",
                            booking.getLabId());
                    LocalTime start = readTime("New start (e.g. 7:30 PM): ");
                    LocalTime end = readTime("New end (e.g. 9:00 PM): ");
                    reservations.rescheduleBooking(booking.getId(), student.getId(),
                            date.atTime(start), date.atTime(end));
                }
                case "2" -> {
                    LocalDate date = readDate(
                            "New end date (YYYY-MM-DD or a weekday, e.g. Monday): ",
                            booking.getLabId());
                    LocalTime end = readTime("New end (e.g. 9:00 PM): ");
                    reservations.extendBooking(booking.getId(), student.getId(),
                            date.atTime(end));
                }
                case "3" -> {
                    LocalDate date = readDate(
                            "New end date (YYYY-MM-DD or a weekday, e.g. Monday): ",
                            booking.getLabId());
                    LocalTime end = readTime("New end (e.g. 9:00 PM): ");
                    reservations.shortenBooking(booking.getId(), student.getId(),
                            date.atTime(end));
                }
                default -> {
                    System.out.println("Nothing changed.");
                    return;
                }
            }
            saveData();
            System.out.println("Updated: " + describeBooking(booking));
        } catch (IllegalArgumentException | OverlapConflictException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void cancelBookingFlow(Student student) throws IOException {
        Booking booking = pickMyActiveBooking(student);
        if (booking == null) {
            return;
        }
        System.out.println(describeBooking(booking));
        String confirm = readLine("Type YES to cancel this booking: ");
        if (!confirm.equalsIgnoreCase("YES")) {
            System.out.println("Nothing was cancelled.");
            return;
        }
        try {
            reservations.cancelBooking(booking.getId(), student.getId(), false, null);
            saveData();
            System.out.println("Cancelled (" + booking.getState().name().toLowerCase()
                    .replace('_', ' ') + ").");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void checkInOutFlow(Student student) throws IOException {
        Booking booking = pickMyActiveBooking(student);
        if (booking == null) {
            return;
        }
        System.out.println("1. Check in");
        System.out.println("2. Hold as running late");
        System.out.println("3. Check out");
        String choice = readLine("Choose an option: ");
        try {
            switch (choice) {
                case "1" -> reservations.checkIn(booking.getId(), student.getId());
                case "2" -> reservations.holdAsRunningLate(booking.getId(), student.getId());
                case "3" -> reservations.checkOut(booking.getId(), student.getId());
                default -> {
                    return;
                }
            }
            saveData();
            System.out.println("Done: " + describeBooking(booking));
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void waitlistFlow(Student student) throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        LocalDate date = readDate("Date (YYYY-MM-DD or a weekday, e.g. Monday): ",
                lab.getId());
        LocalTime start = readTime("Start (e.g. 7:30 PM): ");
        LocalTime end = readTime("End (e.g. 10:00 PM): ");
        reservations.joinWaitlist(lab.getId(), student.getId(), date.atTime(start),
                date.atTime(end));
        System.out.println("You are on the waitlist for " + lab.getName() + " ("
                + lab.getId() + "), " + TimeFormat.friendlyDate(date) + ", "
                + TimeFormat.range(start.getHour() * 60 + start.getMinute(),
                        end.getHour() * 60 + end.getMinute()) + ".");
    }

    /** Shows the student's open offers and books the picked window on a free seat. */
    private void claimWaitlistFlow(Student student) throws IOException {
        List<WaitlistRecord> offers = reservations.openOffersFor(student.getId());
        if (offers.isEmpty()) {
            System.out.println("You have no open offer. You will be notified when"
                    + " a seat frees up for a window you joined.");
            return;
        }
        for (int index = 0; index < offers.size(); index++) {
            System.out.println((index + 1) + ". "
                    + reservations.describeWaitlistOffer(offers.get(index)));
        }
        String value = readLine("Offer number to claim (Enter to leave it open): ");
        if (value.isEmpty()) {
            return;
        }
        int choice;
        try {
            choice = Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            System.out.println("Please enter a number.");
            return;
        }
        if (choice < 1 || choice > offers.size()) {
            System.out.println("No such offer.");
            return;
        }
        try {
            String confirmation = reservations.claimWaitlistOffer(
                    offers.get(choice - 1).id(), student.getId(), 0);
            saveData();
            System.out.println(confirmation);
        } catch (RuntimeException conflict) {
            System.out.println(conflict.getMessage());
        }
    }

    private void myNotifications(Student student) {
        List<NotificationRecord> items = reservations.notificationsFor(student.getId());
        if (items.isEmpty()) {
            System.out.println("No notifications.");
            return;
        }
        for (NotificationRecord item : items) {
            System.out.println("- " + item.message());
        }
    }

    private List<Booking> myActiveBookings(Student student) {
        List<Booking> mine = new ArrayList<>();
        for (Booking booking : reservations.getBookings()) {
            if (booking.isActive() && booking.getStudentId().equalsIgnoreCase(student.getId())) {
                mine.add(booking);
            }
        }
        return mine;
    }

    private Booking pickMyActiveBooking(Student student) throws IOException {
        List<Booking> mine = myActiveBookings(student);
        if (mine.isEmpty()) {
            System.out.println("You have no active booking.");
            return null;
        }
        for (int index = 0; index < mine.size(); index++) {
            System.out.println((index + 1) + ". " + describeBooking(mine.get(index)));
        }
        int choice = readInteger("Number (1-" + mine.size() + ", 0 to stop): ");
        if (choice < 1 || choice > mine.size()) {
            return null;
        }
        return mine.get(choice - 1);
    }

    private String describeBooking(Booking booking) {
        return reservations.describeBooking(booking);
    }

    private LocalDate readDate(String prompt, String labId) throws IOException {
        while (true) {
            String value = readLine(prompt);
            DayOfWeek day = ReservationService.parseDayOfWeek(value);
            if (day != null) {
                return reservations.nextDateForDayOfWeek(labId, day);
            }
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException exception) {
                System.out.println("Use YYYY-MM-DD or a weekday name such as Monday.");
            }
        }
    }

    private LocalTime readTime(String prompt) throws IOException {
        while (true) {
            String value = readLine(prompt);
            try {
                return LocalTime.ofSecondOfDay(TimeFormat.parse(value) * 60L);
            } catch (IllegalArgumentException exception) {
                System.out.println(exception.getMessage());
            }
        }
    }

    private void cancelFromMyReservations(Student student) throws IOException {
        List<ReservationService.ReservationView> myReservations =
                reservations.findReservationsFor(student.getId());
        if (myReservations.isEmpty()) {
            System.out.println("You have no reservation.");
            return;
        }
        for (int index = 0; index < myReservations.size(); index++) {
            System.out.println((index + 1) + ". " + myReservations.get(index).describe());
        }
        int choice = readInteger("Number to cancel (1-" + myReservations.size()
                + ", 0 to keep all): ");
        if (choice < 1 || choice > myReservations.size()) {
            System.out.println("Nothing was cancelled.");
            return;
        }
        ReservationService.ReservationView chosen = myReservations.get(choice - 1);
        if (reservations.cancelReservation(chosen.labId(), chosen.seatNumber(), student.getId())) {
            saveData();
            System.out.println("Reservation cancelled.");
        } else {
            System.out.println("That reservation could not be cancelled.");
        }
    }

    private void adminMenu(Admin admin) throws IOException {
        boolean loggedIn = true;
        while (loggedIn) {
            System.out.println("\nAdministrator menu");
            System.out.println("1. View labs");
            System.out.println("2. View seats in a lab");
            System.out.println("3. Manage labs");
            System.out.println("4. Register a student");
            System.out.println("5. List accounts");
            System.out.println("6. Manage student accounts");
            System.out.println("7. Cancel any seat reservation");
            System.out.println("8. View usage report");
            System.out.println("9. Save usage report to a file");
            System.out.println("10. Change password");
            System.out.println("11. Reset a student's no-show strikes");
            System.out.println("12. Close a lab (emergency closure)");
            System.out.println("13. Add a weekly schedule block");
            System.out.println("14. View the audit log");
            System.out.println("15. Set booking limits");
            System.out.println("16. Export bookings as CSV");
            System.out.println("17. Export a booking to a calendar file");
            System.out.println("18. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showLabs();
                    break;
                case "2":
                    showSeats(true);
                    break;
                case "3":
                    manageLabs();
                    break;
                case "4":
                    registerStudent();
                    break;
                case "5":
                    listAccounts();
                    break;
                case "6":
                    manageStudents();
                    break;
                case "7":
                    cancelAnyReservation();
                    break;
                case "8":
                    showUsageReport();
                    break;
                case "9":
                    saveUsageReport();
                    break;
                case "10":
                    changePassword(admin);
                    break;
                case "11":
                    resetStrikesFlow();
                    break;
                case "12":
                    closeLabFlow();
                    break;
                case "13":
                    weeklyBlockFlow();
                    break;
                case "14":
                    auditLogView();
                    break;
                case "15":
                    policyLimitsFlow();
                    break;
                case "16":
                    exportCsvFlow();
                    break;
                case "17":
                    exportIcsFlow();
                    break;
                case "18":
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 18.");
            }
        }
    }

    private void resetStrikesFlow() throws IOException {
        String id = readLine("Student ID: ");
        reservations.waiveStrikes(id);
        saveData();
        System.out.println("Strikes reset for " + id + ".");
    }

    private void closeLabFlow() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        String reason = readLine("Reason: ");
        LocalDate startDate = readDate("Closure start date (YYYY-MM-DD or a weekday): ",
                lab.getId());
        LocalTime startTime = readTime("Start (e.g. 7:30 PM): ");
        LocalDate endDate = readDate("Closure end date (YYYY-MM-DD or a weekday): ",
                lab.getId());
        LocalTime endTime = readTime("End (e.g. 10:00 PM): ");
        ZoneId zone = ZoneId.of(lab.getZoneId());
        reservations.addClosure(lab.getId(), reason,
                startDate.atTime(startTime).atZone(zone).toInstant(),
                endDate.atTime(endTime).atZone(zone).toInstant());
        saveData();
        System.out.println("The lab is closed; conflicting bookings were cancelled"
                + " without penalty and the students were notified.");
    }

    private void weeklyBlockFlow() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        String day = readLine("Weekday (MONDAY...SUNDAY): ").trim().toUpperCase();
        int start = readInteger("Start minute of day (for example 480 for 08:00): ");
        int end = readInteger("End minute of day (for example 600 for 10:00): ");
        String reason = readLine("Reason: ");
        try {
            reservations.addRecurringBlock(lab.getId(), reason, DayOfWeek.valueOf(day),
                    start, end);
            saveData();
            System.out.println("Weekly block saved.");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void auditLogView() {
        List<AuditRecord> trail = reservations.getAuditTrail();
        if (trail.isEmpty()) {
            System.out.println("The audit log is empty.");
            return;
        }
        int first = Math.max(0, trail.size() - 20);
        for (int index = first; index < trail.size(); index++) {
            AuditRecord entry = trail.get(index);
            System.out.println(LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(entry.atMs()), ZoneId.systemDefault())
                    + " " + entry.actor() + " " + entry.action() + ": " + entry.detail());
        }
    }

    private void policyLimitsFlow() throws IOException {
        BookingPolicy policy = reservations.policy();
        System.out.println("Current limits: slot " + policy.getMinSlotMinutes() + "-"
                + policy.getMaxSlotMinutes() + " minutes, step "
                + policy.getSlotStepMinutes() + ", advance " + policy.getMaxAdvanceDays()
                + " days, up to " + policy.getMaxUpcomingBookings() + " upcoming bookings, "
                + policy.getMaxHoursPerDay() + " hours per day.");
        policy.setMinSlotMinutes(readNumberOrKeep("Minimum slot minutes",
                policy.getMinSlotMinutes()));
        policy.setMaxSlotMinutes(readNumberOrKeep("Maximum slot minutes",
                policy.getMaxSlotMinutes()));
        policy.setSlotStepMinutes(readNumberOrKeep("Slot step minutes",
                policy.getSlotStepMinutes()));
        policy.setMaxAdvanceDays(readNumberOrKeep("Advance days", policy.getMaxAdvanceDays()));
        policy.setMaxUpcomingBookings(readNumberOrKeep("Max upcoming bookings",
                policy.getMaxUpcomingBookings()));
        policy.setMaxHoursPerDay(readNumberOrKeep("Max hours per day",
                policy.getMaxHoursPerDay()));
        reservations.persistPolicy();
        saveData();
        System.out.println("Booking limits saved.");
    }

    private int readNumberOrKeep(String label, int current) throws IOException {
        String value = readLine(label + " [" + current + "] (Enter keeps): ");
        if (value.isEmpty()) {
            return current;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            System.out.println("Kept " + current + ".");
            return current;
        }
    }

    private void exportCsvFlow() throws IOException {
        String fileName = readLine("File name (press Enter for reports/bookings.csv): ");
        if (fileName.isEmpty()) {
            fileName = "reports/bookings.csv";
        }
        Path target = Path.of(fileName);
        if (Files.exists(target) && !readLine(target + " exists. Overwrite? (YES/no): ")
                .equalsIgnoreCase("YES")) {
            System.out.println("Export cancelled.");
            return;
        }
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, com.group9.labseat.export.CsvExporter
                    .bookingsCsv(reservations), StandardCharsets.UTF_8);
            System.out.println("Bookings exported to " + target + ".");
        } catch (IOException exception) {
            System.out.println("The export failed: " + exception.getMessage());
        }
    }

    private void exportIcsFlow() throws IOException {
        long id = readInteger("Booking id (see My bookings): ");
        Booking booking = null;
        for (Booking candidate : reservations.getBookings()) {
            if (candidate.getId() == id) {
                booking = candidate;
                break;
            }
        }
        if (booking == null) {
            System.out.println("That booking was not found.");
            return;
        }
        Path target = Path.of(readLine("Calendar file (press Enter for reports/booking-"
                + id + ".ics): "));
        if (target.toString().isEmpty() || target.toString().isBlank()) {
            target = Path.of("reports/booking-" + id + ".ics");
        }
        if (Files.exists(target) && !readLine(target + " exists. Overwrite? (YES/no): ")
                .equalsIgnoreCase("YES")) {
            System.out.println("Export cancelled.");
            return;
        }
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, com.group9.labseat.export.IcsExporter
                    .forBooking(booking, reservations.findLab(booking.getLabId())),
                    StandardCharsets.UTF_8);
            System.out.println("Calendar file saved to " + target + ".");
        } catch (IOException exception) {
            System.out.println("The export failed: " + exception.getMessage());
        }
    }

    private void saveUsageReport() throws IOException {
        String fileName = readLine("File name (press Enter for reports/usage-report.txt): ");
        if (fileName.isEmpty()) {
            fileName = "reports/usage-report.txt";
        }
        Path target = Path.of(fileName);
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, ReportService.usageReportText(accounts, reservations),
                    StandardCharsets.UTF_8);
            System.out.println("Usage report saved to " + target + ".");
        } catch (IOException exception) {
            System.out.println("The report could not be saved: " + exception.getMessage());
        }
    }

    private void showLabs() {
        System.out.println("Labs:");
        for (Lab lab : reservations.getLabs()) {
            int reserved = reservations.getReservedSeatCount(lab.getId());
            System.out.println(lab.getId() + " - " + lab.getName() + ": "
                    + lab.getSeatCount() + " seats, " + reserved + " reserved, "
                    + (lab.getSeatCount() - reserved) + " available");
        }
    }

    private void showSeats(boolean viewerIsAdmin) {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        printSeatMap(lab, accounts);
    }

    public static void printSeatMap(Lab lab, AccountService accounts) {
        printSeatMap(lab, accounts, true);
    }

    public static void printSeatMap(Lab lab, AccountService accounts, boolean viewerIsAdmin) {
        System.out.println("Seat map for " + lab.getId() + " - " + lab.getName() + ":");
        List<Seat> seats = lab.getSeats();
        for (int index = 0; index < seats.size(); index++) {
            Seat seat = seats.get(index);
            if (index > 0 && index % SEATS_PER_ROW == 0) {
                System.out.println();
            }
            System.out.print(String.format("%3d [%s]  ", seat.getNumber(),
                    seat.isReserved() ? "X" : " "));
        }
        System.out.println();
        System.out.println("[ ] available   [X] reserved");
        int reservedCount = 0;
        for (Seat seat : seats) {
            if (seat.isReserved()) {
                System.out.println(SeatPrivacy.describe(seat, accounts, viewerIsAdmin) + ".");
                reservedCount++;
            }
        }
        if (reservedCount == 0) {
            System.out.println("All " + lab.getSeatCount() + " seats are available.");
        } else {
            System.out.println(reservedCount + " of " + lab.getSeatCount()
                    + " seats are reserved.");
        }
    }

    private void addLab() throws IOException {
        String name = readLine("Lab name: ");
        int seatCount = readInteger("Number of seats (1-"
                + ReservationService.MAX_SEATS_PER_LAB + "): ");
        try {
            Lab lab = reservations.addLab(name, seatCount);
            saveData();
            System.out.println("Lab " + lab.getId() + " added.");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void manageLabs() throws IOException {
        boolean managing = true;
        while (managing) {
            System.out.println("\nManage labs");
            System.out.println("1. List labs");
            System.out.println("2. Add a lab");
            System.out.println("3. Rename a lab");
            System.out.println("4. Remove a lab");
            System.out.println("5. Add seats to a lab");
            System.out.println("6. Remove seats from a lab");
            System.out.println("7. Back");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showLabs();
                    break;
                case "2":
                    addLab();
                    break;
                case "3":
                    renameLab();
                    break;
                case "4":
                    removeLab();
                    break;
                case "5":
                    addSeatsToLab();
                    break;
                case "6":
                    removeSeatsFromLab();
                    break;
                case "7":
                    managing = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 7.");
            }
        }
    }

    private void removeSeatsFromLab() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        int count = readInteger("How many seats to remove: ");
        try {
            if (reservations.removeSeats(lab.getId(), count)) {
                saveData();
                System.out.println("Lab " + lab.getId() + " now has "
                        + lab.getSeatCount() + " seats.");
            } else {
                System.out.println("Those seats include reservations. Cancel them first.");
            }
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void addSeatsToLab() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        int count = readInteger("How many seats to add: ");
        try {
            Lab updated = reservations.addSeats(lab.getId(), count);
            saveData();
            System.out.println("Lab " + updated.getId() + " now has "
                    + updated.getSeatCount() + " seats.");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void renameLab() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        String name = readLine("New lab name: ");
        try {
            Lab renamed = reservations.renameLab(lab.getId(), name);
            saveData();
            System.out.println("Lab " + renamed.getId() + " renamed to " + renamed.getName() + ".");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void removeLab() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        try {
            if (reservations.removeLab(lab.getId())) {
                saveData();
                System.out.println("Lab " + lab.getId() + " removed.");
            } else {
                System.out.println("The lab still has "
                        + reservations.getReservedSeatCount(lab.getId())
                        + " reservation(s). Cancel them first.");
            }
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void reserveSeat(Student student) throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        int seatNumber = readSeatNumberForReservation(lab);
        if (seatNumber == 0) {
            return;
        }
        if (reservations.reserveSeat(lab.getId(), seatNumber, student.getId())) {
            saveData();
            System.out.println("Seat reserved.");
        } else {
            System.out.println(reservations.reservationBlocker(lab.getId(), seatNumber,
                    student.getId()));
        }
    }

    private int readSeatNumberForReservation(Lab lab) {
        String input = readLine("Seat number (1-" + lab.getSeatCount()
                + "), or press Enter for the first free seat: ");
        if (input.isEmpty()) {
            int suggested = reservations.findFirstAvailableSeat(lab.getId());
            if (suggested == 0) {
                System.out.println("Every seat in " + lab.getName() + " is reserved.");
                return 0;
            }
            System.out.println("Suggesting seat " + suggested + ".");
            return suggested;
        }
        try {
            return Integer.parseInt(input);
        } catch (NumberFormatException exception) {
            System.out.println("Please enter a whole number.");
            return 0;
        }
    }

    private void changeReservation(Student student) throws IOException {
        Lab currentLab = chooseLab();
        if (currentLab == null) {
            return;
        }
        int currentSeat = readSeatNumber(currentLab, "Current seat number");
        Lab newLab = chooseLab();
        if (newLab == null) {
            return;
        }
        int newSeat = readSeatNumber(newLab, "New seat number");
        if (reservations.changeReservation(currentLab.getId(), currentSeat, newLab.getId(),
                newSeat, student.getId())) {
            saveData();
            System.out.println("Reservation changed.");
        } else {
            System.out.println("The current seat is not yours, or the new seat is unavailable.");
        }
    }

    private void cancelOwnReservation(Student student) throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        int seatNumber = readSeatNumber(lab, "Seat number");
        if (reservations.cancelReservation(lab.getId(), seatNumber, student.getId())) {
            saveData();
            System.out.println("Reservation cancelled.");
        } else {
            System.out.println("You do not have a reservation for that seat.");
        }
    }

    private void cancelAnyReservation() throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        int seatNumber = readSeatNumber(lab, "Seat number");
        if (reservations.cancelAnyReservation(lab.getId(), seatNumber)) {
            saveData();
            System.out.println("Reservation cancelled.");
        } else {
            System.out.println("That seat has no reservation.");
        }
    }

    private void listAccounts() {
        for (User user : accounts.getUsers()) {
            System.out.println(user.getRole() + ": " + user.getId() + " - " + user.getName()
                    + (user.isActive() ? "" : " [inactive]"));
        }
    }

    private void showMyReservations(Student student) {
        boolean found = false;
        for (Lab lab : reservations.getLabs()) {
            for (Seat seat : lab.getSeats()) {
                if (seat.isReserved() && student.getId().equalsIgnoreCase(seat.getStudentId())) {
                    System.out.println(lab.getName() + " (" + lab.getId() + "), seat "
                            + seat.getNumber()
                            + (seat.getReservedAt() == null ? "" : ", reserved "
                                    + seat.getReservedAt().replace('T', ' ')));
                    found = true;
                }
            }
        }
        if (!found) {
            System.out.println("You have no reservation.");
        }
    }

    private void changePassword(User user) throws IOException {
        char[] currentPassword = readLine("Current password: ").toCharArray();
        char[] newPassword = readLine("New password (at least 8 characters, letters and digits): ").toCharArray();
        char[] repeatedPassword = readLine("Repeat the new password: ").toCharArray();
        try {
            if (!Arrays.equals(newPassword, repeatedPassword)) {
                System.out.println("The new passwords do not match.");
                return;
            }
            accounts.changePassword(user.getId(), currentPassword, newPassword);
            saveData();
            System.out.println("Password changed.");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        } finally {
            Arrays.fill(currentPassword, '\0');
            Arrays.fill(newPassword, '\0');
            Arrays.fill(repeatedPassword, '\0');
        }
    }

    private void manageStudents() throws IOException {
        boolean managing = true;
        while (managing) {
            System.out.println("\nManage student accounts");
            System.out.println("1. List students");
            System.out.println("2. Deactivate a student");
            System.out.println("3. Reactivate a student");
            System.out.println("4. Reset a student password");
            System.out.println("5. Search students");
            System.out.println("6. View a student's reservations");
            System.out.println("7. Back");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    listStudents();
                    break;
                case "2":
                    setStudentActive(false);
                    break;
                case "3":
                    setStudentActive(true);
                    break;
                case "4":
                    resetStudentPassword();
                    break;
                case "5":
                    searchStudents();
                    break;
                case "6":
                    showStudentReservations();
                    break;
                case "7":
                    managing = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 7.");
            }
        }
    }

    private void showStudentReservations() {
        User user = accounts.findById(readLine("Student ID: "));
        if (!(user instanceof Student student)) {
            System.out.println("That student was not found.");
            return;
        }
        List<ReservationService.ReservationView> found =
                reservations.findReservationsFor(student.getId());
        if (found.isEmpty()) {
            System.out.println(student.getName() + " has no reservation.");
            return;
        }
        System.out.println(student.getName() + " (" + student.getId() + "):");
        for (ReservationService.ReservationView view : found) {
            System.out.println("  " + view.describe());
        }
    }

    private void searchStudents() {
        String query = readLine("Search by student ID or name: ");
        List<User> matches = accounts.searchStudents(query);
        if (matches.isEmpty()) {
            System.out.println("No student matches that search.");
            return;
        }
        for (User user : matches) {
            System.out.println(user.getId() + " - " + user.getName() + ", "
                    + reservations.getReservationCount(user.getId()) + " reservation(s)"
                    + (user.isActive() ? "" : " [inactive]"));
        }
    }

    private void listStudents() {
        boolean found = false;
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                System.out.println(user.getId() + " - " + user.getName() + ", "
                        + reservations.getReservationCount(user.getId()) + " reservation(s)"
                        + (user.isActive() ? "" : " [inactive]"));
                found = true;
            }
        }
        if (!found) {
            System.out.println("No student accounts have been registered.");
        }
    }

    private void setStudentActive(boolean active) throws IOException {
        String id = readLine("Student ID: ");
        try {
            boolean changed = active ? accounts.activateStudent(id) : accounts.deactivateStudent(id);
            if (!changed) {
                System.out.println(active ? "That student is already active."
                        : "That student is already inactive.");
                return;
            }
            int cancelled = active ? 0 : reservations.cancelAllForStudent(id);
            saveData();
            if (active) {
                System.out.println("Student activated.");
            } else {
                System.out.println("Student deactivated." + (cancelled > 0
                        ? " " + cancelled + " reservation(s) cancelled." : ""));
            }
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        }
    }

    private void resetStudentPassword() throws IOException {
        String id = readLine("Student ID: ");
        char[] password = readLine("New password (at least 8 characters, letters and digits): ").toCharArray();
        try {
            accounts.resetPassword(id, password);
            saveData();
            System.out.println("Password reset. Tell the student the new password.");
        } catch (IllegalArgumentException exception) {
            System.out.println(exception.getMessage());
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void showUsageReport() {
        printUsageReport(accounts, reservations);
    }

    public static void printUsageReport(AccountService accounts, ReservationService reservations) {
        System.out.print(ReportService.usageReportText(accounts, reservations));
    }

    private Lab chooseLab() {
        showLabs();
        return readLab("Lab ID: ");
    }

    private Lab readLab(String prompt) {
        Lab lab = reservations.findLab(readLine(prompt));
        if (lab == null) {
            System.out.println("That lab was not found.");
        }
        return lab;
    }

    private int readSeatNumber(Lab lab, String prompt) {
        return readInteger(prompt + " (1-" + lab.getSeatCount() + "): ");
    }

    private int readInteger(String prompt) {
        try {
            return Integer.parseInt(readLine(prompt));
        } catch (NumberFormatException exception) {
            System.out.println("Please enter a whole number.");
            return -1;
        }
    }

    private String readLine(String prompt) {
        System.out.print(prompt);
        if (!scanner.hasNextLine()) {
            throw new UncheckedIOException("Input ended.", new EOFException("Input ended."));
        }
        return scanner.nextLine().trim();
    }

    private void saveData() throws IOException {
        if (dataStore == null) {
            return; // embedded-store mode already persisted every change as it happened
        }
        dataStore.save(accounts, reservations);
    }
}
