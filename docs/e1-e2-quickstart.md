# E1/E2 teammate integration guide

For Huixi (E3 interface and playback) and Boqing (E4 execution and E5 persistence).
The E1/E2 implementation is on `dev`, and optimization PR #5 has been merged.
See the [API guide](e1-e2-handoff.md) for complete field definitions and
[validation evidence](e1-e2-validation.md) for acceptance criteria and tests.
This page explains integration; it does not establish team acceptance of E3-E6.
The E4/E5 execution and storage services are implemented; see the
[E4/E5 integration guide](e4-e5-handoff.md) for interfaces and runnable examples.
The table below describes each module's responsibilities. The complete dual-grid,
generation and history interface is also integrated; see
[E3 implementation and acceptance](e3-handoff.md) for its current code and tests.

## Run a complete example first

Run these commands from the repository root with JDK 21 or later. Update your
branch to the latest `dev` first; commit or safely save any local changes before
updating. Create feature branches from `dev` and target their PRs at `dev`.

Windows PowerShell:

```powershell
.\mvnw.cmd -B -ntp clean verify
java '-Djava.awt.headless=true' -cp target/maze-visualizer.jar examples/E1E2Quickstart.java
```

macOS / Linux:

```sh
./mvnw -B -ntp clean verify
java -Djava.awt.headless=true -cp target/maze-visualizer.jar examples/E1E2Quickstart.java
```

[E1E2Quickstart.java](../examples/E1E2Quickstart.java) uses Java's source-file
launcher, requires no additional tools, and leaves the application entry point
unchanged. The output should include BFS `4 moves / cost 16`, A* `6 moves / cost 6`,
and the final line `All E1/E2 handoff examples passed.`. A failed built-in check
exits with a nonzero status. CI runs this example on both Java 21 and Java 25.

## Integrate by module

| Module | Entry points | State to maintain | Responsibilities |
| --- | --- | --- | --- |
| E3 | `GridModel`, `MazeGenerator.generate`, the example's `Replay.tick` | Editor model on the EDT, two replay cursors, one Timer | Size/generation controls, rendering, Play/Pause/Step/Speed/Reset |
| E4 | `Algorithm.search(snapshot, options)` | A new cancellation flag, session ID and two Futures for each session | At most two search threads, a bounded queue, rejection/error handling, preset batches |
| E5 | `copyWalls`, `copyTerrainCosts`, the complete snapshot constructor | Map versions, sessions and both results | JDBC encoding/decoding, transactions, history queries, rollback and recovery after restart |

### E3: maps and dual panels

1. Confine `GridModel` to the EDT; workers receive only `GridSnapshot`. Generate
   larger maps in the background, then replace the editor model on the EDT with
   `new GridModel(generated)`.
2. Call `editor.snapshot()` once per comparison and pass that same object to two
   distinct algorithms. All `search` calls are synchronous: run them on E4's
   workers rather than directly on the EDT.
3. Use `SampleMaps.presets()` to develop the interface before database integration.
   The weighted example has unequal replay lengths; the unreachable example
   checks the presentation of NO_PATH.
4. Once both results are ready and the session ID still matches, create two
   independent `Replay` instances on the EDT. Each tick of one Swing Timer calls
   `tick()` once per side and then repaints. A completed side stays unchanged.
   The example's while loop is only a headless demonstration; do not use it on
   the EDT to animate playback.
5. Pause stops the Timer. Step performs one shared tick while paused. Speed
   changes the Timer delay. Reset stops the Timer and rebuilds both cursors from
   the original snapshot/results. Show a side's final path when its replay ends.
6. For each step, remove `processed` from the frontier and add it to visited,
   add `frontierAdded`, then apply `distanceUpdates` to overwrite predecessors,
   costs and move counts. Existing frontier members can also receive cheaper
   routes: **do not process only newly added frontier cells**.

