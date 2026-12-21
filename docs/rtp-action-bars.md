# BetterRTP action bars

Action-bar effects are part of BetterRTP Core and enabled by default; BetterRTP Addons is not required. Edit the `ActionBar` section of `plugins/BetterRTP/effects.yml`, then reload BetterRTP.

```yaml
ActionBar:
  Enabled: true
  Success: '&aTeleported!'
  Error: '&cUnable to teleport!'
  Cooldown: '&cWait %time%s before teleporting again!'
  Delay:
    - 5: '&eTeleporting in %time%s'
    - 4: '&eTeleporting in %time%s'
    - 3: '&eTeleporting in %time%s'
    - 2: '&eTeleporting in %time%s'
    - 1: '&eTeleporting in %time%s'
```

- **Success:** completed teleports (and explicitly simulated success effects via `/rtp test`).
- **Error:** failed RTP requests, permissions/world/cost/hunger checks, known RTP command validation failures, setup/pre-teleport vetoes, movement/damage cancellation, failed searches, charge failures and unexpected chunk or teleport errors. Existing detailed chat/title messages are unchanged. Lifetime locks and unloaded cooldown/limit records use Error instead of a countdown.
- **Cooldown:** a normal cooldown or rolling limit refuses an actual RTP request. `%time%` is remaining rounded-up seconds; `%cooldown%` is the formatted Core wait. No periodic cooldown HUD is started.
- **Delay:** optional messages at specific **remaining seconds** of the actual accepted delay, not an additional wait. A checkpoint above the actual delay is skipped. A checkpoint equal to the delay shows immediately; for example, with a 10-second delay, a checkpoint at 3 is displayed after seven seconds. There is no 0-second checkpoint: Core then begins searching, not necessarily finishes teleporting.

All messages support colors, `%player%` and available PlaceholderAPI placeholders. Success can use destination coordinates `%x%`, `%y%`, `%z%` and `%world%`. Leave a string empty to disable it, or set `Delay: []` to disable delay warnings. Checkpoints must be positive integer seconds with a string value; order is not significant and the last duplicate wins. Invalid entries are skipped with a warning.

## Examples

For longer delays, customize a few checkpoints rather than spamming every second:

```yaml
ActionBar:
  Enabled: true
  Success: '&aTeleported to %x%, %y%, %z%!'
  Error: '&cCould not teleport.'
  Cooldown: '&cTry again in %cooldown%.'
  Delay:
    - 30: '&eYou will be teleported in 30 seconds.'
    - 10: '&e10 seconds remaining!'
    - 3: '&e3...'
    - 2: '&e2...'
    - 1: '&e1...'
```

For success-only action bars:

```yaml
ActionBar:
  Enabled: true
  Success: '&aTeleported!'
  Error: ''
  Cooldown: ''
  Delay: []
```

Set `Enabled: false` to disable every action bar. The separate `Titles` and chat settings are not affected.

The scheduler only creates timers for requested checkpoints inside a real delay, cancels them with the existing RTP operation, and clears the last displayed delay frame before searching or on movement/damage cancellation. Instant RTP, zero delay, bypasses and `NODELAY` never start the countdown. Disconnect/reload cleanup stops pending warnings; an inactive player receives no display. No new public events or event API changes were required. See [the existing event reference](rtp-events.md).

Player-facing messages use the owning entity thread on Folia or the main thread on Spigot/Paper. Action bars use runtime API capability detection (native Paper first, then Spigot's Bungee chat interface); unsupported or incompatible older versions skip action bars without affecting normal RTP. No ProtocolLib or NMS is required.

The existing online editor schema covers `config.yml`, not `effects.yml`; configure these settings directly in `effects.yml`.
