package com.group9.labseat;


import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

public class AccountService {

    private static final int RECOVERY_CODE_COUNT = 8;
    private static final String RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final List<User> users = new ArrayList<>();
    private final LoginThrottle throttle;

    public AccountService() {
        this(Clock.systemUTC());
    }

    public AccountService(Clock clock) {
        this.throttle = new LoginThrottle(clock);
    }

    public Student registerStudent(String id, String name, char[] password) {
        try {
            validateNewUser(id, name, password);
            Student student = new Student(id.trim(), name.trim(), PasswordHasher.hash(password));
            users.add(student);
            return student;
        } finally {
            clear(password);
        }
    }

    public Admin createAdmin(String id, String name, char[] password) {
        try {
            validateNewUser(id, name, password);
            Admin admin = new Admin(id.trim(), name.trim(), PasswordHasher.hash(password));
            users.add(admin);
            return admin;
        } finally {
            clear(password);
        }
    }

    public User authenticate(String id, char[] password) {
        LoginResult result = login(id, password);
        return result.isSuccess() ? result.getUser() : null;
    }

    public LoginResult login(String id, char[] password) {
        try {
            String key = id == null ? "" : id.trim().toLowerCase();
            long lockedFor = throttle.remainingLockSeconds(key);
            if (lockedFor > 0) {
                return LoginResult.locked(lockedFor);
            }
            User user = findById(id);
            if (user == null) {
                throttle.onFailure(key);
                return LoginResult.unknownId();
            }
            if (!PasswordHasher.matches(password, user.getCredentialHash())) {
                throttle.onFailure(key);
                return LoginResult.wrongPassword();
            }
            if (!user.isActive()) {
                return LoginResult.inactiveAccount(user);
            }
            throttle.onSuccess(key);
            if (PasswordHasher.needsRehash(user.getCredentialHash())) {
                user.setCredentialHash(PasswordHasher.hash(password));
            }
            return LoginResult.success(user);
        } finally {
            clear(password);
        }
    }

    public boolean deactivateStudent(String id) {
        Student student = requireStudent(id);
        if (!student.isActive()) {
            return false;
        }
        student.setActive(false);
        return true;
    }

    public boolean activateStudent(String id) {
        Student student = requireStudent(id);
        if (student.isActive()) {
            return false;
        }
        student.setActive(true);
        return true;
    }

    public int activeAdminCount() {
        int count = 0;
        for (User user : users) {
            if (user instanceof Admin && user.isActive()) {
                count++;
            }
        }
        return count;
    }

    public void activateAdmin(String id) {
        requireAdmin(id).setActive(true);
    }

    /** Refuses to deactivate the last active administrator. */
    public void deactivateAdmin(String id) {
        Admin admin = requireAdmin(id);
        if (admin.isActive() && activeAdminCount() <= 1) {
            throw new IllegalArgumentException(
                    "At least one active administrator must remain.");
        }
        admin.setActive(false);
    }

