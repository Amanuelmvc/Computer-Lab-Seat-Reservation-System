package com.group9.labseat;

import com.group9.labseat.store.EmbeddedStore;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Chooses the storage front: the 100% Java embedded store when it can be
 * opened, the plain text file otherwise. Both front ends are wired through
 * this class, so they always use the same kind of store.
 */
public final class Persistence {

    private Persistence() {
    }

    public record Handle(EmbeddedStore embedded, Path textFile) {

        public boolean isEmbedded() {
            return embedded != null;
        }

        public static Handle forText(Path textFile) {
            return new Handle(null, textFile);
        }
    }

    /**
     * Opens the embedded store of the given directory and migrates a legacy
     * text file into it on first use. When the store cannot be opened (locked
     * file, unsupported format or IO problem) the text file is used instead.
     */
    public static Handle open(Path dataDir, Path textFile) {
        try {
            EmbeddedStore store = new EmbeddedStore(dataDir.resolve("labseat.store"));
            try {
                if (store.isEmpty() && Files.exists(textFile) && Files.size(textFile) > 0) {
                    TextImporter.importInto(store, textFile);
                }
                return new Handle(store, null);
            } catch (Exception importFailed) {
                tryClose(store);
                return Handle.forText(textFile);
            }
        } catch (Exception unavailable) {
            return Handle.forText(textFile);
        }
    }

    private static void tryClose(EmbeddedStore store) {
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
