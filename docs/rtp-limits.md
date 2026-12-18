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

Assign explicit numeric permissions using a permissions manager:

- `betterrtp.limit.10` allows 10 uses during the configured window.
- `betterrtp.limit.0` allows unlimited uses but **does not bypass the ordinary cooldown**.

For example, with LuckPerms and `Limit.PerWorld: true`, give the default
group five uses while in the overworld, and unlimited uses while in the End:

```text
/lp group default permission set betterrtp.limit.5 true world=world
/lp group default permission set betterrtp.limit.0 true world=world_the_end
```

Replace the group and world names with those on your server. See
[LuckPerms contexts](https://luckperms.net/wiki/Context) for how contextual
permissions work. Contextual grants are evaluated in the player's active
context (usually their current world), not the requested destination.

If players can RTP directly into another world, you can explicitly target
the destination with `betterrtp.limit.<world>.<amount>`. For example:

```text
/lp group default permission set betterrtp.limit.world.5 true
/lp group default permission set betterrtp.limit.world_the_end.0 true
```

The highest granted amount wins within a scope; zero (unlimited) is most
permissive. A granted destination-specific numeric permission takes precedence
over generic numeric permissions, followed by the configured default amount.
The duration and global/per-world accounting scope are never changed by these
permissions. Negative, wildcard and malformed numeric nodes are not used as
amounts.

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
