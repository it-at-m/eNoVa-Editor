package de.muenchen.enovaeditor.config.settings;

import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.config.output.LineEnding;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.help.HelpLink;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Liest und schreibt die Einstellungen, die über den Dialog „Einstellungen“ gepflegt werden.
 * <p>
 * Es werden genau die Dateien im Programmverzeichnis verwendet, die die IT auch direkt bearbeiten
 * kann ({@code sender-config.xml}, {@code xml-output-config.xml}, {@code help-config.properties}).
 * Beim Speichern wird nur der jeweilige Wert ersetzt; Kommentare und weitere Inhalte bleiben erhalten.
 */
public class SettingsStore {

    public static final String SENDER_FILE = "sender-config.xml";
    public static final String OUTPUT_FILE = "xml-output-config.xml";
    public static final String HELP_FILE = "help-config.properties";

    /** Platzhalter der ausgelieferten sender-config.xml. */
    public static final String SENDER_PLACEHOLDER = "Behördenname in sender-config.xml eintragen";

    static final int MAX_SENDER_NAME_LENGTH = 200;

    private static final String HELP_URL_KEY = "help.url";
    private static final Pattern HELP_URL_LINE = Pattern.compile("^\\s*help\\.url\\s*[=:\\s].*$|^\\s*help\\.url\\s*$");

    private final Path directory;

    public SettingsStore() throws AppException {
        this(ApplicationPaths.getApplicationDirectory());
    }

    public SettingsStore(Path directory) {
        this.directory = directory;
    }

    public Path directory() {
        return directory;
    }

    public Settings load() throws AppException {
        return new Settings(loadSenderName(), loadLineEnding(), loadHelpUrl());
    }

    /**
     * Prüft, ob die Einstellungen im Programmverzeichnis gespeichert werden dürfen. Liegt der Editor z. B. unter
     * {@code C:\Program Files}, haben normale Benutzer*innen dort keine Schreibrechte.
     */
    public boolean isWritable() {
        try {
            Path probe = Files.createTempFile(directory, ".enova-check-", ".tmp");
            Files.delete(probe);
        } catch (IOException | SecurityException | UnsupportedOperationException e) {
            return false;
        }

        for (String fileName : List.of(SENDER_FILE, OUTPUT_FILE, HELP_FILE)) {
            Path file = directory.resolve(fileName);

            if (Files.exists(file) && !Files.isWritable(file)) {
                return false;
            }
        }

        return true;
    }

    /**
     * @return eine verständliche Fehlermeldung oder {@code null}, wenn die Eingaben gültig sind
     */
    public static String validate(Settings settings) {
        String senderName = settings.senderName() == null ? "" : settings.senderName().strip();

        if (senderName.isEmpty()) {
            return "Bitte geben Sie den Namen Ihrer Behörde bzw. Kommune ein.";
        }

        if (senderName.equals(SENDER_PLACEHOLDER)) {
            return "Bitte ersetzen Sie den Platzhalter durch den Namen Ihrer Behörde bzw. Kommune.";
        }

        if (senderName.length() > MAX_SENDER_NAME_LENGTH) {
            return "Der Name der Behörde darf höchstens " + MAX_SENDER_NAME_LENGTH + " Zeichen lang sein.";
        }

        if (senderName.chars().anyMatch(c -> Character.isISOControl(c))) {
            return "Der Name der Behörde darf keine Zeilenumbrüche oder Steuerzeichen enthalten.";
        }

        if (settings.lineEnding() == null) {
            return "Bitte wählen Sie die Zeilenenden für die XML-Ausgabe aus.";
        }

        String helpUrl = settings.helpUrl() == null ? "" : settings.helpUrl().strip();

        if (!helpUrl.isEmpty()) {
            try {
                HelpLink.parseUrl(helpUrl);
            } catch (IllegalArgumentException e) {
                return "Die Adresse der Online-Hilfe ist ungültig. Sie muss mit http:// oder https:// beginnen "
                        + "oder leer bleiben (dann wird die Standard-Hilfeseite verwendet).";
            }
        }

        return null;
    }

