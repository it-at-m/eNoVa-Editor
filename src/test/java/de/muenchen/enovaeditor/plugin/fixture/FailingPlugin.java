package de.muenchen.enovaeditor.plugin.fixture;

import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;

public class FailingPlugin implements EnovaPlugin {

    @Override
    public void start() {
        throw new IllegalArgumentException("Einstellung ungültig");
    }
}
