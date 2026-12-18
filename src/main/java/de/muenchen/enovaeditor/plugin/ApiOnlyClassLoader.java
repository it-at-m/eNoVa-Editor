package de.muenchen.enovaeditor.plugin;

import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;

// Plug-ins sehen nur die Java-Laufzeit und die Plug-in-API, nicht die Bibliotheken des Editors, die sich mit jeder
// Version ändern können. Keine Sandbox: Plug-ins laufen mit den Rechten des Benutzers.
final class ApiOnlyClassLoader extends ClassLoader {

    private static final String API_PACKAGE = EnovaPlugin.class.getPackageName() + ".";

    ApiOnlyClassLoader() {
        super(ClassLoader.getPlatformClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (name.startsWith(API_PACKAGE)) {
            return EnovaPlugin.class.getClassLoader().loadClass(name);
        }
        return super.loadClass(name, resolve);
    }
}
