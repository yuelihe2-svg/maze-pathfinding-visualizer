# 多途经点规划：算法与桌面接入指南

`planning` 包和 Route planning 页签支持手动访问顺序、精确最优访问顺序及逐段搜索回放，
计算在现有有界线程池中执行。可以编辑途经点、比较两种顺序的成本并查看分段路径。
路线结果暂存于当前会话，不写入原有双算法比较历史。

## 桌面操作

1. 在 Comparison 中编辑地图、起终点，或载入 Weighted detour 预设；切换到 **Route planning**。
2. 点击开放格子添加编号途经点，最多 8 个。拖动不会连续添加；也可以输入从 0 开始的
   Row/Column 并点击 **Add**，完全使用键盘操作。
3. 列表选择一个点后，使用 **Move up/down** 改变访问顺序；修改坐标并点
   **Move selected** 移动它。**Remove**/Delete 删除选中点，**Clear points** 清空。
4. 选择 A* 或 Dijkstra，再选择 **Manual order** 或 **Optimize order**，点击 **Plan route**。
   无途经点时直接规划 S → G。优化模式保留原列表，在 **Show** 中切换两种结果。
5. 成功后显示总步数、总成本以及每段的起终点、状态和成本。最终路线统一用蓝线表示；
   选择表格的一行仅显示该段，**Show all segments** 恢复全图。重叠路线可以逐段检查。
   重复位置显示“编号+”，悬停和列表可以查看所有编号；小格子不强行显示文字。
   搜索回放默认停在第 0 步；用 **Play/Step** 查看逐格探索，或 **Show result** 跳到末尾。
6. **Cancel route** 取消当前规划。取消/错误不会显示成功路线的总成本，仍可重试。
   不可达时列出失败段，已完成段只作为诊断显示，后续段标为 NOT RUN。

途经点修改或地图编辑会取消旧任务并清空路线结果。普通地形/端点编辑保留仍然合法的
途经点，画墙会移除墙上的途经点。生成、清空、加载预设/历史和地图 Undo/Redo 都属于
地图替换，会清空途经点；本阶段途经点编辑没有独立撤销历史。原有地图 Undo/Redo 仍可用。
路线页隐藏不适用的画笔、双算法比较及保存控件，取消按钮在路线页内。
后台批量任务期间禁用途经点编辑和规划；路线计算期间禁用启动批量任务，仍允许编辑来取消旧任务。

## 规则与正确性

- 请求使用一个不可变 `GridSnapshot`，起终点取自快照，最多 8 个有序途经点。
- 仅允许 Dijkstra/A*；继续使用四方向移动、墙和 1/3/5 地形成本。
- 途经点必须在地图内且不是墙；重复位置、与起终点重合的位置允许出现，
  相邻相同目标产生零步、零成本的路段。
- 路线依次完成 `S → A → B → G`。允许提前经过后续目标，但不会因此跳过
  它在有序列表中的任务。例如先经过 B 才到 A，仍需从 A 返回 B。
- 允许重复经过普通格子，每次重新进入都收费。拼接时只去掉每段第一个格子，
  因此连接处不会重复计步或收费，最初的起点不收费。
- 地图静态、顺序固定、没有跨段资源限制时，每段的起终点都已确定。
  任意可行完整路线的每段成本不低于该段最短路成本，故逐段最优成本之和
  就是整个有序任务的最低成本。允许不同算法在等成本路径中选不同的路线。

## 运行示例

在仓库根目录（JDK 21+），Windows PowerShell：

```powershell
.\mvnw.cmd -B -ntp clean verify
java -cp target/maze-visualizer.jar examples/OrderedWaypoints.java
```

macOS/Linux 使用 `./mvnw -B -ntp clean verify`，Java 命令相同。
示例期望 Dijkstra 和 A* 均得到 3 段、6 步、成本 6；同时验证取消和第二段不可达。
打包器和 CI 会运行这个例子，将输出保存为 `validation/ordered-waypoints.log`。

## 调用接口

