package me.SuperRonanCraft.BetterRTP.references.database;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Properties;

/** Immutable startup-only connection configuration. Credentials never enter config.yml or the web editor. */
final class DatabaseStorage {
    final SqlDialect dialect;
    final String prefix;
    final String sharedGroup;
    private final String url;
    private final Properties properties;

    private DatabaseStorage(SqlDialect dialect, String prefix, String sharedGroup, String url, Properties properties) {
        this.dialect = dialect;
        this.prefix = prefix;
        this.sharedGroup = sharedGroup;
        this.url = url;
        this.properties = properties;
    }

    static DatabaseStorage load(BetterRTP plugin) {
        File file = new File(plugin.getDataFolder(), "database.yml");
        if (!file.exists()) plugin.saveResource("database.yml", false);
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
        } catch (Exception e) {
            // YAML parse errors can include the original line (including passwords).
            throw new IllegalArgumentException("Could not read database.yml; check its YAML syntax.");
        }
        return fromConfig(config, plugin.getDataFolder());
    }

    static DatabaseStorage fromConfig(YamlConfiguration config, File folder) {
        String type = config.getString("Type", "SQLite").trim().toUpperCase(Locale.ROOT);
        boolean sharing = config.getBoolean("MySQL.SharedCooldowns.Enabled", false);
        if ("SQLITE".equals(type)) {
            if (sharing) throw new IllegalArgumentException("SharedCooldowns requires MySQL or MariaDB.");
            File data = new File(folder, "data");
            if (!data.isDirectory() && !data.mkdirs() && !data.isDirectory())
                throw new IllegalArgumentException("Could not create the BetterRTP data directory.");
            return new DatabaseStorage(SqlDialect.SQLITE, "", null, "jdbc:sqlite:" + new File(data, "database.db"), new Properties());
        }
        if (!"MYSQL".equals(type) && !"MARIADB".equals(type))
            throw new IllegalArgumentException("database.yml Type must be SQLite, MySQL or MariaDB.");

        String host = config.getString("MySQL.Host", "localhost").trim();
        int port = config.getInt("MySQL.Port", 3306);
        String database = config.getString("MySQL.Database", "betterrtp").trim();
        String prefix = config.getString("MySQL.TablePrefix", "betterrtp_");
        String username = config.getString("MySQL.Username", "betterrtp");
        String password = config.getString("MySQL.Password", "");
        String ssl = config.getString("MySQL.SSLMode", "verify-full").toLowerCase(Locale.ROOT);
        // Only accept plain host/database names, not arbitrary JDBC URL properties.
        // IPv6 literals must be bracketed.
        if (!host.matches("[A-Za-z0-9._-]+|\\[[0-9A-Fa-f:]+\\]") || port < 1 || port > 65535
                || !database.matches("[A-Za-z0-9_-]{1,64}") || !prefix.matches("[a-z0-9_]{1,48}")
                || username.trim().isEmpty())
            throw new IllegalArgumentException("Invalid MySQL host, port, database, username or table prefix in database.yml.");
        if (!"verify-full".equals(ssl) && !"disable".equals(ssl))
            throw new IllegalArgumentException("MySQL.SSLMode must be verify-full or disable.");

        // Reserve a separate namespace for group tables, never for local queue/chunk tables.
        if (prefix.startsWith("betterrtp_shared_"))
            throw new IllegalArgumentException("MySQL.TablePrefix cannot begin with betterrtp_shared_.");
        String group = sharing ? config.getString("MySQL.SharedCooldowns.Group", "global") : null;
        if (sharing && (group == null || !group.matches("[a-z0-9_]{1,32}")))
            throw new IllegalArgumentException("SharedCooldowns.Group must use 1-32 lowercase letters, digits or underscores.");
        if (sharing && "betterrtp_".equals(prefix))
            throw new IllegalArgumentException("Set a unique MySQL.TablePrefix for each server before enabling SharedCooldowns.");

        Properties props = new Properties();
        props.setProperty("user", username);
        props.setProperty("password", password);
        props.setProperty("sslMode", ssl);
        props.setProperty("connectTimeout", "5000");
        props.setProperty("socketTimeout", "10000");
        return new DatabaseStorage(SqlDialect.MYSQL, prefix, group,
                "jdbc:mariadb://" + host + ":" + port + "/" + database, props);
    }

    boolean isShared() {
        return sharedGroup != null;
    }

    String tableName(SQLite.DATABASE_TYPE type, String logical) {
        String namespace = isShared() && (type == SQLite.DATABASE_TYPE.PLAYERS || type == SQLite.DATABASE_TYPE.COOLDOWN)
                ? "betterrtp_shared_" + sharedGroup + "_" : prefix;
        return dialect.tableName(namespace, type, logical);
    }

    Connection connect() throws SQLException {
        if (dialect == SqlDialect.SQLITE) {
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException e) {
                throw new SQLException("SQLite JDBC driver is unavailable.", e);
            }
            return DriverManager.getConnection(url);
        }
        // Explicit driver instance: works on older Bukkit releases that do not bundle
        // a MySQL driver, and does not depend on DriverManager's plugin classloader lookup.
        Connection connection = new org.mariadb.jdbc.Driver().connect(url, properties);
        if (connection == null) throw new SQLException("MariaDB JDBC driver rejected the connection URL.");
        return connection;
    }
}
