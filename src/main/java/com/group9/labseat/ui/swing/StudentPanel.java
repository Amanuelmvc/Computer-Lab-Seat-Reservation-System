package com.group9.labseat.ui.swing;

import com.group9.labseat.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;

/** Student workspace: seat map, slot booking, check-in, cancelling, password. */
class StudentPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The days a student can pick, Monday through Sunday. */
    private static final String[] DAYS = {"Monday", "Tuesday", "Wednesday",
            "Thursday", "Friday", "Saturday", "Sunday"};

    private final LabSeatGui shell;
    private final transient Student student;
    private final transient ReservationService reservations;

    private final JComboBox<Lab> labBox = new JComboBox<>();
    private final SeatMapPanel seatMap;
    private final JComboBox<String> dayBox = new JComboBox<>(DAYS);
    private final JLabel dayDateHint = new JLabel(" ");
    private final JComboBox<String> startBox = new JComboBox<>();
    private final JComboBox<String> endBox = new JComboBox<>();
    private final DefaultListModel<Booking> myModel = new DefaultListModel<>();
    private final JList<Booking> myList = new JList<>(myModel);
    private final JLabel hint = new JLabel(" ");

    private boolean syncing;
    private transient ReservationService.ReservationView moving;

    StudentPanel(LabSeatGui shell, Student student) {
        this.shell = shell;
        this.student = student;
        this.reservations = shell.reservations();
        this.seatMap = new SeatMapPanel(shell.accounts(), student.getId());
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));

        seatMap.setSeatListener(this::seatClicked);
        labBox.setRenderer((list, value, index, isSelected, focus) -> {
            JLabel label = new JLabel(value == null ? "(no labs yet)"
                    : value.getId() + " - " + value.getName());
            label.setOpaque(true);
            if (isSelected) {
                label.setBackground(new Color(0xDCEBFA));
            }
            return label;
        });

        // Left column: lab selector, seat map, slot picker, seat actions.
        JPanel left = new JPanel();
        left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.Y_AXIS));
        JPanel labRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        labRow.add(new JLabel("Lab:"));
        labRow.add(labBox);
        left.add(labRow);
        JPanel seatMapHolder = new JPanel(new BorderLayout());
        seatMapHolder.add(seatMap, BorderLayout.NORTH);
        left.add(seatMapHolder);
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 11f));
        hint.setForeground(new Color(0x0D47A1));
        left.add(hint);

        JPanel slotRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        slotRow.add(new JLabel("Day:"));
        slotRow.add(dayBox);
        slotRow.add(dayDateHint);
        slotRow.add(new JLabel("From:"));
        slotRow.add(startBox);
        slotRow.add(new JLabel("To:"));
        slotRow.add(endBox);
        for (int minute = 6 * 60; minute <= 22 * 60; minute += 30) {
            String slot = TimeFormat.label(minute);
            startBox.addItem(slot);
            endBox.addItem(slot);
        }
        startBox.setSelectedItem("9:00 AM");
        endBox.setSelectedItem("10:00 AM");
        dayBox.setSelectedIndex(java.time.LocalDate.now().getDayOfWeek().getValue() - 1);
        dayBox.addActionListener(event -> updateDayHint());
        left.add(slotRow);

        JPanel seatButtons = new JPanel(new GridLayout(0, 1, 4, 4));
        JButton bookSelected = new JButton("Book selected seat for that window");
        JButton bookFirstFree = new JButton("Book first free seat for that window");
        JButton bookNow = new JButton("Book now (60-minute walk-in)");
        JButton cancelHere = new JButton("Cancel my booking for this seat");
        bookSelected.addActionListener(event -> bookSelected());
        bookFirstFree.addActionListener(event -> bookFirstFree());
        bookNow.addActionListener(event -> bookNow());
        cancelHere.addActionListener(event -> cancelHere());
        seatButtons.add(bookSelected);
        seatButtons.add(bookFirstFree);
        seatButtons.add(bookNow);
        seatButtons.add(cancelHere);
        left.add(seatButtons);

        // Right column: my bookings.
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setPreferredSize(new Dimension(380, 0));
        JLabel mineTitle = new JLabel("My bookings");
        mineTitle.setFont(mineTitle.getFont().deriveFont(Font.BOLD, 13f));
        right.add(mineTitle, BorderLayout.NORTH);
        myList.setCellRenderer((list, value, index, isSelected, focus) -> {
            JLabel label = new JLabel(reservations.describeBooking(value));
            label.setOpaque(true);
            if (isSelected) {
                label.setBackground(new Color(0xDCEBFA));
            }
            return label;
        });
        right.add(new JScrollPane(myList), BorderLayout.CENTER);

        JPanel listButtons = new JPanel(new GridLayout(0, 1, 4, 4));
        JButton checkIn = new JButton("Check in");
        JButton checkOut = new JButton("Check out");
        JButton reschedule = new JButton("Reschedule / extend...");
        JButton cancelFromList = new JButton("Cancel selected booking");
        JButton password = new JButton("Change my password");
        checkIn.addActionListener(event -> checkIn());
        checkOut.addActionListener(event -> checkOut());
        reschedule.addActionListener(event -> rescheduleDialog());
        cancelFromList.addActionListener(event -> cancelFromList());
        password.addActionListener(event -> shell.changePasswordDialog(student));
        listButtons.add(checkIn);
        listButtons.add(checkOut);
        listButtons.add(reschedule);
        listButtons.add(cancelFromList);
        listButtons.add(password);
        right.add(listButtons, BorderLayout.SOUTH);

        add(left, BorderLayout.CENTER);
        add(right, BorderLayout.EAST);

        labBox.addActionListener(event -> {
            if (!syncing) {
                seatMap.showLab((Lab) labBox.getSelectedItem());
            }
        });
        refresh();
    }

    private void seatClicked(Lab lab, Seat seat) {
        if (moving != null) {
            if (reservations.changeReservation(moving.labId(), moving.seatNumber(),
                    lab.getId(), seat.getNumber(), student.getId())) {
                shell.persist();
                moving = null;
                setHint(" ");
                refresh();
                shell.flash("Reservation moved to " + lab.getName()
                        + ", seat " + seat.getNumber() + ".");
            } else {
                shell.flashError("The new seat is unavailable. Pick another seat.");
            }
            return;
        }
        setHint(seat.isReserved() ? "Seat " + seat.getNumber() + " is selected."
                : "Seat " + seat.getNumber() + " (free) is selected.");
    }

    /** Reads the selected dropdown label (for example "9:30 AM") as a clock time. */
    private static LocalTime timeFrom(JComboBox<String> box) {
        return LocalTime.ofSecondOfDay(
                TimeFormat.parse((String) box.getSelectedItem()) * 60L);
    }

    /** The real calendar date behind the picked weekday, in the lab's zone. */
    private LocalDate chosenDate(Lab lab) {
        return reservations.nextDateForDayOfWeek(lab.getId(),
                ReservationService.parseDayOfWeek((String) dayBox.getSelectedItem()));
    }

    /** Shows the concrete date a picked weekday stands for, right in the row. */
    private void updateDayHint() {
        Lab lab = seatMap.getLab();
        if (lab == null) {
            dayDateHint.setText(" ");
            return;
        }
        LocalDate date = chosenDate(lab);
        LocalDate today = LocalDate.ofInstant(java.time.Instant.now(),
                java.time.ZoneId.of(lab.getZoneId()));
        dayDateHint.setText("= " + TimeFormat.friendlyDate(date)
                + (date.equals(today) ? " (today)" : ""));
    }

    private void bookSeat(int seatNumber, boolean askConfirm) {
        Lab lab = seatMap.getLab();
        if (lab == null) {
            shell.flashError("Add a lab first (the administrator manages labs).");
            return;
        }
        try {
            LocalDate date = chosenDate(lab);
            LocalTime start = timeFrom(startBox);
            LocalTime end = timeFrom(endBox);
            if (askConfirm) {
                int choice = JOptionPane.showConfirmDialog(this,
                        "Book seat " + seatNumber + " in " + lab.getName() + " on "
                                + dayBox.getSelectedItem() + " " + date + " "
                                + startBox.getSelectedItem() + " - "
                                + endBox.getSelectedItem() + "?",
                        "Confirm booking", JOptionPane.OK_CANCEL_OPTION,
                        JOptionPane.QUESTION_MESSAGE);
                if (choice != JOptionPane.OK_OPTION) {
                    return;
                }
            }
            Booking booking = reservations.bookSlot(lab.getId(), seatNumber, student.getId(),
                    date.atTime(start), date.atTime(end));
            shell.persist();
            refresh();
            shell.flash("Booked seat " + seatNumber + " (" + booking.getState() + ").");
        } catch (IllegalArgumentException | com.group9.labseat.repo.OverlapConflictException
                exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void bookSelected() {
        Seat seat = seatMap.getSelectedSeat();
        Lab lab = seatMap.getLab();
        if (lab == null || seat == null) {
            shell.flashError("Click a seat in the map first.");
            return;
        }
        bookSeat(seat.getNumber(), true);
    }

    private void bookFirstFree() {
        Lab lab = seatMap.getLab();
        if (lab == null) {
            shell.flashError("Add a lab first (the administrator manages labs).");
            return;
        }
        try {
            LocalDate date = chosenDate(lab);
            LocalTime start = timeFrom(startBox);
            LocalTime end = timeFrom(endBox);
            int suggested = reservations.findFirstFreeSeatForWindow(lab.getId(),
                    date.atTime(start), date.atTime(end));
            if (suggested == 0) {
                shell.flashError("No seat is free for that window. Try the waitlist.");
                return;
            }
            bookSeat(suggested, true);
        } catch (IllegalArgumentException | com.group9.labseat.repo.OverlapConflictException
                exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void bookNow() {
        Lab lab = seatMap.getLab();
        Seat seat = seatMap.getSelectedSeat();
        if (lab == null) {
            shell.flashError("Add a lab first (the administrator manages labs).");
            return;
        }
        try {
            int seatNumber = seat != null ? seat.getNumber()
                    : reservations.findFirstAvailableSeat(lab.getId());
            if (seatNumber == 0) {
                shell.flashError("No seat is free right now.");
                return;
            }
            Booking booking = reservations.bookNow(lab.getId(), seatNumber, student.getId(),
                    60);
            shell.persist();
            refresh();
            java.time.ZoneId zone = java.time.ZoneId.of(lab.getZoneId());
            java.time.LocalDateTime walkStart = java.time.LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(booking.getStartMs()), zone);
            java.time.LocalDateTime walkEnd = java.time.LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(booking.getEndMs()), zone);
            shell.flash("Walk-in booked: seat " + seatNumber + ", "
                    + TimeFormat.range(walkStart.getHour() * 60 + walkStart.getMinute(),
                            walkEnd.getHour() * 60 + walkEnd.getMinute())
                    + " (60 minutes).");
        } catch (IllegalArgumentException | com.group9.labseat.repo.OverlapConflictException
                exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void cancelHere() {
        Seat seat = seatMap.getSelectedSeat();
        Lab lab = seatMap.getLab();
        if (lab == null || seat == null) {
            shell.flashError("Click a seat in the map first.");
            return;
        }
        Booking booking = bookingFor(lab.getId(), seat.getNumber());
        if (booking == null) {
            shell.flashError("You do not have a booking for that seat.");
            return;
        }
        cancelBooking(booking);
    }

    private Booking bookingFor(String labId, int seatNumber) {
        for (Booking booking : reservations.getBookings()) {
            if (booking.isActive() && booking.holdsSeat(labId, seatNumber)
                    && booking.getStudentId().equalsIgnoreCase(student.getId())) {
                return booking;
            }
        }
        return null;
    }

    private Booking selectedBooking() {
        Booking booking = myList.getSelectedValue();
        if (booking == null) {
            shell.flashError("Select one of your bookings in the list first.");
        }
        return booking;
    }

    private void checkIn() {
        Booking booking = selectedBooking();
        if (booking == null) {
            return;
        }
        try {
            reservations.checkIn(booking.getId(), student.getId());
            shell.persist();
            refresh();
            shell.flash("Checked in. The seat is yours - enjoy!");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void checkOut() {
        Booking booking = selectedBooking();
        if (booking == null) {
            return;
        }
        try {
            reservations.checkOut(booking.getId(), student.getId());
            shell.persist();
            refresh();
            shell.flash("Checked out. The remaining time is free again.");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void rescheduleDialog() {
        Booking booking = selectedBooking();
        if (booking == null) {
            return;
        }
        JComboBox<String> newDay = new JComboBox<>(DAYS);
        newDay.setSelectedIndex(bookingStartLocal(booking).getDayOfWeek().getValue() - 1);
        JTextField newStart = new JTextField((String) startBox.getSelectedItem(), 8);
        JTextField newEnd = new JTextField((String) endBox.getSelectedItem(), 8);
        JLabel newDayHint = new JLabel(" ");
        Runnable updateNewDayHint = () -> {
            java.time.DayOfWeek picked = ReservationService.parseDayOfWeek(
                    (String) newDay.getSelectedItem());
            if (picked != null) {
                newDayHint.setText("= " + TimeFormat.friendlyDate(
                        reservations.nextDateForDayOfWeek(booking.getLabId(), picked)));
            }
        };
        updateNewDayHint.run();
        newDay.addActionListener(event -> updateNewDayHint.run());
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 4));
        form.add(new JLabel("New day:"));
        form.add(newDay);
        form.add(new JLabel("That date:"));
        form.add(newDayHint);
        form.add(new JLabel("New start (e.g. 7:30 PM):"));
        form.add(newStart);
        form.add(new JLabel("New end (e.g. 9:00 PM):"));
        form.add(newEnd);
        form.add(new JLabel("(end before start = shorten)"));
        form.add(new JLabel(" "));
        int choice = JOptionPane.showConfirmDialog(this, form, "Reschedule booking "
                + booking.getId(), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            LocalDate date = reservations.nextDateForDayOfWeek(booking.getLabId(),
                    ReservationService.parseDayOfWeek((String) newDay.getSelectedItem()));
            LocalTime start = LocalTime.ofSecondOfDay(
                    TimeFormat.parse(newStart.getText().trim()) * 60L);
            LocalTime end = LocalTime.ofSecondOfDay(
                    TimeFormat.parse(newEnd.getText().trim()) * 60L);
            if (date.atTime(start).equals(bookingStartLocal(booking))
                    && date.atTime(end).equals(bookingEndLocal(booking))) {
                shell.flashError("That is already the booked time - pick another.");
                return;
            }
            if (date.atTime(end).isAfter(bookingEndLocal(booking))) {
                reservations.extendBooking(booking.getId(), student.getId(), date.atTime(end));
            } else {
                reservations.rescheduleBooking(booking.getId(), student.getId(),
                        date.atTime(start), date.atTime(end));
            }
            shell.persist();
            refresh();
            shell.flash("Booking updated.");
        } catch (IllegalArgumentException | com.group9.labseat.repo.OverlapConflictException
                exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private java.time.LocalDateTime bookingStartLocal(Booking booking) {
        Lab lab = reservations.findLab(booking.getLabId());
        return java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(booking.getStartMs()),
                java.time.ZoneId.of(lab == null ? "Africa/Addis_Ababa" : lab.getZoneId()));
    }

    private java.time.LocalDateTime bookingEndLocal(Booking booking) {
        Lab lab = reservations.findLab(booking.getLabId());
        return java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(booking.getEndMs()),
                java.time.ZoneId.of(lab == null ? "Africa/Addis_Ababa" : lab.getZoneId()));
    }

    private void cancelFromList() {
        Booking booking = selectedBooking();
        if (booking == null) {
            return;
        }
        cancelBooking(booking);
    }

    private void cancelBooking(Booking booking) {
        int choice = JOptionPane.showConfirmDialog(this,
                "Cancel this booking? Early cancellations are free, late ones are marked.",
                "Confirm cancellation", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            reservations.cancelBooking(booking.getId(), student.getId(), false, null);
            shell.persist();
            refresh();
            shell.flash("Booking cancelled (" + booking.getState() + ").");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void toggleMove() {
        if (moving != null) {
            moving = null;
            setHint(" ");
            shell.flash("Moving cancelled.");
            return;
        }
        Booking booking = selectedBooking();
        if (booking == null) {
            return;
        }
        moving = new ReservationService.ReservationView(booking.getLabId(),
                booking.getLabId(), booking.getSeatNumber(), null);
        setHint("Moving booking " + booking.getId() + " - click the target seat in the map "
                + "(switch labs if you like). Click the button again to stop.");
    }

    private void setHint(String text) {
        hint.setText(text);
    }

    void refresh() {
        syncing = true;
        Object keep = labBox.getSelectedItem();
        labBox.removeAllItems();
        for (Lab lab : reservations.getLabs()) {
            labBox.addItem(lab);
        }
        if (keep != null) {
            for (int index = 0; index < labBox.getItemCount(); index++) {
                if (labBox.getItemAt(index).getId().equals(((Lab) keep).getId())) {
                    labBox.setSelectedIndex(index);
                    break;
                }
            }
        }
        syncing = false;

        seatMap.showLab((Lab) labBox.getSelectedItem());
        updateDayHint();
        myModel.clear();
        List<Booking> mine = new ArrayList<>();
        for (Booking booking : reservations.getBookings()) {
            if (booking.isActive()
                    && booking.getStudentId().equalsIgnoreCase(student.getId())) {
                mine.add(booking);
            }
        }
        for (Booking booking : mine) {
            myModel.addElement(booking);
        }
        moving = null;
        setHint(" ");
    }
}
