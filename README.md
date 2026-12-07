# Maze Pathfinding Visualizer

CS6103 Section I, Fall 2026. A Java desktop project for comparing BFS, DFS,
Dijkstra, and A* on editable weighted mazes.

## Current status

This repository contains a runnable Java 21 / Swing foundation: an editable
weighted grid, BFS and Dijkstra, final-route overlays, background search, and
model/search tests. It establishes the first shared contracts; no complete
E1-E6 EPIC is marked finished.

The source of requirements is the [revised proposal](docs/proposal/Maze_Pathfinding_Visualizer_Proposal.pdf).
The supplied PDF is preserved unchanged and is labelled "Revised December 8, 2026".

## Required functionality

- Weighted editor and seeded generation on grids up to 51 x 51. Terrain costs
  are 1, 3, and 5; movement is north/east/south/west and charges the cell entered,
  excluding the starting cell.
- BFS minimizes moves; DFS finds a valid route; Dijkstra and A* minimize travel
  cost. All successful results report both moves and cost.
- Two distinct algorithms use one immutable snapshot and share play, pause,
  single-step, speed, and reset controls. Each tick advances one processing step
  in each unfinished panel; a finished panel retains its result.
- Save a weighted map version, comparison session, and both results atomically.
  Restore history without overwriting earlier runs. Traces remain in memory.
- Run all four algorithms on preset maps with at most two concurrent searches,
  a bounded queue, cancellation, and stale-session rejection. Preset batch
  results are session-only.

CSV export and arbitrary user-selected batch sets are optional. See the PDF
for the exact metric definitions, fixtures F1-F6, and acceptance criteria.

## Build and development

Prerequisite: JDK 21 or later, with `JAVA_HOME` pointing to the JDK directory.
The compiler targets Java 21. The Maven Wrapper downloads pinned Maven 3.10.2
on first use; initial builds need internet access for dependencies.

```bash
git clone https://github.com/yuelihe2-svg/maze-pathfinding-visualizer.git
cd maze-pathfinding-visualizer
./mvnw clean verify
java -jar target/maze-visualizer.jar
```

Windows PowerShell:

```powershell
.\mvnw.cmd clean verify
java -jar target\maze-visualizer.jar
```

For a one-command build, test, and launch on macOS / Linux:

```sh
./run.sh
```

When `JAVA_HOME` is unset, the script looks for a registered JDK 21 on macOS,
then checks Homebrew's `openjdk@21` installation. It does not change system Java
settings. For the separate commands above, make sure `java` on `PATH` is also
version 21 or later. Import `pom.xml` into IntelliJ IDEA or Eclipse as a Maven
project. Tests run headlessly; the app needs a desktop display.

SQLite JDBC remains pinned to **3.54.1.0** and bundled in the JAR by the existing
build. Database initialization, persistence, and history are not implemented yet.

## Try the starter

1. Run **BFS** on the initial weighted map: **12 moves, total cost 56**.
2. Select **Dijkstra** and run again: **14 moves, total cost 14**.
3. Choose a brush to paint walls or terrain costs **1 / 3 / 5**, or move S and G.
4. Run again to inspect the final route and explored cells. **Reset demo**
   restores the example; **Clear grid** creates an empty map.

The editor is currently 9 x 15; the model and algorithms support up to 51 x 51.
BFS minimizes moves, while Dijkstra minimizes entered-cell cost. The starting
cell is free and entering the goal is charged. Editing the map cancels the current
search and clears old results. A session ID rejects callbacks from older runs.

The current view shows a completed search in a single panel. **Still to build:**
DFS, A*, seeded maze/terrain generation, grid-size controls, animated and
synchronized side-by-side playback, a bounded execution service and preset
batches, SQLite save/reload, benchmark timing, and final release checks. CSV
export remains optional.

## Project layout

```text
src/main/java/edu/nyu/cs6103/maze/
  app/          Application entry point and composition
  model/        Weighted grid, immutable snapshots, seeded generation
  search/       Algorithms, results, steps, and route validation
  demo/         Fixed weighted example (not a seeded maze generator)
  ui/           Swing editor, panels, playback, and history view
  execution/    Workers, cancellation, sessions, and preset batches
  persistence/  SQLite schema, repositories, and transactions
src/test/       Automated tests and versioned fixtures
docs/proposal/  Original revised proposal
docs/backlog.md Workstreams and initial integration order
```

## Shared contracts in the starter

