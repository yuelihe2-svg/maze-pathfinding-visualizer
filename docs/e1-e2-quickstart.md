# E1/E2 队友接入指南

适用：Huixi（E3 界面与回放）、Boqing（E4 执行与 E5 保存）。E1/E2 实现已在
`dev`，优化 PR #5 已合并。完整字段定义见 [API guide](e1-e2-handoff.md)，
验收与测试依据见 [validation](e1-e2-validation.md)。本页说明如何接入，
不代表 E3–E6 已通过团队验收。E4/E5 的执行与存储服务现已实现，接口与运行
示例见 [E4/E5 接入指南](e4-e5-handoff.md)；下表描述各模块承担的职责。
完整双屏、生成与历史界面也已接通，当前实现及测试见 [E3 接入与验收](e3-handoff.md)。

## 先运行一个完整例子

从仓库根目录执行，要求 JDK 21+。先更新自己的分支到最新 `dev`；如本地有
未提交改动，先提交或妥善保存。新功能从 `dev` 建分支，PR 目标也是 `dev`。

Windows PowerShell：

```powershell
.\mvnw.cmd -B -ntp clean verify
java '-Djava.awt.headless=true' -cp target/maze-visualizer.jar examples/E1E2Quickstart.java
```

macOS / Linux：

```sh
./mvnw -B -ntp clean verify
java -Djava.awt.headless=true -cp target/maze-visualizer.jar examples/E1E2Quickstart.java
```

[E1E2Quickstart.java](../examples/E1E2Quickstart.java) 使用 Java 源文件启动方式，
无需安装其他工具，也不修改应用入口。输出应包含：BFS `4 moves / cost 16`、
A* `6 moves / cost 6`，最后一行是 `All E1/E2 handoff examples passed.`。
内置检查失败会以非零状态退出；CI 在 Java 21/25 上同时运行这个示例。

## 按模块接入

| 模块 | 入口 | 需要持有的状态 | 该模块职责 |
| --- | --- | --- | --- |
| E3 | `GridModel`、`MazeGenerator.generate`、示例的 `Replay.tick` | EDT 上的编辑模型、两个回放游标、一个 Timer | 尺寸/生成控件、绘制、Play/Pause/Step/Speed/Reset |
| E4 | `Algorithm.search(snapshot, options)` | 每次会话的新取消标记、session ID、两个 Future | 最多两个搜索线程、有界队列、拒绝/异常处理、预设批量任务 |
| E5 | `copyWalls`、`copyTerrainCosts`、完整快照构造器 | 地图版本、会话及两个结果 | JDBC 编解码、事务、历史查询、回滚与重启恢复 |

### E3：地图与双面板

1. `GridModel` 限定在 EDT；工作线程只接收 `GridSnapshot`。生成较大地图也应
   放到后台，完成后在 EDT 用 `new GridModel(generated)` 替换编辑模型。
2. 一次比较只调用一次 `editor.snapshot()`，把同一个对象交给两个不同算法。
   所有 `search` 都是同步调用；放到 E4 的工作线程，不要在 EDT 直接调用。
3. 可先用 `SampleMaps.presets()` 开发界面，不必等待数据库。加权示例中两侧
   回放长度不同，无路径示例用于验证 NO_PATH 的显示。
4. 两侧结果齐备且 session ID 仍匹配后，在 EDT 创建两个独立 `Replay`。
   一个 Swing Timer 的每个 tick 调用两侧各一次 `tick()` 后重绘；已经完成的
   一侧保持原状。示例中的 while 循环只是无界面演示，不能搬进 EDT 做动画。
5. Pause 停止 Timer；Step 在暂停状态调用一次共享 tick；Speed 改 Timer 延迟；
   Reset 停止 Timer 并用原快照/结果重建两个游标。最终路径在该侧播放结束后显示。
6. 每一步先移除 `processed`、加入 visited，再加入 `frontierAdded`，最后覆盖
   `distanceUpdates` 的前驱、代价与步数。已有 frontier 成员也可能有更便宜的更新，
   **不能仅处理新加入 frontier 的格子**。

示例的 `Replay` 是独立示范类，不是已交付的生产播放组件。迁移到 UI 时由
Huixi 决定组件结构；现有静态绘制参考 [GridPanel](../src/main/java/edu/nyu/cs6103/maze/ui/GridPanel.java)。

