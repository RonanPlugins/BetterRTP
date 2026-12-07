# Folia fix validation — 2026-12-07

**All 40 configured server targets passed: 422 integration scenarios, zero failures and zero skips in the final per-target results.** Maven also passed all 25 core unit tests. Initial infrastructure/test-fixture failures and the corrections below are part of this audit; the first matrix invocation was not wholly successful. **One earlier Spigot 1.9.4 run also exposed an intermittent SQLite schema-initialization error. A clean retry does not establish that this separate database issue is fixed.**

## Production fix

Commit `6c684a8c1e629c10d9f85146dacfe3ec4fc18180` fixes the RTP path without new dependencies or a higher minimum Java/Bukkit API version.

- Destination chunk loading and block inspection use the existing region-owned `AsyncHandler.atLoadedChunk`, including PaperLib's synchronous fallback.
- Search events, charging, cooldown checks, orientation and teleport initiation run on the player's scheduler.
- Teleport completion returns to the player's scheduler before effects and post-events; retired players finish their operation.
- Folia uses FoliaLib's native asynchronous teleport implementation. Bukkit/Spigot/Paper retain the existing PaperLib teleport implementation.

PaperLib 1.0.8 expects a one-digit Minecraft major version and does not recognize 26.x, causing synchronous fallbacks. This was confirmed in the bundled bytecode and [upstream parser](https://github.com/PaperMC/PaperLib/blob/master/src/main/java/io/papermc/lib/environments/Environment.java). The scheduling split follows [PaperMC's region/entity scheduler guidance](https://docs.papermc.io/paper/dev/folia-support/).

The [initial Folia audit](folia-compatibility-audit-2026-12-07.md) recorded 15 failed scenarios across the three 26.x targets. All of those scenarios now pass with the same tests and exception scanning.

## Artifact and reproduction

- Artifact: `BetterRTP-3.6.16.jar`.
- SHA-256: `2ebab9444037408a6916c40a19dd0c68173668af73a5f6ad7f2a6dcaf38e7f46`.
- Every final target's on-disk plugin JAR hash was verified against this artifact. The [JSON audit](folia-fix-validation-2026-12-07.json) includes server hashes/builds, Folia client/proxy metadata and scenario outcomes.
- `mvn -B -o -pl :BetterRTP clean verify`: 25 passed, no failures/skips.
- Local execution only; no remote CI run, release publication or push.

```sh
mvn -B -o -pl :BetterRTP clean verify
npm ci --prefix tests/folia
python3 tests/folia/run.py --accept-eula --jar dist/BetterRTP-3.6.16.jar --maven-offline
cd tests/compatibility
./gradlew serverTest --continue --console=plain --max-workers=1 \
  -PspigotTesting.acceptEula=true -PbetterrtpJar=../../dist/BetterRTP-3.6.16.jar
python3 summarize.py
```

The audit combines completed per-target runs and retries of affected targets against the identical JAR. Folia 26.3 was run first, followed by the other five targets. The first Spigot/Paper run used two workers; affected and unfinished targets then ran with one worker. Final checks ran Spigot 1.8.8, 1.9.4, 1.12.2, 26.1.2 and Paper 26.1.2 with the corrected bot setup helper. Full local logs remain under each harness's ignored `build/` directory.

## Folia results

| Minecraft | Folia build | Java | Passed |
| --- | --- | --- | --- |
| 1.19.4 | 39 (ALPHA) | 17 | 8/8 |
| 1.20.6 | 6 (ALPHA) | 21 | 8/8 |
| 1.21.11 | 14 (STABLE) | 21 | 8/8 |
| 26.1.2 | 8 (STABLE) | 25 | 8/8 |
| 26.2 | 7 (BETA) | 25 | 8/8 |
| 26.3 | 30 (STABLE) | 25 | 8/8 |

## Spigot/Paper results

| Server | Minecraft target | Resolved server build | Passed |
| --- | --- | --- | --- |
| spigot | 1.8.8 | CraftBukkit git-Spigot-3c60ece-741a1bd (MC: 1.8.8) | 11/11 |
| spigot | 1.9.4 | CraftBukkit git-Spigot-2f34086-e1d3516 (MC: 1.9.4) | 11/11 |
| spigot | 1.10.2 | CraftBukkit git-Spigot-acf3cd4-e669d32 (MC: 1.10.2) | 11/11 |
| spigot | 1.11.2 | CraftBukkit git-Spigot-1c5d3d6-34612b0 (MC: 1.11.2) | 11/11 |
| spigot | 1.12.2 | CraftBukkit git-Spigot-79a30d7-f4830a1 (MC: 1.12.2) | 11/11 |
| spigot | 1.13.2 | CraftBukkit git-Spigot-1a3504a-06534f2 (MC: 1.13.2) | 11/11 |
| spigot | 1.14.4 | CraftBukkit git-Spigot-cbd1a1b-3405493 (MC: 1.14.4) | 11/11 |
| spigot | 1.15.2 | CraftBukkit git-Spigot-a99063f-8731c97 (MC: 1.15.2) | 11/11 |
| spigot | 1.16.5 | CraftBukkit 3096a-Spigot-9fb885e-af1a232 (MC: 1.16.5) | 11/11 |
| spigot | 1.17.1 | CraftBukkit 3284a-Spigot-3892929-0ab8487 (MC: 1.17.1) | 11/11 |
| spigot | 1.18.2 | CraftBukkit 3498-Spigot-b081915-10ba1be (MC: 1.18.2) | 11/11 |
| spigot | 1.19.4 | CraftBukkit 3763-Spigot-7d7b241-5a5e43e (MC: 1.19.4) | 11/11 |
| spigot | 1.20.6 | CraftBukkit 4195-b-Spigot-f6a4805-6524758 (MC: 1.20.6) | 11/11 |
| spigot | 1.21.11 | CraftBukkit 4598-Spigot-56165ca-d74c5d8 (MC: 1.21.11 Unobfuscated) | 11/11 |
| spigot | 26.1.2 | Spigot 4632-Spigot-566f972-690a402 (MC: 26.1.2) | 11/11 |
| spigot | 26.2 | Spigot 4648-Spigot-8db49a2-96ae8cd (MC: 26.2) | 11/11 |
| spigot | 26.3 | Spigot 4665-Spigot-bed90fc-227878d (MC: 26.3) | 11/11 |
| paper | 1.8.8 | CraftBukkit git-PaperSpigot-445 (MC: 1.8.8) | 11/11 |
| paper | 1.9.4 | Paper git-Paper-775 (MC: 1.9.4) | 11/11 |
| paper | 1.10.2 | Paper git-Paper-918 (MC: 1.10.2) | 11/11 |
| paper | 1.11.2 | Paper git-Paper-1106 (MC: 1.11.2) | 11/11 |
| paper | 1.12.2 | Paper git-Paper-1620 (MC: 1.12.2) | 11/11 |
| paper | 1.13.2 | Paper git-Paper-657 (MC: 1.13.2) | 11/11 |
| paper | 1.14.4 | Paper git-Paper-245 (MC: 1.14.4) | 11/11 |
| paper | 1.15.2 | Paper git-Paper-393 (MC: 1.15.2) | 11/11 |
| paper | 1.16.5 | Paper git-Paper-794 (MC: 1.16.5) | 11/11 |
| paper | 1.17.1 | Paper git-Paper-411 (MC: 1.17.1) | 11/11 |
| paper | 1.18.2 | Paper git-Paper-388 (MC: 1.18.2) | 11/11 |
| paper | 1.19.4 | Paper git-Paper-550 (MC: 1.19.4) | 11/11 |
| paper | 1.20.6 | Paper 1.20.6-151-a4f0f5c (MC: 1.20.6) | 11/11 |
| paper | 1.21.11 | Paper 1.21.11-132-c5eb079 (MC: 1.21.11) | 11/11 |
| paper | 26.1.2 | Paper 26.1.2-74-e4e17fc (MC: 26.1.2) | 11/11 |
| paper | 26.2 | Paper 26.2-135-e4d6dfd (MC: 26.2) | 11/11 |
| paper | 26.3 | Paper 26.3-273-f9a9898 (MC: 26.3) | 11/11 |

## Initial failures and corrections

Spigot 1.9.4 and 1.10.2 hit their watchdog while constructing the test platform, before RTP scenarios. Both passed unchanged tests when retried serially. A workspace stall disrupted Paper 1.14.4/1.15.2 bot control and cancelled tests; that parallel invocation was stopped while 1.16.5 started. Affected and remaining targets passed subsequent serial runs.

The Spigot 1.12.2 permission-message timeout also reproduced with the pre-fix artifact (`c179a65a6e2a326ed9b92b24a0432b4d99b5708d1e4e7197d77a4f5b0a1846cc`) in a separate temporary harness. The setup helper previously teleported the Bukkit player without waiting for the client acknowledgement. It now uses `Bot.teleport`, and the permission test explicitly checks that permission is denied before sending its command. The denial-message, no-teleport and request-cleanup assertions remain unchanged. That corrected setup passed all eleven scenarios with the fixed artifact; final checks in the main checkout covered both legacy and modern protocols. Most other matrix results used the original setup helper.

Spigot's `26.1` build metadata resolves to Minecraft 26.1.2, build 4632. After a decompiler failure, its exact official SHA-256 matched the cached 26.1.2 JAR, allowing a verified cache reuse. Paper's [26.1 API](https://fill.papermc.io/v3/projects/paper/versions/26.1/builds) returned HTTP 404 `version_not_found`; [26.1.2](https://fill.papermc.io/v3/projects/paper/versions/26.1.2/builds) is published. The shared matrix now explicitly names 26.1.2, and both final server targets were tested under that version.

An earlier Spigot 1.9.4 run logged `java.sql.SQLException: database schema has changed` at `SQLite.load` during startup, despite passing all eleven assertions. The log scanner correctly rejected that run. Database setup currently starts multiple asynchronous schema-initialization jobs on separate connections; this is a likely cause, not a confirmed root-cause fix. This database issue remains outside the Folia scheduler fix, and a clean repeat does not prove it absent. The original error is retained in the audit's known-issue record.

## Limits

These results cover the scenarios described in the [Folia](../tests/folia/README.md) and [Spigot/Paper](../tests/compatibility/README.md) suites. Folia 26.2/26.3 use translated client protocols; 26.3 retains the documented Mineflayer tick-end workaround. No assertions, timeout limits or server thread checks were relaxed. Passing is evidence for these functional scenarios, not certification of every optional plugin integration, terrain type, cold-generation workload or race. Standalone CraftBukkit is not separately tested.
