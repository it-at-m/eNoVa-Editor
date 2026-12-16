package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.plugin.api.CancelledByUserException;
import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;
import de.muenchen.enovaeditor.plugin.api.GeneratedAnswer;
import de.muenchen.enovaeditor.plugin.api.AnswerProcessor;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginHostTest {

    private final List<String> calls = new ArrayList<>();
    private final GeneratedAnswer answer = () -> Path.of("answer.xml");

    @Test
    void callsThePluginsOfAnExtensionPointInOrder() throws Exception {
        PluginHost host = host(processor("a", () -> {
        }), plugin("notifier"), processor("b", () -> {
        }));

        host.forEach(AnswerProcessor.class, processor -> processor.process(answer));

        assertTrue(host.has(AnswerProcessor.class));
        assertEquals(List.of("process a", "process b"), calls);
    }

    @Test
    void hasNoExtensionPointWithoutPlugins() {
        assertFalse(host(plugin("notifier")).has(AnswerProcessor.class));
    }

    @Test
    void failureEndsTheCallsWithThePluginsMessage() {
        PluginHost host = host(processor("a", () -> {
            throw new IllegalStateException("Server nicht erreichbar");
        }), processor("b", () -> {
        }));

        AppException failure = assertThrows(
                AppException.class,
                () -> host.forEach(AnswerProcessor.class, processor -> processor.process(answer))
        );

        assertEquals(List.of("process a"), calls);
        assertTrue(failure.getMessage().contains("\"a.jar\""));
        assertEquals("Server nicht erreichbar", failure.details().getFirst().value());
    }

    @Test
    void cancellationEndsTheCallsSilently() {
        PluginHost host = host(processor("a", () -> {
            throw new CancelledByUserException();
        }), processor("b", () -> {
        }));

        assertThrows(
                CancelledByUserException.class,
                () -> host.forEach(AnswerProcessor.class, processor -> processor.process(answer))
        );
        assertEquals(List.of("process a"), calls);
    }

    @Test
    void stopsAllPluginsInReverseOrderWithTheirClassLoaderAndClosesIt() {
        host(plugin("a"), failingToStop("b"), plugin("c")).stop();

        assertEquals(
                List.of("stop c in own context", "close c", "stop b in own context", "close b",
                        "stop a in own context", "close a"),
                calls
        );
    }

    @FunctionalInterface
    private interface Step {
        void run() throws Exception;
    }

    private interface ProcessorPlugin extends EnovaPlugin, AnswerProcessor {
    }

    private PluginHandle processor(String name, Step step) {
        ProcessorPlugin plugin = answer -> {
            calls.add("process " + name);
            step.run();
        };
        return handle(name, plugin);
    }

    private PluginHandle plugin(String name) {
        return handle(name, new EnovaPlugin() {
            @Override
            public void stop() {
                recordStop(name);
            }
        });
    }

    private PluginHandle failingToStop(String name) {
        return handle(name, new EnovaPlugin() {
            @Override
            public void stop() {
                recordStop(name);
                throw new IllegalStateException("Server läuft noch");
            }
        });
    }

    private void recordStop(String name) {
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        calls.add("stop " + name + (context instanceof RecordingClassLoader own && own.name.equals(name)
                ? " in own context" : " in foreign context"));
    }

    private PluginHandle handle(String name, EnovaPlugin plugin) {
        return new PluginHandle(name + ".jar", new RecordingClassLoader(name), plugin);
    }

    private static PluginHost host(PluginHandle... plugins) {
        return new PluginHost(List.of(plugins));
    }

    private final class RecordingClassLoader extends URLClassLoader {

        private final String name;

        RecordingClassLoader(String name) {
            super(new URL[0]);
            this.name = name;
        }

        @Override
        public void close() throws IOException {
            calls.add("close " + name);
            super.close();
        }
    }
}
