package me.SuperRonanCraft.BetterRTP.references.database;

import lombok.NonNull;
import me.SuperRonanCraft.BetterRTP.BetterRTP;

import java.sql.*;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;

/** Common JDBC store. The historical class name is retained for compatibility with callers. */
public abstract class SQLite {
    private final DATABASE_TYPE type;
    volatile List<String> tables = Collections.emptyList();
    private volatile boolean loaded;

    public String addMissingColumns = "ALTER TABLE %table% ADD COLUMN %column% %type%";

    public SQLite(DATABASE_TYPE type) {
        this.type = type;
    }

    public abstract List<String> getTables();

    private DatabaseStorage storage() {
        return BetterRTP.getInstance().getDatabaseHandler().getStorage();
    }

    // Retain the original SQLite identifier helper; backend-specific SQL uses identifier/table.
    protected static String quoteIdentifier(String identifier) {
        return SqlDialect.SQLITE.quote(identifier);
    }

    protected String identifier(String name) {
        return storage().dialect.quote(name);
    }

    protected String table(String logical) {
        DatabaseStorage storage = storage();
        return storage.dialect.quote(storage.tableName(type, logical));
    }

    protected boolean isShared() {
        return storage().isShared();
    }

    protected boolean isRemote() {
        return storage().dialect == SqlDialect.MYSQL;
    }

    protected String replaceInto() {
        return storage().dialect.replaceInto();
    }

    protected String randomOrder() {
        return storage().dialect.randomOrder();
    }

    public Connection getSQLConnection() throws SQLException {
        return storage().connect();
    }

    /** Snapshot world/config state on the caller's scheduler, then serialize schema work
     * with queued database operations. Only successful initialization marks the store ready. */
    public synchronized void load() {
        loaded = false;
        List<String> requested = getTables();
        tables = requested;
        SQLiteExecutor.EXECUTOR.execute(() -> {
            try {
                if (!requested.isEmpty()) {
                    try (Connection conn = getSQLConnection(); Statement statement = conn.createStatement()) {
                        for (String logical : requested) {
                            statement.executeUpdate(getCreateTable(logical));
                            Set<String> existing = new HashSet<>();
                            try (ResultSet rs = statement.executeQuery("SELECT * FROM " + table(logical) + " WHERE 1 = 0")) {
                                ResultSetMetaData metadata = rs.getMetaData();
                                for (int i = 1; i <= metadata.getColumnCount(); i++)
                                    existing.add(metadata.getColumnName(i).toLowerCase(Locale.ROOT));
                            }
                            if (isRemote() && type == DATABASE_TYPE.COOLDOWN && !existing.contains("world"))
                                throw new SQLException("Remote cooldown table is missing its world column.");
                            if (isShared() && type == DATABASE_TYPE.PLAYERS
                                    && (!existing.contains("claim_token") || !existing.contains("claim_until")))
                                throw new SQLException("Shared player table is missing reservation columns.");
                            for (Enum<?> column : getColumns(type)) {
                                String name = getColumnName(type, column);
                                if (!existing.contains(name.toLowerCase(Locale.ROOT))) {
                                    statement.executeUpdate(addMissingColumns.replace("%column%", identifier(name))
                                            .replace("%type%", getColumnType(type, column)).replace("%table%", table(logical)));
                                }
                            }
                        }
                    }
                }
                synchronized (this) {
                    if (tables == requested) {
                        loaded = true;
                        BetterRTP.debug("Database " + type.name() + " configured and loaded!");
                    }
                }
            } catch (SQLException | RuntimeException | LinkageError e) {
                logFailure("Could not initialize " + type.name() + " database; check database.yml and restart after correcting the settings.", e);
            }
        });
    }

    private String getCreateTable(String logical) {
        StringBuilder sql = new StringBuilder("CREATE TABLE IF NOT EXISTS ").append(table(logical)).append(" (");
        if (isRemote() && type == DATABASE_TYPE.COOLDOWN) {
            return sql.append(identifier("world")).append(" VARCHAR(255) NOT NULL, ")
                    .append(identifier("uuid")).append(" VARCHAR(36) NOT NULL, ")
                    .append(identifier("date")).append(" BIGINT, PRIMARY KEY (")
                    .append(identifier("world")).append(", ").append(identifier("uuid")).append("), INDEX (")
                    .append(identifier("uuid")).append("))")
                    .append(storage().dialect.tableSuffix()).toString();
        }
        Enum<?>[] columns = getColumns(type);
        for (Enum<?> column : columns) {
            sql.append(identifier(getColumnName(type, column))).append(" ").append(getColumnType(type, column));
            if (column != columns[columns.length - 1]) sql.append(", ");
        }
        if (isShared() && type == DATABASE_TYPE.PLAYERS)
            sql.append(", ").append(identifier("claim_token")).append(" VARCHAR(36), ")
                    .append(identifier("claim_until")).append(" BIGINT NOT NULL DEFAULT 0");
        return sql.append(")").append(storage().dialect.tableSuffix()).toString();
    }

