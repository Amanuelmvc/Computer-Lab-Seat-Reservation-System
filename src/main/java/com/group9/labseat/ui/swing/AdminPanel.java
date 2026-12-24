package com.group9.labseat.ui.swing;

import com.group9.labseat.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

/** Administrator workspace: labs, student accounts, reservations, report. */
class AdminPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final LabSeatGui shell;
    private final transient ReservationService reservations;

    private final JTabbedPane tabs = new JTabbedPane();

    // Labs tab
    private final javax.swing.DefaultListModel<Lab> labModel =
            new javax.swing.DefaultListModel<>();
    private final JList<Lab> labList = new JList<>(labModel);
    private final SeatMapPanel labSeatMap;

    // Students tab
    private final javax.swing.table.DefaultTableModel studentModel =
            new javax.swing.table.DefaultTableModel(
                    new Object[]{"ID", "Name", "Reservations", "Status"}, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };
    private final javax.swing.JTable studentTable = new javax.swing.JTable(studentModel);
    private final JTextField searchField = new JTextField(18);

    // Reservations tab
    private final JComboBox<Lab> cancelLabBox = new JComboBox<>();
    private final SeatMapPanel cancelMap;

    // Report tab
    private final JTextArea reportArea = new JTextArea(20, 66);

    private boolean syncing;

    AdminPanel(LabSeatGui shell, Admin admin) {
        this.shell = shell;
        this.reservations = shell.reservations();
        this.labSeatMap = new SeatMapPanel(shell.accounts(), null);
        this.cancelMap = new SeatMapPanel(shell.accounts(), null);
        setLayout(new BorderLayout());
        add(tabs, BorderLayout.CENTER);
        buildLabsTab();
        buildStudentsTab();
        buildReservationsTab();
        buildReportTab();
        refresh();
    }

    // ---------------------------------------------------------------- labs

    private void buildLabsTab() {
        JPanel panel = new JPanel(new BorderLayout(10, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        labList.setCellRenderer((list, value, index, isSelected, focus) -> {
            int reserved = reservations.getReservedSeatCount(value.getId());
            JLabel label = new JLabel(value.getId() + " - " + value.getName() + ": "
                    + value.getSeatCount() + " seats, " + reserved + " reserved");
            label.setOpaque(true);
            if (isSelected) {
                label.setBackground(new Color(0xDCEBFA));
            }
            return label;
        });
        labList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !syncing) {
                labSeatMap.showLab(labList.getSelectedValue());
            }
        });
        JScrollPane listScroll = new JScrollPane(labList);
        listScroll.setPreferredSize(new Dimension(420, 0));

        JPanel left = new JPanel(new BorderLayout(0, 6));
        JLabel title = new JLabel("Labs");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        left.add(title, BorderLayout.NORTH);
        left.add(listScroll, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new GridLayout(0, 1, 4, 4));
        JButton addLab = new JButton("Add a lab...");
        JButton rename = new JButton("Rename selected lab...");
        JButton remove = new JButton("Remove selected lab");
        JButton addSeats = new JButton("Add seats to selected lab...");
        JButton removeSeats = new JButton("Remove free seats at the end...");
        JButton weeklyBlock = new JButton("Add a weekly class block...");
        JButton emergency = new JButton("Emergency lab closure...");
        JButton strikes = new JButton("Reset a student's strikes...");
        JButton audit = new JButton("View the audit log");
        addLab.addActionListener(event -> addLabDialog());
        rename.addActionListener(event -> renameLabDialog());
        remove.addActionListener(event -> removeLab());
        addSeats.addActionListener(event -> addSeatsDialog());
        removeSeats.addActionListener(event -> removeSeatsDialog());
        weeklyBlock.addActionListener(event -> weeklyBlockDialog());
        emergency.addActionListener(event -> emergencyDialog());
        strikes.addActionListener(event -> resetStrikesDialog());
        audit.addActionListener(event -> auditDialog());
        buttons.add(addLab);
        buttons.add(rename);
        buttons.add(remove);
        buttons.add(addSeats);
        buttons.add(removeSeats);
        buttons.add(weeklyBlock);
        buttons.add(emergency);
        buttons.add(strikes);
        buttons.add(audit);
        left.add(buttons, BorderLayout.SOUTH);

        panel.add(left, BorderLayout.WEST);
        JPanel mapHolder = new JPanel(new BorderLayout());
        mapHolder.add(labSeatMap, BorderLayout.NORTH);
        mapHolder.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        panel.add(mapHolder, BorderLayout.CENTER);
        tabs.addTab("Labs", panel);
    }

    private Lab chosenLab() {
        Lab lab = labList.getSelectedValue();
        if (lab == null) {
            shell.flashError("Select a lab in the list first.");
        }
        return lab;
    }

    private void addLabDialog() {
        JTextField name = new JTextField(16);
        JSpinner seats = new JSpinner(new SpinnerNumberModel(10, 1, 100, 1));
        JPanel form = new JPanel(new GridLayout(0, 1, 4, 4));
        form.add(new JLabel("Lab name:"));
        form.add(name);
        form.add(new JLabel("Number of seats (1-100):"));
        form.add(seats);
        int choice = JOptionPane.showConfirmDialog(shell, form, "Add a lab",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            Lab lab = reservations.addLab(name.getText().trim(),
                    (Integer) seats.getValue());
            shell.persist();
            refresh();
            shell.flash("Lab " + lab.getId() + " added.");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void renameLabDialog() {
        Lab lab = chosenLab();
        if (lab == null) {
            return;
        }
        String name = JOptionPane.showInputDialog(shell, "New name for lab "
                + lab.getId() + ":", lab.getName());
        if (name == null) {
            return;
        }
        if (name.trim().isEmpty()) {
            shell.flashError("Enter a lab name.");
            return;
        }
        try {
            Lab renamed = reservations.renameLab(lab.getId(), name.trim());
            shell.persist();
            refresh();
            shell.flash("Lab " + renamed.getId() + " renamed to " + renamed.getName() + ".");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void removeLab() {
        Lab lab = chosenLab();
        if (lab == null) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(shell, "Remove lab "
                + lab.getId() + " - " + lab.getName() + "?", "Remove lab",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            if (reservations.removeLab(lab.getId())) {
                shell.persist();
                refresh();
                shell.flash("Lab " + lab.getId() + " removed.");
            } else {
                shell.flashError("The lab still has "
                        + reservations.getReservedSeatCount(lab.getId())
                        + " active booking(s). Cancel them first.");
            }
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void addSeatsDialog() {
        Lab lab = chosenLab();
        if (lab == null) {
            return;
        }
        Integer count = askNumber("Add seats", "How many seats to add to lab "
                + lab.getId() + ":", 1,
                Math.max(1, ReservationService.MAX_SEATS_PER_LAB - lab.getSeatCount()), 2);
        if (count == null) {
            return;
        }
        try {
            Lab updated = reservations.addSeats(lab.getId(), count);
            shell.persist();
            refresh();
            shell.flash("Lab " + updated.getId() + " now has " + updated.getSeatCount()
                    + " seats.");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void removeSeatsDialog() {
        Lab lab = chosenLab();
        if (lab == null) {
            return;
        }
        Integer count = askNumber("Remove seats", "How many seats to remove from lab "
                + lab.getId() + ":", 1, Math.max(1, lab.getSeatCount() - 1), 1);
        if (count == null) {
            return;
        }
        try {
            if (reservations.removeSeats(lab.getId(), count)) {
                shell.persist();
                refresh();
                shell.flash("Lab " + lab.getId() + " now has " + lab.getSeatCount()
                        + " seats.");
            } else {
                shell.flashError("Those seats include bookings. Cancel them first.");
            }
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void weeklyBlockDialog() {
        Lab lab = chosenLab();
        if (lab == null) {
            return;
        }
        String[] days = {"MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY",
            "SATURDAY", "SUNDAY"};
        JComboBox<String> dayBox = new JComboBox<>(days);
        JTextField reason = new JTextField("Class session", 18);
        JTextField from = new JTextField("8:00 AM", 8);
        JTextField to = new JTextField("10:00 AM", 8);
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 4));
        form.add(new JLabel("Lab:"));
        form.add(new JLabel(lab.getId() + " - " + lab.getName()));
        form.add(new JLabel("Weekday:"));
        form.add(dayBox);
        form.add(new JLabel("Start time (e.g. 8:00 AM):"));
        form.add(from);
        form.add(new JLabel("End time (e.g. 10:00 AM):"));
        form.add(to);
        form.add(new JLabel("Reason:"));
        form.add(reason);
        int choice = JOptionPane.showConfirmDialog(shell, form,
                "Weekly block", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            reservations.addRecurringBlock(lab.getId(), reason.getText().trim(),
                    java.time.DayOfWeek.valueOf((String) dayBox.getSelectedItem()),
                    TimeFormat.parse(from.getText().trim()),
                    TimeFormat.parse(to.getText().trim()));
            shell.persist();
            refresh();
            shell.flash("Weekly block saved for " + lab.getId() + ".");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void emergencyDialog() {
        Lab lab = chosenLab();
        if (lab == null) {
            return;
        }
        String reason = JOptionPane.showInputDialog(shell,
                "Emergency closure of " + lab.getId() + " - reason:", "Emergency closure",
                JOptionPane.WARNING_MESSAGE);
        if (reason == null || reason.trim().isEmpty()) {
            return;
        }
        reservations.addClosure(lab.getId(), reason.trim(),
                java.time.Instant.now(), java.time.Instant.now().plusSeconds(86_400L));
        shell.persist();
        refresh();
        shell.flash(lab.getId() + " is closed for 24 hours; conflicting bookings were"
                + " cancelled without penalty.");
    }

    private void resetStrikesDialog() {
        String id = JOptionPane.showInputDialog(shell,
                "Reset the no-show strikes of student ID:", "Reset strikes",
                JOptionPane.QUESTION_MESSAGE);
        if (id == null || id.trim().isEmpty()) {
            return;
        }
        reservations.waiveStrikes(id.trim());
        shell.persist();
        refresh();
        shell.flash("Strikes reset for " + id.trim() + ".");
    }

    private void auditDialog() {
        StringBuilder text = new StringBuilder();
        var entries = reservations.getAuditTrail();
        int first = Math.max(0, entries.size() - 40);
        for (int index = first; index < entries.size(); index++) {
            var entry = entries.get(index);
            text.append(java.time.LocalDateTime.ofInstant(
                            java.time.Instant.ofEpochMilli(entry.atMs()),
                            java.time.ZoneId.systemDefault()))
                    .append("  ").append(entry.actor()).append(' ')
                    .append(entry.action()).append(": ").append(entry.detail()).append('\n');
        }
        javax.swing.JTextArea area = new javax.swing.JTextArea(text.toString(), 20, 60);
        area.setEditable(false);
        JOptionPane.showMessageDialog(shell, new javax.swing.JScrollPane(area),
                "Audit log (latest 40)", JOptionPane.PLAIN_MESSAGE);
    }

    private Integer askNumber(String title, String text, int min, int max, int initial) {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.add(new JLabel(text), BorderLayout.NORTH);
        panel.add(new JSpinner(new SpinnerNumberModel(initial, min, max, 1)),
                BorderLayout.CENTER);
        int choice = JOptionPane.showConfirmDialog(shell, panel, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return null;
        }
        java.awt.Component spinner = panel.getComponent(1);
        return (Integer) ((JSpinner) spinner).getValue();
    }

    // ------------------------------------------------------------- students

    private void buildStudentsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        JPanel searchRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        searchRow.add(new JLabel("Search by student ID or name:"));
        searchRow.add(searchField);
        JButton search = new JButton("Search");
        JButton clear = new JButton("Show all");
        search.addActionListener(event -> refreshStudents(searchField.getText().trim()));
        clear.addActionListener(event -> {
            searchField.setText("");
            refreshStudents("");
        });
        searchRow.add(search);
        searchRow.add(clear);
        panel.add(searchRow, BorderLayout.NORTH);

        studentTable.setRowHeight(22);
        panel.add(new JScrollPane(studentTable), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        JButton register = new JButton("Register student...");
        JButton deactivate = new JButton("Deactivate");
        JButton reactivate = new JButton("Reactivate");
        JButton reset = new JButton("Reset password...");
        JButton viewReservations = new JButton("View reservations");
        register.addActionListener(event -> registerStudentDialog());
        deactivate.addActionListener(event -> setStudentActive(false));
        reactivate.addActionListener(event -> setStudentActive(true));
        reset.addActionListener(event -> resetPasswordDialog());
        viewReservations.addActionListener(event -> viewStudentReservations());
        buttons.add(register);
        buttons.add(deactivate);
        buttons.add(reactivate);
        buttons.add(reset);
        buttons.add(viewReservations);
        panel.add(buttons, BorderLayout.SOUTH);
        tabs.addTab("Student accounts", panel);
    }

    private String chosenStudentId(String action) {
        int row = studentTable.getSelectedRow();
        if (row < 0) {
            shell.flashError("Select a student in the table first.");
            return null;
        }
        return (String) studentModel.getValueAt(row, 0);
    }

    private void registerStudentDialog() {
        JTextField id = new JTextField(14);
        JTextField name = new JTextField(14);
        JPasswordField password = new JPasswordField(14);
        JPanel form = new JPanel(new GridLayout(0, 1, 4, 4));
        form.add(new JLabel("Student ID:"));
        form.add(id);
        form.add(new JLabel("Student name:"));
        form.add(name);
        form.add(new JLabel("Password (at least 8 characters, letters and digits):"));
        form.add(password);
        int choice = JOptionPane.showConfirmDialog(shell, form, "Register a student",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            accounts().registerStudent(id.getText().trim(), name.getText().trim(),
                    password.getPassword());
            shell.persist();
            refresh();
            shell.flash("Student account " + id.getText().trim() + " created.");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private AccountService accounts() {
        return shell.accounts();
    }

    private void setStudentActive(boolean active) {
        String id = chosenStudentId(active ? "reactivate" : "deactivate");
        if (id == null) {
            return;
        }
        try {
            if (active) {
                if (accounts().activateStudent(id)) {
                    shell.persist();
                    refresh();
                    shell.flash("Student " + id + " activated.");
                } else {
                    shell.flashError("That student is already active.");
                }
                return;
            }
            int held = reservations.getReservationCount(id);
            int choice = JOptionPane.showConfirmDialog(shell, "Deactivate student " + id
                    + "? " + held + " reservation(s) will be cancelled.", "Deactivate student",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) {
                return;
            }
            if (accounts().deactivateStudent(id)) {
                reservations.cancelAllForStudent(id);
                shell.persist();
                refresh();
                shell.flash("Student " + id + " deactivated; " + held
                        + " reservation(s) cancelled.");
            } else {
                shell.flashError("That student is already inactive.");
            }
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void resetPasswordDialog() {
        String id = chosenStudentId("reset the password of");
        if (id == null) {
            return;
        }
        JPasswordField password = new JPasswordField(14);
        int choice = JOptionPane.showConfirmDialog(shell, password,
                "New password for " + id + " (at least 8 characters, letters and digits):",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            accounts().resetPassword(id, password.getPassword());
            shell.persist();
            shell.flash("Password of " + id + " reset. Tell the student the new password.");
        } catch (IllegalArgumentException exception) {
            shell.flashError(exception.getMessage());
        }
    }

    private void viewStudentReservations() {
        String id = chosenStudentId("view the reservations of");
        if (id == null) {
            return;
        }
        User user = accounts().findById(id);
        if (!(user instanceof Student student)) {
            shell.flashError("That student was not found.");
            return;
        }
        List<ReservationService.ReservationView> found =
                reservations.findReservationsFor(student.getId());
        StringBuilder text = new StringBuilder(student.getName() + " (" + student.getId()
                + "):\n");
        if (found.isEmpty()) {
            text.append("  no reservations\n");
        } else {
            for (ReservationService.ReservationView view : found) {
                text.append("  ").append(view.describe()).append('\n');
            }
        }
        JTextArea area = new JTextArea(text.toString(), 10, 44);
        area.setEditable(false);
        JOptionPane.showMessageDialog(shell, new JScrollPane(area),
                "Reservations of " + student.getId(), JOptionPane.PLAIN_MESSAGE);
    }

    // ---------------------------------------------------------- reservations

    private void buildReservationsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        top.add(new JLabel("Lab:"));
        top.add(cancelLabBox);
        cancelLabBox.setRenderer((list, value, index, isSelected, focus) -> {
            JLabel label = new JLabel(value == null ? "(no labs yet)"
                    : value.getId() + " - " + value.getName());
            label.setOpaque(true);
            if (isSelected) {
                label.setBackground(new Color(0xDCEBFA));
            }
            return label;
        });
        panel.add(top, BorderLayout.NORTH);
        JPanel cancelHolder = new JPanel(new BorderLayout());
        cancelHolder.add(cancelMap, BorderLayout.NORTH);
        panel.add(cancelHolder, BorderLayout.CENTER);
        cancelMap.setSeatListener((lab, seat) -> {
            if (seat.isReserved()) {
                User owner = accounts().findById(seat.getStudentId());
                String who = owner == null ? "unknown" : owner.getName();
                StringBuilder hint = new StringBuilder("Seat " + seat.getNumber()
                        + " is reserved by " + who + " (" + seat.getStudentId() + ").");
                reservations.getBookings().stream()
                        .filter(booking -> booking.isActive()
                                && booking.holdsSeat(lab.getId(), seat.getNumber()))
                        .findFirst()
                        .ifPresent(booking -> hint.append(" Booking: ")
                                .append(reservations.describeBooking(booking)));
                setTabHint(hint.toString());
            } else {
                setTabHint("Seat " + seat.getNumber() + " is free.");
            }
        });
        JButton cancel = new JButton("Cancel this reservation");
        cancel.addActionListener(event -> cancelAny());
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        bottom.add(cancel);
        bottom.add(reservationHint);
        panel.add(bottom, BorderLayout.SOUTH);
        cancelLabBox.addActionListener(event -> {
            if (!syncing) {
                cancelMap.showLab((Lab) cancelLabBox.getSelectedItem());
            }
        });
        tabs.addTab("Reservations", panel);
    }

    private JLabel reservationHint = new JLabel(" ");

    private void setTabHint(String text) {
        reservationHint.setText(text);
    }

    private void cancelAny() {
        Seat seat = cancelMap.getSelectedSeat();
        Lab lab = cancelMap.getLab();
        if (lab == null || seat == null) {
            shell.flashError("Click a seat in the map first.");
            return;
        }
        if (reservations.cancelAnyReservation(lab.getId(), seat.getNumber())) {
            shell.persist();
            refresh();
            shell.flash("Reservation cancelled for " + lab.getName() + ", seat "
                    + seat.getNumber() + ".");
        } else {
            shell.flashError("That seat has no reservation.");
        }
    }

    // ---------------------------------------------------------------- report

    private void buildReportTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        reportArea.setEditable(false);
        reportArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        panel.add(new JScrollPane(reportArea), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        JButton refresh = new JButton("Refresh");
        JButton save = new JButton("Save to a file...");
        JButton csv = new JButton("Bookings as CSV...");
        JButton ics = new JButton("Booking to calendar (.ics)...");
        refresh.addActionListener(event -> refreshReport());
        save.addActionListener(event -> saveReport());
        csv.addActionListener(event -> exportCsvDialog());
        ics.addActionListener(event -> exportIcsDialog());
        buttons.add(refresh);
        buttons.add(save);
        buttons.add(csv);
        buttons.add(ics);
        panel.add(buttons, BorderLayout.SOUTH);
        tabs.addTab("Usage report", panel);
    }

    private void refreshReport() {
        reportArea.setText(ReportService.usageReportText(accounts(), reservations));
        reportArea.setCaretPosition(0);
    }

    private void exportCsvDialog() {
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser(
                Path.of("reports").toFile());
        chooser.setSelectedFile(Path.of("bookings.csv").toFile());
        if (chooser.showSaveDialog(shell) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            java.nio.file.Files.writeString(chooser.getSelectedFile().toPath(),
                    com.group9.labseat.export.CsvExporter.bookingsCsv(reservations),
                    java.nio.charset.StandardCharsets.UTF_8);
            shell.flash("Bookings exported to " + chooser.getSelectedFile() + ".");
        } catch (java.io.IOException exception) {
            shell.flashError("The export failed: " + exception.getMessage());
        }
    }

    private void exportIcsDialog() {
        String value = JOptionPane.showInputDialog(shell,
                "Booking id (from the Reservations tab):", "Calendar export",
                JOptionPane.QUESTION_MESSAGE);
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        com.group9.labseat.Booking booking = null;
        for (com.group9.labseat.Booking candidate : reservations.getBookings()) {
            if (candidate.getId() == Long.parseLong(value.trim())) {
                booking = candidate;
                break;
            }
        }
        if (booking == null) {
            shell.flashError("That booking was not found.");
            return;
        }
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser(
                Path.of("reports").toFile());
        chooser.setSelectedFile(Path.of("booking-" + booking.getId() + ".ics").toFile());
        if (chooser.showSaveDialog(shell) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        try {
            java.nio.file.Files.writeString(chooser.getSelectedFile().toPath(),
                    com.group9.labseat.export.IcsExporter.forBooking(booking,
                            reservations.findLab(booking.getLabId())),
                    java.nio.charset.StandardCharsets.UTF_8);
            shell.flash("Calendar file saved to " + chooser.getSelectedFile() + ".");
        } catch (java.io.IOException exception) {
            shell.flashError("The export failed: " + exception.getMessage());
        }
    }

    private void saveReport() {
        JFileChooser chooser = new JFileChooser(Path.of("reports").toFile());
        chooser.setSelectedFile(Path.of("usage-report.txt").toFile());
        int choice = chooser.showSaveDialog(shell);
        if (choice != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, ReportService.usageReportText(accounts(), reservations),
                    StandardCharsets.UTF_8);
            shell.flash("Usage report saved to " + target + ".");
        } catch (java.io.IOException exception) {
            shell.flashError("The report could not be saved: " + exception.getMessage());
        }
    }

    // --------------------------------------------------------------- refresh

    void showTab(int index) {
        tabs.setSelectedIndex(index);
    }

    void refresh() {
        syncing = true;

        Lab keepLab = labList.getSelectedValue();
        labModel.clear();
        for (Lab lab : reservations.getLabs()) {
            labModel.addElement(lab);
        }
        boolean restored = false;
        if (keepLab != null) {
            for (int index = 0; index < labModel.size(); index++) {
                if (labModel.get(index).getId().equals(keepLab.getId())) {
                    labList.setSelectedIndex(index);
                    restored = true;
                    break;
                }
            }
        }
        if (!restored && !labModel.isEmpty()) {
            labList.setSelectedIndex(0);
        }
        labSeatMap.showLab(labList.getSelectedValue());

        Object keep = cancelLabBox.getSelectedItem();
        cancelLabBox.removeAllItems();
        for (Lab lab : reservations.getLabs()) {
            cancelLabBox.addItem(lab);
        }
        if (keep != null) {
            for (int index = 0; index < cancelLabBox.getItemCount(); index++) {
                if (cancelLabBox.getItemAt(index).getId().equals(((Lab) keep).getId())) {
                    cancelLabBox.setSelectedIndex(index);
                    break;
                }
            }
        }
        cancelMap.showLab((Lab) cancelLabBox.getSelectedItem());

        refreshStudents(searchField.getText().trim());
        refreshReport();
        syncing = false;
    }

    private void refreshStudents(String query) {
        studentModel.setRowCount(0);
        List<User> students = query.isEmpty()
                ? accounts().getUsers()
                : accounts().searchStudents(query);
        for (User user : students) {
            if (user instanceof Student student) {
                studentModel.addRow(new Object[]{student.getId(), student.getName(),
                        reservations.getReservationCount(student.getId()),
                        student.isActive() ? "active" : "inactive"});
            }
        }
    }
}
