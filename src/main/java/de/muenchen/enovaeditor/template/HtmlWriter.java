package de.muenchen.enovaeditor.template;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

public class HtmlWriter {

    public Path write(String html, Path outputPath) throws AppException {

        Writer writer;

        try {
            writer = Files.newBufferedWriter(
                    outputPath,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
            );
        } catch (IOException e) {
            throw writeException(failureMessage(e), outputPath, e);
        }

        try (writer) {
            writer.write(html);
        } catch (IOException e) {
            deleteCreatedFile(outputPath, e);
            throw writeException(failureMessage(e), outputPath, e);
        }

        return outputPath;
    }

    private static String failureMessage(IOException exception) {
        return switch (exception) {
            case FileAlreadyExistsException e ->
                    "Die HTML-Datei konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.";
            case AccessDeniedException e ->
                    "Die HTML-Datei konnte nicht gespeichert werden, weil der Schreibzugriff verweigert wurde. Bitte überprüfen Sie die Zugriffsrechte am Zielpfad.";
            case NoSuchFileException e ->
                    "Die HTML-Datei konnte nicht gespeichert werden, weil ein Bestandteil des Zielpfads nicht vorhanden ist.";
            case FileSystemException e ->
                    "Die HTML-Datei konnte wegen eines Dateisystemfehlers nicht gespeichert werden.";
            default -> "Die HTML-Datei konnte nicht erfolgreich gespeichert werden.";
        };
    }

    private static void deleteCreatedFile(Path file, IOException writeFailure) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            writeFailure.addSuppressed(e);
            // Bleibt sie gesperrt, wird sie spätestens beim Beenden gelöscht.
            file.toFile().deleteOnExit();
        }
    }

    private AppException writeException(String message, Path outputPath, IOException cause) {
        return new AppException(
                message,
                List.of(new ErrorDetail("Zieldatei", outputPath.toString())),
                cause
        );
    }
}
