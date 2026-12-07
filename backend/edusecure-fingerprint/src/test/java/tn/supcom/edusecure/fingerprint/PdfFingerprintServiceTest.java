package tn.supcom.edusecure.fingerprint;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PdfFingerprintServiceTest {

    private static final byte[] KEY = new byte[32];
    private final PdfFingerprintService service =
            new PdfFingerprintService(KEY);

    @Test
    void createsDistinct128BitFingerprintsInsideEveryPage() throws Exception {
        FingerprintContext firstContext = context();
        FingerprintContext secondContext = new FingerprintContext(
                firstContext.documentId(), UUID.randomUUID());
        byte[] source = pdfWithPages(2);

        FingerprintedPdf first = service.apply(source, firstContext);
        FingerprintedPdf second = service.apply(source, secondContext);

        assertNotEquals(first.fingerprintValue(), second.fingerprintValue());
        assertEquals(16, Base64.getUrlDecoder().decode(first.fingerprintValue()).length);
        try (PDDocument document = Loader.loadPDF(first.content())) {
            String text = new PDFTextStripper().getText(document);
            assertEquals(2, occurrences(text, "EDUSECURE-FP:1:"));
            assertTrue(text.contains(first.fingerprintValue()));
        }
    }

    @Test
    void identifiesKnownAuthorizedDistribution() throws Exception {
        FingerprintContext context = context();
        UUID studentId = UUID.randomUUID();
        FingerprintedPdf result = service.apply(pdfWithPages(1), context);
        FingerprintRegistry.Entry entry = new FingerprintRegistry.Entry(
                result.fingerprintValue(), context.distributionId(),
                context.documentId(), studentId, 1);

        FingerprintVerification verification = service.verify(
                result.content(), ignored -> entry, Set.of(context.documentId()));

        assertEquals(FingerprintVerdict.IDENTIFIED, verification.verdict());
        assertEquals(entry, verification.match().orElseThrow());
    }

    @Test
    void hidesKnownDistributionOutsideAuthorizedDocuments() throws Exception {
        FingerprintContext context = context();
        FingerprintedPdf result = service.apply(pdfWithPages(1), context);
        FingerprintRegistry.Entry entry = new FingerprintRegistry.Entry(
                result.fingerprintValue(), context.distributionId(),
                context.documentId(), UUID.randomUUID(), 1);

        FingerprintVerification verification = service.verify(
                result.content(), ignored -> entry, Set.of(UUID.randomUUID()));

        assertEquals(FingerprintVerdict.UNKNOWN, verification.verdict());
        assertTrue(verification.match().isEmpty());
    }

    @Test
    void returnsUnknownForValidUnregisteredFingerprint() throws Exception {
        FingerprintedPdf result = service.apply(pdfWithPages(1), context());

        FingerprintVerification verification = service.verify(
                result.content(), ignored -> null, Set.of());

        assertEquals(FingerprintVerdict.UNKNOWN, verification.verdict());
    }

    @Test
    void returnsInconclusiveForAbsentAlteredOrContradictoryMark()
            throws Exception {
        assertEquals(FingerprintVerdict.INCONCLUSIVE,
                service.verify(pdfWithPages(1), ignored -> null, Set.of()).verdict());

        FingerprintContext context = context();
        FingerprintedPdf generated = service.apply(pdfWithPages(1), context);
        String marker;
        try (PDDocument document = Loader.loadPDF(generated.content())) {
            marker = new PDFTextStripper().getText(document).trim();
        }
        char last = marker.charAt(marker.length() - 1);
        String altered = marker.substring(0, marker.length() - 1)
                + (last == 'A' ? 'B' : 'A');
        assertEquals(FingerprintVerdict.INCONCLUSIVE,
                service.verify(pdfWithText(altered), ignored -> null, Set.of()).verdict());

        FingerprintRegistry.Entry contradictory = new FingerprintRegistry.Entry(
                generated.fingerprintValue(), UUID.randomUUID(),
                context.documentId(), UUID.randomUUID(), 1);
        assertEquals(FingerprintVerdict.INCONCLUSIVE,
                service.verify(generated.content(), ignored -> contradictory,
                        Set.of(context.documentId())).verdict());
    }

    @Test
    void requiresDedicated256BitHmacKey() {
        assertThrows(IllegalArgumentException.class,
                () -> new PdfFingerprintService(new byte[31]));
    }

    private static FingerprintContext context() {
        return new FingerprintContext(UUID.randomUUID(), UUID.randomUUID());
    }

    private static byte[] pdfWithPages(int count) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int index = 0; index < count; index++) {
                document.addPage(new PDPage());
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static byte[] pdfWithText(String text) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(
                        Standard14Fonts.FontName.COURIER), 3f);
                stream.newLineAtOffset(2, 2);
                stream.showText(text);
                stream.endText();
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    private static int occurrences(String text, String needle) {
        return (text.length() - text.replace(needle, "").length()) / needle.length();
    }
}
