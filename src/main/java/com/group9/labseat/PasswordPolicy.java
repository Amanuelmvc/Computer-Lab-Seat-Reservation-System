package com.group9.labseat;

/**
 * The one password rule used everywhere, so the terminal, the desktop window
 * and the service layer agree on what an acceptable password is.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;

    private PasswordPolicy() {
    }

    public static void validate(char[] password) {
        if (password == null || password.length < MIN_LENGTH) {
            throw new IllegalArgumentException(
                    "The password must be at least " + MIN_LENGTH + " characters.");
        }
        if (password.length > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "Use at most " + MAX_LENGTH + " characters for the password.");
        }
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
        if (!letter || !digit) {
            throw new IllegalArgumentException(
                    "The password must contain letters and digits.");
        }
    }

    /** Human-readable rule for prompts and dialogs. */
    public static String rule() {
        return "at least " + MIN_LENGTH + " characters (maximum " + MAX_LENGTH
                + "), with letters and digits";
    }
}
