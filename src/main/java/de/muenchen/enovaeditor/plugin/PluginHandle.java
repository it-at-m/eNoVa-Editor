package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;

import java.io.IOException;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.concurrent.Callable;

final class PluginHandle {

    @FunctionalInterface
    interface PluginCall<T> {
        void run(T extension) throws Exception;
    }

    static final ErrorDetail SHARING_HINT = new ErrorDetail(
            "Hinweis",
            "Meldung und technische Details können sensible Daten enthalten. Bitte vor dem Weitergeben prüfen."
    );

    private final String fileName;
    private final URLClassLoader classLoader;
    private final EnovaPlugin plugin;

    PluginHandle(String fileName, URLClassLoader classLoader, EnovaPlugin plugin) {
        this.fileName = fileName;
        this.classLoader = classLoader;
        this.plugin = plugin;
    }

    static List<PluginHandle> createAll(String fileName, URLClassLoader classLoader) throws Exception {
        return withContextClassLoader(classLoader, () -> ServiceLoader.load(EnovaPlugin.class, classLoader).stream()
                .map(provider -> new PluginHandle(fileName, classLoader, provider.get()))
                .toList());
    }

    boolean is(Class<?> extensionPoint) {
        return extensionPoint.isInstance(plugin);
    }

    <T> void run(Class<T> extensionPoint, PluginCall<? super T> call) throws Exception {
        T extension = extensionPoint.cast(plugin);
        withContextClassLoader(classLoader, () -> {
            call.run(extension);
            return null;
        });
    }

    void stop() throws Exception {
        run(EnovaPlugin.class, EnovaPlugin::stop);
    }

    void close() throws IOException {
        classLoader.close();
    }

    static ErrorDetail causeDetail(Throwable cause) {
        return new ErrorDetail(
                "Meldung des Plug-ins",
                Objects.requireNonNullElse(cause.getMessage(), cause.getClass().getName())
        );
    }

    // Bibliotheken im Plug-in suchen z. B. per ServiceLoader über den Context-Classloader; sie sollen die Klassen des
    // Plug-ins finden, nicht die des Editors.
    private static <R> R withContextClassLoader(ClassLoader classLoader, Callable<R> action) throws Exception {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(classLoader);
        try {
            return action.call();
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    @Override
    public String toString() {
        return fileName;
    }
}
