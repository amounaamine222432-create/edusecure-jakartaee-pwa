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
import tn.supcom.edusecure.persistence.UserAccount;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PasetoAuthenticationMechanism implements HttpAuthenticationMechanism {

    private final PasetoTokenService tokenService;
    private final IamService iamService;

    public PasetoAuthenticationMechanism() {
        tokenService = null;
        iamService = null;
    }

    @Inject
    public PasetoAuthenticationMechanism(PasetoTokenService tokenService,
                                         IamService iamService) {
        this.tokenService = tokenService;
        this.iamService = iamService;
    }

    @Override
    public AuthenticationStatus validateRequest(HttpServletRequest request,
                                                HttpServletResponse response,
                                                HttpMessageContext context)
            throws AuthenticationException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null) {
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
            Optional<UserAccount> user = iamService.activeUser(userId);
            if (user.isEmpty()) {
                return unauthorized(context);
            }
            return context.notifyContainerAboutLogin(
                    new CallerPrincipal(userId.toString()),
                    user.get().roles());
        } catch (InvalidPasetoTokenException exception) {
            return unauthorized(context);
        }
    }

    private static AuthenticationStatus unauthorized(HttpMessageContext context) {
        context.getResponse().setHeader(
                "WWW-Authenticate", "Bearer realm=\"edusecure\"");
        return context.responseUnauthorized();
    }
}
