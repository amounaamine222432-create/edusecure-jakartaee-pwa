package tn.supcom.edusecure.security;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.edusecure.persistence.IdentityConflictException;
import tn.supcom.edusecure.persistence.IdentityRepository;
import tn.supcom.edusecure.persistence.UserAccount;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@ApplicationScoped
public class IamService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern ROLE_PATTERN =
            Pattern.compile("[A-Z][A-Z0-9_]{1,31}");

    private final IdentityRepository repository;
    private final Argon2idPasswordHasher passwordHasher;
    private final PasetoTokenService tokenService;
    private char[] dummyPassword;
    private String dummyPasswordHash;

    public IamService() {
        repository = null;
        passwordHasher = null;
        tokenService = null;
    }

    @Inject
    public IamService(IdentityRepository repository,
                      Argon2idPasswordHasher passwordHasher,
                      PasetoTokenService tokenService) {
        this.repository = repository;
        this.passwordHasher = passwordHasher;
        this.tokenService = tokenService;
    }

    @PostConstruct
    void initializeDummyHash() {
        dummyPassword = new char[]{
                'u', 'n', 'k', 'n', 'o', 'w', 'n', '-', 'a', 'c', 'c', 'o', 'u', 'n', 't'
        };
        try {
            dummyPasswordHash = passwordHasher.hash(dummyPassword);
        } finally {
            java.util.Arrays.fill(dummyPassword, '\0');
            dummyPassword = null;
        }
    }

    public UserAccount register(String email,
                                String displayName,
                                char[] password) {
        try {
            String normalizedEmail = normalizeEmail(email);
            String normalizedName = validateDisplayName(displayName);
            validatePassword(password);
            return repository.createUser(
                    normalizedEmail,
                    normalizedName,
                    passwordHasher.hash(password));
        } catch (IdentityConflictException exception) {
            throw exception;
        } finally {
            if (password != null) {
                java.util.Arrays.fill(password, '\0');
            }
        }
    }

    public Optional<LoginResult> login(String email, char[] password) {
        if (password == null) {
            return Optional.empty();
        }
        char[] passwordToVerify = password;
        if (password.length > 128) {
            passwordToVerify = "invalid-password".toCharArray();
        }
        try {
            String normalizedEmail = normalizeEmail(email);
            UserAccount user = repository.findByEmail(normalizedEmail).orElse(null);
            String hash = user == null ? dummyPasswordHash : user.passwordHash();
            boolean passwordMatches = passwordHasher.verify(passwordToVerify, hash);
            if (user == null || !user.active() || !passwordMatches) {
                return Optional.empty();
            }
            return Optional.of(new LoginResult(
                    tokenService.issue(user.id()), PasetoTokenService.LIFETIME_SECONDS));
        } catch (IllegalArgumentException exception) {
            passwordHasher.verify(passwordToVerify, dummyPasswordHash);
            return Optional.empty();
        } finally {
            java.util.Arrays.fill(password, '\0');
            if (passwordToVerify != password) {
                java.util.Arrays.fill(passwordToVerify, '\0');
            }
        }
    }

    public Optional<UserAccount> activeUser(UUID id) {
        return repository.findById(id).filter(UserAccount::active);
    }

    public UserAccount requireUser(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    public List<UserAccount> listUsers(int limit) {
        return repository.listUsers(limit);
    }

    public UserAccount updateDisplayName(UUID userId, String displayName) {
        repository.updateDisplayName(userId, validateDisplayName(displayName));
        return requireUser(userId);
    }

    public void changePassword(UUID userId,
                               char[] currentPassword,
                               char[] newPassword) {
        try {
            UserAccount user = requireUser(userId);
            if (!passwordHasher.verify(currentPassword, user.passwordHash())) {
                throw new IllegalArgumentException("Current password is incorrect");
            }
            validatePassword(newPassword);
            repository.updatePasswordHash(
                    userId, passwordHasher.hash(newPassword));
        } finally {
            if (currentPassword != null) {
                java.util.Arrays.fill(currentPassword, '\0');
            }
            if (newPassword != null) {
                java.util.Arrays.fill(newPassword, '\0');
            }
        }
    }

    public void setUserActive(UUID userId, boolean active) {
        repository.setActive(userId, active);
    }

    public List<String> listRoles() {
        return repository.listRoles();
    }

    public void createRole(String name, String description) {
        String normalizedName = name == null ? "" : name.strip();
        String normalizedDescription = description == null ? "" : description.strip();
        if (!ROLE_PATTERN.matcher(normalizedName).matches()) {
            throw new IllegalArgumentException("Invalid role name");
        }
        if (normalizedDescription.isEmpty()
                || normalizedDescription.length() > 200) {
            throw new IllegalArgumentException("Invalid role description");
        }
        repository.createRole(normalizedName, normalizedDescription);
    }

    public void deleteRole(String name) {
        repository.deleteRole(name == null ? "" : name.strip());
    }

    public UserAccount setUserRoles(UUID userId, Set<String> roles) {
        if (roles == null || roles.size() > 32
                || roles.stream().anyMatch(role ->
                        role == null || !ROLE_PATTERN.matcher(role).matches())) {
            throw new IllegalArgumentException("Invalid role assignment");
        }
        repository.setRoles(userId, Set.copyOf(roles));
        return requireUser(userId);
    }

    public static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email is required");
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (normalized.length() > 320
                || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid email address");
        }
        return normalized;
    }

    private static String validateDisplayName(String displayName) {
        if (displayName == null) {
            throw new IllegalArgumentException("Display name is required");
        }
        String normalized = displayName.strip();
        if (normalized.isEmpty()
                || normalized.length() > 100
                || normalized.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid display name");
        }
        return normalized;
    }

    private static void validatePassword(char[] password) {
        if (password == null || password.length < 12 || password.length > 128) {
            throw new IllegalArgumentException(
                    "Password must contain between 12 and 128 characters");
        }
    }

    public record LoginResult(String accessToken, long expiresInSeconds) {

        @Override
        public String toString() {
            return "LoginResult[accessToken=<redacted>, expiresInSeconds="
                    + expiresInSeconds + "]";
        }
    }
}