    /** Replaces any previous recovery codes; the plain codes are shown exactly once. */
    public List<String> generateRecoveryCodes(String id) {
        User user = requireUser(id);
        List<String> plain = new ArrayList<>();
        List<String> hashes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            StringBuilder code = new StringBuilder(10);
            for (int j = 0; j < 10; j++) {
                code.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
            }
            String value = code.toString();
            plain.add(value);
            hashes.add(sha256Hex(value));
        }
        user.setRecoveryCodeHashes(hashes);
        return plain;
    }

    /** Consumes one recovery code; the caller must then prompt a password change. */
    public boolean useRecoveryCode(String id, String code) {
        if (code == null || code.trim().isEmpty()) {
            return false;
        }
        User user = requireUser(id);
        String hash = sha256Hex(code.trim().toUpperCase());
        List<String> hashes = new ArrayList<>(user.getRecoveryCodeHashes());
        if (!hashes.remove(hash)) {
            return false;
        }
        user.setRecoveryCodeHashes(hashes);
        user.setMustChangePassword(true);
        throttle.onSuccess(id == null ? "" : id.trim().toLowerCase());
        return true;
    }

    public void resetPassword(String id, char[] newPassword) {
        try {
            Student student = requireStudent(id);
            PasswordPolicy.validate(newPassword);
            student.setCredentialHash(PasswordHasher.hash(newPassword));
            student.setMustChangePassword(true);
        } finally {
            clear(newPassword);
        }
    }

    public void changePassword(String id, char[] currentPassword, char[] newPassword) {
        try {
            User user = requireUser(id);
            if (currentPassword == null || newPassword == null) {
                throw new IllegalArgumentException("Enter the current and the new password.");
            }
            if (Arrays.equals(currentPassword, newPassword)) {
                throw new IllegalArgumentException(
                        "The new password must be different from the current password.");
            }
            if (!PasswordHasher.matches(currentPassword, user.getCredentialHash())) {
                throw new IllegalArgumentException("The current password is not correct.");
            }
            PasswordPolicy.validate(newPassword);
            user.setCredentialHash(PasswordHasher.hash(newPassword));
            user.setMustChangePassword(false);
        } finally {
            clear(currentPassword);
            clear(newPassword);
        }
    }

    public User findById(String id) {
        if (id == null) {
            return null;
        }
        for (User user : users) {
            if (user.getId().equalsIgnoreCase(id.trim())) {
                return user;
            }
        }
        return null;
    }

    public List<User> getUsers() {
        return Collections.unmodifiableList(users);
    }

    public List<User> searchStudents(String query) {
        List<User> matches = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) {
            return matches;
        }
        String needle = query.trim().toLowerCase();
        for (User user : users) {
            if (user instanceof Student
                    && (user.getId().toLowerCase().contains(needle)
                        || user.getName().toLowerCase().contains(needle))) {
                matches.add(user);
            }
        }
        return matches;
    }

    public boolean hasAdmin() {
        for (User user : users) {
            if (user instanceof Admin) {
                return true;
            }
        }
        return false;
    }

    void loadUser(String role, String id, String name, String credentialHash, boolean active) {
        loadUser(role, id, name, credentialHash, active, false, List.of());
    }

    void loadUser(String role, String id, String name, String credentialHash, boolean active,
            boolean mustChangePassword, List<String> recoveryCodeHashes) {
        if (id == null || id.trim().isEmpty() || id.trim().length() > 32
                || name == null || name.trim().isEmpty() || name.trim().length() > 60
                || !PasswordHasher.isValidHash(credentialHash) || findById(id) != null) {
            throw new IllegalArgumentException("Invalid or duplicate account.");
        }
        User user;
        if ("STUDENT".equals(role)) {
            user = new Student(id, name, credentialHash);
        } else if ("ADMIN".equals(role)) {
            user = new Admin(id, name, credentialHash);
        } else {
            throw new IllegalArgumentException("Invalid account role.");
        }
        user.setActive(active);
        user.setMustChangePassword(mustChangePassword);
        user.setRecoveryCodeHashes(recoveryCodeHashes);
        users.add(user);
    }

    private User requireUser(String id) {
        User user = findById(id);
        if (user == null) {
            throw new IllegalArgumentException("That account was not found.");
        }
        return user;
    }

    private Student requireStudent(String id) {
        User user = findById(id);
        if (!(user instanceof Student)) {
            throw new IllegalArgumentException("That student was not found.");
        }
        return (Student) user;
    }

    private Admin requireAdmin(String id) {
        User user = findById(id);
        if (!(user instanceof Admin)) {
            throw new IllegalArgumentException("That administrator was not found.");
        }
        return (Admin) user;
    }

    private void validateNewUser(String id, String name, char[] password) {
        if (id == null || id.trim().isEmpty() || name == null || name.trim().isEmpty()
                || password == null) {
            throw new IllegalArgumentException("ID, name and password are required.");
        }
        if (id.trim().length() > 32) {
            throw new IllegalArgumentException("Use at most 32 characters for the ID.");
        }
        if (name.trim().length() > 60) {
            throw new IllegalArgumentException("Use at most 60 characters for the name.");
        }
        PasswordPolicy.validate(password);
        if (findById(id) != null) {
            throw new IllegalArgumentException("That ID is already in use.");
        }
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    private void clear(char[] password) {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }
}
