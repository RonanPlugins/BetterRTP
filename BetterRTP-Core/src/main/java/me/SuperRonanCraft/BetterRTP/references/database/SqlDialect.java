package me.SuperRonanCraft.BetterRTP.references.database;

/** SQL differences shared by the database stores, independent of JDBC connections. */
enum SqlDialect {
    SQLITE, MYSQL;

    String quote(String name) {
        String delimiter = this == MYSQL ? "`" : "\"";
        return delimiter + name.replace(delimiter, delimiter + delimiter) + delimiter;
    }

    String tableName(String prefix, SQLite.DATABASE_TYPE type, String logical) {
        if (this == SQLITE) return logical;
        switch (type) {
            case PLAYERS: return prefix + "players";
            case QUEUE: return prefix + "queue";
            case CHUNK_DATA: return prefix + "chunk_data";
            case COOLDOWN:
            default:
                return prefix + "cooldowns";
        }
    }

    String columnType(String sqliteType) {
        if (this == SQLITE) return sqliteType;
        switch (sqliteType) {
            case "integer PRIMARY KEY AUTOINCREMENT": return "INT AUTO_INCREMENT PRIMARY KEY";
            case "varchar(32) PRIMARY KEY": return "VARCHAR(36) PRIMARY KEY";
            case "varchar(32)": return "VARCHAR(255)";
            case "long": return "BIGINT";
            case "string": return "VARCHAR(255)";
            default: return sqliteType;
        }
    }

    String tableSuffix() {
        return this == MYSQL ? " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin" : "";
    }

    String replaceInto() {
        return this == MYSQL ? "REPLACE INTO " : "INSERT OR REPLACE INTO ";
    }

    String randomOrder() {
        return this == MYSQL ? "RAND()" : "RANDOM()";
    }
}
