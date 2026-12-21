# BetterRTP teleport events and Addons action bars

All events live in `me.SuperRonanCraft.BetterRTP.references.customEvents`. Result events are observational: changing the outcome is only possible on the existing cancellable pre-events. Core still enforces the same RTP eligibility, bypasses, costs, safety and cooldown/limit recording rules. No party-specific events were added.

Enable `ActionBar.Enabled` in Addons' `config.yml`. Titles/chat during delay are separately controlled by `Countdown.Enabled`. See [Addons setup](../BetterRTPAddons/README.md#teleport-countdown-and-action-bars).

## Lifecycle and result events

| Event | ActionBar key | When it fires |
| --- | --- | --- |
| `RTP_RejectedEvent` (new) | `Cooldown` for timed waits, otherwise `Error` | A Core request is refused before an operation starts, including actual teleport command validation errors. |
| `RTP_SettingUpEvent` | None | After eligibility checks; cancellable. A veto emits `RTP_CancelledEvent` with `SETUP_VETO`. |
| `RTP_TeleportPreEvent` | None | Before an instant or delayed RTP; cancellable. A veto emits `RTP_CancelledEvent` with `PRE_TELEPORT_VETO`. |
| `RTP_DelayTickEvent` | `Delay` | Accepted warmup, every 20 ticks, configured seconds through one; zero ends the warmup, not a success. |
| `RTP_FindLocationEvent` | None | Before each search attempt. `getAttempts()` is the number of previous attempts. Cancelling rejects only that candidate. |
| `RTP_TeleportEvent` | None | Safe candidate selected; mutable location, not confirmed success. |
| `RTP_TeleportPostEvent` | `Success` | Successful teleport effects (also explicitly simulated by `/rtp test`). |
| `RTP_CancelledEvent` | `Error` (except disconnect) | Delay movement/damage, setup/pre veto, or a quitting player whose active operation is cancelled. |
| `RTP_FailedEvent` | `Error` | Terminal failure of a started operation: bounds/search, costs, chunks, teleport, unexpected errors. |

Setup/pre/candidate/command vetoes support `getCancellationReason()`, `setCancellationReason(String)`, and `setCancelled(boolean, String)`. A reason alone is informational, not a veto. Uncancelling clears it. Setup/pre veto detail is forwarded to the terminal cancellation event; teleport-command veto detail to the rejection event. A candidate veto's detail belongs to that attempt only.

Existing constructors and getters remain available. Existing manually constructed cancellation/failure events use `UNKNOWN` unless a typed reason is supplied. Listeners to `RTP_FailedEvent` should now inspect `getReason()` rather than assuming every failure exhausted the search. Core emits at most one terminal cancellation/failure notification for an operation; stale callbacks cannot terminate or report a newer request. Async failures release the operation immediately and notify on the player's owning thread when possible. A retired/offline entity or shutdown can make dispatch unavailable. No extra timers are used.

## Reason codes

### RTP_RejectedEvent

`getReason()` returns the existing, extended `RTP_ERROR_REQUEST_REASON` enum. `getSender()` identifies the initiating command sender; `getPlayer()` identifies the player receiving the rejection (null for console-only validation failures), `getWorld()` is the resolved destination when known. `getWaitMillis()` gives the Core wait in milliseconds; `getWaitSeconds()` rounds up positive waits. A lifetime lock is -1 and other non-wait reasons have no useful countdown. `getDetail()` may contain a validation/veto explanation (never a raw stack trace).

| Reason | Scenario |
| --- | --- |
| COOLDOWN / LIMIT / LIMIT_LOCKED | Ordinary wait, rolling quota, legacy lifetime lock. |
| COOLDOWN_DATA_NOT_READY / LIMIT_DATA_NOT_READY | Required player data has not loaded; not a genuine cooldown countdown. |
| IS_RTPING | Active RTP, including a race to reserve an operation. |
| NO_PERMISSION / WORLD_DISABLED | Destination permission / disabled world. |
| PRICE_ECONOMY / PRICE_HUNGER / ECONOMY_UNAVAILABLE | Insufficient balance, hunger, or missing/failing Vault provider. |
| COMMAND_PERMISSION | Root, teleport subcommand, location-other, or override permission denied. |
| INVALID_ARGUMENTS / INVALID_OPTIONS | Missing required arguments or invalid one-off options. |
| INVALID_WORLD / INVALID_PLAYER / PLAYER_OFFLINE / INVALID_LOCATION | Missing world, missing/unavailable player, offline player, or location unavailable to the requester. |
| COMMAND_CANCELLED | Plugin veto of an actual Core teleport command. |

