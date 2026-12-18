import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ReservationService {
    public static final int MAX_SEATS_PER_LAB = 100;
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

    public boolean reserveSeat(String labId, int seatNumber, String studentId) {
        Seat seat = findSeat(labId, seatNumber);
        return seat != null && studentId != null
                && getReservationCount(studentId) == 0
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
            return studentId.equals(currentSeat.getStudentId());
        }
        if (!studentId.equals(currentSeat.getStudentId()) || newSeat.isReserved()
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
                if (studentId.equals(seat.getStudentId())) {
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
        Seat seat = findSeat(labId, seatNumber);
        if (seat == null || getReservationCount(studentId) > 0 || !seat.reserve(studentId)) {
            throw new IllegalArgumentException("Invalid or duplicate seat reservation.");
        }
    }

    private Seat findSeat(String labId, int seatNumber) {
        Lab lab = findLab(labId);
        return lab == null ? null : lab.findSeat(seatNumber);
    }

    private void validateLab(String name, int seatCount) {
        if (name == null || name.trim().isEmpty() || seatCount < 1
                || seatCount > MAX_SEATS_PER_LAB) {
            throw new IllegalArgumentException("Enter a lab name and 1 to "
                    + MAX_SEATS_PER_LAB + " seats.");
        }
    }
}
