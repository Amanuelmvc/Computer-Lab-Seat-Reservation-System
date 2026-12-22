package com.group9.labseat;


import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AccountService {
    private final List<User> users = new ArrayList<>();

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
            if (hasAdmin()) {
                throw new IllegalStateException("An administrator already exists.");
            }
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
            User user = findById(id);
            if (user == null) {
                return LoginResult.unknownId();
            }
            if (!PasswordHasher.matches(password, user.getCredentialHash())) {
                return LoginResult.wrongPassword();
            }
            if (!user.isActive()) {
                return LoginResult.inactiveAccount(user);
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

    public void resetPassword(String id, char[] newPassword) {
        try {
            Student student = requireStudent(id);
            if (newPassword == null || newPassword.length < 6) {
                throw new IllegalArgumentException(
                        "The password must be at least 6 characters.");
            }
            if (!usesLettersAndDigits(newPassword)) {
                throw new IllegalArgumentException(
                        "The password must contain letters and digits.");
            }
            student.setCredentialHash(PasswordHasher.hash(newPassword));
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
            if (newPassword.length < 6) {
                throw new IllegalArgumentException(
                        "The new password must be at least 6 characters.");
            }
            if (!usesLettersAndDigits(newPassword)) {
                throw new IllegalArgumentException(
                        "The new password must contain letters and digits.");
            }
            user.setCredentialHash(PasswordHasher.hash(newPassword));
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
        if (id == null || id.trim().isEmpty() || id.trim().length() > 32
                || name == null || name.trim().isEmpty() || name.trim().length() > 60
                || !PasswordHasher.isValidHash(credentialHash) || findById(id) != null) {
            throw new IllegalArgumentException("Invalid or duplicate account.");
        }
        if ("STUDENT".equals(role)) {
            Student student = new Student(id, name, credentialHash);
            student.setActive(active);
            users.add(student);
        } else if ("ADMIN".equals(role) && !hasAdmin()) {
            users.add(new Admin(id, name, credentialHash));
        } else {
            throw new IllegalArgumentException("Invalid account role.");
        }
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

    private void validateNewUser(String id, String name, char[] password) {
        if (id == null || id.trim().isEmpty() || name == null || name.trim().isEmpty()
                || password == null || password.length < 6) {
            throw new IllegalArgumentException(
                    "ID and name are required; password must be at least 6 characters.");
        }
        if (id.trim().length() > 32) {
            throw new IllegalArgumentException("Use at most 32 characters for the ID.");
        }
        if (name.trim().length() > 60) {
            throw new IllegalArgumentException("Use at most 60 characters for the name.");
        }
        if (!usesLettersAndDigits(password)) {
            throw new IllegalArgumentException(
                    "The password must contain letters and digits.");
        }
        if (findById(id) != null) {
            throw new IllegalArgumentException("That ID is already in use.");
        }
    }

    private boolean usesLettersAndDigits(char[] password) {
        boolean letter = false;
        boolean digit = false;
        for (char character : password) {
            if (Character.isLetter(character)) {
                letter = true;
            }
            if (Character.isDigit(character)) {
                digit = true;
            }
        }
        return letter && digit;
    }

    private void clear(char[] password) {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }
}
