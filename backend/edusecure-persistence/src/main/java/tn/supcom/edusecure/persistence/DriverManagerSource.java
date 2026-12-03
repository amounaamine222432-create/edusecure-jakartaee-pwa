package tn.supcom.edusecure.persistence;
import javax.sql.DataSource;
import java.sql.*;
import java.io.PrintWriter;
import java.util.logging.Logger;
/** Minimal adapter for command-line tools; server deployments use a managed datasource. */
public record DriverManagerSource(String url,String user,String password) implements DataSource {
    public Connection getConnection() throws SQLException { return DriverManager.getConnection(url,user,password); }
    public Connection getConnection(String u,String p) throws SQLException { return DriverManager.getConnection(url,u,p); }
    public PrintWriter getLogWriter() { return DriverManager.getLogWriter(); }
    public void setLogWriter(PrintWriter w) { DriverManager.setLogWriter(w); }
    public void setLoginTimeout(int seconds) { DriverManager.setLoginTimeout(seconds); }
    public int getLoginTimeout() { return DriverManager.getLoginTimeout(); }
    public Logger getParentLogger() throws SQLFeatureNotSupportedException { throw new SQLFeatureNotSupportedException(); }
    public <T> T unwrap(Class<T> type) throws SQLException { if(type.isInstance(this)) return type.cast(this); throw new SQLException("Unsupported wrapper"); }
    public boolean isWrapperFor(Class<?> type) { return type.isInstance(this); }
    @Override public String toString() { return "DriverManagerSource[redacted]"; }
}
