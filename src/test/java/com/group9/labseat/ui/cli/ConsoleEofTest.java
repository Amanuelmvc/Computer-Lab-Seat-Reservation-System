package com.group9.labseat.ui.cli;

import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertThrows;

/** Reaching the end of input must raise an exception the caller can handle, not exit the JVM. */
class ConsoleEofTest {

    @Test
    void endOfFileIsRaisedInsteadOfSystemExit() throws Exception {
        Path file = Files.createTempFile("lab-seat-eof", ".txt");
        file.toFile().deleteOnExit();
        ConsoleApp app = new ConsoleApp(new Scanner(""), file);
        assertThrows(UncheckedIOException.class, app::run);
    }
}
