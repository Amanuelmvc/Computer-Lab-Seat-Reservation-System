package com.group9.labseat;

import com.group9.labseat.store.SqliteStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;

/**
 * Chooses the best storage the machine can run: SQLite when the JDBC driver is
 * available, the plain text file otherwise. Both front ends are wired through
 * this class, so they always use the same kind of store.
 */
public final class Persistence {

    private Persistence() {
    }

    public record Handle(SqliteStore sqlite, Path textFile) {

        public boolean isSqlite() {
            return sqlite != null;
        }

        public static Handle forText(Path textFile) {
            return new Handle(null, textFile);
        }
    }

    /**
     * Opens the SQLite database of the given directory and migrates a legacy
     * text file into it on first use. When SQLite is unavailable (no JDBC
     * driver, native library or IO problem) the text file is used instead.
     */
    public static Handle open(Path dataDir, Path textFile) {
        try {
            SqliteStore store = new SqliteStore(dataDir.resolve("labseat.db"));
            try {
                if (store.isEmpty() && Files.exists(textFile) && Files.size(textFile) > 0) {
                    TextImporter.importInto(store, textFile);
                }
                return new Handle(store, null);
            } catch (Exception importFailed) {
                tryClose(store);
                return Handle.forText(textFile);
            }
        } catch (SQLException | LinkageError unavailable) {
            return Handle.forText(textFile);
        }
    }

    private static void tryClose(SqliteStore store) {
        if (store == null) {
            return;
        }
        try {
            store.close();
        } catch (Exception ignored) {
            // nothing more we can do
        }
    }
}
