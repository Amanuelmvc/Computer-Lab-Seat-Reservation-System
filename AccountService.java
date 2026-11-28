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
        try {
            User user = findById(id);
            if (user == null || !PasswordHasher.matches(password, user.getCredentialHash())) {
                return null;
            }
            return user;
        } finally {
            clear(password);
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

    public boolean hasAdmin() {
        for (User user : users) {
            if (user instanceof Admin) {
                return true;
            }
        }
        return false;
    }

    void loadUser(String role, String id, String name, String credentialHash) {
        if (id == null || id.trim().isEmpty() || name == null || name.trim().isEmpty()
                || !PasswordHasher.isValidHash(credentialHash) || findById(id) != null) {
            throw new IllegalArgumentException("Invalid or duplicate account.");
        }
        if ("STUDENT".equals(role)) {
            users.add(new Student(id, name, credentialHash));
        } else if ("ADMIN".equals(role) && !hasAdmin()) {
            users.add(new Admin(id, name, credentialHash));
        } else {
            throw new IllegalArgumentException("Invalid account role.");
        }
    }

    private void validateNewUser(String id, String name, char[] password) {
        if (id == null || id.trim().isEmpty() || name == null || name.trim().isEmpty()
                || password == null || password.length < 6) {
            throw new IllegalArgumentException(
                    "ID and name are required; password must be at least 6 characters.");
        }
        if (findById(id) != null) {
            throw new IllegalArgumentException("That ID is already in use.");
        }
    }

    private void clear(char[] password) {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }
}
