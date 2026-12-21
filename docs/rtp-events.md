# BetterRTP teleport events and Addons action bars

All events live in `me.SuperRonanCraft.BetterRTP.references.customEvents`. Result events are observational: changing the outcome is only possible on the existing cancellable pre-events. Core still enforces the same RTP eligibility, bypasses, costs, safety and cooldown/limit recording rules. No party-specific events were added.

Enable `ActionBar.Enabled` in Addons' `config.yml`. Titles/chat during delay are separately controlled by `Countdown.Enabled`. See [Addons setup](../BetterRTPAddons/README.md#teleport-countdown-and-action-bars).

## Lifecycle and result events

| Event | ActionBar key | When it fires |
| --- | --- | --- |
| `RTP_RejectedEvent` (new) | `Rejected` / Reasons override | A Core request is refused before an operation starts, including actual teleport command validation errors. |
| `RTP_SettingUpEvent` | `SettingUp` | After eligibility checks; cancellable. A veto emits `RTP_CancelledEvent` with `SETUP_VETO`. |
| `RTP_TeleportPreEvent` | `PreTeleport` | Before an instant or delayed RTP; cancellable. A veto emits `RTP_CancelledEvent` with `PRE_TELEPORT_VETO`. |
| `RTP_DelayTickEvent` | `Delay` | Accepted warmup, every 20 ticks, configured seconds through one; zero ends the warmup, not a success. |
| `RTP_FindLocationEvent` | `Searching` | Before each search attempt. `getAttempts()` is the number of previous attempts. Cancelling rejects only that candidate. |
| `RTP_TeleportEvent` | `Loading` | Safe candidate selected; mutable location, not confirmed success. |
| `RTP_TeleportPostEvent` | `Teleport` | Successful teleport effects (also explicitly simulated by `/rtp test`). |
| `RTP_CancelledEvent` | `Cancelled` / Reasons override | Delay movement/damage, setup/pre veto, or a quitting player whose active operation is cancelled. |
| `RTP_FailedEvent` | `Failed` / Reasons override | Terminal failure of a started operation: bounds/search, costs, chunks, teleport, unexpected errors. |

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

## Action-bar reason overrides

```yaml
ActionBar:
  Enabled: true
  Delay: '&eTeleporting in %time%s'
  Rejected: '&cTeleport request rejected!'
  Cancelled: '&cTeleport cancelled!'
  Failed: '&cTeleport failed!'
  Reasons:
    COOLDOWN: '&cWait %time%s before teleporting again!'
    LIMIT: '&cRTP limit reached! Try again in %time%s.'
    MOVED: '&cTeleport cancelled because you moved!'
    DAMAGED: '&cTeleport cancelled because you took damage!'
    PRE_TELEPORT_VETO: '&cTeleport cancelled: %detail%'
    CHUNK_LOAD_FAILED: '&cCould not load destination!'
    NO_SAFE_LOCATION: '&cNo safe location found after %attempts% attempts!'
```

Use the exact enum names under `Reasons`. Missing keys fall back to the generic result message; an explicitly empty string disables that reason's message. Shared reason names (such as `PRICE_HUNGER` or `ECONOMY_UNAVAILABLE`) customize both initial rejection and final charge failure. `%reason%` is the enum code; `%detail%` is optional cancellation/validation detail; `%time%` is remaining whole seconds for cooldown or limit rejection. Data-not-ready and lifetime-locked messages should not use a countdown. `%attempts%` is available on failure.

All messages support colors, `%player%` and available PlaceholderAPI placeholders. Setup/pre/delay/cancel use the player's current coordinates, loading uses the candidate and teleport uses the destination. Search/failure use destination `%world%` without safe coordinates. Rejection uses the destination world if known, otherwise the player's current world. Action bars replace one another, so fast transitions may appear only as the latest frame. A persistent external cooldown HUD can use `%betterrtp_cooldown%` and `%betterrtp_limitwait%` separately from rejection events.

Actions use the player's owning thread, including Folia, and skip unsupported action-bar APIs. The updated Addons observer requires matching Core event APIs; it does not require ProtocolLib.
