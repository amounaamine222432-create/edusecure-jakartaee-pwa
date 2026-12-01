package tn.supcom.edusecure.persistence;
import javax.sql.DataSource;
import java.sql.*;
import java.util.UUID;
public final class JdbcDocumentStore implements DocumentStore {
    private final DataSource source;
    public JdbcDocumentStore(DataSource source) { this.source=source; }
    public void insert(Entry e) {
        try(Connection c=source.getConnection()) {
            insert(c,e);
        } catch(SQLException ex) { throw new IllegalStateException("Document storage unavailable",ex); }
    }
    static void insert(Connection c, Entry e) throws SQLException {
        try(PreparedStatement p=c.prepareStatement("INSERT INTO edusecure.document(id,filename,sha256,size_bytes) VALUES (?,?,?,?)")) {
            p.setObject(1,e.id()); p.setString(2,e.filename()); p.setString(3,e.sha256()); p.setLong(4,e.size()); p.executeUpdate();
        }
    }
    public Entry find(UUID id) {
        try(Connection c=source.getConnection(); PreparedStatement p=c.prepareStatement("SELECT filename,sha256,size_bytes FROM edusecure.document WHERE id=?")) {
            p.setObject(1,id); try(ResultSet r=p.executeQuery()) { return r.next()?new Entry(id,r.getString(1),r.getString(2),r.getLong(3)):null; }
        } catch(SQLException ex) { throw new IllegalStateException("Document storage unavailable",ex); }
    }
}
