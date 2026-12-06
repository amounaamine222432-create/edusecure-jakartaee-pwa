package tn.supcom.edusecure.security;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public record AuthenticatedIdentity(
        UUID userId,
        Set<String> roles
) {
    public AuthenticatedIdentity {
        Objects.requireNonNull(userId, "User ID is required");
        Objects.requireNonNull(roles, "Roles are required");

        roles = Set.copyOf(roles);

        if (roles.size() > 32 ||
                roles.stream().anyMatch(role ->
                    !role.matches("[A-Z][A-Z0-9_]{1,31}"))) {
            throw new IllegalArgumentException("Invalid roles");
        }
    }
}
