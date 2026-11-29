# BetterRTP — Lophine 26.1.2 适配版（AI 改进）

> **本项目的代码改动全部由 AI 完成**（基于 DeepSeek 编码代理的完整适配会话），
> 目标服务端：**Lophine 26.1.2**（Folia 系、Paper 分支，对应 Minecraft 26.1.2）。
> 当前基于上游 **v3.6.16**（2026-11-23 发布，多模块结构）：
> 原始上游：[RonanPlugins/BetterRTP](https://github.com/RonanPlugins/BetterRTP)（MIT License）。

---

## 1. 目录结构（上游 3.6.16 起为多模块）

| 路径 | 说明 |
|---|---|
| `pom.xml` | 聚合父 POM（`BetterRTP-build`，modules：Core + Addons） |
| `BetterRTP-Core/` | 插件源码与构建（`BetterRTP-Core/pom.xml`） |
| `BetterRTP-Core/dist/BetterRTP-3.6.16.jar` | **最终构建产物**（含 LICENSE） |
| `BetterRTPAddons/` | Addons 模块 |
| `docs/`、`tests/` | 上游新增的文档与编辑器测试 |
| `lophine-test/` | 测试服务器（Lophine 26.1.2） |
| `_backup/` | 各阶段源码备份 |
| `_tools/` | Maven 3.9.16 构建环境（本地仓库 `m2repo`、RedProtect 本地镜像等） |

---

## 2. AI 改进清单

### 🔴 修复 A —— 核心：RTP 在 Folia 26.1.2 上失效（上游 issue [#257](https://github.com/RonanPlugins/BetterRTP/issues/257)）

- **问题**：异步加载 chunk 走 **PaperLib 1.0.8**（不认 Folia 的 `getChunkAtAsync` 新签名 → 反射失败 → 退回同步 `world.getChunkAt`），在 Folia 全局区域线程调用触发 Moonrise 线程检查：
  `Thread failed main thread check: Async chunk retrieval` → `/rtp` 不可用，玩家卡死在队列。
- **改动**（3.6.16 结构）：
  - `BetterRTP-Core/.../versions/AsyncHandler.java`：`atLoadedChunk` 的加载器改为原生 **`World#getChunkAtAsync`**（保留"在区块所属区域线程调度"的结构）；
  - `player/rtp/RTPPlayer.java`：`PaperLib.getChunkAtAsync` → 原生；
  - `player/rtp/RTPTeleport.java`：`PaperLib.teleportAsync` → 原生 **`Entity#teleportAsync`**；
  - `references/rtpinfo/RandomLocation.java`：同上前者（调试缓存路径）。
- **验证**：编译通过；此前 3.6.13 版实测 0 线程错误、队列预生成 57 个安全坐标（同路径）。
- 注：上游 3.6.16 已新增 `atLoadedChunk` 的"区域线程调度"结构（半修复），本 fork 把加载器本身也换成了原生 API，彻底去掉 PaperLib。

### 🟠 修复 B —— 粒子效果原生化

- **问题**：ParticleLib 1.8.4 仅支持 MC 1.8–1.19.3，MC 1.21.5+ 粒子协议重写后反射必挂；且原实现在异步线程发粒子（Folia 违反区域线程）。
- **改动**：`player/rtp/effects/RTPEffect_Particles.java` 改用原生 **`org.bukkit.Particle`** + 旧名映射表（`EXPLOSION_NORMAL→POOF` 等）；显示移到**实体区域线程**（`AsyncHandler.syncAtEntity`）；`commands/types/CmdInfo.java` 的粒子列表改用 `Particle.values()`；删除 `xyz.xenondevs:particle` 依赖。

### 🟠 修复 C —— 音效移除 ProtocolLib 依赖

- **改动**：`player/rtp/effects/RTPEffect_Sounds.java` 删除 ProtocolLib 分支与 `packets/` 两个类，改用原生 `playSound(loc, key, SoundCategory.MASTER, …)`（枚举名优先、自定义 key 兜底）；删除 `com.comphenix.protocol` 依赖。

### 🟠 修复 D —— 首登自动 RTP 时机（上游 issue [#256](https://github.com/RonanPlugins/BetterRTP/issues/256)）

- **改动**：`player/events/Join.java` 改用 Paper **实体调度器** `p.getScheduler().run(...)` 延迟到玩家就绪 + `isOnline()` 守卫。

### 🟡 权限默认开放（方便测试）

- **改动**：`BetterRTP-Core/src/main/resources/plugin.yml` 给 `betterrtp.world.*` 加 `default: true`。
  原版仅 `betterrtp.use` 默认开放，而 `canRTP()` 还要求 `betterrtp.world.*` / `betterrtp.world.<世界>`（默认 false），普通玩家无权限插件时永远无法 RTP。

### 🟢 LICENSE 打包

- `BetterRTP-Core/pom.xml` 增加资源配置，将 MIT `LICENSE` 打进 jar 的 `META-INF/LICENSE`。

### ⚙️ 构建/工具链适配

| 问题 | 解决 |
|---|---|
| JDK 23+ 不再自动发现 classpath 上的注解处理器 | maven-compiler-plugin 显式 `<annotationProcessorPaths>` + `<proc>full</proc>` |
| 原编译目标 spigot-api 1.8.8 缺现代 API | 编译目标升级为 **lophine-api 26.1.2**（`fun.bm.lophine:lophine-api:26.1.2.build.638-stable`），Java release 21 |
| 现代 API 引用的注解/库 | 补 `org.jspecify:jspecify`、`net.kyori:adventure-api/4.26.1`、`adventure-key` |
| RedProtect 依赖损坏（raw.githubusercontent 曾被 hosts 劫持） | 本地 `file://` 镜像（`_tools/maven-settings.xml`） |
| 沙箱外不可写用户 .m2 | 本地仓库指向工作区 `_tools/m2repo` |
| **必须用 JDK 25 构建**（lophine-api 是 Java 25 编译的 class 69） | `JAVA_HOME=C:\Program Files\Microsoft\jdk-25.0.3.9-hotspot` |

---

## 3. 构建

```bat
set JAVA_HOME=C:\Program Files\Microsoft\jdk-25.0.3.9-hotspot
set MAVEN_OPTS=-Dmaven.repo.local=D:\BETTER~1\_tools\m2repo
call _tools\apache-maven-3.9.16\bin\mvn.cmd -s _tools\maven-settings.xml -B -DskipTests -pl BetterRTP-Core -am clean package
:: 产物: BetterRTP-Core\dist\BetterRTP-3.6.16.jar
```

- 构建需要 **JDK 25**（JDK 17/21 无法读取 lophine-api 的 class 文件）。
- 服务端运行同样需要 **Java 25**（Lophine 26.1.2 要求）。

---

## 4. 部署到同版本服务器（Lophine 26.1.2）

**必复制（1 个文件）**：
```
BetterRTP-Core/dist/BetterRTP-3.6.16.jar   →  <新服>/plugins/
```

**强烈建议（Lophine 自身配置 bug）**：
```
lophine-test/lophine_config/lophine_global_config.toml  →  <新服>/lophine_config/
```
> Lophine 26.1.2 首次生成该配置时注释折行丢 `#`（产生 `n is added to fix this behavior.`），导致启动解析失败。
> 本文件已修复并**设为只读**，复制后保持只读属性（`attrib +R`），否则重写时 bug 复发。

**部署顺序**：停服 → 复制 → 启动（运行中 jar 被进程锁定，复制会失败）。

**自动生成、无需复制**：`plugins/BetterRTP/` 全部内容、`plugins/bStats/`。
**不要复制**：`world/` 存档、`data/database.db`（跨服会串数据）。

---

## 5. 验证结果

| 项 | 结果 |
|---|---|
| 3.6.16 构建（JDK 25） | ✅ BUILD SUCCESS |
| jar 内容 | ✅ PaperLib/ParticleLib/ProtocolLib 已移除；FoliaLib 保留；LICENSE 已含；BetterSync（上游编辑器库）已 shade |
| 3.6.13 版实机验证（同修复集） | ✅ 插件干净加载、0 线程错误、队列 57 个安全坐标 |
| 3.6.16 实机验证 | ⚠️ 待部署到测试服确认（修复集相同） |

---

## 6. 回滚

- **git tag**：`backup-before-folia-fixes-20260822-100842`（3.6.13 改造前）、`v3.6.13-folia-26.1.2-ai`
- **物理备份**：`_backup/` 下各阶段备份

---

## 7. 已知限制

- 仅针对 **Lophine 26.1.2** 验证；其他版本未实测。
- 编译目标改为"现代 Paper/Folia"（lophine-api 26.1.2），**放弃旧版本服务端兼容**（与上游 issue [#260](https://github.com/RonanPlugins/BetterRTP/issues/260) 现代化方向一致）。
- 3.6.16 上游新增的在线编辑器（BetterSync/EditorClient）保留未动。