Command validation errors are delivered to the initiating sender (not the intended target). Generic unknown subcommands, non-teleport commands such as help/reload/editor, and recoverable biome warnings do not represent a failed RTP and are not classified as a rejection. The pure `HelperRTP_Check.canRTP` query remains event-free; the actual Core request path emits the event. Direct low-level API callers that deliberately bypass eligibility checks retain that behavior.

### RTP_CancelledEvent

`getReason()` returns `RTP_CancelledEvent.Reason`: `MOVED`, `DAMAGED`, `SETUP_VETO`, `PRE_TELEPORT_VETO`, `DISCONNECTED` or legacy `UNKNOWN`. `getDetail()` contains an optional plugin-supplied explanation. Disconnect is observable by API listeners, but no action bar is sent to the departing player. Bulk reload/disable cleanup invalidates and disposes operations without emitting per-player events, since player schedulers may be retired or plugin listeners being unloaded.

### RTP_FailedEvent

`getReason()` returns `RTP_FailedEvent.Reason`. The original `getP()`, `getWorld()`, `getAttempts()` remain; `getPlayer()` is an alias. `getCause()` is the optional underlying exception for developer diagnostics, not user-facing text.

| Reason | Scenario |
| --- | --- |
| NO_SAFE_LOCATION | Search reached MaxAttempts (including candidate vetoes, terrain/biome mismatches and protection rejections). |
| INVALID_BOUNDS | Effective destination bounds invalid. |
| PRICE_HUNGER | Hunger insufficient at final charge. |
| PAYMENT_FAILED | Economy withdrawal refused. |
| ECONOMY_UNAVAILABLE | Vault provider missing or throws during charge. |
| CHUNK_LOAD_FAILED | Exceptional chunk-loading future. |
| TELEPORT_REJECTED | Server teleport future completed false. |
| TELEPORT_ERROR | Teleport invocation or future failed exceptionally. |
| INTERNAL_ERROR | Other unexpected error in an active RTP. |
| UNKNOWN | Old constructor or external event without a reason. |

Candidate retries are not terminal failures. The safety search currently returns no safe location for either terrain or biome mismatch, and protection hooks return booleans; a per-block/per-plugin rejection reason would need changes to those APIs and is intentionally not invented here. An exception in effects **after a successful physical teleport** is logged, not reported as a failed teleport.

## Plugin example

```java
@EventHandler
public void onPre(RTP_TeleportPreEvent event) {
    if (shouldPreventTeleport(event.getP())) {
        event.setCancelled(true, "Teleport blocked by an active match");
    }
}

@EventHandler
public void onReject(RTP_RejectedEvent event) {
    if (event.getReason() == RTP_ERROR_REQUEST_REASON.COOLDOWN) {
        long seconds = event.getWaitSeconds();
        // Use seconds in your own UI; do not rerun RTP eligibility checks.
    }
}
```

## Action-bar configuration

The Addons display uses only four configurable messages, independent of the Core reason API.

```yaml
ActionBar:
  Enabled: true
  Error: '&cUnable to teleport!'
  Cooldown: '&cWait %time%s before teleporting again!'
  Delay: '&eTeleporting in %time%s'
  Success: '&aTeleported!'
```

| Message | When shown |
| --- | --- |
| Error | All non-cooldown rejections, cancellations and terminal failures. The existing detailed Core chat messages are unchanged. |
| Cooldown | An ordinary cooldown or rolling usage quota denies a request. A lifetime lock or unavailable player data uses Error instead. |
| Delay | Every second of a real accepted warmup until it ends; clearing the final frame does not imply success. |
| Success | Successful teleport (or the explicitly simulated post-event from /rtp test). |

Leave any message empty to disable it. There are no separate action bars for setup, pre-teleport, searching, candidate retries or loading. `%time%` is the remaining whole seconds for Delay and Cooldown. All messages support colors, `%player%` and available PlaceholderAPI placeholders. The generic Error can optionally include `%reason%` (enum code) or `%detail%` (plugin veto/validation explanation; blank if absent). `%attempts%` is available on terminal failures. Delay/cancellation use current coordinates, Success uses the actual destination, and rejection/failure exposes the destination world when known. A persistent external HUD can still use `%betterrtp_cooldown%` and `%betterrtp_limitwait%` separately from rejection events.

Actions use the player's owning thread, including Folia, and skip unsupported action-bar APIs. The Addons observer requires the matching Core event APIs but does not require ProtocolLib.
