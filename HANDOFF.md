# Pocket Repose 补丁交接台账

## 2026-11-21：行为变更，适配1.5.4

### 一、改了什么

从用户桌面错误报告确认首个致命异常：旧0.1.2在1.5.4查找已删除方法，
导致客户端初始化失败。0.1.3删除旧周期扫描注入，改为两条实际按需查箱路径的
六个必需Redirect；延续非阻塞读区块、空区块和坏槽位保护，并精确限定上游版本。
按需保护覆盖玩家和生物返程，不改上游匹配、传送算法。
旧补丁无限定版本是本次漂移能进入客户端的原因之一。

### 二、我验证了什么（附变异）

已用实际1.5.4安装件字节码核对事件追踪、每20tick玩家背包扫描，
及两条按需容器查找的阻塞区块/读槽位调用。
`test build --offline --daemon --console=plain --dependency-verification=off`：
11项，失败/错误/跳过0，BUILD SUCCESSFUL。
成品检查读取真实intermediary注入点、调用次数、处理器签名、注册清单和版本限制。
六项故障策略测试实际触发空区块、坏槽位及下一槽正常读取。
以下五组逐组修改生产代码跑完整测试，每组均11项中1失败，非编译失败；
每组随后 `git checkout -- <file>`，最终恢复构建11项全绿。

| 负控 | 故意改坏 | 实际报错的守卫 |
| --- | --- | --- |
| M1 | 生物路径目标改回已删除的scanContainerForSuitcases | mobReturnHasThreeRequiredMappedRedirects |
| M2 | getChunkNow改回阻塞getChunk | productionChunkAdapterNeverCallsBlockingGetChunk |
| M3 | null区块直接交给reader | absentChunkDoesNotDereferenceReader |
| M4 | 坏槽位异常重新抛出 | brokenSlotReportsExactFailureAndFollowingSlotStillWorks |
| M5 | 上游版本约束改成* | packagedMetadataPinsVerifiedUpstreamAndRegistersBothMixins |

已于10:52替换WAYFARING旧补丁：新件SHA
`8c5eeec11c1740e4142f0f351186889cbdc252d00912a9886d954093e0f0ea0c`，
旧件备份SHA `78351f4223435a4e9aa4550a1f91e5d1b34cb92270d273171319caf18ef0b3bf`。
部署前无Minecraft进程；安装后独立重读SHA，旧件不再启用，533个jar保持。
主模组SHA不变，未操作配置、存档及跟随更新目录。
真实Loader0.19.3再次解析、求解786项，和上一轮相比只有本补丁版本变化。
证据：[docs/compatibility-20261121.json](docs/compatibility-20261121.json)。
原始日志、五组变异及备份在工作区 `build/pocket-repose-compat-20261121`。

### 三、我没能验证什么

未启动完整整合包；未验证主菜单、玩家/生物返程、异步加载期间重试和跨模组容器现场。
ASM成品契约不是实际Mixin应用；不能据此宣称整合包全部兼容。
道路1772、河流77、长城993是上一轮结果，本补丁不改这三工程，未重复跑或虚增数量。

### 四、遗留半截的东西

源码、回归、五组负控和部署已完成；客户端主菜单及世界返程验收仍待用户重启。
本工程已推送本机E盘备份origin/main；道路仓沿用远程限制，未重试已拒绝的外部push。
测试直接读取的上游/成品jar同时登记为Gradle输入，避免只变jar而测试被判为无需重跑。

### 五、下一轮先做什么

重启客户端；若有新错误按新的首个异常继续处理。
能进主菜单后验证玩家/生物返程及配置、存档、手提箱物品保留。

### 六、踩到的坑

仅元数据解析成功查不出第三方方法被删除；必须对真实成品核对注入点。
Java21在中文目录会误读Gradle测试参数文件，采用ASCII URI类路径清单修复，
不能把ClassNotFound错误当作零测试成功。Redirect.at是单个注解，不能按数组解析。
