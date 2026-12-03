package tn.supcom.edusecure.persistence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.edusecure.audit.*;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class AuditCheckpointTest {
    @TempDir Path dir;
    @Test void checkpointCannotBeOverwrittenAndDetectsTruncation() throws Exception {
        var chain=new AuditChain(new byte[32]);
        var store=new MemoryAuditStore(chain);
        store.append("subject",AuditChain.Action.LOGIN,null,AuditChain.Outcome.SUCCESS);
        var p=dir.resolve("checkpoint");
        var genesis=new AuditChain.Anchor(0,AuditChain.GENESIS);
        AuditCheckpoint.advance(chain,store.events(),genesis,p);
        var trusted=AuditCheckpoint.read(p);
        assertEquals(AuditChain.head(store.events()),trusted);
        assertThrows(java.nio.file.FileAlreadyExistsException.class,()->AuditCheckpoint.advance(chain,store.events(),trusted,p));
        assertThrows(IllegalStateException.class,()->AuditCheckpoint.advance(chain,List.of(),trusted,dir.resolve("next")));
    }
}
