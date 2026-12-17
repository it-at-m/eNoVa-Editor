package de.muenchen.enovaeditor.config.preview;

public record PreviewConfig(View input, View answer) {

    public enum Storage {
        INPUT_FOLDER("input-folder"),
        TEMP("temp"),
        NONE("none");

        private final String configValue;

        Storage(String configValue) {
            this.configValue = configValue;
        }

        public String configValue() {
            return configValue;
        }
    }

    public record Target(Storage storage, boolean show) {
    }

    public record View(Target html, Target pdf) {

        // PDF none mit Anzeige lehnt der Loader ab, also entsteht hier keine Datei.
        public boolean disabled() {
            return html.storage() == Storage.NONE && !html.show() && pdf.storage() == Storage.NONE;
        }
    }
}
