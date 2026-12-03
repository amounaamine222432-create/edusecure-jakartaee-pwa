package tn.supcom.edusecure.persistence;
import tn.supcom.edusecure.audit.*;
import javax.sql.DataSource;
import java.sql.*;
import java.util.*;
/** PostgreSQL append-only storage; transaction advisory lock serializes writers across instances. */
public final class JdbcAuditStore implements AuditStore {
    private final DataSource source;
    private final AuditChain chain;
    public JdbcAuditStore(DataSource source, AuditChain chain) { this.source=source; this.chain=chain; }
    public AuditChain.Event append(String subject, AuditChain.Action action, UUID resource, AuditChain.Outcome outcome) {
        return appendTransaction(subject,action,resource,outcome,null);
    }
    /** Commit document metadata and its successful audit event in one local transaction. */
    public AuditChain.Event issueDocument(String subject, DocumentStore.Entry document) {
        return appendTransaction(subject,AuditChain.Action.DOCUMENT_ISSUE,document.id(),AuditChain.Outcome.SUCCESS,document);
    }
    private AuditChain.Event appendTransaction(String subject, AuditChain.Action action, UUID resource, AuditChain.Outcome outcome, DocumentStore.Entry document) {
        try(Connection c=source.getConnection()) {
            c.setAutoCommit(false);
            try {
                try(Statement s=c.createStatement()) { s.execute("SELECT pg_advisory_xact_lock(82410521)"); }
                AuditChain.Anchor head=new AuditChain.Anchor(0,AuditChain.GENESIS);
                try(Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT sequence, event_hash FROM edusecure.audit_event ORDER BY sequence DESC LIMIT 1")) {
                    if(r.next()) head=new AuditChain.Anchor(r.getLong(1),r.getString(2));
                }
                var e=chain.next(head,subject,action,resource,outcome);
                try(PreparedStatement p=c.prepareStatement("INSERT INTO edusecure.audit_event(sequence,event_time,actor,action,resource_id,outcome,previous_hash,event_hash) VALUES (?,?,?,?,?,?,?,?)")) {
                    p.setLong(1,e.sequence()); p.setString(2,e.time()); p.setString(3,e.actor()); p.setString(4,e.action().name()); p.setObject(5,e.resource()); p.setString(6,e.outcome().name()); p.setString(7,e.previous()); p.setString(8,e.hash()); p.executeUpdate();
                }
                if(document!=null) JdbcDocumentStore.insert(c,document);
                c.commit(); return e;
            } catch(SQLException|RuntimeException e) { c.rollback(); throw e; }
        } catch(SQLException e) { throw new IllegalStateException("Audit storage unavailable",e); }
    }
    public List<AuditChain.Event> events() {
        try(Connection c=source.getConnection(); Statement s=c.createStatement(); ResultSet r=s.executeQuery("SELECT sequence,event_time,actor,action,resource_id,outcome,previous_hash,event_hash FROM edusecure.audit_event ORDER BY sequence")) {
            List<AuditChain.Event> result=new ArrayList<>();
            while(r.next()) result.add(new AuditChain.Event(r.getLong(1),r.getString(2),r.getString(3),AuditChain.Action.valueOf(r.getString(4)),r.getObject(5,UUID.class),AuditChain.Outcome.valueOf(r.getString(6)),r.getString(7),r.getString(8)));
            return List.copyOf(result);
        } catch(SQLException e) { throw new IllegalStateException("Audit storage unavailable",e); }
    }
}
