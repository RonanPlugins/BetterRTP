# BetterRTP — Lophine 26.1.2 Adaptation (AI Improvements)

> **All code changes in this project were made by an AI coding agent** (a full adaptation
> session performed by a DeepSeek-based agent), targeting **Lophine 26.1.2** (a Folia-family,
> Paper fork, Minecraft 26.1.2).
> Currently based on upstream **v3.6.16** (released 2026-11-23, multi-module layout).
> Upstream: [RonanPlugins/BetterRTP](https://github.com/RonanPlugins/BetterRTP) (MIT License).

---

## 1. Layout (multi-module since upstream 3.6.16)

| Path | Description |
|---|---|
| `pom.xml` | Aggregator POM (`BetterRTP-build`, modules: Core + Addons) |
| `BetterRTP-Core/` | Plugin source and build (`BetterRTP-Core/pom.xml`) |
| `BetterRTP-Core/dist/BetterRTP-3.6.16.jar` | **Final build artifact** (includes LICENSE) |
| `BetterRTPAddons/` | Addons module |
| `docs/`, `tests/` | Upstream docs and editor tests |
| `lophine-test/` | Test server (Lophine 26.1.2) |
| `_backup/` | Source backups per stage |
| `_tools/` | Maven 3.9.16 toolchain (local repo `m2repo`, RedProtect mirror, etc.) |

---

## 2. AI Improvement List

### 🔴 Fix A — Core: RTP broken on Folia 26.1.2 (upstream issue [#257](https://github.com/RonanPlugins/BetterRTP/issues/257))

- **Problem**: async chunk loading went through **PaperLib 1.0.8** (does not recognize Folia's new
  `getChunkAtAsync` signature → reflection fallback → synchronous `world.getChunkAt`). Called on
  Folia's *global region* thread, this trips the Moonrise thread check:
  `Thread failed main thread check: Async chunk retrieval` → `/rtp` unusable, players stuck in queue.
- **Change** (3.6.16 layout):
  - `BetterRTP-Core/.../versions/AsyncHandler.java`: `atLoadedChunk` loader now uses native
    **`World#getChunkAtAsync`** (keeps the "schedule on the chunk's owning region" structure);
  - `player/rtp/RTPPlayer.java`: `PaperLib.getChunkAtAsync` → native;
  - `player/rtp/RTPTeleport.java`: `PaperLib.teleportAsync` → native **`Entity#teleportAsync`**;
  - `references/rtpinfo/RandomLocation.java`: native loader (debug cache path).
- **Verified**: compiles; the 3.6.13 version with the same fix set was verified in-game: 0 thread
  errors, 57 safe queue locations.
- Note: upstream 3.6.16 already added region-thread scheduling around `atLoadedChunk` (partial fix);
  this fork also replaces the loader itself, fully removing PaperLib.

### 🟠 Fix B — Native particles

- **Problem**: ParticleLib 1.8.4 supports only MC 1.8–1.19.3; its NMS reflection broke on the
  MC 1.21.5+ particle rewrite; it also spawned particles from an async thread (violates Folia).
- **Change**: `player/rtp/effects/RTPEffect_Particles.java` now uses native **`org.bukkit.Particle`**
  with a legacy-name map (`EXPLOSION_NORMAL→POOF`, …), displays on the **entity's region thread**
  (`AsyncHandler.syncAtEntity`); `commands/types/CmdInfo.java` lists `Particle.values()`;
  `xyz.xenondevs:particle` dependency removed.

### 🟠 Fix C — Sounds without ProtocolLib

- **Change**: `player/rtp/effects/RTPEffect_Sounds.java` drops the ProtocolLib branch and the two
  `packets/` classes, using native `playSound(loc, key, SoundCategory.MASTER, …)` (enum names
  first, arbitrary custom sound keys as fallback); `com.comphenix.protocol` dependency removed.

### 🟠 Fix D — First-join RTP timing (upstream issue [#256](https://github.com/RonanPlugins/BetterRTP/issues/256))

- **Change**: `player/events/Join.java` defers via the Paper **entity scheduler**
  `p.getScheduler().run(...)` plus an `isOnline()` guard.

### 🟡 Permission defaults opened up (for testing)

- **Change**: `BetterRTP-Core/src/main/resources/plugin.yml` adds `default: true` to
  `betterrtp.world.*`. Upstream only defaults `betterrtp.use`, while `canRTP()` also requires
  `betterrtp.world.*` / `betterrtp.world.<world>` (default false), making RTP impossible for
  regular players on servers without a permissions plugin.

### 🟢 LICENSE bundled

- `BetterRTP-Core/pom.xml` packages the MIT `LICENSE` into the jar at `META-INF/LICENSE`.

### ⚙️ Toolchain adaptation

| Problem | Solution |
|---|---|
| JDK 23+ no longer auto-discovers annotation processors on the classpath | maven-compiler-plugin: explicit `<annotationProcessorPaths>` + `<proc>full</proc>` |
| Original compile target (spigot-api 1.8.8) lacks modern APIs | Compile against **lophine-api 26.1.2** (`fun.bm.lophine:lophine-api:26.1.2.build.638-stable`), Java release 21 |
| Annotations/libs referenced by the modern API | Added `org.jspecify:jspecify`, `net.kyori:adventure-api/4.26.1`, `adventure-key` |
| Corrupted RedProtect artifacts (raw.githubusercontent hijacked via hosts) | Local `file://` mirror (`_tools/maven-settings.xml`) |
| User `.m2` not writable under the sandbox | Local repository relocated into `_tools/m2repo` |
| **Build requires JDK 25** (lophine-api is compiled for Java 25, class file 69) | `JAVA_HOME=C:\Program Files\Microsoft\jdk-25.0.3.9-hotspot` |

---

## 3. Building

```bat
set JAVA_HOME=C:\Program Files\Microsoft\jdk-25.0.3.9-hotspot
set MAVEN_OPTS=-Dmaven.repo.local=D:\BETTER~1\_tools\m2repo
call _tools\apache-maven-3.9.16\bin\mvn.cmd -s _tools\maven-settings.xml -B -DskipTests -pl BetterRTP-Core -am clean package
:: artifact: BetterRTP-Core\dist\BetterRTP-3.6.16.jar
```

- Building requires **JDK 25** (JDK 17/21 cannot read lophine-api's class files).
- The server runtime also requires **Java 25** (required by Lophine 26.1.2).

---

## 4. Deploying to another server (same version: Lophine 26.1.2)

**Must copy (1 file)**:
```
BetterRTP-Core/dist/BetterRTP-3.6.16.jar   →  <server>/plugins/
```

**Strongly recommended (Lophine's own config bug)**:
```
lophine-test/lophine_config/lophine_global_config.toml  →  <server>/lophine_config/
```
> On first boot Lophine 26.1.2 generates this TOML with a malformed line (a wrapped comment loses
> its `#`), which makes startup config parsing fail. This file has been fixed and set **read-only**;
> keep it read-only (`attrib +R`) after copying.

**Deploy order**: stop server → copy → start (copying while running fails because the jar is locked).

**Auto-generated, do not copy**: everything under `plugins/BetterRTP/` and `plugins/bStats/`.
**Do NOT copy**: the `world/` save and `data/database.db`.

---

## 5. Verification results

| Item | Result |
|---|---|
| 3.6.16 build (JDK 25) | ✅ BUILD SUCCESS |
| Jar contents | ✅ PaperLib/ParticleLib/ProtocolLib removed; FoliaLib kept; LICENSE included; BetterSync (upstream editor lib) shaded |
| 3.6.13 in-game verification (same fix set) | ✅ plugin enabled clean, 0 thread errors, 57 safe queue locations |
| 3.6.16 in-game verification | ⚠️ pending deployment to the test server (same fix set) |

---

## 6. Rollback

- **git tags**: `backup-before-folia-fixes-20260822-100842` (pre-3.6.13 changes), `v3.6.13-folia-26.1.2-ai`
- **Physical backups**: under `_backup/`

---

## 7. Known limitations

- Verified only against **Lophine 26.1.2**; other versions untested.
- Compile target moved to "modern Paper/Folia" (lophine-api 26.1.2), **dropping old server
  compatibility** (aligned with upstream issue [#260](https://github.com/RonanPlugins/BetterRTP/issues/260)).
- Upstream 3.6.16's new online editor (BetterSync/EditorClient) is kept as-is.
