import java.io.IOException;
import java.nio.file.Path;
import java.util.Scanner;

public class App {
    private static final int SEAT_COUNT = 10;

    private final Scanner scanner;
    private final AccountService accounts = new AccountService();
    private final ReservationService reservations = new ReservationService(SEAT_COUNT);
    private final DataStore dataStore;

    private App(Scanner scanner, Path dataFile) throws IOException {
        this.scanner = scanner;
        dataStore = new DataStore(dataFile);
        dataStore.load(accounts, reservations);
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
            System.out.println("1. View seats");
            System.out.println("2. Reserve a seat");
            System.out.println("3. Change a reservation");
            System.out.println("4. Cancel a reservation");
            System.out.println("5. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showSeats();
                    break;
                case "2":
                    reserveSeat(student);
                    break;
                case "3":
                    changeReservation(student);
                    break;
                case "4":
                    cancelOwnReservation(student);
                    break;
                case "5":
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose 1, 2, 3, 4, or 5.");
            }
        }
    }

    private void adminMenu() throws IOException {
        boolean loggedIn = true;
        while (loggedIn) {
            System.out.println("\nAdministrator menu");
            System.out.println("1. View seats");
            System.out.println("2. Register a student");
            System.out.println("3. List accounts");
            System.out.println("4. Cancel any seat reservation");
            System.out.println("5. View usage report");
            System.out.println("6. Log out");
            String choice = readLine("Choose an option: ");
            switch (choice) {
                case "1":
                    showSeats();
                    break;
                case "2":
                    registerStudent();
                    break;
                case "3":
                    listAccounts();
                    break;
                case "4":
                    cancelAnyReservation();
                    break;
                case "5":
                    showUsageReport();
                    break;
                case "6":
                    loggedIn = false;
                    break;
                default:
                    System.out.println("Please choose 1, 2, 3, 4, 5, or 6.");
            }
        }
    }

    private void showSeats() {
        for (Seat seat : reservations.getSeats()) {
            if (!seat.isReserved()) {
                System.out.println("Seat " + seat.getNumber() + ": Available");
            } else {
                User owner = accounts.findById(seat.getStudentId());
                System.out.println("Seat " + seat.getNumber() + ": Reserved by "
                        + owner.getName() + " (" + owner.getId() + ")");
            }
        }
    }

    private void reserveSeat(Student student) throws IOException {
        int seatNumber = readSeatNumber();
        if (reservations.reserveSeat(seatNumber, student.getId())) {
            saveData();
            System.out.println("Seat reserved.");
        } else {
            System.out.println("That seat is unavailable.");
        }
    }

    private void changeReservation(Student student) throws IOException {
        int currentSeat = readSeatNumber("Current seat number (1-10): ");
        int newSeat = readSeatNumber("New seat number (1-10): ");
        if (reservations.changeReservation(currentSeat, newSeat, student.getId())) {
            saveData();
            System.out.println("Reservation changed.");
        } else {
            System.out.println("The current seat is not yours, or the new seat is unavailable.");
        }
    }

    private void cancelOwnReservation(Student student) throws IOException {
        int seatNumber = readSeatNumber();
        if (reservations.cancelReservation(seatNumber, student.getId())) {
            saveData();
            System.out.println("Reservation cancelled.");
        } else {
            System.out.println("You do not have a reservation for that seat.");
        }
    }

    private void cancelAnyReservation() throws IOException {
        int seatNumber = readSeatNumber();
        if (reservations.cancelAnyReservation(seatNumber)) {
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
        int reserved = reservations.getReservedSeatCount();
        System.out.println("Total seats: " + reservations.getSeats().size());
        System.out.println("Reserved seats: " + reserved);
        System.out.println("Available seats: "
                + (reservations.getSeats().size() - reserved));
        System.out.println("Student reservations:");
        for (User user : accounts.getUsers()) {
            if (user instanceof Student) {
                System.out.println(user.getName() + " (" + user.getId() + "): "
                        + reservations.getReservationCount(user.getId()));
            }
        }
    }

    private int readSeatNumber() {
        return readSeatNumber("Seat number (1-10): ");
    }

    private int readSeatNumber(String prompt) {
        try {
            return Integer.parseInt(readLine(prompt).trim());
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
