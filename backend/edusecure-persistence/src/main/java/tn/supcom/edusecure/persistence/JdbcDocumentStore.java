package tn.supcom.edusecure.persistence;

import javax.sql.DataSource;
import java.sql.*;
import java.util.Objects;
import java.util.UUID;

public final class JdbcDocumentStore implements DocumentStore {

    private final DataSource source;

    public JdbcDocumentStore(DataSource source) {
        this.source = Objects.requireNonNull(source);
    }

    @Override
    public void insert(Entry entry) {
        try (Connection connection = source.getConnection()) {
            insert(connection, entry);
        } catch (SQLException e) {
            throw new IllegalStateException(
                "Document storage unavailable", e);
        }
    }

    static void insert(Connection connection, Entry entry)
            throws SQLException {

        Objects.requireNonNull(entry);
        Objects.requireNonNull(entry.ownerId(),
            "Document owner is required");

        String sql = """
            INSERT INTO edusecure.document
                (id, owner_id, filename, sha256, size_bytes)
            VALUES (?, ?, ?, ?, ?)
            """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setObject(1, entry.id());
            statement.setObject(2, entry.ownerId());
            statement.setString(3, entry.filename());
            statement.setString(4, entry.sha256());
            statement.setLong(5, entry.size());

            statement.executeUpdate();
        }
    }

    @Override
    public Entry find(UUID id) {

        String sql = """
            SELECT owner_id, filename, sha256, size_bytes
            FROM edusecure.document
            WHERE id = ?
            """;

        try (Connection connection = source.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            statement.setObject(1, id);

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return null;
                }

                return new Entry(
                    id,
                    result.getObject("owner_id", UUID.class),
                    result.getString("filename"),
                    result.getString("sha256"),
                    result.getLong("size_bytes")
                );
            }

        } catch (SQLException e) {
            throw new IllegalStateException(
                "Document storage unavailable", e);
        }
    }
}
