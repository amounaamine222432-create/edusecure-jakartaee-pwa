package tn.supcom.edusecure.watermark;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDPageContentStream.AppendMode;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.util.Matrix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;

public final class PdfWatermarkService {

    private static final PDType1Font FONT = new PDType1Font(
            Standard14Fonts.FontName.HELVETICA_BOLD);

    public byte[] apply(byte[] source, WatermarkOptions options) {
        Objects.requireNonNull(options, "options");

        try (PDDocument document = PdfConstraints.load(source);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            validateSelectedPages(options, document.getNumberOfPages());

            for (int index = 0; index < document.getNumberOfPages(); index++) {
                if (options.targets(index + 1)) {
                    addWatermark(document, document.getPage(index), options);
                }
            }

            document.save(output);
            return output.toByteArray();
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to watermark PDF", exception);
        }
    }

    private static void validateSelectedPages(WatermarkOptions options, int count) {
        if (options.pages().stream().anyMatch(page -> page > count)) {
            throw new IllegalArgumentException("Selected page does not exist");
        }
    }

    private static void addWatermark(PDDocument document, PDPage page,
                                     WatermarkOptions options) throws IOException {
        PDRectangle box = page.getCropBox();
        float textWidth = FONT.getStringWidth(options.provenance())
                / 1000f * options.fontSize();
        float textHeight = options.fontSize();
        double angle = Math.toRadians(options.rotationDegrees());
        float centerX = box.getLowerLeftX() + box.getWidth() / 2f;
        float centerY = box.getLowerLeftY() + box.getHeight() / 2f;
        float startX = centerX - (float) ((textWidth * Math.cos(angle)
                - textHeight * Math.sin(angle)) / 2d);
        float startY = centerY - (float) ((textWidth * Math.sin(angle)
                + textHeight * Math.cos(angle)) / 2d);

        PDExtendedGraphicsState graphics = new PDExtendedGraphicsState();
        graphics.setNonStrokingAlphaConstant(options.opacity());

        try (PDPageContentStream stream = new PDPageContentStream(
                document, page, AppendMode.APPEND, true, true)) {
            stream.setGraphicsStateParameters(graphics);
            stream.setNonStrokingColor(0.35f, 0.35f, 0.35f);
            stream.beginText();
            stream.setFont(FONT, options.fontSize());
            stream.setTextMatrix(Matrix.getRotateInstance(angle, startX, startY));
            stream.showText(options.provenance());
            stream.endText();
        }
    }
}
