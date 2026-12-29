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
import java.nio.file.LinkOption;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

final class PluginLoader {

    static final String PLUGIN_DIRECTORY = "plugins";

    private PluginLoader() {
    }

    static List<PluginHandle> load(Path applicationDirectory, Consumer<AppException> onProblem) {
        Path pluginDirectory = applicationDirectory.resolve(PLUGIN_DIRECTORY);
        if (Files.notExists(pluginDirectory, LinkOption.NOFOLLOW_LINKS)) {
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
        List<PluginJar> pluginJars = new ArrayList<>();
        for (Path jar : jars) {
            try {
                pluginJars.add(PluginJar.read(jar));
            } catch (AppException e) {
                onProblem.accept(e);
            }
        }
        List<PluginHandle> plugins = new ArrayList<>();
        for (Path jar : withoutDuplicates(pluginJars, onProblem)) {
            try {
                plugins.add(start(jar));
            } catch (AppException e) {
                onProblem.accept(e);
            }
        }
        return plugins;
    }

    // Welche von mehreren Versionen gemeint ist, kann der Editor nicht entscheiden; er lädt dann keine.
    private static List<Path> withoutDuplicates(List<PluginJar> jars, Consumer<AppException> onProblem) {
        Map<String, List<Path>> filesByPluginId = jars.stream().collect(Collectors.groupingBy(
                PluginJar::pluginId,
                LinkedHashMap::new,
                Collectors.mapping(PluginJar::file, Collectors.toList())
        ));
        List<Path> unique = new ArrayList<>();
        filesByPluginId.forEach((pluginId, files) -> {
            if (files.size() == 1) {
                unique.add(files.getFirst());
                return;
            }
            onProblem.accept(new AppException(
                    "Das Plug-in \"" + pluginId + "\" ist mehrfach vorhanden und wurde nicht geladen.",
                    files.stream().map(file -> new ErrorDetail("Datei", file.toString())).toList()
            ));
        });
        return unique;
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
        try {
            URL url = jar.toUri().toURL();
            URLClassLoader classLoader = new URLClassLoader(new URL[] { url }, new ApiOnlyClassLoader());
            try {
                List<PluginHandle> found = PluginHandle.createAll(fileName, classLoader);
                if (found.size() != 1) {
                    throw PluginJar.invalid(jar, found.isEmpty() ? "ist kein Plug-in" : "enthält mehrere Plug-ins");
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
                    List.of(
                            PluginHandle.causeDetail(e),
                            new ErrorDetail("Datei", jar.toString()),
                            PluginHandle.SHARING_HINT
                    ),
                    e
            );
        }
    }
}
