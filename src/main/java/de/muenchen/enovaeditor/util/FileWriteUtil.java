package de.muenchen.enovaeditor.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

public final class FileWriteUtil {

    @FunctionalInterface
    public interface Content {
        void writeTo(OutputStream out) throws IOException;
    }

    private FileWriteUtil() {
    }

    // Unter dem Zielnamen erscheint nur eine vollständige Datei.
    public static void writeSafely(Path targetPath, boolean replaceExisting, Content content) throws IOException {
        if (!replaceExisting && Files.exists(targetPath)) {
            throw new FileAlreadyExistsException(targetPath.toString());
        }

        Path tempFile = Files.createTempFile(targetPath.toAbsolutePath().getParent(), ".enova-", ".tmp");

        try {
            try (OutputStream out = Files.newOutputStream(tempFile, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                content.writeTo(out);
            }

            if (replaceExisting) {
                replace(tempFile, targetPath);
            } else {
                Files.move(tempFile, targetPath);
            }
        } catch (IOException | RuntimeException exception) {
            deleteTempFile(tempFile, exception);
            throw exception;
        }
    }

    public static String failureMessage(String subject, IOException exception) {
        return switch (exception) {
            case FileAlreadyExistsException e ->
                    subject + " konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.";
            case AccessDeniedException e ->
                    subject + " konnte nicht gespeichert werden, weil der Schreibzugriff verweigert wurde. Bitte überprüfen Sie die Zugriffsrechte am Zielpfad.";
            case NoSuchFileException e ->
                    subject + " konnte nicht gespeichert werden, weil ein Bestandteil des Zielpfads nicht vorhanden ist.";
            case FileSystemException e ->
                    subject + " konnte wegen eines Dateisystemfehlers nicht gespeichert werden.";
            default -> subject + " konnte nicht gespeichert werden.";
        };
    }

    private static void replace(Path tempFile, Path targetPath) throws IOException {
        try {
            Files.move(tempFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteTempFile(Path tempFile, Exception failure) {
        try {
            Files.deleteIfExists(tempFile);
        } catch (IOException e) {
            failure.addSuppressed(e);
            // Bleibt sie gesperrt, wird sie spätestens beim Beenden gelöscht.
            tempFile.toFile().deleteOnExit();
        }
    }
}
