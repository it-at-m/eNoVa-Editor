package de.muenchen.enovaeditor.pdf;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FSFontUseCase;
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
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumSet;
import java.util.List;

public class PdfWriter {

    private static final List<Font> FONTS = List.of(
            new Font("fonts/DejaVuSans.ttf", 400, FontStyle.NORMAL),
            new Font("fonts/DejaVuSans-Bold.ttf", 700, FontStyle.NORMAL),
            new Font("fonts/DejaVuSans-Oblique.ttf", 400, FontStyle.ITALIC),
            new Font("fonts/DejaVuSans-BoldOblique.ttf", 700, FontStyle.ITALIC)
    );

    public Path write(String html, String baseUri, Path pdfFile) throws AppException {

        PdfRendererBuilder builder = new PdfRendererBuilder();

        // PDF/A erlaubt nur eingebettete Schriften; DejaVu ersetzt jeden Schriftnamen der Vorlagen.
        for (Font font : FONTS) {
            Path fontFile = ApplicationFileUtil.resolveReadableFile(font.file());

            builder.useFont(
                    fontFile.toFile(),
                    "DejaVu Sans",
                    font.weight(),
                    font.style(),
                    true,
                    EnumSet.of(FSFontUseCase.FALLBACK_PRE)
            );
        }

        builder.usePdfAConformance(PdfAConformance.PDFA_2_A);
        builder.useColorProfile(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData());

        builder.withW3cDocument(new W3CDom().fromJsoup(Jsoup.parse(html, baseUri)), baseUri);

        OutputStream out;

        try {
            out = Files.newOutputStream(pdfFile, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw writeException(openFailureMessage(e), pdfFile, e);
        }

        try (out) {
            builder.toStream(out);
            builder.run();
        } catch (IOException | RuntimeException e) {
            deleteCreatedFile(pdfFile, e);
            throw writeException(
                    "Das PDF konnte nicht erzeugt werden.",
                    pdfFile,
                    e
            );
        }

        return pdfFile;
    }

    private static String openFailureMessage(IOException exception) {
        return switch (exception) {
            case FileAlreadyExistsException e ->
                    "Das PDF konnte nicht gespeichert werden, weil die Zieldatei bereits existiert.";
            case AccessDeniedException e ->
                    "Das PDF konnte nicht gespeichert werden, weil die Schreibrechte fehlen.";
            case NoSuchFileException e ->
                    "Das PDF konnte nicht gespeichert werden, weil ein Bestandteil des Zielpfads nicht vorhanden ist.";
            case FileSystemException e ->
                    "Das PDF konnte wegen eines Dateisystemfehlers nicht gespeichert werden.";
            default -> "Das PDF konnte nicht gespeichert werden.";
        };
    }

    private static void deleteCreatedFile(Path file, Exception writeFailure) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            writeFailure.addSuppressed(e);
        }
    }

    private static AppException writeException(String message, Path pdfFile, Exception cause) {
        return new AppException(
                message,
                List.of(new ErrorDetail("PDF-Datei", pdfFile.toString())),
                cause
        );
    }

    private record Font(String file, int weight, FontStyle style) {
    }
}
