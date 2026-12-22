# BetterRTP Raids

A free, standalone extension for BetterRTP. It requires BetterRTP **3.7.6** (or a compatible newer version), not BetterRTP Addons. Install both JARs in the server's plugins directory. The root Maven build produces `dist/BetterRTPRaids-1.0.0.jar`.

## Near

`/rtp near` selects another eligible online player in your current world at random and requests a random location in a circle around their position. Unless optional inventory viewing is enabled, it does not reveal their name; it never reveals exact target coordinates, and the target's position is snapped at selection time (not tracked during delay/search).

```yaml
Language-File: en.yml

Near:
  Enabled: true
  MinRadius: 100
  MaxRadius: 500
  InventoryView:
    Enabled: false
    Duration: 60
```

Distances are horizontal blocks; require `1 <= MinRadius < MaxRadius <= 30000000`. Invalid bounds disable the command with a warning. Other worlds, spectators, Bukkit-hidden players, players with true `vanished` metadata and exempt players are excluded. Vanish plugins that do not expose Bukkit visibility or metadata can grant the exempt permission. With no eligible players the request stops without starting RTP. Players cannot supply a target or custom radius in the teleport command; help and root tab completion follow BetterRTP's existing permission checks. The command is registered only while enabled.

| Permission | Default | Purpose |
| --- | --- | --- |
| `betterrtp.raids.near` | op | Use `/rtp near` (also requires normal BetterRTP use and destination-world permissions). |
| `betterrtp.raids.near.exempt` | false | Never be selected by Near, including inventory access. |
| `betterrtp.raids.near.view` | op | Open the player menu or an authorized inventory token after Near (also requires normal Near permission). |

The selection uses temporary circular bounds via Core's existing request API. It keeps the request in the target's actual world rather than remapping coordinates into a configured override world. Normal world/permission-group configuration, cooldown, limits, economy, hunger, delay, effects, biome filters, border, unsafe-block and enabled protection checks still apply. No special permission bypasses or persistent config edits are used. This may find an unclaimed location near a protected player; it does not bypass protection to enter a claim. If Core cannot find a safe location in the chosen bounds it returns the normal failure message. Near does not retry with a different target after Core starts a request.

Customize `plugins/BetterRTPRaids/lang/en.yml` or set `Language-File` to a custom YAML file in its lang directory. `/rtp reload` reloads these settings and messages. The Core prefix and its normal RTP messages are reused.

Folia uses the Core scheduler: target checks and coordinates are read on the target's owning region, requester visibility and RTP dispatch on the requester's owning region. Outstanding target searches are cancelled on reload, disable or requester disconnect.

## Optional inventory viewing

Enable `Near.InventoryView.Enabled` and give players `betterrtp.raids.near.view`. Ordinary Near still works without this permission or with the option disabled. `Duration` is 1–3600 seconds, default 60, measured from the confirmed successful Near teleport. No permissions are granted to EssentialsX or any other inventory command.

After a successful Near RTP, the addon checks online players within `Near.MaxRadius` horizontal blocks of the actual landing location (including other eligible nearby players, not just the originally selected player). Self, other worlds, spectators, hidden/vanished and exempt players are excluded. After discovery completes, a four-row chest menu opens automatically. The first three rows show up to 27 eligible players, sorted by name, as named player heads (a named fallback icon if a skin cannot be resolved). The last row has previous/next arrows and a page indicator. Click a player to view their inventory. No tokens or commands are broadcast in chat; each target still gets a private requester-bound token. An empty menu indicates that no eligible targets were found.

```
/rtp near view
/rtp near view <token>
```

The first command reopens the player menu; the second opens a particular authorized inventory directly. Tab completion suggests only the requester's active tokens. Each token belongs to one target and one successful Near session; other players cannot use it, even if they see it in chat or logs. Later ordinary or failed RTPs do not grant access. A successful new Near replaces the old session. Access expires, and any open snapshot is closed on timeout, requester disconnect, reload or addon disable. Target disconnect invalidates that target's token; an already-open copy contains only the earlier snapshot. On each open, recheck viewer permissions/world, target online/world/exemption/vanish and Bukkit visibility; the recorded target need not remain within range. Moving worlds prevents reopening a token from the old world.

The inventory is a fresh **read-only snapshot** on each open, not the live PlayerInventory. The five-row chest shows helmet, chestplate, leggings, boots and offhand in the first row, the 27 main storage slots in the next three rows, and the nine hotbar slots in the last row. A back arrow at the end of the first row returns to the originating player page. Pre-offhand versions leave that slot blank. Menu titles, button names, player labels and hints are configurable in the language file. Locked clicks and drags include the player's own inventory, hotbar swaps, shift clicks and creative cloning. No live item references, no persistent permissions, no EssentialsX or other dependency. On Folia the snapshot is taken on the target owner, then displayed on the viewer owner. The safety listener remains registered through Core until delayed inventory closes finish on addon shutdown. Like Folia itself, hot-unloading Core is not supported.

## Future: Base

`/rtp base` is intentionally not registered in this version. It should use **Core's** `Settings.Respect.*` provider settings, not a second list of on/off switches. Core already exposes `REGIONPLUGINS` and each provider's `isRespecting()`/availability state through `getPlugin()`, but `RegionPluginCheck.check(Location)` only answers whether a location is permitted; it cannot enumerate territory, identify owners, or compute claim boundaries.

A later API change could expose a read-only optional claim-provider capability returning world, identity/owner/member and bounds (or safe candidate generation for irregular/3D claims) for configured, installed, enabled providers. Start with supported providers such as WorldGuard and Towny; ExcellentClaims would first need a Core hook. Enumeration must be bounded, follow each provider's thread-safety contract, and reject unverified data. Outside-claim Base can then reuse standard RTP validation; deliberately entering claims would need a separate, explicit per-request policy limited to the selected claim and provider, never global protection disabling. Unsupported or disabled providers are skipped; all other enabled protections still apply. Named teleport targets, claim-based raid sessions and Base remain outside the first release.