```java
var request = new RouteRequest(snapshot, List.of(a, b), Algorithm.ASTAR);
var cancelled = new AtomicBoolean(false);
// 在后台工作线程执行；该方法同步计算，不自行创建线程。
var result = new RoutePlanner().plan(request,
        new SearchOptions(true, cancelled::get));
```

| 接口 | 语义 |
| --- | --- |
| `RouteRequest.map()/waypoints()/algorithm()` | 不可变请求；途经点列表已复制 |
| `segmentCount()/segmentStart(i)/segmentGoal(i)` | 按顺序描述每段，索引从 0 开始 |
| `segmentSnapshot(i)` | 地形不变、端点替换后的快照，供分段绘图或独立验证 |
| `RouteResult.outcome()` | 整个任务是否完成；无路和取消互相区分 |
| `path()/pathLength()/pathCost()` | 仅完整成功时有整条路径和指标；失败时空列表/OptionalInt.empty |
| `segments()` | 实际尝试的分段 SearchResult；首次失败后不再计算后续路段 |
| `failedSegmentIndex()` | 未成功路段的 0-based 索引，成功时为空；界面显示时加 1 |
| `totalExploredCells()` | 分段探索数之和，跨段重复探索会再次计数，不是全图唯一格子数 |
| `searchElapsedNanos()` | 各段算法计算时间之和，不包含复制快照或拼接路线的时间 |
| `implementationVersion()` | 路线规划协议版本；各段仍保留算法实现版本 |

`captureTrace=false` 时各段不保存 steps，但成功路线和确定性指标一致。
每段 steps 的序号和距离从该段起点重新开始，不能直接把不同段的 steps
拼起来传给现有双算法回放器。每段边界应重置该段的 frontier、距离和前驱。

## 界面与执行/存储接入

界面已由 `WaypointPanel` 提供有序途经点列表、地图标记和分段路径查看。失败提示用
`failedSegmentIndex` 查出具体起终点；不可达时展示已完成段的诊断信息，
但不能将它们标记成完整路线。取消时界面清空路线结果，保留地图和途经点以便重试。

`ExperimentService.startRoute(request, listener)` 在现有两个搜索工作线程中执行整个任务，
不为每段创建线程池。旧接口继续提供 metrics-only 搜索；桌面界面使用
`startRoute(request, optimize, true, listener)` 记录实际搜索步骤并提供回放。
`RouteUpdate` 区分 RUNNING、FINISHED、CANCELLED、ERROR；FINISHED 内的 RouteResult
仍可能为 NO_PATH。同一个 service 的 `invalidate/cancel/close` 覆盖普通搜索和路线，
所有回调在交付时检查当前会话。新任务/编辑/取消使已排队的旧成功或错误回调失效。
取消即使发生在计算完成但 EDT 尚未接收结果之间，也不会再展示旧成功结果。
规划器会检查线程中断和取消标记，并在每段搜索返回时再检查一次；取消一旦被观察到，
本次调用不会恢复成功。取消是协作式的，返回之后才发生的取消由执行层 session guard 处理。
取消 supplier 必须快速、线程安全且不抛异常；非法请求直接抛异常，不伪装成 NO_PATH。

现有数据库保存的是双算法 comparison，不能把 RouteResult 假装成一个旧 comparison。
后续存储需要独立保存有序途经点、规划版本、分段结果及完整成功指标，并增加迁移和事务测试。
本阶段不写数据库；路线结果仍不能通过旧的 Save comparison 保存。

## 验证

`RoutePlannerTest` 提供 20 项测试：零途经点兼容、已知加权最短路、连接点成本、
重复访问和零长度路段、不可达前段/后段、取消与中断、不可变性、非法输入、
51×51/8 个途经点、轨迹与无轨迹一致、确定性以及共享实例并发隔离。
其中随机检查使用 80 张固定随机种子的加权地图，同时验证两个算法；独立 oracle
在“格子 × 有序目标进度”的状态空间做重复松弛，不调用生产搜索器、不使用分段搜索。
它检查整条路线的最优成本；另行检查相邻格子、墙、途经点顺序和成本累加。

