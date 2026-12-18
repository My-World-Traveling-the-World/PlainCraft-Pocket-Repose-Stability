<div align="center">

# PlainCraft Pocket Repose Stability

**Pocket Repose 1.5.4 非阻塞区块读取与异常容器槽位护栏（Minecraft 1.21.1 · Fabric）**

![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?style=flat-square)
![Fabric Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=flat-square)
![Environment Both](https://img.shields.io/badge/Environment-Client%20%26%20Server-5B9BD5?style=flat-square)
![Java 21+](https://img.shields.io/badge/Java-21%2B-ED8B00?style=flat-square)
![License MIT](https://img.shields.io/badge/License-MIT-blue?style=flat-square)
[![GitHub Stars](https://img.shields.io/github/stars/My-World-Traveling-the-World/PlainCraft-Pocket-Repose-Stability?style=flat-square)](https://github.com/My-World-Traveling-the-World/PlainCraft-Pocket-Repose-Stability/stargazers)
[![GitHub Issues](https://img.shields.io/github/issues/My-World-Traveling-the-World/PlainCraft-Pocket-Repose-Stability?style=flat-square)](https://github.com/My-World-Traveling-the-World/PlainCraft-Pocket-Repose-Stability/issues)

</div>

## 解决的问题

针对 **Pocket Repose `1.5.4-1.21.1`** 提供两项按需容器查找稳定性防护，并解决旧版补丁 `0.1.2` 的版本漂移崩溃：

1. **旧版注入点移除导致的启动崩溃**：旧版 `0.1.2` 仅适用于 `1.3.2`，将上游已在 `1.5.4` 删除的 `scanContainerForSuitcases` 作为必需注入点，导致升级后初始化崩溃。`0.1.3` 改为适配 `1.5.4` 的事件式掉落物追踪并精确锁定上游版本 `1.5.4-1.21.1`。
2. **异步区块阻塞与坏容器槽位崩溃**：在生物返程与玩家返程的两条按需查箱路径中，将阻塞式 `ServerLevel.getChunk` 替换为非阻塞 `getChunkNow`，并隔离未就绪空区块及读取抛异常的容器槽位（不主动等待或生成区块、不篡改手提箱匹配与传送算法、不引入旧版 128 格扫描限制）。

## 目标模组与运行端

| 项 | 值 |
| --- | --- |
| 模组 ID | `plaincraft-pocket-repose-stability` |
| 当前版本 | `0.1.3-pocket-repose-1.5.4` |
| 目标上游模组 | `pocket-repose`（精确锁定 `1.5.4-1.21.1`） |
| 运行端（`environment`） | `*`（客户端与服务端双端通用） |
| 许可证 | `MIT`（见 `fabric.mod.json`） |

## 实现机制

通过两个必需 Mixin（`plaincraft-pocket-repose-stability.mixins.json`，`required: true`, `defaultRequire: 1`）与独立的故障策略适配器实现：

1. **双路径 6 个必需 `@Redirect`**（均配置 `require = 1, expect = 1, allow = 1`）：
   - `PocketReposeMixin` → 拦截生物返程 `PocketRepose.findSuitcaseAndTeleportMob`
   - `SuitcaseFinderMixin` → 拦截玩家返程 `SuitcaseFinder.findContainer`
2. **三条核心守卫**（经 `PocketReposeScanLimiter` 委托至 `ScanAccess`）：
   - `ServerLevel.getChunk(int, int)` → 转为 `getChunkSource().getChunkNow(chunkX, chunkZ)`；若区块尚未就绪则返回 `null` 并按稀疏频率记录累计跳过日志（首次及每 4096 次）。
   - `LevelChunk.getBlockEntities()` → `chunk == null` 时安全返回 `Map.of()`。
   - `Container.getItem(int)` → 捕获 `RuntimeException` 跳过异常槽位并返回 `ItemStack.EMPTY`（首次及每 1024 次告警），不吞掉致命 `Error`，且后续正常槽位继续读取。

```mermaid
flowchart TD
    A["生物返程 findSuitcaseAndTeleportMob / 玩家返程 findContainer"] --> B["PocketReposeScanLimiter.nonBlockingChunk (getChunkNow)"]
    B -->|"chunk == null (未就绪)"| C["safeBlockEntities 返回 Map.of()，本次跳过并可重试"]
    B -->|"chunk 就绪"| D["遍历容器槽位 safeContainerStack"]
    D -->|"正常槽位"| E["原样返回 ItemStack 参与匹配与传送"]
    D -->|"抛出 RuntimeException"| F["稀疏记录告警，跳过坏槽位返回 EMPTY"]
```

## 依赖关系

- **运行时依赖**（`fabric.mod.json`）：
  - `fabricloader`: `>=0.16.0`
  - `minecraft`: `1.21.1`
  - `pocket-repose`: `1.5.4-1.21.1`
- **构建期依赖**（`build.gradle`）：
  - `net.fabricmc.fabric-api:fabric-api:0.116.13+1.21.1`（`modCompileOnly`）
  - 需在本地放置 `libs/pocket-repose-1.5.4-1.21.1.jar`（**不入库**，SHA-256：`a399906910920a31a74adc1f89c6bfeaed365213ee6f6f3353919711c2fc0d32`），作为 `modCompileOnly` 与 `InstalledMixinContractTest` 契约校验输入。

## 构建与测试

环境要求：JDK 21，Gradle Wrapper（9.4.1）。放置 `libs/pocket-repose-1.5.4-1.21.1.jar` 后执行：

```powershell
.\gradlew.bat test build --offline --console=plain
```

`check` / `test` 会自动执行 **11 项 JUnit 5 测试**（`InstalledMixinContractTest` 5 项读取真实上游 JAR 与重映射成品校验 intermediary 注入契约、`ScanAccessTest` 6 项执行空区块与坏槽位故障策略）。说明：离线契约与单测不等同于客户端实际 Mixin 应用与世界返程实机验收。

## 整合包当前状态

- 已切换为 `0.1.3-pocket-repose-1.5.4` 以匹配上游 `1.5.4-1.21.1`；自动化构建与 11 项契约/单测全部通过，交接与实机验收记录详见 [HANDOFF.md](HANDOFF.md)。
---

## 🧩 云游四海生态

本项目属于 **[云游四海（PlainCraft）](https://github.com/My-World-Traveling-the-World)** Minecraft 1.21.1 Fabric 开源模组生态：

- 🌏 **[云游四海组织主页](https://github.com/My-World-Traveling-the-World)** — 全生态 44 个公开模组/组件索引与世界生成架构总览
- 🔌 **[PlainCraft-Worldgen-API](https://github.com/My-World-Traveling-the-World/PlainCraft-Worldgen-API)** — 公共世界生成与负载协同前置契约（`roadweaver_api`）
- 🌊 **[Streams-Reflowing](https://github.com/My-World-Traveling-the-World/Streams-Reflowing)** → 🏯 **[PlainCraft-Great-Wall](https://github.com/My-World-Traveling-the-World/PlainCraft-Great-Wall)** → 🛤️ **[Roadweaver-Remastered](https://github.com/My-World-Traveling-the-World/Roadweaver-Remastered)** — 主世界严格串行生成核心三部曲
