package tn.supcom.edusecure.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

/**
 * Application-specific security audit integration.
 * No bearer tokens, passwords or submitted identities.
 */
public interface AuthenticationAuditSink {

    void denied(
            HttpServletRequest request,
            UUID authenticatedSubject
    );
}
