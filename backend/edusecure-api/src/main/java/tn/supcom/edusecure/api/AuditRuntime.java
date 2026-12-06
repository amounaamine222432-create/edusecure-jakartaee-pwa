package tn.supcom.edusecure.api;

import tn.supcom.edusecure.common.SecretProvider;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.annotation.PostConstruct;
import javax.naming.InitialContext;
import javax.sql.DataSource;
import java.security.SecureRandom;
import java.util.Base64;
import tn.supcom.edusecure.audit.*;
import tn.supcom.edusecure.persistence.*;
/** Shared integration point for document operations and the future IAM module. */
@ApplicationScoped
public class AuditRuntime {
    private AuditStore audit;
    private AuditChain chain;
    private DocumentService documents;
    @PostConstruct
    void initialize() {
        String mode=tn.supcom.edusecure.common.RuntimeConfiguration.resolve(
            "edusecure.storage",
            "EDUSECURE_STORAGE",
            "memory"
        );
        String secret=SecretProvider.optional("audit-hmac-key", "EDUSECURE_AUDIT_KEY");
        byte[] key;
        if(secret!=null) key=Base64.getDecoder().decode(secret);
        else if(mode.equals("memory")) { key=new byte[32]; new SecureRandom().nextBytes(key); }
        else throw new IllegalStateException("Persistent audit requires a configured key");
        chain=new AuditChain(key);
        if(mode.equals("memory")) { audit=new MemoryAuditStore(chain); documents=new DocumentService(); }
        else if(mode.equals("postgres")) {
            try {
                DataSource source=(DataSource)new InitialContext().lookup("java:/jdbc/EduSecureDS");
                audit=new JdbcAuditStore(source,chain); documents=new DocumentService(new JdbcDocumentStore(source));
            } catch(javax.naming.NamingException e) { throw new IllegalStateException("Required datasource unavailable",e); }
        } else throw new IllegalStateException("Invalid storage mode");
    }
    public DocumentService.DocumentRecord issue(
            String filename, byte[] content, java.util.UUID ownerId) {

        if (ownerId == null) {
            throw new IllegalArgumentException("Document owner is required");
        }

        if (audit instanceof JdbcAuditStore jdbc) {
            return documents.issue(
                    filename, content, ownerId,
                    entry -> jdbc.issueDocument(ownerId.toString(), entry));
        }

        return documents.issue(filename, content, ownerId);
    }
    public boolean issuanceAuditedTransactionally() { return audit instanceof JdbcAuditStore; }
    public AuditStore audit() { return audit; }
    public DocumentService documents() { return documents; }
    public boolean verify(AuditChain.Anchor anchor) { return chain.verify(audit.events(),anchor); }
}
