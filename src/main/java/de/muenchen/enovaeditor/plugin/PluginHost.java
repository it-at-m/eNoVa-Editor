package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.plugin.PluginHandle.PluginCall;
import de.muenchen.enovaeditor.plugin.api.CancelledByUserException;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

final class PluginHost {

    private static final Duration PROCESSING_END_TIMEOUT = Duration.ofSeconds(1);

    private final List<PluginHandle> plugins;
    private volatile boolean stopping;

    PluginHost(List<PluginHandle> plugins) {
        this.plugins = List.copyOf(plugins);
    }

    static PluginHost start(Path applicationDirectory, Consumer<AppException> onProblem) {
        return new PluginHost(PluginLoader.load(applicationDirectory, onProblem));
    }

    boolean has(Class<?> extensionPoint) {
        return plugins.stream().anyMatch(plugin -> plugin.is(extensionPoint));
    }

    // Ruft die Plug-ins in ihrer Reihenfolge auf; ein Fehler, ein Abbruch oder das Beenden des Editors beendet die Reihe.
    <T> void forEach(Class<T> extensionPoint, PluginCall<? super T> call) throws AppException, CancelledByUserException {
        for (PluginHandle plugin : plugins) {
            if (stopping) {
                return;
            }
            if (!plugin.is(extensionPoint)) {
                continue;
            }
            try {
                plugin.run(extensionPoint, call);
            } catch (CancelledByUserException | VirtualMachineError e) {
                throw e;
            } catch (Throwable e) {
                if (stopping) {
                    // Folge der Unterbrechung, kein Fehler des Plug-ins
                    return;
                }
                throw new AppException(
                        "Das Plug-in \"" + plugin + "\" ist fehlgeschlagen.",
                        List.of(PluginHandle.causeDetail(e), PluginHandle.SHARING_HINT),
                        e
                );
            }
        }
    }

    /**
     * @param processing Thread der letzten Verarbeitung oder {@code null}, wenn es keine gab
     */
    void stop(Thread processing) {
        stopping = true;
        if (processing != null) {
            processing.interrupt();
        }
        // Erst warten, damit kein bereits gestopptes Plug-in noch aufgerufen wird. Endet die Verarbeitung nicht, braucht
        // das Plug-in dafür womöglich stop().
        boolean ended = hasEnded(processing);
        forEachReversed(PluginHandle::stop);
        // Einer noch laufenden Verarbeitung würden sonst Klassen fehlen; dann räumt erst das Prozessende auf.
        if (ended || hasEnded(processing)) {
            forEachReversed(PluginHandle::close);
        }
    }

    private static boolean hasEnded(Thread processing) {
        try {
            return processing == null || processing.join(PROCESSING_END_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // Beim Beenden kann der Editor Fehler nicht mehr melden; sie sollen nur die übrigen Plug-ins nicht betreffen.
    private void forEachReversed(PluginCall<PluginHandle> call) {
        for (PluginHandle plugin : plugins.reversed()) {
            try {
                call.run(plugin);
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable ignored) {
            }
        }
    }
}
