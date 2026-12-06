package tn.supcom.edusecure.security;

import java.util.Optional;
import java.util.UUID;

public interface IdentityStatusProvider {

    Optional<AuthenticatedIdentity> findActiveIdentity(UUID userId, String accessToken);
}
