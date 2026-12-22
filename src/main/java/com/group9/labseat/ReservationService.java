package com.group9.labseat;


import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ReservationService {
    public static final int MAX_SEATS_PER_LAB = 100;
    public static final int MAX_RESERVATIONS_PER_STUDENT = 3;
    private final List<Lab> labs = new ArrayList<>();

    public List<Lab> getLabs() {
        return Collections.unmodifiableList(labs);
    }

    public Lab findLab(String labId) {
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

    public Lab addLab(String name, int seatCount) {
        validateLab(name, seatCount);
        int nextId = 1;
        while (findLab("L" + nextId) != null) {
            nextId++;
        }
        return loadLab("L" + nextId, name.trim(), seatCount);
    }

    public Lab renameLab(String labId, String newName) {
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
        return lab;
    }

    public boolean removeLab(String labId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            throw new IllegalArgumentException("That lab was not found.");
        }
        if (labs.size() == 1) {
            throw new IllegalArgumentException("The program needs at least one lab.");
        }
        if (getReservedSeatCount(lab.getId()) > 0) {
            return false;
        }
        labs.remove(lab);
        return true;
    }

    public Lab addSeats(String labId, int count) {
        Lab lab = findLab(labId);
        if (lab == null) {
            throw new IllegalArgumentException("That lab was not found.");
        }
        if (count < 1 || lab.getSeatCount() + count > MAX_SEATS_PER_LAB) {
            throw new IllegalArgumentException("A lab can hold 1 to " + MAX_SEATS_PER_LAB
                    + " seats in total.");
        }
        lab.addSeats(count);
        return lab;
    }

    public boolean removeSeats(String labId, int count) {
        Lab lab = findLab(labId);
        if (lab == null) {
            throw new IllegalArgumentException("That lab was not found.");
        }
        if (count < 1 || lab.getSeatCount() - count < 1) {
            throw new IllegalArgumentException("A lab must keep at least one seat.");
        }
        if (!lab.lastSeatsFree(count)) {
            return false;
        }
        lab.removeLastSeats(count);
        return true;
    }

    public String reservationBlocker(String labId, int seatNumber, String studentId) {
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
        if (lab.findSeat(seatNumber).isReserved()) {
            return "That seat is already reserved.";
        }
        return null;
    }

    public int findFirstAvailableSeat(String labId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            return 0;
        }
        for (Seat seat : lab.getSeats()) {
            if (!seat.isReserved()) {
                return seat.getNumber();
            }
        }
        return 0;
    }

    public boolean reserveSeat(String labId, int seatNumber, String studentId) {
        Seat seat = findSeat(labId, seatNumber);
        return seat != null && studentId != null
                && getReservationCount(studentId) < MAX_RESERVATIONS_PER_STUDENT
                && seat.reserve(studentId);
    }

    public boolean changeReservation(String currentLabId, int currentSeatNumber,
            String newLabId, int newSeatNumber, String studentId) {
        Seat currentSeat = findSeat(currentLabId, currentSeatNumber);
        Seat newSeat = findSeat(newLabId, newSeatNumber);
        if (currentSeat == null || newSeat == null || studentId == null) {
            return false;
        }
        if (currentSeat == newSeat) {
            return studentId.equalsIgnoreCase(currentSeat.getStudentId());
        }
        if (!studentId.equalsIgnoreCase(currentSeat.getStudentId()) || newSeat.isReserved()
                || !newSeat.reserve(studentId)) {
            return false;
        }
        if (!currentSeat.cancelReservation(studentId)) {
            newSeat.cancelReservation(studentId);
            return false;
        }
        return true;
    }

    public boolean cancelReservation(String labId, int seatNumber, String studentId) {
        Seat seat = findSeat(labId, seatNumber);
        return seat != null && seat.cancelReservation(studentId);
    }

    public boolean cancelAnyReservation(String labId, int seatNumber) {
        Seat seat = findSeat(labId, seatNumber);
        return seat != null && seat.cancelReservation();
    }

    public int cancelAllForStudent(String studentId) {
        if (studentId == null) {
            return 0;
        }
        int cancelled = 0;
        for (Lab lab : labs) {
            for (Seat seat : lab.getSeats()) {
                String owner = seat.getStudentId();
                if (owner != null && owner.equalsIgnoreCase(studentId)
                        && seat.cancelReservation(owner)) {
                    cancelled++;
                }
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

    public List<ReservationView> findReservationsFor(String studentId) {
        List<ReservationView> views = new ArrayList<>();
        if (studentId == null) {
            return views;
        }
        for (Lab lab : labs) {
            for (Seat seat : lab.getSeats()) {
                if (seat.isReserved() && seat.getStudentId().equalsIgnoreCase(studentId)) {
                    views.add(new ReservationView(lab.getId(), lab.getName(), seat.getNumber(),
                            seat.getReservedAt()));
                }
            }
        }
        return views;
    }

    public int getReservedSeatCount() {
        int reserved = 0;
        for (Lab lab : labs) {
            reserved += getReservedSeatCount(lab.getId());
        }
        return reserved;
    }

    public int getReservedSeatCount(String labId) {
        Lab lab = findLab(labId);
        if (lab == null) {
            return 0;
        }
        int reserved = 0;
        for (Seat seat : lab.getSeats()) {
            if (seat.isReserved()) {
                reserved++;
            }
        }
        return reserved;
    }

    public int getReservationCount(String studentId) {
        if (studentId == null) {
            return 0;
        }
        int count = 0;
        for (Lab lab : labs) {
            for (Seat seat : lab.getSeats()) {
                if (studentId.equalsIgnoreCase(seat.getStudentId())) {
                    count++;
                }
            }
        }
        return count;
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
        Seat seat = findSeat(labId, seatNumber);
        if (seat == null || getReservationCount(studentId) >= MAX_RESERVATIONS_PER_STUDENT
                || !seat.reserve(studentId)) {
            throw new IllegalArgumentException("Invalid or duplicate seat reservation.");
        }
        seat.setReservedAt(reservedAt);
    }

    private Seat findSeat(String labId, int seatNumber) {
        Lab lab = findLab(labId);
        return lab == null ? null : lab.findSeat(seatNumber);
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