`RouteExecutionTest` 增加 6 项测试：同一有界线程池、后台执行、取消与重试、旧回调、
关闭、批量冲突和任务替换。`WaypointPanelTest` 增加 9 项 EDT 组件测试，覆盖点击/
坐标输入、调序、移动、删除、分段展示、地图替换、不可达、取消、错误恢复和 51×51 布局。
测试渲染了正常路线、不可达路线及 1000×680 下的大地图，发布包包含这些图片。
这些是实际 Swing 组件测试；原生 Windows 鼠标/键盘验收另见下方记录。

## 自动优化访问顺序

在同一个 **Route planning** 标签页选择 **Order → Optimize order**，然后 **Plan route**。
程序保持 S/G 不变，计算所有途经点的最低通行成本访问顺序。原列表和地图编号不会改写；
例如原列表 `#1=(0,3), #2=(0,1)` 的优化结果会显示 `S → #2 → #1 → G`。
**Show → Original order / Optimized order** 切换路线、分段表和访问顺序。
底部始终保留两种总成本和节省值；两者相同时明确显示原顺序已经最优。
切回 **Manual order** 会清除旧结果，重新规划严格使用当前列表顺序。

“原顺序成本”是按用户列表顺序，逐段走最省成本路径的总和；“优化后成本”是允许调整
途经点次序后的最低总和。它们不是直线距离、耗时或探索格子数。每次进入一个格子都计入
其地形成本（1/3/5），初始 S 免费，段与段连接点不重复扣费，走回某格会再次计费。
Weighted detour 预设加上上述两点时，原顺序成本 **10**，优化后 **6**，节省 **4**。

```java
var comparison = new RouteOptimizer().optimize(request, SearchOptions.metricsOnly());
if (comparison.outcome() == SearchOutcome.FOUND) {
    RouteResult before = comparison.original().orElseThrow();
    RouteResult after = comparison.optimized().orElseThrow();
    List<Integer> order = comparison.waypointOrder(); // 原列表的 0-based 索引
    int saved = comparison.savings().orElseThrow();
}
```

可运行示例：`java -cp target/maze-visualizer.jar examples/OptimizedWaypoints.java`。
只需要结果时调用 `ExperimentService.startRoute(request, true, listener)`；旧的双参数接口继续
执行手动顺序模式。`RouteUpdate.request()` 保留原请求，`result()` 是当前默认展示的
优化路线（NO_PATH 时是原顺序诊断），`optimization()` 提供两条路线和索引排列。
普通手动模式的 `optimization()` 为空。所有计算复用原有两个工作线程，不阻塞 EDT。

算法先缓存地点之间的最短路成本，再用子集动态规划（Held–Karp）求精确最优顺序，
最后重建分段路线。地点之间成本按**有向矩阵**存储：进入格子的费用使反向成本可能不同。
除最多 O(n²) 次最短路搜索外，DP 时间 O(n²·2ⁿ)、空间 O(n·2ⁿ)，n ≤ 8。
相同成本按原索引字典序决胜；重复坐标仍有独立身份，可产生零长度路段。
和手动模式一样，路段途中允许经过其他途经点；顺序描述各段的目标，不禁止偶然提前经过。

不可达时不显示虚构的节省值，只保留原顺序失败诊断。在当前四方向、可双向通行地图中，
调换顺序不能连接原本不连通的区域。取消会丢弃两种总指标，保留输入以便重试。
修改点、切换模式、编辑/替换地图、关闭窗口均使旧回调失效。

优化扩展增加 13 项自动测试：8 项算法测试、3 项执行测试、2 项界面测试。
独立验证使用 Floyd–Warshall 加全部排列枚举，在 50 张固定种子加权地图上对比 A* 和
Dijkstra 的最优成本及确定性顺序；覆盖非对称费用、重复坐标、0/1/8 个点、51×51、
不可达、线程中断和每个已观察的取消检查点。界面测试验证原列表不变、两条路线切换、
手动模式兼容、地图编辑失效、无路和已最优提示，并渲染正常及最小窗口布局。