    /**
     * Speichert die geänderten Werte. Unveränderte Dateien werden nicht angefasst.
     */
    public void save(Settings settings) throws AppException {
        String problem = validate(settings);

        if (problem != null) {
            throw new AppException(problem, List.of());
        }

        Settings normalized = new Settings(
                settings.senderName().strip(),
                settings.lineEnding(),
                settings.helpUrl() == null ? "" : settings.helpUrl().strip()
        );

        Settings current = loadTolerant();

        if (current == null || missing(SENDER_FILE) || !normalized.senderName().equals(current.senderName())) {
            writeXmlValue(SENDER_FILE, "sender", "name", normalized.senderName());
        }

        if (current == null || missing(OUTPUT_FILE) || normalized.lineEnding() != current.lineEnding()) {
            writeXmlValue(OUTPUT_FILE, "xmlOutput", "lineEnding", normalized.lineEnding().name());
        }

        if (current == null || missing(HELP_FILE) || !normalized.helpUrl().equals(current.helpUrl())) {
            writeHelpUrl(normalized.helpUrl());
        }
    }

    private boolean missing(String fileName) {
        return !Files.exists(directory.resolve(fileName));
    }

    private Settings loadTolerant() {
        try {
            return load();
        } catch (AppException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- Lesen

    private String loadSenderName() throws AppException {
        Path file = directory.resolve(SENDER_FILE);

        if (!Files.exists(file)) {
            return "";
        }

        Element name = findChild(new XmlLoader().load(file.toFile()), "name");

        return name == null ? "" : name.getTextContent().strip();
    }

    private LineEnding loadLineEnding() throws AppException {
        Path file = directory.resolve(OUTPUT_FILE);

        if (!Files.exists(file)) {
            return LineEnding.CRLF;
        }

        Element lineEnding = findChild(new XmlLoader().load(file.toFile()), "lineEnding");

        if (lineEnding == null) {
            return LineEnding.CRLF;
        }

        try {
            return LineEnding.valueOf(lineEnding.getTextContent().strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return LineEnding.CRLF;
        }
    }

    private String loadHelpUrl() throws AppException {
        Path file = directory.resolve(HELP_FILE);

        if (!Files.exists(file)) {
            return "";
        }

        Properties properties = new Properties();

        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            throw new AppException(
                    "Die Datei \"" + HELP_FILE + "\" konnte nicht gelesen werden.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    e
            );
        }

        return properties.getProperty(HELP_URL_KEY, "").strip();
    }

    private static Element findChild(Document document, String elementName) {
        Node node = document.getDocumentElement().getElementsByTagName(elementName).item(0);

        return node instanceof Element element ? element : null;
    }

    // ---------------------------------------------------------------- Schreiben

    private void writeXmlValue(String fileName, String rootName, String elementName, String value)
            throws AppException {

        Path file = directory.resolve(fileName);
        String lineSeparator = "\n";
        Document document;

        if (Files.exists(file)) {
            document = new XmlLoader().load(file.toFile());
            lineSeparator = detectLineSeparator(file);

            if (!document.getDocumentElement().getTagName().equals(rootName)) {
                throw new AppException(
                        "Ungültige \"" + fileName + "\": Erwartetes Root-Element <" + rootName + ">, gefunden <"
                                + document.getDocumentElement().getTagName() + ">.",
                        List.of(new ErrorDetail("Datei", file.toString()))
                );
            }
        } else {
            document = createDocument(rootName, file);
        }

        Element element = findChild(document, elementName);

        if (element == null) {
            Element root = document.getDocumentElement();
            element = document.createElement(elementName);
            root.appendChild(document.createTextNode("\n    "));
            root.appendChild(element);
            root.appendChild(document.createTextNode("\n"));
        }

        element.setTextContent(value);

        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" + serialize(document, file) + "\n";

        writeAtomically(file, xml.replace("\r\n", "\n").replace("\n", lineSeparator));
    }

    private static Document createDocument(String rootName, Path file) throws AppException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document document = factory.newDocumentBuilder().newDocument();
            document.appendChild(document.createElement(rootName));
            return document;
        } catch (ParserConfigurationException e) {
            throw new AppException(
                    "Die Datei \"" + file.getFileName() + "\" konnte nicht angelegt werden.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    e
            );
        }
    }

