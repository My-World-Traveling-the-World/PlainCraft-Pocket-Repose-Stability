# PlainCraft Pocket Repose Stability

Minecraft 1.21.1 上 Pocket Repose **1.5.4-1.21.1 专用**兼容补丁。

0.1.2 只适用于旧版1.3.2；它把不存在的 `scanContainerForSuitcases` 作为必需注入点，
在1.5.4启动时导致崩溃。不能改成 `require=0` 隐藏故障，也不能放宽依赖后宣称兼容。

0.1.3 跟随新版的事件式掉落物追踪，不再注入旧周期扫描。保留并迁移两项保护：

- 生物返程 `PocketRepose.findSuitcaseAndTeleportMob` 和玩家查找
  `SuitcaseFinder.findContainer` 都用 `getChunkNow`，尚未就绪的区块本次跳过。
- 两条路径均跳过读取异常的容器槽位，保留正常槽位和匹配、传送算法。
  跳过未就绪区块及异常槽位分别累计并输出限频中文日志。

未就绪区块内的手提箱本次可能找不到，加载完成后可重试；不会为查找主动生成或等待区块。
不改配置、存档格式、手提箱物品、建筑或战利品内容。旧版已删除的全世界周期扫描
由上游事件追踪替代，不重新引入128格扫描限制。

本地构建需要 `libs/pocket-repose-1.5.4-1.21.1.jar`（不入库）：
SHA-256 `a399906910920a31a74adc1f89c6bfeaed365213ee6f6f3353919711c2fc0d32`。
使用JDK21及本机Gradle9.4.1执行 `test build --offline --daemon --console=plain`。
`check` 自动执行11项测试，其中5项读取实际上游/最终重映射成品，6项执行故障策略。
这些测试不等于客户端实际Mixin应用或世界返程验收，详见 [HANDOFF.md](HANDOFF.md)。
