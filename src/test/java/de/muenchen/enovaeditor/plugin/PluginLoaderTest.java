package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;
import de.muenchen.enovaeditor.plugin.api.AnswerProcessor;
import de.muenchen.enovaeditor.plugin.fixture.FailingPlugin;
import de.muenchen.enovaeditor.plugin.fixture.TestPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginLoaderTest {

    @TempDir
    Path home;

    private final List<AppException> problems = new ArrayList<>();

    @Test
    void withoutPluginDirectoryNothingIsLoaded() {
        List<PluginHandle> loaded = PluginLoader.load(home, problems::add);

        assertTrue(loaded.isEmpty());
        assertTrue(problems.isEmpty());
    }

    @Test
    void loadsPluginInIsolationAndRunsItWithItsClassLoader() throws Exception {
        writePluginJar("test", TestPlugin.class);
        Path answer = Files.writeString(home.resolve("answer.xml"), "<a/>");

        PluginHost host = PluginHost.start(home, problems::add);
        host.forEach(AnswerProcessor.class, processor -> processor.process(() -> answer));
        host.stop();

        assertTrue(problems.isEmpty());
        assertEquals(
                "isolated=true, created=true, started=true, processed=true",
                Files.readString(home.resolve("answer.xml.mark"))
        );
    }

    @Test
    void reportsJarsWithoutPluginInFileNameOrderIgnoringCase() throws IOException {
        writePluginJar("Library");
        Path directory = home.resolve(PluginLoader.PLUGIN_DIRECTORY);
        Files.writeString(directory.resolve("broken.JAR"), "kein JAR");
        Files.writeString(directory.resolve("liesmich.txt"), "kein Plug-in");

        List<PluginHandle> loaded = PluginLoader.load(home, problems::add);

        assertTrue(loaded.isEmpty());
        assertEquals(
                List.of("Die Datei \"broken.JAR\" ist kein Plug-in.", "Die Datei \"Library.jar\" ist kein Plug-in."),
                problems.stream().map(AppException::getMessage).toList()
        );
    }

    @Test
    void reportsJarWithSeveralPlugins() throws IOException {
        writePluginJar("several", TestPlugin.class, FailingPlugin.class);

        List<PluginHandle> loaded = PluginLoader.load(home, problems::add);

        assertTrue(loaded.isEmpty());
        assertEquals(
                List.of("Die Datei \"several.jar\" enthält mehrere Plug-ins."),
                problems.stream().map(AppException::getMessage).toList()
        );
    }

    @Test
    void reportsPluginFailingToStartAndLoadsTheOthers() throws Exception {
        writePluginJar("a-failing", FailingPlugin.class);
        writePluginJar("b-test", TestPlugin.class);

        List<PluginHandle> loaded = PluginLoader.load(home, problems::add);

        try {
            assertEquals(1, loaded.size());
            assertEquals(1, problems.size());
            AppException problem = problems.getFirst();
            assertTrue(problem.getMessage().contains("a-failing.jar"), problem.getMessage());
            assertEquals("Einstellung ungültig", problem.details().getFirst().value());
        } finally {
            for (PluginHandle plugin : loaded) {
                plugin.stop();
            }
        }
    }

    @SafeVarargs
    private void writePluginJar(String fileName, Class<? extends EnovaPlugin>... plugins) throws IOException {
        Path directory = Files.createDirectories(home.resolve(PluginLoader.PLUGIN_DIRECTORY));
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(directory.resolve(fileName + ".jar")))) {
            if (plugins.length == 0) {
                put(jar, "readme.txt", "keine Plug-in-Klasse");
                return;
            }
            StringBuilder services = new StringBuilder();
            for (Class<? extends EnovaPlugin> plugin : plugins) {
                String className = plugin.getName().replace('.', '/') + ".class";
                try (InputStream classFile = plugin.getClassLoader().getResourceAsStream(className)) {
                    put(jar, className, classFile.readAllBytes());
                }
                services.append(plugin.getName()).append('\n');
            }
            put(jar, "META-INF/services/" + EnovaPlugin.class.getName(), services.toString());
        }
    }

    private static void put(JarOutputStream jar, String name, String content) throws IOException {
        put(jar, name, content.getBytes(StandardCharsets.UTF_8));
    }

    private static void put(JarOutputStream jar, String name, byte[] content) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        jar.write(content);
        jar.closeEntry();
    }
}
