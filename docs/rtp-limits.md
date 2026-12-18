# RTP usage limits

BetterRTP can limit the number of successful cooldown-applying RTPs during a
rolling time window, independently of the ordinary cooldown. Configure
`Settings.Cooldown` in `plugins/BetterRTP/config.yml`:

```yaml
Settings:
  Cooldown:
    Enabled: true
    Time: 300
    PerWorld: false
    Limit:
      Amount: 3
      Time: 86400
      PerWorld: false
```

This permits at most three RTPs in any rolling 24-hour period, with a five-minute
cooldown between RTPs. Each use expires separately, exactly 24 hours after the
successful teleport, not at midnight or 24 hours after the first use. If the
player teleports at 9 AM, noon and 6 PM, the first slot becomes available at 9 AM
the next day. Both restrictions must allow the request; the cooldown message
shows the longer remaining wait if both are active.

`Limit.Amount: 0` means unlimited by default (a numeric permission can override
it). `Limit.Time: 0` means a lifetime limit, equivalent to the old
`LockAfter` feature. Time is in seconds. Limits are global by default.

## Separate world limits

Set `Limit.PerWorld: true` to count uses separately in each destination world.
With `Amount: 3`, players get three RTPs into each world in the configured
rolling window. The regular cooldown is independent: set
`Cooldown.PerWorld: true` if you also want separate ordinary cooldowns.

Keep the configuration simple and use your permissions plugin to grant
different amounts to users, groups, servers, or worlds.

## Permission overrides

Both forms work with any permission plugin that exposes a player's effective
permissions through Bukkit. Neither format changes `Limit.Time` or
`Limit.PerWorld`.

| Permission | Meaning |
| --- | --- |
| `betterrtp.limit.10` | Allow 10 uses during the configured window. |
| `betterrtp.limit.0` | Unlimited uses; ordinary cooldowns still apply. |
| `betterrtp.limit.world_nether.20` | Allow 20 uses when RTP targets `world_nether`. |

### Recommended: different limits by destination world

Set `Limit.PerWorld: true` for independent counts. Grant explicit destination
permissions **without attaching a world context**. For example, using LuckPerms:

```text
/lp group default permission set betterrtp.limit.world.5 true
/lp group default permission set betterrtp.limit.world_nether.10 true
/lp group default permission set betterrtp.limit.world_the_end.0 true
```

Replace `default` and the world names with those on your server. These
permissions are granted to the player/group regardless of their current world.
BetterRTP matches the world name in the node against the resolved RTP
destination, including cross-world RTP commands. There is no LuckPerms-specific
API dependency.

| Player's current world | RTP destination | Amount |
| --- | --- | --- |
| `world` | `world` | 5 |
| `world` | `world_nether` | 10 |
| `world_nether` | `world` | 5 |
| `world` | `world_the_end` | Unlimited |

If `Limit.PerWorld: false`, these same permission amounts apply to the shared
global count, not separate world totals. Keep `Limit.PerWorld: true` if each
world should have its own allowance.

### Alternative: permission-plugin world contexts

A generic permission such as `betterrtp.limit.5` can also be assigned with a
permission plugin's current-world context. This is useful for RTP within the
player's current world, but **does not select the destination world**.

```text
/lp group default permission set betterrtp.limit.5 true world=world
/lp group default permission set betterrtp.limit.10 true world=world_nether
```

If a player in `world` requests `/rtp world_nether`, the five-use permission is
effective; the Nether's ten-use contextual permission does not become effective
until the player enters that world. This is a consequence of the standard
Bukkit effective-permission lookup. Use the recommended globally granted
destination-specific nodes for correct limits on cross-world RTP.

See [LuckPerms contexts](https://luckperms.net/wiki/Context) for how context
assignments work.

### Priority and defaults

- A granted destination-specific numeric permission overrides any generic
  numeric permission, including a generic unlimited permission.
- Within the matching destination-specific or generic set, the highest
  granted positive amount wins; zero (unlimited) is most permissive.
- If neither kind is granted, the configured `Limit.Amount` is used.
- Negative, wildcard, malformed and denied numeric nodes are not used as
  amounts. Grant explicit amounts via your permission manager.
- The existing `betterrtp.bypass.cooldown` permission bypasses both the
  ordinary cooldown and usage quota.

## Reset a player's limit

Operators and administrators with `betterrtp.resetlimit` (and the normal
`betterrtp.use` command permission) can restore a player's quota without
changing their configured allowance, permission grants, regular cooldown, or
lifetime RTP statistic.

```text
/rtp resetlimit RonanCraft
/rtp resetlimit RonanCraft world_nether
/rtp resetlimit 12345678-1234-1234-1234-123456789abc
```

- Without a world, clears all usage history for that player, including any
  migrated lifetime limit and all per-world usage. A lifetime lock is lifted.
- With a world, clears only that destination's usage history. This form requires
  `Limit.PerWorld: true`; other worlds are unaffected. If you later switch to a
  global quota, removed world uses no longer count toward it. Legacy uses that
  had no recorded world are only cleared by a full reset.
- Online player names and loaded worlds tab-complete (worlds only in per-world
  mode). For offline players, use their exact UUID; there is no profile lookup.
- Both console and authorized players can run the command. World names must
  identify loaded worlds (spaces can be entered as underscores if unambiguous).
- Resets persist in the local SQLite database, take effect for the online
  session after storage succeeds, and survive reconnects and restarts. Any
  successful RTP recorded after the reset consumes a new use as usual.
- The ordinary cooldown still applies after a reset. If the player has an active
  five-minute cooldown, resetting the quota does not remove that wait.
- The `%betterrtp_count%` lifetime statistic is not reset.

## Compatibility and storage

- Existing nonzero `LockAfter` values migrate on startup to
  `Limit.Amount`, `Limit.Time: 0`, `Limit.PerWorld: false`, preserving the
  existing lifetime total. An explicitly configured new Limit takes precedence.
- Existing `%betterrtp_count%` remains the global lifetime RTP count.
  Existing cooldown placeholders account for the quota when evaluating
  availability for a world.
- Old versions did not record the world or time of each use. Rolling and
  per-world usage history begins with the first successful RTP after updating;
  it cannot be reconstructed from the old lifetime total.
- The SQLite database stores one timestamped event per qualifying successful
  RTP, including uses made while the configured amount is unlimited. Events
  are retained unless an administrator resets usage, so changing the window or
  scope does not discard history.
  Long-running servers should account for this growing table in database backups.
- Cancelled delays, failed searches and unsuccessful teleports do not consume
  a quota or reset a previous cooldown. The `NOCOOLDOWN` flag checks but does
  not record; `IGNORECOOLDOWN` skips the check but records unless combined
  with `NOCOOLDOWN`. Disabling cooldowns or the existing bypass permission
  disables both restrictions. Remove/reset cooldown API calls do not reset
  usage history.
- This change applies to the Core RTP flow and the explicit cooldown-recording
  API; an external plugin that teleports players without using Core's admission
  checks is responsible for its own enforcement.
- The new usage records are local to this server's SQLite database. MySQL and
  network synchronization are separate work.
