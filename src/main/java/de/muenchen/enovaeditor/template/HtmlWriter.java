package de.muenchen.enovaeditor.template;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.FileWriteUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

public class HtmlWriter {

    public Path write(String html, Path outputPath) throws AppException {
        try {
            FileWriteUtil.writeSafely(outputPath, false, out -> out.write(html.getBytes(StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new AppException(
                    FileWriteUtil.failureMessage("Die HTML-Datei", e),
                    List.of(new ErrorDetail("Zieldatei", outputPath.toString())),
                    e
            );
        }

        return outputPath;
    }
}
