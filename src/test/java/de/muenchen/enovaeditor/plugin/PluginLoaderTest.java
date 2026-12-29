package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;
import de.muenchen.enovaeditor.plugin.api.AnswerProcessor;
import de.muenchen.enovaeditor.plugin.fixture.FailingPlugin;
import de.muenchen.enovaeditor.plugin.fixture.TestPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.ClassFileFormatVersion;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class PluginLoaderTest {

    private static final String SERVICE_FILE = "META-INF/services/" + EnovaPlugin.class.getName();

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
    void reportsFileInsteadOfPluginDirectory() throws IOException {
        Files.writeString(home.resolve(PluginLoader.PLUGIN_DIRECTORY), "kein Ordner");

        assertLoadsNothingBut("Der Plug-in-Ordner ist kein Ordner. Es wurden keine Plug-ins geladen.");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void reportsInaccessiblePluginDirectory() throws IOException {
        Path directory = Files.createDirectory(home.resolve(PluginLoader.PLUGIN_DIRECTORY));
        Files.setPosixFilePermissions(directory, Set.of());
        assumeFalse(Files.isReadable(directory), "root darf alles lesen");

        assertLoadsNothingBut("Der Plug-in-Ordner ist nicht zugänglich. Es wurden keine Plug-ins geladen.");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void reportsBrokenLinkInsteadOfPluginDirectory() throws IOException {
        Files.createSymbolicLink(home.resolve(PluginLoader.PLUGIN_DIRECTORY), home.resolve("missing"));

        assertLoadsNothingBut("Der Plug-in-Ordner konnte nicht gelesen werden. Es wurden keine Plug-ins geladen.");
    }

    @Test
    void reportsDirectoryNamedLikeAJar() throws IOException {
        Files.createDirectories(home.resolve(PluginLoader.PLUGIN_DIRECTORY).resolve("folder.jar"));

        assertLoadsNothingBut("Die Datei \"folder.jar\" ist keine reguläre Datei.");
    }

    @Test
    void loadsPluginInIsolationAndRunsItWithItsClassLoaderForEveryAnswer() throws Exception {
        writePluginJar("test", TestPlugin.class);
        Path first = Files.writeString(home.resolve("first.xml"), "erste");
        Path second = Files.writeString(home.resolve("second.xml"), "zweite");

        process(first, second);

        assertTrue(problems.isEmpty());
        String context = "isolated=true, created=true, started=true, processed=true";
        assertEquals(context + ", call=1, xml=erste", Files.readString(home.resolve("first.xml.mark")));
        assertEquals(context + ", call=2, xml=zweite", Files.readString(home.resolve("second.xml.mark")));
    }

    @Test
    void loadsPluginFromPathWithSpecialCharacters() throws Exception {
        home = Files.createDirectory(home.resolve("Bau & Plan #1 100% größer"));
        writePluginJar("Signatur für München #2 50%", TestPlugin.class);
        Path answer = Files.writeString(home.resolve("answer.xml"), "Antwort");

        process(answer);

        assertTrue(problems.isEmpty());
        assertTrue(Files.exists(home.resolve("answer.xml.mark")));
    }

    @Test
    void everyPluginUsesItsOwnVersionOfALibrary() throws Exception {
        writeJar("a", pluginUsingLibrary("PluginA", "1"));
        writeJar("b", pluginUsingLibrary("PluginB", "2"));
        Path answer = Files.writeString(home.resolve("answer.xml"), "Antwort");

        process(answer);

        assertTrue(problems.isEmpty());
        assertEquals("1", Files.readString(home.resolve("answer.xml.PluginA")));
        assertEquals("2", Files.readString(home.resolve("answer.xml.PluginB")));
    }

    @Test
    void reportsPluginWithMissingLibraryAndLoadsTheOthers() throws IOException {
        Map<String, byte[]> entries = pluginUsingLibrary("PluginA", "1");
        entries.remove("Library.class");
        writeJar("a", entries);

        assertReportsFirstAndLoadsSecond("Library");
    }

    @Test
    void reportsPluginForNewerJavaVersionAndLoadsTheOthers() throws IOException {
        Map<String, byte[]> entries = pluginUsingLibrary("PluginA", "1");
        int newerClassFileVersion = ClassFileFormatVersion.latest().major() + 1;
        ByteBuffer.wrap(entries.get("PluginA.class")).putShort(6, (short) newerClassFileVersion);
        writeJar("a", entries);

        assertReportsFirstAndLoadsSecond("class file version " + newerClassFileVersion);
    }

    @Test
    void reportsJarWithoutPluginId() throws IOException {
        writeJar("a", Map.of(), Map.of());

        assertLoadsNothingBut("Die Datei \"a.jar\" ist kein Plug-in, im Manifest fehlt Enova-Plugin-Id.");
    }

    @Test
    void reportsJarReferringToOtherFiles() throws IOException {
        writeJar("a", Map.of(PluginJar.PLUGIN_ID, "a", Attributes.Name.CLASS_PATH, "library.jar"), Map.of());

        assertLoadsNothingBut("Die Datei \"a.jar\" verweist im Manifest über Class-Path auf weitere Dateien.");
    }

    @Test
    void reportsJarContainingTheApi() throws IOException {
        String apiClass = EnovaPlugin.class.getName().replace('.', '/') + ".class";
        writeJar("a", Map.of(apiClass, new byte[0]));
        writeJar("b", Map.of("META-INF/versions/21/" + apiClass, new byte[0]));

        assertLoadsNothingBut(
                "Die Datei \"a.jar\" enthält Klassen der Plug-in-API, die der Editor bereitstellt.",
                "Die Datei \"b.jar\" enthält Klassen der Plug-in-API, die der Editor bereitstellt."
        );
    }

    @Test
    void loadsNoVersionOfAPluginInstalledTwiceButTheOthers() throws IOException {
        Map<Attributes.Name, String> sameId = Map.of(PluginJar.PLUGIN_ID, "de.beispiel.signatur");
        writeJar("signatur-1.0", sameId, pluginUsingLibrary("PluginA", "1"));
        writeJar("signatur-1.1", sameId, pluginUsingLibrary("PluginA", "2"));
        writePluginJar("test", TestPlugin.class);

        List<PluginHandle> loaded = PluginLoader.load(home, problems::add);
        new PluginHost(loaded).stop(null);

        assertEquals(List.of("test.jar"), loaded.stream().map(PluginHandle::toString).toList());
        assertEquals(
                List.of("Das Plug-in \"de.beispiel.signatur\" ist mehrfach vorhanden und wurde nicht geladen."),
                problems.stream().map(AppException::getMessage).toList()
        );
        assertEquals(2, problems.getFirst().details().size());
    }

    @Test
    void reportsRegistrationOfMissingClassAndLoadsTheOthers() throws IOException {
        writeJar("a", Map.of(SERVICE_FILE, bytes("de.beispiel.Fehlt")));

        assertReportsFirstAndLoadsSecond("de.beispiel.Fehlt");
    }

    @Test
    void reportsInvalidRegistrationAndLoadsTheOthers() throws IOException {
        writeJar("a", Map.of(SERVICE_FILE, bytes("kein Klassenname")));

        assertReportsFirstAndLoadsSecond("Illegal");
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
                List.of("Die Datei \"broken.JAR\" ist kein lesbares JAR.", "Die Datei \"Library.jar\" ist kein Plug-in."),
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
            assertTrue(problem.details().contains(PluginHandle.SHARING_HINT));
        } finally {
            new PluginHost(loaded).stop(null);
        }
    }

    private void process(Path... answers) throws Exception {
        PluginHost host = PluginHost.start(home, problems::add);
        try {
            for (Path answer : answers) {
                host.forEach(AnswerProcessor.class, processor -> processor.process(() -> answer));
            }
        } finally {
            host.stop(null);
        }
    }

    private void assertLoadsNothingBut(String... expectedProblems) {
        assertTrue(PluginLoader.load(home, problems::add).isEmpty());
        assertEquals(List.of(expectedProblems), problems.stream().map(AppException::getMessage).toList());
    }

    private void assertReportsFirstAndLoadsSecond(String expectedCause) throws IOException {
        writePluginJar("b", TestPlugin.class);

        List<PluginHandle> loaded = PluginLoader.load(home, problems::add);
        new PluginHost(loaded).stop(null);

        assertEquals(List.of("b.jar"), loaded.stream().map(PluginHandle::toString).toList());
        assertEquals(1, problems.size());
        AppException problem = problems.getFirst();
        assertEquals("Das Plug-in \"a.jar\" konnte nicht gestartet werden.", problem.getMessage());
        String cause = problem.details().getFirst().value();
        assertTrue(cause.contains(expectedCause), cause);
    }

    // Das Plug-in legt die Version seiner Bibliothek neben der Antwort ab.
    private Map<String, byte[]> pluginUsingLibrary(String pluginName, String libraryVersion) throws IOException {
        Map<String, byte[]> entries = compile(Map.of(
                "Library", "class Library { static String version() { return \"" + libraryVersion + "\"; } }",
                pluginName, """
                        import de.muenchen.enovaeditor.plugin.api.*;
                        import java.nio.file.*;
                        
                        public class %1$s implements EnovaPlugin, AnswerProcessor {
                            private String version;
                        
                            public void start() {
                                version = Library.version();
                            }
                        
                            public void process(GeneratedAnswer answer) throws Exception {
                                Files.writeString(Path.of(answer.xmlFile() + ".%1$s"), version);
                            }
                        }
                        """.formatted(pluginName)
        ));
        entries.put(SERVICE_FILE, bytes(pluginName));
        return entries;
    }

    private Map<String, byte[]> compile(Map<String, String> sources) throws IOException {
        Path directory = Files.createTempDirectory(home, "compile");
        List<String> arguments = new ArrayList<>(List.of("-d", directory.toString(), "-cp", apiLocation()));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = Files.writeString(directory.resolve(source.getKey() + ".java"), source.getValue());
            arguments.add(file.toString());
        }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments.toArray(String[]::new)));

        Map<String, byte[]> classes = new HashMap<>();
        for (String name : sources.keySet()) {
            classes.put(name + ".class", Files.readAllBytes(directory.resolve(name + ".class")));
        }
        return classes;
    }

    private static String apiLocation() {
        try {
            return Path.of(EnovaPlugin.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    @SafeVarargs
    private void writePluginJar(String fileName, Class<? extends EnovaPlugin>... plugins) throws IOException {
        if (plugins.length == 0) {
            writeJar(fileName, Map.of("readme.txt", bytes("keine Plug-in-Klasse")));
            return;
        }
        Map<String, byte[]> entries = new HashMap<>();
        for (Class<? extends EnovaPlugin> plugin : plugins) {
            String className = plugin.getName().replace('.', '/') + ".class";
            try (InputStream classFile = plugin.getClassLoader().getResourceAsStream(className)) {
                entries.put(className, classFile.readAllBytes());
            }
        }
        entries.put(SERVICE_FILE, bytes(Stream.of(plugins).map(Class::getName).collect(Collectors.joining("\n"))));
        writeJar(fileName, entries);
    }

    private void writeJar(String fileName, Map<String, byte[]> entries) throws IOException {
        writeJar(fileName, Map.of(PluginJar.PLUGIN_ID, "de.beispiel." + fileName), entries);
    }

    private void writeJar(String fileName, Map<Attributes.Name, String> attributes, Map<String, byte[]> entries)
            throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.forEach(manifest.getMainAttributes()::put);
        Path file = Files.createDirectories(home.resolve(PluginLoader.PLUGIN_DIRECTORY)).resolve(fileName + ".jar");
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(file), manifest)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                jar.putNextEntry(new JarEntry(entry.getKey()));
                jar.write(entry.getValue());
                jar.closeEntry();
            }
        }
    }

    private static byte[] bytes(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }
}
