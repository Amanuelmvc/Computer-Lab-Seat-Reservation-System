package com.group9.labseat.ui.swing;

import com.group9.labseat.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Interactive grid of seat chips for one lab, shared by the student and
 * administrator screens. Green chips are free, amber chips belong to the
 * signed-in student, red chips are held by somebody else. Clicking a chip
 * selects it and notifies the listener.
 */
class SeatMapPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Called when a seat chip is clicked. */
    interface SeatListener {
        void seatClicked(Lab lab, Seat seat);
    }

    private static final Color FREE_BG = new Color(0xE8F5E9);
    private static final Color FREE_EDGE = new Color(0x2E7D32);
    private static final Color MINE_BG = new Color(0xFFF3E0);
    private static final Color MINE_EDGE = new Color(0xEF6C00);
    private static final Color TAKEN_BG = new Color(0xFCE8E6);
    private static final Color TAKEN_EDGE = new Color(0xC62828);
    private static final Color SELECT_EDGE = new Color(0x1A237E);
    private static final Color MAINT_BG = new Color(0xECEFF1);
    private static final Color MAINT_EDGE = new Color(0x546E7A);

    private final transient AccountService accounts;
    private final JPanel grid = new JPanel(new GridLayout(0, 10, 5, 5));
    private final JLabel caption = new JLabel(" ");
    private final JLabel legend = new JLabel(" ");
    private final transient Map<Integer, JLabel> chips = new HashMap<>();
    private final String myStudentId;

    private transient Lab lab;
    private transient Seat selectedSeat;
    private transient SeatListener listener;

    SeatMapPanel(AccountService accounts, String myStudentId) {
        this.accounts = accounts;
        this.myStudentId = myStudentId;
        setLayout(new BorderLayout(0, 6));
        JPanel north = new JPanel(new BorderLayout(0, 4));
        caption.setFont(caption.getFont().deriveFont(Font.BOLD, 13f));
        north.add(caption, BorderLayout.NORTH);
        north.add(grid, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);
        legend.setFont(legend.getFont().deriveFont(Font.PLAIN, 11f));
        legend.setForeground(new Color(0x555555));
        add(legend, BorderLayout.SOUTH);
    }

    void setSeatListener(SeatListener listener) {
        this.listener = listener;
    }

    Lab getLab() {
        return lab;
    }

    Seat getSelectedSeat() {
        return selectedSeat;
    }

    void showLab(Lab labToShow) {
        this.lab = labToShow;
        selectedSeat = null;
        chips.clear();
        grid.removeAll();

        int reserved = 0;
        if (lab != null) {
            for (Seat seat : lab.getSeats()) {
                if (seat.isReserved()) {
                    reserved++;
                }
                grid.add(buildChip(seat));
            }
        }
        caption.setText(lab == null ? "No lab is selected."
                : "Seat map for " + lab.getId() + " - " + lab.getName()
                        + ": " + reserved + " of " + lab.getSeatCount()
                        + " seats reserved");
        legend.setText(myStudentId == null
                ? "Green = available, red = reserved (hover to see the owner), ! = maintenance"
                : "Green = available, amber = yours, red = reserved, ! = maintenance");
        grid.revalidate();
        grid.repaint();
    }

    private JLabel buildChip(Seat seat) {
        String marker = seat.isUnderMaintenance() ? " !"
                : seat.isReserved() ? " x" : "";
        JLabel chip = new JLabel(seat.getNumber() + marker, JLabel.CENTER);
        chip.setOpaque(true);
        chip.setPreferredSize(new Dimension(52, 30));
        chip.setFont(chip.getFont().deriveFont(Font.BOLD, 12f));
        paintChip(chip, seat, false);
        boolean adminViewer = myStudentId == null;
        String owner = seat.isReserved() ? ownerName(seat.getStudentId()) : null;
        chip.setToolTipText(seat.isReserved()
                ? (adminViewer
                        ? "Seat " + seat.getNumber() + " - reserved by " + owner
                                + " (" + seat.getStudentId() + ")"
                        : "Seat " + seat.getNumber() + " - Reserved")
                : seat.isUnderMaintenance()
                        ? "Seat " + seat.getNumber() + " - Maintenance"
                        : "Seat " + seat.getNumber() + " - Available");
        chip.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                selectedSeat = seat;
                repaintSelection();
                if (listener != null) {
                    listener.seatClicked(lab, seat);
                }
            }
        });
        chips.put(seat.getNumber(), chip);
        return chip;
    }

    private void repaintSelection() {
        for (Seat seat : lab.getSeats()) {
            JLabel chip = chips.get(seat.getNumber());
            if (chip != null) {
                paintChip(chip, seat, seat == selectedSeat);
            }
        }
    }

    private void paintChip(JLabel chip, Seat seat, boolean isSelected) {
        Color edge;
        Color background;
        if (seat.isUnderMaintenance()) {
            edge = MAINT_EDGE;
            background = MAINT_BG;
        } else if (!seat.isReserved()) {
            edge = FREE_EDGE;
            background = FREE_BG;
        } else if (myStudentId != null
                && seat.getStudentId().equalsIgnoreCase(myStudentId)) {
            edge = MINE_EDGE;
            background = MINE_BG;
        } else {
            edge = TAKEN_EDGE;
            background = TAKEN_BG;
        }
        if (isSelected) {
            edge = SELECT_EDGE;
        }
        chip.setBackground(background);
        chip.setForeground(edge.darker());
        chip.setBorder(BorderFactory.createLineBorder(isSelected ? SELECT_EDGE : edge,
                isSelected ? 2 : 1));
    }

    private String ownerName(String studentId) {
        User owner = accounts.findById(studentId);
        return owner == null ? "unknown" : owner.getName();
    }
}
