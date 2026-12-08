# BetterRTP server compatibility tests

This standalone Gradle harness uses [spigot-testing 0.9.0](https://github.com/lars-lewerenz/spigot-testing)
to run JUnit tests inside real Spigot and Paper servers, with bot players connected over the
Minecraft protocol. Maven still owns production compilation, unit tests and shading. The
`packagePlugin` task runs `mvn -B -pl :BetterRTP clean verify` once per Gradle invocation and
tests that exact `dist/BetterRTP-<version>.jar` on every selected server. The harness is not
included in the production JAR, and it does not build/test BetterRTPAddons.
Supplying `-PbetterrtpJar=/absolute/path/to/BetterRTP.jar` skips Maven and tests that existing
artifact instead. CI uses this mode so all matrix jobs receive the very same JAR.

## Requirements

- Java 21+ for Gradle and the bot controller; Maven on `PATH` and Python 3 for summaries.
- Network access for the first run, sufficient disk space for BuildTools/server caches,
  and the same dependency repository access as the ordinary BetterRTP Maven build.
- The Gradle wrapper downloads its pinned, SHA-256-checked distribution. Foojay provisions
  the additional JDKs requested by the server framework (8, 17, 21 and 25).
- Accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) when running servers by supplying
  `-PspigotTesting.acceptEula=true`. Acceptance is not stored in the repository defaults.

Commands below run from `tests/compatibility`. On Windows use `gradlew.bat`.

## Run

```sh
# Entire matrix: both implementations, all versions in versions.txt; continue after failures.
./gradlew serverTest --continue --console=plain -PspigotTesting.acceptEula=true

# Quick Paper check.
./gradlew serverTest -PspigotTesting.acceptEula=true \
  -PspigotTesting.versions= -PspigotTesting.paperVersions=1.20.6

# Oldest and latest stable, on both implementations.
./gradlew serverTest --continue -PspigotTesting.acceptEula=true \
  -PspigotTesting.versions=1.8.8,26.3 -PspigotTesting.paperVersions=1.8.8,26.3

# Summarize the full matrix; missing results are failures, never inferred passes.
python3 summarize.py
python3 summarize.py --json > build/compatibility-results.json

# Require a complete, passing result for a selected target (also enforced by CI).
python3 summarize.py --server paper --version 1.20.6
```

`-PmavenOffline=true` makes only the Maven packaging step offline when its dependencies
are already cached. It does not imply that Gradle, server provisioning or bots are offline.
`-PmavenExecutable=/path/to/mvn` overrides the Maven command.

Two Gradle workers and a 1536 MiB heap per server limit local resource use. Override with
`--max-workers=1` for smaller machines. Initial Spigot builds can take considerably longer
than cached runs. Servers, dependencies and downloaded JDKs are cached under `~/.gradle`.
Do not run concurrent harness invocations in this checkout: they share the Maven output,
test worlds and result directories.

## Matrix and coverage

`versions.txt` is the shared source of truth for local runs and GitHub Actions. It contains
the selected Minecraft versions from 1.8.8 through 26.3. Each listed version runs on
both Spigot and Paper; changing the list changes the matrix automatically.
Stable 26.3 was verified using Mojang's release manifest and Paper's download API on
2026-12-07. Snapshots and release candidates are excluded. Update the list deliberately
when supporting another release; it does not silently follow `latest`.

The same tests check:

- Plugin startup, bundled BetterSync initialization, generated resources, command aliases,
  version output, tab completion and configuration reload.
- A real player's `/rtp`: completion event, radius bounds, solid ground, clear feet/head,
  request cleanup and cooldown rejection of a second attempt.
- Console-forced RTP and its flags, denied permissions and disabled worlds.
- Cancellation via the public pre-teleport event, reload during a delay, and disconnect
  during a delay.

The fixture uses a seeded world and a small stone platform at Y=200 to keep destination
assertions independent of terrain generation changes. Production location search, chunk
loading, scheduler, SQLite, events and teleport code still run. Default effects remain
enabled. The updater and bStats are disabled; queue pre-generation is disabled to isolate
individual RTP operations. No production config files are modified.

Passing this suite is evidence for these scenarios, not exhaustive certification. It does
not cover every biome, Nether/End terrain, cold-world stress, optional claims/economy plugin
combination, Folia, or visual client effects. Standalone CraftBukkit is not in this matrix.

## Reports and debugging

Each run recreates its temporary server directory under `build/spigot-testing/`.

- Spigot: `build/spigot-testing/<version>/results/`
- Paper: `build/spigot-testing/paper-<version>/results/`
- Results include `server.log`, bot logs, JUnit XML, `summary.properties`, and failure details.
- A failure before JUnit starts is a provisioning/startup failure, not a passing test.
- The summary also rejects BetterRTP stack traces and event/task exceptions in server logs,
  catching asynchronous errors even when the JUnit assertions themselves pass. Ordinary
  bot disconnect messages are not treated as plugin exceptions.
- `summarize.py` describes results currently on disk. Clean the harness (`./gradlew clean`)
  before a new complete matrix audit to avoid mixing old and new results.

The manually dispatched **Minecraft Compatibility** GitHub Actions workflow builds and tests
the release artifact once, distributes it to the same matrix, continues independent jobs
after failures and uploads reports even when tests fail.
It runs at most four matrix jobs simultaneously and requires its EULA input. It does not
publish plugin releases or start recurring jobs.

The framework downloads the latest available build for each Minecraft version when first
cached. Preserve logs and framework cache metadata when exact server-build reproducibility
matters; the Minecraft version list alone does not pin a Paper/Spigot build hash.

Folia has a separate [Plugwright suite](../folia/README.md), beginning with Minecraft
1.19.4. It runs alongside this matrix in the manual compatibility workflow.

The [Folia fix validation](../../docs/folia-fix-validation-2026-12-07.md) records the current
34-target Spigot/Paper results and six Folia targets. The 26.1 family uses explicit
`26.1.2`, since Paper does not publish a `26.1` download. Bot setup waits for teleport
acknowledgement before issuing commands. See the audit for retries and the separate
intermittent SQLite startup issue.
