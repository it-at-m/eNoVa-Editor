package de.muenchen.enovaeditor.config.settings;

import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerConfigLoader;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerDialog;
import de.muenchen.enovaeditor.config.caseworker.CaseworkerStore;
import de.muenchen.enovaeditor.config.manufacturer.ManufacturerInfoLoader;
import de.muenchen.enovaeditor.config.output.LineEnding;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ProblemDialog;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Dialog „Einstellungen“: pflegt Absender, Zeilenenden, Hilfe-Adresse und Sachbearbeiter*innen
 * ohne XML-Kenntnisse. Gespeichert wird in dieselben Dateien, die die IT auch direkt bearbeiten kann.
 */
public final class SettingsDialog {

    private static final String HINT_STYLE = "-fx-text-fill: -fx-mid-text-color; -fx-font-size: 0.9em;";
    private static final String WARNING_STYLE = "-fx-background-color: #fff4e5; -fx-border-color: #f0a030; "
            + "-fx-border-radius: 4; -fx-background-radius: 4; -fx-padding: 10;";
    private static final String INTRO_STYLE = "-fx-background-color: #f4f7fa; -fx-border-color: #005a9c; "
            + "-fx-border-width: 0 0 0 4; -fx-padding: 10;";

    private final SettingsStore store;
    private final Settings initialSettings;
    private final boolean writable;
    private final String introText;

    private final Path caseworkersFile;
    private final boolean initiallyCentral;
    private final Document caseworkersDocument;
    private boolean caseworkersChanged;
    private List<CodelistEntry> telekommunikationsarten;

    private final Dialog<ButtonType> dialog = new Dialog<>();
    private final ButtonType saveButtonType = new ButtonType("Speichern", ButtonBar.ButtonData.OK_DONE);
    private final TextField senderNameField = new TextField();
    private final ComboBox<LineEnding> lineEndingComboBox = new ComboBox<>();
    private final TextField helpUrlField = new TextField();

    private final RadioButton centralRadio = new RadioButton("Zentrale Liste für alle Arbeitsplätze");
    private final RadioButton personalRadio = new RadioButton(
            "Jede*r pflegt die eigenen Kontaktdaten (Schaltfläche „Kontaktdaten“ im Editor)");
    private final ListView<Element> caseworkerList = new ListView<>();
    private final Button addButton = new Button("Hinzufügen");
    private final Button editButton = new Button("Bearbeiten");
    private final Button removeButton = new Button("Entfernen");

    private SettingsDialog(
            SettingsStore store,
            Settings initialSettings,
            boolean writable,
            String introText,
            Path caseworkersFile,
            Document caseworkersDocument
    ) {
        this.store = store;
        this.initialSettings = initialSettings;
        this.writable = writable;
        this.introText = introText;
        this.caseworkersFile = caseworkersFile;
        this.initiallyCentral = Files.exists(caseworkersFile);
        this.caseworkersDocument = caseworkersDocument;
    }

    /**
     * Zeigt den Dialog an.
     *
     * @param introText optionaler Hinweis oben im Dialog, z. B. beim ersten Start
     * @return {@code true}, wenn Einstellungen gespeichert wurden
     */
    public static boolean show(Window owner, SettingsStore store, String introText) throws AppException {
        Objects.requireNonNull(store, "store");

        Path caseworkersFile = store.directory().resolve(CaseworkerConfigLoader.CONFIG_FILE);

        SettingsDialog settingsDialog = new SettingsDialog(
                store,
                store.load(),
                store.isWritable(),
                introText,
                caseworkersFile,
                CaseworkerStore.loadOrCreate(caseworkersFile)
        );

        return settingsDialog.showAndWait(owner);
    }

