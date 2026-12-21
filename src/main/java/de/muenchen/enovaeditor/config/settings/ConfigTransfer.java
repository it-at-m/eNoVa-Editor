package de.muenchen.enovaeditor.config.settings;

import de.muenchen.enovaeditor.config.caseworker.CaseworkerConfigLoader;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerStore;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Export und Import der Einstellungen als ZIP-Datei, um sie auf andere Rechner zu übertragen.
 * <p>
 * Das Paket enthält dieselben Dateien wie das Programmverzeichnis ({@code sender-config.xml},
 * {@code xml-output-config.xml}, {@code help-config.properties} und ggf. {@code caseworkers.xml})
 * sowie eine Beschreibung {@code eNoVA-einstellungen.properties}. Die IT kann die Dateien
 * also auch von Hand entpacken.
 */
public final class ConfigTransfer {

    public static final String MANIFEST_FILE = "eNoVA-einstellungen.properties";
    public static final String IMPORT_BACKUP_SUFFIX = ".vor-import";

    static final int FORMAT_VERSION = 1;
    static final long MAX_ENTRY_SIZE = 2L * 1024 * 1024;

    private static final String CASEWORKERS_FILE = CaseworkerConfigLoader.CONFIG_FILE;
    private static final List<String> CONFIG_FILES = List.of(
            SettingsStore.SENDER_FILE,
            SettingsStore.OUTPUT_FILE,
            SettingsStore.HELP_FILE,
            CASEWORKERS_FILE
    );

    /**
     * Inhalt eines geprüften Import-Pakets; die Dateien liegen entpackt in {@code directory}.
     */
    public record ImportPackage(
            Path directory,
            Settings settings,
            boolean centralCaseworkers,
            List<String> caseworkerNames,
            String exportedBy,
            String exportedAt
    ) {
    }

    private ConfigTransfer() {
    }

    // ---------------------------------------------------------------- Export

    /**
     * Exportiert die übergebenen Einstellungen. Ausgangspunkt sind die Dateien im Programmverzeichnis
     * (damit Kommentare erhalten bleiben), darauf werden die Werte aus dem Dialog angewendet.
     *
     * @param caseworkers zentrale Liste oder {@code null}, wenn jede*r die eigenen Kontaktdaten pflegt
     */
    public static void export(
            Path applicationDirectory,
            Settings settings,
            org.w3c.dom.Document caseworkers,
            String version,
            Path zipFile
    ) throws AppException {

        Path work = createTempDirectory();

        try {
            for (String fileName : CONFIG_FILES) {
                Path source = applicationDirectory.resolve(fileName);

                if (Files.isRegularFile(source)) {
                    Files.copy(source, work.resolve(fileName));
                }
            }

            new SettingsStore(work).save(settings);

            if (caseworkers != null) {
                CaseworkerStore.write((org.w3c.dom.Document) caseworkers.cloneNode(true), work.resolve(CASEWORKERS_FILE));
            } else {
                Files.deleteIfExists(work.resolve(CASEWORKERS_FILE));
            }

            Properties manifest = new Properties();
            manifest.setProperty("format", String.valueOf(FORMAT_VERSION));
            manifest.setProperty("version", version == null ? "" : version);
            manifest.setProperty("exportiert", LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")));
            manifest.setProperty("sachbearbeiter", caseworkers != null ? "zentral" : "persoenlich");

            try (Writer writer = Files.newBufferedWriter(work.resolve(MANIFEST_FILE), StandardCharsets.UTF_8)) {
                manifest.store(writer, "eNoVA-Editor: exportierte Einstellungen");
            }

            writeZip(work, zipFile);
        } catch (IOException e) {
            throw new AppException(
                    "Die Einstellungen konnten nicht exportiert werden.",
                    List.of(new ErrorDetail("Datei", zipFile.toString())),
                    e
            );
        } finally {
            deleteRecursively(work);
        }
    }

    private static void writeZip(Path work, Path zipFile) throws IOException {
        Path parent = zipFile.toAbsolutePath().getParent();
        Path tempZip = Files.createTempFile(parent, ".enova-", ".tmp");

        try {
            try (OutputStream out = Files.newOutputStream(tempZip); ZipOutputStream zip = new ZipOutputStream(out)) {
                List<String> names = new ArrayList<>(List.of(MANIFEST_FILE));
                names.addAll(CONFIG_FILES);

                for (String name : names) {
                    Path file = work.resolve(name);

                    if (Files.isRegularFile(file)) {
                        zip.putNextEntry(new ZipEntry(name));
                        Files.copy(file, zip);
                        zip.closeEntry();
                    }
                }
            }

            Files.move(tempZip, zipFile, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tempZip);
        }
    }

    /**
     * Vorschlag für den Dateinamen, z. B. {@code eNoVA-Einstellungen-Gemeinde-Musterstadt.zip}.
     */
    public static String suggestFileName(String senderName) {
        String name = senderName == null ? "" : senderName.strip()
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
                .replace("Ä", "Ae").replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss")
                .replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");

        if (name.length() > 60) {
            name = name.substring(0, 60).replaceAll("-+$", "");
        }

        return name.isEmpty() ? "eNoVA-Einstellungen.zip" : "eNoVA-Einstellungen-" + name + ".zip";
    }

    // ---------------------------------------------------------------- Import

    /**
     * Entpackt und prüft ein Paket, ohne etwas im Programmverzeichnis zu verändern.
     * Das Ergebnis muss mit {@link #discard(ImportPackage)} oder {@link #apply} aufgeräumt werden.
     */
    public static ImportPackage read(Path zipFile) throws AppException {
        Path work = createTempDirectory();

        try {
            unzip(zipFile, work);

            Path manifestFile = work.resolve(MANIFEST_FILE);

            if (!Files.isRegularFile(manifestFile)) {
                throw invalid(zipFile, "Die Datei ist kein vom eNoVA-Editor exportiertes Einstellungs-Paket.");
            }

            Properties manifest = new Properties();

            try (Reader reader = Files.newBufferedReader(manifestFile, StandardCharsets.UTF_8)) {
                manifest.load(reader);
            }

            if (!String.valueOf(FORMAT_VERSION).equals(manifest.getProperty("format"))) {
                throw invalid(zipFile, "Das Einstellungs-Paket hat ein unbekanntes Format. "
                        + "Bitte verwenden Sie eine aktuelle Version des eNoVA-Editors.");
            }

            if (!Files.isRegularFile(work.resolve(SettingsStore.SENDER_FILE))) {
                throw invalid(zipFile, "Im Einstellungs-Paket fehlt die Datei sender-config.xml.");
            }

            Settings settings = new SettingsStore(work).load();
            String problem = SettingsStore.validate(settings);

            if (problem != null) {
                throw invalid(zipFile, "Das Einstellungs-Paket ist unvollständig: " + problem);
            }

            boolean central = "zentral".equals(manifest.getProperty("sachbearbeiter"));
            Path caseworkers = work.resolve(CASEWORKERS_FILE);
            List<String> names = List.of();

            if (central) {
                if (!Files.isRegularFile(caseworkers)) {
                    throw invalid(zipFile, "Im Einstellungs-Paket fehlt die Sachbearbeiter-Liste caseworkers.xml.");
                }

                names = new CaseworkerConfigLoader().load(caseworkers).stream()
                        .map(entry -> entry.name())
                        .toList();
            } else {
                Files.deleteIfExists(caseworkers);
            }

            return new ImportPackage(
                    work,
                    settings,
                    central,
                    names,
                    manifest.getProperty("version", ""),
                    manifest.getProperty("exportiert", "")
            );
        } catch (AppException e) {
            deleteRecursively(work);
            throw e;
        } catch (IOException | RuntimeException e) {
            deleteRecursively(work);
            throw new AppException(
                    "Das Einstellungs-Paket konnte nicht gelesen werden.",
                    List.of(new ErrorDetail("Datei", zipFile.toString())),
                    e
            );
        }
    }

    private static void unzip(Path zipFile, Path work) throws IOException, AppException {
        Set<String> allowed = new HashSet<>(CONFIG_FILES);
        allowed.add(MANIFEST_FILE);
        Set<String> seen = new HashSet<>();

        try (InputStream in = Files.newInputStream(zipFile); ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;

            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();

                // Nur bekannte Dateinamen ohne Pfad; alles andere wird ignoriert.
                if (entry.isDirectory() || !allowed.contains(name)) {
                    continue;
                }

                if (!seen.add(name)) {
                    throw invalid(zipFile, "Das Einstellungs-Paket enthält die Datei " + name + " mehrfach.");
                }

                Path target = work.resolve(name);

                try (OutputStream out = Files.newOutputStream(target)) {
                    byte[] buffer = new byte[8192];
                    long total = 0;
                    int read;

                    while ((read = zip.read(buffer)) > 0) {
                        total += read;

                        if (total > MAX_ENTRY_SIZE) {
                            throw invalid(zipFile, "Die Datei " + name + " im Einstellungs-Paket ist zu groß.");
                        }

                        out.write(buffer, 0, read);
                    }
                }
            }
        }
    }