### E4：取消、旧回调和异常

每次会话创建新的 `AtomicBoolean cancelled`，两次搜索共用它：

```java
AtomicBoolean cancelled = new AtomicBoolean();
SearchOptions options = new SearchOptions(true, cancelled::get);
// On a worker, for each selected algorithm:
SearchResult result = algorithm.search(snapshot, options);
// On cancel (also cancel the Futures):
cancelled.set(true);
```

取消顺序：**先递增当前 session ID → 停止 Timer → 设置取消标记并取消 Future →
清空旧结果 → 启动新会话**。回调回到 EDT 后必须先比较 captured session ID 与当前值，
不匹配直接丢弃，包括错误回调。不要把旧取消标记重新设为 false 后复用。

现有 [VisualizerPanel](../src/main/java/edu/nyu/cs6103/maze/ui/VisualizerPanel.java)
调用 `ExperimentService` 完成有界执行和旧搜索回调过滤，`HistoryService` 负责数据库工作。
`MazeFrame` 现在只负责宿主窗口，旧版 `clearSearch` / `runSearch` 已不再存在。
`Future.cancel(true)` 后 `get()` 可能抛 `CancellationException`，
不保证仍能拿到搜索内部产生的部分结果。

批量运行用 `new SearchOptions(false, cancelled::get)`，不保留回放。
不要用会在队列满时让 EDT 执行搜索的拒绝策略。队列满、取消、输入错误、工作线程
异常应分别处理；操作异常可转成 `SearchResult.error(algorithm, message)`，不能标成
NO_PATH。线程中断会触发 CANCELLED，搜索不会清除中断状态。

### E5：无损保存与恢复

示例末尾展示构造器恢复；数组只是待编码的数据，**示例不写数据库**。

| 保存对象 | 应保存的信息 |
| --- | --- |
| 地图版本 | rows/columns、完整 walls 和 terrain costs、start/goal |
| 可选生成信息 | 全部 GenerationSettings 字段、生成器版本；编辑后允许为空 |
| 比较会话 | 地图版本引用、左右算法及位置、时间/会话元数据 |
| 每侧结果 | 算法与实现版本、outcome、可空 moves/cost、explored、elapsedNanos、路径、可空 errorMessage |

`costAt` 的 0=wall 表示法会丢失墙下面的地形，不能作为无损保存格式。
只存 seed 也不足以还原已经编辑的地图。使用五参数 `GridSnapshot` 构造器读回，
它会验证尺寸、地形和端点；无生成信息传 `null`。保存生成版本和搜索版本时分别用
`GenerationSettings.IMPLEMENTATION_VERSION` 与 `result.implementationVersion()`。

一次保存必须把地图版本、会话、两侧结果放在同一事务中；失败则整体回滚，历史记录
不得被下一次运行覆盖。NO_PATH/CANCELLED/ERROR 的 moves/cost 存 NULL，不要写 0。
轨迹只在内存中；历史数据没有 steps 时不要伪造回放。若需历史重播，应显式重新运行并
标识新运行。`SearchResult` 的构造器允许空 steps，恢复后可直接展示已保存的最终结果。

## 接口联调检查清单

- 生成 → 编辑 → 双算法共用快照；后续编辑不影响旧快照。
- BFS 与 A* 的加权示例有不同 moves/cost；显示两项，不把 cost 当作 moves。
- 两侧长度不同仍同步暂停/单步；结束侧保持不动，Reset 重建双方状态。
- 快速 Run/Edit/Reset 后，旧结果与旧错误都不能覆盖新会话。
- NO_PATH 与 CANCELLED 显示不同；起终点重合是成功的 0 moves / cost 0。
- 保存并重启恢复后墙、隐藏代价、端点和可选设置一致；模拟失败不留下半条会话。

这些是 E3–E6 后续验收点，不是本示例已完成的 GUI、并发与数据库测试。

## 多途经点扩展

第一阶段已新增独立的 `RouteRequest` / `RoutePlanner` / `RouteResult`，支持最多
8 个有序途经点、Dijkstra/A*、分段轨迹、整条路线指标和取消。调用示例、分段
计费规则及界面/执行/存储接入约定见 [多途经点指南](ordered-waypoints.md)。
该 API 已接入 Route planning 页签和有界后台执行。路线保存、自动优化访问顺序
以及路线动画留待后续阶段，现有双算法回放功能不受影响。
