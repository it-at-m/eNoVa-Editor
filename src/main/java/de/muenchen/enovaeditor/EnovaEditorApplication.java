package de.muenchen.enovaeditor;

import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfoLoader;
import de.muenchen.enovaeditor.error.ProblemDialog;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.List;
import java.util.Objects;

public class EnovaEditorApplication extends Application {

    private static final double INITIAL_WIDTH = 800;
    private static final double INITIAL_HEIGHT = 600;

    private MainController controller;
    private int exitCode;

    @Override
    public void start(Stage stage) {
        try {
            FXMLLoader fxmlLoader =
                    new FXMLLoader(EnovaEditorApplication.class.getResource("main-view.fxml"));

            Parent root = fxmlLoader.load();
            controller = fxmlLoader.getController();

            Node resizeIndicator = (Node) fxmlLoader.getNamespace().get("resizeIndicator");
            resizeIndicator.visibleProperty().bind(stage.resizableProperty()
                    .and(stage.maximizedProperty().not())
                    .and(stage.fullScreenProperty().not()));
            resizeIndicator.managedProperty().bind(resizeIndicator.visibleProperty());

            Scene scene = new Scene(
                    root,
                    INITIAL_WIDTH,
                    INITIAL_HEIGHT
            );

            stage.setTitle(
                "eNoVA Editor – Version "
                        + new ManufacturerInfoLoader().load().version()
                );

            stage.getIcons().add(
                    new Image(
                            Objects.requireNonNull(
                                    EnovaEditorApplication.class.getResourceAsStream("icon.png"),
                                    "icon.png not found"
                            )
                    )
            );

            Window.getWindows().addListener((ListChangeListener<Window>) change -> {
                while (change.next()) {
                    for (Window window : change.getAddedSubList()) {
                        if (window instanceof Stage dialogStage && dialogStage != stage) {
                            dialogStage.getIcons().setAll(stage.getIcons());
                        }
                    }
                }
            });

            controller.loadStartupConfiguration();

            stage.setScene(scene);
            stage.show();
            controller.startPlugins();

        } catch (Exception exception) {
            exitCode = 1;
            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Programm konnte nicht gestartet werden",
                    "Der Programmstart wird beendet.",
                    exception,
                    List.of()
            );
            Platform.exit();
        }
    }

    @Override
    public void stop() {
        if (controller != null) {
            controller.stopPlugins();
        }
        // Ein Plug-in kann trotz stop() Threads offen lassen, die die JVM ohne Fenster weiterlaufen ließen.
        System.exit(exitCode);
    }
}