The example's `Replay` is a standalone demonstration class, separate from the
production playback component. Huixi owns its UI integration and component
structure. See [GridPanel](../src/main/java/edu/nyu/cs6103/maze/ui/GridPanel.java)
for map rendering.

### E4: cancellation, stale callbacks and errors

Create a new `AtomicBoolean cancelled` for each session and share it between
both searches:

```java
AtomicBoolean cancelled = new AtomicBoolean();
SearchOptions options = new SearchOptions(true, cancelled::get);
// On a worker, for each selected algorithm:
SearchResult result = algorithm.search(snapshot, options);
// On cancel (also cancel the Futures):
cancelled.set(true);
```

Cancellation order: **increment the current session ID, stop the Timer, set the
cancellation flag and cancel the Futures, clear the old results, then start a
new session**. When callbacks reach the EDT, compare the captured session ID
with the current value first. Discard mismatches, including error callbacks.
Never reset an old cancellation flag to false and reuse it.

The original starter's `MazeFrame.clearSearch` / `runSearch` example illustrated
SwingWorker and stale-callback filtering, before the complete bounded execution
service for two searches was integrated. See the current
[ExperimentService](../src/main/java/edu/nyu/cs6103/maze/execution/ExperimentService.java)
for that service. After `Future.cancel(true)`, `get()` may throw
`CancellationException`; partial results produced inside a search are not
guaranteed to remain available.

For batch runs, use `new SearchOptions(false, cancelled::get)` to omit replay
traces. Avoid rejection policies that execute a search on the EDT when the queue
is full. Handle a full queue, cancellation, invalid input and worker failures
separately. Operational failures can become
`SearchResult.error(algorithm, message)` and must not be labeled NO_PATH. Thread
interruption produces CANCELLED; the search does not clear the interrupt status.

### E5: lossless persistence and restoration

The end of the example demonstrates constructor-based restoration. The arrays
are data to encode; **the example does not write to a database**.

| Stored object | Information to preserve |
| --- | --- |
| Map version | rows/columns, complete walls and terrain costs, start/goal |
| Optional generation metadata | Every GenerationSettings field and the generator version; may be absent after editing |
| Comparison session | Map-version reference, left/right algorithms and positions, timestamps/session metadata |
| Each side's result | Algorithm and implementation version, outcome, nullable moves/cost, explored, elapsedNanos, path, nullable errorMessage |

The `costAt` representation, where 0 means wall, loses the terrain beneath walls
and cannot serve as a lossless storage format. A seed alone cannot restore an
edited map either. Read maps back with the five-argument `GridSnapshot`
constructor, which validates dimensions, terrain and endpoints. Pass `null` when
generation metadata is absent. Store generator and search versions using
`GenerationSettings.IMPLEMENTATION_VERSION` and `result.implementationVersion()`,
respectively.

Save the map version, session and both results in one transaction; roll back the
whole transaction on failure. Later runs must not overwrite history. Store
NO_PATH/CANCELLED/ERROR moves/cost as NULL rather than 0. Traces stay in memory:
do not invent replay steps for historical data without them. To replay a saved
map, explicitly rerun it and identify the new run. The `SearchResult` constructor
allows empty steps, so restored results can display their saved final state.

## Integration checklist

- Generate, edit, then share one snapshot between both algorithms; later edits
  must not change the earlier snapshot.
- BFS and A* have different moves/cost on the weighted example. Display both
  metrics and keep cost distinct from move count.
- Unequal replay lengths still support synchronized pause/step. A completed side
  stays fixed, and Reset rebuilds both sides.
- After rapid Run/Edit/Reset actions, stale results and stale errors must not
  overwrite the new session.
- Distinguish NO_PATH from CANCELLED. Coincident start and goal is a successful
  result with 0 moves / cost 0.
- Save, restart and restore the exact walls, hidden terrain costs, endpoints and
  optional settings. An injected failure must leave no partial session.

These are E3-E6 acceptance checkpoints, not evidence that this example itself
has completed GUI, concurrency or database testing.
