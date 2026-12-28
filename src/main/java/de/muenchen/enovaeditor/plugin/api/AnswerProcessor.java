package de.muenchen.enovaeditor.plugin.api;

/**
 * Verarbeitet die Antwort, nachdem „Antwort generieren“ sie gespeichert hat, und darf dabei lange dauern, z. B. bis
 * der Benutzer einen Dialog bestätigt. Darf Dateien neben der Antwort ablegen, die Antwort selbst aber nicht ändern.
 */
public interface AnswerProcessor {

    /**
     * Wird für jede Antwort auf derselben Plug-in-Instanz aufgerufen, auch nach einem Fehler oder Abbruch. Ein Aufruf
     * darf deshalb keinen Zustand hinterlassen, der spätere stört.
     *
     * @throws CancelledByUserException wenn der Benutzer abgebrochen hat; der Editor zeigt keine Meldung
     * @throws Exception wenn die Verarbeitung fehlgeschlagen ist; der Editor zeigt ihre Meldung
     */
    void process(GeneratedAnswer answer) throws Exception;
}
