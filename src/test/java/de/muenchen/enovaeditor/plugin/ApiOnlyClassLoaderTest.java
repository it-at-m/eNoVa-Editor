package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.MainController;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApiOnlyClassLoaderTest {

    private final ApiOnlyClassLoader loader = new ApiOnlyClassLoader();

    @Test
    void hidesEditorInternalsAndLibraries() {
        assertThrows(ClassNotFoundException.class, () -> loader.loadClass(MainController.class.getName()));
        assertThrows(ClassNotFoundException.class, () -> loader.loadClass("javafx.application.Platform"));
        assertThrows(ClassNotFoundException.class, () -> loader.loadClass("net.sf.saxon.s9api.Processor"));
    }

    @Test
    void offersTheJavaRuntimeIncludingSwing() throws Exception {
        assertNotNull(loader.loadClass("javax.swing.JOptionPane"));
        assertNotNull(loader.loadClass("java.net.http.HttpClient"));
    }
}
