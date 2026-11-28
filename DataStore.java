import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DataStore {
    private final Path file;

    public DataStore(Path file) {
        this.file = file;
    }

    public void load(AccountService accounts, ReservationService reservations) throws IOException {
        if (!Files.exists(file)) {
            return;
        }

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        Set<Integer> loadedSeats = new HashSet<>();
        int lineNumber = 0;
        for (String line : lines) {
            lineNumber++;
            if (line.trim().isEmpty()) {
                continue;
            }
            try {
                loadLine(line, accounts, reservations, loadedSeats);
            } catch (IllegalArgumentException exception) {
                throw new IOException("Invalid saved data on line " + lineNumber + ".", exception);
            }
        }
    }

    public void save(AccountService accounts, ReservationService reservations) throws IOException {
        List<String> lines = new ArrayList<>();
        for (User user : accounts.getUsers()) {
            lines.add("USER\t" + user.getRole() + "\t" + encode(user.getId()) + "\t"
                    + encode(user.getName()) + "\t" + user.getCredentialHash());
        }
        for (Seat seat : reservations.getSeats()) {
            if (seat.isReserved()) {
                lines.add("SEAT\t" + seat.getNumber() + "\t" + encode(seat.getStudentId()));
            }
        }

        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temporaryFile = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temporaryFile, lines, StandardCharsets.UTF_8);
        try {
            Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporaryFile, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void loadLine(String line, AccountService accounts,
            ReservationService reservations, Set<Integer> loadedSeats) {
        String[] fields = line.split("\t", -1);
        if (fields.length == 5 && "USER".equals(fields[0])) {
            accounts.loadUser(fields[1], decode(fields[2]), decode(fields[3]), fields[4]);
            return;
        }
        if (fields.length == 3 && "SEAT".equals(fields[0])) {
            int seatNumber = Integer.parseInt(fields[1]);
            String studentId = decode(fields[2]);
            User student = accounts.findById(studentId);
            if (!(student instanceof Student) || !loadedSeats.add(seatNumber)) {
                throw new IllegalArgumentException("Invalid seat owner or duplicate seat.");
            }
            reservations.loadReservation(seatNumber, student.getId());
            return;
        }
        throw new IllegalArgumentException("Unknown saved data record.");
    }

    private String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
