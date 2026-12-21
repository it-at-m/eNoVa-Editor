package de.muenchen.enovaeditor.config.settings;

import de.muenchen.enovaeditor.config.output.LineEnding;
import de.muenchen.enovaeditor.error.AppException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsStoreTest {

    @TempDir
    Path directory;

    @Test
    void loadsShippedConfiguration() throws Exception {
        copyShippedFiles();

        Settings settings = new SettingsStore(directory).load();

        assertEquals(SettingsStore.SENDER_PLACEHOLDER, settings.senderName());
        assertEquals(LineEnding.CRLF, settings.lineEnding());
        assertEquals("https://enova-editor.oss.muenchen.de/", settings.helpUrl());
    }

    @Test
    void savesValuesAndKeepsCommentsOfShippedFiles() throws Exception {
        copyShippedFiles();
        SettingsStore store = new SettingsStore(directory);

        store.save(new Settings("  Gemeinde Musterstadt & Umland <Vorkaufsrecht>  ", LineEnding.NONE,
                "https://intranet.example.de/enova"));

        Settings reloaded = store.load();
        assertEquals("Gemeinde Musterstadt & Umland <Vorkaufsrecht>", reloaded.senderName());
        assertEquals(LineEnding.NONE, reloaded.lineEnding());
        assertEquals("https://intranet.example.de/enova", reloaded.helpUrl());

        String outputConfig = Files.readString(directory.resolve(SettingsStore.OUTPUT_FILE));
        assertTrue(outputConfig.contains("<!-- Erlaubte Werte: CRLF, LF, CR, NONE -->"), outputConfig);

        String helpConfig = Files.readString(directory.resolve(SettingsStore.HELP_FILE));
        assertTrue(helpConfig.startsWith("# Online-Hilfe"), helpConfig);
        assertEquals(1, helpConfig.lines().filter(line -> line.startsWith("help.url")).count());
    }

    @Test
    void existingLoadersReadSavedFiles() throws Exception {
        copyShippedFiles();
        new SettingsStore(directory).save(new Settings("Markt Beispiel", LineEnding.LF, ""));

        // Gleiche Lesart wie SenderConfigLoader / OutputConfigLoader / HelpLink.
        var document = new de.muenchen.enovaeditor.xml.XmlLoader()
                .load(directory.resolve(SettingsStore.SENDER_FILE).toFile());
        assertEquals("Markt Beispiel",
                document.getDocumentElement().getElementsByTagName("name").item(0).getTextContent());

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(directory.resolve(SettingsStore.HELP_FILE),
                StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        assertEquals("", properties.getProperty("help.url"));
    }

    @Test
    void createsMissingFiles() throws Exception {
        SettingsStore store = new SettingsStore(directory);

        store.save(new Settings("Stadt Neu", LineEnding.LF, ""));

        assertEquals(new Settings("Stadt Neu", LineEnding.LF, ""), store.load());
        assertTrue(Files.exists(directory.resolve(SettingsStore.SENDER_FILE)));
        assertTrue(Files.exists(directory.resolve(SettingsStore.OUTPUT_FILE)));
        assertTrue(Files.exists(directory.resolve(SettingsStore.HELP_FILE)));
    }

    @Test
    void doesNotTouchUnchangedFiles() throws Exception {
        copyShippedFiles();
        Path helpFile = directory.resolve(SettingsStore.HELP_FILE);
        String helpBefore = Files.readString(helpFile);
        Settings current = new SettingsStore(directory).load();

        new SettingsStore(directory).save(new Settings("Gemeinde A", current.lineEnding(), current.helpUrl()));

        assertEquals(helpBefore, Files.readString(helpFile));
    }

    @Test
    void keepsCrlfLineEndingsOfExistingFile() throws Exception {
        Files.writeString(directory.resolve(SettingsStore.SENDER_FILE),
                "<sender>\r\n    <name>Alt</name>\r\n</sender>\r\n");

        new SettingsStore(directory).save(new Settings("Neu", LineEnding.CRLF, ""));

        String content = Files.readString(directory.resolve(SettingsStore.SENDER_FILE));
        assertTrue(content.contains("\r\n"));
        assertFalse(content.replace("\r\n", "").contains("\n"));
        assertTrue(content.contains("<name>Neu</name>"), content);
    }

    @Test
    void rejectsInvalidInput() {
        assertNotNull(SettingsStore.validate(new Settings("  ", LineEnding.CRLF, "")));
        assertNotNull(SettingsStore.validate(new Settings(SettingsStore.SENDER_PLACEHOLDER, LineEnding.CRLF, "")));
        assertNotNull(SettingsStore.validate(new Settings("Gemeinde\nZwei", LineEnding.CRLF, "")));
        assertNotNull(SettingsStore.validate(new Settings("Gemeinde", null, "")));
        assertNotNull(SettingsStore.validate(new Settings("Gemeinde", LineEnding.CRLF, "ftp://example.de")));
        assertNotNull(SettingsStore.validate(new Settings("Gemeinde", LineEnding.CRLF, "keine adresse")));
        assertNull(SettingsStore.validate(new Settings("Gemeinde", LineEnding.CRLF, "http://hilfe.example.de")));

        assertThrows(AppException.class,
                () -> new SettingsStore(directory).save(new Settings("", LineEnding.CRLF, "")));
    }

    @Test
    void reportsWritableDirectory() {
        assertTrue(new SettingsStore(directory).isWritable());
        assertFalse(new SettingsStore(directory.resolve("gibt-es-nicht")).isWritable());
    }

    @Test
    void escapesBackslashesInProperties() {
        assertEquals("a\\\\b", SettingsStore.escapePropertyValue("a\\b"));
    }

    private void copyShippedFiles() throws Exception {
        for (String fileName : new String[]{
                SettingsStore.SENDER_FILE, SettingsStore.OUTPUT_FILE, SettingsStore.HELP_FILE}) {
            Files.copy(Path.of(fileName), directory.resolve(fileName));
        }
    }
}
