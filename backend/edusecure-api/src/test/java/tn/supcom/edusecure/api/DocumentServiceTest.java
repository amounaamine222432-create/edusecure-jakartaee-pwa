
package tn.supcom.edusecure.api;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DocumentServiceTest {

    private static final UUID OWNER_ID =
            UUID.fromString("fc39e111-4284-4f4c-9a7e-b8bb2572c02b");
    private static final UUID OTHER_USER_ID =
            UUID.fromString("cd8f7af0-41fb-4528-9d76-1671178644bc");

    private final DocumentService service =
            new DocumentService();

    @Test
    void shouldIssueValidDocument() {
        byte[] content = "EduSecure test"
                .getBytes(StandardCharsets.UTF_8);

        var result = service.issue("course.pdf", content, OWNER_ID);

        assertNotNull(result.id());
        assertEquals("course.pdf", result.filename());
        assertEquals(content.length, result.size());
        assertEquals(64, result.sha256().length());
    }

    @Test
    void shouldRejectEmptyDocument() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.issue("course.pdf", new byte[0], OWNER_ID)
        );
    }

    @Test
    void shouldRejectOversizedDocument() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.issue(
                        "course.pdf",
                        new byte[10 * 1024 * 1024 + 1],
                        OWNER_ID)
        );
    }

    @Test
    void shouldRejectInvalidFilename() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.issue("../secret.pdf", new byte[]{1}, OWNER_ID)
        );
    }

    @Test
    void shouldVerifyValidDocument() {
        byte[] content = "Initial content"
                .getBytes(StandardCharsets.UTF_8);

        var issued = service.issue("course.pdf", content, OWNER_ID);

        assertEquals(
                DocumentService.VerificationStatus.VALID,
                service.verify(issued.id(), content, OWNER_ID, false)
        );
    }

    @Test
    void shouldDetectModifiedDocument() {
        byte[] original = "Initial content"
                .getBytes(StandardCharsets.UTF_8);

        var issued = service.issue("course.pdf", original, OWNER_ID);

        byte[] modified = "Modified content"
                .getBytes(StandardCharsets.UTF_8);

        assertEquals(
                DocumentService.VerificationStatus.INVALID,
                service.verify(issued.id(), modified, OWNER_ID, false)
        );
    }

    @Test
    void shouldRejectUnknownDocument() {
        assertEquals(
                DocumentService.VerificationStatus.NOT_FOUND,
                service.verify(UUID.randomUUID(), new byte[]{1}, OWNER_ID, false)
        );
    }

    @Test
    void shouldNotRevealAnotherUsersDocument() {
        byte[] content = "Private document"
                .getBytes(StandardCharsets.UTF_8);
        var issued = service.issue("private.pdf", content, OWNER_ID);

        assertEquals(
                DocumentService.VerificationStatus.NOT_FOUND,
                service.verify(issued.id(), content, OTHER_USER_ID, false)
        );
    }

    @Test
    void shouldAllowAdministratorToVerifyAnotherUsersDocument() {
        byte[] content = "Private document"
                .getBytes(StandardCharsets.UTF_8);
        var issued = service.issue("private.pdf", content, OWNER_ID);

        assertEquals(
                DocumentService.VerificationStatus.VALID,
                service.verify(issued.id(), content, OTHER_USER_ID, true)
        );
    }
}
