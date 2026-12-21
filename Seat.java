public class Seat {
    private final int number;
    private String studentId;

    public Seat(int number) {
        this.number = number;
    }

    public int getNumber() {
        return number;
    }

    String getStudentId() {
        return studentId;
    }

    public boolean isReserved() {
        return studentId != null;
    }

    boolean reserve(String studentId) {
        if (isReserved() || studentId == null || studentId.trim().isEmpty()) {
            return false;
        }
        this.studentId = studentId.trim();
        return true;
    }

    boolean cancelReservation(String studentId) {
        if (!isReserved() || !this.studentId.equalsIgnoreCase(studentId)) {
            return false;
        }
        this.studentId = null;
        return true;
    }

    boolean cancelReservation() {
        if (!isReserved()) {
            return false;
        }
        studentId = null;
        return true;
    }
}