package tn.supcom.edusecure.persistence;

import tn.supcom.edusecure.common.SecretProvider;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@ApplicationScoped
public class PostgresIdentityRepository implements IdentityRepository {

    private static final List<String> BUILT_IN_ROLES =
            List.of("ADMIN", "ISSUER", "TEACHER", "STUDENT");

    private HikariDataSource dataSource;

    @PostConstruct
    void initialize() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(requiredEnvironment("EDUSECURE_DB_URL"));
        config.setUsername(requiredEnvironment("EDUSECURE_DB_USER"));
        config.setPassword(SecretProvider.required("iam-db-password", "EDUSECURE_DB_PASSWORD"));
        config.setPoolName("edusecure-identity");
        config.setMaximumPoolSize(10);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(5_000);
        config.setInitializationFailTimeout(10_000);
        dataSource = new HikariDataSource(config);

        createSchemaAndRoles();
    }

    @PreDestroy
    void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @Override
    public Optional<UserAccount> findByEmail(String email) {
        String sql = """
                SELECT id, email, display_name, password_hash, active
                FROM iam_users
                WHERE email = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email.toLowerCase(Locale.ROOT));
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(readUser(connection, result))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to load user by email", exception);
        }
    }

    @Override
    public Optional<UserAccount> findById(UUID id) {
        String sql = """
                SELECT id, email, display_name, password_hash, active
                FROM iam_users
                WHERE id = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? Optional.of(readUser(connection, result))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to load user", exception);
        }
    }

    @Override
    public List<UserAccount> listUsers(int limit) {
        if (limit < 1 || limit > 200) {
            throw new IllegalArgumentException("User limit must be between 1 and 200");
        }
        String sql = """
                SELECT id, email, display_name, password_hash, active
                FROM iam_users
                ORDER BY email
                LIMIT ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet result = statement.executeQuery()) {
                List<UserAccount> users = new ArrayList<>();
                while (result.next()) {
                    users.add(readUser(connection, result));
                }
                return List.copyOf(users);
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to list users", exception);
        }
    }

    @Override
    public UserAccount createUser(String email,
                                  String displayName,
                                  String passwordHash) {
        String sql = """
                INSERT INTO iam_users (id, email, display_name, password_hash)
                VALUES (?, ?, ?, ?)
                """;
        UUID id = UUID.randomUUID();
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setObject(1, id);
                    statement.setString(2, email.toLowerCase(Locale.ROOT));
                    statement.setString(3, displayName);
                    statement.setString(4, passwordHash);
                    statement.executeUpdate();
                }
                addRole(connection, id, "STUDENT");
                connection.commit();
            } catch (RuntimeException | SQLException exception) {
                connection.rollback();
                throw exception;
            }
            return new UserAccount(
                    id, email.toLowerCase(Locale.ROOT), displayName,
                    passwordHash, true, Set.of("STUDENT"));
        } catch (SQLException exception) {
            throw databaseError("Unable to create user", exception);
        }
    }

    @Override
    public void updateDisplayName(UUID id, String displayName) {
        updateUserField(
                "UPDATE iam_users SET display_name = ?, updated_at = now() WHERE id = ?",
                displayName,
                id,
                "Unable to update user profile");
    }

    @Override
    public void updatePasswordHash(UUID id, String passwordHash) {
        updateUserField(
                "UPDATE iam_users SET password_hash = ?, updated_at = now() WHERE id = ?",
                passwordHash,
                id,
                "Unable to update password");
    }

    @Override
    public void setActive(UUID id, boolean active) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!userExists(connection, id)) {
                    throw new IllegalArgumentException("User not found");
                }
                if (!active) {
                    preventLastAdminRemoval(connection, id);
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE iam_users SET active = ?, updated_at = now() WHERE id = ?")) {
                    statement.setBoolean(1, active);
                    statement.setObject(2, id);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (RuntimeException | SQLException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to update user status", exception);
        }
    }

    @Override
    public List<String> listRoles() {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT name FROM iam_roles ORDER BY name");
             ResultSet result = statement.executeQuery()) {
            List<String> roles = new ArrayList<>();
            while (result.next()) {
                roles.add(result.getString(1));
            }
            return List.copyOf(roles);
        } catch (SQLException exception) {
            throw databaseError("Unable to list roles", exception);
        }
    }

    @Override
    public void createRole(String name, String description) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO iam_roles (name, description) VALUES (?, ?)")) {
            statement.setString(1, name);
            statement.setString(2, description);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw databaseError("Unable to create role", exception);
        }
    }

    @Override
    public void deleteRole(String name) {
        if (BUILT_IN_ROLES.contains(name)) {
            throw new IllegalArgumentException("Built-in roles cannot be deleted");
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM iam_roles WHERE name = ?")) {
            statement.setString(1, name);
            if (statement.executeUpdate() == 0) {
                throw new IllegalArgumentException("Role not found");
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to delete role", exception);
        }
    }

    @Override
    public void setRoles(UUID userId, Set<String> roleNames) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!userExists(connection, userId)) {
                    throw new IllegalArgumentException("User not found");
                }
                for (String role : roleNames) {
                    if (!roleExists(connection, role)) {
                        throw new IllegalArgumentException("Unknown role: " + role);
                    }
                }
                Set<String> currentRoles = loadRoles(connection, userId);
                if (currentRoles.contains("ADMIN")
                        && !roleNames.contains("ADMIN")) {
                    preventLastAdminRemoval(connection, userId);
                }

                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM iam_user_roles WHERE user_id = ?")) {
                    delete.setObject(1, userId);
                    delete.executeUpdate();
                }
                for (String role : roleNames) {
                    addRole(connection, userId, role);
                }
                connection.commit();
            } catch (RuntimeException | SQLException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to update user roles", exception);
        }
    }

    @Override
    public void ensureBootstrapAdmin(String email, String passwordHash) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Optional<UserAccount> existing = findByEmail(email);
                if (existing.isPresent()) {
                    if (!existing.get().active()
                            || !existing.get().roles().contains("ADMIN")) {
                        throw new IllegalStateException(
                                "Configured bootstrap account is not an active administrator");
                    }
                    connection.commit();
                    return;
                }

                UUID id = UUID.randomUUID();
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO iam_users (id, email, display_name, password_hash)
                        VALUES (?, ?, 'EduSecure Administrator', ?)
                        """)) {
                    statement.setObject(1, id);
                    statement.setString(2, email.toLowerCase(Locale.ROOT));
                    statement.setString(3, passwordHash);
                    statement.executeUpdate();
                }
                addRole(connection, id, "ADMIN");
                connection.commit();
            } catch (RuntimeException | SQLException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to bootstrap administrator", exception);
        }
    }

    private void createSchemaAndRoles() {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS iam_users (
                        id UUID PRIMARY KEY,
                        email VARCHAR(320) NOT NULL UNIQUE,
                        display_name VARCHAR(100) NOT NULL,
                        password_hash VARCHAR(255) NOT NULL,
                        active BOOLEAN NOT NULL DEFAULT TRUE,
                        created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                        updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS iam_roles (
                        name VARCHAR(32) PRIMARY KEY,
                        description VARCHAR(200) NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS iam_user_roles (
                        user_id UUID NOT NULL REFERENCES iam_users(id) ON DELETE CASCADE,
                        role_name VARCHAR(32) NOT NULL REFERENCES iam_roles(name) ON DELETE RESTRICT,
                        PRIMARY KEY (user_id, role_name)
                    )
                    """);
            statement.execute("""
                    CREATE UNIQUE INDEX IF NOT EXISTS iam_users_email_lower_unique
                    ON iam_users (lower(email))
                    """);
            for (String role : BUILT_IN_ROLES) {
                try (PreparedStatement seed = connection.prepareStatement("""
                        INSERT INTO iam_roles (name, description)
                        VALUES (?, ?)
                        ON CONFLICT (name) DO NOTHING
                        """)) {
                    seed.setString(1, role);
                    seed.setString(2, role + " role");
                    seed.executeUpdate();
                }
            }
        } catch (SQLException exception) {
            throw databaseError("Unable to initialize IAM database schema", exception);
        }
    }

    private UserAccount readUser(Connection connection, ResultSet result)
            throws SQLException {
        UUID id = result.getObject("id", UUID.class);
        return new UserAccount(
                id,
                result.getString("email"),
                result.getString("display_name"),
                result.getString("password_hash"),
                result.getBoolean("active"),
                loadRoles(connection, id));
    }

    private Set<String> loadRoles(Connection connection, UUID userId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT role_name FROM iam_user_roles WHERE user_id = ? ORDER BY role_name")) {
            statement.setObject(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                Set<String> roles = new HashSet<>();
                while (result.next()) {
                    roles.add(result.getString(1));
                }
                return Set.copyOf(roles);
            }
        }
    }

    private void addRole(Connection connection, UUID userId, String role)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO iam_user_roles (user_id, role_name) VALUES (?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, role);
            statement.executeUpdate();
        }
    }

    private boolean userExists(Connection connection, UUID userId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM iam_users WHERE id = ?")) {
            statement.setObject(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean roleExists(Connection connection, String role)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM iam_roles WHERE name = ?")) {
            statement.setString(1, role);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private void preventLastAdminRemoval(Connection connection, UUID userId)
            throws SQLException {
        int adminCount = 0;
        boolean targetIsAdmin = false;
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT user_id
                FROM iam_user_roles user_roles
                JOIN iam_users users ON users.id = user_roles.user_id
                WHERE user_roles.role_name = 'ADMIN'
                  AND users.active = TRUE
                FOR UPDATE OF user_roles
                """);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                adminCount++;
                targetIsAdmin |= userId.equals(result.getObject(1, UUID.class));
            }
        }
        if (targetIsAdmin && adminCount <= 1) {
            throw new IdentityConflictException(
                    "The last administrator cannot be disabled or demoted");
        }
    }

    private void updateUserField(String sql,
                                 String value,
                                 UUID id,
                                 String errorMessage) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            statement.setObject(2, id);
            if (statement.executeUpdate() == 0) {
                throw new IllegalArgumentException("User not found");
            }
        } catch (SQLException exception) {
            throw databaseError(errorMessage, exception);
        }
    }

    private RuntimeException databaseError(String message, SQLException exception) {
        if ("23505".equals(exception.getSQLState())) {
            return new IdentityConflictException("Email address or role already exists");
        }
        if ("23503".equals(exception.getSQLState())) {
            return new IdentityConflictException(
                    "The role is assigned to a user and cannot be deleted");
        }
        return new IllegalStateException(message, exception);
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be configured");
        }
        return value;
    }
}
