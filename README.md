<p align="center">
  <b><a>Welcome to BetterRTP's repository!</a></b>
</p>

## Mounted players

Players must dismount before starting RTP, including when targeted by a console or admin command. BetterRTP leaves the player on their mount and displays `Messages.Failed.Mounted`. It checks again before searching after a delay, before charging, and before teleporting. Dismount and run the command again to retry.

## World blacklist or whitelist

`WorldFilter.Whitelist: false` (default) blocks the worlds listed in `WorldFilter.Worlds`.
Set it to `true` to allow **only** the listed worlds, including dynamically loaded worlds.
Existing `DisabledWorlds` configurations are temporarily migrated automatically on load.
See [world list configuration and examples](docs/rtp-world-list.md) and [configuration migration notes](docs/config-migrations.md).

## Web configuration editor

[Open the BetterRTP editor](https://www.minecentral.net/plugins/betterrtp/editor) to start with defaults or upload config.yml. Edit world settings, teleport ranges, cooldowns, and supported lists.

1. Run `/rtp editor` on your server and open the private link it returns.
2. Edit the form or YAML and choose **Save and get sync command**.
3. Run `/betterrtp editorsync <token>` in Minecraft to apply that saved version.

Console and players with `betterrtp.editor` (default: op) can use both commands. No account or premium is required for editing, downloading, or command sync. Upload links last 24 hours; each sync command works once and expires after 15 minutes. Keep links and commands private.

Sync validates config.yml, saves a backup in `editor-backups`, then replaces the file and reloads the plugin. Nothing changes until the sync command runs. If reload fails after writing, the new file remains in place and Minecraft reports the error.

Shared behavior, deployment, and verification are documented in the [webapp repository](https://github.com/RonanPlugins/BetterRTP-Webapp/blob/main/docs/web-editor.md).

## EssentialsX /back integration

BetterRTP updates the previous location after a successful RTP when the installed
`Essentials` plugin implements the [EssentialsX](https://essentialsx.net/) API.
Other plugins with the same registered name (such as
[AchyMake's Essentials](https://github.com/AchyMake/Minecraft-Essentials)) are
skipped by this optional hook and can handle their own teleport history.
No configuration change is required.

## Support log uploads

The logger, info, and queue upload actions share logs through `https://mclo.gs`. Uploads are manual and use the mclogs JSON API at `https://api.mclo.gs/1/log`. Files larger than 5 MiB are rejected locally. Uploads have connection/read timeouts, and failed or malformed responses show an upload error instead of a broken link.

No self-hosted log service, DNS setup, account pairing, or API key is required. Logs are uploaded to the third-party mclo.gs service only when the administrator chooses the upload action. Server owners need an updated BetterRTP JAR to use this endpoint.

## Where's the Lang files?/Want to Contribute translating?  
All language files are located [here](BetterRTP-Core/src/main/resources/lang)
feel free to fork one of the language files and help translate!

## Libraries
BetterRTP uses and is compiled with the following libraries:

- [ParticleLib](https://github.com/ByteZ1337/ParticleLib) (included) - Particles library by ByteZ1337. Find all supported particles [here](https://github.com/ByteZ1337/ParticleLib/blob/master/src/main/java/xyz/xenondevs/particle/ParticleEffect.java)
- [PaperLib](https://github.com/PaperMC/PaperLib) (included) - Library for interfacing with PaperMC specific APIs, used for async chunk loading.
- [FoliaLib](https://github.com/TechnicallyCoded/FoliaLib) (included) - Library for interfacing with Folia specific APIs, used for cross-platform timers.

## Teleport action bars

Choose chat, action bar, or both for the existing translated teleport messages and configure optional delay checkpoints in `effects.yml`. See [action-bar configuration](docs/rtp-action-bars.md) and the [existing Core event API](docs/rtp-events.md). No Addons or ProtocolLib required.

## RTP usage limits

See [RTP usage limits](docs/rtp-limits.md) for independently enabled rolling windows, per-world quotas, permission overrides, the administrative `/rtp resetlimit` command, and legacy LockAfter migration.

## One-off player RTP commands

See the [player command and temporary region options](docs/rtp-player-command.md) for syntax, permissions, configuration precedence and examples.

## Build instructions on Ubuntu

From this directory, run `mvn clean package` to build BetterRTP followed by BetterRTP Addons. Maven resolves Addons against the BetterRTP built in the same run; a separate `install` step is unnecessary.

- BetterRTP JAR: `dist/BetterRTP-3.7.9.jar`
- Addons JAR: `dist/BetterRTPAddons-1.8.16.jar`

Both server-ready JARs are collected in `dist/`. `mvn clean` removes each selected plugin’s previous JARs from this folder; intermediate build files stay in `target/`. The `dev` profile still outputs directly to its configured server plugins folder.

The root `pom.xml` aggregates both modules. Core plugin dependencies and build settings live in `BetterRTP-Core/pom.xml`; its sources live in `BetterRTP-Core/src/`. To build only the core plugin, use `mvn -pl :BetterRTP clean package`. Existing `-Deditor.website=...`, `-Deditor.buildSuffix=...`, and `-Pdev` options remain available.

## Where's the Wiki?  
The wiki is available [here](../../wiki)!
    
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

## Shared editor library

The web editor uses [BetterSync](https://github.com/RonanPlugins/BetterSync),
downloaded by Maven from JitPack as `com.github.RonanPlugins:BetterSync:2.0.1`.
No local BetterSync project or manual Maven install is required. Release `2.0.1` is published on JitPack. Update `bettersync.version` in the plugin and editor-test
POMs together when upgrading. Shade bundles and relocates the library into the
plugin JAR; server owners do not install a separate BetterSync plugin.

The plugin retains its scheduler, permissions, reload callbacks, and filtered
`editor.website` setting. Editor transport and configuration validation are
maintained in BetterSync.

### Editor schema ownership

Each plugin module owns `src/main/resources/META-INF/editor-schema.json` and packages
it in its JAR. It describes field types, lists, defaults and form collection hints.
BetterSync checks basic types and required sections; it does not enforce business
rules such as ranges, material names or relationships between fields.

When a stable GitHub release is published, `.github/workflows/publish-editor-schema.yml`
attaches the schema from that exact release tag to this repository's release. BetterRTP
publishes both Core and Addons schemas. The workflow uses the built-in GitHub token;
no cross-repository publishing secret is needed. Release tags must include the workflow
and the schema resource. Do not replace a published schema; increment `schemaVersion`
when changing field metadata.

Website builds discover this repository's latest stable release and download its schema.
No plugin checkout or local Maven install is needed. The website uses a build-only token
with Contents read access for private repositories. It must be rebuilt after the schema
publication workflow succeeds. An unsupported plugin schema version is rejected until
the corresponding website build is deployed.

Use the website's schema-version database migrations before deploying these clients.

### Automatic Maven releases

`.github/workflows/release.yml` runs on pushes to `master` (or manually from
that branch). It reads only the Core POM version, builds and verifies BetterRTP Core,
runs the editor tests, and publishes a stable GitHub release with exactly one plugin
JAR. For the current Core POM the title is `BetterRTP 3.7.9` and the tag is `v3.7.9`.
This single-JAR release is compatible with the website's GitHub release importer.

Both Core and Addons editor-schema JSON files remain attached for the website editor.
Do not attach the Addons JAR to the automated BetterRTP release, which must contain
exactly one JAR. GitHub's Maven test workflow and local root Maven builds build both modules.

An existing release is left untouched. Bump `BetterRTP-Core/pom.xml` to publish the next
Core release. An Addons-only version bump does not create a new Core release.
SNAPSHOT versions are rejected. GitHub's built-in token needs Contents write
permission, which the workflow declares. No extra publishing token is required.

### Private Addons releases

`.github/workflows/release-addons.yml` publishes the Addons JAR directly to
MineCentral, not to a GitHub release or downloadable Actions artifact. It runs
when the Addons POM or the workflow changes on `master`, or manually on
`master`. It checks the Maven version on the website, skips an existing
release, builds both modules with Maven, and uploads the verified JAR over HTTPS.

Before merging/deploying:

1. Deploy MineCentral's direct release publishing endpoint.
2. Generate a unique secret with `openssl rand -hex 32`. On MineCentral
   (Coolify runtime), include the mapping in `DIRECT_RELEASE_PUBLISHERS_JSON`:
   `[{"pluginKey":"betterrtp-addons","secret":"<generated hex secret>"}]`.
   Preserve unrelated mappings, use a different secret for each plugin, and
   never commit real secrets.
3. In this repository, create an Actions environment named `addons-release`
   protected to the `master` branch. Set its secret
   `MINECENTRAL_ADDONS_PUBLISH_SECRET` to the same generated value.
4. The Addons catalog entry must exist on MineCentral with key
   `betterrtp-addons` and the intended premium classification.

Bump the Addons project version in `BetterRTPAddons/pom.xml` for the next release.
If the workflow fails or was merged before website setup, manually run
**Publish BetterRTP Addons to MineCentral** on `master`. Existing versions are
never replaced; a deleted release requires manual resolution. No separate
GitHub token or storage credential is required. The existing Core release still
attaches both editor schemas; changing Addons schema metadata alone does not
refresh the website editor's GitHub schema assets.

### Real-server compatibility testing

The [compatibility harness](tests/compatibility/README.md) runs the Maven-built BetterRTP
JAR through JUnit tests on real Spigot and Paper servers, from Minecraft 1.8.8 through
26.3. It includes bot-driven RTP, permission, cooldown, cancellation and lifecycle checks.
Run the complete matrix locally or dispatch the **Minecraft Compatibility** workflow;
per-version reports distinguish test failures from servers that could not start.

The [2026-12-07 audit](docs/compatibility-audit-2026-12-07.md) records all 40 passing
targets, the tested artifact checksum and coverage limits.

The separate [Folia suite](tests/folia/README.md) tests releases from 1.19.4 onward
with real bots, concurrent cross-region RTP and lifecycle cancellation checks.

The [Folia fix validation](docs/folia-fix-validation-2026-12-07.md) records the corrected
RTP scheduling, 422 passing integration scenarios across 40 targets, and remaining
coverage limits, including an intermittent SQLite startup issue observed during validation.

