package tn.supcom.edusecure.security;

import tn.supcom.edusecure.common.SecretProvider;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Initialized;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import tn.supcom.edusecure.persistence.IdentityRepository;
import tn.supcom.edusecure.persistence.UserAccount;

import java.util.Arrays;

@ApplicationScoped
public class IamBootstrap {

    private final IdentityRepository repository;
    private final Argon2idPasswordHasher passwordHasher;

    public IamBootstrap() {
        repository = null;
        passwordHasher = null;
    }

    @Inject
    public IamBootstrap(IdentityRepository repository,
                        Argon2idPasswordHasher passwordHasher) {
        this.repository = repository;
        this.passwordHasher = passwordHasher;
    }

    public void initialize(@Observes @Initialized(ApplicationScoped.class) Object event) {
        String email = IamService.normalizeEmail(
                requiredEnvironment("EDUSECURE_BOOTSTRAP_ADMIN_EMAIL"));
        String configuredPassword =
                SecretProvider.required("bootstrap-admin-password", "EDUSECURE_BOOTSTRAP_ADMIN_PASSWORD");
        UserAccount existing = repository.findByEmail(email).orElse(null);
        if (existing != null) {
            if (!existing.active() || !existing.roles().contains("ADMIN")) {
                throw new IllegalStateException(
                        "Configured bootstrap account is not an active administrator");
            }
            return;
        }

        char[] password = configuredPassword.toCharArray();
        try {
            if (password.length < 12 || password.length > 128) {
                throw new IllegalStateException(
                        "Bootstrap administrator password must contain 12 to 128 characters");
            }
            repository.ensureBootstrapAdmin(
                    email, passwordHasher.hash(password));
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be configured");
        }
        return value;
    }
}
