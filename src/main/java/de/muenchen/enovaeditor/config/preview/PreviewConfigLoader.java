package de.muenchen.enovaeditor.config.preview;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.ApplicationFileUtil;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static de.muenchen.enovaeditor.config.ConfigErrorUtil.invalidConfig;

public class PreviewConfigLoader {

    private static final String CONFIG_FILE = "preview-config.xml";

    private static final String ROOT_ELEMENT = "previews";

    private final XmlLoader xmlLoader = new XmlLoader();

    public PreviewConfig load() throws AppException {

        Path configFile = ApplicationFileUtil.resolveReadableFile(CONFIG_FILE);

        Element root = xmlLoader.load(configFile.toFile()).getDocumentElement();

        if (!root.getTagName().equals(ROOT_ELEMENT)) {
            throw invalidConfig(
                    configFile,
                    "Ungültige \"" + CONFIG_FILE + "\": Erwartetes Root-Element <" + ROOT_ELEMENT
                            + ">, gefunden <" + root.getTagName() + ">.",
                    new ErrorDetail("Erwartetes Element", ROOT_ELEMENT),
                    new ErrorDetail("Gefundenes Element", root.getTagName())
            );
        }

        Map<String, Element> views = childElements(configFile, root, "", List.of("input", "answer"));

        return new PreviewConfig(
                loadView(configFile, views.get("input"), "input"),
                loadView(configFile, views.get("answer"), "answer")
        );
    }

    private PreviewConfig.View loadView(Path configFile, Element view, String viewName) throws AppException {

        Map<String, Element> targets = childElements(configFile, view, viewName + "/", List.of("html", "pdf"));

        return new PreviewConfig.View(
                loadTarget(configFile, targets.get("html"), viewName, "html"),
                loadTarget(configFile, targets.get("pdf"), viewName, "pdf")
        );
    }

    private PreviewConfig.Target loadTarget(
            Path configFile,
            Element target,
            String viewName,
            String elementName
    ) throws AppException {

        String elementPath = viewName + "/" + elementName;

        String storageValue = target.getAttribute("storage").trim();
        PreviewConfig.Storage storage = null;

        for (PreviewConfig.Storage candidate : PreviewConfig.Storage.values()) {
            if (candidate.configValue().equals(storageValue)) {
                storage = candidate;
            }
        }

        if (storage == null) {
            throw invalidConfig(
                    configFile,
                    "In \"" + CONFIG_FILE + "\" enthält <" + elementPath + "> im Attribut storage den ungültigen Wert \""
                            + storageValue + "\". Erlaubt sind: input-folder, temp, none.",
                    new ErrorDetail("Element", elementPath),
                    new ErrorDetail("Wert", storageValue)
            );
        }

        String showValue = target.getAttribute("show").trim();

        if (!showValue.equals("true") && !showValue.equals("false")) {
            throw invalidConfig(
                    configFile,
                    "In \"" + CONFIG_FILE + "\" enthält <" + elementPath + "> im Attribut show den ungültigen Wert \""
                            + showValue + "\". Erlaubt sind: true, false.",
                    new ErrorDetail("Element", elementPath),
                    new ErrorDetail("Wert", showValue)
            );
        }

        boolean show = showValue.equals("true");

        if (elementName.equals("pdf") && storage == PreviewConfig.Storage.NONE && show) {
            throw invalidConfig(
                    configFile,
                    "PDF kann nicht angezeigt werden, weil in der config-Datei " + CONFIG_FILE
                            + " die Speicherung deaktiviert wurde.",
                    new ErrorDetail("Element", elementPath),
                    new ErrorDetail("Wert", "storage=\"none\" show=\"true\"")
            );
        }

        return new PreviewConfig.Target(storage, show);
    }

    private static Map<String, Element> childElements(
            Path configFile,
            Element parent,
            String pathPrefix,
            List<String> expectedNames
    ) throws AppException {

        Map<String, Element> children = new HashMap<>();

        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element element)) {
                continue;
            }

            String name = element.getTagName();

            if (!expectedNames.contains(name)) {
                throw invalidConfig(
                        configFile,
                        "In \"" + CONFIG_FILE + "\" ist das Element <" + pathPrefix + name + "> nicht erlaubt. "
                                + "Erlaubt sind unter <" + parent.getTagName() + ">: "
                                + String.join(", ", expectedNames) + ".",
                        new ErrorDetail("Element", pathPrefix + name)
                );
            }

            if (children.containsKey(name)) {
                throw invalidConfig(
                        configFile,
                        "In \"" + CONFIG_FILE + "\" ist das Element <" + pathPrefix + name + "> mehrfach vorhanden.",
                        new ErrorDetail("Element", pathPrefix + name)
                );
            }

            children.put(name, element);
        }

        for (String name : expectedNames) {
            if (!children.containsKey(name)) {
                throw invalidConfig(
                        configFile,
                        "In \"" + CONFIG_FILE + "\" fehlt das Element <" + pathPrefix + name + ">.",
                        new ErrorDetail("Element", pathPrefix + name)
                );
            }
        }

        return children;
    }
}
