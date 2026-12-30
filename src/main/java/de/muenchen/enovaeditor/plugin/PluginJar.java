package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Pattern;

/**
 * Prüft ein JAR, bevor Code daraus geladen wird.
 */
record PluginJar(Path file, String pluginId) {

    static final Attributes.Name PLUGIN_ID = new Attributes.Name("Enova-Plugin-Id");

    private static final Pattern API_CLASS = Pattern.compile(
            "(META-INF/versions/\\d+/)?" + Pattern.quote(EnovaPlugin.class.getPackageName().replace('.', '/')) + "/.+\\.class"
    );

    static PluginJar read(Path file) throws AppException {
        if (!Files.isRegularFile(file)) {
            throw invalid(file, "ist keine reguläre Datei");
        }
        try (JarFile jar = new JarFile(file.toFile(), false)) {
            Manifest manifest = jar.getManifest();
            Attributes attributes = manifest == null ? new Attributes() : manifest.getMainAttributes();
            String pluginId = attributes.getValue(PLUGIN_ID);
            if (pluginId == null || pluginId.isBlank()) {
                throw invalid(file, "ist kein Plug-in, im Manifest fehlt " + PLUGIN_ID);
            }
            String classPath = attributes.getValue(Attributes.Name.CLASS_PATH);
            if (classPath != null && !classPath.isBlank()) {
                throw invalid(file, "verweist im Manifest über Class-Path auf weitere Dateien");
            }
            if (jar.stream().anyMatch(entry -> API_CLASS.matcher(entry.getName()).matches())) {
                throw invalid(file, "enthält Klassen der Plug-in-API, die der Editor bereitstellt");
            }
            return new PluginJar(file, pluginId.strip());
        } catch (IOException e) {
            throw new AppException(
                    "Die Datei \"" + file.getFileName() + "\" ist kein lesbares JAR.",
                    List.of(new ErrorDetail("Datei", file.toString())),
                    e
            );
        }
    }

    static AppException invalid(Path file, String problem) {
        return new AppException(
                "Die Datei \"" + file.getFileName() + "\" " + problem + ".",
                List.of(new ErrorDetail("Datei", file.toString()))
        );
    }
}
