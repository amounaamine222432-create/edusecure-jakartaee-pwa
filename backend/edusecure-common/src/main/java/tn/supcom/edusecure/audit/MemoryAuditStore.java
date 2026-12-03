package tn.supcom.edusecure.audit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
/** Volatile development and test implementation. */
public final class MemoryAuditStore implements AuditStore {
    private final AuditChain chain;
    private final List<AuditChain.Event> entries=new ArrayList<>();
    public MemoryAuditStore(AuditChain chain) { this.chain=chain; }
    public synchronized AuditChain.Event append(String subject, AuditChain.Action action, UUID resource, AuditChain.Outcome outcome) {
        var e=chain.next(AuditChain.head(entries),subject,action,resource,outcome); entries.add(e); return e;
    }
    public synchronized List<AuditChain.Event> events() { return List.copyOf(entries); }
}
