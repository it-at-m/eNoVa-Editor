package de.muenchen.enovaeditor.config;

import de.muenchen.enovaeditor.browser.BrowserOpener;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.error.ProblemDialog;
import javafx.scene.control.Alert;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class InstallLocationCheck {

    private static final String FOLDER_PREFIX = "enova-editor";
    private static final String INSTALL_DIR_VARIABLE = "ENOVA_INSTALL_DIR";
    private static final URI INSTALLATION_GUIDE = URI.create("https://enova-editor.oss.muenchen.de/#installation");

    private InstallLocationCheck() {
    }

    public static boolean check() throws AppException {
        Path programDirectory = programDirectory();
        String programFiles = System.getenv("ProgramFiles");
        String installDir = System.getenv(INSTALL_DIR_VARIABLE);
        boolean installDirSet = installDir != null && !installDir.isBlank();

        // Start aus der Entwicklungsumgebung oder ohne Windows: keine Prüfung.
        if (programDirectory == null || programFiles == null || programFiles.isBlank()) {
            return true;
        }

        try {
            if (isAllowed(programDirectory, Path.of(programFiles))
                    || installDirSet && isAllowedByVariable(programDirectory, Path.of(installDir))) {
                return true;
            }
        } catch (IOException | InvalidPathException e) {
            List<ErrorDetail> details = new ArrayList<>(List.of(
                    new ErrorDetail("Programmverzeichnis", programDirectory.toString()),
                    new ErrorDetail("Umgebungsvariable ProgramFiles", programFiles)
            ));
            if (installDirSet) {
                details.add(new ErrorDetail("Umgebungsvariable " + INSTALL_DIR_VARIABLE, installDir));
            }
            throw new AppException("Das Installationsverzeichnis konnte nicht geprüft werden.", details, e);
        }

        showWrongLocation(programDirectory, programFiles, installDirSet ? installDir : null);
        return false;
    }

    public static Path programDirectory() throws AppException {
        try {
            Path location = Path.of(
                    InstallLocationCheck.class
                            .getProtectionDomain()
                            .getCodeSource()
                            .getLocation()
                            .toURI()
            ).toAbsolutePath().normalize();

            if (!Files.isRegularFile(location)) {
                return null;
            }

            // Aufbau der Installation: <Programmverzeichnis>\app\app-libs\eNoVA-editor-<version>.jar
            Path directory = location.getParent();

            for (int level = 0; level < 2 && directory.getParent() != null; level++) {
                directory = directory.getParent();
            }

            return directory;

        } catch (URISyntaxException | InvalidPathException e) {
            throw new AppException(
                    "Das Programmverzeichnis konnte nicht ermittelt werden.",
                    List.of(),
                    e
            );
        }
    }

    public static boolean isAllowed(Path programDirectory, Path programFiles) throws IOException {
        Path directory = realPath(programDirectory);
        Path base = realPath(programFiles);

        if (!directory.startsWith(base) || directory.getNameCount() <= base.getNameCount()) {
            return false;
        }

        return directory.getName(base.getNameCount())
                .toString()
                .toLowerCase(Locale.ROOT)
                .startsWith(FOLDER_PREFIX);
    }

    // Ausweg für eine abweichende zentrale Installation, z. B. auf einem Netzlaufwerk.
    public static boolean isAllowedByVariable(Path programDirectory, Path installDir) throws IOException {
        return realPath(programDirectory).startsWith(realPath(installDir));
    }

    // Echter Pfad, damit z. B. C:\Programme als C:\Program Files gilt; nicht vorhandene Ordner werden angehängt.
    private static Path realPath(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();

        if (Files.exists(absolute)) {
            return absolute.toRealPath();
        }

        Path parent = absolute.getParent();
        return parent == null ? absolute : realPath(parent).resolve(absolute.getFileName());
    }

    private static void showWrongLocation(Path programDirectory, String programFiles, String installDir) {
        Hyperlink guideLink = new Hyperlink("Installationsanleitung");
        guideLink.setOnAction(event -> openGuide());

        VBox content = new VBox(
                8,
                createLabel("Der eNoVA-Editor ist nicht im vorgesehenen Verzeichnis installiert und wird beendet."),
                createLabel("Installiert in: " + programDirectory),
                createLabel("Erwartet: " + Path.of(programFiles, "eNoVA-Editor") + "* (Groß-/Kleinschreibung egal)")
        );

        if (installDir != null) {
            content.getChildren().add(createLabel(INSTALL_DIR_VARIABLE + ": " + installDir));
        }

        content.getChildren().add(guideLink);

        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Falsches Installationsverzeichnis");
        alert.setHeaderText(null);
        alert.getDialogPane().setContent(content);
        alert.getDialogPane().setPrefWidth(700);
        alert.showAndWait();
    }

    private static void openGuide() {
        try {
            new BrowserOpener().open(INSTALLATION_GUIDE);
        } catch (Exception exception) {
            ProblemDialog.show(Alert.AlertType.WARNING, "Installationsanleitung konnte nicht geöffnet werden",
                    "Öffnen Sie die Adresse bei Bedarf manuell im Browser.", exception,
                    List.of(new ErrorDetail("Adresse", INSTALLATION_GUIDE.toString())));
        }
    }

    private static Label createLabel(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        return label;
    }
}
