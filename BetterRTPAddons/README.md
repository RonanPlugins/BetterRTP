<p align="center">
  <b><a>Welcome to BetterRTPAddons's repository!</a></b>
</p>

BetterRTP-Addons is a paid resource, adding optional middleware to BetterRTP to help financially support the developement of BetterRTP.
But this can be compiled free of charge if you know how to compile maven resources!

## Web configuration editor

[Open the BetterRTP Addons editor](https://www.minecentral.net/plugins/betterrtp-addons/editor) to start with defaults or upload config.yml. Edit addon toggles, menus, command lists, and flashback warnings. Install the matching updated BetterRTP JAR too: Addons shares its editor bridge.

1. Run `/rtp addons editor` on your server and open the private link it returns.
2. Edit the form or YAML and choose **Save and get sync command**.
3. Run `/betterrtp addons editorsync <token>` in Minecraft to apply that saved version.

Console and players with `betterrtp.addon.editor` (default: op) can use both commands. No account or premium is required for editing, downloading, or command sync. Upload links last 24 hours; each sync command works once and expires after 15 minutes. Keep links and commands private.

Sync validates config.yml, saves a backup in `editor-backups`, then replaces the file and reloads the plugin. Nothing changes until the sync command runs. If reload fails after writing, the new file remains in place and Minecraft reports the error.

Shared behavior, deployment, and verification are documented in the [webapp repository](https://github.com/RonanPlugins/BetterRTP-Webapp/blob/main/docs/web-editor.md#addons-deployment).

## Teleport countdown and action bars

Both features are disabled by default. In Addons' `config.yml`:

```yaml
Countdown:
  Enabled: true
  Title: '&6Teleporting...'
  Subtitle: '&f%time% seconds remaining'
  Chat: ''
ActionBar:
  Enabled: true
  SettingUp: '&7Preparing your RTP...'
  PreTeleport: '&eStarting teleport...'
  Delay: '&eTeleporting in %time%s'
  Searching: '&eSearching for a safe location...'
  Loading: '&eSafe location found! Teleporting...'
  Teleport: '&aTeleported! &7X: %x% Y: %y% Z: %z%'
  Cancelled: '&cTeleport cancelled!'
  Failed: '&cTeleport failed!'
  Rejected: '&cTeleport request rejected!'
  Reasons:
    COOLDOWN: '&cWait %time%s before teleporting again!'
    LIMIT: '&cRTP limit reached! Try again in %time%s.'
    MOVED: '&cTeleport cancelled because you moved!'
    DAMAGED: '&cTeleport cancelled because you took damage!'
    NO_SAFE_LOCATION: '&cNo safe location found after %attempts% attempts!'
```

- Countdown follows Core's `Settings.Delay` in Minecraft ticks (20 ticks per second), not a separate delay. It displays each remaining second from the accepted delay until one, and stops before the location search begins. Instant teleports, disabled delays, delay bypasses and `NODELAY` do not start a countdown. Movement/damage cancellation, disconnects, failures and Core reloads stop it with the underlying request.
- `ActionBar.Delay` uses the same delay event and works even if `Countdown.Enabled` is false. All action-bar messages are controlled by `ActionBar.Enabled`; the title, subtitle and chat countdown are independently controlled by `Countdown.Enabled`. Leave any message empty to disable it. The Core delay message is independent; with Core titles enabled, turn off `Titles.Delay.SendMessage` in Core's `effects.yml` if enabling countdown chat and you do not want a duplicate initial message.
- `%time%` is remaining delay or cooldown/limit seconds; `%reason%` is the result reason code and `%detail%` an optional validation or plugin veto detail; `%player%` is available for all messages. `%x% / %y% / %z% / %world%` describe the player's current location for setup, pre-teleport, delay and cancellation; the candidate for loading; and the actual destination for teleport success. Searching and failed events expose the destination world, not coordinates. `%attempts%` is available for terminal failures. Normal colors and supported PlaceholderAPI placeholders are accepted.
- Action bars use the available Paper or Spigot API at runtime. On legacy or incompatible server APIs they are skipped; titles and explicitly enabled chat still work. ProtocolLib is not required. Timed titles fall back to the legacy title overload if necessary.
- `Rejected`, `Cancelled`, and `Failed` are generic fallback messages. Each Core reason can override one under `ActionBar.Reasons`; omit a key for the fallback, or set it to an empty string to suppress that result. Reasons include cooldown, limit, permissions, disabled world, insufficient funds/hunger, invalid RTP arguments, movement/damage, unsuccessful searches, provider/charge problems and chunk/teleport errors. Command validation messages go to the command sender; actual request results go to the target player. Disconnects are not shown to the departing player.
- Requires a matching updated BetterRTP Core for the delay and reason-aware result APIs. The existing server compatibility range is unchanged. The Addons editor schema is version 4; the website must support it before using editor sync.

See the [BetterRTP events reference](../docs/rtp-events.md) for exactly when each message is dispatched and which reason codes the Core supplies and how plugins can supply cancellation details.

## Where's the Lang files?/Want to Contribute translating?  
All language files are located [here](src/main/resources/lang)
feel free to fork one of the language files and help translate!

## Libraries
BetterRTPAddons uses and is compiled with the following libraries:

- [PaperLib](https://github.com/PaperMC/PaperLib) (included) - Library for interfacing with PaperMC specific APIs, used for async chunk loading.

## Where's the Wiki?  
The wiki is available [here](../../../wiki)!
    
<p align="center">
  <b>Chat with us on Discord</b><br/>
  <a href="https://discord.gg/8Kt4wKm"><img src="https://img.shields.io/discord/182633513474850818.svg?longCache=true&style=flat-square&label=Discord" alt="Discord" /></a><br/>
  <b>Have a Suggestion? Make an issue!</b><br/>
  <a href="../../issues"><img src="https://img.shields.io/github/issues-raw/SuperRonanCraft/BetterRTP.svg?longCache=true&style=flat-square&label=Issues" alt="GitHub issues" /></a><br/>
  <br/>
  <a href="https://www.spigotmc.org/resources/36081/">Thank you for viewing the Wiki for BetterRTP!</a><br/>
  <i><a>Did this wiki help you out? Please give it a <b>Star</b> so I know it's getting use!</a></i><br/>
  <br/>
  <b><i><a href="https://www.spigotmc.org/resources/authors/superronancraft.13025/">Check out my other plugins!</a></i></b>
</p>

Build both BetterRTP and Addons together by running `mvn clean package` from the parent BetterRTP directory. Both finished JARs are written to the parent directory’s `dist/` folder.

