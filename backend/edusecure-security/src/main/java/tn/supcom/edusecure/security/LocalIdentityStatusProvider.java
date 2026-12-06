package tn.supcom.edusecure.security;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class LocalIdentityStatusProvider
        implements IdentityStatusProvider {

    @Inject
    IamService iamService;

    @Override
    public Optional<AuthenticatedIdentity> findActiveIdentity(
            UUID userId, String accessToken) {

        return iamService.activeUser(userId)
                .map(user -> new AuthenticatedIdentity(
                        user.id(),
                        user.roles()));
    }
}
