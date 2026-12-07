package tn.supcom.edusecure.watermark;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import tn.supcom.edusecure.common.DocumentValidator;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PdfWatermarkServiceTest {

    private final PdfWatermarkService service = new PdfWatermarkService();

    @Test
    void addsSameProvenanceToEveryPageAndPreservesOriginalText()
            throws Exception {
        byte[] source = pdf(3, true);

        byte[] result = service.apply(source,
                WatermarkOptions.allPages("SUP'COM - TEACHER"));

        try (PDDocument document = Loader.loadPDF(result)) {
            assertEquals(3, document.getNumberOfPages());
            assertEquals(90, document.getPage(1).getRotation());
            assertTrue(pageText(document, 1).contains("LESSON 1"));
            for (PDPage page : document.getPages()) {
                assertTrue(hasTextOperand(page, "SUP'COM - TEACHER"));
            }
        }
    }

    @Test
    void onlyMarksSelectedOneBasedPages() throws Exception {
        WatermarkOptions options = new WatermarkOptions(
                "SUPCOM", Set.of(2), 0.20f, 45f, 32f);

        byte[] result = service.apply(pdf(3, false), options);

        try (PDDocument document = Loader.loadPDF(result)) {
            assertFalse(pageText(document, 1).contains("SUPCOM"));
            assertTrue(pageText(document, 2).contains("SUPCOM"));
            assertFalse(pageText(document, 3).contains("SUPCOM"));
        }
    }

    @Test
    void rejectsFakeOversizedAndTooLongPdf() throws Exception {
        assertThrows(InvalidPdfException.class,
                () -> service.apply("not a pdf".getBytes(),
                        WatermarkOptions.allPages("SUPCOM")));
        assertThrows(InvalidPdfException.class,
                () -> service.apply(
                        new byte[(int) DocumentValidator.MAX_DOCUMENT_SIZE + 1],
                        WatermarkOptions.allPages("SUPCOM")));
        byte[] tooManyPages = pdf(101, false);
        assertThrows(InvalidPdfException.class,
                () -> service.apply(tooManyPages,
                        WatermarkOptions.allPages("SUPCOM")));
    }

    @Test
    void rejectsMissingSelectedPageAndUnsafeConfiguration() throws Exception {
        WatermarkOptions missing = new WatermarkOptions(
                "SUPCOM", Set.of(4), 0.20f, 45f, 32f);
        byte[] source = pdf(3, false);

        assertThrows(IllegalArgumentException.class,
                () -> service.apply(source, missing));
        assertThrows(IllegalArgumentException.class,
                () -> new WatermarkOptions("SUPCOM", Set.of(),
                        0.5f, 45f, 32f));
    }

    private static byte[] pdf(int pages, boolean orientations) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int index = 0; index < pages; index++) {
                PDRectangle size = orientations && index == 2
                        ? new PDRectangle(PDRectangle.A4.getHeight(),
                        PDRectangle.A4.getWidth())
                        : PDRectangle.A4;
                PDPage page = new PDPage(size);
                if (orientations && index == 1) {
                    page.setRotation(90);
                }
                document.addPage(page);
                try (PDPageContentStream stream =
                             new PDPageContentStream(document, page)) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(
                            Standard14Fonts.FontName.HELVETICA), 12f);
                    stream.newLineAtOffset(40, 100);
                    stream.showText("LESSON " + (index + 1));
                    stream.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static String pageText(PDDocument document, int page)
            throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(document);
    }

    private static boolean hasTextOperand(PDPage page, String expected)
            throws IOException {
        return new PDFStreamParser(page).parse().stream()
                .filter(COSString.class::isInstance)
                .map(COSString.class::cast)
                .map(COSString::getString)
                .anyMatch(expected::equals);
    }
}
