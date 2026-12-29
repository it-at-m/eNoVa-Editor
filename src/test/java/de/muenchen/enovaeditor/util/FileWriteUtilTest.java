package de.muenchen.enovaeditor.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileWriteUtilTest {

    @TempDir
    Path folder;

    @Test
    void failedContentLeavesNoFile() throws Exception {
        Path target = folder.resolve("vorschau.pdf");

        assertThrows(IllegalStateException.class, () -> FileWriteUtil.writeSafely(target, false, out -> {
            out.write("halb".getBytes(StandardCharsets.UTF_8));
            throw new IllegalStateException("Renderer");
        }));

        assertEquals(List.of(), files());
    }

    @Test
    void replacingKeepsOnlyTheNewContent() throws Exception {
        Path target = folder.resolve("caseworkers.xml");
        Files.writeString(target, "ALT");

        FileWriteUtil.writeSafely(target, true, out -> out.write('N'));

        assertEquals("N", Files.readString(target));
        assertEquals(List.of(target), files());
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> content = Files.list(folder)) {
            return content.toList();
        }
    }
}