    /**
     * Übernimmt ein geprüftes Paket ins Programmverzeichnis. Ersetzte Dateien werden als
     * {@code <datei>.vor-import} gesichert.
     */
    public static void apply(ImportPackage importPackage, Path applicationDirectory) throws AppException {
        try {
            for (String fileName : CONFIG_FILES) {
                Path source = importPackage.directory().resolve(fileName);
                Path target = applicationDirectory.resolve(fileName);

                if (fileName.equals(CASEWORKERS_FILE) && !importPackage.centralCaseworkers()) {
                    CaseworkerStore.moveToBackup(target);
                    continue;
                }

                if (!Files.isRegularFile(source)) {
                    continue;
                }

                if (Files.isRegularFile(target)) {
                    Files.copy(target, target.resolveSibling(fileName + IMPORT_BACKUP_SUFFIX),
                            StandardCopyOption.REPLACE_EXISTING);
                }

                Path temp = Files.createTempFile(applicationDirectory, ".enova-", ".tmp");

                try {
                    Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
        } catch (IOException e) {
            throw new AppException(
                    "Die Einstellungen konnten nicht vollständig übernommen werden. "
                            + "Die vorherigen Dateien liegen als *" + IMPORT_BACKUP_SUFFIX + " im Programmverzeichnis.",
                    List.of(new ErrorDetail("Verzeichnis", applicationDirectory.toString())),
                    e
            );
        } finally {
            discard(importPackage);
        }
    }

    public static void discard(ImportPackage importPackage) {
        if (importPackage != null) {
            deleteRecursively(importPackage.directory());
        }
    }

    // ---------------------------------------------------------------- Hilfsfunktionen

    private static AppException invalid(Path zipFile, String message) {
        return new AppException(message, List.of(new ErrorDetail("Datei", zipFile.toString())));
    }

    private static Path createTempDirectory() throws AppException {
        try {
            return Files.createTempDirectory("enova-einstellungen-");
        } catch (IOException e) {
            throw new AppException("Es konnte kein temporäres Verzeichnis angelegt werden.", List.of(), e);
        }
    }

    private static void deleteRecursively(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }

        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
            // Temporäre Dateien werden spätestens vom Betriebssystem aufgeräumt.
        }
    }
}
