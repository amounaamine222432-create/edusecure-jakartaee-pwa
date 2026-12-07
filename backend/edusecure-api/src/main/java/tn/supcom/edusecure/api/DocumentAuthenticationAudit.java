package tn.supcom.edusecure.api;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;

import java.util.UUID;

import tn.supcom.edusecure.audit.AuditChain;
import tn.supcom.edusecure.security.AuthenticationAuditSink;

@ApplicationScoped
public class DocumentAuthenticationAudit
        implements AuthenticationAuditSink {

    @Inject
    AuditRuntime runtime;

    @Override
    public void denied(
            HttpServletRequest request,
            UUID authenticatedSubject) {

        AuditChain.Action action =
                DocumentAuditFilter.documentAction(
                    request.getMethod(),
                    request.getRequestURI(),
                    request.getContextPath()
                );

        if (action == null) {
            return;
        }

        if (Boolean.TRUE.equals(
                request.getAttribute("audit.committed"))) {
            return;
        }

        runtime.audit().append(
                authenticatedSubject == null
                    ? null
                    : authenticatedSubject.toString(),
                action,
                null,
                AuditChain.Outcome.DENIED
        );

        request.setAttribute(
                "audit.committed",
                Boolean.TRUE
        );
    }
}
