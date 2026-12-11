package de.muenchen.enovaeditor.pdf;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder.PdfAConformance;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.ApplicationFileUtil;
import org.jsoup.Jsoup;
import org.jsoup.helper.W3CDom;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

public class PdfWriter {

    // PDF/A erlaubt nur eingebettete Schriften; DejaVu ersetzt alle Schriftnamen der Vorlagen.
    private static final List<String> FONT_FAMILIES = List.of("Segoe UI", "Helvetica Neue", "Arial", "sans-serif");

    private static final List<Font> FONTS = List.of(
            new Font("fonts/DejaVuSans.ttf", 400, FontStyle.NORMAL),
            new Font("fonts/DejaVuSans-Bold.ttf", 700, FontStyle.NORMAL),
            new Font("fonts/DejaVuSans-Oblique.ttf", 400, FontStyle.ITALIC),
            new Font("fonts/DejaVuSans-BoldOblique.ttf", 700, FontStyle.ITALIC)
    );

    public Path write(Path htmlFile, Path pdfFile) throws AppException {

        PdfRendererBuilder builder = new PdfRendererBuilder();
        builder.useFastMode();

        for (Font font : FONTS) {
            Path fontFile = ApplicationFileUtil.resolveReadableFile(font.file());

            for (String family : FONT_FAMILIES) {
                builder.useFont(fontFile.toFile(), family, font.weight(), font.style(), true);
            }
        }

        builder.usePdfAConformance(PdfAConformance.PDFA_2_U);
        builder.useColorProfile(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData());

        try {
            org.w3c.dom.Document document = new W3CDom().fromJsoup(
                    Jsoup.parse(htmlFile.toFile(), StandardCharsets.UTF_8.name())
            );
            builder.withW3cDocument(document, htmlFile.toUri().toString());
        } catch (IOException e) {
            throw writeException(
                    "Die HTML-Ansicht konnte für das PDF nicht gelesen werden.",
                    htmlFile,
                    pdfFile,
                    e
            );
        }

        try (OutputStream out = Files.newOutputStream(pdfFile, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            builder.toStream(out);
            builder.run();
        } catch (FileAlreadyExistsException e) {
            throw writeException(
                    "Das PDF konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.",
                    htmlFile,
                    pdfFile,
                    e
            );
        } catch (AccessDeniedException e) {
            throw writeException(
                    "Das PDF konnte nicht gespeichert werden, weil die Schreibrechte fehlen.",
                    htmlFile,
                    pdfFile,
                    e
            );
        } catch (IOException | RuntimeException e) {
            deleteQuietly(pdfFile);
            throw writeException(
                    "Das PDF konnte nicht erzeugt werden.",
                    htmlFile,
                    pdfFile,
                    e
            );
        }

        return pdfFile;
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // Die Fehlermeldung zum PDF ist wichtiger als die halbe Datei.
        }
    }

    private static AppException writeException(String message, Path htmlFile, Path pdfFile, Exception cause) {
        return new AppException(
                message,
                List.of(
                        new ErrorDetail("HTML-Datei", htmlFile.toString()),
                        new ErrorDetail("PDF-Datei", pdfFile.toString())
                ),
                cause
        );
    }

    private record Font(String file, int weight, FontStyle style) {
    }
}
