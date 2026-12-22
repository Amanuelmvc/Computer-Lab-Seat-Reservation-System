package com.group9.labseat;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Versioned password hashing. The stored format records the scheme and the
 * iteration count, so parameters can be strengthened over time while every
 * existing hash still verifies; outdated hashes are re-computed at the next
 * successful sign-in (see {@link #needsRehash(String)}).
 *
 * <p>Formats:
 * <ul>
 *   <li>current: {@code $s2$<iterations>$<salt>$<hash>} (PBKDF2WithHmacSHA256, Base64)</li>
 *   <li>legacy (data files of versions 1-4): {@code <salt>$<hash>}</li>
 * </ul>
 *
 * <p>None of the methods modify the caller's password array.
 */
public final class PasswordHasher {

    static final int ITERATIONS = 120_000;
    private static final int LEGACY_ITERATIONS = 120_000;
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    /** Produces a hash in the current versioned format. */
    public static String hash(char[] password) {
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] hash = derive(password, salt, ITERATIONS);
        return "$s2$" + ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    /** Package-visible helper that writes the legacy format (used by tests and migration). */
    static String legacyHash(char[] password) {
        byte[] salt = new byte[SALT_LENGTH];
        RANDOM.nextBytes(salt);
        byte[] hash = derive(password, salt, LEGACY_ITERATIONS);
        return Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    public static boolean matches(char[] password, String encodedHash) {
        Params params = parse(encodedHash);
        if (password == null || params == null) {
            return false;
        }
        byte[] actual = derive(password, params.salt(), params.iterations());
        return MessageDigest.isEqual(params.expected(), actual);
    }

    /** True when the hash uses an outdated format or weaker parameters. */
    public static boolean needsRehash(String encodedHash) {
        Params params = parse(encodedHash);
        return params == null || !params.versioned() || params.iterations() < ITERATIONS;
    }

    /** Accepts both the current and the legacy format; null and garbage are simply invalid. */
    public static boolean isValidHash(String encodedHash) {
        return parse(encodedHash) != null;
    }

    private static Params parse(String encodedHash) {
        if (encodedHash == null || encodedHash.isEmpty()) {
            return null;
        }
        try {
            if (encodedHash.startsWith("$s2$")) {
                String[] parts = encodedHash.split("\\$", -1);
                // "", "s2", iterations, salt, hash
                if (parts.length != 5) {
                    return null;
                }
                int iterations = Integer.parseInt(parts[2]);
                byte[] salt = Base64.getDecoder().decode(parts[3]);
                byte[] expected = Base64.getDecoder().decode(parts[4]);
                if (iterations < 1 || salt.length != SALT_LENGTH
                        || expected.length != HASH_LENGTH) {
                    return null;
                }
                return new Params(salt, expected, iterations, true);
            }
            String[] parts = encodedHash.split("\\$", -1);
            if (parts.length != 2) {
                return null;
            }
            byte[] salt = Base64.getDecoder().decode(parts[0]);
            byte[] expected = Base64.getDecoder().decode(parts[1]);
            if (salt.length != SALT_LENGTH || expected.length != HASH_LENGTH) {
                return null;
            }
            return new Params(salt, expected, LEGACY_ITERATIONS, false);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_LENGTH * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Password hashing is not available.", exception);
        } finally {
            spec.clearPassword();
        }
    }

    private record Params(byte[] salt, byte[] expected, int iterations, boolean versioned) {
    }
}
