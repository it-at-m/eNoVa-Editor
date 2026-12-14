package de.muenchen.enovaeditor.preview;

import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.config.preview.PreviewConfig;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.pdf.PdfWriter;
import de.muenchen.enovaeditor.template.HtmlWriter;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class PreviewService {

    public record Warning(String title, String text, AppException exception, List<ErrorDetail> savedFiles) {
    }

    public record Result(List<Path> filesToShow, List<ErrorDetail> savedFiles, List<Warning> warnings) {
    }

    private final HtmlWriter htmlWriter = new HtmlWriter();
    private final PdfWriter pdfWriter = new PdfWriter();

    // null: Temp-Ordner des Systems, erst bei Bedarf ermittelt (ein ungültiges TMPDIR stört nur dann).
    private final Path tempDirectory;

    private Path sessionTempDirectory;

    public PreviewService() {
        this(null);
    }

    PreviewService(Path tempDirectory) {
        this.tempDirectory = tempDirectory;
    }

    public Path writeStoredHtml(String html, Path defaultHtmlPath, PreviewConfig.View view) throws AppException {

        if (view.html().storage() == PreviewConfig.Storage.NONE) {
            return null;
        }

        Path directory = previewDirectory(defaultHtmlPath, view.html().storage());

        return htmlWriter.write(html, directory.resolve(defaultHtmlPath.getFileName()));
    }

    public Result finish(
            String html,
            Path savedHtmlFile,
            Path defaultHtmlPath,
            PreviewConfig.View view,
            String pdfFailureTitle,
            List<ErrorDetail> alreadySaved
    ) {
        List<ErrorDetail> savedFiles = new ArrayList<>(alreadySaved);
        List<Warning> warnings = new ArrayList<>();
        Path htmlFile = savedHtmlFile;
        Path pdfFile = null;

        if (htmlFile != null) {
            savedFiles.add(new ErrorDetail("HTML-Datei", htmlFile.toString()));
        }

        if (view.pdf().storage() != PreviewConfig.Storage.NONE) {
            try {
                pdfFile = writePdf(html, defaultHtmlPath, view.pdf().storage());
                savedFiles.add(new ErrorDetail("PDF-Datei", pdfFile.toString()));
            } catch (AppException exception) {
                warnings.add(new Warning(
                        pdfFailureTitle,
                        "Die übrigen Dateien wurden gespeichert. Das PDF konnte nicht erstellt werden.",
                        exception,
                        List.copyOf(savedFiles)
                ));
            }
        }

        if (htmlFile == null && view.html().show()) {
            try {
                htmlFile = writeTemporaryHtml(html, defaultHtmlPath);
                htmlFile.toFile().deleteOnExit();
            } catch (AppException exception) {
                warnings.add(new Warning(
                        "Vorschau konnte nicht erstellt werden",
                        "Die HTML-Datei für die Vorschau konnte im Temp-Ordner nicht angelegt werden.",
                        exception,
                        List.copyOf(savedFiles)
                ));
            }
        }

        List<Path> filesToShow = new ArrayList<>();

        if (view.html().show() && htmlFile != null) {
            filesToShow.add(htmlFile);
        }

        if (view.pdf().show() && pdfFile != null) {
            filesToShow.add(pdfFile);
        }

        return new Result(filesToShow, savedFiles, warnings);
    }

    private Path writeTemporaryHtml(String html, Path defaultHtmlPath) throws AppException {
        Path htmlFile = null;

        try {
            htmlFile = previewDirectory(defaultHtmlPath, PreviewConfig.Storage.NONE).resolve(defaultHtmlPath.getFileName());

            return htmlWriter.write(html, htmlFile);
        } catch (AppException exception) {
            // Eine angefangene Datei entfernen, eine schon vorhandene nicht.
            if (htmlFile != null && !(exception.getCause() instanceof FileAlreadyExistsException)) {
                deleteTemporaryHtml(htmlFile);
            }

            throw exception;
        }
    }

    private Path writePdf(String html, Path defaultHtmlPath, PreviewConfig.Storage storage) throws AppException {
        String htmlName = defaultHtmlPath.getFileName().toString();
        String pdfName = htmlName.substring(0, htmlName.lastIndexOf('.')) + ".pdf";
        Path pdfFile = previewDirectory(defaultHtmlPath, storage).resolve(pdfName);

        return pdfWriter.write(html, defaultHtmlPath.toAbsolutePath().toUri().toString(), pdfFile);
    }

    private Path previewDirectory(Path defaultPath, PreviewConfig.Storage storage) throws AppException {

        if (storage == PreviewConfig.Storage.INPUT_FOLDER) {
            return defaultPath.toAbsolutePath().getParent();
        }

        // Neu anlegen, falls das System den Ordner während der Sitzung aufgeräumt hat.
        if (sessionTempDirectory == null || !Files.isDirectory(sessionTempDirectory)) {
            Path baseDirectory = tempDirectory != null ? tempDirectory : ApplicationPaths.getTempDirectory();

            try {
                // Eigener Ordner je Sitzung: unter POSIX nur für den Besitzer lesbar.
                sessionTempDirectory = Files.createTempDirectory(baseDirectory, "eNoVA-Editor-");
            } catch (IOException e) {
                throw new AppException(
                        "Der Temp-Ordner konnte nicht angelegt werden.",
                        List.of(new ErrorDetail("Temp-Ordner", baseDirectory.toString())),
                        e
                );
            }
        }

        return sessionTempDirectory;
    }

    private void deleteTemporaryHtml(Path htmlFile) {
        try {
            Files.deleteIfExists(htmlFile);
        } catch (IOException e) {
            // Bleibt sie gesperrt, wird sie spätestens beim Beenden gelöscht.
            htmlFile.toFile().deleteOnExit();
        }
    }
}
