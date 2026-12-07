package tn.supcom.edusecure.security;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.security.enterprise.AuthenticationException;
import jakarta.security.enterprise.AuthenticationStatus;
import jakarta.security.enterprise.CallerPrincipal;
import jakarta.security.enterprise.authentication.mechanism.http.HttpAuthenticationMechanism;
import jakarta.security.enterprise.authentication.mechanism.http.HttpMessageContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PasetoAuthenticationMechanism implements HttpAuthenticationMechanism {

    @Inject
    jakarta.enterprise.inject.Instance<AuthenticationAuditSink>
            auditSinks;

    private final PasetoTokenVerifier tokenService;
    private final IdentityStatusProvider identityStatusProvider;

    public PasetoAuthenticationMechanism() {
        tokenService = null;
        identityStatusProvider = null;
    }

    @Inject
    public PasetoAuthenticationMechanism(PasetoTokenVerifier tokenService,
                                         IdentityStatusProvider identityStatusProvider) {
        this.tokenService = tokenService;
        this.identityStatusProvider = identityStatusProvider;
    }

    @Override
    public AuthenticationStatus validateRequest(HttpServletRequest request,
                                                HttpServletResponse response,
                                                HttpMessageContext context)
            throws AuthenticationException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null) {
            if (requiresAuthentication(request)) {
                return documentDenial(request, response, context, null, 401);
            }
            return context.doNothing();
        }
        int separator = authorization.indexOf(' ');
        if (separator <= 0
                || !"Bearer".equalsIgnoreCase(authorization.substring(0, separator))
                || separator == authorization.length() - 1
                || authorization.indexOf(' ', separator + 1) >= 0) {
            return documentDenial(request, response, context, null, 401);
        }

        try {
            UUID userId = tokenService.verify(
                    authorization.substring(separator + 1));
            Optional<AuthenticatedIdentity> user = identityStatusProvider.findActiveIdentity(
                    userId, authorization.substring(separator + 1));
            if (user.isEmpty() || !userId.equals(user.get().userId())) {
                return documentDenial(request, response, context, null, 401);
            }
            if (!documentRoleAllowed(request, user.get().roles())) {
                return documentDenial(
                        request, response, context, userId, 403);
            }

            return context.notifyContainerAboutLogin(
                    new CallerPrincipal(userId.toString()),
                    user.get().roles());
        } catch (InvalidPasetoTokenException exception) {
            return documentDenial(request, response, context, null, 401);
        }
    }

    private static boolean requiresAuthentication(
            HttpServletRequest request) {

        String path = request.getRequestURI()
                .substring(request.getContextPath().length());

        return matchesPath(path, "/api/iam/me")
                || matchesPath(path, "/api/iam/users")
                || matchesPath(path, "/api/iam/roles")
                || matchesPath(path, "/api/documents");
    }

    private static boolean matchesPath(
            String path, String protectedPath) {

        return path.equals(protectedPath)
                || path.startsWith(protectedPath + "/");
    }


    static boolean documentRoleAllowed(
            HttpServletRequest request,
            java.util.Set<String> roles) {

        if (!"POST".equals(request.getMethod())) {
            return true;
        }

        String path = request.getRequestURI()
                .substring(request.getContextPath().length());

        return switch (path) {

            case "/api/documents" ->
                    roles.contains("ISSUER");

            case "/api/documents/verify" ->
                    roles.contains("ADMIN")
                    || roles.contains("ISSUER")
                    || roles.contains("TEACHER")
                    || roles.contains("STUDENT");

            default -> true;
        };
    }

    private static boolean isDocumentOperation(
            HttpServletRequest request) {

        if (!"POST".equals(request.getMethod())) {
            return false;
        }

        String path = request.getRequestURI()
                .substring(request.getContextPath().length());

        return path.equals("/api/documents")
                || path.equals("/api/documents/verify");
    }

    private AuthenticationStatus documentDenial(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpMessageContext context,
            UUID subject,
            int status) {

        if (isDocumentOperation(request)) {

            try {

                if (auditSinks == null
                        || !auditSinks.isResolvable()) {
                    throw new IllegalStateException(
                            "Required document audit unavailable");
                }

                auditSinks.get().denied(request, subject);

            } catch (RuntimeException exception) {

                response.setStatus(503);
                response.setHeader("Cache-Control", "no-store");

                return AuthenticationStatus.SEND_FAILURE;
            }
        }

        if (status == 403) {

            response.setStatus(403);
            response.setHeader("Cache-Control", "no-store");

            return AuthenticationStatus.SEND_FAILURE;
        }

        return unauthorized(context);
    }

    private static AuthenticationStatus unauthorized(HttpMessageContext context) {
        context.getResponse().setHeader(
                "WWW-Authenticate", "Bearer realm=\"edusecure\"");
        return context.responseUnauthorized();
    }
}
