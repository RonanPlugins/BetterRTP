# Folia compatibility audit — 2026-12-07

The six-target run completed: **33/48 scenarios passed, 15 failed, no skips**.
Folia 1.19.4, 1.20.6 and 1.21.11 passed. Folia 26.1.2, 26.2 and 26.3 exposed BetterRTP runtime failures; this is not a successful compatibility certification for those versions.

| Folia | Build (channel) | Java | Passed | Result |
| --- | --- | --- | --- | --- |
| 1.19.4 | 39 (ALPHA) | 17 | 8/8 | PASS |
| 1.20.6 | 6 (ALPHA) | 21 | 8/8 | PASS |
| 1.21.11 | 14 (STABLE) | 21 | 8/8 | PASS |
| 26.1.2 | 8 (STABLE) | 25 | 3/8 | RUNTIME ERROR |
| 26.2 | 7 (BETA) | 25 | 3/8 | RUNTIME ERROR |
| 26.3 | 30 (STABLE) | 25 | 3/8 | RUNTIME ERROR |

## Artifact and execution

- Source commit: `120bc17dfb7935391135e0610559a194d61c426a` on `experiment/spigot-testing-compatibility`.
- Artifact: `BetterRTP-3.6.16.jar`; SHA-256 `c179a65a6e2a326ed9b92b24a0432b4d99b5708d1e4e7197d77a4f5b0a1846cc`.
- `mvn -B -o -pl :BetterRTP clean verify`: 25 core unit tests passed.
- No production code was changed. Existing Spigot/Paper coverage and its historical audit are retained.
- Integration uses Plugwright 3.0.0, real official Folia builds and Mineflayer bots. Each target ran all eight scenarios against the identical artifact.
- GitHub Actions integration is configured; no remote workflow was executed for this audit.

Commands, from the repository root:

```sh
npm ci --prefix tests/folia --no-audit --no-fund
python3 tests/folia/run.py --accept-eula --jar dist/BetterRTP-3.6.16.jar --maven-offline
# Repeat newer targets after resolving test-client protocol issues:
python3 tests/folia/run.py --accept-eula --version 26.2 --version 26.3 --jar dist/BetterRTP-3.6.16.jar --maven-offline
python3 tests/folia/run.py --accept-eula --version 26.3 --jar dist/BetterRTP-3.6.16.jar --maven-offline
```

This audit aggregates the final per-version `result.json` and `tests.json` files, including corrected retries. The launcher's `build/results.json` contains only the latest invocation's selected targets. Full local evidence remains under `tests/folia/build/<version>/`; generated logs/worlds are ignored by Git. [Machine-readable audit](folia-compatibility-audit-2026-12-07.json) preserves build/checksum metadata and every scenario's outcome.

## Failure observed on all three 26.x targets

Startup/aliases, administrative permission denial and movement cancellation passed.
Cross-region RTP/cooldown, console-forced RTP, three concurrent RTPs, fresh RTP after reload and fresh RTP after reconnect failed because teleports did not complete.

The server logs show `Thread failed main thread check: Async chunk retrieval` and `Cannot retrieve chunk asynchronously`. The stack runs through bundled PaperLib's `AsyncChunksSync.getChunkAtAsync`, `RTPPlayer.search`, and `AsyncHandler.sync` on Folia's global scheduler. The fallback then reads height/chunk data from that same context. This is actual BetterRTP chunk access without the destination region's ownership, not a bot assertion alone.

Relevant source: [RTPPlayer.java](../BetterRTP-Core/src/main/java/me/SuperRonanCraft/BetterRTP/player/rtp/RTPPlayer.java), [AsyncHandler.java](../BetterRTP-Core/src/main/java/me/SuperRonanCraft/BetterRTP/versions/AsyncHandler.java), and [RandomLocation.java](../BetterRTP-Core/src/main/java/me/SuperRonanCraft/BetterRTP/references/rtpinfo/RandomLocation.java). Production fixes remain outstanding; tests intentionally fail on these errors.

## Scope and client limitations

Eight scenarios cover startup, permissions, safe destinations/cooldowns, forced teleportation, concurrency, movement cancellation, reload and reconnect. A seeded flat overworld, two Folia region threads and three concurrent non-op players exercise real server behavior. Optional integrations, Nether/End, arbitrary terrain and load testing are outside this run.

26.2 uses a 1.21.11 bot protocol and 26.3 uses 26.1 through pinned, checksum-verified ViaProxy 3.4.14. This validates server-side behavior through translation, not native client features. For 26.3, a test-only hook supplies missing client tick-end packets to work around [Mineflayer issue 4189](https://github.com/PrismarineJS/mineflayer/issues/4189). The final run remained connected and reproduced the same plugin failures as the other 26.x servers. Earlier connection failures are superseded by these completed runs.

See the [suite instructions](../tests/folia/README.md) for setup, reports and limitations.
