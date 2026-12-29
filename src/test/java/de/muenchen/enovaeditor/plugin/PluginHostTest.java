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
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginHostTest {

    private final List<String> calls = new CopyOnWriteArrayList<>();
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
        assertTrue(failure.details().contains(PluginHandle.SHARING_HINT));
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
    void stopsAllPluginsInReverseOrderWithTheirClassLoaderAndClosesThem() {
        host(plugin("a"), failingToStop("b"), plugin("c")).stop(null);

        assertEquals(
                List.of("stop c in own context", "stop b in own context", "stop a in own context",
                        "close c", "close b", "close a"),
                calls
        );
    }

    @Test
    void stoppingEndsTheCallsWithoutFailureAndClosesTheClassLoadersAfterwards() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        PluginHost host = host(processor("a", () -> {
            started.countDown();
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } finally {
                calls.add("interrupted a");
            }
        }), processor("b", () -> {
        }));
        FutureTask<Void> processing = processing(host);
        Thread thread = Thread.ofPlatform().daemon().start(processing);
        started.await();

        host.stop(thread);

        processing.get();
        assertEquals(List.of("process a", "interrupted a", "close b", "close a"), calls);
    }

    @Test
    void stopsThePluginsOnlyAfterTheInterruptedProcessingHasEnded() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        PluginHost host = host(processor("a", () -> {
            started.countDown();
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException e) {
                Thread.sleep(Duration.ofMillis(100));
                calls.add("ended a");
            }
        }), plugin("b"));
        FutureTask<Void> processing = processing(host);
        Thread thread = Thread.ofPlatform().daemon().start(processing);
        started.await();

        host.stop(thread);

        processing.get();
        assertEquals(List.of("process a", "ended a", "stop b in own context", "close b", "close a"), calls);
    }

    @Test
    void stopsAPluginThatNeedsItToEndItsProcessing() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        PluginHost host = host(processor("a", () -> {
            started.countDown();
            awaitUninterruptibly(stopped);
            calls.add("ended a");
        }), handle("b", new EnovaPlugin() {
            @Override
            public void stop() {
                stopped.countDown();
            }
        }));
        FutureTask<Void> processing = processing(host);
        Thread thread = Thread.ofPlatform().daemon().start(processing);
        started.await();

        host.stop(thread);

        processing.get();
        assertEquals(List.of("process a", "ended a", "close b", "close a"), calls);
    }

    @Test
    void stoppingCallsNoFurtherPluginAfterOneIgnoringTheInterrupt() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        PluginHost host = host(processor("a", () -> {
            started.countDown();
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException ignored) {
            }
        }), processor("b", () -> {
        }));
        FutureTask<Void> processing = processing(host);
        Thread thread = Thread.ofPlatform().daemon().start(processing);
        started.await();

        host.stop(thread);

        processing.get();
        assertEquals(List.of("process a", "close b", "close a"), calls);
    }

    @Test
    void stoppingLeavesTheClassLoadersOpenWhileAPluginIsStillProcessing() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        PluginHost host = host(processor("a", () -> {
            started.countDown();
            awaitUninterruptibly(finish);
        }));
        FutureTask<Void> processing = processing(host);
        Thread thread = Thread.ofPlatform().daemon().start(processing);
        started.await();

        host.stop(thread);

        assertEquals(List.of("process a"), calls);
        finish.countDown();
        processing.get();
    }

    private FutureTask<Void> processing(PluginHost host) {
        return new FutureTask<>(() -> {
            host.forEach(AnswerProcessor.class, processor -> processor.process(answer));
            return null;
        });
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        while (true) {
            try {
                latch.await();
                return;
            } catch (InterruptedException ignored) {
            }
        }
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
