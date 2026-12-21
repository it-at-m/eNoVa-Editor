package de.muenchen.enovaeditor.config.settings;

import de.muenchen.enovaeditor.config.output.LineEnding;

/**
 * Die über den Dialog „Einstellungen“ pflegbaren Werte. Jeder Wert stammt aus der
 * gleichen Datei, die die IT auch direkt bearbeiten kann.
 *
 * @param senderName Behördenname aus {@code sender-config.xml}
 * @param lineEnding Zeilenenden aus {@code xml-output-config.xml}
 * @param helpUrl    Hilfe-Adresse aus {@code help-config.properties}; leer bedeutet Standard-Hilfeseite
 */
public record Settings(String senderName, LineEnding lineEnding, String helpUrl) {
}
