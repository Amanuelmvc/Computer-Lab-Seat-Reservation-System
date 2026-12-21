import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

public class Tests {
    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        run("register and log in", Tests::testRegisterAndLogin);
        run("registration validates its input", Tests::testRegistrationValidation);
        run("deactivating a student blocks sign-in and frees seats",
                Tests::testDeactivateBlocksLoginAndCancelsReservations);
        run("cancelling reservations ignores ID letter case",
                Tests::testCancelAllIgnoresIdCase);
        run("reactivating a student restores sign-in", Tests::testReactivateRestoresLogin);
        run("account management refuses unknown IDs and the administrator",
                Tests::testAccountManagementRejectsUnknownAndAdmin);
        run("an administrator can reset a student password", Tests::testResetPassword);
        run("a user can change their own password", Tests::testChangePassword);
        run("new passwords need letters and digits", Tests::testPasswordNeedsLettersAndDigits);
        run("very long IDs and names are rejected", Tests::testLengthCaps);
        run("the administrator can change their own password",
                Tests::testAdministratorChangesOwnPassword);
        run("student accounts can be searched", Tests::testSearchStudents);
        run("saving and loading keeps the account status", Tests::testSaveAndLoadKeepsStatus);
        run("reserving records the time", Tests::testReservationTimeIsRecorded);
        run("saving and loading keeps the reservation time",
                Tests::testSaveAndLoadKeepsReservationTime);
        run("a version 2 data file still loads", Tests::testVersionTwoFileLoads);
        run("a version 3 data file still loads", Tests::testVersionThreeFileLoads);
        run("saving keeps a backup of the previous data", Tests::testSaveCreatesBackup);
        run("the original single-lab data file still loads", Tests::testLegacyFileLoads);
        run("an unsupported data file version is rejected", Tests::testUnsupportedVersionRejected);
        run("a booking with an impossible time is rejected", Tests::testBadReservationTimeRejected);
        run("a corrupt account status is rejected", Tests::testCorruptStatusRejected);
        run("a duplicate account in a data file is rejected", Tests::testDuplicateAccountRejected);
        run("a booking without a known student is rejected", Tests::testUnknownBookingOwnerRejected);
        run("reservation rules still work", Tests::testReservationRules);
        run("a student can hold three reservations", Tests::testReservationLimit);
        run("reservation lookups ignore ID letter case", Tests::testReservationLookupsIgnoreIdCase);
        run("an administrator can list the reservations of a student",
                Tests::testFindReservationsForStudent);
        run("a reservation can be cancelled straight from the list",
                Tests::testCancelFromReservationList);
        run("a refused reservation says why", Tests::testReservationBlocker);
        run("the first free seat can be suggested", Tests::testFirstAvailableSeat);
        run("lab input is still validated", Tests::testLabValidation);
        run("administrators can rename and remove labs", Tests::testLabManagement);
        run("seats can be added to an existing lab", Tests::testAddSeatsToLab);
        run("the last seats of a lab can be removed", Tests::testRemoveSeatsFromLab);
        run("the seat map shows every seat and its owner", Tests::testSeatMap);
        run("the usage report shows occupancy and account totals", Tests::testUsageReport);
        run("the usage report can be saved as text", Tests::testUsageReportText);

        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testRegisterAndLogin() throws Exception {
        AccountService accounts = new AccountService();
        Admin admin = accounts.createAdmin("admin1", "Lab Admin", password("admin123"));
        Student student = accounts.registerStudent("stu1", "Student One", password("pass123"));

        check(accounts.hasAdmin(), "an administrator exists");
        check(accounts.getUsers().size() == 2, "two accounts are stored");
        check(accounts.authenticate("stu1", password("pass123")) == student,
                "the student can log in");
        check(accounts.authenticate("admin1", password("admin123")) == admin,
                "the administrator can log in");
        check(accounts.authenticate("stu1", password("wrong12")) == null,
                "a wrong password is rejected");
        check(accounts.authenticate("nobody", password("pass123")) == null,
                "an unknown ID is rejected");
    }

    private static void testRegistrationValidation() {
        AccountService accounts = new AccountService();

        expectInvalid(() -> accounts.registerStudent("", "Student One", password("pass123")),
                "a blank ID");
        expectInvalid(() -> accounts.registerStudent("stu1", "   ", password("pass123")),
                "a blank name");
        expectInvalid(() -> accounts.registerStudent("stu1", "Student One", password("abc")),
                "a short password");
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        expectInvalid(() -> accounts.registerStudent("STU1", "Another", password("pass123")),
                "a duplicate ID that differs only in case");
        check(accounts.getUsers().size() == 1, "only one account is stored");
    }

