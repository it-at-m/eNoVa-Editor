package de.muenchen.enovaeditor.config.preview;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.ApplicationFileUtil;
import de.muenchen.enovaeditor.xml.XmlLoader;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.nio.file.Path;
import java.util.List;

public class PreviewConfigLoader {

    private static final String CONFIG_FILE = "preview-config.xml";

    private final XmlLoader xmlLoader = new XmlLoader();

    public PreviewConfig load() throws AppException {

        Path configFile = ApplicationFileUtil.resolveReadableFile(CONFIG_FILE);

        Element root = xmlLoader.load(configFile.toFile()).getDocumentElement();

        return new PreviewConfig(
                loadView(configFile, root, "input"),
                loadView(configFile, root, "answer")
        );
    }

    private PreviewConfig.View loadView(Path configFile, Element root, String viewName) throws AppException {

        Element view = childElement(root, viewName);

        if (view == null) {
            throw invalidConfig(
                    "In \"" + CONFIG_FILE + "\" fehlt das Element <" + viewName + ">.",
                    configFile,
                    viewName,
                    null
            );
        }

        return new PreviewConfig.View(
                loadTarget(configFile, view, viewName + "/html"),
                loadTarget(configFile, view, viewName + "/pdf")
        );
    }

    private PreviewConfig.Target loadTarget(Path configFile, Element view, String elementPath) throws AppException {

        String elementName = elementPath.substring(elementPath.indexOf('/') + 1);
        Element target = childElement(view, elementName);

        if (target == null) {
            throw invalidConfig(
                    "In \"" + CONFIG_FILE + "\" fehlt das Element <" + elementPath + ">.",
                    configFile,
                    elementPath,
                    null
            );
        }

        String storageValue = target.getAttribute("storage").trim();
        PreviewConfig.Storage storage = null;

        for (PreviewConfig.Storage candidate : PreviewConfig.Storage.values()) {
            if (candidate.configValue().equals(storageValue)) {
                storage = candidate;
            }
        }

        if (storage == null) {
            throw invalidConfig(
                    "In \"" + CONFIG_FILE + "\" enthält <" + elementPath + "> im Attribut storage den ungültigen Wert \""
                            + storageValue + "\". Erlaubt sind: input-folder, temp, none.",
                    configFile,
                    elementPath,
                    storageValue
            );
        }

        String showValue = target.getAttribute("show").trim();

        if (!showValue.equals("true") && !showValue.equals("false")) {
            throw invalidConfig(
                    "In \"" + CONFIG_FILE + "\" enthält <" + elementPath + "> im Attribut show den ungültigen Wert \""
                            + showValue + "\". Erlaubt sind: true, false.",
                    configFile,
                    elementPath,
                    showValue
            );
        }

        boolean show = showValue.equals("true");

        if (elementName.equals("pdf") && storage == PreviewConfig.Storage.NONE && show) {
            throw invalidConfig(
                    "PDF kann nicht angezeigt werden, weil in der config-Datei " + CONFIG_FILE
                            + " die Speicherung deaktiviert wurde.",
                    configFile,
                    elementPath,
                    "storage=\"none\" show=\"true\""
            );
        }

        return new PreviewConfig.Target(storage, show);
    }

    private static Element childElement(Element parent, String name) {

        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element && element.getTagName().equals(name)) {
                return element;
            }
        }

        return null;
    }

    private static AppException invalidConfig(String message, Path configFile, String element, String value) {

        List<ErrorDetail> details = value == null
                ? List.of(
                        new ErrorDetail("Datei", configFile.toString()),
                        new ErrorDetail("Element", element)
                )
                : List.of(
                        new ErrorDetail("Datei", configFile.toString()),
                        new ErrorDetail("Element", element),
                        new ErrorDetail("Wert", value)
                );

        return new AppException(message, details);
    }
}
