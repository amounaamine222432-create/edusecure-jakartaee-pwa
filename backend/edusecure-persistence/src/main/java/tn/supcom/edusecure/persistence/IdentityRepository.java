package tn.supcom.edusecure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface IdentityRepository {

    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findById(UUID id);

    List<UserAccount> listUsers(int limit);

    UserAccount createUser(String email,
                           String displayName,
                           String passwordHash);

    void updateDisplayName(UUID id, String displayName);

    void updatePasswordHash(UUID id, String passwordHash);

    void setActive(UUID id, boolean active);

    List<String> listRoles();

    void createRole(String name, String description);

    void deleteRole(String name);

    void setRoles(UUID userId, Set<String> roles);

    void ensureBootstrapAdmin(String email, String passwordHash);
}
