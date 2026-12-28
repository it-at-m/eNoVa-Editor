package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

final class PluginLoader {

    static final String PLUGIN_DIRECTORY = "plugins";

    private PluginLoader() {
    }

    static List<PluginHandle> load(Path applicationDirectory, Consumer<AppException> onProblem) {
        Path pluginDirectory = applicationDirectory.resolve(PLUGIN_DIRECTORY);
        if (Files.notExists(pluginDirectory)) {
            return List.of();
        }
        List<Path> jars;
        try {
            jars = jars(pluginDirectory);
        } catch (IOException e) {
            String problem = switch (e) {
                case NotDirectoryException ignored -> "ist kein Ordner";
                case AccessDeniedException ignored -> "ist nicht zugänglich";
                default -> "konnte nicht gelesen werden";
            };
            onProblem.accept(new AppException(
                    "Der Plug-in-Ordner " + problem + ". Es wurden keine Plug-ins geladen.",
                    List.of(new ErrorDetail("Ordner", pluginDirectory.toString())),
                    e
            ));
            return List.of();
        }
        List<PluginHandle> plugins = new ArrayList<>();
        for (Path jar : jars) {
            try {
                plugins.add(start(jar));
            } catch (AppException e) {
                onProblem.accept(e);
            }
        }
        return plugins;
    }

    private static List<Path> jars(Path pluginDirectory) throws IOException {
        List<Path> jars = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(pluginDirectory, "*.[jJ][aA][rR]")) {
            files.forEach(jars::add);
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
        jars.sort(Comparator.comparing(jar -> jar.getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
        return jars;
    }

    private static PluginHandle start(Path jar) throws AppException {
        String fileName = jar.getFileName().toString();
        if (!Files.isRegularFile(jar)) {
            throw invalidJar(jar, "ist keine reguläre Datei");
        }
        try {
            URL url = jar.toUri().toURL();
            URLClassLoader classLoader = new URLClassLoader(new URL[] { url }, new ApiOnlyClassLoader());
            try {
                List<PluginHandle> found = PluginHandle.createAll(fileName, classLoader);
                if (found.size() != 1) {
                    throw invalidJar(jar, found.isEmpty() ? "ist kein Plug-in" : "enthält mehrere Plug-ins");
                }
                PluginHandle plugin = found.getFirst();
                plugin.run(EnovaPlugin.class, EnovaPlugin::start);
                return plugin;
            } catch (Throwable e) {
                classLoader.close();
                throw e;
            }
        } catch (AppException | VirtualMachineError e) {
            throw e;
        } catch (Throwable e) {
            throw new AppException(
                    "Das Plug-in \"" + fileName + "\" konnte nicht gestartet werden.",
                    List.of(PluginHandle.causeDetail(e), new ErrorDetail("Datei", jar.toString())),
                    e
            );
        }
    }

    private static AppException invalidJar(Path jar, String problem) {
        return new AppException(
                "Die Datei \"" + jar.getFileName() + "\" " + problem + ".",
                List.of(new ErrorDetail("Datei", jar.toString()))
        );
    }
}
