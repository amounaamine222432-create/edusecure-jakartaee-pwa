package tn.supcom.edusecure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.edusecure.persistence.IdentityConflictException;
import tn.supcom.edusecure.persistence.IdentityRepository;
import tn.supcom.edusecure.persistence.UserAccount;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IamServiceTest {

    private InMemoryIdentityRepository repository;
    private IamService iamService;
    private PasetoTokenService tokenService;

    @BeforeEach
    void setUp() throws Exception {
        repository = new InMemoryIdentityRepository();
        KeyPair keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        tokenService = new PasetoTokenService(
                keys.getPrivate(), keys.getPublic(), Clock.systemUTC());
        iamService = new IamService(
                repository, new Argon2idPasswordHasher(), tokenService);
        iamService.initializeDummyHash();
    }

    @Test
    void registrationCreatesOnlyAStudentAndLoginReturnsPaseto() {
        char[] password = "correct horse battery staple".toCharArray();
        UserAccount user = iamService.register(
                "  Alice@Example.com ", "Alice", password);

        assertEquals("alice@example.com", user.email());
        assertEquals(Set.of("STUDENT"), user.roles());
        assertTrue(allCleared(password));

        var login = iamService.login(
                "alice@example.com",
                "correct horse battery staple".toCharArray()).orElseThrow();

        assertTrue(login.accessToken().startsWith("v4.public."));
        assertEquals(user.id(), tokenService.verify(login.accessToken()));
    }

    @Test
    void registrationRejectsWeakPasswordsAndClearsTheInput() {
        char[] password = "short".toCharArray();

        assertThrows(IllegalArgumentException.class,
                () -> iamService.register("alice@example.com", "Alice", password));
        assertTrue(allCleared(password));
    }

    @Test
    void loginDoesNotAcceptUnknownAccountsOrBadPasswords() {
        assertTrue(iamService.login(
                "missing@example.com",
                "a valid long password".toCharArray()).isEmpty());
        iamService.register(
                "alice@example.com",
                "Alice",
                "correct horse battery staple".toCharArray());
        assertTrue(iamService.login(
                "alice@example.com",
                "incorrect long password".toCharArray()).isEmpty());
    }

    @Test
    void managesRolesWithoutAcceptingMalformedRoleNames() {
        iamService.createRole("AUDITOR", "Reviews document security events");

        assertTrue(iamService.listRoles().contains("AUDITOR"));
        assertThrows(IllegalArgumentException.class,
                () -> iamService.createRole("admin", "Invalid role casing"));
        assertThrows(IllegalArgumentException.class,
                () -> iamService.createRole("ROLE WITH SPACES", "Invalid role"));
    }

    private static boolean allCleared(char[] value) {
        for (char character : value) {
            if (character != '\0') {
                return false;
            }
        }
        return true;
    }

    private static final class InMemoryIdentityRepository
            implements IdentityRepository {

        private final Map<UUID, UserAccount> users = new HashMap<>();
        private final Set<String> roles =
                new HashSet<>(Set.of("ADMIN", "ISSUER", "TEACHER", "STUDENT"));

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            return users.values().stream()
                    .filter(user -> user.email().equals(email))
                    .findFirst();
        }

        @Override
        public Optional<UserAccount> findById(UUID id) {
            return Optional.ofNullable(users.get(id));
        }

        @Override
        public List<UserAccount> listUsers(int limit) {
            return new ArrayList<>(users.values()).stream()
                    .limit(limit).toList();
        }

        @Override
        public UserAccount createUser(String email,
                                      String displayName,
                                      String passwordHash) {
            if (findByEmail(email).isPresent()) {
                throw new IdentityConflictException("Duplicate email");
            }
            UserAccount user = new UserAccount(
                    UUID.randomUUID(), email, displayName,
                    passwordHash, true, Set.of("STUDENT"));
            users.put(user.id(), user);
            return user;
        }

        @Override
        public void updateDisplayName(UUID id, String displayName) {
            UserAccount user = getRequired(id);
            users.put(id, new UserAccount(
                    id, user.email(), displayName, user.passwordHash(),
                    user.active(), user.roles()));
        }

        @Override
        public void updatePasswordHash(UUID id, String passwordHash) {
            UserAccount user = getRequired(id);
            users.put(id, new UserAccount(
                    id, user.email(), user.displayName(), passwordHash,
                    user.active(), user.roles()));
        }

        @Override
        public void setActive(UUID id, boolean active) {
            UserAccount user = getRequired(id);
            users.put(id, new UserAccount(
                    id, user.email(), user.displayName(), user.passwordHash(),
                    active, user.roles()));
        }

        @Override
        public List<String> listRoles() {
            return roles.stream().sorted().toList();
        }

        @Override
        public void createRole(String name, String description) {
            if (!roles.add(name)) {
                throw new IdentityConflictException("Duplicate role");
            }
        }

        @Override
        public void deleteRole(String name) {
            roles.remove(name);
        }

        @Override
        public void setRoles(UUID userId, Set<String> assignedRoles) {
            if (!roles.containsAll(assignedRoles)) {
                throw new IllegalArgumentException("Unknown role");
            }
            UserAccount user = getRequired(userId);
            users.put(userId, new UserAccount(
                    userId, user.email(), user.displayName(), user.passwordHash(),
                    user.active(), assignedRoles));
        }

        @Override
        public void ensureBootstrapAdmin(String email, String passwordHash) {
            UserAccount user = new UserAccount(
                    UUID.randomUUID(), email, "Administrator",
                    passwordHash, true, Set.of("ADMIN"));
            users.put(user.id(), user);
        }

        private UserAccount getRequired(UUID id) {
            return findById(id).orElseThrow(
                    () -> new IllegalArgumentException("User not found"));
        }
    }
}
