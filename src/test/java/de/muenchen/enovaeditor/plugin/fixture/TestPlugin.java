package de.muenchen.enovaeditor.plugin.fixture;

import de.muenchen.enovaeditor.plugin.api.EnovaPlugin;
import de.muenchen.enovaeditor.plugin.api.GeneratedAnswer;
import de.muenchen.enovaeditor.plugin.api.AnswerProcessor;

import java.nio.file.Files;
import java.nio.file.Path;

public class TestPlugin implements EnovaPlugin, AnswerProcessor {

    private final boolean createdInOwnContext = inOwnContext();
    private boolean startedInOwnContext;
    private int calls;

    @Override
    public void start() {
        startedInOwnContext = inOwnContext();
    }

    @Override
    public void process(GeneratedAnswer answer) throws Exception {
        Path answerFile = answer.xmlFile();
        Files.writeString(answerFile.resolveSibling(answerFile.getFileName() + ".mark"),
                "isolated=" + (getClass().getClassLoader() != EnovaPlugin.class.getClassLoader())
                        + ", created=" + createdInOwnContext
                        + ", started=" + startedInOwnContext
                        + ", processed=" + inOwnContext()
                        + ", call=" + ++calls
                        + ", xml=" + Files.readString(answerFile));
    }

    private boolean inOwnContext() {
        return Thread.currentThread().getContextClassLoader() == getClass().getClassLoader();
    }
}