    private boolean showAndWait(Window owner) {
        dialog.initOwner(owner);
        dialog.setTitle("Einstellungen");
        dialog.setHeaderText(null);
        dialog.setResizable(true);

        ButtonType cancelButtonType = new ButtonType(
                writable ? "Abbrechen" : "Schließen",
                ButtonBar.ButtonData.CANCEL_CLOSE
        );

        if (writable) {
            dialog.getDialogPane().getButtonTypes().setAll(saveButtonType, cancelButtonType);
        } else {
            dialog.getDialogPane().getButtonTypes().setAll(cancelButtonType);
        }

        dialog.getDialogPane().setContent(createContent());
        dialog.getDialogPane().setPrefWidth(660);

        fillForm();

        if (writable) {
            Button saveButton = (Button) dialog.getDialogPane().lookupButton(saveButtonType);
            saveButton.addEventFilter(ActionEvent.ACTION, event -> {
                if (!save()) {
                    event.consume();
                }
            });
        }

        dialog.setOnShown(event -> senderNameField.requestFocus());

        return dialog.showAndWait().orElse(cancelButtonType) == saveButtonType;
    }

    private VBox createContent() {
        VBox content = new VBox(15);
        content.setPadding(new Insets(5, 0, 0, 0));

        if (introText != null && !introText.isBlank()) {
            Label intro = wrappingLabel(introText);
            intro.setStyle(INTRO_STYLE);
            content.getChildren().add(intro);
        }

        if (!writable) {
            Label warning = wrappingLabel(
                    "Die Einstellungen können hier nur angezeigt werden, weil im Programmverzeichnis keine "
                            + "Schreibrechte bestehen. Bitte wenden Sie sich an Ihre IT oder starten Sie den "
                            + "eNoVA-Editor einmalig als Administrator*in, um die Einstellungen zu ändern."
            );
            warning.setStyle(WARNING_STYLE);
            content.getChildren().add(warning);
        }

        Tab generalTab = new Tab("Allgemein", padded(createGeneralTab()));
        Tab caseworkerTab = new Tab("Sachbearbeiter*innen", padded(createCaseworkerTab()));
        TabPane tabPane = new TabPane(generalTab, caseworkerTab);
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.setPrefHeight(390);
        VBox.setVgrow(tabPane, Priority.ALWAYS);
        content.getChildren().add(tabPane);

        HBox footer = new HBox(15);
        footer.setAlignment(Pos.CENTER_LEFT);

        if (writable) {
            Label required = new Label("* Pflichtfeld");
            required.setStyle(HINT_STYLE);
            footer.getChildren().add(required);
        }

        Label location = wrappingLabel("Gespeichert in: " + store.directory());
        location.setStyle(HINT_STYLE);
        HBox.setHgrow(location, Priority.ALWAYS);
        footer.getChildren().add(location);
        content.getChildren().add(footer);

        Button exportButton = new Button("Exportieren …");
        exportButton.setOnAction(event -> exportSettings());
        exportButton.setAccessibleHelp("Speichert die Einstellungen als ZIP-Datei, z. B. für einen anderen Rechner.");

        Button importButton = new Button("Importieren …");
        importButton.setOnAction(event -> importSettings());
        importButton.setDisable(!writable);
        importButton.setAccessibleHelp("Übernimmt Einstellungen aus einer exportierten ZIP-Datei.");

        Label transferHint = wrappingLabel("Einstellungen als ZIP-Datei auf andere Rechner übertragen.");
        transferHint.setStyle(HINT_STYLE);
        HBox.setHgrow(transferHint, Priority.ALWAYS);

        HBox transfer = new HBox(10, exportButton, importButton, transferHint);
        transfer.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().add(transfer);

        return content;
    }

    private static Node padded(Node node) {
        VBox box = new VBox(node);
        box.setPadding(new Insets(15, 5, 5, 5));
        VBox.setVgrow(node, Priority.ALWAYS);
        return box;
    }

    // ---------------------------------------------------------------- Reiter „Allgemein“

