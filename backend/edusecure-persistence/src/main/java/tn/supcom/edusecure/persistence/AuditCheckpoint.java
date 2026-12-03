package tn.supcom.edusecure.persistence;

import tn.supcom.edusecure.audit.AuditChain;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/** Checkpoints must be held on independently protected, append-only storage. */
public final class AuditCheckpoint {
    private AuditCheckpoint() {}
    public static AuditChain.Anchor read(Path path) throws java.io.IOException {
        String[] fields=Files.readString(path).strip().split(" ", -1);
        if(fields.length!=2 || !fields[1].matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid checkpoint");
        long sequence=Long.parseLong(fields[0]);
        if(sequence<0) throw new IllegalArgumentException("Invalid checkpoint sequence");
        return new AuditChain.Anchor(sequence,fields[1]);
    }
    public static void advance(AuditChain chain, List<AuditChain.Event> events, AuditChain.Anchor trusted, Path destination) throws java.io.IOException {
        if(!chain.verify(events,trusted)) throw new IllegalStateException("Audit integrity check failed");
        var head=AuditChain.head(events);
        Files.writeString(destination,head.sequence()+" "+head.hash()+"\n",StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
    }
}
