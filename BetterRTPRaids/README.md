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

## Base

`/rtp base` selects another player's eligible claim in your current world, then teleports to a random safe location **outside** that claim. Claim owners do not need to be online; this feature does not grant inventory viewing.

```yaml
Base:
  Enabled: true
  SearchRadius: 5000
  MinDistance: 10
  MaxDistance: 50
  Blacklist: []
```

| Setting | Description |
| --- | --- |
| `SearchRadius` | Horizontal search radius, centered on the player's position when the command starts. Both the selected claim footprint and the final landing region must be within this search radius (a claim may intersect it rather than be entirely inside). |
| `MinDistance` / `MaxDistance` | Horizontal distance from the selected claim's boundary, outside the claim. Require `MinDistance >= 0` and `MaxDistance >= MinDistance + 5` to allow a small landing region; distances cannot exceed 30,000,000. |
| `Blacklist` | Case-insensitive `provider:claim` identifiers (see provider table below). Applies across worlds. |

```yaml
Base:
  Enabled: true
  SearchRadius: 3000
  MinDistance: 20
  MaxDistance: 75
  Blacklist:
    - 'WorldGuard:spawn'
    - 'Towny:ExampleTown'
```

Use `betterrtp.raids.base` (default: op) in addition to normal BetterRTP use and destination-world permissions. The command joins Core help, tab completion and reload independently of Near. If no eligible supported provider/claim or landing area is found, no RTP starts.

### Claim providers

There is no separate enable/disable list for Base: a provider is eligible only when its plugin is installed, enabled, and respected by Core's corresponding `Settings.Respect.<provider>` setting. The following providers expose a usable territory-list API:

| Core setting | Territory | Blacklist identifier after `provider:` |
| --- | --- | --- |
| `WorldGuard` | Player-owned cuboids and polygons | Region ID |
| `Towny` | Town (union of town blocks) | Town name |
| `Dominion` | Top-level dominion cuboid | Name or numeric ID |
| `GriefPrevention` | Player claim rectangle | Numeric claim ID |
| `GriefDefender` | Top-level player claim rectangle | Claim UUID |
| `HuskClaims` | Parent claim rectangle | Owner UUID (excludes that owner's claims) |
| `HuskTowns` | Town (union of chunks) | Town name or numeric ID |
| `Lands` | Normal land (union of chunks) | Land name or numeric ID |
| `Pueblos` | Main claim rectangle (legacy Core hook) | Claim name or numeric ID |
| `RedProtect` | Owned region rectangle | Region name |
| `Residence` | Residence (union of cuboids) | Residence name |
| `UltimateClaims` | Claim (union of chunks) | Claim name |
| `XClaim` | Claim (union of chunks) | Claim name or unique token |
| `KingdomsX` | Kingdom (union of chunks) | Kingdom name or UUID |
| `FactionsUUID` / `SaberFactions` | Faction (union of chunks) | Faction tag or ID under either provider name |

Examples: `GriefPrevention:42`, `Lands:MyLand`, `SaberFactions:ExampleFaction`. The two Factions variants share the same plugin name; if both Core settings are enabled, the shared API is read only once.

Claim selection excludes the requester’s own territories and explicitly trusted/member territories when the provider exposes that information. Admin, wilderness, ruined and ownerless claims are excluded where identifiable through the API; peaceful factions are also excluded. WorldGuard group-based domains, GriefPrevention group/public trusts, GriefDefender group trusts and HuskClaims group/tag trusts are skipped conservatively. A plugin may not distinguish an ordinary player-owned region created by an administrator from any other player claim: use the blacklist for such protected targets. No owner online check is made.

The optional discovery adapters use public API methods on the installed plugin. API differences or failures are logged and the incompatible provider is skipped, rather than guessing a footprint. The adapter API versions were checked against Core's existing dependency versions where source or binaries are available; runtime compatibility still depends on the installed provider version. A claim-provider adapter does not imply that its upstream plugin supports Folia.

**Protection only (not Base targets):** hClaims and CrashClaim do not expose a suitable public, complete territory list in the APIs available to us; MinePlots has plot lookups but the available API documentation does not establish exact block-boundary semantics for the version Core targets; FactionsBridge delegates to varied backends, some of which can load Bukkit chunks while enumerating claims. These remain enabled Core protection checks but are not raid discovery providers. ExcellentClaims has no Core protection hook.

### Destination guarantees

Provider data is snapshotted on the global scheduler, then read-only geometry is evaluated off-thread. KingdomsX's documented data API is enumerated off-thread to avoid blocking the global scheduler on uncached kingdom records. Randomly select an eligible territory rather than weighting the lottery by claim area. Choose a small circular landing patch near its boundary whose **entire** horizontal footprint lies outside that territory, respects the minimum/maximum distance and is within the original player-centered search radius. WorldGuard polygon distances use horizontal block-center geometry with a conservative safety margin; Towny uses the union of its claimed town-block footprints; other chunk-based providers use the union of their claimed chunks, and Residence uses the union of its cuboids. The bounded search can fail rather than expanding the configured radius.

The existing one-off RTP options API passes only that patch to Core, even for retries or Core event-based in-bounds location changes. No global config change, claim bypass, named-location routing, or custom teleport engine is needed. Core handles actual world border clipping, terrain, biomes, Y range, **all enabled protection plugins**, ordinary economy, delay, cooldown and limits. Claim ownership and geometry are discovery-time snapshots; Core still checks the live destination for protections. If Core cannot find a safe block within the selected patch, the ordinary RTP failure is returned rather than silently teleporting elsewhere.

No inside-claim mode is provided.
