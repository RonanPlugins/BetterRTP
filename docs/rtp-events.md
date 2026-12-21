# BetterRTP event API

The events below live in `me.SuperRonanCraft.BetterRTP.references.customEvents`. This reference documents the existing Core event API; no new events, getters, reasons or dispatch paths are introduced.

## Event reference

| Event | Data and behavior | Addons action bar |
| --- | --- | --- |
| `RTP_CommandEvent` | `getSendi()`, `getCmd()`; cancellable before command execution. Includes non-teleport commands; does not report RTP eligibility or outcome. | None |
| `RTP_CommandEvent_After` | Inherits sender/command; emitted after subcommand execution, not async RTP completion. | None |
| `RTP_SettingUpEvent` | `getPlayer()`; cancellable after normal eligibility checks. | Error on veto |
| `RTP_TeleportPreEvent` | `getP()`; cancellable before either an instant teleport or delayed warmup. No indication of delay/bypass or reason. | Error on veto |
| `RTP_FindLocationEvent` | `getPlayer()`, `getWorld()`, `getLocation()`, `setLocation(Location)`; optional external candidate still receives safety checks. Cancelling rejects one candidate and retries rather than cancelling the RTP. No public attempt-count getter. | None |
| `RTP_TeleportEvent` | `getPlayer()`, `getLocation()`, `changeLocation(Location)`, `getWorldType()`; selected candidate before actual teleport, not confirmed success. | None |
| `RTP_TeleportPostEvent` | `getPlayer()`, `getLocation()`, `getOldLocation()`, `getType()`, `getWorldPlayer()`; successful teleport effects, including explicitly simulated `/rtp test` effects. | Success |
| `RTP_CancelledEvent` | `getPlayer()`; emitted when movement/damage cancels an active delay. Does not expose a specific cancellation reason. | Error |
| `RTP_FailedEvent` | `getP()`, `getWorld()`, `getAttempts()`; unsuccessful search (max attempts or invalid bounds). Does not represent every RTP failure. | Error |

Cancellable events expose Bukkit's `isCancelled()` and `setCancelled(boolean)`. They do not accept a custom explanation. Cancelling the setup or pre-teleport event vetoes the request; this does not itself emit the delayed `RTP_CancelledEvent`. Addons observes vetoes at MONITOR priority and does not change events.

## Scenarios not exposed by the public events

| Scenario | Why it is not reliably observable |
| --- | --- |
| Ordinary cooldown, rolling limit, lifetime lock, quota data not loaded | Checked by Core before setup. No dedicated rejection, cooldown start/tick/expiry or limit event. |
| RTP already in progress, disabled world or missing world permission | Eligibility checks return before setup. |
| Insufficient funds/hunger or economy provider failure | Initial checks happen before setup; later charge failure has no dedicated failure event. |
| Invalid world/player/location/options or command permissions | Command validation can return before a teleport request exists. Command events are not outcomes and do not cover every API/portal RTP. |
| Unsafe terrain, protected candidate, biome mismatch | Search events announce an attempt, not a detailed candidate rejection reason. |
| Exceptional chunk load, rejected or exceptional async teleport | Core cleanup or failure effects may run without `RTP_FailedEvent`, which is emitted for failed searches. |
| Disconnect, reload or abandoned operation | Cleanup stops active work without a generic terminal event or guaranteed online recipient. |
| Accepted delay and remaining seconds | Pre-teleport fires for instant and delayed requests alike and does not expose actual delay flags, bypasses or ticks. |

Core still exposes eligibility-related helpers and PlaceholderAPI values. A separate HUD can display `%betterrtp_cooldown%` or `%betterrtp_limitwait%`; they are not evidence that a specific RTP request was refused. No additional events or event-based rechecks are proposed here.

## Addons example

```yaml
ActionBar:
  Enabled: true
  Error: '&cUnable to teleport!'
  Success: '&aTeleported!'
```

Each non-empty message is sent only for the corresponding actual event. Unsupported action-bar APIs are skipped and player-facing display calls run on the player's owning thread (Folia or the main server thread). Normal Core messages and teleport rules are preserved.

## Plugin example

```java
@EventHandler
public void onPreTeleport(RTP_TeleportPreEvent event) {
    if (shouldPreventTeleport(event.getP()))
        event.setCancelled(true);
}

@EventHandler
public void onSuccess(RTP_TeleportPostEvent event) {
    Location destination = event.getLocation();
    // React to successful RTP effects.
}
```
