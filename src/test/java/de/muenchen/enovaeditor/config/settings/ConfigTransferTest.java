package de.muenchen.enovaeditor.config.settings;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerStore;
import de.muenchen.enovaeditor.config.output.LineEnding;
import de.muenchen.enovaeditor.error.AppException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTransferTest {

    private static final List<String> FILES = List.of(
            "sender-config.xml", "xml-output-config.xml", "help-config.properties", "caseworkers.xml");

    @TempDir
    Path temp;

    @Test
    void exportAndImportTransfersAllSettings() throws Exception {
        Path source = installation("quelle");
        Path target = installation("ziel");
        Path zip = temp.resolve("export.zip");

        Settings settings = new Settings("Gemeinde Quelle", LineEnding.NONE, "https://hilfe.example.de/");
        ConfigTransfer.export(source, settings, CaseworkerStore.loadOrCreate(source.resolve("caseworkers.xml")),
                "1.2.4", zip);

        ConfigTransfer.ImportPackage importPackage = ConfigTransfer.read(zip);
        assertEquals(settings, importPackage.settings());
        assertTrue(importPackage.centralCaseworkers());
        assertEquals(List.of("Bürgermeister", "Antonia", "Chef"), importPackage.caseworkerNames());
        assertEquals("1.2.4", importPackage.exportedBy());

        ConfigTransfer.apply(importPackage, target);

        assertEquals(settings, new SettingsStore(target).load());
        assertFalse(Files.exists(importPackage.directory()), "temporäre Dateien werden aufgeräumt");
        assertTrue(Files.exists(target.resolve("sender-config.xml" + ConfigTransfer.IMPORT_BACKUP_SUFFIX)));

        // Die Quelle selbst bleibt unverändert: exportiert wird der Stand aus dem Dialog.
        assertEquals(SettingsStore.SENDER_PLACEHOLDER, new SettingsStore(source).load().senderName());
    }

    @Test
    void importOfPersonalModeSwitchesOffCentralList() throws Exception {
        Path source = installation("quelle");
        Path target = installation("ziel");
        Path zip = temp.resolve("export.zip");

        ConfigTransfer.export(source, new Settings("Gemeinde A", LineEnding.CRLF, ""), null, "", zip);
        ConfigTransfer.ImportPackage importPackage = ConfigTransfer.read(zip);
        assertFalse(importPackage.centralCaseworkers());

        ConfigTransfer.apply(importPackage, target);

        assertFalse(Files.exists(target.resolve("caseworkers.xml")));
        assertTrue(Files.exists(target.resolve("caseworkers.xml" + CaseworkerStore.BACKUP_SUFFIX)));
    }

    @Test
    void rejectsZipWithoutManifest() throws Exception {
        Path zip = zip("fremd.zip", "sender-config.xml", "<sender><name>X</name></sender>");

        AppException exception = assertThrows(AppException.class, () -> ConfigTransfer.read(zip));
        assertTrue(exception.getMessage().contains("kein vom eNoVA-Editor exportiertes"), exception.getMessage());
    }

    @Test
    void rejectsPackageWithPlaceholderSender() throws Exception {
        Path zip = zip("platzhalter.zip",
                ConfigTransfer.MANIFEST_FILE, "format=1\nsachbearbeiter=persoenlich\n",
                "sender-config.xml", "<sender><name>" + SettingsStore.SENDER_PLACEHOLDER + "</name></sender>");

        assertThrows(AppException.class, () -> ConfigTransfer.read(zip));
    }

    @Test
    void ignoresUnknownAndPathEntries() throws Exception {
        Path zip = zip("boese.zip",
                ConfigTransfer.MANIFEST_FILE, "format=1\nsachbearbeiter=persoenlich\n",
                "sender-config.xml", "<sender><name>Gemeinde B</name></sender>",
                "../ausserhalb.txt", "x",
                "app/bin/javaw.exe", "x");

        ConfigTransfer.ImportPackage importPackage = ConfigTransfer.read(zip);

        try (var files = Files.list(importPackage.directory())) {
            assertEquals(List.of(ConfigTransfer.MANIFEST_FILE, "sender-config.xml"),
                    files.map(path -> path.getFileName().toString()).sorted().toList());
        } finally {
            ConfigTransfer.discard(importPackage);
        }

        assertFalse(Files.exists(temp.resolve("ausserhalb.txt")));
    }

    @Test
    void suggestsReadableFileName() {
        assertEquals("eNoVA-Einstellungen-Gemeinde-Muenchen-Vorkaufsrecht.zip",
                ConfigTransfer.suggestFileName("Gemeinde München – Vorkaufsrecht"));
        assertEquals("eNoVA-Einstellungen.zip", ConfigTransfer.suggestFileName("  "));
    }

    private Path installation(String name) throws Exception {
        Path directory = Files.createDirectories(temp.resolve(name));

        for (String file : FILES) {
            Files.copy(Path.of(file), directory.resolve(file));
        }

        return directory;
    }

    private Path zip(String name, String... namesAndContents) throws Exception {
        Path zip = temp.resolve(name);

        try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zipOut = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                zipOut.putNextEntry(new ZipEntry(namesAndContents[i]));
                zipOut.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                zipOut.closeEntry();
            }
        }

        return zip;
    }
}
