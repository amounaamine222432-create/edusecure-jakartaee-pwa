package tn.supcom.edusecure.api;

import org.junit.jupiter.api.Test;
import tn.supcom.edusecure.audit.AuditChain;

import static org.junit.jupiter.api.Assertions.*;

class DocumentAuditFilterTest {

    @Test
    void resolvesDocumentIssuance() {

        assertEquals(
            AuditChain.Action.DOCUMENT_ISSUE,
            DocumentAuditFilter.documentAction(
                "POST", "/api/documents", "")
        );
    }

    @Test
    void resolvesDocumentVerification() {

        assertEquals(
            AuditChain.Action.DOCUMENT_VERIFY,
            DocumentAuditFilter.documentAction(
                "POST", "/api/documents/verify", "")
        );
    }

    @Test
    void supportsNonRootContext() {

        assertEquals(
            AuditChain.Action.DOCUMENT_VERIFY,
            DocumentAuditFilter.documentAction(
                "POST",
                "/edusecure/api/documents/verify",
                "/edusecure")
        );
    }

    @Test
    void ignoresNonPostRequests() {

        for (String method : new String[] {
                "GET", "HEAD", "OPTIONS",
                "DELETE", "PUT", "TRACE"
        }) {
            assertNull(
                DocumentAuditFilter.documentAction(
                    method, "/api/documents", "")
            );
        }
    }

    @Test
    void ignoresUnrelatedRoutes() {

        for (String path : new String[] {
                "/api/health",
                "/api/iam/login",
                "/api/internal/identity",
                "/api/documents-other"
        }) {
            assertNull(
                DocumentAuditFilter.documentAction(
                    "POST", path, "")
            );
        }
    }

    @Test
    void rejectsMissingRequestPath() {

        assertNull(
            DocumentAuditFilter.documentAction(
                "POST", null, "")
        );
    }
}
