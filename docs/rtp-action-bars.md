# BetterRTP message display

BetterRTP Core can show its existing translated teleport messages in chat, in the action bar, or both. No Addons or ProtocolLib is required. Edit the `MessageDisplay` section of `plugins/BetterRTP/effects.yml`, then reload BetterRTP.

```yaml
MessageDisplay:
  Enabled: true
  Success:
    Chat: true
    ActionBar: true
  Error:
    Chat: true
    ActionBar: true
  Cooldown:
    Chat: true
    ActionBar: true
  Status:
    Chat: true
    ActionBar: true
  Delay:
    Chat: true
    ActionBar:
      Enabled: true
      Times:
        - 5: '&eTeleporting in %time%s'
        - 4: '&eTeleporting in %time%s'
        - 3: '&eTeleporting in %time%s'
        - 2: '&eTeleporting in %time%s'
        - 1: '&eTeleporting in %time%s'
```

## Display options

For Delay, the action-bar switch is `Delay.ActionBar.Enabled`; only its `Times` list provides action-bar messages. The table describes the other categories' translated messages, with the same channel/fallback rules for Delay.

| Chat | ActionBar | Behavior |
| --- | --- | --- |
| `true` | `false` | Original chat message only. |
| `false` | `true` | Same language message above the hotbar instead of in chat. |
| `true` | `true` | Same message in both places. |
| `false` | `false` | No message in either channel. |

Set `Enabled: false` to make all categories chat-only and stop countdown warnings. Existing title chat suppression remains respected.

Console and other non-player recipients use chat/output unless the category is explicitly suppressed. Older or incompatible server APIs automatically fall back to chat for enabled action-bar messages, including if an optional action-bar API fails at runtime. A category with both switches false stays silent even on unsupported versions. Existing title `SendMessage: false` options still suppress chat for their corresponding messages; action bars are independent of titles. The existing status-message option still controls loading messages.

## Message categories

All ordinary text comes from the selected language file (`lang/*.yml`) with its existing placeholders, colors and translations. The chat prefix is only included in chat.

| Category | Existing language keys / behavior |
| --- | --- |
| Success | `Messages.Success.Paid`, `Messages.Success.Bypass`, `Messages.Other.Success` — actual teleport success (or `/rtp test`), including coordinates, price and other-player feedback. |
| Error | `Messages.Failed.*`, `Messages.Other.NotSafe`, `Messages.Other.Biome`, `Messages.Moved`, `Messages.Already`, `Messages.Locked` and existing request rejection/teleport-command errors such as disabled world, missing permission, invalid player options, unavailable player or world. |
| Cooldown | `Messages.Cooldown`, `Messages.Limit` — the actual formatted remaining wait from Core. Lifetime locks use Error. |
| Status | `Messages.Success.Teleport`, `Messages.Success.Loading` — progress, not a successful teleport. Chat and action bar by default. |
| Delay | `Messages.Delay` — the original once-per-request warmup message, with optional action-bar checkpoints below. |

Help, usage instructions, reloads, admin feedback and unrelated Addons messages are not moved into the action bar. Events or unexpected failures that previously did not send a translated message remain silent or log-only; a plugin that vetoes an RTP may provide its own explanation. Existing message recipients are preserved, including the separate initiator of a forced RTP. Empty ordinary language messages remain suppressed.

## Delay checkpoints

`Delay.ActionBar.Times` is the only text configured here. It is a list of optional **action-bar-only** messages at specified seconds remaining in the actual accepted delay. If there is no matching checkpoint at the start, no action bar is sent until the next configured checkpoint. The action bar never substitutes the translated `Messages.Delay` text. `Delay.Chat: true` sends that translated message once at the start; set it to `false` for countdown-only feedback. Unsupported action-bar APIs still fall back to chat.

- Set `Delay.ActionBar.Enabled: false` to disable countdown action bars, or `Delay.ActionBar.Times: []` to display no countdown frames. With an empty list, enabled action bars and `Delay.Chat: false`, the delay is silent on supported servers. If both channel switches are false, neither the translated chat message nor countdown frames are sent.
- Checkpoints above the requested delay are skipped; lower checkpoints are scheduled at the corresponding remaining time. Positive integer keys only; duplicate keys use the last value, and a blank entry removes that checkpoint.
- Custom checkpoints support `%time%` (seconds remaining), `%player%`, colors and available PlaceholderAPI placeholders.
- Instant/bypassed RTP does not start a countdown. No additional time is added to Core's actual delay. The scheduler cancels pending warnings with the operation, and clears the last displayed delay line before searching or on movement/damage cancellation.

For action-bar-only success, delay, and cooldown with errors retained in chat, for example:

```yaml
MessageDisplay:
  Enabled: true
  Success:
    Chat: false
    ActionBar: true
  Error:
    Chat: true
    ActionBar: false
  Cooldown:
    Chat: false
    ActionBar: true
  Status:
    Chat: true
    ActionBar: false
  Delay:
    Chat: false
    ActionBar:
      Enabled: true
      Times:
        - 30: '&eTeleporting in 30 seconds.'
        - 10: '&e10 seconds remaining!'
        - 3: '&e3...'
        - 2: '&e2...'
        - 1: '&e1...'
```

Player-facing messages run on the owning entity thread on Folia or the main thread on Spigot/Paper. Action bars use runtime detection (native Paper first, then Spigot's Bungee chat interface) with chat fallback. No public events or event contracts were changed. See [the existing event reference](rtp-events.md).

The online editor currently covers `config.yml`, not `effects.yml`; configure these settings directly in `effects.yml`.
