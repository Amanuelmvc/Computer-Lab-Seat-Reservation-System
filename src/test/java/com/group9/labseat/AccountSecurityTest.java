package com.group9.labseat;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Security behaviours: policy, hashing, lockout, multi-admin, recovery codes, privacy. */
class AccountSecurityTest {

    private static final Instant START = Instant.parse("2026-01-05T08:00:00Z");

    private SteppingClock clock() {
        return new SteppingClock(START);
    }

    @Test
    void passwordPolicyEnforcesLengthAndCharacters() {
        assertThrows(IllegalArgumentException.class,
                () -> PasswordPolicy.validate("short1".toCharArray()));
        assertThrows(IllegalArgumentException.class,
                () -> PasswordPolicy.validate(("a".repeat(129) + "1").toCharArray()));
        assertThrows(IllegalArgumentException.class,
                () -> PasswordPolicy.validate("onlyletters".toCharArray()));
        assertThrows(IllegalArgumentException.class,
                () -> PasswordPolicy.validate("12345678".toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate(null));
        PasswordPolicy.validate("goodpass1".toCharArray());
        PasswordPolicy.validate(("x".repeat(127) + "1").toCharArray());
    }

    @Test
    void versionedHashContainsSchemeAndIterations() {
        String hash = PasswordHasher.hash("pass1234".toCharArray());
        assertTrue(hash.startsWith("$s2$120000$"), hash);
        assertTrue(PasswordHasher.matches("pass1234".toCharArray(), hash));
        assertFalse(PasswordHasher.matches("wrong1234".toCharArray(), hash));
        assertFalse(PasswordHasher.needsRehash(hash));
    }

    @Test
    void legacyHashStillVerifiesAndIsFlaggedForRehash() {
        String legacy = PasswordHasher.legacyHash("pass1234".toCharArray());
        assertFalse(legacy.startsWith("$s2$"));
        assertTrue(PasswordHasher.matches("pass1234".toCharArray(), legacy));
        assertTrue(PasswordHasher.needsRehash(legacy));
        assertFalse(PasswordHasher.isValidHash(null));
        assertFalse(PasswordHasher.isValidHash("not-a-hash"));
        assertFalse(PasswordHasher.matches(null, legacy));
    }

    @Test
    void hashingNeverModifiesTheCallerArray() {
        char[] password = "pass1234".toCharArray();
        char[] copy = Arrays.copyOf(password, password.length);
        String hash = PasswordHasher.hash(password);
        assertTrue(PasswordHasher.matches(password, hash));
        assertTrue(Arrays.equals(copy, password), "the caller array must stay intact");
    }

    @Test
    void signInRehashesLegacyHashesTransparently() {
        AccountService accounts = new AccountService(clock());
        accounts.loadUser("STUDENT", "stu1", "Student One",
                PasswordHasher.legacyHash("pass1234".toCharArray()), true);
        LoginResult result = accounts.login("stu1", "pass1234".toCharArray());
        assertTrue(result.isSuccess());
        assertFalse(PasswordHasher.needsRehash(
                accounts.findById("stu1").getCredentialHash()),
                "the hash must be upgraded at sign-in");
    }

    @Test
    void repeatedFailuresLockTheKeyAndTimeUnlocksIt() {
        SteppingClock clock = clock();
        AccountService accounts = new AccountService(clock);
        accounts.registerStudent("stu1", "Student One", "pass1234".toCharArray());
        for (int i = 0; i < LoginThrottle.MAX_ATTEMPTS; i++) {
            assertEquals(LoginResult.Status.WRONG_PASSWORD,
                    accounts.login("stu1", "wrong123".toCharArray()).getStatus());
        }
        assertEquals(LoginResult.Status.LOCKED,
                accounts.login("stu1", "pass1234".toCharArray()).getStatus());
        assertTrue(accounts.login("stu1", "pass1234".toCharArray()).getMessage()
                .contains("Too many failed sign-ins"));
        clock.advance(LoginThrottle.LOCK_WINDOW.plus(Duration.ofSeconds(1)));
        assertEquals(LoginResult.Status.SUCCESS,
                accounts.login("stu1", "pass1234".toCharArray()).getStatus());
    }

    @Test
    void successfulSignInClearsTheFailureCount() {
        AccountService accounts = new AccountService(clock());
        accounts.registerStudent("stu1", "Student One", "pass1234".toCharArray());
        for (int i = 0; i < LoginThrottle.MAX_ATTEMPTS - 1; i++) {
            accounts.login("stu1", "wrong123".toCharArray());
        }
        assertEquals(LoginResult.Status.SUCCESS,
                accounts.login("stu1", "pass1234".toCharArray()).getStatus());
        for (int i = 0; i < LoginThrottle.MAX_ATTEMPTS - 1; i++) {
            accounts.login("stu1", "wrong123".toCharArray());
        }
        assertEquals(LoginResult.Status.WRONG_PASSWORD,
                accounts.login("stu1", "wrong123".toCharArray()).getStatus(),
                "the counter must have restarted after a success");
    }

    @Test
    void severalAdministratorsCanBeCreatedAndTheLastOneIsProtected() {
        AccountService accounts = new AccountService(clock());
        accounts.createAdmin("admin1", "First Admin", "pass1234".toCharArray());
        accounts.createAdmin("admin2", "Second Admin", "pass4567".toCharArray());
        assertEquals(2, accounts.activeAdminCount());
        accounts.deactivateAdmin("admin2");
        assertEquals(1, accounts.activeAdminCount());
        assertThrows(IllegalArgumentException.class, () -> accounts.deactivateAdmin("admin1"),
                "the last active admin must stay active");
        accounts.activateAdmin("admin2");
        assertEquals(2, accounts.activeAdminCount());
        Admin third = accounts.createAdmin("admin3", "Third Admin", "pass7890".toCharArray());
        assertEquals("ADMIN", third.getRole());
    }

    @Test
    void recoveryCodesAreSingleUseAndForceAPasswordChange() {
        AccountService accounts = new AccountService(clock());
        accounts.registerStudent("stu1", "Student One", "pass1234".toCharArray());
        List<String> codes = accounts.generateRecoveryCodes("stu1");
        assertEquals(8, codes.size());
        assertEquals(8, accounts.findById("stu1").getRecoveryCodeHashes().size());
        assertTrue(accounts.useRecoveryCode("stu1", codes.get(0)));
        assertTrue(accounts.findById("stu1").isMustChangePassword());
        assertFalse(accounts.useRecoveryCode("stu1", codes.get(0)), "a code works only once");
        assertFalse(accounts.useRecoveryCode("stu1", "bogus-code"));
        assertTrue(accounts.useRecoveryCode("stu1", codes.get(1).toLowerCase()),
                "matching ignores letter case");
    }

    @Test
    void adminResetForcesAPasswordChangeAndSelfChangeClearsIt() {
        AccountService accounts = new AccountService(clock());
        accounts.registerStudent("stu1", "Student One", "pass1234".toCharArray());
        accounts.resetPassword("stu1", "reset9876".toCharArray());
        assertTrue(accounts.findById("stu1").isMustChangePassword());
        LoginResult afterReset = accounts.login("stu1", "reset9876".toCharArray());
        assertTrue(afterReset.isSuccess());
        assertTrue(afterReset.needsPasswordChange());
        accounts.changePassword("stu1", "reset9876".toCharArray(), "newpass99".toCharArray());
        assertFalse(accounts.findById("stu1").isMustChangePassword());
    }

    @Test
    void studentsSeeSeatStatusOnlyWhileAdminsSeeOwners() {
        AccountService accounts = new AccountService(clock());
        ReservationService reservations = new ReservationService();
        accounts.registerStudent("stu1", "Chala Assefa", "pass1234".toCharArray());
        reservations.addLab("Main Lab", 5);
        reservations.reserveSeat("L1", 2, "stu1");
        Seat seat = reservations.findLab("L1").getSeats().get(1);

        String studentView = SeatPrivacy.describe(seat, accounts, false);
        assertFalse(studentView.contains("Chala"), studentView);
        assertFalse(studentView.contains("stu1"), studentView);
        assertTrue(studentView.contains("Reserved"), studentView);

        String adminView = SeatPrivacy.describe(seat, accounts, true);
        assertTrue(adminView.contains("Chala Assefa"), adminView);
        assertTrue(adminView.contains("stu1"), adminView);

        String free = SeatPrivacy.describe(reservations.findLab("L1").getSeats().get(0),
                accounts, false);
        assertTrue(free.endsWith("Available"), free);
    }

    @Test
    void versionFiveFilesKeepSecurityFieldsAndVersionFourFilesStillLoad() throws Exception {
        AccountService accounts = new AccountService(clock());
        ReservationService reservations = new ReservationService();
        accounts.createAdmin("admin1", "First Admin", "pass1234".toCharArray());
        accounts.createAdmin("admin2", "Second Admin", "pass4567".toCharArray());
        accounts.registerStudent("stu1", "Student One", "pass1234".toCharArray());
        accounts.resetPassword("stu1", "reset9876".toCharArray());
        accounts.generateRecoveryCodes("stu1");
        reservations.addLab("Main Lab", 5);
        reservations.reserveSeat("L1", 1, "stu1");

        Path file = Files.createTempFile("lab-seat-v5", ".txt");
        file.toFile().deleteOnExit();
        new DataStore(file).save(accounts, reservations);

        AccountService reloaded = new AccountService(clock());
        ReservationService reloadedLabs = new ReservationService();
        new DataStore(file).load(reloaded, reloadedLabs);
        assertEquals(2, reloaded.getUsers().stream().filter(u -> u instanceof Admin).count());
        assertTrue(reloaded.findById("stu1").isMustChangePassword());
        assertEquals(8, reloaded.findById("stu1").getRecoveryCodeHashes().size());
        assertEquals(1, reloadedLabs.getReservedSeatCount("L1"));
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).startsWith("VERSION\t5"));
    }

    @Test
    void versionFourUserDataStillLoads() throws Exception {
        Path file = Files.createTempFile("lab-seat-v4", ".txt");
        file.toFile().deleteOnExit();
        String salt = Base64.getEncoder().encodeToString(new byte[16]);
        String hash = PasswordHasher.legacyHash("pass1234".toCharArray());
        Files.writeString(file, "VERSION\t4\n"
                + "USER\tADMIN\t" + b64("admin1") + "\t" + b64("Old Admin") + "\t" + hash
                + "\tACTIVE\n"
                + "USER\tSTUDENT\t" + b64("stu1") + "\t" + b64("Student One") + "\t" + hash
                + "\tINACTIVE\n"
                + "LAB\tL1\t" + b64("Main Lab") + "\t5\n"
                + "BOOKING\tL1\t1\t" + b64("stu1") + "\t2025-11-01T09:00\n",
                StandardCharsets.UTF_8);
        AccountService accounts = new AccountService(clock());
        ReservationService reservations = new ReservationService();
        new DataStore(file).load(accounts, reservations);
        assertEquals(2, accounts.getUsers().size());
        assertFalse(accounts.findById("stu1").isMustChangePassword(),
                "v4 files carry no forced-change flag");
        assertTrue(accounts.findById("stu1").getRecoveryCodeHashes().isEmpty());
        assertEquals(1, reservations.getReservedSeatCount("L1"));
    }

    private static String b64(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
