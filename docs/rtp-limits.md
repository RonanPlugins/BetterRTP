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
      Worlds: {}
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

```yaml
Settings:
  Cooldown:
    Enabled: true
    Time: 300
    PerWorld: false
    Limit:
      Amount: 3
      Time: 86400
      PerWorld: true
      Worlds:
        world: 5
        world_the_end: 0
```

Players can RTP five times per rolling day into `world`, unlimited times into
`world_the_end`, and three times into any other world. The regular cooldown
is still server-wide in this example. Set `Cooldown.PerWorld: true` if you
also want separate ordinary cooldowns. `Limit.PerWorld` and
`Cooldown.PerWorld` are independent. World overrides are ignored when
`Limit.PerWorld: false`.

## Permission overrides

Assign explicit numeric permissions using a permissions manager:

- `betterrtp.limit.10` allows 10 uses during the configured window.
- `betterrtp.limit.0` allows unlimited uses but **does not bypass the ordinary cooldown**.
- `betterrtp.limit.world_nether.20` overrides the amount for the destination
  world `world_nether`. This works even if the player starts the RTP in a
  different world.

The highest granted amount wins within a scope; zero (unlimited) is most
permissive. A granted destination-specific numeric permission takes precedence
over generic numeric permissions, followed by the configured world amount or
default amount. The duration and global/per-world accounting scope are never
changed by these permissions. Negative, wildcard and malformed numeric nodes
are not used as amounts. A permission manager's contextual grants are evaluated
in the player's active context; use the destination-specific node to reliably
target an RTP destination.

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
  are retained so changing the window or scope does not discard history.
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
