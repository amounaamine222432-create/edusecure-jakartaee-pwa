package tn.supcom.edusecure.fingerprint;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDPageContentStream.AppendMode;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.text.PDFTextStripper;
import tn.supcom.edusecure.watermark.InvalidPdfException;
import tn.supcom.edusecure.watermark.PdfConstraints;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PdfFingerprintService {

    public static final int FORMAT_VERSION = 1;
    private static final String PREFIX = "EDUSECURE-FP:";
    private static final Pattern MARKER = Pattern.compile(
            "EDUSECURE-FP:(1):([A-Za-z0-9_-]{22}):"
                    + "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}):"
                    + "([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}):"
                    + "([A-Za-z0-9_-]{43})");
    private static final PDType1Font FONT = new PDType1Font(
            Standard14Fonts.FontName.COURIER);

    private final byte[] hmacKey;
    private final SecureRandom random;

    public PdfFingerprintService(byte[] hmacKey) {
        this(hmacKey, new SecureRandom());
    }

    PdfFingerprintService(byte[] hmacKey, SecureRandom random) {
        if (hmacKey == null || hmacKey.length < 32) {
            throw new IllegalArgumentException("A dedicated HMAC key of at least 256 bits is required");
        }
        this.hmacKey = hmacKey.clone();
        this.random = Objects.requireNonNull(random, "random");
    }

    public FingerprintedPdf apply(byte[] watermarkedPdf, FingerprintContext context) {
        Objects.requireNonNull(context, "context");
        byte[] randomValue = new byte[16];
        random.nextBytes(randomValue);
        String value = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(randomValue);
        String marker = marker(value, context);

        try (PDDocument document = PdfConstraints.load(watermarkedPdf);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (PDPage page : document.getPages()) {
                appendMarker(document, page, marker);
            }
            document.save(output);
            return new FingerprintedPdf(output.toByteArray(), value, FORMAT_VERSION);
        } catch (InvalidPdfException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to fingerprint PDF", exception);
        }
    }

    public FingerprintVerification verify(
            byte[] suspectPdf,
            FingerprintRegistry registry,
            Set<UUID> authorizedDocumentIds) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(authorizedDocumentIds, "authorizedDocumentIds");

        ExtractedMarker extracted = extract(suspectPdf);
        if (extracted == null) {
            return FingerprintVerification.inconclusive();
        }
        if (!validTag(extracted)) {
            return FingerprintVerification.inconclusive();
        }

        FingerprintRegistry.Entry entry = registry.find(extracted.value());
        if (entry == null) {
            return FingerprintVerification.unknown();
        }
        if (entry.formatVersion() != FORMAT_VERSION
                || !entry.documentId().equals(extracted.documentId())
                || !entry.distributionId().equals(extracted.distributionId())) {
            return FingerprintVerification.inconclusive();
        }
        if (!authorizedDocumentIds.contains(entry.documentId())) {
            return FingerprintVerification.unknown();
        }
        return FingerprintVerification.identified(entry);
    }

    private ExtractedMarker extract(byte[] content) {
        try (PDDocument document = PdfConstraints.load(content)) {
            String text = new PDFTextStripper().getText(document);
            Matcher matcher = MARKER.matcher(text);
            Set<ExtractedMarker> markers = new HashSet<>();
            while (matcher.find()) {
                markers.add(new ExtractedMarker(
                        matcher.group(2),
                        UUID.fromString(matcher.group(3)),
                        UUID.fromString(matcher.group(4)),
                        matcher.group(5)));
            }
            if (markers.size() != 1) {
                return null;
            }
            return markers.iterator().next();
        } catch (IOException | IllegalArgumentException exception) {
            return null;
        }
    }

    private boolean validTag(ExtractedMarker marker) {
        String expected = tag(marker.value(), new FingerprintContext(
                marker.documentId(), marker.distributionId()));
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                marker.tag().getBytes(StandardCharsets.US_ASCII));
    }

    private String marker(String value, FingerprintContext context) {
        return PREFIX + FORMAT_VERSION + ':' + value + ':'
                + context.documentId() + ':' + context.distributionId() + ':'
                + tag(value, context);
    }

    private String tag(String value, FingerprintContext context) {
        String canonical = "EDUSECURE-FP|" + FORMAT_VERSION + '|' + value
                + '|' + context.documentId() + '|' + context.distributionId();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(canonical.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA256 is unavailable", exception);
        }
    }

    private static void appendMarker(PDDocument document, PDPage page,
                                     String marker) throws IOException {
        PDExtendedGraphicsState graphics = new PDExtendedGraphicsState();
        graphics.setNonStrokingAlphaConstant(0.15f);
        try (PDPageContentStream stream = new PDPageContentStream(
                document, page, AppendMode.APPEND, true, true)) {
            stream.setGraphicsStateParameters(graphics);
            stream.setNonStrokingColor(0.47f, 0.47f, 0.47f);
            stream.beginText();
            stream.setFont(FONT, 2f);
            stream.newLineAtOffset(
                    page.getCropBox().getLowerLeftX() + 3f,
                    page.getCropBox().getLowerLeftY() + 3f);
            stream.showText(marker);
            stream.endText();
        }
    }

    private record ExtractedMarker(String value, UUID documentId,
                                   UUID distributionId, String tag) {
    }
}
