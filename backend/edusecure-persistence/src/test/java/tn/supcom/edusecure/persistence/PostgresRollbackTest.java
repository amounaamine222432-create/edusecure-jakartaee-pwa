package tn.supcom.edusecure.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tn.supcom.edusecure.audit.AuditChain;

import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(
    named = "EDUSECURE_TEST_JDBC_URL",
    matches = ".+"
)
class PostgresRollbackTest {

    private DriverManagerSource applicationSource() {
        return new DriverManagerSource(
            System.getenv("EDUSECURE_TEST_JDBC_URL"),
            System.getenv("EDUSECURE_TEST_DB_USER"),
            System.getenv("EDUSECURE_TEST_DB_PASSWORD")
        );
    }

    private JdbcAuditStore auditStore() {
        return new JdbcAuditStore(
            applicationSource(),
            new AuditChain(new byte[32])
        );
    }

    @Test
    void failedDocumentInsertRollsBackAuditEvent() {
        var store = auditStore();
        var documents = new JdbcDocumentStore(applicationSource());

        var document = new DocumentStore.Entry(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rollback-test.pdf",
            "b".repeat(64),
            100
        );

        // First issuance succeeds.
        var firstEvent = store.issueDocument(
            "rollback-test",
            document
        );

        int eventsBefore = store.events().size();

        // Same document ID violates the primary key.
        assertThrows(
            IllegalStateException.class,
            () -> store.issueDocument("rollback-test", document)
        );

        // The second audit INSERT must have been rolled back.
        assertEquals(eventsBefore, store.events().size());

        // The original document must remain unchanged.
        assertEquals(document, documents.find(document.id()));

        long matchingEvents = store.events().stream()
            .filter(event -> document.id().equals(event.resource()))
            .filter(event ->
                event.action() == AuditChain.Action.DOCUMENT_ISSUE
            )
            .count();

        assertEquals(1L, matchingEvents);
        assertNotNull(firstEvent);

        // An invalid document must also roll back its audit INSERT.
        var invalid = new DocumentStore.Entry(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "invalid-size.pdf",
            "c".repeat(64),
            0
        );

        assertThrows(
            IllegalStateException.class,
            () -> store.issueDocument("rollback-test", invalid)
        );

        assertNull(documents.find(invalid.id()));
        assertEquals(eventsBefore, store.events().size());
    }

    @Test
    @EnabledIfEnvironmentVariable(
        named = "EDUSECURE_TEST_ENABLE_FAULT_INJECTION",
        matches = "true"
    )
    void failedAuditInsertDoesNotPersistDocument() throws Exception {
        String url = System.getenv("EDUSECURE_TEST_JDBC_URL");

        // Refuse fault injection outside the dedicated CI database.
        assertTrue(
            url.contains("/edusecure_test"),
            "Fault injection requires the isolated test database"
        );

        var admin = new DriverManagerSource(
            url,
            System.getenv("EDUSECURE_TEST_ADMIN_USER"),
            System.getenv("EDUSECURE_TEST_ADMIN_PASSWORD")
        );

        var store = auditStore();
        var documents = new JdbcDocumentStore(applicationSource());

        var document = new DocumentStore.Entry(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "audit-failure.pdf",
            "d".repeat(64),
            100
        );

        int eventsBefore = store.events().size();

        // A privileged connection creates a failure trigger.
        // This is allowed only in the ephemeral CI test database.
        try (Connection connection = admin.getConnection();
             Statement statement = connection.createStatement()) {

            statement.execute("""
                CREATE FUNCTION edusecure.reject_audit_insert_test()
                RETURNS trigger
                LANGUAGE plpgsql
                AS $$
                BEGIN
                    RAISE EXCEPTION 'Forced audit failure'
                        USING ERRCODE = 'P0001';
                END;
                $$
                """);

            try {
                statement.execute("""
                    CREATE TRIGGER reject_audit_insert_test
                    BEFORE INSERT ON edusecure.audit_event
                    FOR EACH ROW
                    EXECUTE FUNCTION edusecure.reject_audit_insert_test()
                    """);

                try {
                    // Audit insertion fails: document cannot be committed.
                    assertThrows(
                        IllegalStateException.class,
                        () -> store.issueDocument(
                            "rollback-test",
                            document
                        )
                    );

                    assertNull(documents.find(document.id()));
                    assertEquals(eventsBefore, store.events().size());

                } finally {
                    statement.execute("""
                        DROP TRIGGER IF EXISTS reject_audit_insert_test
                        ON edusecure.audit_event
                        """);
                }
            } finally {
                statement.execute("""
                    DROP FUNCTION IF EXISTS
                    edusecure.reject_audit_insert_test()
                    """);
            }
        }
    }
}
