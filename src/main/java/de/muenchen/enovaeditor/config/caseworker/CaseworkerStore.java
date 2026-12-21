package de.muenchen.enovaeditor.config.caseworker;

import de.muenchen.enovaeditor.codelist.CodelistConfig;
import de.muenchen.enovaeditor.codelist.CodelistDefinition;
import de.muenchen.enovaeditor.codelist.CodelistEntry;
import de.muenchen.enovaeditor.codelist.GenericodeReader;
import de.muenchen.enovaeditor.config.ApplicationPaths;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.xml.XPathReader;
import de.muenchen.enovaeditor.xml.XmlLoader;
import de.muenchen.enovaeditor.xml.XmlWriter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPathExpressionException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Laden und Speichern einer {@code caseworkers.xml} (zentrale Liste oder persönliche Kontaktdaten).
 */
public final class CaseworkerStore {

    /** Endung, unter der eine abgeschaltete zentrale Liste gesichert wird. */
    public static final String BACKUP_SUFFIX = ".bak";

    private static final String XJUSTIZ_NAMESPACE = "http://www.xjustiz.de";
    private static final String XMLNS_NAMESPACE = "http://www.w3.org/2000/xmlns/";

    private CaseworkerStore() {
    }

    public static Document createEmptyDocument() throws AppException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);

            Document document = factory.newDocumentBuilder().newDocument();
            Element root = document.createElement("caseworkers");
            root.setAttributeNS(XMLNS_NAMESPACE, "xmlns:tns", XJUSTIZ_NAMESPACE);
            document.appendChild(root);

            return document;
        } catch (ParserConfigurationException e) {
            throw new AppException(
                    "Die Kontaktdaten konnten nicht angelegt werden.",
                    List.of(),
                    e
            );
        }
    }

    /**
     * Lädt die Datei oder liefert eine leere Liste, wenn sie fehlt.
     */
    public static Document loadOrCreate(Path file) throws AppException {
        return Files.exists(file) ? new XmlLoader().load(file.toFile()) : createEmptyDocument();
    }

    public static List<Element> entries(Document document) {
        List<Element> entries = new ArrayList<>();

        for (Node node = document.getDocumentElement().getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && "entry".equals(element.getTagName())) {
                entries.add(element);
            }
        }

        return entries;
    }

    /**
     * Kurzbeschreibung für Listen, z. B. „Bürgermeister – Hubert Bewiesen, Haltenau“.
     */
    public static String describe(Element entry) {
        String name = entry.getAttribute("name");
        String person = (text(entry, "vorname") + " " + text(entry, "nachname")).strip();
        String ort = text(entry, "ort");

        StringBuilder description = new StringBuilder(name);

        if (!person.isEmpty() && !person.equals(name)) {
            description.append(" – ").append(person);
        }

        if (!ort.isEmpty()) {
            description.append(person.isEmpty() || person.equals(name) ? " – " : ", ").append(ort);
        }

        return description.toString();
    }

    private static String text(Element entry, String localName) {
        Node node = entry.getElementsByTagNameNS(XJUSTIZ_NAMESPACE, localName).item(0);
        return node == null ? "" : node.getTextContent().strip();
    }

    /**
     * Schreibt die Datei (atomar über die vorhandene Schreiblogik).
     */
    public static void write(Document document, Path file) throws AppException {
        removeWhitespaceTextNodes(document, file);

        new XmlWriter().write(document, file.toFile(), true);
    }

    /**
     * Sichert eine vorhandene Datei als {@code <datei>.bak} und entfernt sie damit aus der Verwendung.
     */
    public static void moveToBackup(Path file) throws AppException {
        if (!Files.exists(file)) {
            return;
        }

        Path backup = file.resolveSibling(file.getFileName() + BACKUP_SUFFIX);

        try {
            Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new AppException(
                    "Die zentrale Sachbearbeiter-Liste konnte nicht gesichert werden.",
                    List.of(new ErrorDetail("Datei", file.toString()), new ErrorDetail("Sicherung", backup.toString())),
                    e
            );
        }
    }

    public static List<CodelistEntry> loadTelekommunikationsarten() throws AppException {
        CodelistDefinition definition = new CodelistConfig().get("telekommunikationsart");
        Path codelistFile = ApplicationPaths.getApplicationDirectory()
                .resolve("codelists")
                .resolve(definition.file());

        return new GenericodeReader().readAll(codelistFile, definition);
    }

    // XmlWriter rückt ein und behält vorhandene Leerzeichen; sonst wächst die Datei bei jedem Speichern.
    private static void removeWhitespaceTextNodes(Document document, Path file) throws AppException {
        document.normalize();

        try {
            for (Node node : new XPathReader().findNodes(document, "//text()[normalize-space()='']")) {
                node.getParentNode().removeChild(node);
            }
        } catch (XPathExpressionException e) {
            throw new AppException(
                    "Die Kontaktdaten konnten nicht für das Speichern aufbereitet werden.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    e
            );
        }
    }
}
