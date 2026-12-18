# RTP usage limits

BetterRTP can limit the number of successful quota-applying RTPs during a
rolling time window. `Settings.Limit` is separate from `Settings.Cooldown` in
`plugins/BetterRTP/config.yml`. Each feature has its own enable switch:

```yaml
Settings:
  Cooldown:
    Enabled: true
    Time: 300
    PerWorld: false
  Limit:
    Enabled: true
    Amount: 3
    Time: 86400
    PerWorld: false
```

This permits at most three RTPs in any rolling 24-hour period, with a five-minute
cooldown between RTPs. Each use expires separately, exactly 24 hours after the
successful teleport, not at midnight or 24 hours after the first use. If the
player teleports at 9 AM, noon and 6 PM, the first slot becomes available at 9 AM
the next day. Both enabled restrictions must allow the request. A player receives
the message for the restriction with the longer remaining wait (or a lifetime
lock message when applicable).

`Limit.Enabled` defaults to `false`: permission-based overrides do not enable it.
The default amount when you enable it is three RTPs per 24 hours. Set
`Limit.Amount: 0` for an unlimited default (numeric permissions can override it). `Limit.Time: 0` means a lifetime limit, equivalent to the old
`LockAfter` feature. Time is in seconds. Limits are global by default.

## Independent restrictions

| `Cooldown.Enabled` | `Limit.Enabled` | Behavior |
| --- | --- | --- |
| true | true | Both restrictions apply |
| true | false | Ordinary cooldown only |
| false | true | Usage quota only; no wait between otherwise permitted RTPs |
| false | false | Neither restriction applies |

For example, set `Cooldown.Enabled: false` and keep `Limit.Enabled: true` with
`Amount: 3`, `Time: 0` to give each player three lifetime RTPs with no ordinary
cooldown. Use [separate bypass permissions](#priority-and-defaults) to exempt
players from one restriction without bypassing the other.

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
- `betterrtp.bypass.cooldown` bypasses ordinary cooldowns only. It does not
  bypass the new quota.
- `betterrtp.bypass.limit` bypasses the usage quota, including consumption of a use,
  but does not bypass ordinary cooldowns. `betterrtp.bypass.*` grants both.
- Numeric permission overrides apply only while `Limit.Enabled: true`.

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
  successful quota-applying RTP recorded after the reset consumes a new use as usual.
  You can reset history even when limits are disabled.
- The ordinary cooldown still applies after a reset. If the player has an active
  five-minute cooldown, resetting the quota does not remove that wait.
- The `%betterrtp_count%` lifetime statistic is not reset.

## Party teleports (BetterRTP Addons)

Party followers are checked individually against their own cooldown, quota and
bypass permissions for the actual destination. A follower who is restricted
receives the normal cooldown/limit message and is not teleported; the leader
and other eligible followers are unaffected. Party followers do not pay an
additional RTP charge. Only a confirmed successful follower teleport records
usage, and bypassing ordinary cooldowns does not bypass the quota.

## Compatibility and storage

- Existing nonzero `Settings.Cooldown.LockAfter` values migrate on startup to
  `Settings.Limit.Amount`, `Time: 0`, `PerWorld: false`. The previous
  cooldown enable state is retained in `Limit.Enabled`, and the legacy lifetime
  total is preserved. An explicitly configured `Settings.Limit` takes
  precedence. A zero/absent legacy lock leaves limits off.
- Existing `%betterrtp_count%` remains the global lifetime RTP statistic,
  incremented once when either cooldown or limit accounting applies. It is
  kept separate from the usage quota so cooldown-only RTPs do not consume quota.
- Existing cooldown and can-RTP cooldown placeholders continue to reflect the
  combined availability wait for compatibility; `%betterrtp_limitwait%` and
  `%betterrtp_canrtplimit%` (optionally suffix `_worldname`) report only the quota.
  A lifetime lock reports the existing infinite indication.
- Old versions did not record the world or time of each use. Rolling and
  per-world usage history begins with the first successful RTP after updating;
  it cannot be reconstructed from the old lifetime total.
- The SQLite database stores one timestamped event per qualifying successful
  RTP while limits are enabled, including uses made with an unlimited numeric
  allowance. Limit-disabled or limit-bypassed RTPs do not consume quota. Events
  are retained unless an administrator resets usage, so changing the window or
  scope does not discard history. A fixed legacy baseline prevents new
  cooldown-only statistics from becoming lifetime quota uses.
- Cancelled delays, failed searches and unsuccessful teleports do not consume
  a quota or reset a previous cooldown. Remove/reset cooldown API calls do not
  reset usage history.
- The existing `NOCOOLDOWN` and `IGNORECOOLDOWN` flags now affect **only** the
  ordinary cooldown. `NOLIMIT` checks availability but does not consume a use;
  `IGNORELIMIT` ignores the quota check but consumes a use unless combined
  with `NOLIMIT`. Combine all four to bypass both checks and both writes for a
  single request. `/rtp player_sudo` continues to ignore both checks while
  accounting for qualifying successes.
- The legacy `RTP_PlayerInfo` constructors that accepted cooldown flags apply
  those flags to both restrictions for compatibility with old LockAfter callers.
  The seven-argument constructor or the independent limit setters support
  explicitly separate behavior. External plugins that teleport players without
  using Core's admission checks are responsible for their own enforcement.
- The new usage records are local to this server's SQLite database. MySQL and
  network synchronization are separate work.
