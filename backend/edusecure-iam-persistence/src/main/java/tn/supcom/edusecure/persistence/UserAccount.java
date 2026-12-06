package tn.supcom.edusecure.persistence;

import java.util.Set;
import java.util.UUID;

public final class UserAccount {

    private final UUID id;
    private final String email;
    private final String displayName;
    private final String passwordHash;
    private final boolean active;
    private final Set<String> roles;

    public UserAccount(UUID id,
                       String email,
                       String displayName,
                       String passwordHash,
                       boolean active,
                       Set<String> roles) {
        this.id = id;
        this.email = email;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.active = active;
        this.roles = Set.copyOf(roles);
    }

    public UUID id() {
        return id;
    }

    public String email() {
        return email;
    }

    public String displayName() {
        return displayName;
    }

    public String passwordHash() {
        return passwordHash;
    }

    public boolean active() {
        return active;
    }

    public Set<String> roles() {
        return roles;
    }

    @Override
    public String toString() {
        return "UserAccount[id=" + id
                + ", email=" + email
                + ", active=" + active
                + ", roles=" + roles + "]";
    }
}
