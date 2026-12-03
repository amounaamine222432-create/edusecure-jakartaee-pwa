package tn.supcom.edusecure.audit;
import java.util.List;
import java.util.UUID;
public interface AuditStore {
    AuditChain.Event append(String subject, AuditChain.Action action, UUID resource, AuditChain.Outcome outcome);
    List<AuditChain.Event> events();
}
