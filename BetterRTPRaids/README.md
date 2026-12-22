# BetterRTP Raids

A free, standalone extension for BetterRTP. It requires BetterRTP **3.7.6** (or a compatible newer version), not BetterRTP Addons. Install both JARs in the server's plugins directory. The root Maven build produces `dist/BetterRTPRaids-1.0.0.jar`.

## Near

`/rtp near` selects another eligible online player in your current world at random and requests a random location in a circle around their position. It does not reveal their name or exact coordinates, and the target's position is snapped at selection time (not tracked during delay/search).

```yaml
Language-File: en.yml

Near:
  Enabled: true
  MinRadius: 100
  MaxRadius: 500
```

Distances are horizontal blocks; require `1 <= MinRadius < MaxRadius <= 30000000`. Invalid bounds disable the command with a warning. Other worlds, spectators, Bukkit-hidden players, players with true `vanished` metadata and exempt players are excluded. Vanish plugins that do not expose Bukkit visibility or metadata can grant the exempt permission. With no eligible players the request stops without starting RTP. Players cannot supply a target or custom radius in the command; help and root tab completion follow BetterRTP's existing permission checks. The command is registered only while enabled.

| Permission | Default | Purpose |
| --- | --- | --- |
| `betterrtp.raids.near` | op | Use `/rtp near` (also requires normal BetterRTP use and destination-world permissions). |
| `betterrtp.raids.near.exempt` | false | Never be selected by Near. |

The selection uses temporary circular bounds via Core's existing request API. It keeps the request in the target's actual world rather than remapping coordinates into a configured override world. Normal world/permission-group configuration, cooldown, limits, economy, hunger, delay, effects, biome filters, border, unsafe-block and enabled protection checks still apply. No special permission bypasses or persistent config edits are used. This may find an unclaimed location near a protected player; it does not bypass protection to enter a claim. If Core cannot find a safe location in the chosen bounds it returns the normal failure message. Near does not retry with a different target after Core starts a request.

Customize `plugins/BetterRTPRaids/lang/en.yml` or set `Language-File` to a custom YAML file in its lang directory. `/rtp reload` reloads these settings and messages. The Core prefix and its normal RTP messages are reused.

Folia uses the Core scheduler: target checks and coordinates are read on the target's owning region, requester visibility and RTP dispatch on the requester's owning region. Outstanding target searches are cancelled on reload, disable or requester disconnect.

## Future: Base

`/rtp base` is intentionally not registered in this version. It should use **Core's** `Settings.Respect.*` provider settings, not a second list of on/off switches. Core already exposes `REGIONPLUGINS` and each provider's `isRespecting()`/availability state through `getPlugin()`, but `RegionPluginCheck.check(Location)` only answers whether a location is permitted; it cannot enumerate territory, identify owners, or compute claim boundaries.

A later API change could expose a read-only optional claim-provider capability returning world, identity/owner/member and bounds (or safe candidate generation for irregular/3D claims) for configured, installed, enabled providers. Start with supported providers such as WorldGuard and Towny; ExcellentClaims would first need a Core hook. Enumeration must be bounded, follow each provider's thread-safety contract, and reject unverified data. Outside-claim Base can then reuse standard RTP validation; deliberately entering claims would need a separate, explicit per-request policy limited to the selected claim and provider, never global protection disabling. Unsupported or disabled providers are skipped; all other enabled protections still apply. Inventory viewing, raid sessions, named targets and Base are outside the first release.
