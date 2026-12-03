package tn.supcom.edusecure.persistence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tn.supcom.edusecure.audit.*;
import java.sql.SQLException;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@EnabledIfEnvironmentVariable(named="EDUSECURE_TEST_JDBC_URL",matches=".+")
class PostgresIntegrationTest {
    @Test void storesSurviveRepositoryRecreationAndAuditCannotBeMutated() throws Exception {
        var source=new DriverManagerSource(System.getenv("EDUSECURE_TEST_JDBC_URL"),System.getenv("EDUSECURE_TEST_DB_USER"),System.getenv("EDUSECURE_TEST_DB_PASSWORD"));
        var chain=new AuditChain(new byte[32]);
        var doc=new DocumentStore.Entry(UUID.randomUUID(),UUID.randomUUID(),"test.pdf","a".repeat(64),1);
        var store=new JdbcAuditStore(source,chain);
        var event=store.issueDocument("integration-test",doc);
        assertEquals(doc,new JdbcDocumentStore(source).find(doc.id()));
        assertThrows(IllegalStateException.class,()->store.issueDocument("integration-test",doc));
        assertEquals(event.sequence(),AuditChain.head(store.events()).sequence());
        var events=new JdbcAuditStore(source,chain).events();
        assertTrue(events.contains(event));
        assertTrue(chain.verify(events,new AuditChain.Anchor(event.sequence(),event.hash())));
        try(var c=source.getConnection();var s=c.createStatement()) {
            for(String sql: new String[]{"UPDATE edusecure.audit_event SET actor='anonymous' WHERE false","DELETE FROM edusecure.audit_event WHERE false","TRUNCATE edusecure.audit_event"}) {
                // Roll back even if permissions are unexpectedly excessive.
                c.setAutoCommit(false);
                try { var error=assertThrows(SQLException.class,()->s.execute(sql)); assertEquals("42501",error.getSQLState()); }
                finally { c.rollback(); }
            }
        }
    }
}
