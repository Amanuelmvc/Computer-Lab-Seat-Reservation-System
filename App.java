import java.io.IOException;
import java.nio.file.Path;
import java.util.Scanner;

public class App {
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
            char[] password = readLine("Password (at least 6 characters): ").toCharArray();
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
        char[] password = readLine("Password (at least 6 characters): ").toCharArray();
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
        User user = accounts.authenticate(id, password);
        if (user == null) {
            System.out.println("ID or password is not correct.");
            return;
        }

        System.out.println("Welcome, " + user.getName() + ".");
        if (user instanceof Admin) {
            adminMenu();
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
            System.out.println("6. Log out");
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
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 6.");
            }
        }
    }

    private void adminMenu() throws IOException {
        boolean loggedIn = true;
        while (loggedIn) {
            System.out.println("\nAdministrator menu");
            System.out.println("1. View labs");
            System.out.println("2. View seats in a lab");
            System.out.println("3. Add a lab");
            System.out.println("4. Register a student");
            System.out.println("5. List accounts");
            System.out.println("6. Cancel any seat reservation");
            System.out.println("7. View usage report");
            System.out.println("8. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showLabs();
                    break;
                case "2":
                    showSeats();
                    break;
                case "3":
                    addLab();
                    break;
                case "4":
                    registerStudent();
                    break;
                case "5":
                    listAccounts();
                    break;
                case "6":
                    cancelAnyReservation();
                    break;
                case "7":
                    showUsageReport();
                    break;
                case "8":
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose a number from 1 to 8.");
            }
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
        for (Seat seat : lab.getSeats()) {
            if (!seat.isReserved()) {
                System.out.println("Seat " + seat.getNumber() + ": Available");
            } else {
                User owner = accounts.findById(seat.getStudentId());
                System.out.println("Seat " + seat.getNumber() + ": Reserved by "
                        + owner.getName() + " (" + owner.getId() + ")");
            }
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

    private void reserveSeat(Student student) throws IOException {
        Lab lab = chooseLab();
        if (lab == null) {
            return;
        }
        int seatNumber = readSeatNumber(lab, "Seat number");
        if (reservations.reserveSeat(lab.getId(), seatNumber, student.getId())) {
            saveData();
            System.out.println("Seat reserved.");
        } else {
            System.out.println("That seat is unavailable, or you already have a reservation.");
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
            System.out.println(user.getRole() + ": " + user.getId() + " - " + user.getName());
        }
    }

    private void showUsageReport() {
        int totalSeats = 0;
        int reservedSeats = 0;
        for (Lab lab : reservations.getLabs()) {
            int reserved = reservations.getReservedSeatCount(lab.getId());
            totalSeats += lab.getSeatCount();
            reservedSeats += reserved;
            System.out.println(lab.getName() + " (" + lab.getId() + "): "
                    + reserved + " reserved, " + (lab.getSeatCount() - reserved)
                    + " available of " + lab.getSeatCount());
        }
        System.out.println("Total seats: " + totalSeats);
        System.out.println("Reserved seats: " + reservedSeats);
        System.out.println("Available seats: " + (totalSeats - reservedSeats));
        System.out.println("Student reservations:");
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                System.out.println(user.getName() + " (" + user.getId() + "): "
                        + reservations.getReservationCount(user.getId()));
            }
        }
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
        return scanner.nextLine().trim();
    }

    private void saveData() throws IOException {
        dataStore.save(accounts, reservations);
    }
}
