package de.muenchen.enovaeditor.browser;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;

public class DesktopOpener {

    public void openInBrowser(Path htmlFile) throws AppException {
        Path absolutePath = htmlFile.toAbsolutePath().normalize();
        URI uri = toBrowserUri(absolutePath.toUri());
        browse(uri, htmlFileDetail(absolutePath),
                "Die HTML-Datei konnte nicht im Standardbrowser geöffnet werden.");
    }

    public void openInBrowser(URI uri) throws AppException {
        URI browserUri = toBrowserUri(uri);
        browse(browserUri, List.of(new ErrorDetail("Adresse", browserUri.toString())),
                "Die Seite konnte nicht im Standardbrowser geöffnet werden.");
    }

    public void openFile(Path file) throws AppException {
        Path absolutePath = file.toAbsolutePath().normalize();
        List<ErrorDetail> details = List.of(new ErrorDetail("Datei", absolutePath.toString()));

        if (!Desktop.isDesktopSupported()) {
            throw new AppException(
                    "Das Öffnen von Dateien wird auf diesem System nicht unterstützt.",
                    details
            );
        }

        try {
            Desktop desktop = Desktop.getDesktop();

            if (!desktop.isSupported(Desktop.Action.OPEN)) {
                throw new AppException(
                        "Auf diesem System kann kein Programm zum Anzeigen der Datei geöffnet werden.",
                        details
                );
            }

            desktop.open(absolutePath.toFile());

        } catch (AppException e) {
            throw e;
        } catch (IOException e) {
            throw new AppException(
                    "Die Datei konnte nicht mit dem zugeordneten Programm geöffnet werden.",
                    details,
                    e
            );
        } catch (SecurityException e) {
            throw new AppException(
                    "Der Zugriff auf das zugeordnete Programm wurde verweigert.",
                    details,
                    e
            );
        } catch (IllegalArgumentException e) {
            throw new AppException(
                    "Die zu öffnende Datei existiert nicht.",
                    details,
                    e
            );
        } catch (UnsupportedOperationException e) {
            throw new AppException(
                    "Auf diesem System kann kein Programm zum Anzeigen der Datei geöffnet werden.",
                    details,
                    e
            );
        }
    }

    private URI toBrowserUri(URI uri) {

        if (!"file".equalsIgnoreCase(uri.getScheme())) {
            return uri;
        }

        String authority = uri.getRawAuthority();

        if (authority == null || authority.isBlank() || "localhost".equalsIgnoreCase(authority)) {
            return uri;
        }

        String rawPath = uri.getRawPath() != null
                ? uri.getRawPath()
                : "";

        StringBuilder newUri = new StringBuilder()
                .append("file://///")
                .append(authority)
                .append(rawPath);

        if (uri.getRawQuery() != null) {
            newUri.append("?").append(uri.getRawQuery());
        }

        if (uri.getRawFragment() != null) {
            newUri.append("#").append(uri.getRawFragment());
        }

        return URI.create(newUri.toString());
    }

    private void browse(URI uri, List<ErrorDetail> details, String failureMessage) throws AppException {

        if (!Desktop.isDesktopSupported()) {
            throw new AppException(
                    "Das Öffnen im Browser wird auf diesem System nicht unterstützt.",
                    details
            );
        }

        try {
            Desktop desktop = Desktop.getDesktop();

            if (!desktop.isSupported(Desktop.Action.BROWSE)) {
                throw new AppException(
                        "Auf diesem System kann kein Standardbrowser geöffnet werden.",
                        details
                );
            }

            desktop.browse(uri);

        } catch (AppException e) {
            throw e;
        } catch (IOException e) {
            throw new AppException(
                    failureMessage,
                    details,
                    e
            );
        } catch (SecurityException e) {
            throw new AppException(
                    "Der Zugriff auf den Standardbrowser wurde verweigert.",
                    details,
                    e
            );
        } catch (UnsupportedOperationException e) {
            throw new AppException(
                    "Auf diesem System kann kein Standardbrowser geöffnet werden.",
                    details,
                    e
            );
        }
    }

    private List<ErrorDetail> htmlFileDetail(Path htmlFile) {
        return List.of(new ErrorDetail("HTML-Datei", htmlFile.toString()));
    }
}
