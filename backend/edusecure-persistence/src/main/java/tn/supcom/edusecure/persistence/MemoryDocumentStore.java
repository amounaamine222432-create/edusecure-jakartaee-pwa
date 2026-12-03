package tn.supcom.edusecure.persistence;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
public final class MemoryDocumentStore implements DocumentStore {
    private final ConcurrentHashMap<UUID,Entry> entries=new ConcurrentHashMap<>();
    public void insert(Entry e) { if(entries.putIfAbsent(e.id(),e)!=null) throw new IllegalStateException("Duplicate document"); }
    public Entry find(UUID id) { return entries.get(id); }
}
