# BetterRTP teleport events and Addons action bars

This guide describes the current Core API, including the delay tick event used by the optional Addons countdown. All event classes live in `me.SuperRonanCraft.BetterRTP.references.customEvents`. The Addons action-bar observer does not cancel events, change teleport rules, perform its own availability checks, or invent new events.

Enable `ActionBar.Enabled` in Addons' `config.yml` and configure any of the following messages. An empty string skips that message. For titles/chat while waiting, separately enable `Countdown.Enabled`. See [Addons setup](../BetterRTPAddons/README.md#teleport-countdown-and-action-bars).

## Available teleport events

| Event | ActionBar key | When it fires | Details |
| --- | --- | --- | --- |
| `RTP_SettingUpEvent` | `SettingUp` | Core begins setting up a request after normal availability checks. | Cancellable. A veto uses `Cancelled` instead; not a promise of successful teleportation. |
| `RTP_TeleportPreEvent` | `PreTeleport` | Immediately before either an instant RTP or an accepted warmup. | Cancellable. A veto uses `Cancelled` instead. Does not distinguish instant from delayed requests. |
| `RTP_DelayTickEvent` | `Delay` | Accepted warmup, every 20 ticks from configured seconds to one. | `%time%` is remaining seconds. Terminal zero clears the delay frame; it is not a success event. Bypassing or disabling delay skips these events. |
| `RTP_FindLocationEvent` | `Searching` | Before each random location search attempt. | Cancellable, but vetoing a candidate retries the search rather than cancelling the entire RTP. `%world%` is the requested destination. No public attempt-count getter or guaranteed coordinates at this stage. |
| `RTP_TeleportEvent` | `Loading` | A safe candidate has been selected, before asynchronous teleportation. | The event exposes a mutable candidate location; it is not confirmed success. |
| `RTP_TeleportPostEvent` | `Teleport` | Successful teleport effects and post-teleport event. | Actual destination, including successful party followers, and explicitly simulated effects via `/rtp test`. |
| `RTP_CancelledEvent` | `Cancelled` | Active delay is cancelled by movement or damage according to Core settings. | The event exposes the player but not a separate cancellation reason. Setup/pre-event vetoes also use the generic cancelled message. |
| `RTP_FailedEvent` | `Failed` | Search exhausted the configured attempts, or bounds are invalid. | `%attempts%` and destination `%world%` available. This is not a general request-failure event. |

Messages replace the Minecraft action bar rather than queueing in chat. Setup/pre/search can occur within the same tick and only the latest frame may be visible. Searching refreshes on each actual search attempt, not on a new timer. Blank messages skip that stage; a previously displayed action bar may expire naturally. The last delay frame is cleared when the warmup ends or when movement/damage cancels it with no configured cancellation message.

Addons observes cancellable events at MONITOR priority. Player effects are sent on the player's owning thread using Core scheduling, including requests targeting another player on Folia. The action-bar API is selected by runtime capability and unsupported APIs are skipped.

## Rejections without a corresponding result event

The following scenarios **cannot currently be mapped accurately** to an Addons action-bar message using the public BetterRTP events. Core's existing messages and behavior remain unchanged. No settings are exposed for unsupported cases.

| Scenario | Why no action bar is mapped |
| --- | --- |
| Ordinary cooldown active | Checked in `HelperRTP_Check.canRTP` before `RTP_SettingUpEvent`. |
| Rolling usage limit reached, lifetime limit locked, or cooldown/quota record not ready | Same early availability check, before setup. No separate limit/cooldown-start, tick, expiry, or reset event. |
| Player already RTPing | Same early availability check; no rejected-request event. |
| Destination world disabled or lacking world permission | Same early availability check. Base command permission rejection is even earlier. |
| Insufficient funds/hunger, unavailable Vault provider, or failed withdrawal/charge | Early economy/hunger checks or later payment before teleport; no failure-result event. |
| Invalid world/player/location, invalid arguments or options, command permission/usage | Command validation may return before an RTP operation exists. |
| Unsafe terrain/protected candidate, biome mismatch, chunk retry | Repeated search attempts are observable; individual rejection reasons are not exposed. |
| Async chunk/teleport exception or teleport returns false | Core cleanup/error handling or failure effects can run without `RTP_FailedEvent`, which currently only reports failed searches. |
| Player disconnect, plugin disable/reload or other abandoned operation | Operation cleanup stops delay updates; no generic cancellation event or guaranteed online recipient. |
| Party follower rejected by cooldown/limit | The Addons party admission check reports a reason in chat but does not emit a Core rejection event. |

`RTP_CommandEvent` and `RTP_CommandEvent_After` observe command execution, not the eventual outcome. They also cover settings, help, reload, menus, and administrative commands, and are not emitted for every portal/API/first-join teleport. They therefore aren't used to guess a cooldown, failed RTP, or success. For a persistent cooldown HUD, a separate placeholder-aware UI plugin can use BetterRTP's existing PlaceholderAPI placeholders, such as `%betterrtp_cooldown%` (combined wait) and `%betterrtp_limitwait%` (quota-only wait). That is distinct from an event-based rejection message.

## Placeholders

All messages support `%player%`, colors and available PlaceholderAPI placeholders. Delay supports `%time%`. Setup/pre/delay/cancel messages can use the player's current `%x% / %y% / %z% / %world%`; loading uses the candidate and teleport uses the post-event destination. Search and failure do not have destination coordinates; use `%world%` there, and `%attempts%` only for failure.
