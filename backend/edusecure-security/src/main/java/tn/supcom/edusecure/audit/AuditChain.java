package tn.supcom.edusecure.audit;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Authenticated, deterministic audit records. No free-form request data is accepted. */
public final class AuditChain {
    public static final String GENESIS = "0".repeat(64);
    public enum Action { DOCUMENT_ISSUE, DOCUMENT_VERIFY, LOGIN, LOGOUT, ACCESS_DENIED, ROLE_CHANGE, RESOURCE_CHANGE }
    public enum Outcome { SUCCESS, FAILURE, DENIED, NOT_FOUND, INVALID }
    public record Event(long sequence, String time, String actor, Action action,
                        UUID resource, Outcome outcome, String previous, String hash) {}
    public record Anchor(long sequence, String hash) {}
    private final byte[] key;
    public AuditChain(byte[] key) {
        if (key == null || key.length < 32) throw new IllegalArgumentException("Audit key must contain at least 32 bytes");
        this.key = key.clone();
    }
    private String mac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) { throw new IllegalStateException("Audit cryptography unavailable", e); }
    }
    /** Pseudonymize a trusted authenticated subject; never pass credentials or tokens. */
    public String actor(String subject) {
        return subject == null ? "anonymous" : mac("actor:v1:" + subject);
    }
    public Event next(Anchor head, String subject, Action action, UUID resource, Outcome outcome) {
        var event = new Event(head.sequence()+1, Instant.now().toString(), actor(subject),
                java.util.Objects.requireNonNull(action), resource, java.util.Objects.requireNonNull(outcome), head.hash(), "");
        return new Event(event.sequence(),event.time(),event.actor(),event.action(),event.resource(),event.outcome(),event.previous(),digest(event));
    }
    private String digest(Event e) {
        // All fields have fixed formats or closed enumerations; no delimiter can occur in them.
        return mac("event:v1|"+e.sequence()+"|"+e.time()+"|"+e.actor()+"|"+e.action()+"|"+e.resource()+"|"+e.outcome()+"|"+e.previous());
    }
    public boolean verify(List<Event> events, Anchor trusted) {
        if (trusted == null || trusted.sequence()<0 || (trusted.sequence()==0 && !GENESIS.equals(trusted.hash()))) return false;
        long seq=0; String previous=GENESIS; boolean anchored=trusted.sequence()==0;
        for (Event e:events) {
            if (e.sequence()!=++seq || !previous.equals(e.previous()) || !equal(digest(e),e.hash())) return false;
            previous=e.hash();
            if (seq==trusted.sequence()) anchored=equal(previous,trusted.hash());
        }
        return anchored;
    }
    private static boolean equal(String a,String b) {
        return b!=null && MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),b.getBytes(StandardCharsets.US_ASCII));
    }
    public static Anchor head(List<Event> events) {
        if(events.isEmpty()) return new Anchor(0,GENESIS);
        Event e=events.get(events.size()-1); return new Anchor(e.sequence(),e.hash());
    }
}
