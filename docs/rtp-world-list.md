# World blacklist and whitelist

BetterRTP uses one world list in `config.yml`. The `WorldFilter.Whitelist` boolean controls whether `WorldFilter.Worlds` contains disabled or enabled destination worlds. Existing `DisabledWorlds` lists are temporarily migrated automatically when the plugin loads; see [configuration migrations](config-migrations.md).

## Blacklist (default)

```yaml
WorldFilter:
  Whitelist: false
  Worlds:
    - prison
    - creative
```

Every world except `prison` and `creative` can be an RTP destination (subject to other permissions, settings and safety checks).

## Whitelist

```yaml
WorldFilter:
  Whitelist: true
  Worlds:
    - world
    - world_nether
```

Only `world` and `world_nether` can be RTP destinations. Newly loaded worlds are not automatically enabled.
Use the exact Bukkit world names, including capitalization. An empty blacklist permits every world; an empty whitelist permits none.

Run `/rtp reload` after editing. The setting is also recognized by the online editor schema (version 8).

## Overrides and other settings

The policy checks the **actual destination** after normal world overrides, not the player's source world. For example:

```yaml
WorldFilter:
  Whitelist: true
  Worlds:
    - survival
Overrides:
  - lobby: survival
```

A player in `lobby` can use normal RTP to `survival`. An override to a world outside the whitelist is rejected. The explicit one-off region options on `/rtp player <player> <world>` use the named world directly and cannot bypass this policy. Forced teleports and permission groups cannot bypass it either.

The world suggestions in `/rtp world`, `/rtp player` and `/rtp player_sudo` show directly allowed loaded worlds; a manually entered source alias may still use its permitted override. The world info command shows the effective destination's disabled status, and the combined availability placeholder reports an excluded destination as unavailable.

BetterRTP does not generate queued locations (default, custom or named-location targets) or initialize/read per-world cooldown tables for excluded worlds. Hot-loading an excluded world does not trigger a database refresh. Configured custom worlds and locations remain available for editing; existing database tables and stored locations are not deleted, so they remain usable if the world is enabled again.

The public `RTP.isWorldDisabled(String worldName)` helper is authoritative for both modes, including unloaded worlds. The existing `getDisabledWorlds()` API still returns disabled names; in whitelist mode it returns a snapshot of excluded loaded worlds.
