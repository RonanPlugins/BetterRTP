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
  SharedCooldowns:
    Enabled: false
    Group: global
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
- With shared cooldowns disabled, use a different database or table prefix on
  each Minecraft server. All data remains server-specific. With shared cooldowns
  enabled, only player data and cooldowns use a shared group namespace; queue
  and chunk tables continue using the server's own distinct table prefix.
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


## Optional network-wide cooldowns

This feature requires MySQL or MariaDB and is disabled by default. It does not
require a proxy plugin or Redis. Each participating server must connect to the
same writable database/schema, use the same `SharedCooldowns.Group`, and have
its own unique `TablePrefix`.

**Survival** (`plugins/BetterRTP/database.yml`):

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
  SharedCooldowns:
    Enabled: true
    Group: global
```

**Skyblock**: use the same database/credentials and group, but change
`TablePrefix` to `skyblock_`:

```yaml
Type: MySQL
MySQL:
  Host: db.example.com
  Port: 3306
  Database: betterrtp
  Username: betterrtp
  Password: 'replace-with-your-own-password'
  TablePrefix: skyblock_
  SSLMode: verify-full
  SharedCooldowns:
    Enabled: true
    Group: global
```

Restart both servers. They now share `betterrtp_shared_global_players`
and `betterrtp_shared_global_cooldowns`. Their queues and chunk caches stay
in `survival_queue`, `survival_chunk_data`, `skyblock_queue` and
`skyblock_chunk_data`. **Do not reuse a server's TablePrefix on another server.**
The default `betterrtp_` prefix is rejected when sharing is enabled to prevent
accidentally sharing the default queue; a unique custom prefix is required.
Prefixes beginning with `betterrtp_shared_` are reserved for group tables.
Group names allow 1–32 lowercase letters, numbers and underscores.

For a separate prison network, use a unique prefix such as `prison_` and
`Group: prison`. To keep all storage independently managed, leave
`SharedCooldowns.Enabled: false` (or turn it off and restart). SQLite requires
sharing to be disabled. Changing the group or toggling sharing requires a
restart and does not migrate existing player data: the selected group or
server-local tables are used as-is, and the queue tables do not change.

### Configuration and scope

- In `config.yml`, enable `Settings.Cooldown.Enabled` on participating
  servers. With `PerWorld: false`, a player's last RTP timestamp is checked
  across the group, independent of world. With `PerWorld: true`, matching
  **destination world names** share their timestamps. Different world names
  have independent world cooldowns. Use consistent cooldown mode, times,
  permission-group settings and `LockAfter` across participating servers
  for predictable behavior; each server evaluates its own configured duration
  and lock limit. A successful per-world RTP also updates the global last-RTP
  timestamp, as in the original behavior.
- The RTP count is group-wide and incremented atomically on successful Core
  teleport; `LockAfter` checks that count. Player UUIDs must match across
  servers (use consistent online-mode/proxy forwarding).
- `NOCOOLDOWN` does not record a new cooldown or count, but still checks the
  existing one. `IGNORECOOLDOWN` skips the time/count check, but records
  cooldown on success unless combined with `NOCOOLDOWN`. Bypass permissions
  and disabled cooldowns retain their normal behavior.
- Explicit API cooldown resets clear the relevant global or world timestamp
  in the shared group while preserving counts and other active reservations.
  A cancelled delay, failed location search, or failed teleport does not reset
  an existing shared cooldown.
- Normal Core RTP reads the database before starting, then rechecks and
  reserves the player's group-wide cooldown state transactionally just before
  teleporting. The reservation prevents two servers from approving competing
  checked/applying requests (even into different worlds), and expires after
  five minutes if a server crashes. No database transaction remains open while
  chunks load or teleportation runs. A successful teleport records the timestamp
  using database time; a failed teleport releases only its own token.
- If a shared query fails, affected RTP requests are refused rather than using
  stale cached cooldowns. A DB failure after the actual teleport can still
  prevent saving its cooldown; the failure is logged and an unresolved
  reservation expires automatically. There is no durable retry buffer.
- Placeholders and synchronous API getters use the last downloaded local cache,
  not a live query on every display update. Core RTP authorization is always
  based on the authoritative shared database. Other plugins that use the Core
  RTP flow receive the same enforcement; explicit calls to the cooldown
  recording API use atomic shared writes but cannot enforce a cooldown on an
  external teleport they did not authorize (including direct Addons party
  teleports). BetterRTP Addons storage remains independent.

