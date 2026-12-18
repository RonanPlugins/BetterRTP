# Database storage

BetterRTP Core supports SQLite (the default), MySQL, and MariaDB. All Core database
stores use the selected backend: player RTP counts and global cooldown timestamps,
per-world cooldowns, queued destinations, and the experimental chunk-data table.
This does not change BetterRTP Addons' independent storage.

## SQLite (existing installations)

No change is required. A new `plugins/BetterRTP/database.yml` is created on startup,
with `Type: SQLite`. The existing `plugins/BetterRTP/data/database.db` and its table
names remain in use. Changing to MySQL/MariaDB is optional.

## MySQL or MariaDB

1. Create an empty MySQL/MariaDB database and a dedicated database user. BetterRTP
   creates its tables automatically; the database itself must already exist.
   Grant the user SELECT, INSERT, UPDATE, DELETE, CREATE and ALTER privileges on
   that database only. Use a maintained MySQL or MariaDB server.
2. Stop the Minecraft server and back up your existing `plugins/BetterRTP/data/database.db`.
3. Edit `plugins/BetterRTP/database.yml` (not `config.yml`).

```yaml
Type: MySQL
MySQL:
  Host: db.example.com
  Port: 3306
  Database: betterrtp
  Username: betterrtp
  Password: 'replace-with-your-own-password'
  TablePrefix: survival_
  SSLMode: verify-full
```

Use `Type: MariaDB` for MariaDB with the same settings. The plugin bundles the
Java 8-compatible MariaDB Connector/J driver supporting both database servers.
No separate JDBC plugin is needed.

4. Start the server. Check the console for the selected backend and successful
   database initialization. Correct an invalid config or connection and restart.

The default TLS mode (`verify-full`) requires a certificate trusted by the JVM
and matching the hostname. Configure your JVM's trust store if your database
uses a private CA. For a trusted local/private connection explicitly configured
without TLS, set `SSLMode: disable`; do not use it over an untrusted network.

Keep `database.yml` private. It is not uploaded through the web editor and
connection failures report SQL state/error codes instead of raw JDBC error
messages that could expose credentials. Changing storage settings requires a full
restart; `/rtp reload` reloads normal plugin settings and retries schema
initialization without switching databases. Use a simple database name
(letters, digits, hyphens and underscores) and a table prefix of 1–48 lowercase letters,
digits or underscores.

## Data and server isolation

- The selected MySQL/MariaDB schema starts empty. BetterRTP does **not** copy
  existing SQLite records automatically. The SQLite database remains intact;
  switching back to SQLite after restart resumes using those existing records.
  Back up both databases before switching backends.
- Use a different database or table prefix on each Minecraft server. A remote
  backend stores data centrally but does not provide cross-server cooldown
  synchronization, atomic shared RTP counts or shared queue coordination.
- Remote table names use the configured prefix: `players`, `queue`,
  `chunk_data`, and `cooldowns`. Remote per-world cooldowns are consolidated
  into one table with a composite `world` + `uuid` key, making them easy to
  query and avoiding table name collisions. SQLite keeps its existing tables.
- The remote tables use 36-character UUID columns and BIGINT timestamps,
  retaining the same data model used by SQLite.
- SQL work runs asynchronously. If the configured database cannot be reached,
  the plugin does not switch to SQLite. Normal cooldown-checked RTP waits for
  initial data to load; later reads retry on request. Queue lookups can fall
  back to ordinary safe location generation. Writes that fail are logged;
  there is no durable retry buffer, so monitor database health. A forced
  teleport before remote player data has loaded will not replace stored
  cooldown data with an incomplete session.
- PostgreSQL is not included in this change.

