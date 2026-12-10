# 多途经点规划：算法与桌面接入指南

第一阶段提供 `planning` 包和可运行示例；第二阶段接通 Route planning 页签和
现有有界线程池。按指定顺序逐段计算最低成本路线，支持编辑途经点和查看分段路径。
路线结果暂存于当前会话，不写入原有双算法比较历史；不自动调整访问顺序。

## 桌面操作

1. 在 Comparison 中编辑地图、起终点，或载入 Weighted detour 预设；切换到 **Route planning**。
2. 点击开放格子添加编号途经点，最多 8 个。拖动不会连续添加；也可以输入从 0 开始的
   Row/Column 并点击 **Add**，完全使用键盘操作。
3. 列表选择一个点后，使用 **Move up/down** 改变访问顺序；修改坐标并点
   **Move selected** 移动它。**Remove**/Delete 删除选中点，**Clear points** 清空。
4. 选择 A* 或 Dijkstra，点击 **Plan route**。无途经点时直接规划 S → G。
5. 成功后显示总步数、总成本以及每段的起终点、状态和成本。路线颜色对应分段；
   选择表格的一行仅显示该段，**Show all segments** 恢复全图。重叠路线可以逐段检查。
   重复位置显示“编号+”，悬停和列表可以查看所有编号；小格子不强行显示文字。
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

界面已由 `WaypointPanel` 提供有序途经点列表、地图标记和分段路径颜色。失败提示用
`failedSegmentIndex` 查出具体起终点；不可达时展示已完成段的诊断信息，
但不能将它们标记成完整路线。取消时界面清空路线结果，保留地图和途经点以便重试。

`ExperimentService.startRoute(request, listener)` 在现有两个搜索工作线程中执行整个任务，
不为每段创建线程池。路线采用 metrics-only 搜索，显示最终分段路径而不是搜索动画。
`RouteUpdate` 区分 RUNNING、FINISHED、CANCELLED、ERROR；FINISHED 内的 RouteResult
仍可能为 NO_PATH。同一个 service 的 `invalidate/cancel/close` 覆盖普通搜索和路线，
所有回调在交付时检查当前会话。新任务/编辑/取消使已排队的旧成功或错误回调失效。
取消即使发生在计算完成但 EDT 尚未接收结果之间，也不会再展示旧成功结果。
规划器会检查线程中断和取消标记，并在每段搜索返回时再检查一次；取消一旦被观察到，
本次调用不会恢复成功。取消是协作式的，返回之后才发生的取消由执行层 session guard 处理。
取消 supplier 必须快速、线程安全且不抛异常；非法请求直接抛异常，不伪装成 NO_PATH。

现有数据库保存的是双算法 comparison，不能把 RouteResult 假装成一个旧 comparison。
后续存储需要独立保存有序途经点、规划版本、分段结果及完整成功指标，并增加迁移和事务测试。
本阶段不写数据库，不宣称新路线已经能在桌面保存或动画重播。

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
这些是实际 Swing 组件测试，不替代原生 Windows 鼠标/键盘验收；本轮未操作用户桌面。

自动优化访问顺序、路线动画与持久化属于后续阶段。此次不修改 proposal 中原有必做项。
