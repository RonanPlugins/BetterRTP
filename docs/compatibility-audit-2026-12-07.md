# BetterRTP compatibility audit — 2026-12-07

This audit tests BetterRTP 3.6.16 from source commit
`f44660524968d1f88be13d411f7dde2f38ef4642`, using the experimental
`experiment/spigot-testing-compatibility` branch. No production code was changed.

The Maven-shaded release JAR was built once and used for every target:

- Artifact: `dist/BetterRTP-3.6.16.jar`
- SHA-256: `c179a65a6e2a326ed9b92b24a0432b4d99b5708d1e4e7197d77a4f5b0a1846cc`
- Harness: [spigot-testing 0.9.0](https://github.com/lars-lewerenz/spigot-testing)
- Runtime JDKs: 8, 17, 21 and 25, selected by the framework for each server.


**Result: all 40 targets passed, with 440/440 integration test executions and zero failures, skips or aborts.**
The clean matrix run completed successfully in 1 hour 37 minutes 52 seconds.
No BetterRTP startup or runtime exceptions were found by the log scan.

## Execution

From `tests/compatibility`:

```sh
./gradlew clean serverTest --continue --console=plain \
  -PspigotTesting.acceptEula=true -PmavenOffline=true
python3 summarize.py
```

`mavenOffline` applied only to Maven's already-cached dependencies. The complete run
used network access to provision real server distributions and bot dependencies.
The GitHub Actions workflow is configured for manual execution, but was not run remotely.

## What was exercised

Eleven integration tests ran in each server, with real bot players:

1. Startup, generated resources, bundled BetterSync and scheduler initialization.
2. Version responses from all six command aliases.
3. Administrative tab completion.
4. Configuration reload and its response.
5. Player `/rtp`, safe destination, radius bounds, completed event, request cleanup and cooldown.
6. Console-forced teleport with flags.
7. Permission denial.
8. Disabled-world rejection.
9. Cancellation through the public pre-teleport event.
10. Reload while a delayed teleport is pending.
11. Disconnect while a delayed teleport is pending.

The existing Maven suites also passed: 25 core tests and 11 editor tests.

The fixture uses a seeded overworld and a small stone platform at Y=200. Real
location search, chunk loading, SQLite, scheduling and teleport code run, but these
results do not certify every terrain/biome, Nether/End, queue pre-generation, optional
claims/economy integrations, Folia, client visuals or BetterRTPAddons. Standalone
CraftBukkit was not tested. Default RTP effects remain enabled; updater and bStats
are disabled. See the [harness instructions](../tests/compatibility/README.md).

## Evidence

Each target retains JUnit XML, `summary.properties`, server logs and bot logs beneath
`tests/compatibility/build/spigot-testing/<target>/results/`. Those generated files are
ignored by Git. The companion JSON records the actual server build identifiers and
relative report locations. Server Minecraft versions are fixed in `versions.txt`, but
a fresh cache can resolve newer Paper/Spigot builds for those versions.

The summary requires nonempty, complete results with no failures, skips or aborts,
and checks server logs for BetterRTP startup errors, stack traces and event/task
exceptions. A missing report cannot count as a pass.

## Results by Minecraft version

[Exact server builds and machine-readable results](compatibility-audit-2026-12-07.json).

| Minecraft | Spigot | Paper |
|---|---|---|
| 1.8.8 | PASS (11/11) | PASS (11/11) |
| 1.9.4 | PASS (11/11) | PASS (11/11) |
| 1.10.2 | PASS (11/11) | PASS (11/11) |
| 1.11.2 | PASS (11/11) | PASS (11/11) |
| 1.12.2 | PASS (11/11) | PASS (11/11) |
| 1.13.2 | PASS (11/11) | PASS (11/11) |
| 1.14.4 | PASS (11/11) | PASS (11/11) |
| 1.15.2 | PASS (11/11) | PASS (11/11) |
| 1.16.5 | PASS (11/11) | PASS (11/11) |
| 1.17.1 | PASS (11/11) | PASS (11/11) |
| 1.18.2 | PASS (11/11) | PASS (11/11) |
| 1.19.4 | PASS (11/11) | PASS (11/11) |
| 1.20.1 | PASS (11/11) | PASS (11/11) |
| 1.20.4 | PASS (11/11) | PASS (11/11) |
| 1.20.6 | PASS (11/11) | PASS (11/11) |
| 1.21.4 | PASS (11/11) | PASS (11/11) |
| 1.21.11 | PASS (11/11) | PASS (11/11) |
| 26.1.2 | PASS (11/11) | PASS (11/11) |
| 26.2 | PASS (11/11) | PASS (11/11) |
| 26.3 | PASS (11/11) | PASS (11/11) |