## 原生桌面验收记录

2026-12-09（America/New_York），在用户授权后，使用独立的本地测试数据库检查
PR #12 提交 `8cc44d3`：鼠标添加点、Move up 调序、键盘选择、规划和选择单段路线。
Weighted detour 的正向两点路线为 6 moves / cost 6，反向为 10 moves / cost 10；
调序会清除旧结果。PR #12 随后合并到 dev，合并后 CI 通过。
此记录仅覆盖本扩展的关键交互，不代表全项目 D1–D7 或队友个人验收已完成。

## 与原算法对比页一致的搜索回放

规划完成后，路线默认停在第 0 步，不自动播放。两种模式都支持原 Comparison 页的
**Play/Pause、Step、Reset replay、Show result、Speed（1–100 steps/s）和 Replay 进度条**。
这是已经计算并记录的真实 A*/Dijkstra 搜索过程，不是沿最终路径移动的模拟。

- 每个 Step 处理当前路段的一格；下一步跨到后续路段时，frontier、explored、距离和前驱状态重新初始化。
- 黄色表示 frontier，浅蓝表示 explored，深蓝表示当前段最终路径，边框标记当前处理格。
  之前完成的路段用较细的灰线保留；未搜索的后续路段不会提前画出来。
- 进度标签显示整条路线的累计步骤、当前路段、该段端点和探索状态。S/G 始终标记整条路线端点，黑色编号对应原输入列表。
- 拖动进度条或用键盘调整会暂停；向后跳转会重新构造相应搜索状态。Play 从当前位置继续。
- Show result 跳到最后一个实际搜索步骤；Show all segments 或选择分段表的一行会暂停并切到最终路线概览。
  Reset replay 从第 0 步重来。遇到 NO_PATH，只回放实际尝试过的路段，不虚构后面的搜索或成功总成本。
- 切换原顺序/优化顺序会暂停并重置到相应路线的第 0 步；编辑点、模式或地图会丢弃旧回放。
  离开对应标签页暂停播放；关闭窗口停止计时器。Comparison 页也在离开时暂停。

`RoutePlayback` 和 `ComparisonPlayback` 共用同一个搜索游标实现及 `GridPanel` 图例/颜色，
保证相同 SearchStep 产生相同的探索状态。桌面请求记录两条完整路线的分段轨迹；
用于计算顺序的额外地点间成本查询仍不记录轨迹，避免保存大量不展示的搜索数据。
此回放展示的是**各段寻路搜索**，不是 Held–Karp 优化顺序的 DP 状态表动画。

回放增加 11 项测试：7 项游标/跨段/逐帧/任意跳转/取消生命周期/无路/重复点/最大地图测试，
3 项 EDT 控件与模式切换测试，1 项后台轨迹交付测试。完整测试集为 313 项。
发布包包含 `route-search-replay.png` 和 `route-search-replay-minimum.png` 组件渲染图。
此次未重新操作用户桌面；自动优化与回放的原生桌面验收仍待进行，不能用组件渲染代替。

路线持久化仍属于后续阶段；本扩展不修改 proposal 中原有必做项。

## 成本标注与配色

Comparison 和 Route planning 共用顶部 **Show all costs** 开关。默认只标成本 3/5，
普通格子成本为 1；开启后也显示普通格子的 1。成本放在格子左上角，和中央 S/G、
途经点编号区分。墙不标成本。格子太小时省略文字；带 S/G/途经点的格子需要更大空间，
以免数字与标记重叠，任何尺寸都可以悬停查看准确成本。

普通地形统一使用中性背景，取消原来的草地绿色和泥地棕色。搜索仍使用黄色 frontier、
浅蓝 explored、深蓝 final path；S/G 及黑色途经点编号保留。回放时完成的旧路段为细灰线，
最终路线概览及单段选择用同一种蓝线，通过表格和悬停区分各段。
切换显示成本只影响绘图，不会编辑地图、改变算法结果、取消任务或重置播放进度。
