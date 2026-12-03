#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

work="$(mktemp -d /tmp/edusecure-core-XXXXXX)"
trap 'rm -rf "$work"' EXIT

COMMON="backend/edusecure-common/src/main/java"
PERSIST="backend/edusecure-persistence/src/main/java"
API="backend/edusecure-api/src/main/java"

echo "=== COMPILATION AUDIT + DOCUMENTS ==="

javac -d "$work" \
  "$COMMON/tn/supcom/edusecure/audit/"*.java \
  "$COMMON/tn/supcom/edusecure/common/DocumentValidator.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/DocumentStore.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/MemoryDocumentStore.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/JdbcDocumentStore.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/JdbcAuditStore.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/AuditCheckpoint.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/AuditCheckpointCli.java" \
  "$PERSIST/tn/supcom/edusecure/persistence/DriverManagerSource.java" \
  "$API/tn/supcom/edusecure/api/DocumentService.java"

cat > "$work/IntegrationSmoke.java" <<'JAVA'
import java.util.*;
import tn.supcom.edusecure.audit.*;
import tn.supcom.edusecure.persistence.*;
import tn.supcom.edusecure.api.DocumentService;

public class IntegrationSmoke {
    static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        System.out.println("PASS: " + label);
    }

    public static void main(String[] args) {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        var repository = new MemoryDocumentStore();
        var service = new DocumentService(repository);
        byte[] content = "EduSecure test".getBytes();

        var doc = service.issue("test.pdf", content, owner);

        check(repository.find(doc.id()).ownerId().equals(owner),
              "Document owner stored");

        check(service.verify(doc.id(), content, owner, false)
              == DocumentService.VerificationStatus.VALID,
              "Owner access");

        check(service.verify(doc.id(), content, stranger, false)
              == DocumentService.VerificationStatus.NOT_FOUND,
              "IDOR protection");

        check(service.verify(doc.id(), content, stranger, true)
              == DocumentService.VerificationStatus.VALID,
              "Administrator access");

        var chain = new AuditChain(new byte[32]);
        var audit = new MemoryAuditStore(chain);

        var event = audit.append(
            owner.toString(),
            AuditChain.Action.DOCUMENT_ISSUE,
            doc.id(),
            AuditChain.Outcome.SUCCESS
        );

        var anchor = AuditChain.head(audit.events());

        check(chain.verify(audit.events(), anchor),
              "Audit chain integrity");

        check(!chain.verify(List.of(), anchor),
              "Audit truncation detected");

        check(event.resource().equals(doc.id()),
              "Audit resource reference");

        System.out.println("INTEGRATION_CORE_PASS");
    }
}
JAVA

javac -cp "$work" -d "$work" "$work/IntegrationSmoke.java"

echo "=== TESTS ==="
java -cp "$work" IntegrationSmoke
