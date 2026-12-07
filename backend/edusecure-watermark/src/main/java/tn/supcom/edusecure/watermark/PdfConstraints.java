package tn.supcom.edusecure.watermark;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import tn.supcom.edusecure.common.DocumentValidator;

import java.io.IOException;
import java.util.Arrays;

public final class PdfConstraints {

    public static final int MAX_PAGES = 100;
    private static final byte[] PDF_SIGNATURE = {'%', 'P', 'D', 'F', '-'};

    private PdfConstraints() {
    }

    public static PDDocument load(byte[] content) {
        if (content == null || !DocumentValidator.isValidSize(content.length)) {
            throw new InvalidPdfException("PDF size must be between 1 byte and 10 MiB");
        }
        if (content.length < PDF_SIGNATURE.length
                || !Arrays.equals(PDF_SIGNATURE,
                Arrays.copyOf(content, PDF_SIGNATURE.length))) {
            throw new InvalidPdfException("Document is not a PDF");
        }

        try {
            PDDocument document = Loader.loadPDF(content);
            int pages = document.getNumberOfPages();
            if (pages < 1 || pages > MAX_PAGES) {
                document.close();
                throw new InvalidPdfException("PDF must contain between 1 and 100 pages");
            }
            if (document.isEncrypted()) {
                document.close();
                throw new InvalidPdfException("Encrypted PDFs are not supported");
            }
            return document;
        } catch (InvalidPdfException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            throw new InvalidPdfException("Malformed or unsupported PDF", exception);
        }
    }
}
