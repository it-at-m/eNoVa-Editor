package de.muenchen.enovaeditor.config;

import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ConfigErrorUtil {

    private ConfigErrorUtil() {
    }

    public static AppException invalidConfig(
            Path configPath,
            String message,
            ErrorDetail... context
    ) {
        List<ErrorDetail> details = new ArrayList<>();
        details.add(new ErrorDetail("Datei", configPath.toString()));
        details.addAll(List.of(context));

        return new AppException(message, details);
    }
}
