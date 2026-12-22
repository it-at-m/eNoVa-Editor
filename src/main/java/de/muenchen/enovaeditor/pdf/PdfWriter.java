package de.muenchen.enovaeditor.pdf;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FSFontUseCase;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder.PdfAConformance;
import de.muenchen.enovaeditor.error.AppException;
import de.muenchen.enovaeditor.error.ErrorDetail;
import de.muenchen.enovaeditor.util.ApplicationFileUtil;
import de.muenchen.enovaeditor.util.FileWriteUtil;
import org.jsoup.Jsoup;
import org.jsoup.helper.W3CDom;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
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

        try {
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

            FileWriteUtil.writeSafely(pdfFile, false, out -> {
                builder.toStream(out);
                builder.run();
            });
        } catch (IOException | RuntimeException e) {
            throw new AppException(
                    e instanceof FileSystemException fileError
                            ? FileWriteUtil.failureMessage("Das PDF", fileError)
                            : "Das PDF konnte nicht erzeugt werden.",
                    List.of(new ErrorDetail("PDF-Datei", pdfFile.toString())),
                    e
            );
        }

        return pdfFile;
    }

    private record Font(String file, int weight, FontStyle style) {
    }
}
