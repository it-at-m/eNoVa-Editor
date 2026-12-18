package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.error.ProblemDialog;
import de.muenchen.enovaeditor.plugin.api.CancelledByUserException;
import de.muenchen.enovaeditor.plugin.api.GeneratedAnswer;
import de.muenchen.enovaeditor.plugin.api.AnswerProcessor;
import javafx.concurrent.Task;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Alert;

import java.nio.file.Path;
import java.util.List;

public class EditorPlugins {

    private PluginHost host = new PluginHost(List.of());
    private Thread processing;

    public void start() {
        try {
            host = PluginHost.start(ApplicationPaths.getApplicationDirectory(), EditorPlugins::showStartProblem);
        } catch (AppException exception) {
            showStartProblem(exception);
        }
    }

    public void processAnswer(Scene scene, Path xmlFile) {
        if (!host.has(AnswerProcessor.class)) {
            return;
        }
        GeneratedAnswer answer = () -> xmlFile;
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                host.forEach(AnswerProcessor.class, processor -> processor.process(answer));
                return null;
            }
        };
        task.setOnSucceeded(event -> unlock(scene));
        task.setOnFailed(event -> {
            unlock(scene);
            if (!(task.getException() instanceof CancelledByUserException)) {
                showProcessingProblem(task.getException(), xmlFile);
            }
        });
        // Gesperrt, damit nicht zwei Läufe gleichzeitig Dialoge zeigen und Meldungen zum falschen Fall erscheinen.
        scene.getRoot().setDisable(true);
        scene.setCursor(Cursor.WAIT);
        processing = Thread.ofPlatform().name("enova-answer-processing").daemon().start(task);
    }

    public void stop() {
        if (processing != null) {
            processing.interrupt();
        }
        host.stop();
    }

    private static void unlock(Scene scene) {
        scene.setCursor(null);
        scene.getRoot().setDisable(false);
    }

    private static void showProcessingProblem(Throwable problem, Path xmlFile) {
        ProblemDialog.show(
                Alert.AlertType.ERROR,
                "Weiterverarbeitung fehlgeschlagen",
                "Die Antwort wurde gespeichert, aber nicht vollständig weiterverarbeitet.",
                problem,
                List.of(new ErrorDetail("Gespeicherte XML-Datei", xmlFile.toString()))
        );
    }

    private static void showStartProblem(AppException problem) {
        ProblemDialog.show(
                Alert.AlertType.WARNING,
                "Plug-in nicht geladen",
                "Der Editor arbeitet ohne dieses Plug-in weiter.",
                problem,
                List.of()
        );
    }
}