    private GridPane createGeneralTab() {
        GridPane grid = new GridPane();
        grid.setHgap(15);
        grid.setVgap(6);

        // Die Beschriftungsspalte soll nie abgeschnitten werden.
        ColumnConstraints labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(Region.USE_PREF_SIZE);
        ColumnConstraints fieldColumn = new ColumnConstraints();
        fieldColumn.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(labelColumn, fieldColumn);

        int row = 0;

        senderNameField.setPromptText("z. B. Gemeinde Musterstadt");
        senderNameField.setAccessibleText("Absender (Behörde bzw. Kommune)");
        row = addField(grid, row, "Absender*:", senderNameField,
                "Name Ihrer Behörde bzw. Kommune. Er wird in die XJustiz-Antwort übernommen.");

        configureLineEndingComboBox();
        row = addField(grid, row, "Zeilenenden XML:", lineEndingComboBox,
                "Nur ändern, wenn der Empfänger die Signatur als ungültig meldet – dann „Keine“ wählen.");

        helpUrlField.setPromptText("Standard-Hilfeseite");
        helpUrlField.setAccessibleText("Adresse der Online-Hilfe");
        addField(grid, row, "Online-Hilfe:", helpUrlField,
                "Adresse für den Link „Hilfe“. Leer lassen für die Standard-Hilfeseite.");

        senderNameField.setDisable(!writable);
        lineEndingComboBox.setDisable(!writable);
        helpUrlField.setDisable(!writable);

        return grid;
    }

    private int addField(GridPane grid, int row, String labelText, Node field, String hint) {
        Label label = new Label(labelText);
        label.setLabelFor(field);
        label.setMinWidth(Region.USE_PREF_SIZE);
        GridPane.setValignment(label, VPos.CENTER);

        if (field instanceof Control control) {
            control.setMaxWidth(Double.MAX_VALUE);
        }

        grid.add(label, 0, row);
        grid.add(field, 1, row);

        Label hintLabel = wrappingLabel(hint);
        hintLabel.setStyle(HINT_STYLE);
        GridPane.setMargin(hintLabel, new Insets(0, 0, 10, 0));
        grid.add(hintLabel, 1, row + 1);

        return row + 2;
    }

