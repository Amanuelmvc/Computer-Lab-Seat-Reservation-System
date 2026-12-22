package com.group9.labseat;


import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public class DataStore {
    private static final int CURRENT_VERSION = 5;
    private final Path file;

    public DataStore(Path file) {
        this.file = file;
    }

    public void load(AccountService accounts, ReservationService reservations) throws IOException {
        if (!Files.exists(file)) {
            return;
        }

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        int firstRecord = findFirstRecord(lines);
        if (firstRecord == -1) {
            return;
        }
        String[] header = lines.get(firstRecord).split("\t", -1);
        if (header.length == 2 && "VERSION".equals(header[0])) {
            loadVersioned(lines, firstRecord, readVersion(header[1], firstRecord + 1),
                    accounts, reservations);
        } else {
            loadLegacy(lines, accounts, reservations);
        }
    }

    public void save(AccountService accounts, ReservationService reservations) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("VERSION\t" + CURRENT_VERSION);
        for (User user : accounts.getUsers()) {
            List<String> codeHashes = user.getRecoveryCodeHashes();
            lines.add("USER\t" + user.getRole() + "\t" + encode(user.getId()) + "\t"
                    + encode(user.getName()) + "\t" + user.getCredentialHash() + "\t"
                    + (user.isActive() ? "ACTIVE" : "INACTIVE") + "\t"
                    + (user.isMustChangePassword() ? "MUSTCHANGE" : "OK") + "\t"
                    + (codeHashes.isEmpty() ? "-" : String.join(",", codeHashes)));
        }
        for (Lab lab : reservations.getLabs()) {
            lines.add("LAB\t" + lab.getId() + "\t" + encode(lab.getName()) + "\t"
                    + lab.getSeatCount());
        }
        for (Lab lab : reservations.getLabs()) {
            for (Seat seat : lab.getSeats()) {
                if (seat.isReserved()) {
                    lines.add("BOOKING\t" + lab.getId() + "\t" + seat.getNumber() + "\t"
                            + encode(seat.getStudentId()) + "\t"
                            + (seat.getReservedAt() == null ? "" : seat.getReservedAt()));
                }
            }
        }

        Path parent = file.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path backupFile = file.resolveSibling(file.getFileName() + ".bak");
        if (Files.exists(file) && Files.size(file) > 0) {
            Files.copy(file, backupFile, StandardCopyOption.REPLACE_EXISTING);
        }
        Path temporaryFile = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temporaryFile, lines, StandardCharsets.UTF_8);
        try {
            Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporaryFile, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private int readVersion(String value, int lineNumber) throws IOException {
        if (!"2".equals(value) && !"3".equals(value) && !"4".equals(value)
                && !"5".equals(value)) {
            throw invalidData(lineNumber);
        }
        return Integer.parseInt(value);
    }

    private void loadVersioned(List<String> lines, int firstRecord, int version,
            AccountService accounts, ReservationService reservations) throws IOException {
        List<SavedBooking> bookings = new ArrayList<>();
        for (int index = firstRecord + 1; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.trim().isEmpty()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            try {
                if ("USER".equals(fields[0]) && fields.length == userFieldCount(version)) {
                    boolean active = version < 3 || readActive(fields[5]);
                    if (version >= 5) {
                        accounts.loadUser(fields[1], decode(fields[2]), decode(fields[3]),
                                fields[4], active, "MUSTCHANGE".equals(fields[6]),
                                readRecoveryHashes(fields[7]));
                    } else {
                        accounts.loadUser(fields[1], decode(fields[2]), decode(fields[3]),
                                fields[4], active);
                    }
                } else if (fields.length == 4 && "LAB".equals(fields[0])) {
                    reservations.loadLab(fields[1], decode(fields[2]),
                            Integer.parseInt(fields[3]));
                } else if (fields.length == bookingFieldCount(version)
                        && "BOOKING".equals(fields[0])) {
                    bookings.add(new SavedBooking(fields, index + 1));
                } else {
                    throw new IllegalArgumentException("Unknown saved data record.");
                }
            } catch (IllegalArgumentException exception) {
                throw invalidData(index + 1, exception);
            }
        }

        if (reservations.getLabs().isEmpty()) {
            throw invalidData(firstRecord + 1);
        }
        for (SavedBooking booking : bookings) {
            loadBooking(booking, accounts, reservations);
        }
    }

    private int userFieldCount(int version) {
        return version < 3 ? 5 : version < 5 ? 6 : 8;
    }

    private List<String> readRecoveryHashes(String field) {
        if (field == null || field.isEmpty() || "-".equals(field)) {
            return List.of();
        }
        return List.of(field.split(",", -1));
    }

    private int bookingFieldCount(int version) {
        return version < 4 ? 4 : 5;
    }

    private boolean readActive(String status) {
        if ("ACTIVE".equals(status)) {
            return true;
        }
        if ("INACTIVE".equals(status)) {
            return false;
        }
        throw new IllegalArgumentException("Unknown account status.");
    }

    private void loadLegacy(List<String> lines, AccountService accounts,
            ReservationService reservations) throws IOException {
        reservations.loadLab("L1", "Main Lab", 10);
        List<SavedBooking> bookings = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.trim().isEmpty()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            try {
                if (fields.length == 5 && "USER".equals(fields[0])) {
                    accounts.loadUser(fields[1], decode(fields[2]), decode(fields[3]), fields[4],
                            true);
                } else if (fields.length == 3 && "SEAT".equals(fields[0])) {
                    bookings.add(new SavedBooking(fields, index + 1));
                } else {
                    throw new IllegalArgumentException("Unknown saved data record.");
                }
            } catch (IllegalArgumentException exception) {
                throw invalidData(index + 1, exception);
            }
        }
        for (SavedBooking booking : bookings) {
            String[] fields = booking.fields;
            try {
                int seatNumber = Integer.parseInt(fields[1]);
                String studentId = decode(fields[2]);
                User owner = accounts.findById(studentId);
                if (!(owner instanceof Student)) {
                    throw new IllegalArgumentException("Invalid seat owner.");
                }
                reservations.loadReservation("L1", seatNumber, owner.getId());
            } catch (IllegalArgumentException exception) {
                throw invalidData(booking.lineNumber, exception);
            }
        }
        save(accounts, reservations);
    }

    private void loadBooking(SavedBooking booking, AccountService accounts,
            ReservationService reservations) throws IOException {
        String[] fields = booking.fields;
        try {
            int seatNumber = Integer.parseInt(fields[2]);
            String studentId = decode(fields[3]);
            String reservedAt = fields.length > 4 && !fields[4].isEmpty() ? fields[4] : null;
            User owner = accounts.findById(studentId);
            if (!(owner instanceof Student)) {
                throw new IllegalArgumentException("Invalid seat owner.");
            }
            reservations.loadReservation(fields[1], seatNumber, owner.getId(), reservedAt);
        } catch (IllegalArgumentException exception) {
            throw invalidData(booking.lineNumber, exception);
        }
    }

    private IOException invalidData(int lineNumber) {
        return new IOException("Invalid saved data on line " + lineNumber + ".");
    }

    private IOException invalidData(int lineNumber, IllegalArgumentException cause) {
        return new IOException("Invalid saved data on line " + lineNumber + ".", cause);
    }

    private int findFirstRecord(List<String> lines) {
        for (int index = 0; index < lines.size(); index++) {
            if (!lines.get(index).trim().isEmpty()) {
                return index;
            }
        }
        return -1;
    }

    private String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }

    private static final class SavedBooking {
        private final String[] fields;
        private final int lineNumber;

        private SavedBooking(String[] fields, int lineNumber) {
            this.fields = fields;
            this.lineNumber = lineNumber;
        }
    }
}
