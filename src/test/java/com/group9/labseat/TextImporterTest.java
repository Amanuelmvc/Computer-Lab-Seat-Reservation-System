package com.group9.labseat;

import com.group9.labseat.repo.BookingRecord;
import com.group9.labseat.repo.UserRecord;
import com.group9.labseat.store.EmbeddedStore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Migration from the legacy text file into the embedded store is atomic and reconciles bad bookings. */
class TextImporterTest {

    @TempDir
    Path tempDir;

    private static String b64(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private Path writeV4File(String content) throws Exception {
        Path file = tempDir.resolve("legacy.txt");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void versionFourFileImportsAndReconcilesInactiveStudentBookings() throws Exception {
        String hash = PasswordHasher.legacyHash("pass1234".toCharArray());
        Path file = writeV4File("VERSION\t4\n"
                + "USER\tADMIN\t" + b64("admin1") + "\t" + b64("Old Admin") + "\t" + hash
                + "\tACTIVE\n"
                + "USER\tSTUDENT\t" + b64("stu1") + "\t" + b64("Active Student") + "\t" + hash
                + "\tACTIVE\n"
                + "USER\tSTUDENT\t" + b64("stu2") + "\t" + b64("Inactive Student") + "\t" + hash
                + "\tINACTIVE\n"
                + "LAB\tL1\t" + b64("Main Lab") + "\t10\n"
                + "BOOKING\tL1\t1\t" + b64("stu1") + "\t2025-11-01T09:00\n"
                + "BOOKING\tL1\t2\t" + b64("stu2") + "\t2025-11-01T09:05\n");
        try (EmbeddedStore store = new EmbeddedStore(tempDir.resolve("import.store"))) {
            TextImporter.importInto(store, file);
            List<UserRecord> users = store.findAll();
            assertEquals(3, users.size());
            List<BookingRecord> bookings = store.findAllBookings();
            assertEquals(1, bookings.size(),
                    "the inactive student's booking must be reconciled away");
            assertEquals("stu1", bookings.get(0).studentId());
        }
    }

    @Test
    void corruptFileLeavesZeroPartialState() throws Exception {
        Path file = writeV4File("VERSION\t4\nGARBAGE\tLINE\n");
        try (EmbeddedStore store = new EmbeddedStore(tempDir.resolve("corrupt.store"))) {
            assertThrows(Exception.class, () -> TextImporter.importInto(store, file));
            assertTrue(store.isEmpty(), "a corrupt import must not write anything");
        }
    }
}
