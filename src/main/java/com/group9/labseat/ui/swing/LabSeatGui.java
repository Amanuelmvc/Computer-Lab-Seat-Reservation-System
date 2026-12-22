package com.group9.labseat.ui.swing;

import com.group9.labseat.*;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Arrays;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * Desktop (Swing) front end of the Computer Lab Seat Reservation System.
 * It reuses the same AccountService, ReservationService and DataStore classes
 * as the console program, so both front ends work on the same data file.
 */
public class LabSeatGui extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final String LOGIN_CARD = "login";
    private static final String WORK_CARD = "workspace";

    private final transient AccountService accounts;
    private final transient ReservationService reservations;
    private final transient DataStore dataStore;

    private final CardLayout cards = new CardLayout();
    private final JPanel cardHost = new JPanel(cards);
    private final JLabel statusLabel = new JLabel(" ");
    private final JPanel workspaceHost = new JPanel(new BorderLayout());

    private JTextField loginId;
    private JPasswordField loginPassword;
    private JTextField registerName;
    private transient User currentUser;

    public static void main(String[] args) {
        Persistence.Handle handle = openHandle(args);
        SwingUtilities.invokeLater(() -> {
            try {
                LabSeatGui gui = new LabSeatGui(handle);
                gui.setVisible(true);
                gui.showFirstAdminIfNeeded();
                gui.startBackgroundScheduler();
            } catch (IOException exception) {
                JOptionPane.showMessageDialog(null, "Could not load the saved data: "
                        + exception.getMessage(), "Startup error", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }

    LabSeatGui(Path dataFile) throws IOException {
        this(Persistence.Handle.forText(dataFile));
    }

    /** A ".txt" argument selects the legacy text file; anything else is a data folder. */
    static Persistence.Handle openHandle(String[] args) {
        if (args.length > 0) {
            Path given = Path.of(args[0]);
            if (given.getFileName() != null
                    && given.getFileName().toString().endsWith(".txt")) {
                return Persistence.Handle.forText(given);
            }
            return Persistence.open(given, given.resolve("computer-lab-data.txt"));
        }
        Path dataDir = Path.of("data");
        return Persistence.open(dataDir, dataDir.resolve("computer-lab-data.txt"));
    }

    LabSeatGui(Persistence.Handle handle) throws IOException {
        super("Computer Lab Seat Reservation");
        if (handle.isEmbedded()) {
            accounts = new AccountService(Clock.systemUTC(), handle.embedded());
            reservations = new ReservationService(Clock.systemUTC(), handle.embedded(),
                    handle.embedded());
            try {
                accounts.loadFrom(handle.embedded());
                reservations.loadFrom(handle.embedded(), handle.embedded());
            } catch (IOException exception) {
                throw exception;
            } catch (Exception exception) {
                throw new IOException("Could not read the saved data: "
                        + exception.getMessage(), exception);
            }
            dataStore = null;
        } else {
            accounts = new AccountService();
            reservations = new ReservationService();
            dataStore = new DataStore(handle.textFile());
            dataStore.load(accounts, reservations);
        }
        Bootstrap.ensureDefaultLab(accounts, reservations, this::persist);

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setPreferredSize(new Dimension(1020, 660));
        cardHost.add(buildLoginCard(), LOGIN_CARD);
        cardHost.add(workspaceHost, WORK_CARD);
        add(cardHost, BorderLayout.CENTER);
        statusLabel.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        add(statusLabel, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(null);
    }

    AccountService accounts() {
        return accounts;
    }

    ReservationService reservations() {
        return reservations;
    }

    void persist() {
        if (dataStore == null) {
            return; // embedded-store mode already persisted every change as it happened
        }
        try {
            dataStore.save(accounts, reservations);
        } catch (IOException exception) {
            flashError("Could not save the data: " + exception.getMessage());
        }
    }

    void flash(String message) {
        statusLabel.setForeground(new Color(0x1B5E20));
        statusLabel.setText(message);
    }

    void flashError(String message) {
        statusLabel.setForeground(new Color(0xB71C1C));
        statusLabel.setText(message);
    }

    // ---------------------------------------------------------------- login

    private JComponent buildLoginCard() {
        JPanel panel = new JPanel(new GridBagLayout());
        // Centered column of controls.
        JPanel box = new JPanel();
        box.setLayout(new javax.swing.BoxLayout(box, javax.swing.BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JLabel title = new JLabel("Computer Lab Seat Reservation", JLabel.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        title.setAlignmentX(JComponent.CENTER_ALIGNMENT);
        box.add(title);
        box.add(new JLabel(" "));

        loginId = new JTextField(16);
        loginPassword = new JPasswordField(16);
        registerName = new JTextField(16);
        box.add(aligned(fieldRow("ID:", loginId)));
        box.add(aligned(fieldRow("Name (for registration):", registerName)));
        box.add(aligned(fieldRow("Password:", loginPassword)));
        box.add(new JLabel(" "));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        JButton login = new JButton("Log in");
        JButton register = new JButton("Register as student");
        login.addActionListener(event -> logIn());
        register.addActionListener(event -> registerStudent());
        buttons.add(login);
        buttons.add(register);
        buttons.setAlignmentX(JComponent.CENTER_ALIGNMENT);
        box.add(buttons);

        JLabel hint = new JLabel("<html>The first start needs one administrator account."
                + "<br>Students register here and then log in.</html>");
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 11f));
        hint.setForeground(new Color(0x555555));
        hint.setAlignmentX(JComponent.CENTER_ALIGNMENT);
        box.add(hint);

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.weightx = 1.0;
        constraints.weighty = 1.0;
        constraints.anchor = GridBagConstraints.CENTER;
        panel.add(box, constraints);
        return panel;
    }

    private JPanel fieldRow(String label, JComponent field) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JLabel text = new JLabel(label, JLabel.RIGHT);
        text.setPreferredSize(new Dimension(185, 22));
        row.add(text);
        row.add(field);
        return row;
    }

    private JComponent aligned(JComponent inner) {
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        holder.add(inner);
        return holder;
    }

    private void logIn() {
        String id = loginId.getText().trim();
        char[] password = loginPassword.getPassword();
        LoginResult result = accounts.login(id, password);
        if (result.isSuccess()) {
            flash("Welcome, " + result.getUser().getName() + ".");
            openWorkspace(result.getUser());
        } else if (result.getStatus() == LoginResult.Status.INACTIVE_ACCOUNT) {
            flashError("This account is deactivated. Ask an administrator to reactivate it.");
        } else {
            flashError("ID or password is not correct.");
        }
    }

    private void registerStudent() {
        try {
            accounts.registerStudent(loginId.getText().trim(),
                    registerName.getText().trim(), loginPassword.getPassword());
            persist();
            flash("Student account " + loginId.getText().trim()
                    + " created. You can log in now.");
            registerName.setText("");
            loginPassword.setText("");
        } catch (IllegalArgumentException exception) {
            flashError(exception.getMessage());
        }
    }

    void openWorkspace(User user) {
        currentUser = user;
        workspaceHost.removeAll();

        JPanel header = new JPanel(new BorderLayout());
        header.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        String role = user instanceof Admin ? "administrator" : "student";
        JLabel welcome = new JLabel("Signed in as " + user.getName()
                + " (" + user.getId() + ") - " + role);
        welcome.setFont(welcome.getFont().deriveFont(Font.BOLD, 14f));
        header.add(welcome, BorderLayout.WEST);
        JButton logout = new JButton("Log out");
        logout.addActionListener(event -> logOut());
        header.add(logout, BorderLayout.EAST);

        workspaceHost.add(header, BorderLayout.NORTH);
        JComponent workspace = user instanceof Admin
                ? new AdminPanel(this, (Admin) user)
                : new StudentPanel(this, (Student) user);
        workspaceHost.add(workspace, BorderLayout.CENTER);
        workspaceHost.revalidate();
        workspaceHost.repaint();
        cards.show(cardHost, WORK_CARD);
    }

    private void logOut() {
        currentUser = null;
        loginPassword.setText("");
        registerName.setText("");
        flash(" ");
        cards.show(cardHost, LOGIN_CARD);
    }

    // ------------------------------------------------------------ dialogs

    void changePasswordDialog(User user) {
        JPasswordField current = new JPasswordField(14);
        JPasswordField changed = new JPasswordField(14);
        JPasswordField repeated = new JPasswordField(14);
        JPanel form = new JPanel(new GridLayout(0, 1, 4, 4));
        form.add(new JLabel("Current password:"));
        form.add(current);
        form.add(new JLabel("New password (at least 8 characters, letters and digits):"));
        form.add(changed);
        form.add(new JLabel("Repeat the new password:"));
        form.add(repeated);
        int choice = JOptionPane.showConfirmDialog(this, form, "Change password",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        if (!Arrays.equals(changed.getPassword(), repeated.getPassword())) {
            flashError("The new passwords do not match.");
            return;
        }
        try {
            accounts.changePassword(user.getId(), current.getPassword(),
                    changed.getPassword());
            persist();
            flash("Password changed.");
        } catch (IllegalArgumentException exception) {
            flashError(exception.getMessage());
        } finally {
            Arrays.fill(current.getPassword(), '\0');
            Arrays.fill(changed.getPassword(), '\0');
            Arrays.fill(repeated.getPassword(), '\0');
        }
    }

    void showFirstAdminIfNeeded() {
        if (accounts.hasAdmin()) {
            return;
        }
        while (!accounts.hasAdmin()) {
            JTextField id = new JTextField(14);
            JTextField name = new JTextField(14);
            JPasswordField password = new JPasswordField(14);
            JPanel form = new JPanel(new GridLayout(0, 1, 4, 4));
            form.add(new JLabel("First start: create the administrator account."));
            form.add(labeled("Administrator ID:", id));
            form.add(labeled("Administrator name:", name));
            form.add(labeled("Password (at least 8 characters, letters and digits):", password));
            int choice = JOptionPane.showConfirmDialog(this, form,
                    "Create the administrator", JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) {
                JOptionPane.showMessageDialog(this,
                        "An administrator account is required before the program can be used.",
                        "Administrator required", JOptionPane.WARNING_MESSAGE);
                System.exit(0);
            }
            try {
                accounts.createAdmin(id.getText().trim(), name.getText().trim(),
                        password.getPassword());
                persist();
                flash("Administrator account created. You can log in now.");
            } catch (IllegalArgumentException exception) {
                JOptionPane.showMessageDialog(this, exception.getMessage(),
                        "Could not create the account", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    private JPanel labeled(String text, JComponent field) {
        JPanel row = new JPanel(new GridLayout(1, 2, 6, 4));
        row.add(new JLabel(text));
        row.add(field);
        return row;
    }

    User currentUser() {
        return currentUser;
    }

    /** Starts the periodic pass that releases no-shows and completes ended slots. */
    public void startBackgroundScheduler() {
        if (scheduler == null) {
            scheduler = new Scheduler(reservations, 30);
        }
    }

    private transient Scheduler scheduler;
}
