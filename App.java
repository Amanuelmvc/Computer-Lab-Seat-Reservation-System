import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class App {
    private static final int SEATS_PER_ROW = 10;

    private final Scanner scanner;
    private final AccountService accounts = new AccountService();
    private final ReservationService reservations = new ReservationService();
    private final DataStore dataStore;

    private App(Scanner scanner, Path dataFile) throws IOException {
        this.scanner = scanner;
        dataStore = new DataStore(dataFile);
        dataStore.load(accounts, reservations);
        if (reservations.getLabs().isEmpty()) {
            reservations.addLab("Main Lab", 10);
            if (accounts.hasAdmin()) {
                saveData();
            }
        }
    }

    public static void main(String[] args) {
        Path dataFile = args.length == 0
                ? Path.of("data", "computer-lab-data.txt")
                : Path.of(args[0]);
        try (Scanner scanner = new Scanner(System.in)) {
            new App(scanner, dataFile).run();
        } catch (IOException exception) {
            System.err.println("Could not read or save project data: " + exception.getMessage());
            System.exit(1);
        }
    }

    private void run() throws IOException {
        createFirstAdminIfNeeded();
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
            char[] password = readLine("Password (at least 6 characters, letters and digits): ").toCharArray();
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
        char[] password = readLine("Password (at least 6 characters, letters and digits): ").toCharArray();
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
            System.out.println("3. Reserve a seat");
            System.out.println("4. Change a reservation");
            System.out.println("5. Cancel a reservation");
            System.out.println("6. My reservations");
            System.out.println("7. Change password");
            System.out.println("8. Cancel from my reservations");
            System.out.println("9. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showLabs();
                    break;
                case "2":
                    showSeats();
                    break;
                case "3":
                    reserveSeat(student);
                    break;
                case "4":
                    changeReservation(student);
                    break;
                case "5":
                    cancelOwnReservation(student);
                    break;
                case "6":
                    showMyReservations(student);
                    break;
                case "7":
                    changePassword(student);
                    break;
                case "8":
                    cancelFromMyReservations(student);
                    break;
                case "9":
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 9.");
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
            System.out.println("11. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showLabs();
                    break;
                case "2":
                    showSeats();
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
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 11.");
            }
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
            Files.writeString(target, usageReportText(accounts, reservations),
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

    private void showSeats() {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        printSeatMap(lab, accounts);
    }

    static void printSeatMap(Lab lab, AccountService accounts) {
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
                User owner = accounts.findById(seat.getStudentId());
                System.out.println("Seat " + seat.getNumber() + " is reserved by "
                        + owner.getName() + " (" + owner.getId() + ").");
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
        char[] newPassword = readLine("New password (at least 6 characters, letters and digits): ").toCharArray();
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
        char[] password = readLine("New password (at least 6 characters, letters and digits): ").toCharArray();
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

    static void printUsageReport(AccountService accounts, ReservationService reservations) {
        System.out.print(usageReportText(accounts, reservations));
    }

    static String usageReportText(AccountService accounts, ReservationService reservations) {
        StringBuilder text = new StringBuilder();
        int totalSeats = 0;
        int reservedSeats = 0;
        Lab busiestLab = null;
        for (Lab lab : reservations.getLabs()) {
            int reserved = reservations.getReservedSeatCount(lab.getId());
            totalSeats += lab.getSeatCount();
            reservedSeats += reserved;
            text.append(lab.getName()).append(" (").append(lab.getId()).append("): ")
                    .append(reserved).append(" of ").append(lab.getSeatCount())
                    .append(" seats reserved").append(percent(reserved, lab.getSeatCount()))
                    .append(", ").append(lab.getSeatCount() - reserved)
                    .append(" available.\n");
            if (busiestLab == null
                    || reserved > reservations.getReservedSeatCount(busiestLab.getId())) {
                busiestLab = lab;
            }
        }
        text.append('\n');
        text.append("Labs: ").append(reservations.getLabs().size()).append('\n');
        text.append("Total seats: ").append(totalSeats).append('\n');
        text.append("Reserved seats: ").append(reservedSeats)
                .append(percent(reservedSeats, totalSeats)).append('\n');
        text.append("Available seats: ").append(totalSeats - reservedSeats).append('\n');
        if (reservedSeats == 0) {
            text.append("No seats are reserved yet.\n");
        } else {
            text.append("Busiest lab: ").append(busiestLab.getName()).append(" (")
                    .append(busiestLab.getId()).append(").\n");
        }
        int activeStudents = 0;
        int inactiveStudents = 0;
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                if (user.isActive()) {
                    activeStudents++;
                } else {
                    inactiveStudents++;
                }
            }
        }
        text.append("Student accounts: ").append(activeStudents).append(" active, ")
                .append(inactiveStudents).append(" inactive\n");
        text.append("Student reservations:\n");
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                text.append(user.getName()).append(" (").append(user.getId()).append(")")
                        .append(user.isActive() ? "" : " [inactive]").append(": ")
                        .append(reservations.getReservationCount(user.getId())).append('\n');
            }
        }
        return text.toString();
    }

    private static String percent(int reserved, int totalSeats) {
        if (totalSeats == 0) {
            return " (0% occupied)";
        }
        return " (" + (reserved * 100 / totalSeats) + "% occupied)";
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
            System.out.println();
            System.out.println("Goodbye.");
            System.exit(0);
        }
        return scanner.nextLine().trim();
    }

    private void saveData() throws IOException {
        dataStore.save(accounts, reservations);
    }
}