    private Enum<?>[] getColumns(DATABASE_TYPE type) {
        switch (type) {
            case CHUNK_DATA: return DatabaseChunkData.COLUMNS.values();
            case PLAYERS: return DatabasePlayers.COLUMNS.values();
            case QUEUE: return DatabaseQueue.COLUMNS.values();
            case COOLDOWN:
            default: return DatabaseCooldowns.COLUMNS.values();
        }
    }

    private String getColumnName(DATABASE_TYPE type, Enum<?> column) {
        switch (type) {
            case CHUNK_DATA: return ((DatabaseChunkData.COLUMNS) column).name;
            case PLAYERS: return ((DatabasePlayers.COLUMNS) column).name;
            case QUEUE: return ((DatabaseQueue.COLUMNS) column).name;
            case COOLDOWN:
            default: return ((DatabaseCooldowns.COLUMNS) column).name;
        }
    }

    private String getColumnType(DATABASE_TYPE type, Enum<?> column) {
        String sqliteType;
        switch (type) {
            case CHUNK_DATA: sqliteType = ((DatabaseChunkData.COLUMNS) column).type; break;
            case PLAYERS: sqliteType = ((DatabasePlayers.COLUMNS) column).type; break;
            case QUEUE: sqliteType = ((DatabaseQueue.COLUMNS) column).type; break;
            case COOLDOWN:
            default: sqliteType = ((DatabaseCooldowns.COLUMNS) column).type;
        }
        return storage().dialect.columnType(sqliteType);
    }

    protected <T> T await(java.util.concurrent.Callable<T> task) throws SQLException {
        try {
            return SQLiteExecutor.EXECUTOR.submit(task).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrupted while waiting for database work.", e);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof SQLException) throw (SQLException) e.getCause();
            throw new SQLException("Database operation failed.", e.getCause());
        }
    }

    protected boolean sqlUpdate(String statement, @NonNull List<Object> params) {
        try (Connection conn = getSQLConnection(); PreparedStatement ps = conn.prepareStatement(statement)) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
            ps.executeUpdate();
            return true;
        } catch (SQLException ex) {
            logFailure(Errors.sqlConnectionExecute(), ex);
            return false;
        }
    }

    boolean sqlUpdate(List<String> statements, List<List<Object>> parameters) {
        try (Connection conn = getSQLConnection()) {
            for (int i = 0; i < statements.size(); i++) {
                try (PreparedStatement ps = conn.prepareStatement(statements.get(i))) {
                    List<Object> params = parameters.get(i);
                    if (params != null)
                        for (int j = 0; j < params.size(); j++) ps.setObject(j + 1, params.get(j));
                    ps.executeUpdate();
                }
            }
            return true;
        } catch (SQLException ex) {
            logFailure(Errors.sqlConnectionExecute(), ex);
            return false;
        }
    }

    public void initialize() {
        // Schema initialization is now verified in load().
    }

    protected void close(PreparedStatement ps, ResultSet rs, Connection conn) {
        try {
            if (rs != null) rs.close();
        } catch (SQLException ex) { logFailure(Errors.sqlConnectionClose(), ex); }
        try {
            if (ps != null) ps.close();
        } catch (SQLException ex) { logFailure(Errors.sqlConnectionClose(), ex); }
        try {
            if (conn != null) conn.close();
        } catch (SQLException ex) { logFailure(Errors.sqlConnectionClose(), ex); }
    }

    /** Database driver exceptions can embed the username or connection URL.
     * Log only the error category/state/code, not credentials or the raw exception. */
    public static void logFailure(String message, Throwable error) {
        String detail = error.getClass().getSimpleName();
        if (error instanceof SQLException) {
            SQLException sql = (SQLException) error;
            detail += " (SQLState=" + sql.getSQLState() + ", code=" + sql.getErrorCode() + ")";
        }
        BetterRTP.getInstance().getLogger().log(Level.SEVERE, message + " [" + detail + "]");
    }

    public boolean isLoaded() {
        return loaded;
    }

    public enum DATABASE_TYPE {
        PLAYERS, COOLDOWN, QUEUE, CHUNK_DATA
    }
}
