package tn.supcom.edusecure.persistence;

import tn.supcom.edusecure.common.SecretProvider;

import tn.supcom.edusecure.audit.AuditChain;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Objects;

/** Run as an independent audit operator with a read-only database account. */
public final class AuditCheckpointCli {
    private AuditCheckpointCli() {}
    public static void main(String[] args) throws Exception {
        if(args.length!=2) throw new IllegalArgumentException("Usage: AuditCheckpointCli <trusted-checkpoint> <new-checkpoint>");
        var chain=new AuditChain(Base64.getDecoder().decode(SecretProvider.required("audit-hmac-key", "EDUSECURE_AUDIT_KEY")));
        // Use the driver's standard DataSource through a small DriverManager adapter.
        var source=new DriverManagerSource(required("EDUSECURE_AUDIT_JDBC_URL"),required("EDUSECURE_AUDIT_DB_USER"),SecretProvider.required("audit-checkpoint-db-password", "EDUSECURE_AUDIT_DB_PASSWORD"));
        var store=new JdbcAuditStore(source,chain);
        AuditCheckpoint.advance(chain,store.events(),AuditCheckpoint.read(Path.of(args[0])),Path.of(args[1]));
        System.out.println("Audit integrity verified; checkpoint created.");
    }
    private static String required(String name) { return Objects.requireNonNull(System.getenv(name),"Missing environment variable: "+name); }
}
