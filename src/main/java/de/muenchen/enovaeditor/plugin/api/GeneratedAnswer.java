package de.muenchen.enovaeditor.plugin.api;

import java.nio.file.Path;

/**
 * Die vom Editor erzeugte Antwort; wird nur vom Editor implementiert.
 */
public interface GeneratedAnswer {

    Path xmlFile();
}
