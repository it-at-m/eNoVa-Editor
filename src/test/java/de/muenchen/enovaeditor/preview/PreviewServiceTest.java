package de.muenchen.enovaeditor.preview;

import de.muenchen.enovaeditor.config.preview.PreviewConfig;
import de.muenchen.enovaeditor.config.preview.PreviewConfig.Storage;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreviewServiceTest {

    private static final String HTML = """
            <!DOCTYPE html>
            <html lang="de"><head><meta charset="UTF-8"/><title>Vorschau</title></head>
            <body><p>Vorkaufsrecht Flurstück 123/4</p></body></html>
            """;

    private static final String DONE = "Nachricht geöffnet";

    @TempDir
    Path workDirectory;

    private Path inputFolder;
    private Path tempFolder;
    private Path htmlPath;
    private Path pdfPath;
    private PreviewService service;

    @BeforeEach
    void setUp() throws IOException {
        inputFolder = Files.createDirectory(workDirectory.resolve("eingang"));
        tempFolder = Files.createDirectory(workDirectory.resolve("tmp"));
        htmlPath = inputFolder.resolve("nachricht-20261214120000000.htm");
        pdfPath = inputFolder.resolve("nachricht-20261214120000000.pdf");
        service = new PreviewService(tempFolder);
    }

    @Test
    void inputFolderKeepsAndShowsBothFiles() throws Exception {
        PreviewService.Result result = run(view(Storage.INPUT_FOLDER, true, Storage.INPUT_FOLDER, true));

        assertTrue(Files.exists(htmlPath));
        assertTrue(Files.exists(pdfPath));
        assertEquals(List.of(htmlPath, pdfPath), result.filesToShow());
        assertEquals(List.of("HTML-Datei", "PDF-Datei"), labels(result.savedFiles()));
        assertTrue(result.warnings().isEmpty());
        assertEquals(0, sessionFolders().size());
    }

    @Test
    void tempStoragePutsBothFilesIntoOnePrivateSessionFolder() throws Exception {
        PreviewService.Result result = run(view(Storage.TEMP, false, Storage.TEMP, false));

        Path sessionFolder = onlySessionFolder();
        assertTrue(Files.exists(sessionFolder.resolve(htmlPath.getFileName())));
        assertTrue(Files.exists(sessionFolder.resolve(pdfPath.getFileName())));
        assertFalse(Files.exists(htmlPath));
        assertTrue(result.filesToShow().isEmpty());

        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(sessionFolder)));
        }
    }

    @Test
    void htmlWithoutStorageAndDisplayIsNeverWritten() throws Exception {
        PreviewService.Result result = run(view(Storage.NONE, false, Storage.INPUT_FOLDER, true));

        assertEquals(List.of(pdfPath), files(inputFolder));
        assertEquals(0, sessionFolders().size());
        assertEquals(List.of(pdfPath), result.filesToShow());
    }

    @Test
    void htmlWithoutStorageButWithDisplayIsWrittenOnlyForTheBrowser() throws Exception {
        PreviewService.Result result = run(view(Storage.NONE, true, Storage.INPUT_FOLDER, true));

        Path temporaryHtml = onlySessionFolder().resolve(htmlPath.getFileName());
        assertTrue(Files.exists(temporaryHtml));
        assertEquals(List.of(pdfPath), files(inputFolder));
        assertEquals(List.of(temporaryHtml, pdfPath), result.filesToShow());
    }

    @Test
    void pdfWithoutStorageButWithDisplayIsWrittenOnlyForDisplay() throws Exception {
        PreviewService.Result result = run(view(Storage.INPUT_FOLDER, false, Storage.NONE, true));

        Path temporaryPdf = onlySessionFolder().resolve(pdfPath.getFileName());
        assertTrue(Files.exists(temporaryPdf));
        assertEquals(List.of(htmlPath), files(inputFolder));
        assertEquals(List.of(temporaryPdf), result.filesToShow());
        assertEquals(List.of("HTML-Datei"), labels(result.savedFiles()));
    }

    @Test
    void nothingStoredOrShownWritesNoFile() throws Exception {
        PreviewService.Result result = run(view(Storage.NONE, false, Storage.NONE, false));

        assertEquals(List.of(), files(inputFolder));
        assertEquals(0, sessionFolders().size());
        assertTrue(result.filesToShow().isEmpty());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void failedPdfLeavesNoHtmlAndKeepsTheExistingPdf() throws Exception {
        Files.writeString(pdfPath, "schon vorhanden");

        PreviewService.Result result = run(view(Storage.NONE, false, Storage.INPUT_FOLDER, true));

        assertEquals(List.of(pdfPath), files(inputFolder));
        assertEquals(0, sessionFolders().size());
        assertEquals("schon vorhanden", Files.readString(pdfPath));
        assertEquals(1, result.warnings().size());
        assertEquals(DONE + " – PDF fehlgeschlagen", result.warnings().getFirst().title());
        assertTrue(result.filesToShow().isEmpty());
    }

    @Test
    void failedPdfKeepsAndShowsTheStoredHtml() throws Exception {
        Files.writeString(pdfPath, "schon vorhanden");

        PreviewService.Result result = run(
                view(Storage.INPUT_FOLDER, true, Storage.INPUT_FOLDER, true),
                List.of(new ErrorDetail("Gespeicherte XML-Datei", "antwort.xml"))
        );

        assertTrue(Files.exists(htmlPath));
        assertEquals(List.of(htmlPath), result.filesToShow());
        assertEquals(1, result.warnings().size());
        assertEquals(
                List.of("Gespeicherte XML-Datei", "HTML-Datei"),
                labels(result.warnings().getFirst().savedFiles())
        );
    }

    @Test
    void failedHtmlStorageIsNotRetriedInTheTempFolder() throws Exception {
        PreviewConfig.View view = view(Storage.INPUT_FOLDER, true, Storage.NONE, false);

        PreviewService.Result result = service.finish(HTML, null, htmlPath, view, DONE, List.of());

        assertEquals(0, sessionFolders().size());
        assertTrue(result.filesToShow().isEmpty());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void sessionFolderIsRecreatedAfterTheSystemRemovedIt() throws Exception {
        PreviewConfig.View temp = view(Storage.TEMP, false, Storage.NONE, false);
        run(temp);

        Path firstFolder = onlySessionFolder();
        try (Stream<Path> content = Files.list(firstFolder)) {
            for (Path file : content.toList()) {
                Files.delete(file);
            }
        }
        Files.delete(firstFolder);

        run(temp);

        assertTrue(Files.exists(onlySessionFolder().resolve(htmlPath.getFileName())));
    }

    private PreviewService.Result run(PreviewConfig.View view) throws AppException {
        return run(view, List.of());
    }

    private PreviewService.Result run(PreviewConfig.View view, List<ErrorDetail> alreadySaved) throws AppException {
        Path storedHtml = service.writeStoredHtml(HTML, htmlPath, view);

        return service.finish(HTML, storedHtml, htmlPath, view, DONE, alreadySaved);
    }

    private static PreviewConfig.View view(Storage htmlStorage, boolean showHtml, Storage pdfStorage, boolean showPdf) {
        return new PreviewConfig.View(
                new PreviewConfig.Target(htmlStorage, showHtml),
                new PreviewConfig.Target(pdfStorage, showPdf)
        );
    }

    private List<Path> sessionFolders() throws IOException {
        try (Stream<Path> folders = Files.list(tempFolder)) {
            return folders.filter(folder -> folder.getFileName().toString().startsWith("eNoVA-Editor-")).toList();
        }
    }

    private Path onlySessionFolder() throws IOException {
        List<Path> folders = sessionFolders();
        assertEquals(1, folders.size());
        return folders.getFirst();
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> content = Files.list(folder)) {
            return content.toList();
        }
    }

    private static List<String> labels(List<ErrorDetail> details) {
        return details.stream().map(ErrorDetail::label).toList();
    }
}
