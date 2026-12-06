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
                return unauthorized(context);
            }
            return context.doNothing();
        }
        int separator = authorization.indexOf(' ');
        if (separator <= 0
                || !"Bearer".equalsIgnoreCase(authorization.substring(0, separator))
                || separator == authorization.length() - 1
                || authorization.indexOf(' ', separator + 1) >= 0) {
            return unauthorized(context);
        }

        try {
            UUID userId = tokenService.verify(
                    authorization.substring(separator + 1));
            Optional<AuthenticatedIdentity> user = identityStatusProvider.findActiveIdentity(
                    userId, authorization.substring(separator + 1));
            if (user.isEmpty() || !userId.equals(user.get().userId())) {
                return unauthorized(context);
            }
            return context.notifyContainerAboutLogin(
                    new CallerPrincipal(userId.toString()),
                    user.get().roles());
        } catch (InvalidPasetoTokenException exception) {
            return unauthorized(context);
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

    private static AuthenticationStatus unauthorized(HttpMessageContext context) {
        context.getResponse().setHeader(
                "WWW-Authenticate", "Bearer realm=\"edusecure\"");
        return context.responseUnauthorized();
    }
}
