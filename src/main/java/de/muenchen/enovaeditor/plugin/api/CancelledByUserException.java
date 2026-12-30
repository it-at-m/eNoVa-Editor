package de.muenchen.enovaeditor.plugin.api;

/**
 * Wirft ein Plug-in, wenn der Benutzer abgebrochen hat; der Editor zeigt dann keine Meldung.
 */
public class CancelledByUserException extends Exception {

    public CancelledByUserException() {
        super("Vom Benutzer abgebrochen");
    }
}