    private void configureLineEndingComboBox() {
        lineEndingComboBox.getItems().setAll(LineEnding.values());
        lineEndingComboBox.setAccessibleText("Zeilenenden der erzeugten XML-Datei");
        lineEndingComboBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(LineEnding lineEnding) {
                return lineEnding == null ? "" : describe(lineEnding);
            }

            @Override
            public LineEnding fromString(String value) {
                return null;
            }
        });
    }

    static String describe(LineEnding lineEnding) {
        return switch (lineEnding) {
            case CRLF -> "Windows (CRLF) – Standard";
            case LF -> "Linux/Unix (LF)";
            case CR -> "Alt-Mac (CR)";
            case NONE -> "Keine – alles in einer Zeile";
        };
    }

    // ---------------------------------------------------------------- Reiter „Sachbearbeiter*innen“

    private VBox createCaseworkerTab() {
        ToggleGroup mode = new ToggleGroup();
        centralRadio.setToggleGroup(mode);
        personalRadio.setToggleGroup(mode);
        centralRadio.setWrapText(true);
        personalRadio.setWrapText(true);

        Label centralHint = wrappingLabel(
                "Alle Arbeitsplätze wählen aus dieser Liste. Die Schaltfläche „Kontaktdaten“ wird nicht angezeigt.");
        centralHint.setStyle(HINT_STYLE);
        centralHint.setPadding(new Insets(0, 0, 0, 25));

        caseworkerList.setPrefHeight(170);
        caseworkerList.setPlaceholder(new Label("Noch keine Sachbearbeiter*innen angelegt."));
        caseworkerList.setCellFactory(listView -> new ListCell<>() {
            @Override
            protected void updateItem(Element entry, boolean empty) {
                super.updateItem(entry, empty);
                setText(empty || entry == null ? null : CaseworkerStore.describe(entry));
            }
        });
        caseworkerList.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !editButton.isDisabled()) {
                editSelected();
            }
        });
        VBox.setVgrow(caseworkerList, Priority.ALWAYS);

        addButton.setOnAction(event -> addCaseworker());
        editButton.setOnAction(event -> editSelected());
        removeButton.setOnAction(event -> removeSelected());
        removeButton.setStyle("-fx-text-fill: #c62828;");

        HBox buttons = new HBox(10, addButton, editButton, removeButton);

        VBox centralBox = new VBox(8, caseworkerList, buttons);
        centralBox.setPadding(new Insets(0, 0, 0, 25));
        VBox.setVgrow(centralBox, Priority.ALWAYS);

        Label personalHint = wrappingLabel(
                "Jede*r legt die eigenen Kontaktdaten einmal im Editor an. Eine vorhandene zentrale Liste "
                        + "wird dabei als caseworkers.xml.bak gesichert und nicht mehr verwendet.");
        personalHint.setStyle(HINT_STYLE);
        personalHint.setPadding(new Insets(0, 0, 0, 25));

        mode.selectedToggleProperty().addListener((observable, oldValue, newValue) -> updateCaseworkerControls());
        caseworkerList.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> updateCaseworkerControls());

        centralRadio.setDisable(!writable);
        personalRadio.setDisable(!writable);

        return new VBox(8, centralRadio, centralHint, centralBox, personalRadio, personalHint);
    }

    private void updateCaseworkerControls() {
        boolean central = centralRadio.isSelected();
        boolean selected = caseworkerList.getSelectionModel().getSelectedItem() != null;

        caseworkerList.setDisable(!central);
        addButton.setDisable(!writable || !central);
        editButton.setDisable(!writable || !central || !selected);
        removeButton.setDisable(!writable || !central || !selected);
    }

    private void refreshCaseworkerList(Element select) {
        caseworkerList.getItems().setAll(CaseworkerStore.entries(caseworkersDocument));

        if (select != null) {
            caseworkerList.getSelectionModel().select(select);
        }

        updateCaseworkerControls();
    }

    private void addCaseworker() {
        List<CodelistEntry> arten = telekommunikationsarten();

        if (arten == null) {
            return;
        }

        List<Element> before = CaseworkerStore.entries(caseworkersDocument);

        if (CaseworkerDialog.editListEntry(window(), caseworkersDocument, null, arten, namesExcept(null))) {
            caseworkersChanged = true;
            List<Element> after = CaseworkerStore.entries(caseworkersDocument);
            after.removeAll(before);
            refreshCaseworkerList(after.isEmpty() ? null : after.getFirst());
        }
    }

    private void editSelected() {
        Element entry = caseworkerList.getSelectionModel().getSelectedItem();
        List<CodelistEntry> arten = entry == null ? null : telekommunikationsarten();

        if (arten == null) {
            return;
        }

        int index = caseworkerList.getSelectionModel().getSelectedIndex();

        if (CaseworkerDialog.editListEntry(window(), caseworkersDocument, entry, arten, namesExcept(entry))) {
            caseworkersChanged = true;
            List<Element> entries = CaseworkerStore.entries(caseworkersDocument);
            refreshCaseworkerList(index < entries.size() ? entries.get(index) : null);
        }
    }

    private void removeSelected() {
        Element entry = caseworkerList.getSelectionModel().getSelectedItem();

        if (entry == null) {
            return;
        }

        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.initOwner(window());
        confirmation.setTitle("Sachbearbeiter*in entfernen");
        confirmation.setHeaderText(null);
        confirmation.setContentText("„" + entry.getAttribute("name") + "“ aus der Liste entfernen?");
        ButtonType remove = new ButtonType("Entfernen", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirmation.getButtonTypes().setAll(remove, cancel);

        if (confirmation.showAndWait().orElse(cancel) == remove) {
            entry.getParentNode().removeChild(entry);
            caseworkersChanged = true;
            refreshCaseworkerList(null);
        }
    }

    private Set<String> namesExcept(Element except) {
        Set<String> names = new HashSet<>();

        for (Element entry : CaseworkerStore.entries(caseworkersDocument)) {
            if (entry != except) {
                names.add(entry.getAttribute("name"));
            }
        }

        return names;
    }

    private List<CodelistEntry> telekommunikationsarten() {
        if (telekommunikationsarten == null) {
            try {
                telekommunikationsarten = CaseworkerStore.loadTelekommunikationsarten();
            } catch (AppException exception) {
                ProblemDialog.show(
                        Alert.AlertType.ERROR,
                        "Kontaktdaten können nicht bearbeitet werden",
                        "Die Codeliste der Telekommunikationsarten konnte nicht geladen werden.",
                        exception,
                        List.of()
                );
            }
        }

        return telekommunikationsarten;
    }

    private Window window() {
        return dialog.getDialogPane().getScene().getWindow();
    }

    // ---------------------------------------------------------------- Formular und Speichern

    private static Label wrappingLabel(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        label.setAlignment(Pos.TOP_LEFT);
        return label;
    }

    private void fillForm() {
        String senderName = initialSettings.senderName();
        senderNameField.setText(SettingsStore.SENDER_PLACEHOLDER.equals(senderName) ? "" : senderName);
        lineEndingComboBox.setValue(initialSettings.lineEnding());
        helpUrlField.setText(initialSettings.helpUrl());

        (initiallyCentral ? centralRadio : personalRadio).setSelected(true);
        refreshCaseworkerList(null);
    }

    private Settings formSettings() {
        return new Settings(
                senderNameField.getText(),
                lineEndingComboBox.getValue(),
                helpUrlField.getText()
        );
    }

    /**
     * @return {@code true}, wenn das Formular vollständig ist; sonst wird ein Hinweis angezeigt
     */
    private boolean validateForm() {
        String problem = SettingsStore.validate(formSettings());

        if (problem == null && centralRadio.isSelected() && caseworkerList.getItems().isEmpty()) {
            problem = "Bitte legen Sie im Reiter „Sachbearbeiter*innen“ mindestens eine Person an "
                    + "oder wählen Sie „Jede*r pflegt die eigenen Kontaktdaten“.";
        }

        if (problem != null) {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.initOwner(window());
            alert.setTitle("Einstellungen unvollständig");
            alert.setHeaderText(null);
            alert.setContentText(problem);
            alert.showAndWait();
            return false;
        }

        return true;
    }

    private boolean save() {
        Settings settings = formSettings();
        boolean central = centralRadio.isSelected();

        if (!validateForm()) {
            return false;
        }

        if (!central && initiallyCentral && !confirmSwitchToPersonal()) {
            return false;
        }

        try {
            store.save(settings);

            if (central && (caseworkersChanged || !initiallyCentral)) {
                CaseworkerStore.write(caseworkersDocument, caseworkersFile);
            } else if (!central && initiallyCentral) {
                CaseworkerStore.moveToBackup(caseworkersFile);
            }

            return true;
        } catch (AppException exception) {
            ProblemDialog.show(
                    Alert.AlertType.ERROR,
                    "Einstellungen konnten nicht gespeichert werden",
                    "Die Einstellungen wurden nicht oder nur teilweise gespeichert.",
                    exception,
                    List.of()
            );
            return false;
        }
    }

    // ---------------------------------------------------------------- Export / Import

    private void exportSettings() {
        if (!validateForm()) {
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Einstellungen exportieren");
        chooser.setInitialFileName(ConfigTransfer.suggestFileName(senderNameField.getText()));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("ZIP-Datei", "*.zip"));
        File file = chooser.showSaveDialog(window());

        if (file == null) {
            return;
        }

        try {
            ConfigTransfer.export(
                    store.directory(),
                    formSettings(),
                    centralRadio.isSelected() ? caseworkersDocument : null,
                    version(),
                    file.toPath()
            );
        } catch (AppException exception) {
            ProblemDialog.show(Alert.AlertType.ERROR, "Export fehlgeschlagen",
                    "Es wurde keine Datei erstellt.", exception, List.of());
            return;
        }

        information("Einstellungen exportiert",
                "Die Einstellungen wurden gespeichert in:\n" + file
                        + "\n\nAuf dem anderen Rechner: „Einstellungen“ → „Importieren …“.");
    }

    private void importSettings() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Einstellungen importieren");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("ZIP-Datei", "*.zip"));
        File file = chooser.showOpenDialog(window());

        if (file == null) {
            return;
        }

        ConfigTransfer.ImportPackage importPackage;

        try {
            importPackage = ConfigTransfer.read(file.toPath());
        } catch (AppException exception) {
            ProblemDialog.show(Alert.AlertType.ERROR, "Import nicht möglich",
                    "Die Einstellungen bleiben unverändert.", exception, List.of());
            return;
        }

        if (!confirmImport(importPackage)) {
            ConfigTransfer.discard(importPackage);
            return;
        }

        try {
            ConfigTransfer.apply(importPackage, store.directory());
        } catch (AppException exception) {
            ProblemDialog.show(Alert.AlertType.ERROR, "Import fehlgeschlagen",
                    "Bitte prüfen Sie die Einstellungen.", exception, List.of());
            return;
        }

        information("Einstellungen importiert", "Die Einstellungen wurden übernommen. "
                + "Die vorherigen Dateien sind als *" + ConfigTransfer.IMPORT_BACKUP_SUFFIX
                + " im Programmverzeichnis gesichert.");

        dialog.setResult(saveButtonType);
        dialog.close();
    }

    private boolean confirmImport(ConfigTransfer.ImportPackage importPackage) {
        StringBuilder summary = new StringBuilder("Folgende Einstellungen werden übernommen:\n\n");
        summary.append("Absender: ").append(importPackage.settings().senderName()).append('\n');
        summary.append("Zeilenenden XML: ").append(describe(importPackage.settings().lineEnding())).append('\n');
        summary.append("Online-Hilfe: ")
                .append(importPackage.settings().helpUrl().isEmpty() ? "Standard-Hilfeseite" : importPackage.settings().helpUrl())
                .append('\n');

        if (importPackage.centralCaseworkers()) {
            summary.append("Sachbearbeiter*innen (zentrale Liste): ")
                    .append(String.join(", ", importPackage.caseworkerNames())).append('\n');
        } else {
            summary.append("Sachbearbeiter*innen: jede*r pflegt die eigenen Kontaktdaten\n");
        }

        if (!importPackage.exportedAt().isEmpty()) {
            summary.append("\nExportiert am ").append(importPackage.exportedAt());

            if (!importPackage.exportedBy().isEmpty()) {
                summary.append(" mit Version ").append(importPackage.exportedBy());
            }

            summary.append('\n');
        }

        summary.append("\nDie aktuellen Einstellungen werden ersetzt und als *")
                .append(ConfigTransfer.IMPORT_BACKUP_SUFFIX).append(" gesichert. ")
                .append("Nicht gespeicherte Änderungen in diesem Fenster gehen verloren.");

        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.initOwner(window());
        confirmation.setTitle("Einstellungen importieren");
        confirmation.setHeaderText(null);
        confirmation.setContentText(summary.toString());
        confirmation.getDialogPane().setPrefWidth(560);
        ButtonType importButton = new ButtonType("Importieren", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirmation.getButtonTypes().setAll(importButton, cancel);

        return confirmation.showAndWait().orElse(cancel) == importButton;
    }

    private void information(String title, String text) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(window());
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(text);
        alert.getDialogPane().setPrefWidth(520);
        alert.showAndWait();
    }

    private static String version() {
        try {
            return new ManufacturerInfoLoader().load().version();
        } catch (AppException exception) {
            return "";
        }
    }

    private boolean confirmSwitchToPersonal() {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.initOwner(window());
        confirmation.setTitle("Zentrale Liste abschalten");
        confirmation.setHeaderText(null);
        confirmation.setContentText("Die zentrale Liste wird als caseworkers.xml.bak gesichert und nicht mehr "
                + "verwendet. Danach pflegt jede*r die eigenen Kontaktdaten. Fortfahren?");
        ButtonType proceed = new ButtonType("Fortfahren", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE);
        confirmation.getButtonTypes().setAll(proceed, cancel);

        return confirmation.showAndWait().orElse(cancel) == proceed;
    }
}
