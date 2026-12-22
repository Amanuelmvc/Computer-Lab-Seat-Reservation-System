package com.group9.labseat;


import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class PasswordHasher {
    private static final int ITERATIONS = 120000;
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    public static String hash(char[] password) {
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] hash = derive(password, salt);
        return Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    public static boolean matches(char[] password, String encodedHash) {
        try {
            if (password == null || encodedHash == null) {
                return false;
            }
            String[] parts = encodedHash.split("\\$", -1);
            if (parts.length != 2) {
                return false;
            }

            byte[] salt = Base64.getDecoder().decode(parts[0]);
            byte[] expectedHash = Base64.getDecoder().decode(parts[1]);
            if (salt.length != SALT_LENGTH || expectedHash.length != HASH_LENGTH) {
                return false;
            }
            return MessageDigest.isEqual(expectedHash, derive(password, salt));
        } catch (IllegalArgumentException exception) {
            return false;
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    public static boolean isValidHash(String encodedHash) {
        String[] parts = encodedHash.split("\\$", -1);
        if (parts.length != 2) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(parts[0]).length == SALT_LENGTH
                    && Base64.getDecoder().decode(parts[1]).length == HASH_LENGTH;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static byte[] derive(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, HASH_LENGTH * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Password hashing is not available.", exception);
        } finally {
            spec.clearPassword();
            Arrays.fill(password, '\0');
        }
    }
}
