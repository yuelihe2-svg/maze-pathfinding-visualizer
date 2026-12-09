# Presentation outline and demonstration script

Use the same candidate ZIP and full revision for the entire rehearsal. Speaker
assignments below follow the proposal; each member should confirm and explain
their actual contribution before presenting. This is prepared material, not a
claim that a rehearsal or member review has already occurred.

## Six-slide outline

1. **Problem and result.** Fewer steps can cost more. Show the weighted-detour
   preset with BFS at 4 moves/cost 16 and A* at 6 moves/cost 6. The application
   compares search decisions, not just the final line on a maze.
2. **Weighted model and algorithms — Yueli.** Four-neighbor grids up to 51×51,
   entry costs 1/3/5, immutable snapshots and seeded generation. BFS minimizes
   moves, DFS finds a valid route, Dijkstra/A* minimize cost. A* uses Manhattan
   distance times the map's minimum traversable terrain cost.
3. **Synchronized exploration — Huixi.** One map snapshot, two independent traces,
   one playback clock. Show frontier, explored cells, final route and counters.
   Explain shared pause/step/speed and a panel that finishes first.
4. **Execution lifecycle — Boqing.** Two workers and a bounded queue; cooperative
   cancellation plus delivery-time session checks. A cancelled or old task cannot
   overwrite a newer comparison. Show the 12-row preset batch, then the configured
   size/seed/terrain sweep and grouped statistics. Use the reproducible example
   in [the experiment guide](batch-experiments.md) to discuss cost versus moves;
   demonstrate Randomize seeds and CSV export.
5. **Durable experiments — Boqing.** A transaction saves a map version, comparison
   and both runs. History stores paths/metrics/versions, not replay traces. Loading
   restores recorded facts; rerunning creates fresh traces and a new history row.
6. **Evidence and delivery — shared.** 254 tests, independent path/optimum checks,
   controlled cancellation, SQL/runtime rollback, real JVM restart checks,
   component interaction tests and extracted-source builds. Identify the candidate
   revision and distinguish completed automation from pending native/team checks.

## Architecture figure

```mermaid
flowchart LR
    UI[Editor and controls on EDT] --> Snapshot[Immutable GridSnapshot]
    Snapshot --> Workers[ExperimentService: two workers]
    Workers --> Results[Two SearchResults and traces]
    Results --> Playback[One timer and two replay cursors]
    Playback --> Views[Left and right grid overlays]
    Results --> History[HistoryService: database worker]
    History --> DB[(SQLite map / comparison / runs)]
    DB --> Restore[Recorded map, paths, metrics and versions]
    Restore --> UI
```

## Eight-minute demo

Launch `java -jar maze-visualizer.jar --database data/presentation.db` from the
extracted distribution. The file is created on first use. Keep it for the restart
step; do not delete it between launches.

| Time | Action | Expected visible outcome |
| --- | --- | --- |
| 0:00–0:45 | Load preset **Weighted detour**; choose BFS and ASTAR; Compare. | Same 3×5 map on both sides, both ready before playback. |
| 0:45–1:45 | Step twice, Play, Pause; change speed; Show result. | Both unfinished cursors advance together. A* finishes after fewer processed cells; its completed state stays visible. BFS: 4 moves/cost 16; A*: 6 moves/cost 6. |
| 1:45–2:30 | Reset replay, then paint a grass/mud cell on either grid. Compare again. | Both old overlays clear; the two views share the edit and recompute. |
| 2:30–3:15 | Select Dijkstra and A*; Compare and Show result. | Both minimize cost on the same edited map; explored counts may differ. Do not promise identical paths when multiple optima exist. |
| 3:15–4:15 | Name the result **Presentation comparison**, Save comparison; open Saved comparisons. | New row with both outcomes, map version and timestamps; selected details show versions and all metrics. |
| 4:15–5:15 | Close and launch with the same database argument. Load selected. | Same map, paths and metrics; replay disabled because historical traces are not stored. |
| 5:15–6:00 | Rerun selected, Show result, Save comparison. | New comparison row; original values unchanged; unchanged map reuses its version. |
| 6:00–6:45 | Generate 19×25, seed 2026, probability 0.15, weighted terrain. Generate again. | Same settings reproduce the same walls and terrain. |
| 6:45–7:30 | Run preset batch; demonstrate the Cancel work control and completed rows. | Twelve rows on completion; batch results do not appear in saved history. Fast presets may finish before a manual click; show controlled cancellation test evidence for guaranteed in-flight cancellation. |
| 7:30–8:00 | Load Unreachable, Compare, Show result; identify packaged evidence. | NO_PATH with absent moves/cost, no stuck playback. Show the revision and test/restart logs. |

## Technical questions to prepare

**Why is BFS sometimes more expensive?** Its queue minimizes edge count. Terrain
weights change total entry cost, so a longer route can be cheaper.

**Why is the heuristic valid?** Manhattan distance counts the minimum remaining
four-neighbor moves; multiplying by the minimum terrain cost cannot exceed the
cost of a real remaining route. Costs are positive, and deterministic tie-breaking
makes repeated inputs produce repeatable traces.

**Why two workers if the grids are small?** Responsiveness and lifecycle handling
are the goals. Bounded workers/queues prevent uncontrolled task growth. Search time
excludes replay and database operations; a small demo is not a rigorous benchmark.

**Why not just interrupt a thread?** A completion can already be queued for the
EDT, and a worker can return after interruption. Session identity is rechecked at
delivery; view revisions also guard loads, generation and save notifications.

**What does synchronization mean?** One tick processes one event per unfinished
side. It is a comparison of exploration order, not a claim that one event requires
the same wall-clock computation time in both algorithms.

**What happens when saving fails?** A single transaction rolls back all new map,
comparison and run rows; committed history stays intact. The GUI retains the current
comparison for retry and displays a storage error separately from NO_PATH.

**Why not store replay traces?** Core history preserves reproducible inputs and
recorded results. Explicit reruns produce current-code traces and new records,
while old algorithm versions and measured outcomes remain unchanged.

**What is still outside the evidence?** Native desktop clicks, Windows execution,
peer reviews and final member sign-off must be recorded when actually performed.
Component tests and rendered previews do not stand in for those human checks.
