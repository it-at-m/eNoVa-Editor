package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.plugin.PluginHandle.PluginCall;
import de.muenchen.enovaeditor.plugin.api.CancelledByUserException;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

final class PluginHost {

    private final List<PluginHandle> plugins;

    PluginHost(List<PluginHandle> plugins) {
        this.plugins = List.copyOf(plugins);
    }

    static PluginHost start(Path applicationDirectory, Consumer<AppException> onProblem) {
        return new PluginHost(PluginLoader.load(applicationDirectory, onProblem));
    }

    boolean has(Class<?> extensionPoint) {
        return plugins.stream().anyMatch(plugin -> plugin.is(extensionPoint));
    }

    // Ruft die Plug-ins in ihrer Reihenfolge auf; ein Fehler oder Abbruch beendet die Reihe.
    <T> void forEach(Class<T> extensionPoint, PluginCall<? super T> call) throws AppException, CancelledByUserException {
        for (PluginHandle plugin : plugins) {
            if (!plugin.is(extensionPoint)) {
                continue;
            }
            try {
                plugin.run(extensionPoint, call);
            } catch (CancelledByUserException | VirtualMachineError e) {
                throw e;
            } catch (Throwable e) {
                throw new AppException(
                        "Das Plug-in \"" + plugin + "\" ist fehlgeschlagen.",
                        List.of(PluginHandle.causeDetail(e)),
                        e
                );
            }
        }
    }

    // Beim Beenden kann der Editor Fehler nicht mehr melden; sie sollen nur das Stoppen der übrigen Plug-ins nicht
    // verhindern.
    void stop() {
        for (PluginHandle plugin : plugins.reversed()) {
            try {
                plugin.stop();
            } catch (VirtualMachineError e) {
                throw e;
            } catch (Throwable ignored) {
            }
        }
    }
}
