package tn.supcom.edusecure.audit;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;
import static tn.supcom.edusecure.audit.AuditChain.*;
class AuditChainTest {
    private final AuditChain chain=new AuditChain(new byte[32]);
    private final MemoryAuditStore store=new MemoryAuditStore(chain);
    private final Anchor genesis=new Anchor(0,GENESIS);
    @Test void detectsChangesAndTruncation() {
        var a=store.append("subject",Action.LOGIN,null,Outcome.SUCCESS);
        var b=store.append("subject",Action.LOGOUT,null,Outcome.SUCCESS);
        var anchor=AuditChain.head(store.events());
        assertTrue(chain.verify(store.events(),anchor));
        assertFalse(chain.verify(List.of(a),anchor));
        assertFalse(chain.verify(List.of(b,a),genesis));
        var changed=new Event(a.sequence(),a.time(),a.actor(),a.action(),a.resource(),Outcome.FAILURE,a.previous(),a.hash());
        assertFalse(chain.verify(List.of(changed,b),anchor));
        byte[] other=new byte[32]; other[0]=1;
        assertFalse(new AuditChain(other).verify(store.events(),anchor));
    }
    @Test void concurrentAppendsStayOrdered() {
        IntStream.range(0,100).parallel().forEach(i->store.append("user"+i,Action.LOGIN,null,Outcome.SUCCESS));
        assertEquals(100,store.events().size());
        assertTrue(chain.verify(store.events(),genesis));
        assertThrows(UnsupportedOperationException.class,()->store.events().clear());
    }
    @Test void untrustedTextIsNotLogged() {
        var e=store.append("user\r\npassword=secret",Action.LOGIN,null,Outcome.FAILURE);
        assertTrue(e.actor().matches("[0-9a-f]{64}"));
        assertFalse(e.toString().contains("secret"));
        assertEquals("a__b",LogSanitizer.identifier("a\r\nb"));
        assertThrows(IllegalArgumentException.class,()->new AuditChain(new byte[8]));
    }
}
