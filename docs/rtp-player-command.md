# RTP player command

The existing `/rtp player` command lets an authorized sender (including the server console) randomly teleport another player. The named options below require a build containing the command-options feature; they are not available in BetterRTP 3.7.4.

## Syntax

```text
/rtp player <player> [world] [options...] [flags...]
```

- Without a world, the player's current world is used.
- Specify a world before adding any options or flags. Use underscores for spaces in world names if necessary.
- Options use `key=value` with no spaces around the equals sign or within coordinates, and can be mixed with flags in any order after the world.
- Option names, shapes and flags are case-insensitive. Player/world names refer to actual players and loaded worlds.
- Invalid or duplicate options, unrecognized arguments and conflicting radii are rejected. Tab completion lists online players, enabled worlds, flags and (with the override permission) named options and example values.

## Permissions

| Permission | Purpose |
| --- | --- |
| `betterrtp.use` | Access to the RTP command. |
| `betterrtp.player` | Teleport another player using the normal player command and flags. |
| `betterrtp.player.override` | Additionally specify a one-request horizontal region. Granted to operators by default and included in `betterrtp.*`. |

Grant the override permission only to trusted staff: unlike normal RTP, it allows changing configured horizontal limits and explicitly selecting a destination world without following automatic location selection or world routing overrides. The requested world must still be enabled. The regular player command's permission and forced-player behavior remain unchanged.

## Named options

| Option | Example | Behavior |
| --- | --- | --- |
| `rad` (or `radius`) | `rad=500` | Maximum radius (1–30,000,000 blocks). When supplied, the minimum defaults to 0 and shape defaults to circle unless also specified. |
| `minrad` (or `minradius`) | `minrad=100` | Minimum radius (0 or greater, strictly less than the effective maximum). |
| `center` | `center=500,-50` | Absolute integer X,Z center in the requested world, not an offset from the player. |
| `shape` | `shape=square` | `circle` or `square`. A circle uses radial distance; square uses the maximum absolute X/Z offset, so its corners are farther away diagonally. |

With no `rad` option, the effective existing square/circle shape and radii are inherited unless explicitly replaced. A configured rectangle has no active radius, so temporary circular/square overrides of it require `rad`; the center defaults to the midpoint of the configured rectangle (rounded down to a block coordinate). Supply `center` if the rectangle is invalid or you want another center. For normal circular/square regions, the default center is the configured effective center, including the world-border center when `UseWorldBorder: true`.

Named options affect only this teleport; they do not edit YAML, change future RTP requests, or create a new background queue target. Existing matching queued locations can be reused, but still undergo normal validation. A snapshot of Minecraft's world border always clips the temporary region, even when `UseWorldBorder: false`; an explicit center is never recentered by the border.

## Existing flags

| Flag | Behavior |
| --- | --- |
| `NODELAY` | Skip the teleport delay. |
| `NOCOOLDOWN` | Do not apply a new cooldown. |
| `IGNORECOOLDOWN` | Ignore an existing ordinary cooldown. |
| `NOLIMIT` | Do not consume a usage quota slot (still checks the quota). |
| `IGNORELIMIT` | Ignore the usage quota check (still consumes a slot on success). |
| `IGNOREMONEY` | Skip the money check and charge. |
| `IGNOREHUNGER` | Skip the hunger check and charge. |

`NOCOOLDOWN` alone does not bypass an existing cooldown. Combine it with `IGNORECOOLDOWN` when both are desired. Usage limits are independent; use `NOLIMIT IGNORELIMIT` to skip both the quota check and its accounting. See [RTP usage limits](rtp-limits.md).

## Configuration precedence and scenarios

Only named geometry options create an override. Without any, existing world routing, automatic named-location selection, permission groups, custom worlds, defaults, cooldowns and pricing behave as before.

### 1. Normal admin teleport using configured settings

```text
/rtp player Alex world
/rtp player Alex world NODELAY
```

The target is teleported according to the existing setup selection and world settings, with only the specified legacy flag changing timing or cost behavior.

### 2. Radius override in a default or custom world

Suppose the effective world configuration contains:

```yaml
Default:
  Shape: square
  CenterX: 200
  CenterZ: -100
  MinRadius: 100
  MaxRadius: 1000
  MinY: 20
  MaxY: 120
```

```text
/rtp player Alex world rad=500
/rtp player Alex world rad=2500 minrad=100 shape=square
/rtp player Alex world center=500,50
```

The first command searches a circle of radius 500 from (200,-100), including the center. The second explicitly expands the allowed horizontal range to a square ring between 100 and 2500 blocks. The third moves the configured square ring to (500,50), retaining the original radii. A custom world or applicable permission group supplies the effective settings instead of Default when present.

### 3. Permission groups, pricing and cooldowns

If Alex has an applicable permission group for the destination world, BetterRTP selects the group as usual when building the temporary request. The requested geometry may replace the group's horizontal region, but its prices, cooldown, biome and Y settings still apply. Custom world or default settings are used when there is no applicable permission group, just as for a normal world setup.

```text
/rtp player Alex world rad=500 center=0,0 NODELAY
/rtp player Alex world rad=500 NOCOOLDOWN IGNORECOOLDOWN IGNOREMONEY
```

The first skips delay only. The second ignores an existing cooldown, applies no new one and does not charge money. Usage limits and other conditions still apply.

### 4. Existing rectangle

For a rectangle with `MinX: -1000`, `MaxX: 3000`, `MinZ: -500`, `MaxZ: 500`:

```text
/rtp player Alex world rad=200
/rtp player Alex world rad=200 center=2500,0 shape=square
```

The first creates a temporary circle centered at (1000,0). The second creates a temporary square at (2500,0). The configured rectangle is unchanged and does not constrain this authorized override; Minecraft's actual world border still applies.

### 5. World overrides and named locations

If the configuration routes `lobby` to `survival` using `Overrides`, or automatically chooses named RTP locations using `UseLocationIfAvailable`:

```text
/rtp player Alex lobby
/rtp player Alex survival rad=500 center=0,0
```

The normal command follows normal routing and location selection. The named-options command explicitly searches the requested world rather than redirecting or substituting a named location, and still rejects a disabled world. For a predefined named region, continue using `/rtp location <name> [player]`.

### 6. Safe locations and the world border

```text
/rtp player Alex world_nether rad=500 minrad=100 center=-250,250
```

The request uses the destination world's normal Nether/overworld type, Y limits, biomes, block blacklist, protection hooks and maximum search attempts. If the region has no safe destinations, BetterRTP reports failure rather than broadening it. The center remains where specified if the real border intersects the region; a region completely outside the border is rejected or yields no valid coordinates.

Normal API hooks still run. An external candidate must be within the temporary region. If the final teleport event replaces the destination with one outside the region or in another world, BetterRTP falls back to the original validated destination. Vertical-only effects such as Addons YOffset are not horizontal overrides.

## Related configuration

- [RTP Shapes and Regions](https://github.com/RonanPlugins/BetterRTP/wiki/RTP-Shapes-and-Regions)
- [World Setup Types](https://github.com/RonanPlugins/BetterRTP/wiki/World-Setup-Types)
- [Locations](https://github.com/RonanPlugins/BetterRTP/wiki/Locations)
- [Permissions](https://github.com/RonanPlugins/BetterRTP/wiki/Permissions)