    private static String serialize(Document document, Path file) throws AppException {
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");

            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            // Keine Neu-Einrückung: vorhandene Formatierung und Kommentare bleiben unverändert.
            transformer.setOutputProperty(OutputKeys.INDENT, "no");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");

            // Knoten einzeln ausgeben, damit Kommentare vor dem Root-Element jeweils eine eigene Zeile behalten.
            List<String> parts = new ArrayList<>();

            for (Node node = document.getFirstChild(); node != null; node = node.getNextSibling()) {
                StringWriter writer = new StringWriter();
                transformer.transform(new DOMSource(node), new StreamResult(writer));
                parts.add(writer.toString());
            }

            return String.join("\n", parts);
        } catch (TransformerException e) {
            throw new AppException(
                    "Die Datei \"" + file.getFileName() + "\" konnte nicht für das Speichern aufbereitet werden.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    e
            );
        }
    }

    private void writeHelpUrl(String helpUrl) throws AppException {
        Path file = directory.resolve(HELP_FILE);
        String newLine = HELP_URL_KEY + "=" + escapePropertyValue(helpUrl);

        List<String> lines = new ArrayList<>();
        String lineSeparator = "\n";

        if (Files.exists(file)) {
            lineSeparator = detectLineSeparator(file);

            try {
                lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new AppException(
                        "Die Datei \"" + HELP_FILE + "\" konnte nicht gelesen werden.",
                        List.of(new ErrorDetail("Datei", file.toString())),
                        e
                );
            }
        } else {
            lines.add("# Online-Hilfe im Standardbrowser (HTTP oder HTTPS).");
            lines.add("# Ist help.url leer, gilt die Standard-Hilfeseite.");
        }

        boolean replaced = false;

        for (int i = 0; i < lines.size(); i++) {
            if (HELP_URL_LINE.matcher(lines.get(i)).matches()) {
                if (!replaced) {
                    lines.set(i, newLine);
                    replaced = true;
                } else {
                    // Doppelte Einträge entfernen, sonst gewinnt der letzte.
                    lines.remove(i--);
                }
            }
        }

        if (!replaced) {
            lines.add(newLine);
        }

        writeAtomically(file, String.join(lineSeparator, lines) + lineSeparator);
    }

    static String escapePropertyValue(String value) {
        StringBuilder escaped = new StringBuilder();

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            if (c == '\\') {
                escaped.append("\\\\");
            } else if (i == 0 && (c == ' ' || c == '\t')) {
                escaped.append('\\').append(c);
            } else {
                escaped.append(c);
            }
        }

        return escaped.toString();
    }

    private static String detectLineSeparator(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8).contains("\r\n") ? "\r\n" : "\n";
        } catch (IOException | RuntimeException e) {
            return "\n";
        }
    }

    private static void writeAtomically(Path file, String content) throws AppException {
        Path tempFile = null;

        try {
            tempFile = Files.createTempFile(file.toAbsolutePath().getParent(), ".enova-", ".tmp");
            Files.writeString(tempFile, content, StandardCharsets.UTF_8);

            try {
                Files.move(tempFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException cleanup) {
                    e.addSuppressed(cleanup);
                }
            }

            throw new AppException(
                    "Die Datei \"" + file.getFileName() + "\" konnte nicht gespeichert werden. "
                            + "Bitte prüfen Sie die Schreibrechte im Programmverzeichnis.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    e
            );
        }
    }
}
