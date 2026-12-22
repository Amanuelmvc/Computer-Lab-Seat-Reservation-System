package com.group9.labseat.ui.swing;

import com.group9.labseat.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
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

/** Student workspace: seat map, reserving, cancelling, moving, password. */
class StudentPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final LabSeatGui shell;
    private final transient Student student;
    private final transient ReservationService reservations;

    private final JComboBox<Lab> labBox = new JComboBox<>();
    private final SeatMapPanel seatMap;
    private final DefaultListModel<ReservationService.ReservationView> myModel =
            new DefaultListModel<>();
    private final JList<ReservationService.ReservationView> myList = new JList<>(myModel);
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

        // Left column: lab selector, seat map, seat actions.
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

        JPanel seatButtons = new JPanel(new GridLayout(0, 1, 4, 4));
        JButton reserve = new JButton("Reserve selected seat");
        JButton reserveFree = new JButton("Reserve first free seat");
        JButton cancelHere = new JButton("Cancel my reservation here");
        reserve.addActionListener(event -> reserveSelected());
        reserveFree.addActionListener(event -> reserveFirstFree());
        cancelHere.addActionListener(event -> cancelHere());
        seatButtons.add(reserve);
        seatButtons.add(reserveFree);
        seatButtons.add(cancelHere);
        left.add(seatButtons);

        // Right column: my reservations.
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setPreferredSize(new Dimension(360, 0));
        JLabel mineTitle = new JLabel("My reservations");
        mineTitle.setFont(mineTitle.getFont().deriveFont(Font.BOLD, 13f));
        right.add(mineTitle, BorderLayout.NORTH);
        myList.setCellRenderer((list, value, index, isSelected, focus) -> {
            JLabel label = new JLabel(value.describe());
            label.setOpaque(true);
            if (isSelected) {
                label.setBackground(new Color(0xDCEBFA));
            }
            return label;
        });
        right.add(new JScrollPane(myList), BorderLayout.CENTER);

        JPanel listButtons = new JPanel(new GridLayout(0, 1, 4, 4));
        JButton cancelFromList = new JButton("Cancel selected reservation");
        JButton move = new JButton("Move selected reservation to another seat...");
        JButton password = new JButton("Change my password");
        cancelFromList.addActionListener(event -> cancelFromList());
        move.addActionListener(event -> toggleMove());
        password.addActionListener(event -> shell.changePasswordDialog(student));
        listButtons.add(cancelFromList);
        listButtons.add(move);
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

    private void reserveSelected() {
        Seat seat = seatMap.getSelectedSeat();
        Lab lab = seatMap.getLab();
        if (lab == null || seat == null) {
            shell.flashError("Click a seat in the map first.");
            return;
        }
        if (reservations.reserveSeat(lab.getId(), seat.getNumber(), student.getId())) {
            shell.persist();
            refresh();
            shell.flash("Seat " + seat.getNumber() + " reserved in " + lab.getName() + ".");
        } else {
            shell.flashError(reservations.reservationBlocker(lab.getId(),
                    seat.getNumber(), student.getId()));
        }
    }

    private void reserveFirstFree() {
        Lab lab = seatMap.getLab();
        if (lab == null) {
            shell.flashError("Add a lab first (the administrator manages labs).");
            return;
        }
        int suggested = reservations.findFirstAvailableSeat(lab.getId());
        if (suggested == 0) {
            shell.flashError("Every seat in " + lab.getName() + " is reserved.");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Reserve seat " + suggested + " in " + lab.getName() + "?",
                "First free seat", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        if (reservations.reserveSeat(lab.getId(), suggested, student.getId())) {
            shell.persist();
            refresh();
            shell.flash("Seat " + suggested + " reserved in " + lab.getName() + ".");
        } else {
            shell.flashError(reservations.reservationBlocker(lab.getId(), suggested,
                    student.getId()));
        }
    }

    private void cancelHere() {
        Seat seat = seatMap.getSelectedSeat();
        Lab lab = seatMap.getLab();
        if (lab == null || seat == null) {
            shell.flashError("Click a seat in the map first.");
            return;
        }
        if (reservations.cancelReservation(lab.getId(), seat.getNumber(), student.getId())) {
            shell.persist();
            refresh();
            shell.flash("Reservation cancelled for seat " + seat.getNumber() + ".");
        } else {
            shell.flashError("You do not have a reservation for that seat.");
        }
    }

    private void cancelFromList() {
        ReservationService.ReservationView view = myList.getSelectedValue();
        if (view == null) {
            shell.flashError("Select one of your reservations in the list first.");
            return;
        }
        if (reservations.cancelReservation(view.labId(), view.seatNumber(),
                student.getId())) {
            shell.persist();
            refresh();
            shell.flash("Reservation cancelled.");
        } else {
            shell.flashError("That reservation could not be cancelled.");
        }
    }

    private void toggleMove() {
        if (moving != null) {
            moving = null;
            setHint(" ");
            shell.flash("Moving cancelled.");
            return;
        }
        ReservationService.ReservationView view = myList.getSelectedValue();
        if (view == null) {
            shell.flashError("Select one of your reservations in the list first.");
            return;
        }
        moving = view;
        setHint("Moving " + view.describe() + " - click the target seat in the map "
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
        myModel.clear();
        List<ReservationService.ReservationView> mine =
                reservations.findReservationsFor(student.getId());
        for (ReservationService.ReservationView view : mine) {
            myModel.addElement(view);
        }
        moving = null;
        setHint(" ");
    }
}