    private static void testDeactivateBlocksLoginAndCancelsReservations() {
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        reservations.addLab("Main Lab", 10);
        check(reservations.reserveSeat("L1", 3, "stu1"), "the seat is reserved");

        check(accounts.deactivateStudent("stu1"), "the first deactivation changes the account");
        check(!accounts.deactivateStudent("stu1"), "a second deactivation changes nothing");

        LoginResult blocked = accounts.login("stu1", password("pass123"));
        check(blocked.getStatus() == LoginResult.Status.INACTIVE_ACCOUNT,
                "the account reports that it is inactive");
        check(accounts.authenticate("stu1", password("pass123")) == null,
                "the original authenticate method also refuses the account");
        check(accounts.login("stu1", password("wrong12")).getStatus()
                == LoginResult.Status.WRONG_PASSWORD,
                "a wrong password is reported before the account status");

        check(reservations.cancelAllForStudent("stu1") == 1, "the reservation is cancelled");
        check(reservations.cancelAllForStudent("stu1") == 0, "a second call cancels nothing");
        check(reservations.getReservedSeatCount("L1") == 0, "the seat is free again");
        check(reservations.reserveSeat("L1", 3, "stu2"), "another student can take the seat");
    }

    private static void testCancelAllIgnoresIdCase() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 4, "stu1");

        check(reservations.cancelAllForStudent("STU1") == 1,
                "the reservation is cancelled when the ID letter case differs");
        check(reservations.getReservedSeatCount("L1") == 0, "the seat is free again");
        check(reservations.cancelAllForStudent("stu1") == 0, "a second call cancels nothing");
    }

    private static void testReactivateRestoresLogin() {
        AccountService accounts = new AccountService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));

        check(accounts.deactivateStudent("stu1"), "the student is deactivated");
        check(accounts.activateStudent("stu1"), "the student is activated again");
        check(!accounts.activateStudent("stu1"), "a second activation changes nothing");
        check(accounts.authenticate("stu1", password("pass123")) != null,
                "the student can log in again");
    }

    private static void testAccountManagementRejectsUnknownAndAdmin() {
        AccountService accounts = new AccountService();
        accounts.createAdmin("admin1", "Lab Admin", password("admin123"));
        accounts.registerStudent("stu1", "Student One", password("pass123"));

        expectInvalid(() -> accounts.deactivateStudent("nobody"), "an unknown ID");
        expectInvalid(() -> accounts.deactivateStudent("admin1"), "the administrator account");
        expectInvalid(() -> accounts.activateStudent("nobody"), "an unknown ID");
        expectInvalid(() -> accounts.activateStudent("admin1"), "the administrator account");
        expectInvalid(() -> accounts.resetPassword("nobody", password("newpass123")),
                "an unknown ID");
        expectInvalid(() -> accounts.resetPassword("admin1", password("newpass123")),
                "the administrator account");
        expectInvalid(() -> accounts.changePassword("nobody", password("pass123"),
                password("newpass123")), "an unknown ID");
        check(accounts.authenticate("admin1", password("admin123")) != null,
                "the administrator account still works");
    }

    private static void testResetPassword() {
        AccountService accounts = new AccountService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));

        accounts.resetPassword("stu1", password("newpass123"));
        check(accounts.authenticate("stu1", password("pass123")) == null,
                "the old password stops working");
        check(accounts.authenticate("stu1", password("newpass123")) != null,
                "the new password works");

        expectInvalid(() -> accounts.resetPassword("stu1", password("abc")),
                "a short password");
        check(accounts.authenticate("stu1", password("newpass123")) != null,
                "a rejected reset keeps the password");
    }

    private static void testChangePassword() {
        AccountService accounts = new AccountService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));

        expectInvalid(() -> accounts.changePassword("stu1", password("wrong12"),
                password("next123")), "a wrong current password");
        expectInvalid(() -> accounts.changePassword("stu1", password("pass123"),
                password("abc")), "a short new password");
        expectInvalid(() -> accounts.changePassword("stu1", password("pass123"),
                password("pass123")), "a new password equal to the current one");
        check(accounts.authenticate("stu1", password("pass123")) != null,
                "rejected changes keep the old password");

        accounts.changePassword("stu1", password("pass123"), password("next123"));
        check(accounts.authenticate("stu1", password("pass123")) == null,
                "the old password stops working");
        check(accounts.authenticate("stu1", password("next123")) != null,
                "the new password works");
    }

    private static void testAdministratorChangesOwnPassword() {
        AccountService accounts = new AccountService();
        accounts.createAdmin("admin1", "Lab Admin", password("admin123"));

        accounts.changePassword("admin1", password("admin123"), password("admin456"));
        check(accounts.authenticate("admin1", password("admin123")) == null,
                "the old password stops working");
        check(accounts.authenticate("admin1", password("admin456")) != null,
                "the new password works");
        check(accounts.hasAdmin(), "the administrator account still exists");
    }

    private static void testSaveAndLoadKeepsStatus() throws Exception {
        Path file = newDataFile();
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.createAdmin("admin1", "Lab Admin", password("admin123"));
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        accounts.registerStudent("stu2", "Student Two", password("pass456"));
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 2, "stu1");
        accounts.deactivateStudent("stu2");
        new DataStore(file).save(accounts, reservations);

        List<String> saved = Files.readAllLines(file, StandardCharsets.UTF_8);
        check("VERSION\t4".equals(saved.get(0)), "the file uses data version 4");
        check(saved.stream().anyMatch(line -> line.endsWith("\tINACTIVE")),
                "the inactive status is written to the file");

        AccountService loadedAccounts = new AccountService();
        ReservationService loadedReservations = new ReservationService();
        new DataStore(file).load(loadedAccounts, loadedReservations);
        check(loadedAccounts.getUsers().size() == 3, "all accounts are loaded");
        check(!loadedAccounts.findById("stu2").isActive(), "the inactive account stays inactive");
        check(loadedAccounts.findById("stu1").isActive(), "the active account stays active");
        check(loadedReservations.getReservedSeatCount("L1") == 1, "the reservation is loaded");
        check(loadedReservations.findLab("L1").getSeats().get(1).getReservedAt() != null,
                "the reservation time is loaded");
        check(loadedAccounts.authenticate("stu1", password("pass123")) != null,
                "the password survives the save");
        check(loadedAccounts.login("stu2", password("pass456")).getStatus()
                == LoginResult.Status.INACTIVE_ACCOUNT, "the inactive account cannot log in");
    }

    private static void testReservationTimeIsRecorded() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);

        reservations.reserveSeat("L1", 3, "stu1");
        String recorded = reservations.findLab("L1").getSeats().get(2).getReservedAt();
        check(recorded != null && !recorded.isEmpty(), "reserving records a time");
        check(LocalDateTime.parse(recorded) != null, "the time is a valid date and time");

        check(reservations.changeReservation("L1", 3, "L1", 4, "stu1"),
                "the reservation moves");
        check(reservations.findLab("L1").getSeats().get(2).getReservedAt() == null,
                "the freed seat forgets its time");
        check(reservations.findLab("L1").getSeats().get(3).getReservedAt() != null,
                "the new seat has a fresh time");

        reservations.cancelReservation("L1", 4, "stu1");
        check(reservations.findLab("L1").getSeats().get(3).getReservedAt() == null,
                "cancelling clears the time");
    }

    private static void testSaveAndLoadKeepsReservationTime() throws Exception {
        Path file = newDataFile();
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 2, "stu1");
        String savedTime = reservations.findLab("L1").getSeats().get(1).getReservedAt();
        new DataStore(file).save(accounts, reservations);

        ReservationService reloaded = new ReservationService();
        new DataStore(file).load(new AccountService(), reloaded);
        check(savedTime.equals(reloaded.findLab("L1").getSeats().get(1).getReservedAt()),
                "the reservation time survives the save");
    }

    private static void testVersionThreeFileLoads() throws Exception {
        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "VERSION\t3",
                "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                        + studentHash + "\tACTIVE",
                "LAB\tL1\t" + encode("Main Lab") + "\t10",
                "BOOKING\tL1\t2\t" + encode("stu1")), StandardCharsets.UTF_8);

        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        new DataStore(file).load(accounts, reservations);

        check(reservations.getReservedSeatCount("L1") == 1, "the version 3 booking is loaded");
        check(reservations.findLab("L1").getSeats().get(1).getReservedAt() == null,
                "a version 3 booking has no recorded time");
    }

    private static void testBadReservationTimeRejected() throws Exception {
        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "VERSION\t4",
                "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                        + studentHash + "\tACTIVE",
                "LAB\tL1\t" + encode("Main Lab") + "\t10",
                "BOOKING\tL1\t2\t" + encode("stu1") + "\tyesterday"), StandardCharsets.UTF_8);
        expectInvalidData(file, "a booking with a made-up time");
    }

    private static void testSaveCreatesBackup() throws Exception {
        Path file = newDataFile();
        Path backup = file.resolveSibling(file.getFileName() + ".bak");
        backup.toFile().deleteOnExit();
        AccountService accounts = new AccountService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);

        new DataStore(file).save(accounts, reservations);
        check(!Files.exists(backup), "the first save has nothing to back up yet");

        reservations.addLab("Second Lab", 5);
        new DataStore(file).save(accounts, reservations);
        check(Files.exists(backup), "a later save leaves a backup behind");
        List<String> backupLines = Files.readAllLines(backup, StandardCharsets.UTF_8);
        check(backupLines.stream().noneMatch(line -> line.startsWith("LAB\tL2")),
                "the backup keeps the content before the latest change");
        check(backupLines.get(0).startsWith("VERSION\t"), "the backup is a full data file");

        AccountService reloadedAccounts = new AccountService();
        ReservationService reloadedReservations = new ReservationService();
        new DataStore(backup).load(reloadedAccounts, reloadedReservations);
        check(reloadedReservations.getLabs().size() == 1,
                "the backup can be loaded on its own");
    }

    private static void testVersionTwoFileLoads() throws Exception {
        Path file = newDataFile();
        String adminHash = PasswordHasher.hash(password("admin123"));
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "VERSION\t2",
                "USER\tADMIN\t" + encode("admin1") + "\t" + encode("Lab Admin") + "\t" + adminHash,
                "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                        + studentHash,
                "LAB\tL1\t" + encode("Main Lab") + "\t10",
                "BOOKING\tL1\t2\t" + encode("stu1")), StandardCharsets.UTF_8);

        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        new DataStore(file).load(accounts, reservations);

        check(accounts.getUsers().size() == 2, "both accounts are loaded");
        check(accounts.findById("stu1").isActive(), "a version 2 account is active");
        check(reservations.findLab("L1").getSeatCount() == 10, "the lab is loaded");
        check(reservations.getReservedSeatCount("L1") == 1, "the booking is loaded");
        check(accounts.authenticate("stu1", password("pass123")) != null,
                "the version 2 password still works");
    }

    private static void testLegacyFileLoads() throws Exception {
        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                        + studentHash,
                "SEAT\t2\t" + encode("stu1")), StandardCharsets.UTF_8);

        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        new DataStore(file).load(accounts, reservations);

        check(reservations.getLabs().size() == 1, "the legacy lab is created");
        check("Main Lab".equals(reservations.findLab("L1").getName()),
                "the legacy lab is named Main Lab");
        check(reservations.findLab("L1").getSeatCount() == 10,
                "the legacy lab has ten seats");
        check(reservations.getReservedSeatCount("L1") == 1, "the legacy booking is loaded");
        check(accounts.authenticate("stu1", password("pass123")) != null,
                "the legacy password still works");
    }

    private static void testUnsupportedVersionRejected() throws Exception {
        Path file = newDataFile();
        Files.writeString(file, "VERSION\t5\n", StandardCharsets.UTF_8);
        expectInvalidData(file, "an unsupported data file version");
    }

    private static void testCorruptStatusRejected() throws Exception {
        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "VERSION\t3",
                "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                        + studentHash + "\tMAYBE"), StandardCharsets.UTF_8);
        expectInvalidData(file, "an unknown account status");
    }

    private static void testDuplicateAccountRejected() throws Exception {
        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        String record = "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                + studentHash + "\tACTIVE";
        Files.write(file, List.of("VERSION\t3", record, record), StandardCharsets.UTF_8);
        expectInvalidData(file, "a duplicate account");
    }

    private static void testUnknownBookingOwnerRejected() throws Exception {
        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "VERSION\t3",
                "USER\tSTUDENT\t" + encode("stu1") + "\t" + encode("Student One") + "\t"
                        + studentHash + "\tACTIVE",
                "LAB\tL1\t" + encode("Main Lab") + "\t10",
                "BOOKING\tL1\t2\t" + encode("ghost")), StandardCharsets.UTF_8);
        expectInvalidData(file, "a booking without a known student");
    }

    private static void testReservationRules() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 5);

        check(reservations.getLabs().size() == 2, "two labs exist");
        check(reservations.findLab("L2").getSeatCount() == 5, "the second lab has five seats");
        check(reservations.reserveSeat("L1", 1, "stu1"), "a free seat can be reserved");
        check(reservations.reserveSeat("L2", 5, "stu1"),
                "a student can reserve in another lab too");
        check(!reservations.reserveSeat("L1", 1, "stu2"), "a reserved seat is not free");
        check(reservations.changeReservation("L1", 1, "L2", 4, "stu1"),
                "a reservation can move to another lab");
        check(reservations.getReservedSeatCount("L1") == 0, "the old seat is free");
        check(reservations.getReservedSeatCount("L2") == 2, "the new seat is reserved");
        check(!reservations.cancelReservation("L2", 5, "stu2"),
                "another student cannot cancel the reservation");
        check(reservations.cancelReservation("L2", 5, "stu1"), "the owner can cancel it");
        check(reservations.getReservationCount("stu1") == 1, "one reservation is left");
        check(reservations.cancelAllForStudent("stu1") == 1, "the last reservation is cancelled");
        check(reservations.getReservationCount("stu1") == 0, "the student has no reservation");
        check(reservations.cancelAllForStudent("stu1") == 0, "there is nothing left to cancel");
    }

    private static void testReservationLimit() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 5);

        check(reservations.reserveSeat("L1", 1, "stu1"), "the first reservation is accepted");
        check(reservations.reserveSeat("L1", 2, "stu1"), "the second reservation is accepted");
        check(reservations.reserveSeat("L2", 5, "stu1"), "the third reservation is accepted");
        check(!reservations.reserveSeat("L1", 3, "stu1"), "a fourth reservation is refused");
        check(reservations.getReservationCount("stu1") == 3, "only three reservations are kept");
        check(reservations.reserveSeat("L1", 3, "stu2"), "another student can still reserve");
        check(reservations.cancelReservation("L2", 5, "stu1"), "cancelling frees a slot");
        check(reservations.reserveSeat("L1", 4, "stu1"), "the student can reserve again");

        ReservationService loading = new ReservationService();
        loading.addLab("Main Lab", 10);
        loading.reserveSeat("L1", 4, "stu1");
        loading.reserveSeat("L1", 5, "stu1");
        loading.reserveSeat("L1", 6, "stu1");
        expectInvalid(() -> loading.loadReservation("L1", 7, "stu1"),
                "a data file with a fourth booking");
    }

    private static void testUsageReport() throws Exception {
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.createAdmin("admin1", "Lab Admin", password("admin123"));
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        accounts.registerStudent("stu2", "Student Two", password("pass456"));
        accounts.registerStudent("stu3", "Student Three", password("pass789"));
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 4);
        reservations.reserveSeat("L1", 1, "stu1");
        reservations.reserveSeat("L2", 2, "stu3");
        accounts.deactivateStudent("stu2");

        String output = captureOutput(() -> App.printUsageReport(accounts, reservations));
        check(output.contains("Main Lab (L1): 1 of 10 seats reserved (10% occupied), 9 available."),
                "each lab shows its occupancy");
        check(output.contains("Second Lab (L2): 1 of 4 seats reserved (25% occupied), 3 available."),
                "occupancy is relative to the lab size");
        check(output.contains("Labs: 2"), "the report counts the labs");
        check(output.contains("Total seats: 14"), "the report totals the seats");
        check(output.contains("Reserved seats: 2 (14% occupied)"),
                "overall occupancy uses integer percentages");
        check(output.contains("Available seats: 12"), "the report totals the free seats");
        check(output.contains("Busiest lab: Main Lab (L1)."),
                "the lab with the most reservations is named");
        check(output.contains("Student accounts: 2 active, 1 inactive"),
                "the report counts active and inactive students");
        check(output.contains("Student One (stu1): 1"), "per-student reservations are listed");
        check(output.contains("Student Three (stu3): 1"),
                "reservations in other labs are counted");
        check(output.contains("Student Two (stu2) [inactive]: 0"),
                "inactive students keep their line in the report");

        ReservationService emptyReservations = new ReservationService();
        emptyReservations.addLab("Empty Lab", 8);
        String empty = captureOutput(() -> App.printUsageReport(accounts, emptyReservations));
        check(empty.contains("Empty Lab (L1): 0 of 8 seats reserved (0% occupied), 8 available."),
                "an empty lab shows zero occupancy");
        check(empty.contains("No seats are reserved yet."), "an empty report has no busiest lab");
    }

    private static void testUsageReportText() throws Exception {
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 1, "stu1");

        String text = App.usageReportText(accounts, reservations);
        check(text.contains("Main Lab (L1): 1 of 10 seats reserved (10% occupied), 9 available."),
                "the report text keeps the lab lines");
        check(text.contains("Student accounts: 1 active, 0 inactive"),
                "the report text keeps the account totals");
        check(text.contains("Student One (stu1): 1"), "the report text lists the students");
        check(text.endsWith("\n"), "the report text ends with a line break");

        Path file = newDataFile();
        Files.writeString(file, text, StandardCharsets.UTF_8);
        check(Files.readString(file, StandardCharsets.UTF_8).equals(text),
                "the report text can be written to and read from a file");

        String printed = captureOutput(() -> App.printUsageReport(accounts, reservations));
        check(printed.equals(text), "the printed report matches the report text");
    }

    private static void testSeatMap() throws Exception {
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        reservations.addLab("Small Lab", 3);
        reservations.reserveSeat("L1", 2, "stu1");

        String output = captureOutput(() -> App.printSeatMap(reservations.findLab("L1"), accounts));
        check(output.contains("Seat map for L1 - Small Lab"), "the map names the lab");
        check(output.contains("  1 [ ]"), "seat 1 is shown as available");
        check(output.contains("  2 [X]"), "seat 2 is shown as reserved");
        check(output.contains("  3 [ ]"), "seat 3 is shown as available");
        check(output.contains("[ ] available   [X] reserved"), "the map explains its symbols");
        check(output.contains("Seat 2 is reserved by Student One (stu1)."),
                "the owner of a reserved seat is listed");
        check(output.contains("1 of 3 seats are reserved."), "the map summarises the lab");

        reservations.addLab("Big Lab", 25);
        String big = captureOutput(() -> App.printSeatMap(reservations.findLab("L2"), accounts));
        check(big.contains(" 10 [ ]"), "the first row ends at seat ten");
        check(big.contains(" 11 [ ]"), "the second row starts at seat eleven");
        check(big.contains(" 25 [ ]"), "the last seat is shown");
        check(big.contains("All 25 seats are available."), "an empty lab is summarised");
        check(big.lines().count() == 6, "twenty-five seats wrap onto three rows");
    }

    private static void testReservationLookupsIgnoreIdCase() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);

        check(reservations.reserveSeat("L1", 3, "STU1"), "the seat is reserved");
        check(reservations.getReservationCount("stu1") == 1,
                "the count matches another letter case");
        reservations.reserveSeat("L1", 4, "STU1");
        reservations.reserveSeat("L1", 5, "STU1");
        expectInvalid(() -> reservations.loadReservation("L1", 6, "stu1"),
                "a fourth booking in another letter case");
        check(reservations.changeReservation("L1", 3, "L1", 6, "stu1"),
                "the reservation can be changed with another letter case");
        check(reservations.cancelReservation("L1", 6, "stu1"),
                "the reservation can be cancelled with another letter case");
        check(reservations.getReservedSeatCount("L1") == 2, "the other reservations stay");
    }

    private static void testReservationBlocker() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);

        check(reservations.reservationBlocker("L9", 1, "stu1").contains("not found"),
                "an unknown lab is explained");
        check(reservations.reservationBlocker("L1", 11, "stu1").contains("1 to 10"),
                "an out-of-range seat is explained");
        check(reservations.reservationBlocker("L1", 0, "stu1").contains("1 to 10"),
                "seat zero is explained");
        check(reservations.reservationBlocker("L1", 2, "  ") != null,
                "a blank student ID is explained");

        reservations.reserveSeat("L1", 1, "stu1");
        reservations.reserveSeat("L1", 2, "stu1");
        reservations.reserveSeat("L1", 3, "stu1");
        check(reservations.reservationBlocker("L1", 4, "stu1").contains("maximum of 3"),
                "the reservation limit is explained");
        check(reservations.reservationBlocker("L1", 1, "stu2").contains("already reserved"),
                "a taken seat is explained");
        check(reservations.reservationBlocker("L1", 4, "stu2") == null,
                "a possible reservation has no reason");
    }

    private static void testFirstAvailableSeat() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);

        check(reservations.findFirstAvailableSeat("L1") == 1, "the first seat is suggested first");
        reservations.reserveSeat("L1", 1, "stu1");
        reservations.reserveSeat("L1", 2, "stu2");
        check(reservations.findFirstAvailableSeat("L1") == 3, "reserved seats are skipped");
        check(reservations.findFirstAvailableSeat("L9") == 0, "an unknown lab has no suggestion");
        for (int number = 3; number <= 10; number++) {
            reservations.loadReservation("L1", number, "stu" + number);
        }
        check(reservations.findFirstAvailableSeat("L1") == 0, "a full lab has no suggestion");
    }

    private static String captureOutput(Runnable action) {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            action.run();
        } finally {
            System.setOut(originalOut);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    private static void testLabManagement() throws Exception {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 5);

        Lab renamed = reservations.renameLab("L1", "Physics Lab");
        check("Physics Lab".equals(renamed.getName()), "the lab reports the new name");
        check("Physics Lab".equals(reservations.findLab("L1").getName()),
                "the new name is stored");

        expectInvalid(() -> reservations.renameLab("L9", "Nowhere"), "renaming an unknown lab");
        expectInvalid(() -> reservations.renameLab("L1", "   "), "a blank lab name");
        expectInvalid(() -> reservations.renameLab("L1", "second lab"),
                "a duplicate lab name");

        reservations.reserveSeat("L2", 3, "stu1");
        reservations.renameLab("L2", "Chemistry Lab");
        check(reservations.getReservedSeatCount("L2") == 1, "renaming keeps reservations");

        check(!reservations.removeLab("L2"), "a lab with reservations is not removed");
        check(reservations.findLab("L2") != null, "the lab still exists after a refused removal");

        reservations.cancelReservation("L2", 3, "stu1");
        check(reservations.removeLab("L2"), "an empty lab is removed");
        check(reservations.findLab("L2") == null, "the removed lab is gone");
        check(reservations.getLabs().size() == 1, "one lab remains");
        expectInvalid(() -> reservations.removeLab("L1"), "removing the last remaining lab");

        Path file = newDataFile();
        new DataStore(file).save(new AccountService(), reservations);
        ReservationService reloaded = new ReservationService();
        new DataStore(file).load(new AccountService(), reloaded);
        check("Physics Lab".equals(reloaded.findLab("L1").getName()),
                "the renamed lab is saved");
        check(reloaded.findLab("L2") == null, "the removed lab stays removed");
    }

    private static void testAddSeatsToLab() throws Exception {
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 2, "stu1");

        Lab lab = reservations.addSeats("L1", 5);
        check(lab.getSeatCount() == 15, "the lab reports fifteen seats");
        check(lab.getSeats().get(14).getNumber() == 15, "the new seats continue the numbering");
        check(!lab.getSeats().get(14).isReserved(), "the new seats are free");
        check(lab.getSeats().get(1).isReserved(), "existing reservations survive");
        check(reservations.getReservedSeatCount("L1") == 1, "the reserved seat is still counted");

        expectInvalid(() -> reservations.addSeats("L1", 0), "adding zero seats");
        expectInvalid(() -> reservations.addSeats("L1", 86), "growing the lab past 100 seats");
        expectInvalid(() -> reservations.addSeats("L9", 5), "an unknown lab");

        Path file = newDataFile();
        new DataStore(file).save(accounts, reservations);
        ReservationService reloaded = new ReservationService();
        new DataStore(file).load(new AccountService(), reloaded);
        check(reloaded.findLab("L1").getSeatCount() == 15, "the larger lab is saved");
        check(reloaded.getReservedSeatCount("L1") == 1, "the booking still points at seat 2");
    }

    private static void testRemoveSeatsFromLab() throws Exception {
        AccountService accounts = new AccountService();
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        reservations.addLab("Main Lab", 10);
        reservations.reserveSeat("L1", 9, "stu1");

        check(!reservations.removeSeats("L1", 2), "reserved tail seats block the removal");
        check(reservations.findLab("L1").getSeatCount() == 10, "the lab keeps its seats");

        reservations.cancelReservation("L1", 9, "stu1");
        check(reservations.removeSeats("L1", 5), "free tail seats are removed");
        check(reservations.findLab("L1").getSeatCount() == 5, "the lab reports five seats");
        check(reservations.findLab("L1").findSeat(5) != null, "seat 5 still exists");
        check(reservations.findLab("L1").findSeat(6) == null, "seat 6 is gone");

        expectInvalid(() -> reservations.removeSeats("L1", 0), "removing zero seats");
        expectInvalid(() -> reservations.removeSeats("L1", 5), "removing every seat");
        expectInvalid(() -> reservations.removeSeats("L9", 1), "an unknown lab");

        Path file = newDataFile();
        new DataStore(file).save(accounts, reservations);
        ReservationService reloaded = new ReservationService();
        new DataStore(file).load(new AccountService(), reloaded);
        check(reloaded.findLab("L1").getSeatCount() == 5, "the smaller lab is saved");
    }

    private static void testLabValidation() {
        ReservationService reservations = new ReservationService();

        expectInvalid(() -> reservations.addLab("", 5), "a blank lab name");
        expectInvalid(() -> reservations.addLab("Main Lab", 0), "zero seats");
        expectInvalid(() -> reservations.addLab("Main Lab", 101), "too many seats");
        reservations.addLab("Main Lab", 100);
        expectInvalid(() -> reservations.addLab("main lab", 5),
                "a duplicate lab name that differs only in case");
        check(reservations.getLabs().size() == 1, "only one lab is stored");
    }

    private static void testSearchStudents() {
        AccountService accounts = new AccountService();
        accounts.createAdmin("admin1", "Lab Admin", password("admin123"));
        accounts.registerStudent("stu1", "Abdi Bekele", password("pass123"));
        accounts.registerStudent("stu2", "Sara Tesfaye", password("pass456"));
        accounts.deactivateStudent("stu2");

        check(accounts.searchStudents("stu").size() == 2, "the ID prefix finds both students");
        check(accounts.searchStudents("sara").size() == 1, "a name fragment finds one student");
        check(accounts.searchStudents("SARA TESFAYE").size() == 1,
                "the search ignores letter case");
        check(accounts.searchStudents("admin").isEmpty(), "administrators are not searched");
        check(accounts.searchStudents("   ").isEmpty(), "a blank query finds nobody");
        check(accounts.searchStudents("nobody").isEmpty(), "an unknown query finds nobody");
    }

    private static void testFindReservationsForStudent() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 5);
        reservations.reserveSeat("L1", 3, "stu1");
        reservations.reserveSeat("L2", 1, "stu1");
        reservations.reserveSeat("L1", 7, "stu2");

        List<ReservationService.ReservationView> own = reservations.findReservationsFor("STU1");
        check(own.size() == 2, "both reservations of the student are found");
        check(own.get(0).labId().equals("L1") && own.get(0).seatNumber() == 3,
                "the lab and seat are reported");
        check(own.get(0).describe().contains("Main Lab (L1), seat 3"),
                "the description names the lab and seat");
        check(own.get(1).describe().contains("Second Lab (L2), seat 1"),
                "reservations in other labs are described");
        check(own.get(0).describe().contains("reserved "),
                "the reservation time is part of the description");
        check(reservations.findReservationsFor("stu9").isEmpty(),
                "an unknown student has no reservations");
        check(reservations.findReservationsFor(null).isEmpty(),
                "a null ID has no reservations");
    }

    private static void testCancelFromReservationList() {
        ReservationService reservations = new ReservationService();
        reservations.addLab("Main Lab", 10);
        reservations.addLab("Second Lab", 5);
        reservations.reserveSeat("L1", 3, "stu1");
        reservations.reserveSeat("L2", 1, "stu1");

        List<ReservationService.ReservationView> listed =
                reservations.findReservationsFor("stu1");
        ReservationService.ReservationView chosen = listed.get(1);
        check(reservations.cancelReservation(chosen.labId(), chosen.seatNumber(), "stu1"),
                "the chosen entry can be cancelled by lab and seat");
        check(reservations.getReservationCount("stu1") == 1, "the other reservation stays");
        check(reservations.findReservationsFor("stu1").size() == 1,
                "the list shrinks to the remaining reservation");
        check(!reservations.cancelReservation("L2", 1, "stu1"),
                "the cancelled entry cannot be cancelled twice");
    }

    private static void testPasswordNeedsLettersAndDigits() {
        AccountService accounts = new AccountService();

        expectInvalid(() -> accounts.registerStudent("stu1", "Student One", password("abcdef")),
                "a password without digits");
        expectInvalid(() -> accounts.registerStudent("stu1", "Student One", password("123456")),
                "a password without letters");
        accounts.registerStudent("stu1", "Student One", password("pass123"));

        expectInvalid(() -> accounts.resetPassword("stu1", password("98765432")),
                "a reset password without letters");
        expectInvalid(() -> accounts.changePassword("stu1", password("pass123"),
                password("newpass")), "a new password without digits");

        accounts.changePassword("stu1", password("pass123"), password("next123"));
        check(accounts.authenticate("stu1", password("next123")) != null,
                "a password with letters and digits is accepted");
    }

    private static void testLengthCaps() throws Exception {
        AccountService accounts = new AccountService();

        expectInvalid(() -> accounts.registerStudent("S".repeat(33), "Student One",
                password("pass123")), "an ID that is too long");
        expectInvalid(() -> accounts.registerStudent("stu1", "N".repeat(61),
                password("pass123")), "a name that is too long");
        accounts.registerStudent("stu1", "Student One", password("pass123"));
        check(accounts.findById("stu1") != null, "normal-length accounts still work");

        ReservationService reservations = new ReservationService();
        expectInvalid(() -> reservations.addLab("L".repeat(61), 5),
                "a lab name that is too long");
        reservations.addLab("A".repeat(60), 5);
        check(reservations.getLabs().size() == 1, "a sixty-character lab name is accepted");

        Path file = newDataFile();
        String studentHash = PasswordHasher.hash(password("pass123"));
        Files.write(file, List.of(
                "VERSION\t4",
                "USER\tSTUDENT\t" + encode("S".repeat(33)) + "\t" + encode("Student One")
                        + "\t" + studentHash + "\tACTIVE",
                "LAB\tL1\t" + encode("Main Lab") + "\t10"), StandardCharsets.UTF_8);
        expectInvalidData(file, "an account ID that is too long");
    }

    private static void run(String name, TestCase test) {
        try {
            test.run();
            passed++;
            System.out.println("PASS " + name);
        } catch (Throwable failure) {
            failed++;
            System.out.println("FAIL " + name + ": " + failure);
        }
    }

    private interface TestCase {
        void run() throws Exception;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void expectInvalid(Runnable action, String label) {
        try {
            action.run();
        } catch (IllegalArgumentException exception) {
            return;
        }
        throw new AssertionError(label + " was accepted.");
    }

    private static void expectInvalidData(Path file, String label) {
        try {
            new DataStore(file).load(new AccountService(), new ReservationService());
        } catch (IOException exception) {
            return;
        }
        throw new AssertionError(label + " was accepted.");
    }

    private static Path newDataFile() throws IOException {
        Path file = Files.createTempFile("lab-seat-test", ".txt");
        file.toFile().deleteOnExit();
        return file;
    }

    private static char[] password(String value) {
        return value.toCharArray();
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
