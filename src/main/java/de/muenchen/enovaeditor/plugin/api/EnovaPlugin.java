package de.muenchen.enovaeditor.plugin.api;

/**
 * Einstiegspunkt eines Plug-ins; was es tut, bestimmen die Erweiterungspunkte, die es zusätzlich implementiert,
 * z. B. {@link AnswerProcessor}.
 * <p>
 * Ein Plug-in ist ein JAR im Ordner {@code plugins} des Programmverzeichnisses, das seine Bibliotheken enthält und
 * seine Implementierung über {@link java.util.ServiceLoader} registriert. Jedes JAR im Ordner enthält genau ein
 * Plug-in. Dieses Paket stellt der Editor bereit; es gehört nicht in das JAR.
 * <p>
 * Das Manifest des JARs nennt unter {@code Enova-Plugin-Id} eine eindeutige ID, die über alle Versionen des Plug-ins
 * gleich bleibt, z. B. {@code de.beispiel.signatur}. Liegen mehrere JARs mit derselben ID im Ordner, lädt der Editor
 * keines davon. {@code Class-Path} im Manifest ist nicht erlaubt.
 * <p>
 * Ein Plug-in sieht nur dieses Paket und die mitgelieferte Java-Laufzeit, nicht die Klassen und Bibliotheken des
 * Editors. Es läuft mit den Rechten des Benutzers.
 * <p>
 * Alle Plug-ins und der Editor teilen sich eine JVM. Ein Plug-in ändert deshalb keine globalen Einstellungen, z. B.
 * System-Properties, Standard-Proxy oder Standard-{@code SSLContext}, sondern konfiguriert nur seine eigenen Objekte.
 * <p>
 * Während der Editor ein Plug-in aufruft, ist dessen Classloader der Context-Classloader des Threads. In eigenen
 * Threads und Thread-Pools setzt ihn das Plug-in bei Bedarf selbst.
 * <p>
 * Dieses Paket ändert sich nur abwärtskompatibel.
 */
public interface EnovaPlugin {

    /**
     * Wird einmal beim Start des Editors aufgerufen und muss schnell zurückkehren, also ohne Dialoge und ohne
     * Zugriffe auf andere Systeme.
     *
     * @throws Exception wenn das Plug-in nicht arbeiten kann; der Editor meldet das, ruft {@link #stop()} nicht auf
     * und arbeitet ohne das Plug-in weiter
     */
    default void start() throws Exception {
    }

    /**
     * Wird einmal beim Beenden des Editors aufgerufen, auch wenn ein Erweiterungspunkt in einem anderen Thread noch
     * läuft; dieser Thread wird unterbrochen und hat danach nur wenige Sekunden, um sich zu beenden. Beendet alle
     * selbst gestarteten Threads und gibt alles frei, was das Plug-in belegt, z. B. Netzwerkverbindungen, Server und
     * Dialoge. Muss schnell zurückkehren. Fehler ignoriert der Editor.
     */
    default void stop() throws Exception {
    }
}
