# Folia compatibility tests

This suite uses [Plugwright 3.0.0](https://github.com/Drownek/plugwright) and real
Mineflayer bot players against official Folia servers. It complements the existing
[Spigot/Paper suite](../compatibility/README.md), which retains older Minecraft coverage.
The six Folia targets are listed separately in `versions.txt`, starting at 1.19.4.

## Run locally

Requirements: Linux/macOS, Python 3, Node.js 22+, Maven, and Java 17, 21 and 25.
Set `JAVA17_HOME`, `JAVA21_HOME` and `JAVA25_HOME` if needed. The script also discovers
GitHub Actions Java installations, the active Java, and Gradle-provisioned JDKs.
Network access is required. Server downloads are checked against PaperMC's SHA-256.

From the repository root:

```sh
npm ci --prefix tests/folia
# Builds the shaded release JAR once with Maven, then runs all six targets.
python3 tests/folia/run.py --accept-eula
# One version, against an existing JAR (no rebuild).
python3 tests/folia/run.py --accept-eula --version 1.19.4 --jar dist/BetterRTP-3.7.0.jar
```

`--accept-eula` accepts the [Minecraft EULA](https://aka.ms/MinecraftEULA) for these
temporary servers. `--version` can be repeated. `--maven-offline` applies only to
Maven dependencies; server and bot provisioning still require network access.

Servers run sequentially with two region tick threads and a 2 GiB heap each. Do not
run multiple invocations in the same checkout. Each selected target's previous world
and reports are replaced; other targets are left alone. `build/results.json` describes
only the targets selected in the latest invocation. Build caches live in
`~/.cache/betterrtp-folia` (override with `FOLIA_TEST_CACHE`).

## Coverage

Eight tests cover startup/resources and aliases, administrative permission denial,
cross-region RTP and cooldowns, console-forced RTP, three players issuing RTP
concurrently from widely separated locations, movement cancellation, reload during
a delay, and disconnect/reconnect during a delay. The bots performing RTP are non-op. A small test-only fixture plugin grants world
permission on join; it is never bundled into the production JAR. Maven compiles this
fixture for local invocations unless `--fixture-jar` supplies an already compiled fixture.
CI builds the fixture and installs the pinned bot packages once, then distributes both
to the six target jobs.
Destination checks use the client's actual position and received blocks.

The fixture is a flat overworld, with destination radius 8–24 around the origin and
players starting thousands of blocks away. Folia's actual region scheduler, async
chunk loading, teleportation and SQLite run. Queue pre-generation, updater and bStats
are disabled; default effects remain enabled. This is functional concurrency coverage,
not a load benchmark or proof that all races are absent. It does not cover optional
integrations, Nether/End, all terrain, or BetterRTPAddons.

The Python launcher fetches official Folia builds and supplies the JAR directly to
a custom Plugwright environment (`environment.js`). It controls Folia through standard
input and captures its full console log. Older Folia versions cannot execute RCON
commands reliably, so the runner's default RCON-based environment is unsuitable.
Tests run outside the server, avoiding Bukkit's single-main-thread testing assumptions.

Mineflayer does not yet implement the 26.2/26.3 protocols. For those two targets,
the environment starts [ViaProxy 3.4.14](https://github.com/ViaVersion/ViaProxy) and
connects bots using protocol 1.21.11 for Folia 26.2, and 26.1 for Folia 26.3. The server and plugin still run on the requested
Folia version. ViaProxy is downloaded separately from its official release and verified
against a pinned SHA-256; it is not bundled with BetterRTP. This tests server-side RTP
behavior through protocol translation, not native 26.2/26.3 client features. Results
record the client protocol and proxy version, with proxy logs under `build/<version>/proxy/`.

For 26.3 only, `client-tick.js` adds the missing client tick-end packets to Mineflayer
4.39.0 using a Plugwright bot-creation hook (including reconnects). This addresses
[Mineflayer #4189](https://github.com/PrismarineJS/mineflayer/issues/4189), which otherwise
causes vanilla movement disconnects before RTP can be tested. It changes only the test
client's protocol behavior, not Folia or BetterRTP. Remove it when upgrading to an upstream
release that supplies these packets correctly.

## Results and CI

`build/<version>/` contains `runner.log`, `tests.json`, `junit.xml`, `result.json` and
the server's own `server/logs/latest.log`. `result.json` records server build/channel,
server and plugin hashes, Java version, counts and detected runtime exceptions.
A successful exit requires all eight tests to pass with no skips, a successful runner
exit and no detected BetterRTP/thread-ownership exceptions. Provisioning failures and
missing reports fail the run. Later versions continue after a failed target.

The manual **Minecraft Compatibility** workflow builds one plugin artifact and one
Folia test fixture, installs the bot packages once, and runs up to four Folia targets
in parallel alongside the Spigot/Paper matrix. Reports are uploaded even after failure.
The version list pins Minecraft versions; the latest downloadable official Folia build
is resolved once per target job. Its build ID and SHA-256 form the server cache key;
the same resolved metadata is passed to provisioning and the live test, and cached
JARs are still checksum-verified. A new official build gets a new cache entry.

The default-branch cache-only workflow (or manual run with `warm_cache_only`) downloads
servers and the shared proxy without launching them. It does not report passing live
tests and does not require EULA acceptance. CI uses these local provisioning commands:

```sh
python3 tests/folia/run.py --prepare-proxy
python3 tests/folia/run.py --version 1.20.6 --write-cache-plan /tmp/folia-plan.json
python3 tests/folia/run.py --version 1.20.6 --cache-plan /tmp/folia-plan.json --prepare-cache
```

Live runs still require `--accept-eula`. A cold target simply downloads the missing
verified server from the official API.

The [initial audit](../../docs/folia-compatibility-audit-2026-12-07.md) records the pre-fix failures.
The [fix validation](../../docs/folia-fix-validation-2026-12-07.md) records 48/48 passing Folia
scenarios and the Spigot/Paper regression matrix, including retry history and a separate
intermittent SQLite startup issue observed on Spigot 1.9.4.