- Coordinates are zero-based `(row, column)`. Neighbors are visited north,
  east, south, west. `0` is a wall; open costs are `1`, `3`, or `5`. Endpoints
  must be open and may coincide.
- Only the Swing event dispatch thread owns mutable `GridModel` state.
  `GridSnapshot` deep-copies the map. Search uses invocation-local state and
  never modifies the snapshot or Swing components.
- `SearchAlgorithm.search(snapshot, recordTrace, cancellationRequested)`
  supports cancellation through the callback or thread interruption. Disabling
  traces preserves the outcome, path, cost, and explored-cell count.
- Found paths include both endpoints; length is `path.size() - 1`. `NO_PATH`
  and `CANCELLED` have no path or cost, rather than a misleading cost of zero.
  `ERROR` is reserved for the future execution service; unexpected exceptions
  currently reach the UI's error message.
- One `SearchStep` contains one processed cell and its frontier insertions/cost
  updates. `FrontierUpdate.pathCost` is accumulated terrain cost, not queue
  priority. Playback can seed the frontier with the start cell, remove each
  step's `current`, then apply the updates. The final route is in `SearchResult`.
- `exploredCells` counts processed cells, including the goal when reached,
  excluding stale priority-queue entries. Dijkstra breaks equal-cost ties by
  insertion order. Repeated runs produce the same result and trace.
- Timing is outside `SearchResult`. The future execution service should measure
  search time separately from animation, queueing, and database work.

These are an initial implementation for the team to review, not a substitute
for agreement on service and persistence APIs.

## Team and workflow

| Member | GitHub | Proposal ownership |
| --- | --- | --- |
| Yueli He | [yuelihe2-svg](https://github.com/yuelihe2-svg) | E1 model/generation; E2 algorithms and correctness |
| Huixi Cao | [April-48](https://github.com/April-48) | E3 editor and synchronized playback |
| Boqing Xin | [jay-den-21](https://github.com/jay-den-21) | E4 execution; E5 persistence; E6 release coordination |

E6 integration and release are shared. Use a feature branch such as
`feat/e1-grid-model`, make focused commits, and open a pull request into `main`.
Include the affected EPIC, validation performed, and remaining limitations.
Request the rotating reviewer identified in the proposal. This is a working
agreement; branch protection is not configured by this initial setup.

Agree on `GridSnapshot`, `SearchResult`, `SearchStep`, and the run/cancel and
save/load APIs before implementing dependent modules. Changes to shared
contracts should be reviewed by all affected owners.

Do not commit local databases, build outputs, credentials, or IDE-specific
settings. Record actual contributions and test results as work is completed.

## Next increments and acceptance checks

| Owner | Next increment | Acceptance check |
| --- | --- | --- |
| Yueli He (`yh6415`), E1/E2 | Add seeded generation, DFS, and A* through `SearchAlgorithm`. | Same seed/config reproduces the map; generation meets the proposal's connectivity rules; A* matches independently checked weighted optima and Dijkstra; every returned path is legal. |
| Huixi Cao (`hc4839`), E3 | Add size controls and two panels sharing one snapshot and Swing timer, with Play/Pause/Step/Speed/Reset. | Each tick advances one processing step per active panel; a finished panel stays fixed; pause/step/reset stay synchronized; edits invalidate both sessions. |
| Boqing Xin (`bx2229`), E4/E5 | Extract the initial worker lifecycle into the bounded service, then add preset batches and transactional history. | Rapid edit/reset cannot display stale results; batches stay off the UI thread; reload restores the exact saved map/settings/results; a failed save leaves no partial comparison. |
| All three; Boqing coordinates, E6 | Integrate increments with tests, demo evidence, and setup instructions. | A clean checkout builds and tests; demonstrate all four algorithms, weighted maps, dual playback, cancellation, restart/history, and preset batches against D1-D7. |

Suggested order: review the contracts; develop algorithms and single-panel replay
in parallel; connect dual playback to the execution service; then add persistence
and preset batches. Keep the demo runnable after each increment.

## References

- [Java 21 SwingWorker documentation](https://docs.oracle.com/en/java/javase/21/docs/api/java.desktop/javax/swing/SwingWorker.html)
- [Red Blob Games introduction to A*](https://www.redblobgames.com/pathfinding/a-star/introduction.html)
- [Xerial SQLite JDBC](https://github.com/xerial/sqlite-jdbc)
- [Apache Maven Wrapper](https://maven.apache.org/tools/wrapper/)

Application and algorithm implementations will be developed for this project.
Document outside library use and reference material as the implementation grows.
