package de.muenchen.enovaeditor.config.caseworker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaseworkerStoreTest {

    @TempDir
    Path directory;

    @Test
    void readsEntriesOfShippedList() throws Exception {
        Document document = CaseworkerStore.loadOrCreate(Path.of(CaseworkerConfigLoader.CONFIG_FILE));

        List<Element> entries = CaseworkerStore.entries(document);

        assertEquals(3, entries.size());
        assertEquals("Bürgermeister – Hubert Bewiesen, Haltenau", CaseworkerStore.describe(entries.getFirst()));
    }

    @Test
    void writtenListCanBeLoadedByTheEditor() throws Exception {
        Path file = directory.resolve(CaseworkerConfigLoader.CONFIG_FILE);
        Files.copy(Path.of(CaseworkerConfigLoader.CONFIG_FILE), file);

        Document document = CaseworkerStore.loadOrCreate(file);
        Element removed = CaseworkerStore.entries(document).get(1);
        removed.getParentNode().removeChild(removed);
        CaseworkerStore.write(document, file);

        List<CaseworkerEntry> loaded = new CaseworkerConfigLoader().load(file);
        assertEquals(List.of(new CaseworkerEntry("Bürgermeister"), new CaseworkerEntry("Chef")), loaded);

        // Erneutes Speichern darf die Datei nicht durch zusätzliche Leerzeilen wachsen lassen.
        String once = Files.readString(file);
        CaseworkerStore.write(CaseworkerStore.loadOrCreate(file), file);
        assertEquals(once, Files.readString(file));
    }

    @Test
    void emptyDocumentIsAValidStartingPoint() throws Exception {
        Document document = CaseworkerStore.loadOrCreate(directory.resolve("fehlt.xml"));

        assertEquals("caseworkers", document.getDocumentElement().getTagName());
        assertTrue(CaseworkerStore.entries(document).isEmpty());
    }

    @Test
    void movesCentralListToBackup() throws Exception {
        Path file = directory.resolve(CaseworkerConfigLoader.CONFIG_FILE);
        Files.writeString(file, "<caseworkers/>");

        CaseworkerStore.moveToBackup(file);

        assertFalse(Files.exists(file));
        assertEquals("<caseworkers/>", Files.readString(directory.resolve("caseworkers.xml.bak")));
    }
}
