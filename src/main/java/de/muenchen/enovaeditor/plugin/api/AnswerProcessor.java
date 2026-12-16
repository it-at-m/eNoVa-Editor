package de.muenchen.enovaeditor.plugin.api;

/**
 * Verarbeitet die Antwort, nachdem „Antwort generieren“ sie gespeichert hat, und darf dabei lange dauern, z. B. bis
 * der Benutzer einen Dialog bestätigt. Darf Dateien neben der Antwort ablegen, die Antwort selbst aber nicht ändern.
 */
public interface AnswerProcessor {

    /**
     * @throws CancelledByUserException wenn der Benutzer abgebrochen hat; der Editor zeigt keine Meldung
     * @throws Exception wenn die Verarbeitung fehlgeschlagen ist; der Editor zeigt ihre Meldung
     */
    void process(GeneratedAnswer answer) throws Exception;
}
