import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ReservationService {
    private final List<Seat> seats = new ArrayList<>();

    public ReservationService(int seatCount) {
        if (seatCount < 1) {
            throw new IllegalArgumentException("At least one seat is required.");
        }
        for (int number = 1; number <= seatCount; number++) {
            seats.add(new Seat(number));
        }
    }

    public List<Seat> getSeats() {
        return Collections.unmodifiableList(seats);
    }

    public boolean reserveSeat(int seatNumber, String studentId) {
        Seat seat = findSeat(seatNumber);
        return seat != null && studentId != null
                && getReservationCount(studentId) == 0
                && seat.reserve(studentId);
    }

    public boolean changeReservation(int currentSeatNumber, int newSeatNumber, String studentId) {
        Seat currentSeat = findSeat(currentSeatNumber);
        Seat newSeat = findSeat(newSeatNumber);
        if (currentSeatNumber == newSeatNumber) {
            return currentSeat != null && studentId != null
                    && studentId.equals(currentSeat.getStudentId());
        }
        if (currentSeat == null || newSeat == null || studentId == null
                || !studentId.equals(currentSeat.getStudentId())
                || newSeat.isReserved()) {
            return false;
        }

        if (!newSeat.reserve(studentId)) {
            return false;
        }
        currentSeat.cancelReservation(studentId);
        return true;
    }

    public boolean cancelReservation(int seatNumber, String studentId) {
        Seat seat = findSeat(seatNumber);
        return seat != null && seat.cancelReservation(studentId);
    }

    public boolean cancelAnyReservation(int seatNumber) {
        Seat seat = findSeat(seatNumber);
        return seat != null && seat.cancelReservation();
    }

    public int getReservedSeatCount() {
        int reserved = 0;
        for (Seat seat : seats) {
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
        for (Seat seat : seats) {
            if (studentId.equals(seat.getStudentId())) {
                count++;
            }
        }
        return count;
    }

    void loadReservation(int seatNumber, String studentId) {
        Seat seat = findSeat(seatNumber);
        if (seat == null || getReservationCount(studentId) > 0 || !seat.reserve(studentId)) {
            throw new IllegalArgumentException("Invalid or duplicate seat reservation.");
        }
    }

    private Seat findSeat(int seatNumber) {
        if (seatNumber < 1 || seatNumber > seats.size()) {
            return null;
        }
        return seats.get(seatNumber - 1);
    }
}
